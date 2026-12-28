package ovh.verbois.shokzfiller.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** From this width on, the navigation moves to the side. */
val RAIL_WIDTH = 600.dp

/** From this width on, the settings show their list and a sub-page side by side. */
val TWO_PANE_WIDTH = 840.dp

/** Widest a list of titles, or a form, stays comfortable to read. */
val LIST_WIDTH = 840.dp
val FORM_WIDTH = 640.dp

@Composable
fun windowWidth(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }

/** Fills the space up to [max], centred beyond that. */
fun Modifier.readable(max: Dp = LIST_WIDTH): Modifier = fillMaxWidth().wrapContentWidth().widthIn(max = max)
