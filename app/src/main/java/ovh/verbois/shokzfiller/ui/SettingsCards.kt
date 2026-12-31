package ovh.verbois.shokzfiller.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val CARD = RoundedCornerShape(24.dp)

// A still pane: a fill, a sheen and a lit rim, so a long page scrolls without recomputing anything.
private val FILL = Color(0x7A1B2540)
private val SHEEN = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.07f), 0.5f to Color.Transparent, 1f to Color.White.copy(alpha = 0.025f))
private val RIM = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.42f),
    0.3f to Color.White.copy(alpha = 0.12f),
    0.7f to Color.White.copy(alpha = 0.08f),
    1f to Color.White.copy(alpha = 0.3f),
)

/** A heading over rows gathered on one pane of glass. Put a [Hairline] between two rows. */
@Composable
fun SettingsCard(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth()) {
        title?.let {
            Text(it, Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.fillMaxWidth().clip(CARD).background(FILL).background(SHEEN).border(BorderStroke(1.dp, RIM), CARD),
            content = content)
    }

/** Starts past the icon tiles when the rows have some. */
@Composable
fun Hairline(start: Int = 16) =
    Box(Modifier.fillMaxWidth().padding(start = start.dp, end = 16.dp).heightIn(min = 1.dp)
        .background(Color.White.copy(alpha = 0.08f)))

/** Free content in a card, with the margins of a row. */
@Composable
fun CardBody(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp), content = content)

@Composable
private fun Labels(title: String, subtitle: String?, modifier: Modifier) =
    Column(modifier, Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        subtitle?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

/** A row that opens something: a page when it has an [icon], a list of choices otherwise. */
@Composable
fun LinkRow(title: String, subtitle: String?, icon: Painter? = null, selected: Boolean = false, onClick: () -> Unit) =
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) Color.White.copy(alpha = 0.1f) else Color.Transparent)
            .clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let {
            Box(
                Modifier.padding(end = 14.dp).size(34.dp).clip(RoundedCornerShape(11.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) { Icon(it, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary) }
        }
        Labels(title, subtitle, Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }

/** A switch with its explanation; the whole row toggles it. */
@Composable
fun SwitchRow(title: String, subtitle: String?, value: Boolean, onChange: (Boolean) -> Unit) =
    Row(
        Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Labels(title, subtitle, Modifier.weight(1f).padding(end = 12.dp))
        Switch(value, null)
    }
