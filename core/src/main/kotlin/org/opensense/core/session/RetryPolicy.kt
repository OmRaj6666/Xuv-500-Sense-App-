package org.opensense.core.session

/** How long to wait before each reconnection. */
class RetryPolicy(private val timings: SessionTimings = SessionTimings()) {
    private var failures = 0
    /**
     * @param nearby while the car is still connected to the phone, keeps trying at the longest wait.
     * @return the wait before trying again, or null once the attempts are used up.
     */
    fun next(sessionMillis: Long, nearby: Boolean): Long? {
        if (sessionMillis >= timings.stable) failures = 0
        val wait = timings.retries.getOrNull(failures) ?: if (nearby) timings.retries.last() else return null
        failures++
        return wait
    }
}
