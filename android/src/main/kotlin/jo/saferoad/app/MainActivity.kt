package jo.saferoad.app

import jo.saferoad.core.LatLng
import androidx.compose.runtime.remember
import jo.saferoad.app.platform.PhoneActions
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import jo.saferoad.app.ui.MainScreen
import jo.saferoad.app.ui.MapPane
import jo.saferoad.app.ui.OfflineMapsUi
import jo.saferoad.app.ui.SafeRoadTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as SafeRoadApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val viewModel = app.navigation

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val maps by app.offlineMaps.state.collectAsStateWithLifecycle()
            val online by app.connectivity.online.collectAsStateWithLifecycle()
            val permissions = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions(),
            ) { if (hasLocation()) app.location.start() }

            LaunchedEffect(state.settings.welcomed) {
                // Asked separately: someone updating already granted the location but not this one.
                val silent = Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)
                if (state.settings.welcomed && (!hasLocation() || silent)) {
                    val wanted = mutableListOf(
                        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
                    )
                    // Only so that the trip notification can be seen; guidance works without it.
                    if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
                    permissions.launch(wanted.toTypedArray())
                }
            }
            LaunchedEffect(state.screen) {
                if (state.screen == Screen.NAVIGATING) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    app.startTracking()
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            BackHandler { if (!viewModel.back()) finish() }

            SafeRoadTheme {
                val offline = OfflineMapsUi(
                    maps, app.offlineMaps::download, app.offlineMaps::cancel, app.offlineMaps::delete,
                )
                val downloaded = app.downloadedStyle.takeIf { !online && maps.installed.isNotEmpty() }
                // Kept outside the state: it changes with every pan of the map.
                val centre = remember { arrayOfNulls<LatLng>(1) }
                MainScreen(state, viewModel, offline, PhoneActions.of(this), { centre[0] }) {
                    MapPane(
                        state, viewModel::onMapLongPress, viewModel::select, viewModel::mapMovedByHand,
                        { centre[0] = it }, downloaded,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.visible = true
        if (hasLocation()) app.location.start()
    }

    override fun onStop() {
        app.visible = false
        // During a trip the foreground service keeps the location running.
        if (app.navigation.state.value.screen != Screen.NAVIGATING) app.location.stop()
        super.onStop()
    }

    private fun hasLocation() = listOf(
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
    ).any(::granted)

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}
