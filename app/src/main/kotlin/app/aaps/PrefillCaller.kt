package app.aaps

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.IntentCompat

/**
 * Lets only one app open a dialog filled in: the link app, signed with its own key.
 *
 * An activity does not learn who started it before Android 14, and the referrer can be faked. A
 * [PendingIntent] cannot: Android itself records which app made it. So the link app sends one along, and it
 * is only looked at, never sent.
 */
object PrefillCaller {

    const val EXTRA_CALLER = "caller"
    private const val PACKAGE = "io.github.aapswizard.link"
    private const val CERTIFICATE_SHA256 = "5d7620ac35a336dce0fe9ce5ba3aa27e4fa66c71a87e0e04e9b52146cb3aab33"

    fun isTrusted(intent: Intent, packageManager: PackageManager): Boolean =
        isTrusted(IntentCompat.getParcelableExtra(intent, EXTRA_CALLER, PendingIntent::class.java)?.creatorPackage, packageManager)

    internal fun isTrusted(creator: String?, packageManager: PackageManager): Boolean =
        creator == PACKAGE &&
            packageManager.hasSigningCertificate(PACKAGE, CERTIFICATE_SHA256.hexToByteArray(), PackageManager.CERT_INPUT_SHA256)
}
