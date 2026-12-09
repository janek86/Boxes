package io.github.janek86.boxes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.janek86.boxes.R
import io.github.janek86.boxes.data.Household
import io.github.janek86.boxes.data.Repository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data class PlaceRoute(val placeId: String? = null)

@Serializable
data class ItemRoute(val placeId: String, val itemId: String? = null)

@Serializable
data object SearchRoute

@Serializable
data object StatusListsRoute

class HomeViewModel(private val repository: Repository) : ActionViewModel() {
    val session = repository.session
    val households = repository.dao.households()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Only after a successful download does "no household" mean a new user. */
    var synced by mutableStateOf(false)
        private set

    fun sync() = run {
        repository.sync()
        synced = true
    }

    /** Not through [run]: signing out must also work while a download is in progress. */
    fun signOut() {
        viewModelScope.launch {
            repository.signOut()
            synced = false
        }
    }

    fun createHousehold(name: String, memberName: String) =
        run { repository.createHousehold(name.trim(), memberName.trim()) }
}

@Composable
fun BoxesUi(repository: Repository) {
    val home = viewModel { HomeViewModel(repository) }
    val session by home.session.collectAsStateWithLifecycle()
    val households by home.households.collectAsStateWithLifecycle()

    Surface(Modifier.fillMaxSize()) {
        when (session) {
            SessionStatus.Initializing -> Loading()
            is SessionStatus.NotAuthenticated -> AuthScreen(viewModel { AuthViewModel(repository) })
            // RefreshFailure means no internet: the offline copy stays readable.
            is SessionStatus.Authenticated, is SessionStatus.RefreshFailure -> {
                LifecycleResumeEffect(Unit) {
                    home.sync()
                    onPauseOrDispose { }
                }
                val household = households?.firstOrNull()
                when {
                    household != null -> Screens(repository, home, household)
                    home.synced -> HouseholdScreen(home)
                    home.error != null && !home.busy -> LoadFailed(home)
                    else -> Loading()
                }
            }
        }
    }
}

@Composable
private fun Screens(repository: Repository, home: HomeViewModel, household: Household) {
    val nav = rememberNavController()
    NavHost(nav, startDestination = PlaceRoute()) {
        composable<PlaceRoute> { entry ->
            val placeId = entry.toRoute<PlaceRoute>().placeId
            PlaceScreen(
                model = viewModel { PlaceViewModel(repository, household, placeId) },
                home = home,
                onBack = { nav.popBackStack() },
                onOpenPlace = { nav.navigate(PlaceRoute(it)) },
                onOpenItem = { place, item -> nav.navigate(ItemRoute(place, item)) },
                onSearch = { nav.navigate(SearchRoute) },
                onOpenLists = { nav.navigate(StatusListsRoute) },
            )
        }
        composable<StatusListsRoute> {
            StatusListsScreen(
                model = viewModel { StatusListsViewModel(repository, household.id) },
                onBack = { nav.popBackStack() },
                onOpenItem = { place, item -> nav.navigate(ItemRoute(place, item)) },
            )
        }
        composable<SearchRoute> {
            SearchScreen(
                model = viewModel { SearchViewModel(repository, household.id) },
                onBack = { nav.popBackStack() },
                onOpenPlace = { nav.navigate(PlaceRoute(it)) },
                onOpenItem = { place, item -> nav.navigate(ItemRoute(place, item)) },
            )
        }
        composable<ItemRoute> { entry ->
            val route = entry.toRoute<ItemRoute>()
            ItemScreen(
                model = viewModel { ItemViewModel(repository, household.id, route.placeId, route.itemId) },
                onClose = { nav.popBackStack() },
            )
        }
    }
}

@Composable
fun Loading() = Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }

@Composable
private fun LoadFailed(home: HomeViewModel) = Column(
    Modifier.fillMaxSize().padding(24.dp),
    Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    Alignment.CenterHorizontally,
) {
    home.error?.let { Text(stringResource(it)) }
    Button(onClick = home::sync) { Text(stringResource(R.string.retry)) }
    TextButton(onClick = home::signOut) { Text(stringResource(R.string.sign_out)) }
}
