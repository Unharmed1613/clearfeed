package eu.clearfeed.app.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether Android may put sources and settings into the Google account. Off until the user wants it.
 * Kept apart from the other settings, because the agent also runs while the app itself does not.
 */
class GoogleBackup(context: Context) {
    // The rules for the backup name this file, so that the switch is still on after a restore.
    private val stored = context.getSharedPreferences("google_backup", Context.MODE_PRIVATE)
    private val _on = MutableStateFlow(stored.getBoolean(ON, false))
    val on: StateFlow<Boolean> = _on.asStateFlow()

    fun set(on: Boolean) {
        stored.edit { putBoolean(ON, on) }
        _on.value = on
    }

    private companion object { const val ON = "on" }
}

/** From one phone directly to the next it always works: nothing reaches Google on that way. */
fun mayBackUp(on: Boolean, transportFlags: Int) = on || transportFlags and BackupAgent.FLAG_DEVICE_TO_DEVICE_TRANSFER != 0

/** Android itself has no switch that an app could offer, so this writes nothing while [GoogleBackup] is off. */
class SwitchedBackupAgent : BackupAgent() {
    override fun onFullBackup(data: FullBackupDataOutput) {
        val flags = if (Build.VERSION.SDK_INT >= 28) data.transportFlags else 0
        if (mayBackUp(GoogleBackup(this).on.value, flags)) super.onFullBackup(data)
    }

    // Only for the other kind of backup, which the manifest turns off.
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit
    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit
}
