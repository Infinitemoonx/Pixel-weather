package com.pixel.meteo

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixel.meteo.core.designsystem.PixelWeatherTheme
import com.pixel.meteo.ui.AppScreen
import com.pixel.meteo.ui.MainViewModel
import com.pixel.meteo.ui.home.HomeScreen
import com.pixel.meteo.ui.map.MapScreen
import com.pixel.meteo.ui.settings.SettingsScreen

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory(
            appContext = applicationContext,
            container = (application as PixelWeatherApp).container
        )
    }

    private var pendingNotifAction: (() -> Unit)? = null

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            viewModel.triggerGpsLocate(silent = false)
        } else {
            viewModel.showToast("未授予位置权限，无法进行 GPS 定位")
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingNotifAction
        pendingNotifAction = null
        if (granted) {
            pending?.invoke()
        } else {
            viewModel.showToast("未授予通知权限，无法开启通知推送")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            PixelWeatherTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                BackHandler(enabled = uiState.currentScreen != AppScreen.HOME) {
                    if (uiState.currentScreen == AppScreen.SETTINGS) {
                        viewModel.navigateBackFromSettings()
                    } else {
                        viewModel.navigateTo(AppScreen.HOME)
                    }
                }

                when (uiState.currentScreen) {
                    AppScreen.HOME -> HomeScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onRequestGps = ::requestGpsWithPermission
                    )
                    AppScreen.SETTINGS -> SettingsScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onEnsureNotificationPermission = ::ensureNotificationPermission
                    )
                    AppScreen.MAP -> MapScreen(
                        uiState = uiState,
                        viewModel = viewModel
                    )
                }
            }
        }
    }

    private fun requestGpsWithPermission() {
        if (viewModel.hasLocationPermission()) {
            viewModel.triggerGpsLocate(silent = false)
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun ensureNotificationPermission(onGranted: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            WeatherNotificationHelper.hasNotificationPermission(this)
        ) {
            onGranted()
        } else {
            pendingNotifAction = onGranted
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
