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

class AppPickerViewModel(
    initiallySelected: Set<String>,
    private val installedApps: InstalledApps,
    private val essentialApps: EssentialApps,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    /** `null` while loading. */
    var apps by mutableStateOf<List<InstalledApp>?>(null)
        private set

    var selected by mutableStateOf(initiallySelected)
        private set

    init {
        viewModelScope.launch {
            apps = withContext(ioDispatcher) {
                selectableApps(installedApps.list(), essentialApps.refresh())
            }
        }
    }

    fun toggle(packageName: String) {
        selected = if (packageName in selected) selected - packageName else selected + packageName
    }
}
