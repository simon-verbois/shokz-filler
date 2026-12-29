package ovh.verbois.shokzfiller.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.player.Playable

/** The logo, top left of every main page as in the desktop sidebar. */
@Composable
fun Logo() =
    androidx.compose.foundation.Image(
        painterResource(R.drawable.logo), stringResource(R.string.shokz_filler), Modifier.padding(start = 12.dp, end = 4.dp).size(32.dp))

@Composable
fun Glyph(@DrawableRes id: Int, description: String?, modifier: Modifier = Modifier) =
    Icon(painterResource(id), description, modifier.size(24.dp))

@Composable
fun Action(@DrawableRes id: Int, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    IconButton(onClick, modifier) { Glyph(id, description) }

data class MenuItem(val label: String, val enabled: Boolean = true, val checked: Boolean = false, val onClick: () -> Unit)

@Composable
fun OverflowMenu(items: List<MenuItem>, description: String = stringResource(R.string.more_options)) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Default.MoreVert, description) }
        DropdownMenu(open, { open = false }) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text((if (item.checked) "✓ " else "") + item.label) },
                    enabled = item.enabled,
                    onClick = {
                        open = false
                        item.onClick()
                    })
            }
        }
    }
}

/** The top bar turned into a search field. */
@Composable
fun SearchBar(query: String, hint: String, onChange: (String) -> Unit, onSearch: () -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    TopAppBar(
        navigationIcon = { IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.close_search)) } },
        title = {
            TextField(
                query,
                onChange,
                Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text(hint, maxLines = 1) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions =
                    KeyboardActions(onSearch = {
                        keyboard?.hide()
                        onSearch()
                    }),
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
            )
        },
        actions = {
            if (query.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Default.Close, stringResource(R.string.clear)) }
        },
    )
}

/** Play, pause or the download fill of one row. */
@Composable
fun PlayButton(app: ShokzApp, item: Playable) {
    val flow =
        remember(item.id) {
            app.player.state
                .map { if (it.id == item.id && it.error.isEmpty()) it.loading to it.playing else null }
                .distinctUntilChanged()
        }
    val state by flow.collectAsState(null)
    IconButton({ app.player.toggle(item) }) {
        val (loading, playing) = state ?: (null to false)
        when {
            loading != null -> {
                if (loading > 0f) CircularProgressIndicator({ loading }, Modifier.size(24.dp))
                else CircularProgressIndicator(Modifier.size(24.dp))
            }
            playing -> Glyph(R.drawable.ic_pause, stringResource(R.string.pause))
            else -> Icon(Icons.Default.PlayArrow, stringResource(R.string.listen))
        }
    }
}

/** Loading bar, error with retry, or the message of an empty list. */
@Composable
fun <T> ListStatus(listing: Listing<T>, empty: String, retry: () -> Unit) {
    Column {
        if (listing.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (listing.error.isNotEmpty()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(listing.error, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                TextButton(retry) { Text(stringResource(R.string.retry)) }
            }
        }
        if (!listing.loading && listing.error.isEmpty() && listing.items?.isEmpty() == true) Hint(empty)
    }
}

@Composable
fun Hint(text: String, action: String = "", onClick: () -> Unit = {}) =
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action.isNotEmpty()) Button(onClick) { Text(action) }
    }

@Composable
fun Title(text: String, subtitle: String = "") =
    Column {
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotEmpty()) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    // Focused with the name selected: typing replaces it.
    var name by
        rememberSaveable(stateSaver = TextFieldValue.Saver) {
            mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
        }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, Modifier.focusRequester(focus), singleLine = true) },
        confirmButton = { TextButton({ onDone(name.text.trim()) }, enabled = name.text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )

/** A list row: tap for the main action, with optional leading and trailing controls. */
@Composable
fun Line(
    title: String,
    subtitle: String = "",
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: @Composable (() -> Unit)? = null,
    onSubtitle: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = if (leading == null) 16.dp else 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f).padding(horizontal = if (leading == null) 0.dp else 8.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    if (onSubtitle != null) Modifier.clickable(onClick = onSubtitle) else Modifier,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}
