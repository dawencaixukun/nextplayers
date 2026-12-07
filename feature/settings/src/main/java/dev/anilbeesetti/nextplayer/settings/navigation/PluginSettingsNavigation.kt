package dev.anilbeesetti.nextplayer.settings.navigation

import androidx.compose.runtime.SideEffect
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.anilbeesetti.nextplayer.settings.screens.plugin.PluginSettingsScreen
import dev.anilbeesetti.nextplayer.settings.screens.plugin.PluginSettingsViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

@Serializable
object PluginSettingsRoute : NavKey

fun NavBackStack<NavKey>.navigateToPluginSettings() {
    add(element = PluginSettingsRoute)
}

fun EntryProviderScope<NavKey>.pluginSettingsEntry(onNavigateUp: () -> Unit) {
    entry<PluginSettingsRoute> {
        val viewModel = koinViewModel<PluginSettingsViewModel>()
        SideEffect { viewModel.output = PluginSettingsViewModel.Output(navigateUp = onNavigateUp) }
        PluginSettingsScreen(viewModel = viewModel)
    }
}
