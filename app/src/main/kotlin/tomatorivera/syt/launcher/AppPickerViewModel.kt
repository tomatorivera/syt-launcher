package tomatorivera.syt.launcher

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
import tomatorivera.syt.launcher.data.selectableApps
import tomatorivera.syt.launcher.rules.DomainError
import tomatorivera.syt.launcher.rules.DomainParse
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.parseDomain

/** The apps and sites of a rule or manual block being chosen. It asks the domain what a valid site is. */
class AppPickerViewModel(
    initiallySelected: Set<Target>,
    private val installedApps: InstalledApps,
    private val essentialApps: EssentialApps,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    /** `null` while loading. */
    var apps by mutableStateOf<List<InstalledApp>?>(null)
        private set

    var selected by mutableStateOf(initiallySelected)
        private set

    /** What the user is typing as a site. */
    var siteText by mutableStateOf("")
        private set

    /** Why [siteText] was not added, until it changes. */
    var siteError by mutableStateOf<DomainError?>(null)
        private set

    /** The chosen sites, in the order they are listed. */
    val sites: List<Target.Domain> get() = selected.filterIsInstance<Target.Domain>().sortedBy { it.name }

    init {
        viewModelScope.launch {
            apps = withContext(ioDispatcher) {
                selectableApps(installedApps.list(), essentialApps.refresh())
            }
        }
    }

    fun toggle(target: Target) {
        selected = if (target in selected) selected - target else selected + target
    }

    fun onSiteTextChange(value: String) {
        siteText = value
        siteError = null
    }

    /** Adds the typed site, normalized, or says why it can't be. */
    fun addSite() {
        when (val parsed = parseDomain(siteText)) {
            is DomainParse.Valid -> {
                selected = selected + parsed.domain
                siteText = ""
                siteError = null
            }
            is DomainParse.Invalid -> siteError = parsed.error
        }
    }
}
