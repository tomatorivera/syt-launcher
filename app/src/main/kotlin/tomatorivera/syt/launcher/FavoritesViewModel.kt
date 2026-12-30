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
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.movedFavorite
import tomatorivera.syt.launcher.rules.pickedFavorites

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

    /** The favorites on screen, as the picker takes them. */
    fun current(): Set<Target.App> = favorites.value.mapTo(linkedSetOf()) { Target.App(it.packageName) }

    /** Takes what the picker returned: the apps marked are the favorites, new ones at the end. */
    fun onPicked(picked: Set<Target>) {
        val shown = favorites.value.mapTo(mutableSetOf()) { it.packageName }
        val marked = picked.filterIsInstance<Target.App>().map { it.packageName }
        viewModelScope.launch { repository.reorder { pickedFavorites(it, marked, shown) } }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** What [FavoritesViewModel] is made of, for the screens that use it. */
fun SytApplication.favoritesViewModel() = FavoritesViewModel(favoriteRepository, appListCache.apps)
