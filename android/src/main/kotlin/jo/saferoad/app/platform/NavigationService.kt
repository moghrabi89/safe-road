package jo.saferoad.app.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import jo.saferoad.app.AppViewModel
import jo.saferoad.app.MainActivity
import jo.saferoad.app.R
import jo.saferoad.app.Screen
import jo.saferoad.app.UiState
import jo.saferoad.core.ArabicText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What the service needs from the application. */
interface NavigationHost {
    val navigation: AppViewModel
    fun trackingStopped()
}

/**
 * Keeps location updates and voice guidance running while the screen is off or another
 * app is in front, and shows the next instruction in a notification.
 */
class NavigationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching = false
    private val host get() = application as NavigationHost

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "التوجيه أثناء الرحلة", NotificationManager.IMPORTANCE_LOW),
        )
        ServiceCompat.startForeground(
            this, ID, notification(text(host.navigation.state.value)),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
        if (intent?.action == ACTION_END) host.navigation.endTrip()
        if (!watching) {
            watching = true
            scope.launch {
                host.navigation.state
                    .map { if (it.screen == Screen.NAVIGATING) text(it) else null }
                    .distinctUntilChanged()
                    .collect { line -> if (line == null) stopSelf() else manager.notify(ID, notification(line)) }
            }
        }
        return START_NOT_STICKY
    }

    /** Swiping the app away stops the guidance, and the trip is offered again next time. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        host.navigation.endTrip(interrupted = true)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        host.trackingStopped()
        super.onDestroy()
    }

    private fun text(state: UiState): String = state.progress?.let {
        if (it.arrived) "وصلت إلى وجهتك"
        else "بعد ${ArabicText.distance(it.metersToNext)}: ${ArabicText.instruction(it.next)}"
    } ?: "بانتظار إشارة الموقع…"

    private fun notification(line: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val end = PendingIntent.getService(
            this, 1, Intent(this, NavigationService::class.java).setAction(ACTION_END), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_navigation)
            .setContentTitle("الطريق الآمن")
            .setContentText(line)
            .setStyle(NotificationCompat.BigTextStyle().bigText(line))
            .setContentIntent(open)
            .addAction(0, "إنهاء الرحلة", end)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        const val ACTION_END = "jo.saferoad.app.END_TRIP"
        const val ID = 1
        private const val CHANNEL = "navigation"
    }
}
