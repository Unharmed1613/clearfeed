package eu.clearfeed.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import eu.clearfeed.app.ui.AppScreens
import eu.clearfeed.app.ui.Models
import eu.clearfeed.app.ui.list.ListViewModel
import eu.clearfeed.app.ui.read.ReadViewModel
import eu.clearfeed.app.ui.sources.AddSourceViewModel
import eu.clearfeed.app.ui.sources.SourcesViewModel
import eu.clearfeed.app.ui.theme.ClearfeedTheme

class MainActivity : ComponentActivity() {
    private val factory by lazy {
        viewModelFactory {
            initializer { ListViewModel(graph.store, graph.loader, graph.policy) }
            initializer { AddSourceViewModel(graph.store, graph.finder, graph.loader) }
            initializer { SourcesViewModel(graph.store) }
            initializer { ReadViewModel(graph.store) }
        }
    }
    private val list: ListViewModel by viewModels { factory }
    private val add: AddSourceViewModel by viewModels { factory }
    private val sources: SourcesViewModel by viewModels { factory }
    private val read: ReadViewModel by viewModels { factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ClearfeedTheme { AppScreens(graph.store, graph.pages, Models(list, add, sources, read)) } }
    }

    override fun onStart() {
        super.onStart()
        graph.visible.value = true
        list.onForeground()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        graph.visible.value = false
        list.onBackground()
    }
}
