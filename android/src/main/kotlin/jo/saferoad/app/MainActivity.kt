package jo.saferoad.app

import jo.saferoad.app.ui.FloatingTrip
import jo.saferoad.app.platform.incomingText
import jo.saferoad.app.platform.FloatingWindow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.Composable
import android.content.res.Configuration
import android.content.Intent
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
    private var floating by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val viewModel = app.navigation
        if (savedInstanceState == null) receive(intent)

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
            val wanted = FloatingWindow.wanted(state)
            LaunchedEffect(wanted) {
                FloatingWindow.update(this@MainActivity, wanted)
                // A trip ended from the notification leaves nothing to show in the small window.
                if (!wanted && floating && state.screen != Screen.NAVIGATING) moveTaskToBack(false)
            }
            BackHandler { if (!viewModel.back()) finish() }

            SafeRoadTheme {
                val offline = OfflineMapsUi(
                    maps, app.offlineMaps::download, app.offlineMaps::cancel, app.offlineMaps::delete,
                )
                val downloaded = if (!online && maps.installed.isNotEmpty()) {
                    if (state.night) app.downloadedNightStyle else app.downloadedStyle
                } else {
                    null
                }
                // Kept outside the state: it changes with every pan of the map.
                val centre = remember { arrayOfNulls<LatLng>(1) }
                val map = @Composable {
                    MapPane(
                        state, viewModel::onMapLongPress, viewModel::select, viewModel::mapMovedByHand,
                        { centre[0] = it }, downloaded, floating,
                    )
                }
                // One map for both, moved rather than rebuilt when the window shrinks.
                val movable = remember { movableContentOf<@Composable () -> Unit> { it() } }
                if (floating) {
                    FloatingTrip(state) { movable(map) }
                } else {
                    MainScreen(state, viewModel, offline, PhoneActions.of(this), { centre[0] }) { movable(map) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        FloatingWindow.onLeaving(this, FloatingWindow.wanted(app.navigation.state.value))
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        floating = isInPictureInPictureMode
    }

    private fun receive(intent: Intent?) {
        if (intent?.action == FloatingWindow.ACTION_PAUSE) {
            if (app.navigation.state.value.screen == Screen.NAVIGATING) app.navigation.panic()
            return
        }
        incomingText(intent)?.let(app.navigation::openShared)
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
