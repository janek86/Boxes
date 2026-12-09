package io.github.janek86.boxes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.janek86.boxes.R
import io.github.janek86.boxes.data.Item
import io.github.janek86.boxes.data.ItemPhoto
import io.github.janek86.boxes.data.Repository
import io.github.janek86.boxes.domain.FINISHED_LIST
import io.github.janek86.boxes.domain.Status
import io.github.janek86.boxes.domain.formatPrice
import io.github.janek86.boxes.domain.placePaths
import io.github.janek86.boxes.domain.statusListKeys
import io.github.janek86.boxes.domain.statusLists
import io.github.janek86.boxes.domain.totalPrice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class StatusListsState(
    val lists: Map<String, List<Item>>,
    val paths: Map<String, String>,
    val photos: Map<String, ItemPhoto>,
)

/** Things on their way out of the house: to sell, to give away, lent, and those already gone. */
class StatusListsViewModel(val repository: Repository, householdId: String) : ViewModel() {
    var list by mutableStateOf(Status.FOR_SALE)

    val state = combine(
        repository.dao.itemsOfHousehold(householdId),
        repository.dao.places(householdId),
        repository.dao.photosOfHousehold(householdId),
    ) { items, places, photos ->
        StatusListsState(
            lists = statusLists(items),
            paths = placePaths(places),
            photos = photos.groupBy { it.itemId }.mapValues { it.value.first() },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusListsScreen(
    model: StatusListsViewModel,
    onBack: () -> Unit,
    onOpenItem: (placeId: String, itemId: String) -> Unit,
) {
    val state = model.state.collectAsStateWithLifecycle().value
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.status_lists)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        if (state == null) return@Scaffold Loading()
        val items = state.lists[model.list].orEmpty()
        Column(Modifier.fillMaxSize().padding(padding)) {
            LazyRow(contentPadding = PaddingValues(16.dp, 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(statusListKeys, key = { it }) { key ->
                    val label = stringResource(if (key == FINISHED_LIST) R.string.list_finished else statusLabel(key))
                    FilterChip(
                        model.list == key, { model.list = key },
                        { Text(stringResource(R.string.tab_count, label, state.lists[key].orEmpty().size)) },
                    )
                }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (items.isEmpty()) {
                    item { Box(Modifier.padding(16.dp, 12.dp)) { Text(stringResource(R.string.list_empty)) } }
                }
                val total = totalPrice(items)
                if (model.list == Status.FOR_SALE && total > 0) {
                    item {
                        Box(Modifier.padding(16.dp, 4.dp)) {
                            Text(
                                stringResource(R.string.total_for_sale, formatPrice(total)),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                items(items, key = { it.id }) { item ->
                    ItemRow(model.repository, item, state.photos[item.id], path = state.paths[item.placeId]) {
                        onOpenItem(item.placeId, item.id)
                    }
                }
            }
        }
    }
}
