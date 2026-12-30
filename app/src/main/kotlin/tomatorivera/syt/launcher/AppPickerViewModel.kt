package tomatorivera.syt.launcher

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.InstalledApps
import tomatorivera.syt.launcher.data.launcherApps
import tomatorivera.syt.launcher.data.selectableApps
import tomatorivera.syt.launcher.rules.DomainParse
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.SearchIndex
import tomatorivera.syt.launcher.rules.parseDomain

/**
 * The apps and sites of a rule or manual block being chosen, or with [appsOnly] the favorite apps, which may be any app
 * but syt ([ownPackage]). It asks the domain what a valid site is.
 */
class AppPickerViewModel(
    initiallySelected: Set<Target>,
    private val installedApps: InstalledApps,
    private val essentialApps: EssentialApps,
    private val ownPackage: String,
    val appsOnly: Boolean = false,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    /** `null` while loading. */
    var apps by mutableStateOf<List<InstalledApp>?>(null)
        private set

    var selected by mutableStateOf(initiallySelected)
        private set

    /** What the user is searching for, or typing as a site. */
    var query by mutableStateOf("")
        private set

    private val appIndex by derivedStateOf { apps?.let { list -> SearchIndex(list) { it.label } } }

    /** The apps the search leaves; `null` while loading. */
    val shownApps: List<InstalledApp>? by derivedStateOf { appIndex?.matching(query) }

    /** The site the query names, when it is one that isn't chosen yet: it is offered before anything else. */
    val offeredSite: Target.Domain? by derivedStateOf { typedSite()?.takeIf { it !in selected } }

    /** The chosen sites the search leaves, in the order they are listed. */
    val shownSites: List<Target.Domain> by derivedStateOf {
        val sites = selected.filterIsInstance<Target.Domain>().sortedBy { it.name }
        // A pasted address also finds its site.
        val typed = typedSite()
        val named = SearchIndex(sites) { it.name }.matching(query)
        sites.filter { it == typed || it in named }
    }

    init {
        viewModelScope.launch {
            apps = withContext(ioDispatcher) {
                if (appsOnly) {
                    launcherApps(installedApps.list(), ownPackage, favorites = emptyList())
                } else {
                    selectableApps(installedApps.list(), essentialApps.refresh())
                }
            }
        }
    }

    private fun typedSite(): Target.Domain? =
        if (appsOnly) null else (parseDomain(query) as? DomainParse.Valid)?.domain

    fun toggle(target: Target) {
        selected = if (target in selected) selected - target else selected + target
    }

    fun onQueryChange(value: String) {
        query = value
    }

    /** Chooses the offered site and clears the search. */
    fun addOfferedSite() {
        val site = offeredSite ?: return
        selected = selected + site
        query = ""
    }
}
