package org.opensense.car3d

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/**
 * Draws one picture of the car. The look is the one approved in the mockups.
 * Shading is what costs time on a phone, not triangles, so each part of the picture has its own small program and nothing is drawn that cannot be seen.
 */
class Renderer(private val gl: Gl, asset: (String) -> InputStream) {
    private class Program(gl: Gl, vertex: String, fragment: String, names: String) {
        val id = gl.program(vertex, fragment)
        private val places = names.split(' ').associateWith { gl.uniform(id, it) }
        operator fun get(name: String) = places.getValue(name)
    }
    private class Mesh(val id: Int, val count: Int, val wide: Boolean)

    private fun text(name: String, asset: (String) -> InputStream) = asset("car/$name").use { it.readBytes().decodeToString() }
    private val vertex = text("car.vert", asset); private val fragment = text("car.frag", asset)
    /** One of the small programs inside car.frag; the file says what each name stands for. */
    private fun car(vararg names: String) = Program(gl, vertex, "#version 300 es\n" + names.joinToString("") { "#define $it\n" } + fragment,
        "uVP uM uFlip uEye uPaint uWarn uAir uLow uHigh uKind uPart uOpen uHot uHead uTail uTurn uGhost uLight uT uWheelHot uCabin uScreen uDeep uGlow uGlowK")
    private val cabin = car("CABIN"); private val details = car("PARTS")
    /** The body while everything is shut, which is nearly always. */
    private val sides = car("OUTSIDE", "SHUT", "NO_LAMPS"); private val ends = car("OUTSIDE", "SHUT"); private val mirrored = car("MIRRORED", "SHUT"); private val inside = car("INSIDE", "SHUT")
    /** The body with a door open or glowing. Made when first needed, or by [warm]. */
    private val outsideOpen by lazy(LazyThreadSafetyMode.NONE) { car("OUTSIDE") }
    private val mirroredOpen by lazy(LazyThreadSafetyMode.NONE) { car("MIRRORED") }
    private val insideOpen by lazy(LazyThreadSafetyMode.NONE) { car("INSIDE") }
    /** Gets the rarer programs ready once the first picture is up, so that the first door to open does not hold it. */
    fun warm() { outsideOpen; mirroredOpen; insideOpen; organs }
    init {
        val lights = Program(gl, text("studio.vert", asset), text("studio.frag", asset), "uBlur")
        gl.paint(lights.id, lights["uBlur"], floatArrayOf(.02f, .26f, .35f), 256) // clear coat, metallic paint, dull surfaces
    }
    private val floor = Program(gl, text("ground.vert", asset), text("ground.frag", asset), "uVP uLight uHead uTail uMove uT")
    private val breeze = Program(gl, text("air.vert", asset), text("air.frag", asset), "uVP uEye uAir uFan uT")
    private val plateProgram by lazy(LazyThreadSafetyMode.NONE) { Program(gl, text("plate.vert", asset), text("plate.frag", asset), "uVP uM uTex uLight uGhost") }
    private val frontPlate by lazy(LazyThreadSafetyMode.NONE) { plateMesh(front = true) }
    private val rearPlate by lazy(LazyThreadSafetyMode.NONE) { plateMesh(front = false) }
    private var plateTex = 0
    /** Updates or clears the 3D number plate texture shown on both front bumper and rear tailgate. */
    fun setPlate(rgba: ByteArray?, width: Int, height: Int) {
        if (plateTex != 0) { gl.deleteTexture(plateTex); plateTex = 0 }
        if (rgba != null && width > 0 && height > 0) plateTex = gl.uploadTexture2D(rgba, width, height)
    }
    /** Builds a gently curved number plate quad matching the exact XUV500 SDF bumper/tailgate surface. */
    private fun plateMesh(front: Boolean): Mesh {
        val segs = 6; val halfW = .242f; val centerY = if (front) .621f else .785f; val halfH = if (front) .043f else .048f
        val baseX = if (front) 2.253f else -2.275f; val curve = if (front) -.010f else .003f
        val verts = ArrayList<Float>(); val idx = ArrayList<Int>()
        for (i in 0..segs) {
            val u = i / segs.toFloat()
            // Standing in front looking -x: left is +z. Standing behind looking +x: left is -z.
            val z = if (front) halfW * (1f - 2f * u) else halfW * (2f * u - 1f)
            val normZ = z / halfW
            val x = baseX + curve * normZ * normZ
            verts += listOf(x, centerY + halfH, z, u, 0f)
            verts += listOf(x, centerY - halfH, z, u, 1f)
            if (i < segs) { val o = i * 2; idx += listOf(o, o + 1, o + 2, o + 2, o + 1, o + 3) }
        }
        return floats(listOf(intArrayOf(0, 3, Gl.FLOAT, 0, 20, 0), intArrayOf(1, 2, Gl.FLOAT, 0, 20, 12)), verts.toFloatArray(), idx.toIntArray())
    }
    private val parts: Map<String, Mesh> = asset("car/car.mesh").use { read(it.readBytes()) }
    private val ground: Mesh
    private val front: Mesh
    private val rear: Mesh
    /** What is under the body. Built when a screen first looks inside. */
    private val organs by lazy(LazyThreadSafetyMode.NONE) { Solids.ALL.map { s -> val shape = s(); floats(listOf(intArrayOf(0, 3, Gl.FLOAT, 0, 24, 0), intArrayOf(1, 2, Gl.FLOAT, 0, 24, 12), intArrayOf(2, 1, Gl.FLOAT, 0, 24, 20)), shape.vertices(), shape.indices()) } }

    private fun read(all: ByteArray): Map<String, Mesh> {
        val data = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN)
        return (0 until data.int).associate {
            val name = ByteArray(8).also(data::get).decodeToString().trimEnd('\u0000')
            val count = data.int; val wide = data.int == 1
            val vertices = bytes(data.int); val indices = bytes(data.int)
            for (target in listOf(vertices, indices)) {
                target.put(ByteBuffer.wrap(all, data.position(), target.capacity())).flip(); data.position(data.position() + target.capacity())
            }
            name to Mesh(gl.mesh(vertices, listOf(intArrayOf(0, 3, Gl.SHORT, 1, 12, 0), intArrayOf(1, 2, Gl.SHORT, 1, 12, 6), intArrayOf(2, 1, Gl.UNSIGNED_BYTE, 1, 12, 10)), indices), count, wide)
        }
    }
    private fun floats(attributes: List<IntArray>, vertices: FloatArray, indices: IntArray): Mesh {
        val v = bytes(vertices.size * 4); v.asFloatBuffer().put(vertices); val i = bytes(indices.size * 4); i.asIntBuffer().put(indices)
        return Mesh(gl.mesh(v, attributes, i), indices.size, true)
    }
    init {
        ground = floats(listOf(intArrayOf(0, 3, Gl.FLOAT, 0, 12, 0)), floatArrayOf(-7f, .004f, -5f, 7f, .004f, -5f, 7f, .004f, 5f, -7f, .004f, 5f), intArrayOf(0, 1, 2, 0, 2, 3))
        front = frontAir(); rear = rearAir()
    }
    /** Streams of air from the dashboard back between the front seats, mirrored left and right. */
    private fun frontAir() = ribbons(listOf(floatArrayOf(.66f, 1.06f, .62f, .55f), floatArrayOf(.66f, 1.08f, .20f, .28f), floatArrayOf(.66f, 1.10f, .10f, .42f), floatArrayOf(.62f, .62f, .40f, .45f)).map { (x, y, z, spread) ->
        { s: Float -> floatArrayOf(x - (1.35f + .2f * z) * s, y + .16f * sin(s * 3f) - .22f * s * s, z + (spread - z) * .7f * sin(s * 2.1f)) } })
    /** The rear blower serves only the third row: from the pillars beside it, down and across its two seats. */
    private fun rearAir() = ribbons(listOf(
        listOf(-.98f, 1.30f, .72f, -1.12f, 1.46f, .40f, -1.66f, 1.00f, .16f), listOf(-.98f, 1.24f, .73f, -1.16f, 1.32f, .50f, -1.72f, .90f, .32f),
        listOf(-.98f, 1.18f, .74f, -1.24f, 1.18f, .58f, -1.76f, .78f, .46f)).map { p ->
        { s: Float -> FloatArray(3) { i -> (1 - s) * (1 - s) * p[i] + 2 * s * (1 - s) * p[3 + i] + s * s * p[6 + i] } } })
    private fun ribbons(lanes: List<(Float) -> FloatArray>): Mesh {
        val vertices = ArrayList<Float>(); val indices = ArrayList<Int>()
        for (side in listOf(1f, -1f)) for (lane in lanes) for (i in 0..28) {
            val s = i / 28f; val p = lane(s); val q = lane(s + .01f); val first = vertices.size / 8
            for (edge in listOf(-1f, 1f)) vertices += listOf(p[0], p[1], side * p[2], q[0] - p[0], q[1] - p[1], side * (q[2] - p[2]), s, edge)
            if (i < 28) indices += listOf(first, first + 1, first + 2, first + 2, first + 1, first + 3)
        }
        return floats(listOf(intArrayOf(0, 3, Gl.FLOAT, 0, 32, 0), intArrayOf(1, 3, Gl.FLOAT, 0, 32, 12), intArrayOf(2, 2, Gl.FLOAT, 0, 32, 24)), vertices.toFloatArray(), indices.toIntArray())
    }

    private val open = FloatArray(6); private val hot = FloatArray(6)
    private var shut = true
    private val low = FloatArray(3); private val high = FloatArray(3)
    /** @param seconds a running clock; @param roll how far the wheels have turned; @param blink whether the hazard lamps are lit right now. */
    fun draw(pose: Pose, camera: Camera, seconds: Float, roll: Float, blink: Boolean) {
        val now = Now(pose, camera, seconds, roll, pose.hazards && blink)
        pose.values.copyInto(open, 0, Pose.OPEN, Pose.HOT); pose.values.copyInto(hot, 0, Pose.HOT, Pose.WHEEL)
        for (i in 0..2) { low[i] = DARK_LOW[i] + (DAY_LOW[i] - DARK_LOW[i]) * pose[Pose.DAYLIGHT]; high[i] = DARK_HIGH[i] + (DAY_HIGH[i] - DARK_HIGH[i]) * pose[Pose.DAYLIGHT] }
        shut = open.all { it <= .004f } && hot.all { it <= 0f }
        gl.viewport(camera.width, camera.height); gl.writeDepth(true); gl.clear(Gl.COLOR or Gl.DEPTH); gl.blendOver()
        // Seen from high above, the floor shows no reflection.
        if (pose[Pose.UP] < 1.1f) {
            begin(details, now, mirror = true); wheels(now, mirror = true)
            gl.enable(Gl.CULL_FACE, true); gl.cullFace(Gl.FRONT)
            (if (shut) mirrored else mirroredOpen).let { begin(it, now, mirror = true); shell(it, "faint") }
            begin(details, now, mirror = true); mirrors()
            gl.clear(Gl.DEPTH)
        }
        gl.enable(Gl.DEPTH_TEST, false); gl.enable(Gl.CULL_FACE, false)
        gl.use(floor.id); gl.setMatrix(floor["uVP"], camera.matrix); gl.set(floor["uLight"], pose[Pose.DAYLIGHT]); gl.set(floor["uHead"], pose[Pose.HEADLAMPS]); gl.set(floor["uTail"], pose[Pose.TAIL_LAMPS])
        gl.set(floor["uMove"], (pose[Pose.SPEED] / 30f).coerceIn(0f, 1f)); gl.set(floor["uT"], roll * .12f)
        gl.draw(ground.id, 0, ground.count, true)

        val glass = pose[Pose.GLASS]
        // Before the seats, which are nearly clear then: what is drawn first shows through.
        if (pose[Pose.DEEP] > .02f) { begin(details, now); Organ.entries.dropLast(1).forEach { o -> glow(now, o); gl.set(details["uKind"], 8); gl.setMatrix(details["uM"], STILL); val m = organs[o.ordinal]; gl.draw(m.id, 0, m.count, true) } }
        begin(cabin, now); put(cabin, "cabin")
        begin(details, now); put(details, "steer", 4); glow(now, Organ.BRAKES); wheels(now, mirror = false)
        gl.enable(Gl.CULL_FACE, true)
        if (glass < .98f) { gl.cullFace(Gl.FRONT); (if (shut) inside else insideOpen).let { begin(it, now); shell(it, "faint") } }
        if (glass > .02f && (pose[Pose.FAN] > .01f || pose[Pose.REAR] > .01f)) {
            gl.writeDepth(false); gl.enable(Gl.CULL_FACE, false); gl.use(breeze.id)
            gl.setMatrix(breeze["uVP"], camera.matrix); gl.set3(breeze["uEye"], camera.eye[0], camera.eye[1], camera.eye[2]);
            stream(front, pose, pose[Pose.FAN] * glass, 0f, seconds); stream(rear, pose, pose[Pose.REAR] * glass, .1f, seconds)
            gl.writeDepth(true); gl.enable(Gl.CULL_FACE, true)
        }
        gl.cullFace(Gl.BACK)
        if (shut) { begin(ends, now); put(ends, "ends"); begin(sides, now); put(sides, "sides") }
        else { begin(outsideOpen, now); shell(outsideOpen, "sides", "ends") }
        begin(details, now); mirrors()
        if (plateTex != 0 && pose[Pose.DEEP] < .5f && pose[Pose.UP] < 1.2f) {
            gl.enable(Gl.CULL_FACE, false); gl.enable(Gl.DEPTH_TEST, true); gl.use(plateProgram.id)
            gl.bindTexture2D(1, plateTex)
            gl.set(plateProgram["uTex"], 1)
            gl.setMatrix(plateProgram["uVP"], camera.matrix)
            gl.set(plateProgram["uLight"], pose[Pose.DAYLIGHT])
            gl.set(plateProgram["uGhost"], pose[Pose.GLASS])
            gl.setMatrix(plateProgram["uM"], STILL)
            gl.draw(frontPlate.id, 0, frontPlate.count, true)
            gl.setMatrix(plateProgram["uM"], if (open[4] > .004f) HINGES[4].turned(open[4]) else STILL)
            gl.draw(rearPlate.id, 0, rearPlate.count, true)
        }
        gl.enable(Gl.CULL_FACE, false)
    }
    /** @param pale how much lighter than the air from the dashboard, so the two can be told apart. */
    private fun stream(mesh: Mesh, pose: Pose, strength: Float, pale: Float, seconds: Float) { if (strength <= .01f) return
        gl.set3(breeze["uAir"], pose[Pose.AIR] + (1f - pose[Pose.AIR]) * pale, pose[Pose.AIR + 1] + (1f - pose[Pose.AIR + 1]) * pale, pose[Pose.AIR + 2] + (1f - pose[Pose.AIR + 2]) * pale)
        gl.set(breeze["uFan"], strength); gl.set(breeze["uT"], seconds); gl.draw(mesh.id, 0, mesh.count, true) }
    /** Ice while well; amber, or red for what the car must stop for, with a slow pulse. */
    private fun glow(now: Now, organ: Organ) { val p = now.pose; val bad = p[Pose.BAD + organ.ordinal]; val stop = p[Pose.STOP]
        fun mix(good: Float, wrong: Float) = good + (wrong - good) * bad
        gl.set3(details["uGlow"], mix(.30f, 1f), mix(.66f, .50f - .36f * stop), mix(1f, .10f - .02f * stop)); gl.set(details["uGlowK"], p[Pose.GLOW + organ.ordinal] * (1 + bad * .9f * (.8f + .2f * sin(now.seconds * 2.6f)))) }
    private class Now(val pose: Pose, val camera: Camera, val seconds: Float, val roll: Float, val turn: Boolean)

    private fun begin(p: Program, now: Now, mirror: Boolean = false) {
        val pose = now.pose; val eye = now.camera.eye
        gl.use(p.id); gl.enable(Gl.DEPTH_TEST, true)
        gl.setMatrix(p["uVP"], now.camera.matrix); gl.set3(p["uEye"], eye[0], eye[1], eye[2]); gl.set(p["uFlip"], if (mirror) -1f else 1f)
        gl.set3(p["uPaint"], pose[Pose.PAINT], pose[Pose.PAINT + 1], pose[Pose.PAINT + 2]); gl.set3(p["uAir"], pose[Pose.AIR], pose[Pose.AIR + 1], pose[Pose.AIR + 2]); gl.set3(p["uWarn"], 1f, .47f, .10f)
        gl.set3(p["uLow"], low[0], low[1], low[2]); gl.set3(p["uHigh"], high[0], high[1], high[2])
        gl.setAll(p["uOpen"], open); gl.setAll(p["uHot"], hot); gl.set(p["uPart"], -1)
        gl.set(p["uHead"], pose[Pose.HEADLAMPS]); gl.set(p["uTail"], pose[Pose.TAIL_LAMPS]); gl.set(p["uTurn"], if (now.turn) 1f else 0f)
        gl.set(p["uGhost"], pose[Pose.GLASS]); gl.set(p["uCabin"], pose[Pose.GLASS]); gl.set(p["uLight"], pose[Pose.DAYLIGHT]); gl.set(p["uT"], now.seconds)
        gl.set(p["uScreen"], pose[Pose.SCREEN]); gl.set(p["uWheelHot"], 0f); gl.set(p["uDeep"], pose[Pose.DEEP]); gl.set(p["uGlowK"], 0f)
    }
    private fun put(p: Program, name: String, kind: Int = 0, place: FloatArray = STILL, first: Int = 0, count: Int = parts.getValue(name).count) {
        val mesh = parts.getValue(name)
        gl.set(p["uKind"], kind); gl.setMatrix(p["uM"], place); gl.draw(mesh.id, first, count, mesh.wide)
    }
    /** The body, then each opening that is not shut, turned on its hinges. */
    private fun shell(p: Program, vararg shapes: String) {
        shapes.forEach { put(p, it) }
        for (i in open.indices) if (open[i] > .004f) { val place = HINGES[i].turned(open[i]); gl.set(p["uPart"], i); shapes.forEach { put(p, it, 0, place) }; gl.set(p["uPart"], -1) }
    }
    private fun mirrors() {
        val half = parts.getValue("mirror").count / 2
        for (i in 0..1) put(details, "mirror", 7, if (open[i] > .004f) HINGES[i].turned(open[i]) else STILL, (1 - i) * half, half)
    }
    private fun wheels(now: Now, mirror: Boolean) {
        gl.enable(Gl.CULL_FACE, false)
        val c = cos(-now.roll); val s = sin(-now.roll)
        for (tyre in Tyre.entries) {
            val x = if (tyre.ordinal < 2) 1.40f else -1.30f; val side = if (tyre.ordinal % 2 == 1) 1f else -1f
            if (!mirror) put(details, "well", 5, floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, side, 0f, x, AXLE, 0f, 1f))
            val turned = floatArrayOf(c, s, 0f, 0f, -s, c, 0f, 0f, 0f, 0f, side, 0f, x, AXLE, side * .812f, 1f)
            gl.set(details["uWheelHot"], now.pose[Pose.WHEEL + tyre.ordinal]); put(details, "tyre", 1, turned); put(details, "rim", 2, turned)
        }
        gl.set(details["uWheelHot"], 0f)
    }

    private class Hinge(val x: Float, val y: Float, val z: Float, val upright: Boolean, val swing: Float) {
        fun turned(amount: Float): FloatArray {
            val c = cos(swing * amount); val s = sin(swing * amount)
            val r = if (upright) floatArrayOf(c, 0f, -s, 0f, 1f, 0f, s, 0f, c) else floatArrayOf(c, s, 0f, -s, c, 0f, 0f, 0f, 1f)
            return floatArrayOf(r[0], r[1], r[2], 0f, r[3], r[4], r[5], 0f, r[6], r[7], r[8], 0f,
                x - (r[0] * x + r[3] * y + r[6] * z), y - (r[1] * x + r[4] * y + r[7] * z), z - (r[2] * x + r[5] * y + r[8] * z), 1f)
        }
    }
    private companion object {
        const val AXLE = .372f
        /** The studio's walls near the floor and overhead, at night and by day. */
        val DARK_LOW = floatArrayOf(.020f, .022f, .024f); val DAY_LOW = floatArrayOf(.50f, .51f, .51f)
        val DARK_HIGH = floatArrayOf(.050f, .055f, .062f); val DAY_HIGH = floatArrayOf(.86f, .87f, .88f)
        val STILL = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        val HINGES = listOf(Hinge(.82f, 0f, -.90f, true, -1.12f), Hinge(.82f, 0f, .90f, true, 1.12f), Hinge(-.262f, 0f, -.90f, true, -1.12f),
            Hinge(-.262f, 0f, .90f, true, 1.12f), Hinge(-1.94f, 1.625f, 0f, false, -1.20f), Hinge(.97f, 1.12f, 0f, false, .90f))
    }
}

/** Where the camera is for one picture, and where points on the car land in the window. */
class Camera(pose: Pose, val width: Int, val height: Int) {
    val eye: FloatArray
    val matrix: FloatArray
    init {
        val shape = width / height.toFloat(); val f = 1f / tan(FIELD / 2)
        val distance = max(pose[Pose.DISTANCE] * max(1f, 1.42f / shape) / pose[Pose.ZOOM], .1f)
        val ce = cos(pose[Pose.UP]); val se = sin(pose[Pose.UP]); val ca = cos(pose[Pose.ROUND]); val sa = sin(pose[Pose.ROUND])
        val back = floatArrayOf(ca * ce, se, sa * ce); val right = floatArrayOf(sa, 0f, -ca)
        eye = FloatArray(3) { pose[Pose.LOOK_X + it] + back[it] * distance }
        val up = floatArrayOf(back[1] * right[2] - back[2] * right[1], back[2] * right[0] - back[0] * right[2], back[0] * right[1] - back[1] * right[0])
        fun along(a: FloatArray) = -(a[0] * eye[0] + a[1] * eye[1] + a[2] * eye[2])
        val view = floatArrayOf(right[0], up[0], back[0], 0f, right[1], up[1], back[1], 0f, right[2], up[2], back[2], 0f, along(right), along(up), along(back), 1f)
        val near = .5f; val far = 140f
        val lens = floatArrayOf(f / shape, 0f, 0f, 0f, 0f, f, 0f, 0f, pose[Pose.SHIFT_X], pose[Pose.SHIFT_Y], (far + near) / (near - far), -1f, 0f, 0f, 2 * far * near / (near - far), 0f)
        matrix = FloatArray(16) { at -> (0..3).sumOf { k -> (lens[k * 4 + at % 4] * view[at / 4 * 4 + k]).toDouble() }.toFloat() }
    }
    /** @return x and y as fractions of the window, from the top left. */
    fun place(pin: Pin): Pair<Float, Float> {
        fun row(i: Int) = matrix[i] * pin.x + matrix[4 + i] * pin.y + matrix[8 + i] * pin.z + matrix[12 + i]
        return row(0) / row(3) * .5f + .5f to .5f - row(1) / row(3) * .5f
    }
    private companion object { const val FIELD = .44f }
}
