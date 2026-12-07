package dev.anilbeesetti.nextplayer.settings.navigation

import androidx.compose.runtime.SideEffect
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dev.anilbeesetti.nextplayer.settings.screens.cloud.CloudSettingsScreen
import dev.anilbeesetti.nextplayer.settings.screens.cloud.CloudSettingsViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Serializable
object CloudSettingsRoute : NavKey

fun NavBackStack<NavKey>.navigateToCloudSettings() {
    add(element = CloudSettingsRoute)
}

fun EntryProviderScope<NavKey>.cloudSettingsEntry(onNavigateUp: () -> Unit) {
    entry<CloudSettingsRoute> {
        val output = CloudSettingsViewModel.Output(navigateUp = onNavigateUp)
        val viewModel = koinViewModel<CloudSettingsViewModel>(
            parameters = { parametersOf(output) },
        )
        SideEffect { viewModel.output = output }
        CloudSettingsScreen(viewModel = viewModel)
    }
}
