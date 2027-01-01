package org.opensense.app.ui

import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.AnimationState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.opensense.car3d.Window

/** How much room there is, and which of the four designed arrangements fits it. */
@Immutable data class Room(val window: Window, val width: Dp, val height: Dp, val pane: Boolean = false) {
    val phone get() = window == Window.PHONE && !pane
    /** The car stands beside the content instead of above it. */
    val beside get() = window == Window.PHONE_SIDEWAYS || window == Window.TABLET_SIDEWAYS
    /** A phone held sideways: very wide and very low. */
    val flat get() = window == Window.PHONE_SIDEWAYS && !pane
    fun fraction(of844: Int): Dp = height * (of844 / 844f)
    companion object {
        fun of(width: Dp, height: Dp) = Room(when {
            width >= 600.dp && height >= 480.dp -> if (width > height) Window.TABLET_SIDEWAYS else Window.TABLET
            width > height -> Window.PHONE_SIDEWAYS
            else -> Window.PHONE
        }, width, height)
    }
}
val LocalRoom = staticCompositionLocalOf<Room> { error("no room") }

/** On a phone held sideways these take the whole width, in columns; the car steps aside so that nothing has to be scrolled. */
val WHOLE = setOf("fuel", "fueladd", "reminders", "reminderadd", "papers", "owner", "find", "settings", "notify", "link", "backup", "sosset", "trip", "eco", "radio", "streaming", "healthcheck", "healthlist", "healthalerts")
/** Off in the tests that check the designed sizes, so a page that only fits because it was made smaller is found. */
internal var squeezing = true

/**
 * The page every screen is laid out on. Upright, the car looks through at [CarGap]; sideways the page becomes
 * a column at the right and the car has the rest; on an upright tablet the page sits under the car.
 * Everything is meant to be in view at once. On a smaller phone the content becomes up to a sixth smaller;
 * scrolling is left only for very large text and while the keyboard is open.
 * @param paged the content is a [Flow] or [Rows], which needs to know how high it may be.
 */
@Composable fun Page(title: String? = null, back: Boolean = true, head: Dp = 76.dp, panel: Dp = 380.dp, share: Float = .5f, wide: Boolean = false, paged: Boolean = false, right: @Composable RowScope.() -> Unit = {}, top: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val room = LocalRoom.current; val scroll = rememberScrollState(); val stage = LocalStage.current; val nav = LocalNav.current
    // Remembered, because the page that is fading out must not change with the one coming in.
    val whole = remember(room.window) { room.flat && nav.name in WHOLE }; val tall = if (room.flat) minOf(head, 58.dp) else head
    var left by remember { mutableIntStateOf(0) }; val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    if (room.phone) LaunchedEffect(scroll, stage) { snapshotFlow { scroll.value }.collect { stage.scroll = it } }
    val header: @Composable () -> Unit = top ?: { if (title != null || back) Head(title.orEmpty(), back, tall, right) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Measured without the keyboard, so that opening it scrolls the page and does not rearrange it.
        val full = maxHeight; val body: @Composable ColumnScope.() -> Unit = { Squeezed(scroll, full) { content() } }
        Box(Modifier.fillMaxSize().imePadding()) { when {
            whole -> Column(Modifier.fillMaxSize().background(C.ground).verticalScroll(scroll).heightIn(min = full)) { header(); body() }
            room.beside && !room.pane -> Box(Modifier.align(Alignment.CenterEnd).width(minOf(panel, this@BoxWithConstraints.maxWidth * share)).fillMaxHeight().fadesCar()) {
                if (paged) Column(Modifier.fillMaxSize().padding(bottom = 12.dp)) { header(); content() } else
                Column(Modifier.fillMaxSize().verticalScroll(scroll).heightIn(min = full)) {
                    // The content must not get a weight itself: a weighted child of a scrolling column is squeezed into the window and never scrolls.
                    header(); Spacer(Modifier.weight(1f)); Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) { body() }; Spacer(Modifier.weight(1f))
                }
            }
            room.window == Window.TABLET && !room.pane -> Column(Modifier.fillMaxSize()) {
                header()
                Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = if (wide) 1000.dp else 560.dp).weight(1f).onSizeChanged { if (!typing) left = it.height }.verticalScroll(scroll).heightIn(min = with(LocalDensity.current) { left.toDp() })) { body() }
            }
            else -> Column(Modifier.fillMaxSize().verticalScroll(scroll).heightIn(min = full)) { header(); body() }
        } }
    }
}
/** Makes the content a little smaller where it would not fit, once, before it is seen. */
@Composable private fun Squeezed(scroll: ScrollState, full: Dp, content: @Composable () -> Unit) {
    val density = LocalDensity.current; var size by remember(full, density) { mutableFloatStateOf(1f) }; val typing = WindowInsets.ime.getBottom(density) > 0
    if (squeezing && !typing) LaunchedEffect(scroll, full, density) { snapshotFlow { scroll.maxValue }.collect { over ->
        if (over in 1 until Int.MAX_VALUE && size > .84f) { val tall = with(density) { full.toPx() }; size = maxOf(.84f, size * tall / (tall + over) - .004f) } } }
    CompositionLocalProvider(LocalDensity provides Density(density.density * size, density.fontScale), content = content)
}
/** Which page of several; a tap goes there. */
@Composable fun Dots(pages: Int, at: Int, modifier: Modifier = Modifier, go: (Int) -> Unit) = Row(modifier.fillMaxWidth(), Arrangement.Center) { repeat(pages) { i ->
    Box(Modifier.size(minOf(44.dp, 300.dp / pages), 36.dp).selectable(i == at, role = Role.Tab) { go(i) }.semantics { contentDescription = "Page ${i + 1} of $pages" }, Alignment.Center) { Box(Modifier.size(if (i == at) 18.dp else 7.dp, 7.dp).background(if (i == at) C.ink else C.faint, CircleShape)) } } }
/** Blocks one under the other, in as many columns as fit. What is left over goes to a next page, reached with a swipe or a dot, never by scrolling down. */
@Composable fun ColumnScope.Flow(columns: Int = if (LocalRoom.current.flat) 2 else 1, side: Dp = 24.dp, between: Dp = 36.dp, content: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
    val wide = constraints.maxWidth; val scroll = rememberScrollState(); var pages by remember { mutableIntStateOf(1) }; val scope = rememberCoroutineScope(); val snap = remember(wide) { PageFling(scroll, wide) }
    Column(Modifier.fillMaxSize()) {
        Layout(content, Modifier.fillMaxWidth().weight(1f).clipToBounds().horizontalScroll(scroll, flingBehavior = snap)) { blocks, box ->
            val edge = side.roundToPx(); val gap = between.roundToPx(); val width = (wide - edge * 2 - gap * (columns - 1)) / columns; val most = box.maxHeight
            val set = blocks.map { it.measure(Constraints.fixedWidth(width)) }
            fun columnsAt(limit: Int): IntArray { var column = 0; var y = 0; return IntArray(set.size) { i -> val h = set[i].height; if (y > 0 && y + h > limit) { column++; y = 0 }; y += h; column } }
            var place = columnsAt(most)
            // Two half full columns look better than a full one and a short one.
            if (columns > 1 && (place.lastOrNull() ?: 0) < columns) { var low = set.maxOfOrNull { it.height } ?: 0; var high = most; while (low < high) { val mid = (low + high) / 2; if ((columnsAt(mid).lastOrNull() ?: 0) < columns) high = mid else low = mid + 1 }; place = columnsAt(high) }
            pages = (place.lastOrNull() ?: 0) / columns + 1
            layout(wide * pages, most) { var y = 0; set.forEachIndexed { i, p -> if (i > 0 && place[i] != place[i - 1]) y = 0; val column = place[i]; p.place(column / columns * wide + edge + column % columns * (width + gap), y); y += p.height } }
        }
        if (pages > 1) Dots(pages, if (wide > 0) (scroll.value + wide / 2) / wide else 0) { scope.launch { scroll.animateScrollTo(it * wide) } }
    }
}
private class PageFling(private val scroll: ScrollState, private val wide: Int) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float { if (wide <= 0) return 0f
        val now = scroll.value / wide.toFloat(); val page = when { initialVelocity > 400 -> kotlin.math.ceil(now); initialVelocity < -400 -> kotlin.math.floor(now); else -> kotlin.math.round(now) }
        var done = 0f; AnimationState(0f, initialVelocity).animateTo(page * wide - scroll.value) { scrollBy(value - done); done = value }; return 0f }
}
/** A list of equal rows that never scrolls down: it shows as many as fit, and the rest on the next pages. */
@Composable fun ColumnScope.Rows(count: Int, height: Dp, side: Dp = 24.dp, most: Int = Int.MAX_VALUE, row: @Composable (Int) -> Unit) = BoxWithConstraints(if (most == Int.MAX_VALUE) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth()) {
    val each = if (most != Int.MAX_VALUE) most else if (maxHeight >= height * count) maxOf(1, count) else maxOf(1, ((maxHeight - 36.dp) / height).toInt()); val pages = (count + each - 1) / each
    if (pages <= 1) Column(Modifier.padding(horizontal = side)) { repeat(count) { Box(Modifier.fillMaxWidth().height(height), Alignment.CenterStart) { row(it) } } }
    else Column { val state = rememberPagerState { pages }; val scope = rememberCoroutineScope()
        HorizontalPager(state, Modifier.fillMaxWidth().height(height * each), verticalAlignment = Alignment.Top) { page -> Column(Modifier.padding(horizontal = side)) { (page * each until minOf(count, page * each + each)).forEach { Box(Modifier.fillMaxWidth().height(height), Alignment.CenterStart) { row(it) } } } }
        Dots(pages, state.currentPage) { scope.launch { state.animateScrollToPage(it) } } }
}
/** Lets a car that reaches this far fade out before the text. */
@Composable private fun Modifier.fadesCar(): Modifier { val ground = C.ground; return drawBehind { val from = -96.dp.toPx(); drawRect(Brush.horizontalGradient(listOf(ground.copy(alpha = 0f), ground), from, 28.dp.toPx()), Offset(from, 0f), Size(size.width - from, size.height)) } }
/** Room for the car. Dragging here turns it. */
@Composable fun ColumnScope.CarGap(tall: Dp = 0.dp, weight: Boolean = true) {
    val room = LocalRoom.current
    if (room.pane || room.beside) return
    val min = if (room.window == Window.PHONE) tall * minOf(1f, room.height / 844.dp) else tall
    // Two parts: a weighted spacer alone would shrink below [min] when the page is long.
    Spacer(Modifier.fillMaxWidth().height(min).turnsCar(LocalStage.current))
    if (weight) Spacer(Modifier.fillMaxWidth().weight(1f).turnsCar(LocalStage.current))
}
/** Pushes what follows to the bottom of an upright page. */
@Composable fun ColumnScope.Push(min: Dp = 18.dp) { val room = LocalRoom.current; if (room.beside && !room.pane) Spacer(Modifier.height(min)) else { Spacer(Modifier.height(min)); Spacer(Modifier.weight(1f)) } }

@Composable fun Head(title: String, back: Boolean = true, height: Dp = 76.dp, right: @Composable RowScope.() -> Unit = {}) {
    val nav = LocalNav.current; val room = LocalRoom.current
    val arrow = back && !(room.pane && nav.name in setOf("fuel", "reminders", "papers", "owner", "find", "settings", "garage"))
    Row(Modifier.fillMaxWidth().heightIn(min = height).padding(start = if (arrow) 14.dp else 24.dp, end = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (arrow) RoundBtn(Ic.BACK, "Back", back = C.card) { nav.back() }
        Txt(title, Modifier.weight(1f).semantics { heading() }, if (arrow) 20 else 22, Bold, max = 2)
        right()
    }
}
/** SOS and Settings, in the same corner on every main screen. */
@Composable fun Corner(modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(8.dp)) {
    val nav = LocalNav.current
    Box(Modifier.height(46.dp).widthIn(min = 66.dp).tap(CircleShape) { nav.go("sos") }.cockpitCard(CircleShape, C.card, C.red.copy(alpha = .65f)).padding(horizontal = 14.dp), Alignment.Center) { Txt("SOS", size = 14, weight = Bold, color = C.red, spacing = .04f) }
    val here = nav.name == "settings"
    RoundBtn(Ic.GEAR, "Settings", Modifier.semantics { selected = here }, size = 46.dp, back = if (here) C.raised else C.card) { nav.go("settings") }
}
@Composable fun ColumnScope.Note(text: String, modifier: Modifier = Modifier) = Txt(text, modifier.padding(horizontal = 24.dp).padding(top = 14.dp, bottom = 26.dp), 14, color = C.muted, line = 1.4f)
/** A sheet over the map or road, for the screens where the car is seen from above. */
@Composable fun ColumnScope.Sheet(gap: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) {
    val room = LocalRoom.current
    Column(Modifier.fillMaxWidth().then(if (room.phone) Modifier.background(C.ground, RoundedCornerShape(34.dp, 34.dp)) else Modifier).padding(start = 24.dp, end = 24.dp, top = gap + 6.dp, bottom = gap + 4.dp), Arrangement.spacedBy(gap), content = content)
}
