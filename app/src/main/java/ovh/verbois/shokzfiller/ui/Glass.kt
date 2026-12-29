package ovh.verbois.shokzfiller.ui

import kotlin.math.roundToInt
import kotlin.math.floor
import dev.chrisbanes.haze.glass.GlassTransformTarget
import androidx.compose.ui.util.lerp
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.State
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.draw.dropShadow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import ovh.verbois.shokzfiller.R

/** What the glass surfaces see behind them. Only page content registers itself in it. */
val LocalHaze = compositionLocalOf { HazeState() }

/** Height covered by the floating bars at the bottom of the window. */
val LocalBottomBars = compositionLocalOf { 0.dp }

/** What a scrolling list must leave free so that it can pass under the glass. */
val LocalListPadding = compositionLocalOf { PaddingValues() }

val capsule = RoundedCornerShape(percent = 50)

/** The veil of an ordinary surface: light and thin, so that what is behind stays visible. */
val GLASS = Color(0x14B4C8F0)

/** Menus and dialogs carry long text over a busy page: a denser veil. */
val DENSE_GLASS = Color(0xB3182136)

/**
 * A floating piece of glass, refracting what is behind it. Older phones get a simpler material,
 * down to a plain veil. It must never sit inside a [hazeSource].
 */
@Composable
fun Modifier.glass(shape: RoundedCornerShape = capsule, tint: Color = GLASS): Modifier {
    val touches = remember { MutableInteractionSource() }
    return reportPresses(touches)
        .dropShadow(shape, Shadow(radius = 18.dp, color = Color.Black.copy(alpha = 0.35f), offset = DpOffset(0.dp, 6.dp)))
        .hazeGlass(
            input = HazeInput.Sources(LocalHaze.current),
            interactionSource = touches,
            // The glass swells under the finger with what it carries.
            interactionTransformTarget = GlassTransformTarget.MaterialAndContent,
            style =
                // The clear style looks the same whether the phone is in light or dark mode.
                GlassStyle.clear.then {
                    shape(shape)
                    tint(tint)
                    optics {
                        copy(
                            // Just enough for labels to win over the text passing underneath; menus and
                            // dialogs hold long text and blur it away.
                            blurRadius = OpticalSizeValue.Fixed(if (tint == DENSE_GLASS) 24.dp else 6.dp),
                            refractionStrength = 1f,
                            refractionHeightFraction = 0.4f,
                            refractionDisplacement = 24.dp,
                        )
                    }
                    specularIntensity(0.9f)
                    ambientResponse(0.2f)
                    chromaMultiplier(1.8f)
                    // Clear lifts dark content to grey; over a dark app the glass must stay as dark as what it covers.
                    whitePoint(0.03f)
                    contrast(0f)
                    chromaticAberrationStrength(0.1f)
                    edgeOutline(Color.White.copy(alpha = 0.22f), 0.8.dp)
                    rimHighlight(1f, 1.5.dp, 0.3f)
                    // Without refraction nor blur, only an opaque veil keeps the labels readable.
                    fallbackColor(Color(0xE61B2338))
                    interactionLightRadiusFraction(0.9f)
                    pressed {
                        animate(spring(stiffness = 700f), spring(dampingRatio = 0.45f, stiffness = 300f)) {
                            scale(1.04f)
                            lightingIntensity(0.8f)
                            refractionMultiplier(1.5f)
                        }
                    }
                },
        )
        .clip(shape)
}

/** Tells the glass where it is touched, without taking the gesture from what it carries. */
private fun Modifier.reportPresses(source: MutableInteractionSource): Modifier =
    pointerInput(source) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val press = PressInteraction.Press(down.position)
            source.tryEmit(press)
            waitForUpOrCancellation(PointerEventPass.Initial)
            source.tryEmit(PressInteraction.Release(press))
        }
    }

/** A glass surface with the right text colour. */
@Composable
fun GlassBox(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = capsule,
    tint: Color = GLASS,
    content: @Composable () -> Unit,
) =
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(modifier.glass(shape, tint), propagateMinConstraints = true) { content() }
    }

/** Content that fills the window and scrolls under a floating header. */
@Composable
fun GlassPage(
    header: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var height by remember { mutableStateOf(0) }
    val top = with(LocalDensity.current) { height.toDp() }
    val bottom = LocalBottomBars.current
    Box(modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalListPadding provides PaddingValues(top = top, bottom = bottom + 8.dp),
            // A page may be the root of its own window, with nothing above to set the text colour.
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
        ) {
            Box(Modifier.fillMaxSize().hazeSource(LocalHaze.current).background(MaterialTheme.colorScheme.background)) {
                content()
            }
        }
        // Rows fade out before reaching the clock.
        Box(
            Modifier.fillMaxWidth()
                .height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp)
                .background(
                    Brush.verticalGradient(
                        0f to MaterialTheme.colorScheme.background,
                        0.75f to MaterialTheme.colorScheme.background.copy(alpha = 0.9f),
                        1f to Color.Transparent)))
        Column(
            Modifier.fillMaxWidth()
                .onSizeChanged { height = it.height }
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = header,
        )
    }
}

/** A title capsule at the start and the actions gathered in another at the end. */
@Composable
fun GlassTopBar(
    title: @Composable () -> Unit,
    navigation: @Composable () -> Unit = {},
    actions: (@Composable RowScope.() -> Unit)? = null,
) =
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            GlassBox {
                Row(Modifier.heightIn(min = 48.dp).padding(end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    navigation()
                    CompositionLocalProvider(
                        androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold),
                    ) {
                        Box(Modifier.padding(start = 6.dp)) { title() }
                    }
                }
            }
        }
        if (actions != null) {
            GlassBox(Modifier.padding(start = 8.dp)) {
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    content = actions)
            }
        }
    }

/**
 * Entries under one sliding lens marking the current one. [position] is read while drawing, and may
 * lie between two entries: the lens then stretches from one to the other like a drop. With
 * [onDrag], the lens can also be pulled along with the finger.
 */
@Composable
fun LensRow(
    count: Int,
    position: () -> Float,
    modifier: Modifier = Modifier,
    arrangement: Arrangement.Horizontal = Arrangement.Start,
    onDrag: ((Int) -> Unit)? = null,
    item: @Composable RowScope.(Int, Modifier) -> Unit,
) {
    // Left and right edges of each entry inside the row.
    val bounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    var finger by remember { mutableStateOf<Float?>(null) }
    val select by rememberUpdatedState(onDrag)
    fun under(x: Float): Float {
        val centres = (0 until count).mapNotNull { i -> bounds[i]?.let { (it.first + it.second) / 2 } }
        if (centres.size < count) return position()
        if (x <= centres.first()) return 0f
        for (i in 1 until count) {
            if (x <= centres[i]) return i - 1 + (x - centres[i - 1]) / (centres[i] - centres[i - 1])
        }
        return count - 1f
    }
    val drag =
        if (onDrag == null) {
            Modifier
        } else {
            Modifier.pointerInput(count) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        finger?.let { select?.invoke(under(it).roundToInt()) }
                        finger = null
                    },
                    onDragCancel = { finger = null },
                ) { change, _ ->
                    change.consume()
                    finger = change.position.x
                }
            }
        }
    Row(
        modifier.then(drag).drawBehind {
            val at = finger?.let(::under) ?: position()
            val from = floor(at).toInt().coerceIn(0, count - 1)
            val start = bounds[from] ?: return@drawBehind
            val end = bounds[(from + 1).coerceAtMost(count - 1)] ?: start
            val part = (at - from).coerceIn(0f, 1f)
            // The leading edge runs ahead of the trailing one, which makes the stretch.
            val left = lerp(start.first, end.first, part * part)
            val right = lerp(start.second, end.second, 1 - (1 - part) * (1 - part))
            val round = CornerRadius(size.height / 2)
            drawRoundRect(Color(0x2EFFFFFF), Offset(left, 0f), Size(right - left, size.height), round)
            drawRoundRect(Color(0x55FFFFFF), Offset(left, 0f), Size(right - left, size.height), round, style = Stroke(1.dp.toPx()))
        },
        horizontalArrangement = arrangement,
    ) {
        repeat(count) { i ->
            item(i, Modifier.onPlaced { bounds[i] = it.positionInParent().x to it.positionInParent().x + it.size.width })
        }
    }
}

/** A springy slide of the lens to [index]. */
@Composable
fun lensPosition(index: Int): State<Float> =
    animateFloatAsState(index.toFloat(), spring(dampingRatio = 0.75f, stiffness = 260f), label = "lens")

/** Segmented tabs in one capsule; they scroll when translations make them too long. */
@Composable
fun GlassTabs(
    titles: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    position: (() -> Float)? = null,
    onSelect: (Int) -> Unit,
) =
    GlassBox(modifier.fillMaxWidth()) {
        val slide by lensPosition(selected)
        BoxWithConstraints(Modifier.padding(4.dp)) {
            val width = maxWidth
            LensRow(
                titles.size,
                position ?: { slide },
                Modifier.horizontalScroll(rememberScrollState()).widthIn(min = width),
                Arrangement.SpaceBetween,
            ) { i, placed ->
                Text(
                    titles[i],
                    placed.clip(capsule)
                        .selectable(i == selected, role = Role.Tab) { onSelect(i) }
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    color = if (i == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }

/** A dialog made of glass, refracting the page it was opened from. */
@Composable
fun GlassAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) =
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = Modifier.glass(RoundedCornerShape(32.dp), DENSE_GLASS),
        dismissButton = dismissButton,
        title = title,
        text = text,
        shape = RoundedCornerShape(32.dp),
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
    )

/** A list passing under the glass, with its loading bar, error and empty message. */
@Composable
fun <T> GlassList(listing: Listing<T>, empty: String, retry: () -> Unit, rows: LazyListScope.() -> Unit) {
    val padding = LocalListPadding.current
    if (!listing.loading && listing.error.isEmpty() && listing.items?.isEmpty() == true) {
        Box(Modifier.fillMaxSize().padding(padding)) { Hint(empty) }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
        if (listing.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) }
        if (listing.error.isNotEmpty()) {
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(listing.error, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                    TextButton(retry) { Text(stringResource(R.string.retry)) }
                }
            }
        }
        rows()
    }
}
