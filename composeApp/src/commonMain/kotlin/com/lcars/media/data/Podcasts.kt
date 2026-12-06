package com.lcars.media.data

import com.lcars.media.MediaFiles
import com.lcars.media.TextStorage
import com.lcars.media.model.MediaItem
import com.lcars.media.model.MediaKind
import com.lcars.media.model.PlaylistEntry
import com.lcars.media.model.PodcastEpisode
import com.lcars.media.model.PodcastFeed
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer

class PodcastRepository(
    storage: TextStorage,
    private val files: MediaFiles,
    private val library: LibraryRepository,
    private val scope: CoroutineScope,
) {
    private val store = JsonFileStore(storage, "podcasts.json", ListSerializer(PodcastFeed.serializer())) { emptyList() }

    private val http = HttpClient(CIO) {
        engine { requestTimeout = 0 }
        install(HttpTimeout) { connectTimeoutMillis = 15_000 }
        install(UserAgent) { agent = "LCARS-Media/1.0" }
        expectSuccess = true
        followRedirects = true
    }

    private val _feeds = MutableStateFlow<List<PodcastFeed>>(emptyList())
    val feeds: StateFlow<List<PodcastFeed>> = _feeds.asStateFlow()

    private val _episodes = MutableStateFlow<Map<String, List<PodcastEpisode>>>(emptyMap())
    val episodes: StateFlow<Map<String, List<PodcastEpisode>>> = _episodes.asStateFlow()

    /** audioUrl -> download progress 0..1 */
    private val _downloads = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloads: StateFlow<Map<String, Float>> = _downloads.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    suspend fun load() {
        _feeds.value = store.load()
    }

    fun subscribe(url: String) {
        val u = url.trim()
        if (u.isBlank()) return
        work("Feed lookup failed") {
            val (title, eps) = fetch(u)
            _feeds.update { list -> list.filterNot { it.url == u } + PodcastFeed(u, title) }
            _episodes.update { it + (u to eps) }
            _message.value = "Subscribed: $title (${eps.size} episodes)"
            store.save { _feeds.value }
        }
    }

    fun refresh(feed: PodcastFeed) = work("Refresh failed") {
        val (_, eps) = fetch(feed.url)
        _episodes.update { it + (feed.url to eps) }
    }

    fun unsubscribe(feed: PodcastFeed) {
        _feeds.update { list -> list.filterNot { it.url == feed.url } }
        _episodes.update { it - feed.url }
        scope.launch { store.save { _feeds.value } }
    }

    fun download(ep: PodcastEpisode) {
        if (_downloads.value.containsKey(ep.audioUrl)) return
        _downloads.update { it + (ep.audioUrl to 0f) }
        scope.launch {
            try {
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
                    val item = files.save(entry, response.bodyAsChannel()) { done ->
                        if (total > 0) _downloads.update { it + (ep.audioUrl to (done.toFloat() / total)) }
                    }
                    library.add(item)
                }
                _message.value = "Downloaded: ${ep.title}"
            } catch (e: Exception) {
                _message.value = "Download failed: ${e.message}"
            } finally {
                _downloads.update { it - ep.audioUrl }
            }
        }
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
        Rss.parse(http.get(url).bodyAsText())

    private fun work(failure: String, block: suspend () -> Unit) {
        scope.launch {
            _busy.value = true
            try {
                block()
            } catch (e: Exception) {
                _message.value = "$failure: ${e.message}"
            } finally {
                _busy.value = false
            }
        }
    }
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

    fun parse(xml: String): Pair<String, List<PodcastEpisode>> {
        val head = xml.substringBefore("<item")
        val feedTitle = tag(head, "title") ?: "Podcast"
        val episodes = itemRe.findAll(xml).mapNotNull { m ->
            val block = m.value
            val enclosure = enclosureRe.find(block)?.value ?: return@mapNotNull null
            val url = attr(enclosure, "url") ?: return@mapNotNull null
            PodcastEpisode(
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
