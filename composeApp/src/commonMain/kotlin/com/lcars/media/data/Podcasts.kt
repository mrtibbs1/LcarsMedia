package com.lcars.media.data

import com.lcars.media.Platform
import com.lcars.media.TextStorage
import com.lcars.media.model.DownloadRecord
import com.lcars.media.model.MediaItem
import com.lcars.media.model.MediaKind
import com.lcars.media.model.PlaylistEntry
import com.lcars.media.model.PodcastEpisode
import com.lcars.media.model.PodcastFeed
import com.lcars.media.model.PodcastSettings
import com.lcars.media.util.currentTimeMillis
import com.lcars.media.util.sanitizeFileName
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.contentLength
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer

const val HOUR_MS = 3_600_000L
const val DAY_MS = 86_400_000L

/**
 * Podcast subscriptions, downloads and storage rules.
 *
 * - Subscribe to RSS feeds; stream or download episodes.
 * - Auto-download: the newest N episodes of each feed are fetched on a schedule.
 * - Retention: downloaded episodes are deleted after the feed's keep period, or once played,
 *   unless marked Keep. Only files LCARS Media downloaded are ever deleted.
 */
class PodcastRepository(
    storage: TextStorage,
    private val platform: Platform,
    private val library: LibraryRepository,
    private val scope: CoroutineScope,
) {
    private val feedStore = JsonFileStore(storage, "podcasts.json", ListSerializer(PodcastFeed.serializer())) { emptyList() }
    private val recordStore = JsonFileStore(storage, "podcast_downloads.json", ListSerializer(DownloadRecord.serializer())) { emptyList() }
    private val settingsStore = JsonFileStore(storage, "podcast_settings.json", PodcastSettings.serializer()) { PodcastSettings() }

    private val http = HttpClient(CIO) {
        engine { requestTimeout = 0 }
        install(HttpTimeout) { connectTimeoutMillis = 15_000 }
        install(UserAgent) { agent = "LCARS-Media/1.1" }
        expectSuccess = true
        followRedirects = true
    }

    private val _feeds = MutableStateFlow<List<PodcastFeed>>(emptyList())
    val feeds: StateFlow<List<PodcastFeed>> = _feeds.asStateFlow()

    private val _episodes = MutableStateFlow<Map<String, List<PodcastEpisode>>>(emptyMap())
    val episodes: StateFlow<Map<String, List<PodcastEpisode>>> = _episodes.asStateFlow()

    private val _records = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val records: StateFlow<List<DownloadRecord>> = _records.asStateFlow()

    private val _settings = MutableStateFlow(PodcastSettings())
    val settings: StateFlow<PodcastSettings> = _settings.asStateFlow()

    /** audioUrl -> download progress 0..1 */
    private val _downloads = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloads: StateFlow<Map<String, Float>> = _downloads.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Set by the app: true for the file that is playing right now, so it is never deleted mid-play. */
    var inUse: (fileName: String) -> Boolean = { false }

    private val loaded = CompletableDeferred<Unit>()
    private val runMutex = Mutex()

    suspend fun load() {
        if (loaded.isCompleted) return
        _feeds.value = feedStore.load()
        _records.value = recordStore.load()
        _settings.value = settingsStore.load()
        loaded.complete(Unit)
        platform.schedulePodcastUpdates(_settings.value)
    }

    suspend fun awaitLoaded() = loaded.await()

    // ── Subscriptions ───────────────────────────────────────────────

    fun subscribe(url: String) {
        val u = url.trim()
        if (u.isBlank()) return
        scope.launch {
            _busy.value = true
            try {
                val (title, eps) = fetch(u)
                val feed = _feeds.value.firstOrNull { it.url == u }?.copy(title = title) ?: PodcastFeed(u, title)
                _feeds.update { list -> list.filterNot { it.url == u } + feed }
                _episodes.update { it + (u to eps) }
                feedStore.save { _feeds.value }
                _message.value = "Subscribed: $title (${eps.size} episodes)"
                if (feed.autoDownload) autoDownload(feed, eps)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = "Feed lookup failed: ${e.message}"
            } finally {
                _busy.value = false
            }
        }
    }

    fun refresh(feed: PodcastFeed) {
        scope.launch {
            _busy.value = true
            try {
                val (_, eps) = fetch(feed.url)
                _episodes.update { it + (feed.url to eps) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = "Refresh failed: ${e.message}"
            } finally {
                _busy.value = false
            }
        }
    }

    fun unsubscribe(feed: PodcastFeed) {
        _feeds.update { list -> list.filterNot { it.url == feed.url } }
        _episodes.update { it - feed.url }
        scope.launch { feedStore.save { _feeds.value } }
    }

    /** Change a feed's auto-download / keep-period / delete-when-played rules. */
    fun updateFeed(feed: PodcastFeed) {
        _feeds.update { list -> list.map { if (it.url == feed.url) feed else it } }
        scope.launch {
            feedStore.save { _feeds.value }
            cleanup()
        }
    }

    fun updateSettings(settings: PodcastSettings) {
        _settings.value = settings
        scope.launch { settingsStore.save { _settings.value } }
        platform.schedulePodcastUpdates(settings)
    }

    // ── Downloads ───────────────────────────────────────────────────

    fun download(ep: PodcastEpisode) {
        scope.launch { downloadNow(ep) }
    }

    private suspend fun downloadNow(ep: PodcastEpisode): Boolean {
        if (_downloads.value.containsKey(ep.audioUrl)) return false
        _downloads.update { it + (ep.audioUrl to 0f) }
        return try {
            http.prepareGet(ep.audioUrl).execute { response ->
                val total = response.contentLength() ?: ep.sizeBytes
                val entry = PlaylistEntry(
                    fileName = episodeFileName(ep),
                    sizeBytes = total,
                    title = ep.title,
                    artist = ep.feedTitle,
                    kind = MediaKind.PODCAST,
                    durationMs = ep.durationMs,
                )
                val item = platform.mediaFiles.save(entry, response.bodyAsChannel()) { done ->
                    if (total > 0) _downloads.update { it + (ep.audioUrl to (done.toFloat() / total)) }
                }
                library.add(item)
                val record = DownloadRecord(ep.feedUrl, ep.audioUrl, item.fileName, ep.title, currentTimeMillis())
                _records.update { list -> (list.filterNot { it.audioUrl == ep.audioUrl } + record).takeLast(3000) }
                recordStore.save { _records.value }
            }
            _message.value = "Downloaded: ${ep.title}"
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _message.value = "Download failed: ${e.message}"
            false
        } finally {
            _downloads.update { it - ep.audioUrl }
        }
    }

    fun recordFor(ep: PodcastEpisode): DownloadRecord? =
        _records.value.firstOrNull { it.audioUrl == ep.audioUrl && !it.removed }

    /** Keep = never auto-delete this episode. */
    fun setKeep(ep: PodcastEpisode, keep: Boolean) {
        val existing = recordFor(ep)
        if (existing != null) {
            mutateRecord(ep.audioUrl) { it.copy(keep = keep) }
        } else {
            // Downloaded before auto-cleanup existed: start tracking it now.
            val record = DownloadRecord(ep.feedUrl, ep.audioUrl, episodeFileName(ep), ep.title, currentTimeMillis(), keep = keep)
            _records.update { it + record }
            scope.launch { recordStore.save { _records.value } }
        }
    }

    fun deleteEpisode(ep: PodcastEpisode) {
        scope.launch {
            if (inUse(recordFor(ep)?.fileName ?: episodeFileName(ep))) {
                _message.value = "Stop playback before deleting this episode"
                return@launch
            }
            removeFile(recordFor(ep)?.fileName ?: episodeFileName(ep))
            mutateRecord(ep.audioUrl) { it.copy(removed = true) }
            _message.value = "Deleted: ${ep.title}"
        }
    }

    /** Called when a podcast reaches its last 20 seconds. */
    fun markPlayed(item: MediaItem) {
        if (item.kind != MediaKind.PODCAST) return
        val record = _records.value.firstOrNull { !it.removed && !it.played && it.fileName.equals(item.fileName, ignoreCase = true) }
            ?: return
        mutateRecord(record.audioUrl) { it.copy(played = true) }
    }

    /** When will this episode be deleted automatically? null = never. */
    fun expiresAt(record: DownloadRecord): Long? {
        if (record.keep) return null
        val feed = _feeds.value.firstOrNull { it.url == record.feedUrl } ?: return null
        if (feed.retentionDays <= 0) return null
        return record.downloadedAt + feed.retentionDays * DAY_MS
    }

    // ── Schedule & cleanup ──────────────────────────────────────────

    /**
     * Checks feeds for new episodes (when due), downloads the newest ones, then deletes expired episodes.
     * [force] = check now, ignoring the interval and the Wi-Fi-only rule.
     */
    suspend fun runScheduled(force: Boolean) {
        runMutex.withLock {
            loaded.await()
            val s = _settings.value
            val now = currentTimeMillis()
            val due = now - s.lastCheck >= s.checkEveryHours * HOUR_MS
            val networkOk = !s.wifiOnly || platform.isUnmeteredNetwork()
            if (force || (due && networkOk)) {
                _busy.value = true
                try {
                    for (feed in _feeds.value) {
                        val eps = try {
                            fetch(feed.url).second
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        } ?: continue
                        _episodes.update { it + (feed.url to eps) }
                        if (feed.autoDownload) autoDownload(feed, eps)
                    }
                    _settings.update { it.copy(lastCheck = now) }
                    settingsStore.save { _settings.value }
                } finally {
                    _busy.value = false
                }
            }
            cleanup()
        }
    }

    /** "Check now" button: look for new episodes immediately. */
    fun checkNow() {
        scope.launch { runScheduled(force = true) }
    }

    private suspend fun autoDownload(feed: PodcastFeed, eps: List<PodcastEpisode>) {
        val known = _records.value.map { it.audioUrl }.toSet() // includes ones already deleted: never re-download
        val onDevice = library.items.value.filter { it.kind == MediaKind.PODCAST }.map { it.fileName.lowercase() }.toSet()
        eps.take(feed.keepLatest.coerceAtLeast(0))
            .filter { it.audioUrl !in known && episodeFileName(it).lowercase() !in onDevice }
            .forEach { downloadNow(it) }
    }

    /** Deletes episodes past their keep period, or played ones when the feed says so. */
    suspend fun cleanup(): Int {
        val now = currentTimeMillis()
        val feedsByUrl = _feeds.value.associateBy { it.url }
        var removed = 0
        for (record in _records.value.filter { !it.removed && !it.keep }) {
            val feed = feedsByUrl[record.feedUrl] ?: continue // unsubscribed: leave files alone
            val expired = feed.retentionDays > 0 && now - record.downloadedAt > feed.retentionDays * DAY_MS
            val playedOut = feed.deleteWhenPlayed && record.played
            if (!expired && !playedOut) continue
            if (inUse(record.fileName)) continue
            removeFile(record.fileName)
            mutateRecord(record.audioUrl) { it.copy(removed = true) }
            removed++
        }
        if (removed > 0) _message.value = "Cleared $removed expired episode${if (removed == 1) "" else "s"}"
        return removed
    }

    private suspend fun removeFile(fileName: String) {
        library.items.value
            .filter { it.kind == MediaKind.PODCAST && it.fileName.equals(fileName, ignoreCase = true) }
            .forEach { item -> if (platform.mediaFiles.delete(item)) library.remove(item) }
    }

    private fun mutateRecord(audioUrl: String, change: (DownloadRecord) -> DownloadRecord) {
        _records.update { list -> list.map { if (it.audioUrl == audioUrl) change(it) else it } }
        scope.launch { recordStore.save { _records.value } }
    }

    /** Plays an episode straight from the internet without downloading. */
    fun streamItem(ep: PodcastEpisode) = MediaItem(
        id = "stream:${ep.audioUrl}",
        title = ep.title,
        artist = ep.feedTitle,
        kind = MediaKind.PODCAST,
        durationMs = ep.durationMs,
        sizeBytes = ep.sizeBytes,
        fileName = episodeFileName(ep),
        location = ep.audioUrl,
    )

    private suspend fun fetch(url: String): Pair<String, List<PodcastEpisode>> =
        Rss.parse(http.get(url).bodyAsText(), url)
}

fun episodeFileName(ep: PodcastEpisode): String {
    val ext = ep.audioUrl.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "mp3").lowercase()
        .takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) } ?: "mp3"
    return sanitizeFileName("${ep.feedTitle} - ${ep.title}").take(120) + ".$ext"
}

/** Minimal RSS 2.0 / iTunes podcast parser (no XML library needed on either platform). */
object Rss {
    private val itemRe = Regex("<item[\\s>][\\s\\S]*?</item>", RegexOption.IGNORE_CASE)
    private val enclosureRe = Regex("<enclosure\\b[^>]*>", RegexOption.IGNORE_CASE)

    fun parse(xml: String, feedUrl: String): Pair<String, List<PodcastEpisode>> {
        val head = xml.substringBefore("<item")
        val feedTitle = tag(head, "title") ?: "Podcast"
        val episodes = itemRe.findAll(xml).mapNotNull { m ->
            val block = m.value
            val enclosure = enclosureRe.find(block)?.value ?: return@mapNotNull null
            val url = attr(enclosure, "url") ?: return@mapNotNull null
            PodcastEpisode(
                feedUrl = feedUrl,
                feedTitle = feedTitle,
                title = tag(block, "title") ?: "Episode",
                audioUrl = decode(url),
                published = tag(block, "pubDate")?.take(16) ?: "",
                durationMs = parseDuration(tag(block, "itunes:duration")),
                sizeBytes = attr(enclosure, "length")?.toLongOrNull() ?: 0L,
            )
        }.distinctBy { it.audioUrl }.take(300).toList()
        return feedTitle to episodes
    }

    private fun tag(src: String, name: String): String? =
        Regex("<$name(?:\\s[^>]*)?>([\\s\\S]*?)</$name>", RegexOption.IGNORE_CASE)
            .find(src)?.groupValues?.get(1)?.let(::clean)?.takeIf { it.isNotBlank() }

    private fun attr(tag: String, name: String): String? =
        Regex("\\b$name\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)

    private fun clean(s: String): String = decode(
        s.replace("<![CDATA[", "").replace("]]>", "").replace(Regex("<[^>]+>"), " "),
    ).replace(Regex("\\s+"), " ").trim()

    private fun decode(s: String) = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")

    private fun parseDuration(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0
        val parts = raw.trim().split(':').map { it.trim().toDoubleOrNull() ?: return 0 }
        val seconds = parts.fold(0.0) { acc, p -> acc * 60 + p }
        return (seconds * 1000).toLong()
    }
}
