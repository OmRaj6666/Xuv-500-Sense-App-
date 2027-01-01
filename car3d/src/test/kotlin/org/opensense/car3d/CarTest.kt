package org.opensense.car3d

import java.io.File
import java.nio.ByteBuffer
import java.util.Base64
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.*

class CarTest {
    private fun settle(motion: Motion) { repeat(400) { if (!motion.step(1 / 60f)) return }; fail("never came to rest") }

    @Test fun motionArrivesExactlyAndNeverOvershoots() {
        val motion = Motion(Shot.CAR.pose()); motion.go(Shot.CLIMATE.pose(), 900)
        val from = motion.now[Pose.GLASS]; var before = from
        while (motion.step(1 / 60f)) { assertTrue(motion.now[Pose.GLASS] >= before - 1e-4f && motion.now[Pose.GLASS] <= 1.0001f); before = motion.now[Pose.GLASS] }
        assertEquals(Shot.CLIMATE.pose(), motion.now)
    }
    @Test fun slowFramesDoNotUpsetIt() {
        val motion = Motion(Shot.CAR.pose()); motion.go(Shot.DRIVE.pose())
        repeat(60) { motion.step(.05f); assertTrue(motion.now.values.all { it.isFinite() && abs(it) < 100 }) }
        assertEquals(motion.target, motion.now)
    }
    @Test fun turnsTheShortWayRound() {
        val motion = Motion(Shot.DRIVE.pose()); motion.go(Shot.wheel(Tyre.REAR_LEFT, Window.PHONE))
        assertTrue(abs(motion.target[Pose.ROUND] - motion.now[Pose.ROUND]) <= PI)
        settle(motion)
    }
    @Test fun redirectingKeepsTheSpeed() {
        val motion = Motion(Shot.CAR.pose()); motion.go(Shot.GARAGE.pose()); repeat(12) { motion.step(1 / 60f) }
        val before = motion.now[Pose.ROUND]; motion.go(Shot.CAR.pose()); motion.step(1 / 60f)
        assertTrue(motion.now[Pose.ROUND] > before, "carries on a moment before turning back")
        settle(motion)
    }
    @Test fun everyShotKeepsTheWholeCarInFrontOfTheCamera() {
        for (window in Window.entries) for (shot in Shot.entries) {
            val (w, h) = SIZES.getValue(window)
            val camera = Camera(shot.pose(window), w, h)
            Pin.entries.forEach { pin -> val (x, y) = camera.place(pin); assertTrue(x.isFinite() && y.isFinite(), "$shot $window $pin") }
        }
    }
    @Test fun partsUnderTheBodyAreWellFormed() = Solids.ALL.forEach { make -> val s = make(); val v = s.vertices(); val i = s.indices(); val count = v.size / 6
        assertTrue(v.all { it.isFinite() } && i.size % 3 == 0 && i.all { it in 0 until count }); for (k in 0 until count) { assertTrue(v[k * 6] * 3 in -2.3f..2.3f && v[k * 6 + 1] * 3 in 0f..1.2f && abs(v[k * 6 + 2] * 3) < .95f, "inside the body") } }
    /** The engine is built only when a screen looks inside, or the everyday screens would pay for it. */
    @Test fun theyAreDrawnOnlyWhenTheBodyIsClear() { val gl = RecordingGl(); val renderer = Renderer(gl) { File("src/main/assets/$it").inputStream() }; gl.take()
        fun draws(pose: Pose): Int { renderer.draw(pose, Camera(pose, 390, 844), 0f, 0f, false); return Regex("\\[\"draw\"").findAll(gl.take()).count() }
        val plain = draws(Shot.CLIMATE.pose()); assertEquals(plain + 4, draws(Shot.HEALTH.pose())) }
    /** Writes every drawing call, so the same pictures can be drawn in a desktop browser and looked at. Run with -PrecordCar=folder. */
    @Test fun recordForBrowser() {
        val folder = System.getProperty("car.record")?.let(::File) ?: return
        folder.mkdirs()
        val gl = RecordingGl(); val renderer = Renderer(gl) { File("src/main/assets/$it").inputStream() }
        renderer.warm(); File(folder, "setup.json").writeText(gl.take())
        val extras = mapOf<String, Pose.() -> Unit>(
            "CLIMATE" to { this[Pose.FAN] = .5f }, "DOORS" to { open(Part.FRONT_RIGHT, .85f) }, "NAME" to { open(Part.TAILGATE, .8f) }, "DRIVE" to { this[Pose.SPEED] = 46f }, "CAR" to { glow(Tyre.REAR_RIGHT) }, "HEALTH_HOT" to { fault(Organ.ENGINE, stop = true) })
        for (window in Window.entries) for (shot in Shot.entries) {
            val (w, h) = SIZES.getValue(window)
            val pose = shot.pose(window).apply { extras[shot.name]?.invoke(this) }
            renderer.draw(pose, Camera(pose, w, h), 1.2f, 0f, true)
            File(folder, "$window-$shot.json").writeText(gl.take())
        }
        for (tyre in Tyre.entries) { val pose = Shot.wheel(tyre, Window.PHONE).apply { glow(tyre) }; renderer.draw(pose, Camera(pose, 390, 844), 1.2f, 0f, true); File(folder, "PHONE-WHEEL_$tyre.json").writeText(gl.take()) }
        val hot = Shot.CAR.pose().apply { this[Pose.GLASS] = .55f; this[Pose.DEEP] = .8f; light(Organ.ENGINE); fault(Organ.ENGINE, stop = true) }; renderer.draw(hot, Camera(hot, 390, 844), 1.2f, 0f, true); File(folder, "PHONE-CAR_HOT.json").writeText(gl.take())
        listOf(Window.PHONE_SIDEWAYS to -.31f, Window.TABLET_SIDEWAYS to -.37f).forEach { (w, x) -> val dial = Shot.DRIVE.pose(w).apply { this[Pose.SHIFT_X] = x }; val (width, height) = if (w == Window.PHONE_SIDEWAYS) 844 to 390 else 1280 to 800; renderer.draw(dial, Camera(dial, width, height), 1.2f, 0f, true); File(folder, "$w-DRIVE_DIAL.json").writeText(gl.take()) }
        val day = Shot.CAR.pose().apply { this[Pose.DAYLIGHT] = 1f }; renderer.draw(day, Camera(day, 390, 844), 1.2f, 0f, true); File(folder, "PHONE-DAY.json").writeText(gl.take())
    }
    private companion object { val SIZES = mapOf(Window.PHONE to (390 to 844), Window.PHONE_SIDEWAYS to (844 to 390), Window.TABLET to (834 to 1194), Window.TABLET_SIDEWAYS to (1194 to 834)) }
}

private class RecordingGl : Gl {
    private val calls = StringBuilder(); private var ids = 0; private val uniforms = ArrayList<String>()
    fun take() = "[" + calls.toString().trimEnd(',', '\n') + "]".also { calls.clear() }
    private fun call(name: String, vararg args: Any) { calls.append("[\"$name\"").also { args.forEach { a -> calls.append(',').append(a) } }.append("],\n") }
    private fun text(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
    private fun data(b: ByteBuffer) = ByteArray(b.remaining()).also { b.duplicate().get(it) }.let { "\"" + Base64.getEncoder().encodeToString(it) + "\"" }
    override fun program(vertex: String, fragment: String) : Int { ids++; call("program", ids, text(vertex), text(fragment)); return ids }
    override fun uniform(program: Int, name: String): Int { uniforms += name; call("uniform", uniforms.size - 1, program, text(name)); return uniforms.size - 1 }
    override fun mesh(vertices: ByteBuffer, attributes: List<IntArray>, indices: ByteBuffer): Int { ids++; call("mesh", ids, data(vertices), attributes.joinToString(",", "[", "]") { it.joinToString(",", "[", "]") }, data(indices)); return ids }
    override fun paint(program: Int, location: Int, values: FloatArray, size: Int) = call("paint", program, location, values.joinToString(",", "[", "]"), size)
    override fun use(program: Int) = call("use", program)
    override fun set(location: Int, value: Float) = call("f", location, value)
    override fun set(location: Int, value: Int) = call("i", location, value)
    override fun set3(location: Int, x: Float, y: Float, z: Float) = call("f3", location, x, y, z)
    override fun setAll(location: Int, values: FloatArray) = call("fv", location, values.joinToString(",", "[", "]"))
    override fun setMatrix(location: Int, value: FloatArray) = call("m", location, value.joinToString(",", "[", "]"))
    override fun draw(mesh: Int, first: Int, count: Int, wide: Boolean) = call("draw", mesh, first, count, if (wide) 1 else 0)
    override fun enable(what: Int, on: Boolean) = call("enable", what, if (on) 1 else 0)
    override fun cullFace(face: Int) = call("cull", face)
    override fun writeDepth(on: Boolean) = call("depth", if (on) 1 else 0)
    override fun blendOver() = call("blend")
    override fun viewport(width: Int, height: Int) = call("viewport", width, height)
    override fun clear(mask: Int) = call("clear", mask)
}
