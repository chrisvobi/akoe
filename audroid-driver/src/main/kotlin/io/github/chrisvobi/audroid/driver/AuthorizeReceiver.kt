package io.github.chrisvobi.audroid.driver

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

class AuthorizeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val packageName = intent.getStringExtra("package")
        val error = when {
            packageName == null -> "missing --es package"

            intent.action == "$PACKAGE.AUTHORIZE" -> authorize(context, packageName)

            intent.action == "$PACKAGE.REVOKE" -> {
                Driver.allowlist.revoke(packageName)
                null
            }

            else -> "unknown action: ${intent.action}"
        }
        if (isOrderedBroadcast) setResult(if (error == null) Activity.RESULT_OK else RESULT_ERROR, error ?: "ok", null)
    }

    private fun authorize(context: Context, packageName: String): String? = try {
        Driver.allowlist.authorize(packageName, context.packageManager.getPackageUid(packageName, 0))
        null
    } catch (_: PackageManager.NameNotFoundException) {
        "unknown package: $packageName"
    }

    private companion object {
        const val PACKAGE = "io.github.chrisvobi.audroid.driver"
        const val RESULT_ERROR = 1
    }
}
