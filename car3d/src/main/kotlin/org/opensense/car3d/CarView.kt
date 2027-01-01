package org.opensense.car3d

import android.content.Context
import android.graphics.*
import android.opengl.*
import java.nio.ByteBuffer
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.TextureView
import kotlin.math.PI
import kotlin.math.sin

/**
 * The 3D car, transparent around the edges so it can sit over or under anything else.
 * It draws on its own thread, only while something moves, and lets go of the graphics memory when it leaves the screen.
 */
class CarView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    interface Listener {
        /** Called on the main thread after a picture reached the screen. */
        fun drawn(camera: Camera)
        /** This phone cannot draw the car. Show a still picture instead. */
        fun failed()
    }
    var listener: Listener? = null
    /** Follows Android's "Remove animations" setting: the car then changes at once and never plays on. */
    var still = false
    private val main = Handler(Looper.getMainLooper())
    private var painter: Painter? = null
    private var wanted = Shot.CAR.pose()
    private var active = true
    private var plateText = ""

    init { isOpaque = false; surfaceTextureListener = this }

    fun show(pose: Pose, millis: Int = 650, jump: Boolean = false) {
        wanted = pose.copy()
        painter?.let { p -> val copy = pose.copy(); p.post { p.aim(copy, millis, jump || still) } }
    }
    /** Shows the owner's registration plate on the 3D car's front bumper and rear tailgate. */
    fun setPlate(registration: String) {
        val clean = registration.trim().uppercase().replace(Regex("\\s+"), " ").take(16)
        if (clean == plateText) return
        plateText = clean
        painter?.let { p -> p.post { p.uploadPlate(clean) } }
    }
    /** Stops all drawing while another screen covers the car. */
    fun setActive(value: Boolean) { if (value != active) { active = value; painter?.let { p -> p.post { p.active = value; p.wake() } } } }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        painter = Painter(surface, width, height, wanted.copy(), active)
    }
    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) { painter?.let { p -> p.post { p.resize(width, height) } } }
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val p = painter ?: return true
        painter = null
        p.post { p.close(); surface.release() }
        return false // released above, once the drawing thread is done with it
    }

    private inner class Painter(private val surface: SurfaceTexture, private var width: Int, private var height: Int, start: Pose, var active: Boolean) : Choreographer.FrameCallback {
        private val thread = HandlerThread("car-3d", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
        private val handler = Handler(thread.looper)
        private val motion = Motion(start)
        private var display = EGL14.EGL_NO_DISPLAY; private var glContext = EGL14.EGL_NO_CONTEXT; private var window = EGL14.EGL_NO_SURFACE
        private var config: EGLConfig? = null
        private var renderer: Renderer? = null
        private var waiting = false; private var last = 0L; private var seconds = 1.2f; private var roll = 0f; private var dirty = true
        /** Share of the full sharpness used now, and while the car moves; the eye cannot see detail in something that moves. */
        private var sharp = 1f; private var late = 0; private var frames = 0; private var misfits = 0; private var warmed = false

        init { post { runCatching(::open).onFailure(::giveUp); wake() } }
        fun post(work: () -> Unit) { handler.post(work) }

        private fun open() {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2); check(EGL14.eglInitialize(display, version, 0, version, 1)) { "display" }
            config = listOf(4, 2, 0).firstNotNullOfOrNull(::choose) ?: error("no suitable display mode")
            glContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            check(glContext != EGL14.EGL_NO_CONTEXT) { "OpenGL ES 3 is missing" }
            surfaceUp()
            renderer = Renderer(DeviceGl()) { context.assets.open(it) }
            if (plateText.isNotEmpty()) uploadPlate(plateText)
        }
        fun uploadPlate(text: String) {
            val r = renderer ?: return
            if (text.isBlank()) { r.setPlate(null, 0, 0); dirty = true; wake(); return }
            val w = 512; val h = 104
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            // Metallic white plate face
            paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.rgb(245, 247, 250), Color.rgb(218, 224, 232), Shader.TileMode.CLAMP)
            c.drawRoundRect(2f, 2f, w - 2f, h - 2f, 10f, 10f, paint)
            paint.shader = null
            // Indian HSRP blue left band
            paint.color = Color.rgb(18, 72, 168)
            c.drawRoundRect(6f, 6f, 56f, h - 6f, 6f, 6f, paint)
            paint.color = Color.rgb(205, 218, 240)
            c.drawCircle(31f, 34f, 9f, paint)
            paint.color = Color.WHITE; paint.textAlign = Paint.Align.CENTER; paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 18f
            c.drawText("IND", 31f, 76f, paint)
            // Subtle dark outer frame
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 5f; paint.color = Color.rgb(28, 32, 38)
            c.drawRoundRect(3f, 3f, w - 3f, h - 3f, 10f, 10f, paint)
            // Registration text, auto-scaled to fit cleanly
            paint.style = Paint.Style.FILL; paint.color = Color.rgb(14, 16, 20)
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            var ts = 64f
            paint.textSize = ts
            val maxW = w - 82f
            while (ts > 26f && paint.measureText(text) > maxW) { ts -= 2f; paint.textSize = ts }
            val fm = paint.fontMetrics
            val baseline = h / 2f - (fm.ascent + fm.descent) / 2f
            c.drawText(text, 56f + (w - 60f) / 2f, baseline, paint)
            val buf = ByteBuffer.allocate(w * h * 4)
            bmp.copyPixelsToBuffer(buf)
            bmp.recycle()
            r.setPlate(buf.array(), w, h)
            dirty = true; wake()
        }
        private fun choose(samples: Int): EGLConfig? {
            val found = arrayOfNulls<EGLConfig>(1); val count = IntArray(1)
            EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_DEPTH_SIZE, 24,
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_SAMPLES, samples, EGL14.EGL_NONE), 0, found, 0, 1, count, 0)
            return found[0].takeIf { count[0] > 0 }
        }
        private fun wide(size: Int) = (size * sharp * minOf(1f, 2.5f / resources.displayMetrics.density)).toInt().coerceAtLeast(1)
        private fun sharpen(share: Float) { if (share != sharp) { sharp = share; misfits = 0; surface.setDefaultBufferSize(wide(width), wide(height)) } }
        private fun surfaceUp() {
            if (window != EGL14.EGL_NO_SURFACE) { EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); EGL14.eglDestroySurface(display, window) }
            surface.setDefaultBufferSize(wide(width), wide(height))
            window = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
            check(window != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(display, window, window, glContext)) { "surface" }
        }
        fun resize(w: Int, h: Int) { width = w; height = h; if (renderer != null) runCatching(::surfaceUp).onFailure(::giveUp); dirty = true; wake() }
        fun aim(pose: Pose, millis: Int, jump: Boolean) { if (jump) motion.jump(pose) else motion.go(pose, millis); dirty = true; wake() }
        fun wake() { if (!waiting && active && renderer != null) { waiting = true; last = 0L; Choreographer.getInstance().postFrameCallback(this) } }

        override fun doFrame(nanos: Long) {
            waiting = false
            val drawing = renderer ?: return
            if (!active) return
            val passed = if (last == 0L) 1 / 60f else (nanos - last) / 1e9f
            // An even rhythm looks smoother than a faster uneven one: 60 pictures a second while the car moves, about 40 while only the air or the lamps do.
            if (last != 0L && passed < (if (motion.resting) .023f else .0155f)) { next(); return }
            last = nanos
            val step = passed.coerceAtMost(.05f)
            val moving = motion.step(step); val now = motion.now
            val playing = !still && (now[Pose.SPEED] > .3f || (now[Pose.FAN] > .01f || now[Pose.REAR] > .01f) && now[Pose.GLASS] > .02f || now.hazards || (Pose.HOT until Pose.REAR).any { now[it] > .01f } || (Pose.BAD until Pose.SIZE).any { now[it] > .01f })
            if (moving || playing || dirty) {
                dirty = false
                sharpen(if (moving) inMotion else if (playing) maxOf(inMotion, .85f) else 1f)
                if (!still) { seconds += step; roll = (roll + step * now[Pose.SPEED] / 3.6f / .371f * .35f) % (2 * PI.toFloat() * 1000) }
                val size = IntArray(2); EGL14.eglQuerySurface(display, window, EGL14.EGL_WIDTH, size, 0); EGL14.eglQuerySurface(display, window, EGL14.EGL_HEIGHT, size, 1)
                val camera = Camera(now, size[0].coerceAtLeast(1), size[1].coerceAtLeast(1))
                try { drawing.draw(now, camera, seconds, roll, still || sin(seconds * 9) > 0) } catch (e: Exception) { giveUp(e); return }
                if (!EGL14.eglSwapBuffers(display, window)) { giveUp(IllegalStateException("swap ${EGL14.eglGetError()}")); return }
                main.post { listener?.drawn(camera) }
                if (moving) pace(passed) else { frames = 0; late = 0 }
                // A new sharpness arrives a picture or two later, so the last picture of a movement is drawn again until it fits.
                if (!moving && !playing && size[0] != wide(width)) { dirty = true; if (++misfits == 4) runCatching(::surfaceUp).onFailure(::giveUp) else if (misfits > 6) dirty = false }
                if (moving || playing || dirty) next()
                else { last = 0L; if (!warmed) { warmed = true; handler.postDelayed({ runCatching { renderer?.warm() } }, 400) } }
            }
        }
        private fun next() { waiting = true; Choreographer.getInstance().postFrameCallback(this) }
        /** Trades a little more sharpness for smoothness when this phone keeps missing pictures. */
        private fun pace(passed: Float) {
            if (inMotion <= .45f || ++frames < 6) return
            late = if (passed > .021f) late + 1 else maxOf(0, late - 1)
            if (late > 8) { inMotion *= .86f; late = 0; frames = 0 }
        }
        private fun giveUp(cause: Throwable) {
            Log.w("CarView", "The 3D car stopped: ${cause.message}")
            renderer = null; main.post { listener?.failed() }
        }
        fun close() {
            renderer = null
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window)
                if (glContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, glContext)
                EGL14.eglReleaseThread()
            }
            thread.quitSafely()
        }
    }
    private companion object { /** Kept for as long as the app runs, so a slower phone has to find its pace only once. */ @Volatile var inMotion = .72f }
}
