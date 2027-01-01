package org.opensense.car3d

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp

/** Everything about one picture of the car, as numbers that can all be eased from one picture to the next. */
class Pose(val values: FloatArray = FloatArray(SIZE), var hazards: Boolean = false) {
    init { require(values.size == SIZE) }
    operator fun get(channel: Int) = values[channel]
    operator fun set(channel: Int, value: Float) { values[channel] = value }
    fun copy() = Pose(values.copyOf(), hazards)
    fun with(change: Pose.() -> Unit) = copy().apply(change)
    fun open(part: Part, amount: Float, warn: Boolean = true) { values[OPEN + part.ordinal] = amount; values[HOT + part.ordinal] = if (warn && amount > 0) 1f else 0f }
    fun glow(tyre: Tyre, amount: Float = 1f) { values[WHEEL + tyre.ordinal] = amount }
    fun light(vararg organs: Organ) = Organ.entries.forEach { values[GLOW + it.ordinal] = if (it in organs) 1.25f else .12f }
    fun fault(organ: Organ, stop: Boolean) { values[BAD + organ.ordinal] = 1f; if (stop) values[STOP] = 1f }
    fun paint(r: Float, g: Float, b: Float) = put(PAINT, r, g, b)
    fun air(r: Float, g: Float, b: Float) = put(AIR, r, g, b)
    private fun put(at: Int, r: Float, g: Float, b: Float) { values[at] = r; values[at + 1] = g; values[at + 2] = b }
    /** The picture part way from this one to [other]. */
    fun towards(other: Pose, amount: Float) = Pose(FloatArray(SIZE) { values[it] + (other.values[it] - values[it]) * amount }, hazards)
    override fun equals(other: Any?) = other is Pose && hazards == other.hazards && values.contentEquals(other.values)
    override fun hashCode() = values.contentHashCode()

    companion object {
        /** Where the camera stands: round the car, up, how far, and the point it looks at. */
        const val ROUND = 0; const val UP = 1; const val DISTANCE = 2; const val LOOK_X = 3; const val LOOK_Y = 4; const val LOOK_Z = 5
        /** Where the car sits in the window, and how large. */
        const val SHIFT_X = 6; const val SHIFT_Y = 7; const val ZOOM = 8
        const val HEADLAMPS = 9; const val TAIL_LAMPS = 10; const val GLASS = 11; const val FAN = 12; const val SPEED = 13; const val DAYLIGHT = 14; const val SCREEN = 15
        const val PAINT = 16; const val AIR = 19; const val OPEN = 22; const val HOT = 28; const val WHEEL = 34
        /** Air for the third row, on its own switch in the car. */
        const val REAR = 38
        /** How clear the body and the seats are, so that what is under them shows; and whether a fault means stopping. */
        const val DEEP = 39; const val STOP = 40
        /** Light on each [Organ], and how far it has turned from fine to faulty. */
        const val GLOW = 41; const val BAD = 46; const val SIZE = 51
    }
}
/** In the order the shader numbers them. */
enum class Part { FRONT_LEFT, FRONT_RIGHT, REAR_LEFT, REAR_RIGHT, TAILGATE, BONNET }
/** What Car health looks at. The brakes are the discs in all four wheels. */
enum class Organ { ENGINE, BATTERY, TANK, FILTER, BRAKES }
enum class Tyre { FRONT_LEFT, FRONT_RIGHT, REAR_LEFT, REAR_RIGHT }
/** Places on the car that labels can point at, in metres: x to the front, y up, z to the car's right. */
enum class Pin(val x: Float, val y: Float, val z: Float) {
    WHEEL_FRONT_LEFT(1.40f, .375f, -.96f), WHEEL_FRONT_RIGHT(1.40f, .375f, .96f), WHEEL_REAR_LEFT(-1.30f, .375f, -.96f), WHEEL_REAR_RIGHT(-1.30f, .375f, .96f),
    DOOR_FRONT_LEFT(.30f, .86f, -.95f), DOOR_FRONT_RIGHT(.30f, .86f, .95f), DOOR_REAR_LEFT(-.70f, .86f, -.95f), DOOR_REAR_RIGHT(-.70f, .86f, .95f),
    TAILGATE(-2.2f, 1.15f, 0f), BONNET(1.55f, 1.12f, 0f), REAR_AIR(-1.45f, 1.42f, 0f),
    ENGINE(1.42f, .93f, .02f), BATTERY(1.18f, .92f, -.56f), TANK(-.72f, .50f, .10f), FILTER(1.16f, .90f, .50f), BRAKE(1.40f, .56f, .98f),
    SPEAKER_FL(.42f, .68f, -.84f), SPEAKER_FR(.42f, .68f, .84f), SPEAKER_RL(-.58f, .68f, -.84f), SPEAKER_RR(-.58f, .68f, .84f),
    TWEETER_L(.86f, 1.07f, -.62f), TWEETER_R(.86f, 1.07f, .62f),
}

/** The window the car is drawn in. */
enum class Window { PHONE, PHONE_SIDEWAYS, TABLET, TABLET_SIDEWAYS }

/** One camera position for every screen and window. Agreed in the mockups; change them there first. */
enum class Shot { WELCOME, CONNECT, JOINED, CAR, AWAY, DOORS, TYRES, WARNINGS, CLIMATE, MEDIA, RADIO, DRIVE, TRIPS, RECORD, ECO, GARAGE, OWNER, FIND, SOS, NAME, HEALTH_ASK, HEALTH, HEALTH_ENGINE, HEALTH_BATTERY, HEALTH_BRAKES, HEALTH_FUEL, HEALTH_HOT;

    fun pose(window: Window = Window.PHONE): Pose {
        val base = phone()
        fun place(zoom: Float, x: Float, y: Float) = base.apply { this[Pose.ZOOM] = zoom; this[Pose.SHIFT_X] = x; this[Pose.SHIFT_Y] = y }
        return when (window) {
            Window.PHONE -> base
            Window.PHONE_SIDEWAYS -> when (this) {
                CAR, AWAY -> place(.78f, .20f, .12f); CLIMATE -> place(.70f, .33f, .02f); MEDIA, RADIO -> place(.72f, .33f, 0f); DRIVE -> place(.60f, -.10f, -.02f)
                TRIPS, ECO -> place(.60f, .30f, -.02f); GARAGE, OWNER -> place(.70f, .32f, .02f); SOS -> place(.62f, .52f, -.04f)
                WELCOME, CONNECT, JOINED -> place(.62f, .36f, .02f); DOORS -> place(.62f, .34f, 0f); WARNINGS -> place(1.25f, .30f, 0f)
                HEALTH_ASK, HEALTH -> place(.70f, .47f, .02f); HEALTH_ENGINE, HEALTH_HOT -> place(1.30f, .40f, -.02f); HEALTH_BATTERY -> place(1.40f, .40f, -.02f); HEALTH_BRAKES -> place(1.05f, .40f, 0f); HEALTH_FUEL -> place(.95f, .40f, 0f)
                RECORD, FIND -> place(.40f, .34f, 0f); else -> place(.66f, .34f, .02f)
            }
            Window.TABLET -> when (this) {
                CAR, AWAY -> place(1.06f, -.06f, -.22f); CLIMATE -> place(.88f, .03f, -.46f); GARAGE -> place(.90f, 0f, -.44f)
                else -> base.apply { this[Pose.ZOOM] *= .82f; this[Pose.SHIFT_X] = 0f }
            }
            Window.TABLET_SIDEWAYS -> when (this) {
                CAR, AWAY -> place(.74f, .25f, .12f); CLIMATE, MEDIA, RADIO -> place(.66f, .31f, 0f); GARAGE, OWNER -> place(.66f, .28f, .02f)
                TRIPS, ECO -> place(.60f, .28f, -.02f); SOS -> place(.62f, .34f, -.04f); WARNINGS -> place(1.3f, .28f, 0f)
                DRIVE -> place(.60f, -.10f, -.02f); RECORD, FIND -> place(.40f, .30f, 0f)
                HEALTH_ASK, HEALTH -> place(.66f, .36f, .02f); HEALTH_ENGINE, HEALTH_HOT -> place(1.25f, .34f, 0f); HEALTH_BATTERY -> place(1.35f, .34f, 0f); HEALTH_BRAKES -> place(1.0f, .34f, 0f); HEALTH_FUEL -> place(.90f, .34f, 0f); else -> place(.64f, .30f, .02f)
            }
        }
    }
    private fun phone(): Pose {
        val quarter = floatArrayOf(.66f, .17f, 7.6f, 0f, .80f, 0f); val cabin = floatArrayOf(1.02f, .54f, 7.3f, -.20f, .86f, 0f)
        val side = floatArrayOf(HALF, .05f, 8.3f, 0f, .82f, 0f); val front = floatArrayOf(0f, .07f, 7.6f, 0f, .80f, 0f); val engine = floatArrayOf(.62f, .46f, 7f, 1.35f, .74f, 0f)
        return when (this) {
            WELCOME -> look(floatArrayOf(.42f, .09f, 7.2f, 0f, .82f, 0f), 1.5f, -.30f, .9f, .5f, x = -.10f).unlit()
            CONNECT -> look(front, .86f, -.24f, 0f, 0f).unlit()
            JOINED -> look(front, .86f, -.24f, 1f, .6f)
            CAR -> look(quarter, 1.14f, -.17f)
            AWAY -> look(quarter, 1.14f, -.17f, 0f, 0f).unlit()
            DOORS -> look(floatArrayOf(PI.toFloat(), 1.46f, 8f, 0f, .5f, 0f), 1.17f, -.08f)
            TYRES -> look(floatArrayOf(.95f, .62f, 8.2f, 0f, .55f, 0f), 1.12f, -.12f, .3f, .3f, glass = .74f)
            WARNINGS -> look(quarter, 1.02f, -.02f)
            CLIMATE -> look(cabin, .95f, -.50f, .3f, .3f, x = -.02f, glass = 1f, screen = .6f)
            MEDIA -> look(floatArrayOf(2.62f, .50f, 6.3f, .10f, .92f, 0f), 1.14f, -.56f, 0f, .3f, glass = 1f, screen = 1f)
            RADIO -> look(floatArrayOf(2.98f, .40f, 5.2f, .30f, 1.02f, 0f), 1.9f, -.62f, 0f, 0f, glass = 1f, screen = 1f)
            DRIVE -> look(floatArrayOf(2.98f, .15f, 7.4f, 0f, .84f, 0f), .74f, .20f)
            TRIPS -> look(side, .92f, -.43f)
            RECORD -> look(floatArrayOf(PI.toFloat() * .82f, 1.36f, 8f, 0f, .5f, 0f), .40f, -.12f)
            ECO -> look(side, 1.02f, -.60f, .4f, .4f, glass = .85f)
            GARAGE -> look(floatArrayOf(2.44f, .16f, 7.6f, 0f, .82f, 0f), 1.10f, -.56f)
            OWNER -> look(side, 1f, -.62f)
            FIND -> look(floatArrayOf(PI.toFloat() * 1.14f, 1.42f, 8f, 0f, .5f, 0f), .44f, -.36f)
            SOS -> look(front, .80f, -.60f, 0f, 0f).unlit().apply { hazards = true }
            NAME -> look(floatArrayOf(2.30f, .50f, 8.2f, 0f, .72f, 0f), 1.02f, -.34f)
            HEALTH_ASK -> inside(floatArrayOf(.80f, .40f, 7.6f, 0f, .72f, 0f), 1.16f, -.30f).unlit().apply { Organ.entries.forEach { this[Pose.GLOW + it.ordinal] = .2f } }
            HEALTH -> inside(floatArrayOf(.80f, .40f, 7.6f, 0f, .72f, 0f), 1.16f, -.34f).apply { Organ.entries.forEach { this[Pose.GLOW + it.ordinal] = 1f }; this[Pose.GLOW + Organ.FILTER.ordinal] = .7f }
            HEALTH_ENGINE -> inside(engine, 2.3f, -.40f).apply { light(Organ.ENGINE) }
            HEALTH_BATTERY -> inside(floatArrayOf(-.62f, .50f, 7f, 1.18f, .80f, -.45f), 2.5f, -.40f).apply { light(Organ.BATTERY) }
            HEALTH_BRAKES -> inside(floatArrayOf(1.18f, .16f, 7f, 1.40f, .48f, .8f), 1.75f, -.40f).apply { light(Organ.BRAKES) }
            HEALTH_FUEL -> inside(floatArrayOf(1.95f, .42f, 7f, -.75f, .52f, .1f), 1.55f, -.40f).apply { light(Organ.TANK) }
            HEALTH_HOT -> inside(engine, 2.0f, -.44f).apply { light(Organ.ENGINE) }
        }
    }
    private fun look(view: FloatArray, zoom: Float, y: Float, head: Float = .7f, tail: Float = .6f, x: Float = 0f, glass: Float = 0f, screen: Float = 0f) = Pose().apply {
        view.copyInto(values)
        this[Pose.ZOOM] = zoom; this[Pose.SHIFT_X] = x; this[Pose.SHIFT_Y] = y
        this[Pose.HEADLAMPS] = head; this[Pose.TAIL_LAMPS] = tail; this[Pose.GLASS] = glass; this[Pose.SCREEN] = screen
        paint(.30f, .305f, .31f); air(.35f, .72f, 1f)
    }
    /** Through the clear body. */
    private fun inside(view: FloatArray, zoom: Float, y: Float) = look(view, zoom, y, .2f, .3f, glass = 1f).apply { this[Pose.DEEP] = 1f }
    private fun Pose.unlit() = apply { paint(.028f, .030f, .032f) }

    companion object {
        private const val HALF = (PI / 2).toFloat()
        /** Close to one wheel, seen from its own side of the car. */
        fun wheel(tyre: Tyre, window: Window): Pose = WARNINGS.pose(window).apply {
            val right = tyre == Tyre.FRONT_RIGHT || tyre == Tyre.REAR_RIGHT; val front = tyre == Tyre.FRONT_LEFT || tyre == Tyre.FRONT_RIGHT
            val round = if (front) 1.22f else 1.92f
            this[Pose.ROUND] = if (right) round else -round
            this[Pose.UP] = .10f; this[Pose.DISTANCE] = 7f; this[Pose.LOOK_X] = if (front) 1.22f else -1.12f; this[Pose.LOOK_Y] = .5f; this[Pose.LOOK_Z] = 0f
            if (window == Window.PHONE) { this[Pose.ZOOM] = 2.5f; this[Pose.SHIFT_Y] = -.42f }
        }
    }
}

/** Eases every number towards its target like a spring that never overshoots, and can be redirected at any moment. */
class Motion(start: Pose) {
    val now = start.copy()
    var target = start.copy(); private set
    private val speed = FloatArray(Pose.SIZE)
    /** Nothing was moving at the last step. */
    var resting = true; private set
    private var camera = pace(650)
    /** @param millis how long the camera takes; doors and light keep their own pace. */
    fun go(to: Pose, millis: Int = 650) {
        val next = to.copy()
        // Turn the short way round.
        while (next[Pose.ROUND] - now[Pose.ROUND] > PI) next[Pose.ROUND] -= (2 * PI).toFloat()
        while (next[Pose.ROUND] - now[Pose.ROUND] < -PI) next[Pose.ROUND] += (2 * PI).toFloat()
        resting = false; camera = pace(millis); target = next; now.hazards = next.hazards
    }
    fun jump(to: Pose) { target = to.copy(); target.values.copyInto(now.values); now.hazards = to.hazards; speed.fill(0f) }
    /** @return true while anything is still moving. */
    fun step(seconds: Float): Boolean {
        var moving = false
        for (i in 0 until Pose.SIZE) {
            val away = now.values[i] - target.values[i]
            if (abs(away) < STILL && abs(speed[i]) < STILL) { now.values[i] = target.values[i]; speed[i] = 0f; continue }
            val pace = when (i) { in 0..Pose.ZOOM, Pose.GLASS -> camera; in Pose.OPEN until Pose.WHEEL -> pace(450); in Pose.AIR until Pose.OPEN, Pose.FAN, Pose.REAR -> pace(300); else -> pace(650) }
            // The exact answer for a critically damped spring, so a slow frame cannot make it wobble.
            val push = speed[i] + pace * away; val fade = exp(-pace * seconds)
            now.values[i] = target.values[i] + (away + push * seconds) * fade
            speed[i] = (speed[i] - pace * push * seconds) * fade
            moving = true
        }
        resting = !moving
        return moving
    }
    private fun pace(millis: Int) = 6200f / millis
    private companion object { const val STILL = 2e-4f }
}
