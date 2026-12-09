package io.github.janek86.boxes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.janek86.boxes.R
import io.github.janek86.boxes.data.Place
import io.github.janek86.boxes.domain.matching
import io.github.janek86.boxes.domain.moveTargets

/**
 * Full screen list of places to move something into, with their paths and a filter.
 * [onPick] gets null for the top of the house, offered only when [allowTop] (places, not items).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveDialog(
    places: List<Place>,
    moving: String?,
    current: String?,
    allowTop: Boolean,
    model: ActionViewModel,
    onDismiss: () -> Unit,
    onPick: (placeId: String?) -> Unit,
) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
    var query by rememberSaveable { mutableStateOf("") }
    val targets = remember(places, moving, current) { moveTargets(places, moving, current) }
    val shown = remember(targets, query) { targets.matching(query) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.move_to)) },
                navigationIcon = { BackButton(onDismiss) },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding(), Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                query, { query = it.take(100) }, Modifier.fillMaxWidth().padding(16.dp, 0.dp),
                placeholder = { Text(stringResource(R.string.move_filter)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                singleLine = true,
            )
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Box(Modifier.padding(16.dp, 0.dp)) { ErrorText(model.error) }
            LazyColumn(Modifier.fillMaxSize()) {
                if (allowTop && current != null && query.isBlank()) {
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.move_top)) },
                            modifier = Modifier.clickable(enabled = !model.busy) { onPick(null) },
                        )
                    }
                }
                if (targets.isEmpty()) {
                    item { Box(Modifier.padding(16.dp, 12.dp)) { Text(stringResource(R.string.move_no_targets)) } }
                }
                items(shown, key = { it.place.id }) { target ->
                    ListItem(
                        headlineContent = { Text(target.place.name) },
                        supportingContent = if (target.place.parentId != null) {
                            {
                                Text(
                                    target.path.substringBeforeLast(" › "),
                                    maxLines = 1, overflow = TextOverflow.StartEllipsis,
                                )
                            }
                        } else null,
                        modifier = Modifier.clickable(enabled = !model.busy) { onPick(target.place.id) },
                    )
                }
            }
        }
    }
}
