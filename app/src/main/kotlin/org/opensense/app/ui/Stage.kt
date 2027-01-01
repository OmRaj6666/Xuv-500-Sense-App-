package org.opensense.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import org.opensense.app.R
import org.opensense.car3d.*
import kotlin.math.roundToInt

/** What the picture behind the screens should look like, and how the user has turned it. */
@Stable class Stage {
    /** Radians added by dragging. Forgotten when the camera moves on. */
    var turned by mutableFloatStateOf(0f); var tilted by mutableFloatStateOf(0f)
    var scroll by mutableIntStateOf(0)
    var size by mutableStateOf(IntSize.Zero)
    var camera by mutableStateOf<Camera?>(null)
    fun drag(x: Float, y: Float, density: Float) { turned += x / density * .009f; tilted = (tilted + y / density * .004f).coerceIn(-.5f, .8f) }
    fun straight() { turned = 0f; tilted = 0f }
}
val LocalStage = staticCompositionLocalOf<Stage> { error("no stage") }
/** @param lift how far above the pin, or below it when negative. @param aside how far the words stand from the line. */
class PinLabel(val pin: Pin, val text: String, val color: Color, val lift: Int, val aside: Int = 0, val go: (() -> Unit)? = null)

/** Tests have no graphics chip, so they put a picture here instead. */
val LocalStandIn = staticCompositionLocalOf<(@Composable (Shot, Window) -> Unit)?> { null }

/** The one 3D car. It stays put while screens change over it; only its pose moves. */
@Composable fun CarStage(stage: Stage, shot: Shot, window: Window, pose: Pose, shown: Boolean, labels: List<PinLabel>, modifier: Modifier = Modifier, plate: String = "") {
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(350), label = "car")
    var awake by remember { mutableStateOf(shown) }; var broken by remember { mutableStateOf(false) }
    val quiet = calm(); val standIn = LocalStandIn.current
    LaunchedEffect(shown) { if (shown) awake = true else { delay(400); awake = false } }
    val turned = remember(pose, stage.turned, stage.tilted) { pose.with { this[Pose.ROUND] += stage.turned; this[Pose.UP] = (this[Pose.UP] + stage.tilted).coerceIn(.02f, 1.5f) } }
    Box(modifier.graphicsLayer { this.alpha = alpha; translationY = -stage.scroll.toFloat() }) {
        when {
            standIn != null -> { if (shown) standIn(shot, window); LaunchedEffect(pose, stage.size) { if (stage.size.width > 0) stage.camera = Camera(turned, stage.size.width, stage.size.height) } }
            broken -> Image(painterResource(R.drawable.car_still), "The car", Modifier.fillMaxWidth().padding(top = 96.dp).align(Alignment.TopCenter), contentScale = ContentScale.FillWidth)
            else -> AndroidView({ context -> CarView(context).apply {
                still = quiet
                listener = object : CarView.Listener { override fun drawn(camera: Camera) { stage.camera = camera }; override fun failed() { broken = true } }
                show(turned, jump = true)
                setPlate(plate)
            } }, Modifier.fillMaxSize().semantics { contentDescription = "3D model of the car" }) { view -> view.setActive(awake); view.setPlate(plate); view.show(turned, if (stage.turned != 0f || stage.tilted != 0f) 260 else 650) }
        }
        if (shown && !broken) labels.forEach { label -> key(label.pin) { Tag(stage, label) } }
    }
}
/** A small label standing on a point of the car, following it while the car turns. */
@Composable internal fun Tag(stage: Stage, label: PinLabel) = if (label.go != null) LongTag(stage, label) else Column(Modifier.layout { measurable, _ ->
    val placed = measurable.measure(androidx.compose.ui.unit.Constraints())
    val camera = stage.camera; val box = stage.size
    layout(0, 0) {
        val at = camera?.place(label.pin) ?: return@layout
        val x = (at.first * box.width - placed.width / 2f).coerceIn(8f, maxOf(8f, box.width - placed.width - 8f))
        placed.place(x.roundToInt(), (at.second * box.height - placed.height - label.lift.dp.toPx()).roundToInt())
    }
}, horizontalAlignment = Alignment.CenterHorizontally) {
    Txt(label.text, Modifier.cockpitCard(RoundedCornerShape(14.dp), C.raised).padding(horizontal = 12.dp, vertical = 6.dp), 14, Bold, label.color, max = 1)
    Box(Modifier.size(1.5.dp, 12.dp).background(label.color))
}
/** A label on a long line, which can be pressed. The line ends on the pin; the words may stand a little aside. */
@Composable private fun LongTag(stage: Stage, label: PinLabel) {
    val point = { measured: androidx.compose.ui.layout.Placeable, scope: androidx.compose.ui.unit.Density, words: Boolean -> stage.camera?.place(label.pin)?.let { at -> with(scope) { val x = at.first * stage.size.width; val y = at.second * stage.size.height - stage.scroll; val far = label.lift.dp.toPx()
        if (words) androidx.compose.ui.unit.IntOffset((x + label.aside.dp.toPx() - measured.width / 2f).coerceIn(8f, maxOf(8f, stage.size.width - measured.width - 8f)).roundToInt(), (y - far - measured.height / 2f).roundToInt()) else androidx.compose.ui.unit.IntOffset((x - measured.width / 2f).roundToInt(), minOf(y, y - far).roundToInt()) } } }
    Box(Modifier.layout { m, _ -> val p = m.measure(androidx.compose.ui.unit.Constraints()); layout(0, 0) { point(p, this, false)?.let { p.place(it) } } }.size(1.5.dp, kotlin.math.abs(label.lift).dp).background(label.color.copy(alpha = .6f)))
    Box(Modifier.layout { m, _ -> val p = m.measure(androidx.compose.ui.unit.Constraints()); layout(0, 0) { point(p, this, true)?.let { p.place(it) } } }.tap(RoundedCornerShape(16.dp), onClick = label.go!!).heightIn(min = 48.dp), Alignment.Center) { Txt(label.text, Modifier.cockpitCard(RoundedCornerShape(16.dp), C.raised).padding(horizontal = 12.dp, vertical = 6.dp), 14, Bold, label.color, max = 1) }
}
/** Production-grade 3D-shaded cabin speaker drivers: Sony front doors, JBL rear doors, and dash tweeters. */
@Composable internal fun BoxScope.SpeakerOverlay(stage: Stage, playing: Boolean, compact: Boolean = false) {
    val beat = if (playing && !calm()) {
        rememberInfiniteTransition(label = "spk").animateFloat(
            0f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Restart), label = "wave"
        ).value
    } else 0f
    val excursion = if (playing && !calm()) {
        1f + 0.09f * sin(beat * 2f * Math.PI.toFloat())
    } else 1f
    val spots = listOf(
        Triple(Pin.SPEAKER_FL, "SONY", Color(0xFF8DD0FF)),
        Triple(Pin.SPEAKER_FR, "SONY", Color(0xFF8DD0FF)),
        Triple(Pin.SPEAKER_RL, "JBL", Color(0xFFFF6B1A)),
        Triple(Pin.SPEAKER_RR, "JBL", Color(0xFFFF6B1A)),
        Triple(Pin.TWEETER_L, "Tweeter", Color(0xFF52E0A6)),
        Triple(Pin.TWEETER_R, "Tweeter", Color(0xFF52E0A6)),
    )
    spots.forEach { (pin, brand, accent) ->
        val isTweeter = pin == Pin.TWEETER_L || pin == Pin.TWEETER_R
        val isJbl = brand == "JBL"
        val driverSize = when {
            compact && isTweeter -> 18.dp
            compact -> 26.dp
            isTweeter -> 26.dp
            else -> 40.dp
        }
        key(pin) {
            Column(
                Modifier.layout { measurable, _ ->
                    val placed = measurable.measure(androidx.compose.ui.unit.Constraints())
                    val camera = stage.camera; val box = stage.size
                    layout(0, 0) {
                        val at = camera?.place(pin) ?: return@layout
                        if (at.first !in -0.05f..1.05f || at.second !in -0.05f..1.05f) return@layout
                        val x = (at.first * box.width - placed.width / 2f).coerceIn(6f, maxOf(6f, box.width - placed.width - 6f))
                        val y = (at.second * box.height - placed.height / 2f).coerceIn(6f, maxOf(6f, box.height - placed.height - 6f))
                        placed.place(x.roundToInt(), y.roundToInt())
                    }
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 2.dp),
            ) {
                Canvas(Modifier.size(driverSize)) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = size.minDimension / 2f
                    // Pulsing acoustic pressure wave when audio is actively playing
                    if (playing) {
                        drawCircle(
                            accent.copy(alpha = (1f - beat) * 0.55f),
                            radius = r * (0.86f + beat * 0.48f),
                            center = c,
                            style = Stroke(1.6.dp.toPx()),
                        )
                    }
                    // Soft 3D contact shadow beneath bezel
                    drawCircle(
                        Brush.radialGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                            center = c + Offset(0f, r * 0.12f),
                            radius = r * 1.12f,
                        ),
                        radius = r * 1.12f,
                        center = c + Offset(0f, r * 0.12f),
                    )
                    // Brushed metallic outer mounting bezel
                    drawCircle(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF7B8591), Color(0xFF1E242C), Color(0xFF4B5562)),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height),
                        ),
                        radius = r * 0.96f,
                        center = c,
                    )
                    // Mounting screw notches on door woofers
                    if (!isTweeter) {
                        for (i in 0 until 6) {
                            val a = Math.toRadians(i * 60.0 + 30.0)
                            val sc = Offset(c.x + (r * 0.88f * cos(a)).toFloat(), c.y + (r * 0.88f * sin(a)).toFloat())
                            drawCircle(Color(0xFF0A0D11), radius = r * 0.055f, center = sc)
                            drawCircle(Color(0xFFA2ABB6), radius = r * 0.025f, center = sc - Offset(0.5f, 0.5f))
                        }
                    }
                    // Signature LED surround ring (Sony ice-blue / JBL orange-amber / Tweeter mint)
                    drawCircle(
                        accent.copy(alpha = if (playing) 0.92f else 0.48f),
                        radius = r * 0.80f,
                        center = c,
                        style = Stroke(if (isTweeter) 1.5.dp.toPx() else 2.2.dp.toPx()),
                    )
                    // Deep concave woven woofer cone / tweeter recess
                    val coneR = r * 0.74f
                    drawCircle(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF0A0D12), Color(0xFF202731), Color(0xFF0E1218)),
                            center = c - Offset(r * 0.08f, r * 0.10f),
                            radius = coneR * 1.15f,
                        ),
                        radius = coneR,
                        center = c,
                    )
                    if (isTweeter) {
                        // Silk-dome tweeter center + specular sheen
                        val domeR = r * 0.40f * excursion
                        drawCircle(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFFDCE8F2), accent.copy(alpha = 0.85f), Color(0xFF141B22)),
                                center = c - Offset(domeR * 0.30f, domeR * 0.30f),
                                radius = domeR * 1.2f,
                            ),
                            radius = domeR,
                            center = c,
                        )
                        drawCircle(Color.White.copy(alpha = 0.7f), radius = domeR * 0.18f, center = c - Offset(domeR * 0.28f, domeR * 0.28f))
                    } else {
                        // Concentric suspension ribs on woofer cone
                        drawCircle(Color.White.copy(alpha = 0.09f), radius = coneR * 0.80f, center = c, style = Stroke(1.dp.toPx()))
                        drawCircle(Color.White.copy(alpha = 0.07f), radius = coneR * 0.58f, center = c, style = Stroke(1.dp.toPx()))
                        // Sculpted 3D center dust cap (JBL signature orange / Sony dark metallic)
                        val capR = coneR * 0.38f * excursion
                        drawCircle(
                            Brush.radialGradient(
                                colors = if (isJbl) {
                                    listOf(Color(0xFFFFB27A), Color(0xFFFF5E14), Color(0xFF5A1D06))
                                } else {
                                    listOf(Color(0xFF6A7A8C), Color(0xFF1D2630), Color(0xFF0A0E14))
                                },
                                center = c - Offset(capR * 0.30f, capR * 0.30f),
                                radius = capR * 1.25f,
                            ),
                            radius = capR,
                            center = c,
                        )
                        drawCircle(
                            Color.White.copy(alpha = if (isJbl) 0.45f else 0.55f),
                            radius = capR * 0.16f,
                            center = c - Offset(capR * 0.28f, capR * 0.28f),
                        )
                    }
                }
                Box(
                    Modifier.background(C.ground.copy(alpha = 0.84f), CircleShape)
                        .border(0.75.dp, accent.copy(alpha = if (playing) 0.85f else 0.45f), CircleShape)
                        .padding(horizontal = if (compact) 5.dp else 7.dp, vertical = 1.5.dp),
                ) {
                    Txt(brand, size = if (compact) 9 else 10, weight = Bold, color = if (playing) accent else C.ink, max = 1)
                }
            }
        }
    }
}
/** Lets a finger turn the car. Up and down is left to scrolling where the page can scroll. */
fun Modifier.turnsCar(stage: Stage, tilt: Boolean = false) = pointerInput(stage, tilt) {
    if (tilt) detectDragGestures { change, by -> change.consume(); stage.drag(by.x, by.y, density) }
    else detectHorizontalDragGestures { change, x -> change.consume(); stage.drag(x, 0f, density) }
}
