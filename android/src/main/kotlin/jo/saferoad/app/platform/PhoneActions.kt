package jo.saferoad.app.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import jo.saferoad.core.LatLng

/**
 * Hands calls, messages and sharing to the phone's own apps. Nothing is sent by this app:
 * the user sees the number or text first and presses the button there.
 */
class PhoneActions(
    val call: (String) -> Unit,
    val message: (String, LatLng?) -> Unit,
    val share: (String) -> Unit,
) {
    companion object {
        val NONE = PhoneActions({}, { _, _ -> }, {})

        fun of(context: Context): PhoneActions {
            // A tablet may have no dialler; that must not crash the calm screen.
            fun open(intent: Intent) {
                runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            return PhoneActions(
                call = { number -> open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))) },
                message = { number, here ->
                    val place = here?.let { " موقعي: https://maps.google.com/?q=${it.lat},${it.lon}" }.orEmpty()
                    open(
                        Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
                            .putExtra("sms_body", "أحتاج أن تتصل بي من فضلك.$place"),
                    )
                },
                share = { text ->
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    open(Intent.createChooser(send, "مشاركة التقرير"))
                },
            )
        }
    }
}
