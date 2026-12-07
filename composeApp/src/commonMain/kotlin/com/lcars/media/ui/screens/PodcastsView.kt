package com.lcars.media.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcars.media.AppController
import com.lcars.media.data.episodeFileName
import com.lcars.media.model.DownloadRecord
import com.lcars.media.model.MediaItem
import com.lcars.media.model.MediaKind
import com.lcars.media.model.PodcastEpisode
import com.lcars.media.model.PodcastFeed
import com.lcars.media.ui.components.EmptyNote
import com.lcars.media.ui.components.LcarsPill
import com.lcars.media.ui.components.LcarsTextField
import com.lcars.media.ui.components.SmallText
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.lcarsStyle
import com.lcars.media.util.currentTimeMillis
import com.lcars.media.util.formatAgo
import com.lcars.media.util.formatDuration
import com.lcars.media.util.formatUntil
import kotlinx.coroutines.delay

private val AUTO_OPTIONS = listOf(0, 1, 3, 5, 10)
private val KEEP_OPTIONS = listOf(1, 3, 7, 14, 30, 0)
private val CHECK_OPTIONS = listOf(1, 3, 6, 12, 24)

private fun <T> List<T>.after(current: T): T = this[(indexOf(current) + 1).mod(size)]

private fun keepLabel(days: Int) = when (days) {
    0 -> "Keep: forever"
    1 -> "Keep: 1 day"
    else -> "Keep: $days days"
}

/** Podcasts › Feeds: subscriptions, schedule, per-show storage rules and episodes. */
@Composable
fun PodcastFeedsView(c: AppController, modifier: Modifier, onPlayed: (MediaItem) -> Unit) {
    val feeds by c.podcasts.feeds.collectAsState()
    val episodes by c.podcasts.episodes.collectAsState()
    val records by c.podcasts.records.collectAsState()
    val settings by c.podcasts.settings.collectAsState()
    val busy by c.podcasts.busy.collectAsState()
    val message by c.podcasts.message.collectAsState()
    val downloads by c.podcasts.downloads.collectAsState()
    val items by c.library.items.collectAsState()
    val onDevice = remember(items) {
        items.filter { it.kind == MediaKind.PODCAST }.associateBy { it.fileName.lowercase() }
    }
    val activeRecords = remember(records) { records.filter { !it.removed }.associateBy { it.audioUrl } }
    var url by remember { mutableStateOf("") }
    var selectedUrl by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableStateOf(currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = currentTimeMillis()
        }
    }
    val feed = feeds.firstOrNull { it.url == selectedUrl } ?: feeds.firstOrNull()

    Column(modifier) {
        // Subscribe
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val subscribe = {
                c.podcasts.subscribe(url)
                url = ""
            }
            LcarsTextField(url, { url = it }, "Podcast RSS feed URL", Modifier.weight(1f), onDone = subscribe)
            LcarsPill(if (busy) "Working" else "Subscribe", Lcars.Butterscotch, enabled = !busy && url.isNotBlank(), onClick = subscribe)
        }

        // Schedule (all podcasts)
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LcarsPill("Check every ${settings.checkEveryHours} h", Lcars.Bluey, height = 28.dp) {
                c.podcasts.updateSettings(settings.copy(checkEveryHours = CHECK_OPTIONS.after(settings.checkEveryHours)))
            }
            if (c.platform.platformName == "Android") {
                LcarsPill(if (settings.wifiOnly) "Wi-Fi only" else "Wi-Fi + mobile data", Lcars.Bluey, height = 28.dp) {
                    c.podcasts.updateSettings(settings.copy(wifiOnly = !settings.wifiOnly))
                }
            }
            LcarsPill("Check now", Lcars.Gold, height = 28.dp, enabled = !busy) {
                c.podcasts.checkNow()
            }
            SmallText("LAST CHECK: ${formatAgo(settings.lastCheck, now)}", modifier = Modifier.padding(start = 4.dp))
        }
        message?.let { SmallText(it.uppercase(), Lcars.Peach, Modifier.padding(top = 4.dp)) }

        // Feeds
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            feeds.forEach { f ->
                LcarsPill(f.title, Lcars.Peach, selected = feed?.url == f.url, height = 30.dp) { selectedUrl = f.url }
            }
        }
        Spacer(Modifier.height(6.dp))
        if (feed == null) {
            EmptyNote("No subscriptions. Paste a podcast RSS feed URL above.")
            return@Column
        }
        LaunchedEffect(feed.url) { if (episodes[feed.url] == null) c.podcasts.refresh(feed) }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                feed.title.uppercase(),
                style = lcarsStyle(14.sp, Lcars.Butterscotch),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            LcarsPill("Refresh", Lcars.Bluey, height = 28.dp, enabled = !busy) { c.podcasts.refresh(feed) }
            LcarsPill("Unsubscribe", Lcars.Mars, height = 28.dp) {
                c.podcasts.unsubscribe(feed)
                selectedUrl = null
            }
        }
        Spacer(Modifier.height(4.dp))
        FeedRules(feed) { c.podcasts.updateFeed(it) }
        Spacer(Modifier.height(6.dp))

        val list = episodes[feed.url].orEmpty()
        if (list.isEmpty()) EmptyNote(if (busy) "Retrieving episodes" else "No episodes")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(list, key = { it.audioUrl }) { ep ->
                val local = onDevice[episodeFileName(ep).lowercase()]
                val record = activeRecords[ep.audioUrl]
                EpisodeRow(
                    ep = ep,
                    local = local,
                    status = local?.let { storageStatus(c, record, now) },
                    kept = record?.keep == true,
                    progress = downloads[ep.audioUrl],
                    onPlayLocal = { item ->
                        c.playback.playList(listOf(item))
                        onPlayed(item)
                    },
                    onStream = {
                        val item = c.podcasts.streamItem(ep)
                        c.playback.playList(listOf(item))
                        onPlayed(item)
                    },
                    onDownload = { c.podcasts.download(ep) },
                    onToggleKeep = { c.podcasts.setKeep(ep, record?.keep != true) },
                    onDelete = { c.podcasts.deleteEpisode(ep) },
                )
            }
        }
    }
}

private fun storageStatus(c: AppController, record: DownloadRecord?, now: Long): String = when {
    record == null -> "ON DEVICE"
    record.keep -> "ON DEVICE  ·  KEPT"
    else -> {
        val played = if (record.played) "  ·  PLAYED" else ""
        val expires = c.podcasts.expiresAt(record)
        if (expires == null) "ON DEVICE$played" else "ON DEVICE$played  ·  DELETES ${formatUntil(expires, now)}"
    }
}

/** Per-show rules: tap a pill to cycle through its options. */
@Composable
private fun FeedRules(feed: PodcastFeed, onChange: (PodcastFeed) -> Unit) {
    val auto = if (feed.autoDownload) feed.keepLatest else 0
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LcarsPill(if (auto == 0) "Auto-download: off" else "Auto-download: newest $auto", Lcars.Lilac, height = 28.dp) {
            val next = AUTO_OPTIONS.after(if (auto in AUTO_OPTIONS) auto else 0)
            onChange(feed.copy(autoDownload = next > 0, keepLatest = if (next > 0) next else feed.keepLatest))
        }
        LcarsPill(keepLabel(feed.retentionDays), Lcars.Lilac, height = 28.dp) {
            val current = if (feed.retentionDays in KEEP_OPTIONS) feed.retentionDays else 7
            onChange(feed.copy(retentionDays = KEEP_OPTIONS.after(current)))
        }
        LcarsPill(
            if (feed.deleteWhenPlayed) "Delete when played: on" else "Delete when played: off",
            Lcars.Lilac,
            height = 28.dp,
        ) { onChange(feed.copy(deleteWhenPlayed = !feed.deleteWhenPlayed)) }
    }
}

@Composable
private fun EpisodeRow(
    ep: PodcastEpisode,
    local: MediaItem?,
    status: String?,
    kept: Boolean,
    progress: Float?,
    onPlayLocal: (MediaItem) -> Unit,
    onStream: () -> Unit,
    onDownload: () -> Unit,
    onToggleKeep: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(58.dp)
            .clip(RoundedCornerShape(topStart = 29.dp, bottomStart = 29.dp, topEnd = 4.dp, bottomEnd = 4.dp))
            .background(Lcars.Panel),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(22.dp).fillMaxHeight().background(
                when {
                    kept -> Lcars.Gold
                    local != null -> Lcars.Ice
                    else -> Lcars.Butterscotch
                },
            ),
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                ep.title,
                style = lcarsStyle(14.sp, Lcars.Moonlight, FontWeight.SemiBold, 0.4.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SmallText(
                "${ep.published}  ·  ${formatDuration(ep.durationMs)}${status?.let { "  ·  $it" } ?: ""}",
                if (status != null) Lcars.Ice else Lcars.Gray,
            )
        }
        when {
            progress != null -> Text(
                "${(progress * 100).toInt()}%",
                style = lcarsStyle(14.sp, Lcars.Gold),
                modifier = Modifier.padding(end = 12.dp),
            )
            local != null -> {
                LcarsPill("Play", Lcars.Gold, height = 30.dp, roundRight = false) { onPlayLocal(local) }
                Spacer(Modifier.width(3.dp))
                LcarsPill("Keep", Lcars.Ice, height = 30.dp, selected = kept, roundLeft = false, roundRight = false, onClick = onToggleKeep)
                Spacer(Modifier.width(3.dp))
                LcarsPill("Del", Lcars.Mars, height = 30.dp, roundLeft = false, onClick = onDelete)
            }
            else -> {
                LcarsPill("Stream", Lcars.Peach, height = 30.dp, roundRight = false, onClick = onStream)
                Spacer(Modifier.width(3.dp))
                LcarsPill("Get", Lcars.Butterscotch, height = 30.dp, roundLeft = false, onClick = onDownload)
            }
        }
        Spacer(Modifier.width(8.dp))
    }
}
