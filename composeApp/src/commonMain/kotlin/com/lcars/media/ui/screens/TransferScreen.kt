package com.lcars.media.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lcars.media.AppController
import com.lcars.media.sync.RemoteDevice
import com.lcars.media.ui.components.InfoLine
import com.lcars.media.ui.components.LcarsPanel
import com.lcars.media.ui.components.LcarsPill
import com.lcars.media.ui.components.LcarsProgress
import com.lcars.media.ui.components.LcarsTextField
import com.lcars.media.ui.components.LcarsTransferChannel
import com.lcars.media.ui.components.SectionLabel
import com.lcars.media.ui.components.SmallText
import com.lcars.media.ui.theme.Lcars
import com.lcars.media.ui.theme.lcarsStyle
import com.lcars.media.util.currentTimeMillis
import com.lcars.media.util.formatAgo
import com.lcars.media.util.formatBytes

@Composable
fun TransferScreen(c: AppController, compact: Boolean) {
    val p = c.platform
    val discovered by p.discovery.devices.collectAsState()
    val linked by c.transfer.linked.collectAsState()
    val remoteInfo by c.transfer.remoteInfo.collectAsState()
    val remote by c.transfer.remotePlaylists.collectAsState()
    val connecting by c.transfer.connecting.collectAsState()
    val t by c.transfer.state.collectAsState()
    val local by c.playlists.playlists.collectAsState()
    val online by c.serverOnline.collectAsState()
    val settings by c.settings.collectAsState()
    val syncStatus by c.sync.status.collectAsState()
    var includeMedia by remember { mutableStateOf(true) }
    var manual by remember { mutableStateOf("") }
    val addresses = remember { p.localAddresses() }
    val busy = connecting || t.active

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LcarsPanel("This device", Lcars.Ice, Modifier.fillMaxWidth()) {
            InfoLine("Designation", p.deviceName.uppercase())
            InfoLine("System", p.platformName.uppercase())
            InfoLine("Address", addresses.joinToString("   ") { "$it:${p.serverPort}" }.ifBlank { "NO NETWORK" })
            InfoLine("Sync server", if (online) "ONLINE" else "OFFLINE", if (online) Lcars.Gold else Lcars.Mars)
        }

        LcarsPanel("Establish link", Lcars.Tangerine, Modifier.fillMaxWidth()) {
            SectionLabel("Wi-Fi  ·  devices on this network", Lcars.Tangerine)
            if (discovered.isEmpty()) {
                SmallText("SCANNING LOCAL NETWORK… OPEN LCARS MEDIA ON THE OTHER DEVICE (SAME WI-FI)")
            }
            discovered.forEach { d ->
                DeviceRow(d, linked?.id == d.id, enabled = !busy) { c.transfer.connect(d) }
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LcarsTextField(manual, { manual = it }, "Or type an address, e.g. 192.168.1.20", Modifier.weight(1f), onDone = { c.transfer.connectManual(manual) })
                LcarsPill("Connect", Lcars.Tangerine, enabled = manual.isNotBlank() && !busy) { c.transfer.connectManual(manual) }
            }
            SectionLabel("USB cable", Lcars.Gold)
            if (p.usb != null) {
                LcarsPill(if (connecting) "Linking" else "Connect Android via USB", Lcars.Gold, enabled = !busy) { c.transfer.connectUsb() }
                Spacer(Modifier.height(4.dp))
            }
            SmallText(p.usbHelp)
        }

        LcarsPanel("All devices", Lcars.Sky, Modifier.fillMaxWidth()) {
            SmallText(
                "${discovered.size} OTHER LCARS DEVICE${if (discovered.size == 1) "" else "S"} ON THIS NETWORK  ·  " +
                    "AUTO-SYNC PLAYLISTS STAY IDENTICAL, MEDIA FILES INCLUDED, ON EVERY ONE OF THEM",
                Lcars.Sky,
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LcarsPill(
                    if (settings.autoSync) "Auto-sync: on" else "Auto-sync: paused",
                    Lcars.Sky,
                    selected = settings.autoSync,
                    height = 30.dp,
                ) { c.updateSettings { it.copy(autoSync = !it.autoSync) } }
                LcarsPill(
                    if (syncStatus.running) "Syncing" else "Sync now",
                    Lcars.Gold,
                    enabled = !syncStatus.running && discovered.isNotEmpty(),
                    height = 30.dp,
                ) { c.sync.syncNow() }
                SmallText(
                    if (syncStatus.lastRun == 0L) "NOT SYNCED YET"
                    else "LAST SYNC ${formatAgo(syncStatus.lastRun, currentTimeMillis())}  ·  ${syncStatus.message.uppercase()}",
                )
            }
            Spacer(Modifier.height(6.dp))
            if (local.isEmpty()) SmallText("CREATE A PLAYLIST FIRST IN PLAYLISTS")
            local.forEach { pl ->
                AllDevicesRow(
                    title = pl.name,
                    detail = "${pl.type.name}  ·  ${pl.entries.size} ITEMS  ·  ${formatBytes(pl.entries.sumOf { it.sizeBytes })}",
                    synced = pl.sync,
                    canSend = !busy && discovered.isNotEmpty(),
                    onToggleSync = { c.playlists.setSync(pl.id, !pl.sync) },
                    onSendAll = { c.transfer.sendToAll(pl, includeMedia) },
                )
                Spacer(Modifier.height(4.dp))
            }
        }

        linked?.let { d ->
            LcarsPanel(
                "Linked: ${d.name}",
                Lcars.Lilac,
                Modifier.fillMaxWidth(),
                actions = { LcarsPill("Unlink", Lcars.Mars, height = 24.dp) { c.transfer.disconnect() } },
            ) {
                SmallText("${remoteInfo?.platform?.uppercase() ?: ""}  ·  VIA ${d.via.label}  ·  ${d.host}:${d.port}", Lcars.Lilac)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LcarsPill("Copy media files", Lcars.Peach, selected = includeMedia, height = 30.dp) { includeMedia = true }
                    LcarsPill("Playlist only", Lcars.Peach, selected = !includeMedia, height = 30.dp) { includeMedia = false }
                }
                SmallText(
                    if (includeMedia) "SONGS, EPISODES AND VIDEOS THE OTHER DEVICE IS MISSING ARE COPIED WITH THE PLAYLIST"
                    else "ONLY THE PLAYLIST IS COPIED; ITEMS PLAY IF THE SAME FILES ARE ALREADY THERE",
                    modifier = Modifier.padding(top = 4.dp),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("Receive from ${d.name}", Lcars.Lilac)
                    Spacer(Modifier.weight(1f))
                    LcarsPill("Refresh", Lcars.Bluey, height = 26.dp, enabled = !busy) { c.transfer.refreshRemote() }
                }
                if (remote.none { !it.deleted }) SmallText("NO PLAYLISTS ON THE LINKED DEVICE")
                remote.filter { !it.deleted }.forEach { s ->
                    TransferRow(
                        title = s.name,
                        detail = "${s.type.name}  ·  ${s.count} ITEMS  ·  ${formatBytes(s.totalBytes)}",
                        action = "Receive",
                        color = Lcars.Lilac,
                        enabled = !busy,
                    ) { c.transfer.receive(s, includeMedia) }
                    Spacer(Modifier.height(4.dp))
                }

                SectionLabel("Send to ${d.name}", Lcars.Gold)
                if (local.isEmpty()) SmallText("CREATE A PLAYLIST FIRST IN PLAYLISTS")
                local.forEach { pl ->
                    TransferRow(
                        title = pl.name,
                        detail = "${pl.type.name}  ·  ${pl.entries.size} ITEMS  ·  ${formatBytes(pl.entries.sumOf { it.sizeBytes })}",
                        action = "Send",
                        color = Lcars.Gold,
                        enabled = !busy,
                    ) { c.transfer.send(pl, includeMedia) }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }

        LcarsPanel("Transfer status", Lcars.Butterscotch, Modifier.fillMaxWidth()) {
            LcarsTransferChannel(
                leftName = p.deviceName,
                rightName = linked?.name ?: "No link",
                active = t.active,
                reverse = t.stage.startsWith("RECEIVING"),
            )
            Spacer(Modifier.height(10.dp))
            Text(t.stage, style = lcarsStyle(16.sp, if (t.active) Lcars.Gold else Lcars.Butterscotch))
            if (t.fileCount > 0) {
                SmallText("FILE ${t.fileIndex} OF ${t.fileCount}: ${t.fileName.uppercase()}", Lcars.Moonlight)
            }
            if (t.bytesTotal > 0) {
                Spacer(Modifier.height(6.dp))
                LcarsProgress(t.bytesDone.toFloat() / t.bytesTotal, Lcars.Gold)
                SmallText("${formatBytes(t.bytesDone)} / ${formatBytes(t.bytesTotal)}")
            }
            Spacer(Modifier.height(8.dp))
            t.log.takeLast(12).asReversed().forEach {
                Text(it, style = lcarsStyle(11.sp, Lcars.Gray, FontWeight.Normal, 0.5.sp), maxLines = 2)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun DeviceRow(d: RemoteDevice, isLinked: Boolean, enabled: Boolean, onConnect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 4.dp, bottomEnd = 4.dp))
            .background(Lcars.Black),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(18.dp).fillMaxHeight().background(if (isLinked) Lcars.Gold else Lcars.Tangerine))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(d.name.uppercase(), style = lcarsStyle(14.sp, Lcars.Moonlight), maxLines = 1, overflow = TextOverflow.Ellipsis)
            SmallText("${d.via.label}  ·  ${d.host}")
        }
        LcarsPill(if (isLinked) "Linked" else "Link", Lcars.Tangerine, height = 30.dp, enabled = enabled && !isLinked, onClick = onConnect)
        Spacer(Modifier.width(6.dp))
    }
}

@Composable
private fun AllDevicesRow(
    title: String,
    detail: String,
    synced: Boolean,
    canSend: Boolean,
    onToggleSync: () -> Unit,
    onSendAll: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(4.dp)).background(Lcars.Black),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(10.dp).fillMaxHeight().background(if (synced) Lcars.Sky else Lcars.Dim))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(title.uppercase(), style = lcarsStyle(14.sp, Lcars.Moonlight), maxLines = 1, overflow = TextOverflow.Ellipsis)
            SmallText(detail)
        }
        LcarsPill(if (synced) "Auto-sync on" else "Auto-sync off", Lcars.Sky, height = 30.dp, selected = synced, roundRight = false, onClick = onToggleSync)
        Spacer(Modifier.width(3.dp))
        LcarsPill("Send to all", Lcars.Gold, height = 30.dp, enabled = canSend, roundLeft = false, onClick = onSendAll)
        Spacer(Modifier.width(6.dp))
    }
}

@Composable
private fun TransferRow(title: String, detail: String, action: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(4.dp)).background(Lcars.Black),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(10.dp).fillMaxHeight().background(color))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(title.uppercase(), style = lcarsStyle(14.sp, Lcars.Moonlight), maxLines = 1, overflow = TextOverflow.Ellipsis)
            SmallText(detail)
        }
        LcarsPill(action, color, height = 30.dp, enabled = enabled, onClick = onClick)
        Spacer(Modifier.width(6.dp))
    }
}
