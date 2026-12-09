package io.github.janek86.boxes.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.janek86.boxes.R
import io.github.janek86.boxes.data.Item
import io.github.janek86.boxes.data.ItemPhoto
import io.github.janek86.boxes.data.Place
import io.github.janek86.boxes.data.Repository
import io.github.janek86.boxes.domain.SearchResult
import io.github.janek86.boxes.domain.SearchableItem
import io.github.janek86.boxes.domain.isbn13
import io.github.janek86.boxes.domain.placePaths
import io.github.janek86.boxes.domain.popularTags
import io.github.janek86.boxes.domain.search
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SearchState(
    val result: SearchResult,
    val paths: Map<String, String>,
    val photos: Map<String, ItemPhoto>,
    val tags: List<String>,
)

/** Searches the copy on the phone, so it also works without internet. */
class SearchViewModel(val repository: Repository, householdId: String) : ViewModel() {
    var query by mutableStateOf("")
    var tags by mutableStateOf(setOf<String>())
        private set

    fun toggleTag(tag: String) {
        tags = if (tag in tags) tags - tag else tags + tag
    }

    private val items = repository.dao.itemsOfHousehold(householdId)
        .map { items -> items to items.map(::SearchableItem) }

    val state = combine(
        items,
        repository.dao.places(householdId),
        repository.dao.photosOfHousehold(householdId),
        snapshotFlow { query to tags },
    ) { (items, searchable), places, photos, (query, tags) ->
        SearchState(
            result = search(searchable, places, query, tags),
            paths = placePaths(places),
            photos = photos.groupBy { it.itemId }.mapValues { it.value.first() },
            // Chosen tags stay visible even when they are no longer among the most used.
            tags = (tags.toList() + popularTags(items)).distinct(),
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    model: SearchViewModel,
    onBack: () -> Unit,
    onOpenPlace: (String) -> Unit,
    onOpenItem: (placeId: String, itemId: String) -> Unit,
) {
    val state = model.state.collectAsStateWithLifecycle().value
    var scanFailed by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    // The keyboard opens only on arrival, not when coming back from a result.
    LaunchedEffect(Unit) { if (model.query.isEmpty() && model.tags.isEmpty()) focus.requestFocus() }

    fun scan() {
        scanFailed = false
        scope.launch {
            try {
                scanBarcode(context)?.let { code -> model.query = isbn13(code) ?: code }
            } catch (e: CancellationException) {
                throw e
            } catch (_: ScanException) {
                scanFailed = true
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.search)) },
                navigationIcon = { BackButton(onBack) },
                actions = { TextButton(::scan) { Text(stringResource(R.string.scan_code)) } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            OutlinedTextField(
                model.query, { model.query = it.take(100) },
                Modifier.fillMaxWidth().padding(16.dp, 0.dp).focusRequester(focus),
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                trailingIcon = if (model.query.isNotEmpty()) {
                    {
                        IconButton({ model.query = "" }) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear))
                        }
                    }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            if (scanFailed) {
                Text(
                    stringResource(R.string.scan_failed), Modifier.padding(16.dp, 4.dp),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                )
            }
            if (state == null) return@Column Loading()
            if (state.tags.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(16.dp, 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.tags, key = { it }) { tag ->
                        FilterChip(tag in model.tags, { model.toggleTag(tag) }, { Text(tag) })
                    }
                }
            }
            Results(model, state, onOpenPlace, onOpenItem)
        }
    }
}

@Composable
private fun Results(
    model: SearchViewModel,
    state: SearchState,
    onOpenPlace: (String) -> Unit,
    onOpenItem: (placeId: String, itemId: String) -> Unit,
) {
    val (places, items) = state.result
    val searching = model.query.isNotBlank() || model.tags.isNotEmpty()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (!searching) {
            item { Note(stringResource(R.string.search_intro)) }
        } else if (places.isEmpty() && items.isEmpty()) {
            item { Note(stringResource(R.string.search_nothing)) }
        }
        if (places.isNotEmpty()) item { Heading(stringResource(R.string.places_count, places.size)) }
        items(places, key = { "p" + it.id }) { place -> PlaceHit(place, state.paths, onOpenPlace) }
        if (items.isNotEmpty()) item { Heading(stringResource(R.string.items_count, items.size)) }
        items(items, key = { "i" + it.id }) { item ->
            ItemHit(model.repository, item, state.paths[item.placeId], state.photos[item.id], onOpenItem)
        }
    }
}

@Composable
private fun PlaceHit(place: Place, paths: Map<String, String>, onOpen: (String) -> Unit) = ListItem(
    headlineContent = { Text(place.name) },
    supportingContent = place.parentId?.let(paths::get)?.let { path -> { PathText(path) } },
    modifier = Modifier.clickable { onOpen(place.id) },
)

@Composable
private fun ItemHit(
    repository: Repository,
    item: Item,
    path: String?,
    photo: ItemPhoto?,
    onOpen: (placeId: String, itemId: String) -> Unit,
) = ListItem(
    headlineContent = { Text(item.name) },
    supportingContent = {
        Column {
            path?.let { PathText(it) }
            itemDetails(item)?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    },
    leadingContent = photo?.let { { SavedPhoto(repository, it, Modifier.size(56.dp)) } },
    modifier = Modifier.clickable { onOpen(item.placeId, item.id) },
)

/** Where it is: shown first, since that is the answer to "where is it?". */
@Composable
private fun PathText(path: String) = Text(
    path, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.StartEllipsis,
)

@Composable
private fun Heading(text: String) = Box(Modifier.padding(16.dp, 12.dp)) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Note(text: String) = Box(Modifier.padding(16.dp, 12.dp)) { Text(text) }
