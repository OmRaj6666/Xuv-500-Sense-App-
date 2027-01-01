package org.opensense.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class Kind { SOLID, SOFT, RED, BARE, CARD }

/** Follows Android's "Remove animations" setting. */
@Composable fun calm(): Boolean {
    val context = LocalContext.current
    return remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}
/** A tap that gives a little under the finger. */
fun Modifier.tap(shape: Shape = RoundedCornerShape(12.dp), role: Role = Role.Button, enabled: Boolean = true, label: String? = null, sink: Float = .97f, onClick: () -> Unit) = composed {
    val source = remember { MutableInteractionSource() }; val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) sink else 1f, spring(stiffness = Spring.StiffnessMediumLow), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).clickable(source, ripple(color = C.ink), enabled, label, role, onClick)
}

@Composable fun Glyph(icon: Ic, size: Dp = 22.dp, color: Color = C.ink, weight: Float = 1.6f, label: String? = null, modifier: Modifier = Modifier) =
    Icon(icon.vector(weight), label, modifier.size(size), color)

@Composable fun Btn(text: String, modifier: Modifier = Modifier, kind: Kind = Kind.SOLID, icon: Ic? = null, height: Dp = 56.dp, size: Int = 16, enabled: Boolean = true, color: Color? = null, onClick: () -> Unit) {
    val c = C
    val back = when (kind) { Kind.SOLID -> c.ink; Kind.SOFT -> c.raised; Kind.RED -> c.alarm; Kind.CARD -> c.card; Kind.BARE -> Color.Transparent }
    val rim = when (kind) { Kind.SOFT, Kind.CARD -> c.rim; Kind.RED -> c.red.copy(alpha = .4f); else -> Color.Transparent }
    val ink = color ?: when (kind) { Kind.SOLID -> c.ground; Kind.RED -> Color.White; else -> c.ink }
    val shape = RoundedCornerShape(minOf(height / 2, 40.dp))
    Row(modifier.heightIn(min = height).tap(shape, enabled = enabled, onClick = onClick).background(if (enabled) back else c.raised).then(if (rim != Color.Transparent) Modifier.border(1.dp, rim, shape) else Modifier).padding(horizontal = if (icon == null) 14.dp else 12.dp, vertical = 8.dp),
        Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        val shown = if (enabled) ink else c.muted
        if (icon != null) Glyph(icon, if (height > 70.dp) 24.dp else 20.dp, shown)
        Txt(text, Modifier.weight(1f, fill = false), size, Bold, shown, line = 1.2f, align = androidx.compose.ui.text.style.TextAlign.Center, max = 2)
    }
}
@Composable fun RoundBtn(icon: Ic, label: String, modifier: Modifier = Modifier, size: Dp = 48.dp, back: Color = C.raised, color: Color = C.ink, enabled: Boolean = true, glyph: Dp = size * .42f, onClick: () -> Unit) =
    Box(modifier.size(size).tap(CircleShape, sink = .92f, enabled = enabled, onClick = onClick).background(back).then(if (back != Color.Transparent) Modifier.border(1.dp, if (back == C.ink) Color.Transparent else C.rim, CircleShape) else Modifier).semantics { contentDescription = label }, Alignment.Center) { Glyph(icon, glyph, if (enabled) color else C.faint) }
@Composable fun PlayBtn(playing: Boolean?, size: Dp, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    RoundBtn(if (playing == true) Ic.PAUSE else Ic.PLAY, if (playing == true) "Pause" else "Play", modifier, size, if (enabled) C.ink else C.raised, C.ground, enabled, size * .4f, onClick)

@Composable fun Line(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(C.line))

@Composable fun Toggle(on: Boolean, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, change: (Boolean) -> Unit) {
    val at by animateDpAsState(if (on) 20.dp else 0.dp, spring(stiffness = Spring.StiffnessMediumLow), label = "switch")
    val track by animateColorAsState(if (on) C.ink else C.line, label = "track"); val knob by animateColorAsState(if (on) C.ground else C.muted, label = "knob")
    Box(modifier.size(60.dp, 48.dp).toggleable(on, remember { MutableInteractionSource() }, null, enabled, Role.Switch, change).semantics { contentDescription = label }, Alignment.Center) {
        Box(Modifier.size(52.dp, 32.dp).clip(CircleShape).background(track).padding(4.dp)) { Box(Modifier.offset(x = at).size(24.dp).background(knob, CircleShape)) }
    }
}
@Composable fun ToggleRow(title: String, on: Boolean, note: String = "", size: Int = 17, height: Dp = 56.dp, enabled: Boolean = true, change: (Boolean) -> Unit) =
    // The words are as good a target as the switch; a screen reader is only told about the switch.
    Row(Modifier.fillMaxWidth().then(if (enabled) Modifier.pointerInput(on, change) { detectTapGestures { change(!on) } } else Modifier).heightIn(min = height).padding(vertical = if (note.isEmpty()) 0.dp else 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Txt(title, size = size); if (note.isNotEmpty()) Txt(note, size = 14, color = C.muted) }
        Toggle(on, title, enabled = enabled, change = change)
    }
@Composable fun LinkRow(title: String, value: String = "", height: Dp = 60.dp, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().tap(onClick = onClick).heightIn(min = height).padding(vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Txt(title, Modifier.weight(1f), 18); if (value.isNotEmpty()) Txt(value, Modifier.widthIn(max = 160.dp), 15, color = C.muted, align = androidx.compose.ui.text.style.TextAlign.End, max = 1); Glyph(Ic.NEXT, 18.dp, C.muted)
    }
/** A small label over its value. */
@Composable fun Fact(label: String, value: String, modifier: Modifier = Modifier, unit: String = "", size: Int = 22, color: Color = C.ink) = Column(modifier, Arrangement.spacedBy(3.dp)) {
    Txt(label, size = 13, color = C.muted, max = 1)
    Row(verticalAlignment = Alignment.Bottom) { Txt(value, Modifier.alignByBaseline(), size, Medium, color, max = 1); if (unit.isNotEmpty()) Txt(" $unit", Modifier.alignByBaseline(), 14, color = C.muted, max = 1) }
}
@Composable fun Choices(names: List<String>, chosen: Int, modifier: Modifier = Modifier, pick: (Int) -> Unit) = Row(modifier.fillMaxWidth().cockpitCard(CircleShape).padding(4.dp)) {
    names.forEachIndexed { i, name ->
        val on = i == chosen; val back by animateColorAsState(if (on) C.raised else Color.Transparent, label = "choice")
        Box(Modifier.weight(1f).height(48.dp).clip(CircleShape).background(back).then(if (on) Modifier.border(1.dp, C.rim, CircleShape) else Modifier).selectable(on, role = Role.RadioButton) { pick(i) }, Alignment.Center) { Txt(name, size = 15, weight = Bold, color = if (on) C.ink else C.muted) }
    }
}
/** A number or name typed straight onto the page, with only a line under it. */
@Composable fun OpenField(label: String, value: String, modifier: Modifier = Modifier, unit: String = "", before: String = "", size: Int = 34, number: Boolean = true, tag: String = label, change: (String) -> Unit) =
    Column(modifier, Arrangement.spacedBy(2.dp)) {
        Txt(label, size = 14, color = C.muted)
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (before.isNotEmpty()) Txt(before, color = C.muted)
            BasicTextField(value, { if (it.length <= if (number) 12 else 120) change(it) }, Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = tag }, textStyle = textStyle(size, FontLight, spacing = -.03f, line = 1.15f), singleLine = true, cursorBrush = SolidColor(C.ice),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text, imeAction = ImeAction.Next),
                decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Txt(if (number) "0" else "", size = size, weight = FontLight, color = C.line); inner() } })
            if (unit.isNotEmpty()) Txt(unit, color = C.muted)
        }
        Line()
    }
internal val FontLight = androidx.compose.ui.text.font.FontWeight.Light

/** A question that must be answered before something is lost. */
@Composable fun Confirm(title: String, text: String, yes: String, close: () -> Unit, onYes: () -> Unit) = AlertDialog(close, { TextButton({ close(); onYes() }) { Txt(yes, color = C.red, weight = Bold) } },
    dismissButton = { TextButton(close) { Txt("Keep it", weight = Bold) } }, title = { Txt(title, size = 20, weight = Bold) }, text = { Txt(text, color = C.muted, line = 1.45f) }, containerColor = C.card)

/** A slider drawn by [content], with the behaviour and accessibility of a real one. */
fun Modifier.slides(value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, label: String, spoken: String, at: (x: Float, y: Float, width: Int, height: Int) -> Float, change: (Float) -> Unit) = composed {
    val latest by rememberUpdatedState(change); val place by rememberUpdatedState(at)
    semantics {
        contentDescription = label; stateDescription = spoken
        progressBarRangeInfo = ProgressBarRangeInfo(value, range, steps)
        setProgress { target -> latest(target.coerceIn(range)); true }
    }.pointerInput(Unit) { detectTapGestures { latest(place(it.x, it.y, size.width, size.height)) } }
        .pointerInput(Unit) { detectHorizontalDragGestures { point, _ -> point.consume(); latest(place(point.position.x, point.position.y, size.width, size.height)) } }
}

/** Dialogs with a field to type in keep one width while you type. */
internal val EvenDialog = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
internal val EVEN = Modifier.padding(horizontal = 28.dp).widthIn(max = 400.dp).fillMaxWidth()
/** One value, asked for on its own. */
@Composable fun Ask(title: String, value: String, number: Boolean = false, unit: String = "", hint: String = "", close: () -> Unit, save: (String) -> Unit) { var text by remember { mutableStateOf(value) }
    AlertDialog(close, { TextButton({ close(); save(text.trim()) }) { Txt("Save", weight = Bold, color = C.ice) } }, dismissButton = { TextButton(close) { Txt("Cancel", weight = Bold, color = C.muted) } }, modifier = EVEN, properties = EvenDialog, title = { Txt(title, size = 20, weight = Bold) }, containerColor = C.card,
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { OpenField("", text, unit = unit, size = 24, number = number, tag = title) { text = it }; if (hint.isNotEmpty()) Txt(hint, size = 14, color = C.muted, line = 1.4f) } }) }
/** A few ready answers. Many of them stand in columns, so all are in view. */
@Composable fun Pick(title: String, options: List<String>, chosen: Int = -1, close: () -> Unit, pick: (Int) -> Unit) { val room = LocalRoom.current; val columns = if (options.size <= 5 || room.height > 600.dp && options.size <= 8) 1 else if (room.flat) 3 else 2
    AlertDialog(close, {}, title = { Txt(title, size = 20, weight = Bold) }, containerColor = C.card, modifier = if (columns > 2) Modifier.widthIn(max = 640.dp).padding(horizontal = 20.dp) else Modifier, properties = if (columns > 2) EvenDialog else androidx.compose.ui.window.DialogProperties(),
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { options.indices.chunked(columns).forEach { line -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { line.forEach { i -> Row(Modifier.weight(1f).tap { close(); pick(i) }.heightIn(min = if (room.flat) 46.dp else 50.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Txt(options[i], Modifier.weight(1f), 17, if (i == chosen) Bold else androidx.compose.ui.text.font.FontWeight.Normal, max = 2); if (i == chosen) Glyph(Ic.CHECK, 20.dp, C.ice) } }; repeat(columns - line.size) { Spacer(Modifier.weight(1f)) } } } } })
}
