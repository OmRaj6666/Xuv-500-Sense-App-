package org.opensense.car3d

import kotlin.math.*

/** The simple shapes that stand for what is under the body: rounded boxes and cylinders, in metres. */
internal class Solids {
    private val vertices = ArrayList<Float>(); private val indices = ArrayList<Int>()
    /** Position, direction folded into two numbers, and how open the spot is to light, as the shader of the car expects. */
    private fun add(p: FloatArray, n: FloatArray) {
        val sum = abs(n[0]) + abs(n[1]) + abs(n[2]); var x = n[0] / sum; var y = n[1] / sum
        if (n[2] < 0) { val folded = (1 - abs(y)) * if (x < 0) -1 else 1; y = (1 - abs(x)) * if (y < 0) -1 else 1; x = folded }
        vertices += listOf(p[0] / 3, p[1] / 3, p[2] / 3, x, y, 1f)
    }
    private fun corner() = vertices.size / 6
    fun box(x: Float, y: Float, z: Float, halfX: Float, halfY: Float, halfZ: Float, round: Float) = apply {
        val middle = floatArrayOf(x, y, z); val half = floatArrayOf(halfX, halfY, halfZ)
        for (face in 0..5) { val a = face / 2; val u = (a + 1) % 3; val v = (a + 2) % 3; val first = corner()
            for (i in 0..STEPS) for (j in 0..STEPS) {
                val q = FloatArray(3); q[a] = if (face % 2 == 1) half[a] else -half[a]; q[u] = (i * 2f / STEPS - 1) * half[u]; q[v] = (j * 2f / STEPS - 1) * half[v]
                val core = FloatArray(3) { q[it].coerceIn(-half[it] + round, half[it] - round) }; val out = FloatArray(3) { q[it] - core[it] }; val length = sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2])
                add(FloatArray(3) { middle[it] + core[it] + out[it] / length * round }, FloatArray(3) { out[it] / length })
            }
            for (i in 0 until STEPS) for (j in 0 until STEPS) { val e = first + i * (STEPS + 1) + j; indices += listOf(e, e + 1, e + STEPS + 1, e + STEPS + 1, e + 1, e + STEPS + 2) } }
    }
    /** @param along 0, 1 or 2 for a cylinder lying along x, y or z. */
    fun tube(x: Float, y: Float, z: Float, radius: Float, half: Float, along: Int) = apply {
        val middle = floatArrayOf(x, y, z); val u = (along + 1) % 3; val v = (along + 2) % 3; val first = corner()
        fun rim(i: Int, side: Int, n: FloatArray?) { val t = i * 2 * PI.toFloat() / ROUND; val out = FloatArray(3).also { it[u] = cos(t); it[v] = sin(t) }; add(FloatArray(3) { middle[it] + out[it] * radius + if (it == along) side * half else 0f }, n ?: out) }
        for (i in 0..ROUND) { rim(i, -1, null); rim(i, 1, null) }
        for (i in 0 until ROUND) { val e = first + i * 2; indices += listOf(e, e + 1, e + 2, e + 2, e + 1, e + 3) }
        for (side in listOf(-1, 1)) { val n = FloatArray(3).also { it[along] = side.toFloat() }; val centre = corner(); add(FloatArray(3) { middle[it] + if (it == along) side * half else 0f }, n)
            for (i in 0..ROUND) { rim(i, side, n); if (i > 0) indices += listOf(centre, centre + i, centre + i + 1) } }
    }
    fun vertices() = vertices.toFloatArray()
    fun indices() = indices.toIntArray()
    companion object {
        private const val STEPS = 8; private const val ROUND = 28
        /** In the order of [Organ], without the brakes: those are the discs in the wheels. */
        val ALL: List<() -> Solids> = listOf(
            { Solids().box(1.42f, .60f, .02f, .17f, .17f, .30f, .04f).box(1.42f, .82f, .02f, .13f, .055f, .28f, .03f).box(1.42f, .895f, .02f, .085f, .028f, .24f, .02f).box(1.42f, .53f, -.44f, .15f, .13f, .14f, .06f)
                .tube(1.62f, .60f, .30f, .075f, .03f, 2).tube(1.60f, .78f, .30f, .045f, .03f, 2).apply { for (z in listOf(-.18f, -.05f, .08f, .21f)) tube(1.26f, .74f, z, .030f, .10f, 0) } },
            { Solids().box(1.18f, .80f, -.56f, .13f, .095f, .090f, .018f).tube(1.10f, .905f, -.56f, .017f, .018f, 1).tube(1.26f, .905f, -.56f, .017f, .018f, 1) },
            { Solids().box(-.72f, .40f, .10f, .34f, .105f, .42f, .06f).tube(-1.02f, .56f, .58f, .030f, .16f, 1) },
            { Solids().box(1.16f, .82f, .50f, .13f, .075f, .12f, .025f).tube(1.32f, .82f, .36f, .040f, .12f, 2) })
    }
}
