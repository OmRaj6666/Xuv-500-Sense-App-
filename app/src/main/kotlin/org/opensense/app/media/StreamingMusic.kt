package org.opensense.app.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Known music streaming & audio apps that integrate with Xuv 500 Sense. */
data class StreamingApp(
    val id: String,
    val name: String,
    val pkg: String,
    val tagline: String,
    val accentHex: Long,
    val installed: Boolean = false,
    val active: Boolean = false,
    val icon: Drawable? = null,
)

/** Live state reported by the active phone media session. */
data class StreamingNowPlaying(
    val accessGranted: Boolean = false,
    val packageName: String? = null,
    val appName: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val playing: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val art: Bitmap? = null,
    val activePackages: List<String> = emptyList(),
) {
    val hasSession: Boolean get() = packageName != null && (!title.isNullOrBlank() || playing)
}

/** Catalog + real Android MediaSessionManager / AudioManager control bridge. */
object StreamingBridge {
    val CATALOG = listOf(
        StreamingApp("spotify", "Spotify", "com.spotify.music", "Music & podcasts", 0xFF1DB954),
        StreamingApp("ytmusic", "YouTube Music", "com.google.android.apps.youtube.music", "Songs, mixes & radio", 0xFFFF3B30),
        StreamingApp("apple", "Apple Music", "com.apple.android.music", "Lossless library", 0xFFFA2D48),
        StreamingApp("jiosaavn", "JioSaavn", "com.jio.media.jiobeats", "Indian hits & radio", 0xFF2BC5B4),
        StreamingApp("amazon", "Amazon Music", "com.amazon.mp3", "Prime & Unlimited", 0xFF00A8E1),
        StreamingApp("gaana", "Gaana", "com.gaana", "Bollywood & regional", 0xFFE72C30),
        StreamingApp("wynk", "Wynk Music", "com.bsbportal.music", "Songs & hellotunes", 0xFFED1C24),
        StreamingApp("soundcloud", "SoundCloud", "com.soundcloud.android", "Independent tracks", 0xFFFF5500),
        StreamingApp("pocketcasts", "Pocket Casts", "au.com.shiftyjelly.pocketcasts", "Podcasts", 0xFFF43E37),
        StreamingApp("audible", "Audible", "com.audible.application", "Audiobooks", 0xFFF8991D),
    )

    private val _state = MutableStateFlow(StreamingNowPlaying())
    val state: StateFlow<StreamingNowPlaying> = _state.asStateFlow()

    @Volatile private var activeController: MediaController? = null
    @Volatile private var allControllers: List<MediaController> = emptyList()
    @Volatile private var preferredPkg: String? = null
    private val main = Handler(Looper.getMainLooper())

    fun component(context: Context) = ComponentName(context, MusicSessionService::class.java)

    fun hasAccess(context: Context): Boolean {
        val flat = runCatching {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        }.getOrNull().orEmpty()
        val cn = component(context)
        return flat.split(':').any { it.equals(cn.flattenToString(), true) || it.equals(cn.flattenToShortString(), true) }
    }

    fun openAccessSettings(context: Context): Boolean = runCatching {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    fun installedApps(context: Context): List<StreamingApp> {
        val pm = context.packageManager
        val activePkgs = _state.value.activePackages.toSet()
        return CATALOG.map { item ->
            val info = runCatching { pm.getApplicationInfo(item.pkg, 0) }.getOrNull()
            val icon = if (info != null) runCatching { pm.getApplicationIcon(item.pkg) }.getOrNull() else null
            item.copy(installed = info != null, active = item.pkg in activePkgs, icon = icon)
        }.sortedWith(compareByDescending<StreamingApp> { it.active }.thenByDescending { it.installed })
    }

    fun launchApp(context: Context, pkg: String): Boolean {
        val pm = context.packageManager
        val launch = pm.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launch != null) {
            preferredPkg = pkg
            val ok = runCatching { context.startActivity(launch); true }.getOrDefault(false)
            if (ok) refresh(context)
            return ok
        }
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrElse {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
        }
    }

    fun selectSession(context: Context, pkg: String) {
        preferredPkg = pkg
        allControllers.firstOrNull { it.packageName == pkg }?.let { ctrl ->
            activeController = ctrl
            publish(context, ctrl, allControllers)
        } ?: refresh(context)
    }

    fun refresh(context: Context) {
        val granted = hasAccess(context)
        if (!granted) {
            activeController = null
            allControllers = emptyList()
            _state.value = StreamingNowPlaying(accessGranted = false)
            return
        }
        val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        val sessions = runCatching { msm.getActiveSessions(component(context)) }.getOrDefault(emptyList())
        allControllers = sessions
        val chosen = pickBest(sessions)
        activeController = chosen
        publish(context, chosen, sessions)
    }

    private fun pickBest(sessions: List<MediaController>): MediaController? {
        if (sessions.isEmpty()) return null
        val playing = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        if (playing != null) return playing
        val pref = preferredPkg?.let { p -> sessions.firstOrNull { it.packageName == p } }
        return pref ?: sessions.firstOrNull()
    }

    internal fun onSessionsUpdated(context: Context, sessions: List<MediaController>) {
        allControllers = sessions
        val chosen = pickBest(sessions)
        activeController = chosen
        publish(context, chosen, sessions)
    }

    internal fun publish(context: Context, controller: MediaController?, sessions: List<MediaController> = allControllers) {
        val granted = hasAccess(context)
        val activePkgs = sessions.map { it.packageName }.distinct()
        if (controller == null) {
            _state.value = StreamingNowPlaying(accessGranted = granted, activePackages = activePkgs)
            return
        }
        val meta = controller.metadata
        val pb = controller.playbackState
        val pkg = controller.packageName
        val appLabel = CATALOG.firstOrNull { it.pkg == pkg }?.name
            ?: runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrNull()
            ?: pkg
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L
        val art = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val playing = pb?.state == PlaybackState.STATE_PLAYING
        val pos = pb?.position?.coerceAtLeast(0L) ?: 0L
        _state.value = StreamingNowPlaying(
            accessGranted = granted,
            packageName = pkg,
            appName = appLabel,
            title = title,
            artist = artist,
            album = album,
            playing = playing,
            positionMs = pos,
            durationMs = duration,
            art = art,
            activePackages = activePkgs,
        )
    }

    fun playPause(context: Context): Boolean {
        val ctrl = activeController
        if (ctrl != null) {
            val isPlaying = ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
            if (isPlaying) ctrl.transportControls.pause() else ctrl.transportControls.play()
            main.postDelayed({ refresh(context) }, 160)
            return true
        }
        val dispatched = dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        val pkg = preferredPkg
        if (!dispatched && pkg != null) return launchApp(context, pkg)
        return dispatched
    }

    fun skip(context: Context, forward: Boolean) {
        val ctrl = activeController
        if (ctrl != null) {
            if (forward) ctrl.transportControls.skipToNext() else ctrl.transportControls.skipToPrevious()
            main.postDelayed({ refresh(context) }, 220)
        } else {
            dispatchMediaKey(context, if (forward) KeyEvent.KEYCODE_MEDIA_NEXT else KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
    }

    fun seekTo(context: Context, positionMs: Long) {
        activeController?.transportControls?.seekTo(positionMs.coerceAtLeast(0L))
        main.postDelayed({ refresh(context) }, 120)
    }

    private fun dispatchMediaKey(context: Context, code: Int): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            true
        }.getOrDefault(false)
    }

    fun phoneVolumeFraction(context: Context): Float {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 0f
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    fun setPhoneVolumeFraction(context: Context, fraction: Float) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (fraction.coerceIn(0f, 1f) * max).toInt()
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    fun formatMs(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        return "%d:%02d".format(total / 60L, total % 60L)
    }
}

/** Keeps live track info, album art and transport controls synced from Spotify, YouTube Music, Apple Music and more. */
class MusicSessionService : NotificationListenerService() {
    private var msm: MediaSessionManager? = null
    private val tracked = mutableMapOf<MediaController, MediaController.Callback>()
    private val main = Handler(Looper.getMainLooper())

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        syncCallbacks(controllers.orEmpty())
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        runCatching {
            val cn = StreamingBridge.component(this)
            msm?.addOnActiveSessionsChangedListener(sessionsListener, cn, main)
            syncCallbacks(msm?.getActiveSessions(cn).orEmpty())
        }
    }

    private fun syncCallbacks(controllers: List<MediaController>) {
        val keep = controllers.toSet()
        val remove = tracked.keys.filter { it !in keep }
        remove.forEach { ctrl ->
            tracked.remove(ctrl)?.let { runCatching { ctrl.unregisterCallback(it) } }
        }
        controllers.forEach { ctrl ->
            if (ctrl !in tracked) {
                val cb = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()
                    override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
                    override fun onSessionDestroyed() = refresh()
                }
                runCatching { ctrl.registerCallback(cb, main) }
                tracked[ctrl] = cb
            }
        }
        StreamingBridge.onSessionsUpdated(this, controllers)
    }

    private fun refresh() {
        runCatching {
            val cn = StreamingBridge.component(this)
            syncCallbacks(msm?.getActiveSessions(cn).orEmpty())
        }
    }

    override fun onListenerDisconnected() {
        clear()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        clear()
        super.onDestroy()
    }

    private fun clear() {
        runCatching { msm?.removeOnActiveSessionsChangedListener(sessionsListener) }
        tracked.forEach { (ctrl, cb) -> runCatching { ctrl.unregisterCallback(cb) } }
        tracked.clear()
        StreamingBridge.refresh(this)
    }
}
