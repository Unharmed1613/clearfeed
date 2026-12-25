package eu.clearfeed.app

import android.content.Intent
import android.os.Bundle
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import eu.clearfeed.app.ui.AppScreens
import eu.clearfeed.app.ui.Models
import eu.clearfeed.app.ui.backup.BackupViewModel
import eu.clearfeed.app.ui.list.ListViewModel
import eu.clearfeed.app.ui.read.ReadViewModel
import eu.clearfeed.app.ui.settings.ChosenTheme
import eu.clearfeed.app.ui.settings.SettingsViewModel
import eu.clearfeed.app.ui.sources.AddSourceViewModel
import eu.clearfeed.app.ui.sources.SourcesViewModel
import eu.clearfeed.app.ui.sources.TransferViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val factory by lazy {
        viewModelFactory {
            initializer { ListViewModel(graph.store, graph.loader, graph.policy) }
            initializer { AddSourceViewModel(graph.store, graph.finder, graph.loader) }
            initializer { SourcesViewModel(graph.store) }
            initializer { ReadViewModel(graph.store) }
            initializer { SettingsViewModel(graph.settings) }
            initializer { TransferViewModel(graph.transfer) }
            initializer { BackupViewModel(graph.backups, graph.googleBackup, graph.cloud, graph.connector) }
        }
    }
    private val list: ListViewModel by viewModels { factory }
    private val add: AddSourceViewModel by viewModels { factory }
    private val sources: SourcesViewModel by viewModels { factory }
    private val read: ReadViewModel by viewModels { factory }
    private val settings: SettingsViewModel by viewModels { factory }
    private val transfer: TransferViewModel by viewModels { factory }

    private val backup: BackupViewModel by viewModels { factory }

    private var starting: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        onSignInAnswer(intent)
        setContent {
            // Otherwise the screen for the first source would flash up while the sources come back from a backup.
            val ready by graph.backup.ready.collectAsStateWithLifecycle()
            if (ready) ChosenTheme(settings) { AppScreens(graph.store, graph.pages, Models(list, add, sources, read, settings, transfer, backup)) }
        }
        // The first picture already has the chosen colours; until then the start screen stays.
        window.decorView.viewTreeObserver.let { observer ->
            observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (settings.values.value == null || !graph.backup.ready.value) return false
                    window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
            })
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        onSignInAnswer(intent)
    }

    /** Koofr or Dropbox lead back into the app. An answer that comes twice counts once, and one that nobody asked for not at all. */
    private fun onSignInAnswer(intent: Intent) {
        val answer = intent.data?.takeIf { it.scheme == packageName && it.host == "oauth" && it.isHierarchical } ?: return
        intent.data = null
        backup.onPageAnswer(answer.getQueryParameter("state"), answer.getQueryParameter("code"))
    }

    override fun onStart() {
        super.onStart()
        graph.visible.value = true
        // Before that there may be no sources to load.
        starting = lifecycleScope.launch { graph.backup.ready.first { it }; list.onForeground(); graph.scope.launch { graph.cloud.daily() } }
    }

    override fun onStop() {
        super.onStop()
        starting?.cancel()
        if (isChangingConfigurations) return
        graph.visible.value = false
        list.onBackground()
    }
}
