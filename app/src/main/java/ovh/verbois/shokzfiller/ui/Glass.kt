package ovh.verbois.shokzfiller.ui

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.animation.core.Spring
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.ceil
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import android.graphics.BlurMaskFilter
import android.os.Build
import kotlin.math.roundToInt
import kotlin.math.floor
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.ProvideTextStyle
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ovh.verbois.shokzfiller.R

/** Height covered by the floating bars at the bottom of the window. */
val LocalBottomBars = compositionLocalOf { 0.dp }

/** What a scrolling list must leave free so that it can pass under the glass. */
val LocalListPadding = compositionLocalOf { PaddingValues() }

val capsule = RoundedCornerShape(percent = 50)

/** How far a moving bar is from its place, in pixels: its panes keep the lights of that place. */
val LocalPaneShift = staticCompositionLocalOf<() -> Offset> { { Offset.Zero } }

/** Veils laid over the page's lights; menus and dialogs hold text over anything, so theirs is opaque. */
val GLASS = Color(0x4D162036)
val DENSE_GLASS = Color(0xFF182136)
val ACCENT_GLASS = Color(0xF017626A)

/** Over what a pane bends, which is already dimmed. */
private val CLEAR_GLASS = Color(0x33162036)

/**
 * A pane of glass. In a floating bar (see [LocalRefraction]) it bends and blurs what passes
 * underneath; anywhere else it is painted from the page's lights, and nothing is recomputed while
 * a list moves. It swells a little under the finger unless [still].
 */
@Composable
fun Modifier.glass(shape: RoundedCornerShape = capsule, tint: Color = GLASS, still: Boolean = false): Modifier {
    val ambient = rememberAmbient()
    val shift = LocalPaneShift.current
    var origin by remember { mutableStateOf(IntOffset.Zero) }
    val touch = remember { mutableStateOf(Offset.Zero) }
    val pressed = remember { mutableStateOf(false) }
    val press = animateFloatAsState(
        if (pressed.value) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 420f), label = "glass press")
    val dense = tint.alpha > 0.9f
    val refraction = LocalRefraction.current.takeIf { tint == GLASS }
    val live = refraction != null
    val bent = if (refraction != null && Build.VERSION.SDK_INT >= 33) refraction.pane() else Modifier
    val swell =
        if (still || tint == DENSE_GLASS) {
            Modifier
        } else {
            Modifier.graphicsLayer {
                // The same few pixels whatever the size.
                val scale = 1f + (8.dp.toPx() / size.maxDimension.coerceAtLeast(1f)).coerceAtMost(0.1f) * press.value
                scaleX = scale
                scaleY = scale
            }
        }
    return pointerInput(Unit) {
        awaitEachGesture {
            touch.value = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position
            pressed.value = true
            try {
                waitForUpOrCancellation(PointerEventPass.Final)
            } finally {
                pressed.value = false
            }
        }
    }.then(swell).then(bent).onGloballyPositioned { origin = it.restingPlace(shift) }.drawWithCache {
        val width = size.width
        val height = size.height
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = Path().apply { addOutline(outline) }
        val lights = if (dense || live) null else ShaderBrush(ambient.shader(origin.toOffset(), glass = true))
        val sheen = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.09f), 0.45f to Color.Transparent, 1f to Color.White.copy(alpha = 0.03f))
        // Lit from the top left, and by reflection at the opposite corner.
        val reach = size.minDimension.coerceAtLeast(1f)
        val rim = Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.62f),
            0.3f to Color.White.copy(alpha = 0.2f),
            0.7f to Color.White.copy(alpha = 0.14f),
            1f to Color.White.copy(alpha = 0.46f),
            start = Offset(size.width / 2 - reach * 0.35f, 0f),
            end = Offset(size.width / 2 + reach * 0.35f, size.height),
        )
        val line = Stroke(1.6.dp.toPx())
        // Fades inwards in steps too faint to show as a frame.
        val glow = listOf(3.dp, 6.dp, 10.dp).map { Stroke(it.toPx()) }
        val round = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
        val drop = Paint().asFrameworkPaint().apply {
            isAntiAlias = true
            color = 0x73000000
            maskFilter = BlurMaskFilter(9.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
        }
        val down = 5.dp.toPx()
        // Kept as a texture: the shadow, clips and strokes are not drawn again while a list scrolls.
        val margin = 28.dp.toPx().roundToInt()
        val pane = obtainGraphicsLayer().apply { compositingStrategy = CompositingStrategy.Offscreen }
        pane.record(size = IntSize(ceil(size.width).toInt() + 2 * margin, ceil(size.height).toInt() + 2 * margin)) {
            translate(margin.toFloat(), margin.toFloat()) {
                // Only around the pane, which would otherwise show its own shadow.
                clipPath(path, ClipOp.Difference) {
                    drawContext.canvas.nativeCanvas.drawRoundRect(0f, down, width, height + down, round, round, drop)
                }
                clipPath(path) {
                    val area = Size(width, height)
                    if (lights != null) drawRect(lights, size = area)
                    drawRect(if (live) CLEAR_GLASS else tint, size = area)
                    drawRect(sheen, size = area)
                    // Strokes straddle the edge and lose their outer half to the clip.
                    if (!dense) glow.forEach { drawOutline(outline, Color.White.copy(alpha = 0.014f), style = it) }
                    drawOutline(outline, rim, style = line)
                }
            }
        }
        onDrawBehind {
            translate(-margin.toFloat(), -margin.toFloat()) { drawLayer(pane) }
            val light = if (still) 0f else press.value.coerceIn(0f, 1f)
            if (light > 0.01f) {
                val radius = 70.dp.toPx()
                clipPath(path) {
                    drawCircle(
                        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.2f * light), Color.Transparent), touch.value, radius),
                        radius, touch.value)
                }
            }
        }
    }.clip(shape)
}

/** A glass surface with the right text colour. */
@Composable
fun GlassBox(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = capsule,
    tint: Color = GLASS,
    still: Boolean = false,
    content: @Composable () -> Unit,
) =
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(modifier.glass(shape, tint, still), propagateMinConstraints = true) { content() }
    }

/**
 * Content that fills the window and scrolls under a floating header. The header is measured first,
 * so that the very first frame of a page already leaves it the right room.
 *
 * [tabs] sit under the header; they tuck away behind it while a list is scrolled down, and come
 * back on the way up. Lists keep the room of the whole header, so they never jump.
 */
@Composable
fun GlassPage(
    header: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    tabs: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val bottom = LocalBottomBars.current
    val density = LocalDensity.current
    val accessibility = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    val retreat = remember(density) { BarRetreat(with(density) { 24.dp.toPx() }) { accessibility.isTouchExplorationEnabled } }
    val touring = LocalTourTargets.current != null
    val away =
        animateFloatAsState(
            if (tabs != null && retreat.away && !touring) 1f else 0f,
            spring(Spring.DampingRatioNoBouncy, stiffness = 500f), label = "tabs")
    var travel by remember { mutableStateOf(0) }
    val refraction = rememberRefraction()
    val status = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    // Once invisible, they go right out of the window: nothing must take the taps between the bars.
    val tuck: () -> Float = remember { { if (away.value >= 1f) -10f * travel else -away.value * travel } }
    val slide = LocalPaneShift.current
    val shift: () -> Offset = remember(slide) { { slide() + Offset(0f, tuck()) } }
    SubcomposeLayout(modifier.fillMaxSize()) { constraints ->
        val loose = constraints.copy(minHeight = 0)
        val bar =
            subcompose("header") {
                CompositionLocalProvider(LocalRefraction provides refraction) {
                    Column(
                        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        content = header,
                    )
                }
            }.single().measure(loose)
        val row =
            tabs?.let {
                subcompose("tabs") {
                    CompositionLocalProvider(
                        LocalPaneShift provides shift, LocalBarRetreat provides retreat, LocalRefraction provides refraction,
                    ) {
                        Box(
                            Modifier.fillMaxWidth()
                                .graphicsLayer {
                                    translationY = tuck()
                                    alpha = 1f - away.value
                                }
                                .onSizeChanged { size -> travel = size.height }
                                .onFocusChanged { focus -> if (focus.hasFocus) retreat.show() }
                                .padding(start = 12.dp, top = 2.dp, end = 12.dp, bottom = 6.dp),
                        ) { it() }
                    }
                }.single().measure(loose)
            }
        val top = (bar.height + (row?.height ?: 0)).toDp()
        val page =
            subcompose("page") {
                Box(Modifier.fillMaxSize().then(refraction?.behind ?: Modifier)) {
                    CompositionLocalProvider(
                        LocalListPadding provides PaddingValues(top = top + 8.dp, bottom = bottom + 8.dp),
                        // A page may be the root of its own window, with nothing above to set the text colour.
                        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                    ) {
                        Box(Modifier.fillMaxSize().still(slide).ambient())
                        Box(Modifier.fillMaxSize().nestedScroll(retreat)) { content() }
                    }
                    // As in Arche: rows pass whole between the panes, and only dissolve behind the
                    // status bar and under the bars at the bottom.
                    EdgeFade(status + 24.dp, Modifier, 0f to 1f, 1f to 0f)
                    EdgeFade(bottom + 8.dp, Modifier.align(Alignment.BottomCenter), 0f to 0f, 0.4f to 0.82f, 1f to 0.94f)
                }
            }.single().measure(constraints)
        layout(page.width, page.height) {
            page.place(0, 0)
            row?.place(0, bar.height)
            bar.place(0, 0)
        }
    }
}

/** Keeps text readable over whatever passes behind clear glass. */
private val HALO = Shadow(Color(0xB0000000), blurRadius = 12f)

/** The name of a page: one that is too long for the bar gets a little smaller before it is cut. */
@Composable
fun BarTitle(text: String) =
    Text(
        text,
        autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = LocalTextStyle.current.fontSize, stepSize = 0.5.sp),
        style = LocalTextStyle.current.copy(shadow = HALO),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )

/** A title capsule at the start and the actions gathered in another at the end. */
@Composable
fun GlassTopBar(
    title: @Composable () -> Unit,
    navigation: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) =
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            GlassBox {
                Row(Modifier.heightIn(min = 48.dp).padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    navigation?.invoke()
                    CompositionLocalProvider(
                        LocalTextStyle provides MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold),
                    ) {
                        Box(Modifier.padding(start = if (navigation == null) 16.dp else 6.dp)) { title() }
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
 * Entries under one sliding [lens] marking the current one. Between two entries, it stretches from
 * one to the other like a drop. With [onDrop], it can also be pulled along with the finger, and
 * tells which entry it was left on.
 */
@Composable
fun LensRow(
    count: Int,
    selected: Int,
    lens: Animatable<Float, AnimationVector1D>,
    modifier: Modifier = Modifier,
    arrangement: Arrangement.Horizontal = Arrangement.Start,
    onDrop: ((Int) -> Unit)? = null,
    item: @Composable RowScope.(Int, Modifier) -> Unit,
) {
    // Left and right edges of each entry inside the row.
    val bounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val drop by rememberUpdatedState(onDrop)
    val current by rememberUpdatedState(selected)
    val scope = rememberCoroutineScope()
    fun back() {
        scope.launch { lens.animateTo(current.toFloat(), LENS_SPRING) }
    }
    fun under(x: Float): Float {
        if (bounds.size < count) return lens.value
        val first = bounds.getValue(0)
        var previous = (first.first + first.second) / 2
        if (x <= previous) return 0f
        for (i in 1 until count) {
            val edge = bounds.getValue(i)
            val center = (edge.first + edge.second) / 2
            if (x <= center) return i - 1 + (x - previous) / (center - previous)
            previous = center
        }
        return count - 1f
    }
    val drag =
        if (onDrop == null) {
            Modifier
        } else {
            Modifier.pointerInput(count) {
                detectHorizontalDragGestures(
                    // From where the finger left it, without going back to the current entry first.
                    onDragEnd = { lens.value.roundToInt().let { if (it == current) back() else drop?.invoke(it) } },
                    onDragCancel = { back() },
                ) { change, _ ->
                    change.consume()
                    scope.launch { lens.snapTo(under(change.position.x)) }
                }
            }
        }
    Row(
        modifier.then(drag).drawBehind {
            val at = lens.value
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
            item(i, Modifier.onPlaced {
                val left = it.positionInParent().x
                val right = left + it.size.width
                val previous = bounds[i]
                if (previous?.first != left || previous.second != right) bounds[i] = left to right
            })
        }
    }
}

/** How the lens slides from one entry to another. */
val LENS_SPRING = spring<Float>(dampingRatio = 0.75f, stiffness = 260f)

/** A lens that slides to [selected] on its spring, whatever the page does. */
@Composable
fun rememberLens(selected: Int): Animatable<Float, AnimationVector1D> {
    val lens = remember { Animatable(selected.toFloat()) }
    LaunchedEffect(selected) { lens.animateTo(selected.toFloat(), LENS_SPRING) }
    return lens
}

/** Segmented tabs in one capsule, with equal space for each when [fixed] is set. */
@Composable
fun GlassTabs(
    titles: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    lens: Animatable<Float, AnimationVector1D> = rememberLens(selected),
    fixed: Boolean = false,
    onSelect: (Int) -> Unit,
) =
    GlassBox(modifier.fillMaxWidth(), still = true) {
        BoxWithConstraints(Modifier.padding(if (fixed) 2.dp else 4.dp)) {
            val row =
                if (fixed) {
                    Modifier.fillMaxWidth().heightIn(min = 38.dp).height(IntrinsicSize.Min)
                } else {
                    Modifier.horizontalScroll(rememberScrollState()).widthIn(min = maxWidth)
                }
            LensRow(titles.size, selected, lens, row, Arrangement.SpaceBetween, onDrop = onSelect.takeIf { fixed }) { i, placed ->
                val tab = if (fixed) placed.weight(1f).fillMaxHeight() else placed
                Box(
                    tab.clip(capsule).selectable(i == selected, role = Role.Tab) { onSelect(i) }
                        .padding(horizontal = if (fixed) 6.dp else 18.dp, vertical = if (fixed) 2.dp else 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        titles[i],
                        color = if (i == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        style = (if (fixed) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge).copy(shadow = HALO),
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = if (fixed) Int.MAX_VALUE else 1,
                    )
                }
            }
        }
    }

/** A glass panel with a denser tint for long text. */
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
        title =
            title?.let {
                {
                    ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), it)
                }
            },
        text = text,
        shape = RoundedCornerShape(32.dp),
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
    )

/** Pulling [content] down calls [refresh]; it is told whether the spinner shows the loading already. */
@Composable
fun PullBox(loading: Boolean, refresh: () -> Unit, content: @Composable (pulled: Boolean) -> Unit) {
    val top = LocalListPadding.current.calculateTopPadding()
    val state = rememberPullToRefreshState()
    var pulled by remember { mutableStateOf(false) }
    val busy by rememberUpdatedState(loading)
    // The spinner stays as long as the load it asked for; one too quick to be seen ends it as well.
    LaunchedEffect(pulled) {
        if (!pulled) return@LaunchedEffect
        withTimeoutOrNull(1_000) { snapshotFlow { busy }.first { it } }
        snapshotFlow { busy }.first { !it }
        pulled = false
    }
    PullToRefreshBox(
        isRefreshing = pulled,
        onRefresh = {
            pulled = true
            refresh()
        },
        modifier = Modifier.fillMaxSize(),
        state = state,
        indicator = {
            // Below the header, which lies over the list.
            PullToRefreshDefaults.Indicator(state, pulled, Modifier.align(Alignment.TopCenter).padding(top = top))
        },
    ) {
        content(pulled)
    }
}

/** A list passing under the glass, with its loading bar, error and empty message. */
@Composable
fun <T> GlassList(listing: Listing<T>, empty: String, retry: () -> Unit, refresh: () -> Unit = retry, rows: LazyListScope.() -> Unit) {
    val padding = LocalListPadding.current
    PullBox(listing.loading, refresh) { pulled ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            // An empty list can be pulled too.
            if (!listing.loading && listing.error.isEmpty() && listing.items?.isEmpty() == true) {
                item { Box(Modifier.fillParentMaxSize()) { Hint(empty) } }
                return@LazyColumn
            }
            if (listing.loading && !pulled) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) }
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
}
