package eu.clearfeed.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.clearfeed.app.data.FontChoice
import eu.clearfeed.app.data.SchemeChoice
import eu.clearfeed.app.data.Settings
import eu.clearfeed.app.data.SettingsValues
import eu.clearfeed.app.data.TextSize
import eu.clearfeed.app.data.ThemeChoice
import eu.clearfeed.app.ui.tryWrite
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

class SettingsViewModel(private val settings: Settings) : ViewModel() {
    /** Null until they have been read. */
    val values: StateFlow<SettingsValues?> = settings.values.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun onTheme(value: ThemeChoice) { write { settings.setTheme(value) } }
    /** Says whether it worked, for screens that show it themselves. */
    fun onTextSize(value: TextSize): Deferred<Boolean> = write { settings.setTextSize(value) }
    fun onHideAds(value: Boolean) { write { settings.setHideAds(value) } }
    fun onScheme(value: SchemeChoice) { write { settings.setScheme(value) } }
    fun onFont(value: FontChoice) { write { settings.setFont(value) } }

    /** The last change could not be saved. */
    private val _storageFull = MutableStateFlow(false)
    val storageFull: StateFlow<Boolean> = _storageFull.asStateFlow()
    fun onStorageFullShown() { _storageFull.value = false }
    private fun write(action: suspend () -> Unit): Deferred<Boolean> = viewModelScope.async { tryWrite(action).also { _storageFull.value = !it } }
}
