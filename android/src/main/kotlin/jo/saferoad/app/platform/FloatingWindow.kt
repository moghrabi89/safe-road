package jo.saferoad.app.platform

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import jo.saferoad.app.MainActivity
import jo.saferoad.app.R
import jo.saferoad.app.Screen
import jo.saferoad.app.UiState

/** The small window that keeps the trip in view over other apps (picture in picture). */
object FloatingWindow {
    const val ACTION_PAUSE = "jo.saferoad.app.PAUSE"

    /** Only a trip still under way is worth a window over someone's other app. */
    fun wanted(state: UiState) =
        state.screen == Screen.NAVIGATING && state.progress?.arrived != true && state.settings.welcomed

    fun supported(activity: Activity) =
        activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** Tells the system, ahead of time, what leaving the app should do. */
    fun update(activity: Activity, wanted: Boolean) {
        if (supported(activity)) runCatching { activity.setPictureInPictureParams(params(activity, wanted)) }
    }

    /** Before Android 12 the window has to be asked for as the user leaves. */
    fun onLeaving(activity: Activity, wanted: Boolean) {
        if (Build.VERSION.SDK_INT >= 31 || !wanted || !supported(activity)) return
        runCatching { activity.enterPictureInPictureMode(params(activity, true)) }
    }

    private fun params(activity: Activity, wanted: Boolean): PictureInPictureParams {
        val pause = PendingIntent.getActivity(
            activity, 2, Intent(activity, MainActivity::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val title = "أريد أن أتوقف"
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(3, 4))
            .setActions(listOf(RemoteAction(Icon.createWithResource(activity, R.drawable.ic_pause), title, title, pause)))
        if (Build.VERSION.SDK_INT >= 31) builder.setAutoEnterEnabled(wanted)
        return builder.build()
    }
}
