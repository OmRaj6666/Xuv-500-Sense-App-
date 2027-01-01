package org.opensense.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.opensense.app.OpenSenseViewModel
import org.opensense.app.media.StreamingApp
import org.opensense.app.media.StreamingBridge
import org.opensense.app.media.StreamingNowPlaying
import kotlin.math.roundToLong

private fun Drawable.toBitmapOrNull(px: Int = 96): Bitmap? = runCatching {
    if (this is BitmapDrawable && bitmap != null) return bitmap
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    setBounds(0, 0, c.width, c.height)
    draw(c)
    bmp
}.getOrNull()

@Composable internal fun StreamingArt(art: Bitmap?, size: Dp, accent: Color = C.ice, corner: Dp = 14.dp) {
    val img = remember(art) { art?.asImageBitmap() }
    val shape = RoundedCornerShape(corner)
    Box(
        Modifier.size(size).clip(shape).background(
            Brush.linearGradient(listOf(accent.copy(alpha = if (C.dark) .28f else .18f), C.raised))
        ).border(1.dp, C.rim, shape),
        Alignment.Center,
    ) {
        if (img != null) Image(img, "Album art", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Glyph(Ic.MUSIC, size * .44f, accent)
    }
}

@Composable internal fun StreamingScreen(model: OpenSenseViewModel) {
    val context = LocalContext.current
    val car = LocalCar.current
    val room = LocalRoom.current
    val flat = room.flat
    val live by StreamingBridge.state.collectAsStateWithLifecycle()
    var apps by remember { mutableStateOf(emptyList<StreamingApp>()) }
    var access by remember { mutableStateOf(StreamingBridge.hasAccess(context)) }
    var phoneVol by remember { mutableFloatStateOf(StreamingBridge.phoneVolumeFraction(context)) }

    LaunchedEffect(Unit) {
        StreamingBridge.refresh(context)
        access = StreamingBridge.hasAccess(context)
        apps = StreamingBridge.installedApps(context)
        phoneVol = StreamingBridge.phoneVolumeFraction(context)
    }
    LaunchedEffect(live.activePackages, live.accessGranted) {
        access = live.accessGranted
        apps = StreamingBridge.installedApps(context)
    }

    val connectAndOpen: (StreamingApp) -> Unit = { app ->
        model.streamingApp = app.pkg
        if (app.installed && model.autoBtAudio && car.near && car.source != 3) {
            SOURCES.firstOrNull { it.code == 3 }?.let { model.actions.source(it.action, 3) }
        }
        val ok = StreamingBridge.launchApp(context, app.pkg)
        if (!ok) model.said.tryEmit("Could not open ${app.name}.")
    }

    Page("Streaming apps", panel = 420.dp, paged = true, right = {
        Btn(if (access) "Synced" else "Sync", kind = if (access) Kind.SOFT else Kind.SOLID, icon = if (access) Ic.CHECK else Ic.STREAM, height = 44.dp, size = 14) {
            StreamingBridge.openAccessSettings(context)
        }
    }) {
        Flow(columns = if (flat) 2 else 1, side = 24.dp, between = 28.dp) {
            NowPlayingCard(live, context, flat) {
                if (car.near && car.source != 3) {
                    SOURCES.firstOrNull { it.code == 3 }?.let { model.actions.source(it.action, 3) }
                    model.said.tryEmit("Switched car audio to Bluetooth")
                }
            }
            if (!access) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 12.dp).cockpitCard(RoundedCornerShape(22.dp), C.card, C.ice)
                        .padding(16.dp),
                    Arrangement.spacedBy(10.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(Ic.STREAM, 22.dp, C.ice)
                        Column(Modifier.weight(1f)) {
                            Txt("Live track & album art sync", size = 16, weight = Bold)
                            Txt("Allow Notification Access so Spotify, YouTube Music & Apple Music appear right inside Xuv 500 Sense.", size = 13, color = C.muted, line = 1.35f)
                        }
                    }
                    Btn("Enable live sync", Modifier.fillMaxWidth(), height = 48.dp, size = 15) {
                        StreamingBridge.openAccessSettings(context)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
                val installed = apps.filter { it.installed }
                val others = apps.filter { !it.installed }
                Txt(if (installed.isEmpty()) "Popular streaming apps" else "Your streaming apps", size = 14, weight = Bold, color = C.muted)
                val shown = (installed + others).take(if (flat) 6 else 8)
                shown.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                        pair.forEach { app ->
                            AppTile(app, model.streamingApp == app.pkg, Modifier.weight(1f)) { connectAndOpen(app) }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Line()
                ToggleRow(
                    "Auto-switch to Bluetooth",
                    model.autoBtAudio,
                    "Routes car speakers to Bluetooth when opening a music app",
                    size = 16,
                    height = 54.dp,
                ) { model.autoBtAudio = it }
                Line()
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(18.dp))
                        .cockpitCard(RoundedCornerShape(18.dp), C.raised)
                        .slides(phoneVol, 0f..1f, 15, "Phone volume", "${(phoneVol * 100).toInt()} percent", { x, _, w, _ -> x / w }) {
                            phoneVol = it.coerceIn(0f, 1f)
                            StreamingBridge.setPhoneVolumeFraction(context, phoneVol)
                        },
                    Alignment.CenterStart,
                ) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(phoneVol).background(Brush.horizontalGradient(listOf(C.ice.copy(alpha = .35f), C.ice.copy(alpha = .55f)))))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Glyph(Ic.VOL, 20.dp, C.ink)
                        Txt("Phone volume", Modifier.weight(1f), 15, Bold)
                        Txt("${(phoneVol * 100).toInt()}%", size = 14, weight = Bold, color = C.ice)
                    }
                }
            }
        }
    }
}

@Composable private fun NowPlayingCard(live: StreamingNowPlaying, context: android.content.Context, flat: Boolean, routeBt: () -> Unit) {
    val car = LocalCar.current
    val progress = if (live.durationMs > 0) (live.positionMs.toFloat() / live.durationMs).coerceIn(0f, 1f) else 0f
    Column(
        Modifier.fillMaxWidth().cockpitCard(RoundedCornerShape(24.dp), C.card, if (live.playing) C.ice else null).padding(if (flat) 14.dp else 18.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            StreamingArt(live.art, if (flat) 54.dp else 66.dp, if (live.playing) C.ice else C.muted, 16.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (live.playing) EqBars(true, C.mint)
                    Txt(live.appName ?: "Ready to stream", size = 12, weight = Bold, color = if (live.playing) C.mint else C.muted, max = 1)
                }
                Txt(live.title?.ifBlank { null } ?: "Open a streaming app", size = 18, weight = Bold, max = 1)
                Txt(live.artist?.ifBlank { null } ?: if (live.hasSession) "Connected on phone" else "Tap any app below to play", size = 14, color = C.muted, max = 1)
            }
        }
        if (live.durationMs > 0L) {
            Column(Modifier, Arrangement.spacedBy(4.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(18.dp)
                        .slides(progress, 0f..1f, 20, "Playback position", "${StreamingBridge.formatMs(live.positionMs)} of ${StreamingBridge.formatMs(live.durationMs)}", { x, _, w, _ -> x / w }) {
                            StreamingBridge.seekTo(context, (it * live.durationMs).roundToLong())
                        },
                    Alignment.Center,
                ) {
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(C.line)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(Brush.horizontalGradient(listOf(C.ice, C.mint)), CircleShape))
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Txt(StreamingBridge.formatMs(live.positionMs), size = 12, color = C.muted)
                    Txt(StreamingBridge.formatMs(live.durationMs), size = 12, color = C.muted)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            RoundBtn(Ic.PREV, "Previous track", size = 48.dp) { StreamingBridge.skip(context, false) }
            PlayBtn(live.playing, 52.dp) { StreamingBridge.playPause(context) }
            RoundBtn(Ic.SKIP, "Next track", size = 48.dp) { StreamingBridge.skip(context, true) }
            Spacer(Modifier.weight(1f))
            if (car.near && car.v.media != null && car.source != 3) {
                Btn("Send to car", kind = Kind.SOFT, icon = Ic.BT, height = 46.dp, size = 14, onClick = routeBt)
            } else if (live.packageName != null) {
                RoundBtn(Ic.EXT, "Open app", size = 48.dp) { StreamingBridge.launchApp(context, live.packageName) }
            }
        }
    }
}

@Composable private fun AppTile(app: StreamingApp, preferred: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val accent = Color(app.accentHex)
    val bmp = remember(app.icon) { app.icon?.toBitmapOrNull(96)?.asImageBitmap() }
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier.heightIn(min = 58.dp).tap(shape, onClick = onClick)
            .cockpitCard(shape, if (app.active) C.raised else C.card, if (app.active) C.mint else if (preferred) accent else null)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                .background(if (bmp != null) Color.Transparent else accent.copy(alpha = if (app.installed) .24f else .14f)),
            Alignment.Center,
        ) {
            if (bmp != null) Image(bmp, app.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Glyph(Ic.MUSIC, 18.dp, if (app.installed) accent else C.muted)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(app.name, Modifier.weight(1f, fill = false), 14, Bold, if (app.installed) C.ink else C.muted, max = 1)
                if (app.active) Box(Modifier.size(6.dp).background(C.mint, CircleShape))
            }
            Txt(
                when {
                    app.active -> "Active now"
                    app.installed -> if (preferred) "Default app" else "Ready"
                    else -> "Get app"
                },
                size = 12,
                color = if (app.active) C.mint else if (app.installed) C.muted else C.faint,
                align = TextAlign.Start,
                max = 1,
            )
        }
    }
}
