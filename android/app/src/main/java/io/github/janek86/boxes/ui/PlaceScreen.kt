package io.github.janek86.boxes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.janek86.boxes.R
import io.github.janek86.boxes.data.Household
import io.github.janek86.boxes.data.Item
import io.github.janek86.boxes.data.ItemPhoto
import io.github.janek86.boxes.data.NewPlace
import io.github.janek86.boxes.data.Place
import io.github.janek86.boxes.data.PlaceChange
import io.github.janek86.boxes.data.Repository
import io.github.janek86.boxes.domain.Status
import io.github.janek86.boxes.domain.pathTo
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

private val kinds = mapOf(
    "room" to R.string.kind_room,
    "furniture" to R.string.kind_furniture,
    "box" to R.string.kind_box,
    "other" to R.string.kind_other,
)

data class PlaceContent(
    /** Every place of the household, for choosing where to move things. */
    val all: List<Place>,
    val path: List<Place>,
    val children: List<Place>,
    val items: List<Item>,
    /** Sold, given away or thrown out: no longer here, but still in the catalogue. */
    val finished: List<Item>,
    val photos: Map<String, ItemPhoto>,
)

class PlaceViewModel(
    val repository: Repository,
    val household: Household,
    val placeId: String?,
) : ActionViewModel() {
    val content = combine(
        repository.dao.places(household.id),
        placeId?.let(repository.dao::itemsIn) ?: flowOf(emptyList()),
        placeId?.let(repository.dao::photosIn) ?: flowOf(emptyList()),
    ) { places, items, photos ->
        PlaceContent(
            all = places,
            path = places.pathTo(placeId),
            children = places.filter { it.parentId == placeId },
            items = items.filterNot { it.status in Status.finished },
            finished = items.filter { it.status in Status.finished },
            photos = photos.groupBy { it.itemId }.mapValues { it.value.first() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun add(id: String, name: String, kind: String, done: () -> Unit) = run {
        repository.addPlace(NewPlace(id, household.id, placeId, name.trim(), kind))
        done()
    }

    fun change(id: String, name: String, kind: String, done: () -> Unit) = run {
        repository.changePlace(id, PlaceChange(name.trim(), kind))
        done()
    }

    fun delete(id: String, done: () -> Unit) = run {
        repository.deletePlace(id)
        done()
    }

    fun moveItems(ids: List<String>, target: String, done: () -> Unit) = run {
        repository.moveItems(ids, target)
        done()
    }

    /** This place, with everything inside, into [target]; null is the top of the house. */
    fun movePlace(target: String?, done: () -> Unit) = run {
        repository.movePlace(requireNotNull(placeId), target)
        done()
    }
}

private enum class PlaceDialog { Add, Edit, Delete, MoveItems, MovePlace }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceScreen(
    model: PlaceViewModel,
    home: HomeViewModel,
    onBack: () -> Unit,
    onOpenPlace: (String) -> Unit,
    onOpenItem: (placeId: String, itemId: String?) -> Unit,
    onSearch: () -> Unit,
    onOpenLists: () -> Unit,
) {
    val content = model.content.collectAsStateWithLifecycle().value ?: return Loading()
    val place = content.path.lastOrNull()
    val gone = model.placeId != null && place == null
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var showFinished by rememberSaveable { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf<PlaceDialog?>(null) }
    fun open(which: PlaceDialog?) {
        menuOpen = false
        model.clearError()
        dialog = which
    }
    // Items picked for moving together. Ids of items that left this place no longer count.
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    val selected = content.items.map { it.id }.filter { it in picked }
    val selecting = selected.isNotEmpty()
    fun toggle(id: String) {
        picked = if (id in selected) selected - id else selected + id
    }
    BackHandler(selecting) { picked = emptyList() }

    // Opening a place retries a failed download, so the message goes away once internet is back.
    LaunchedEffect(Unit) { if (home.error != null) home.sync() }

    Scaffold(
        topBar = {
            if (selecting) {
                TopAppBar(
                    title = { Text(stringResource(R.string.selected_count, selected.size)) },
                    navigationIcon = {
                        IconButton({ picked = emptyList() }) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.cancel_selection))
                        }
                    },
                )
            } else TopAppBar(
                title = {
                    Column {
                        Text(place?.name ?: model.household.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (content.path.size > 1) {
                            Text(
                                content.path.dropLast(1).joinToString(" › ") { it.name },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.StartEllipsis,
                            )
                        }
                    }
                },
                navigationIcon = { if (model.placeId != null) BackButton(onBack) },
                actions = {
                    IconButton(onSearch) { Icon(painterResource(R.drawable.ic_search), stringResource(R.string.search)) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more))
                        }
                        DropdownMenu(menuOpen, { menuOpen = false }) {
                            MenuItem(R.string.refresh) {
                                menuOpen = false
                                home.sync()
                            }
                            MenuItem(R.string.status_lists) {
                                menuOpen = false
                                onOpenLists()
                            }
                            if (place != null) {
                                MenuItem(R.string.edit_place) { open(PlaceDialog.Edit) }
                                MenuItem(R.string.move_place) { open(PlaceDialog.MovePlace) }
                                MenuItem(R.string.delete_place) { open(PlaceDialog.Delete) }
                            }
                            if (model.placeId == null) MenuItem(R.string.sign_out, home::signOut)
                        }
                    }
                },
            )
        },
        bottomBar = {
            // The message sits here, not above the list: the list must not jump under a finger.
            Column(Modifier.navigationBarsPadding().padding(16.dp, 8.dp), Arrangement.spacedBy(8.dp)) {
                ErrorText(home.error)
                if (selecting) {
                    Button({ open(PlaceDialog.MoveItems) }, Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.move_count, selected.size))
                    }
                } else if (!gone) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                        OutlinedButton({ open(PlaceDialog.Add) }, Modifier.weight(1f)) {
                            Text(stringResource(R.string.add_place))
                        }
                        if (place != null) {
                            Button({ onOpenItem(place.id, null) }, Modifier.weight(1f)) {
                                Text(stringResource(R.string.add_item))
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(home.busy, home::sync, Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (gone) {
                    item { Padded { Text(stringResource(R.string.place_gone)) } }
                } else if (content.children.isEmpty() && content.items.isEmpty()) {
                    item {
                        Padded { Text(stringResource(if (place == null) R.string.empty_home else R.string.empty_place)) }
                    }
                }
                if (content.children.isNotEmpty()) item { Header(R.string.places) }
                items(content.children, key = { it.id }) { child ->
                    ListItem(
                        headlineContent = { Text(child.name) },
                        supportingContent = { Text(stringResource(kinds[child.kind] ?: R.string.kind_other)) },
                        modifier = Modifier.clickable { onOpenPlace(child.id) },
                    )
                }
                if (content.items.isNotEmpty()) item { Header(R.string.items) }
                if (content.items.size > 1 && !selecting) {
                    item {
                        Text(
                            stringResource(R.string.select_hint), Modifier.padding(16.dp, 0.dp, 16.dp, 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                items(content.items, key = { it.id }) { item ->
                    ItemRow(
                        model.repository, item, content.photos[item.id],
                        selected = if (selecting) item.id in selected else null,
                        onLongClick = { toggle(item.id) },
                    ) {
                        if (selecting) toggle(item.id) else onOpenItem(item.placeId, item.id)
                    }
                }
                // Folded away, but visible: otherwise a box that looks empty could not be deleted.
                if (content.finished.isNotEmpty()) {
                    item {
                        TextButton({ showFinished = !showFinished }, Modifier.padding(8.dp, 0.dp)) {
                            Text(stringResource(R.string.finished_items, content.finished.size))
                        }
                    }
                }
                if (showFinished) {
                    items(content.finished, key = { it.id }) { item ->
                        ItemRow(model.repository, item, content.photos[item.id], Modifier.alpha(0.6f)) {
                            onOpenItem(item.placeId, item.id)
                        }
                    }
                }
            }
        }
    }

    when (dialog) {
        PlaceDialog.Add -> PlaceForm(R.string.add_place, "", "box", model, { open(null) }) { id, name, kind ->
            model.add(id, name, kind) { dialog = null }
        }
        PlaceDialog.Edit -> if (place != null) {
            PlaceForm(R.string.edit_place, place.name, place.kind, model, { open(null) }) { _, name, kind ->
                model.change(place.id, name, kind) { dialog = null }
            }
        }
        PlaceDialog.Delete -> if (place != null) {
            ConfirmDelete(stringResource(R.string.delete_place_question, place.name), model, { open(null) }) {
                model.delete(place.id) {
                    dialog = null
                    onBack()
                }
            }
        }
        PlaceDialog.MoveItems -> MoveDialog(
            content.all, moving = null, current = model.placeId, allowTop = false, model, { open(null) },
        ) { target ->
            target?.let {
                model.moveItems(selected, it) {
                    dialog = null
                    picked = emptyList()
                }
            }
        }
        PlaceDialog.MovePlace -> if (place != null) {
            MoveDialog(content.all, moving = place.id, current = place.parentId, allowTop = true, model, { open(null) }) {
                model.movePlace(it) { dialog = null }
            }
        }
        null -> Unit
    }
}

@Composable
private fun PlaceForm(
    title: Int,
    initialName: String,
    initialKind: String,
    model: ActionViewModel,
    onDismiss: () -> Unit,
    onSave: (id: String, name: String, kind: String) -> Unit,
) {
    val id = rememberSaveable { newId() }
    var name by rememberSaveable { mutableStateOf(initialName) }
    var kind by rememberSaveable { mutableStateOf(initialKind) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it.take(100) },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    kinds.forEach { (value, label) ->
                        FilterChip(kind == value, { kind = value }, { Text(stringResource(label)) })
                    }
                }
                ErrorText(model.error)
            }
        },
        confirmButton = {
            TextButton({ onSave(id, name, kind) }, enabled = !model.busy && name.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ConfirmDelete(question: String, model: ActionViewModel, onDismiss: () -> Unit, onDelete: () -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(question) },
        text = { ErrorText(model.error) },
        confirmButton = {
            TextButton(onDelete, enabled = !model.busy) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )

@Composable
fun BackButton(onBack: () -> Unit) = IconButton(onBack) {
    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
}

/** One item in a list: photo, name and what is worth knowing about it. */
@Composable
fun ItemRow(
    repository: Repository,
    item: Item,
    photo: ItemPhoto?,
    modifier: Modifier = Modifier,
    path: String? = null,
    /** Null outside selection mode; otherwise whether this item is ticked. */
    selected: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) = ListItem(
    headlineContent = { Text(item.name) },
    supportingContent = {
        Column {
            // Where it is comes first: that is the answer to "where is it?".
            path?.let {
                Text(it, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
            itemDetails(item)?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    },
    leadingContent = photo?.let { { SavedPhoto(repository, it, Modifier.size(56.dp)) } },
    trailingContent = selected?.let { ticked -> { Checkbox(ticked, null) } },
    modifier = modifier.combinedClickable(onLongClick = onLongClick, onClick = onClick),
)

@Composable
private fun MenuItem(label: Int, onClick: () -> Unit) =
    DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = onClick)

@Composable
private fun Header(text: Int) = Padded {
    Text(stringResource(text), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Padded(content: @Composable () -> Unit) = Box(Modifier.padding(16.dp, 12.dp)) { content() }
