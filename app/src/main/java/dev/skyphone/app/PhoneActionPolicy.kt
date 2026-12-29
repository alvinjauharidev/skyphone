package dev.skyphone.app

import android.content.Context
import android.content.Intent

class PhoneActionPolicy(context: Context) {
    private val prefs = context.getSharedPreferences("phone_policy", Context.MODE_PRIVATE)

    fun mode(): ConfirmationMode = prefs.getString("open_app_confirmation", null)
        ?.let { runCatching { ConfirmationMode.valueOf(it) }.getOrNull() }
        ?: ConfirmationMode.ALWAYS

    fun setMode(mode: ConfirmationMode) {
        prefs.edit().putString("open_app_confirmation", mode.name).apply()
    }

    fun openApp(context: Context, packageName: String): Result<Unit> = runCatching {
        require(packageName.matches(Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+"))) {
            "Enter a valid Android package name"
        }
        val launch = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: error("No launchable app found for that package")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
    }
}
