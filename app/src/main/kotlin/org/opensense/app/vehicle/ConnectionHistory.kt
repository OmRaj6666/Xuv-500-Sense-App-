package org.opensense.app.vehicle

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The last connection attempts: times, counts and reasons only. No names, addresses or message contents. */
class ConnectionHistory(context: Context) {
    private val file = File(context.filesDir, "connection-history.txt")
    private val mutable = MutableStateFlow(runCatching { file.readLines().takeLast(KEEP) }.getOrDefault(emptyList()))
    val lines = mutable.asStateFlow()
    @Synchronized fun add(summary: String) {
        val time = SimpleDateFormat("d MMM HH:mm:ss", Locale.ROOT).format(Date())
        mutable.value = (mutable.value + "$time  $summary").takeLast(KEEP)
        runCatching { file.writeText(mutable.value.joinToString("\n")) }
    }
    @Synchronized fun clear() { mutable.value = emptyList(); runCatching { file.delete() } }
    private companion object { const val KEEP = 40 }
}
