package org.opensense.app.ui

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver

/** Where the user is. The last entry of [stack] is on screen; the four tabs are the only places a stack can start. */
@Stable class Nav(start: List<String>) {
    var stack by mutableStateOf(start); private set
    val at: String get() = stack.last()
    val name: String get() = at.substringBefore(':')
    val detail: String get() = at.substringAfter(':', "")
    val tab: String? get() = TAB[name]
    val canGoBack get() = stack.size > 1
    fun go(route: String) {
        if (route == at) return
        val name = route.substringBefore(':')
        stack = when {
            name == "car" -> listOf("car")
            name in TAB -> listOf("car", route)
            // Going to a screen that is already below: go back to it instead of stacking it twice.
            route in stack -> stack.take(stack.indexOf(route) + 1)
            else -> stack + route
        }
    }
    fun back() { if (canGoBack) stack = stack.dropLast(1) }
    /** Leaves this screen for good, so that Back does not return to it. */
    fun replace(route: String) { stack = stack.dropLast(1).ifEmpty { listOf("car") }; go(route) }
    /** Another view of the same screen: Back still leaves the screen itself. */
    fun swap(route: String) { if (route != at) stack = stack.dropLast(1) + route }
    /** From a notification, shortcut, tile or the widget. */
    fun open(route: String) { if (route.substringBefore(':') in KNOWN) { if (at != route) { stack = listOf("car"); PARENT[route.substringBefore(':')]?.let { go(it) }; go(route) } } }
    companion object {
        val TAB = mapOf("car" to "car", "climate" to "cabin", "media" to "cabin", "trips" to "trips", "garage" to "garage")
        val KNOWN = TAB.keys + setOf("welcome", "connect", "doors", "tyres", "warnings", "radio", "streaming", "drive", "record", "trip", "eco", "fuel", "fueladd", "reminders", "reminderadd", "papers", "owner", "find", "sos", "count", "running", "sosset", "settings", "notify", "link", "backup", "health", "healthcheck", "healthpart", "healthlist", "healthalerts", "healthproblem")
        private val PARENT = mapOf("trip" to "trips", "record" to "trips", "eco" to "trips", "radio" to "media", "streaming" to "media", "fuel" to "garage", "fueladd" to "garage", "reminders" to "garage", "reminderadd" to "garage", "papers" to "garage", "owner" to "garage", "find" to "garage",
            "healthcheck" to "health", "healthpart" to "health", "healthlist" to "health", "healthalerts" to "health", "healthproblem" to "health")
        /** Shown next to the garage on a tablet instead of taking over the screen. */
        val PANE = setOf("fuel", "fueladd", "reminders", "reminderadd", "papers", "owner", "find", "settings", "notify", "link", "sosset", "backup")
        val Saver = Saver<Nav, ArrayList<String>>({ ArrayList(it.stack) }, { Nav(it) })
    }
}
val LocalNav = staticCompositionLocalOf<Nav> { error("no navigation") }
