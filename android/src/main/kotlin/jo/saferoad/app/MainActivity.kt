package jo.saferoad.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import jo.saferoad.app.platform.LocationSource
import jo.saferoad.app.platform.Speaker
import jo.saferoad.app.ui.MainScreen
import jo.saferoad.app.ui.MapPane
import jo.saferoad.app.ui.SafeRoadTheme

class MainActivity : ComponentActivity() {
    private var speaker: Speaker? = null
    private lateinit var location: LocationSource

    private val viewModel: AppViewModel by viewModels {
        val app = application as SafeRoadApplication
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AppViewModel(
                app.engine,
                PreferencesStore(app.getSharedPreferences("settings", MODE_PRIVATE)),
                SpeechRelay::speak,
            ) as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speaker = Speaker(this).also { SpeechRelay.target = it }
        location = LocationSource(this) { viewModel.onPosition(it) }

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val permissions = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions(),
            ) { if (hasLocation()) location.start() }

            LaunchedEffect(state.settings.welcomed) {
                if (state.settings.welcomed && !hasLocation()) {
                    permissions.launch(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                    )
                }
            }
            LaunchedEffect(state.screen) {
                if (state.screen == Screen.NAVIGATING) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            BackHandler { if (!viewModel.back()) finish() }

            SafeRoadTheme {
                MainScreen(state, viewModel) { MapPane(state, viewModel::onMapLongPress) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (hasLocation()) location.start()
    }

    override fun onStop() {
        location.stop()
        super.onStop()
    }

    override fun onDestroy() {
        SpeechRelay.target = null
        speaker?.shutdown()
        super.onDestroy()
    }

    private fun hasLocation() = listOf(
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
    ).any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
}

/** Lets the view model outlive the activity without holding on to its speaker. */
private object SpeechRelay {
    var target: Speaker? = null
    fun speak(text: String) {
        target?.speak(text)
    }
}
