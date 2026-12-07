package com.example.ui.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.chat.ChatScreen
import com.example.ui.chat.ChatViewModel
import com.example.ui.hardware.HardwareAccelerationScreen
import com.example.ui.hardware.HardwareAccelerationViewModel
import com.example.ui.models.ModelManagerScreen
import com.example.ui.models.ModelManagerViewModel
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import kotlinx.serialization.Serializable

@Serializable
object ChatRoute

@Serializable
object ModelManagerRoute

@Serializable
object HardwareAccelerationRoute

@Serializable
object SettingsRoute

@Composable
fun LocalMindNavHost() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ChatRoute
    ) {
        composable<ChatRoute> {
            val chatViewModel: ChatViewModel = viewModel()
            ChatScreen(
                viewModel = chatViewModel,
                onOpenModels = { navController.navigate(ModelManagerRoute) },
                onOpenHardware = { navController.navigate(HardwareAccelerationRoute) },
                onOpenSettings = { navController.navigate(SettingsRoute) }
            )
        }

        composable<ModelManagerRoute> {
            val modelsViewModel: ModelManagerViewModel = viewModel()
            ModelManagerScreen(
                viewModel = modelsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable<HardwareAccelerationRoute> {
            val hardwareViewModel: HardwareAccelerationViewModel = viewModel()
            HardwareAccelerationScreen(
                viewModel = hardwareViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable<SettingsRoute> {
            val settingsViewModel: SettingsViewModel = viewModel()
            SettingsScreen(
                viewModel = settingsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
