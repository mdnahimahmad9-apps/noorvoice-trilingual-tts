package com.noorvoice.tts.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Opens the Android settings screens this engine needs, with safe fallbacks. */
object SystemLinks {

    fun openTtsSettings(context: Context): Boolean = start(
        context,
        listOf(
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    )

    fun openBatterySettings(context: Context): Boolean {
        val packageUri = Uri.parse("package:${context.packageName}")
        return start(
            context,
            listOf(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
            )
        )
    }

    private fun start(context: Context, intents: List<Intent>): Boolean {
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return true
            } catch (e: ActivityNotFoundException) {
                // try the next fallback
            } catch (t: Throwable) {
                // try the next fallback
            }
        }
        return false
    }
}
