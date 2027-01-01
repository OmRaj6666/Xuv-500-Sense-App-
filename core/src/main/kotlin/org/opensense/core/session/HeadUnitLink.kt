package org.opensense.core.session

import org.opensense.core.model.LiveVehicle
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

enum class VehicleLink { DISCONNECTED, CONNECTING, WAITING, ACTIVE, FAILED }
/** Which BlueSense wire protocol to speak when connecting. */
enum class ProtocolMode(val label: String) {
    AUTO("Auto (recommended)"),
    LEGACY("Type 1 (Visteon ED…EE)"),
    NEW("New Age (2015+ nibbles)"),
}
/** What happened to the last control the user tapped. Sending is not proof that the car acted on it. */
enum class CommandStatus { QUEUED, BUSY, RATE_LIMITED, UNAVAILABLE }
/** Whether the car answers the question for its health. IDLE until it is asked in this session. */
enum class HealthAsk { IDLE, ASKING, ANSWERED, SILENT }
data class VehicleLinkState(val link: VehicleLink = VehicleLink.DISCONNECTED, val vehicle: LiveVehicle = LiveVehicle(),
    val message: String = "No vehicle connected", val received: Int = 0, val rejected: Int = 0, val celsius: Boolean? = null, val busy: Boolean = false,
    val command: CommandStatus? = null, val incomingBytes: Long = 0, val health: HealthAsk = HealthAsk.IDLE, val protocol: String = "",
    val shapes: Map<String, Int> = emptyMap(), val samples: Map<String, String> = emptyMap(), val sampleDiffs: List<String> = emptyList()) {
    /** Connecting, waiting to retry, or connected: anything that should keep running in the background. */
    val inProgress: Boolean get() = link != VehicleLink.DISCONNECTED && link != VehicleLink.FAILED
}

/** One serial connection to the head unit. [connect] and reads block; [close] from another thread must end both. */
interface HeadUnitSocket {
    val input: InputStream
    val output: OutputStream
    @Throws(IOException::class) fun connect()
    fun close()
}
/** The car, as the phone's Bluetooth sees it. A [SecurityException] from any call means permission was withdrawn. */
interface HeadUnit {
    /** @return null if this phone does not offer that way in. */
    @Throws(IOException::class) fun socket(fallback: Boolean): HeadUnitSocket?
    /** True only when Android reports the car as connected right now, so retrying is worthwhile. */
    fun isNearby(): Boolean
}
/** All waits in milliseconds. Tests shorten them. */
data class SessionTimings(
    val connect: Long = 10_000,
    /** Pause before the second way in, so the phone can finish closing the first. */
    val betweenSockets: Long = 250,
    /** The original app says hello this long after connecting. */
    val hello: Long = 1_500,
    /** Then again this often while the head unit has not answered. */
    val helloAgain: Long = 4_000,
    /** Pause before naming the open screen to the head unit. */
    val page: Long = 500,
    /** The original asks for the song or station this long after opening its audio screen. */
    val follow: Long = 3_000,
    val silence: Long = 20_000,
    val tick: Long = 1_000,
    val commandGap: Long = 300,
    /** How long the first question for the car's health may go unanswered. */
    val healthTrial: Long = 9_000,
    /** Between two questions in the background, and how often the open screen is named again while a health screen asks all the time. */
    val healthPause: Long = 10_000,
    val healthTurn: Long = 5_000,
    val retries: List<Long> = listOf(2_000, 4_000, 8_000, 15_000, 30_000, 60_000),
    /** A session this long counts as a success, so the waits start over. */
    val stable: Long = 30_000,
)
