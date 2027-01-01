package org.opensense.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config
import java.io.File

/** Everything on a screen must be in view: nothing may need scrolling. Sizes are what is left of a real screen after the system bars. */
class FitTest : OnScreen() {
    private val sizes = listOf("phone" to "w392dp-h800dp-port-440dpi", "small" to "w360dp-h700dp-port-440dpi", "land" to "w830dp-h364dp-land-440dpi", "tabp" to "w800dp-h1200dp-port-320dpi", "tabl" to "w1200dp-h740dp-land-320dpi")
    private fun check(index: Int, demo: Boolean) { val (name, size) = sizes[index]; val found = mutableListOf<String>(); val pages = mutableListOf<String>(); org.opensense.app.ui.squeezing = index != 0 && index != 2; open(size, demo, demo)
        for (route in routes) { go(route)
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true).fetchSemanticsNodes().forEach { n ->
                val over = n.config[SemanticsProperties.VerticalScrollAxisRange].maxValue().let { it * 160 / resources.displayMetrics.densityDpi }; if (over >= 1) found += "$route ${over.toInt()}" }
            compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Page 1 of", substring = true)).fetchSemanticsNodes().forEach { n -> pages += route + " " + n.config[SemanticsProperties.ContentDescription].joinToString() }; shoot("fit-$name-$demo-${route.replace(':', '-')}") }
        File(out, "fit-$name-$demo.txt").writeText(found.joinToString("\n") + "\npages: " + pages.joinToString()); assertEquals("screens that need scrolling on $name", emptyList<String>(), found) }
    private val resources get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>().resources
    @org.junit.After fun reset() { org.opensense.app.ui.squeezing = true }
    @Test fun phone() = check(0, true)
    @Test fun phoneAway() = check(0, false)
    @Test fun smallPhone() = check(1, true)
    @Test fun sideways() = check(2, true)
    @Test fun sidewaysAway() = check(2, false)
    @Test fun tablet() = check(3, true)
    @Test fun tabletSideways() = check(4, true)
}
