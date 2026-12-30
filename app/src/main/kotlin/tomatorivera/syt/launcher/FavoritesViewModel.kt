package tomatorivera.syt.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.FavoriteRepository
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.favoriteApps
import tomatorivera.syt.launcher.rules.movedFavorite

/** The installed favorites in Settings, where their order is chosen. */
class FavoritesViewModel(private val repository: FavoriteRepository, apps: Flow<List<InstalledApp>?>) : ViewModel() {
    val favorites: StateFlow<List<InstalledApp>> =
        combine(apps.filterNotNull(), repository.favorites, ::favoriteApps)
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Moves [app] one place up ([offset] -1) or down (1). */
    fun move(app: InstalledApp, offset: Int) {
        val shown = favorites.value.map { it.packageName }.toSet()
        viewModelScope.launch { repository.reorder { movedFavorite(it, app.packageName, offset, shown) } }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** What [FavoritesViewModel] is made of, for the screens that use it. */
fun SytApplication.favoritesViewModel() = FavoritesViewModel(favoriteRepository, appListCache.apps)
