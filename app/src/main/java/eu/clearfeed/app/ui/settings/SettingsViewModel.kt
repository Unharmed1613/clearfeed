package eu.clearfeed.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.data.Settings
import eu.clearfeed.app.data.SettingsValues
import eu.clearfeed.app.data.TextSize
import eu.clearfeed.app.data.ThemeChoice
import eu.clearfeed.app.ui.tryWrite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val settings: Settings) : ViewModel() {
    /** Null until they have been read. */
    val values: StateFlow<SettingsValues?> = settings.values.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun onTheme(value: ThemeChoice) = write { settings.setTheme(value) }
    fun onTextSize(value: TextSize) = write { settings.setTextSize(value) }
    fun onHideAds(value: Boolean) = write { settings.setHideAds(value) }

    /** The last change could not be saved. */
    private val _storageFull = MutableStateFlow(false)
    val storageFull: StateFlow<Boolean> = _storageFull.asStateFlow()
    fun onClosed() { _storageFull.value = false }
    private fun write(action: suspend () -> Unit) { viewModelScope.launch { _storageFull.value = !tryWrite(action) } }
}
