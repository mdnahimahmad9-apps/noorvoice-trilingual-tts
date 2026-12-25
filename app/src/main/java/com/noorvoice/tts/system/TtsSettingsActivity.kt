package com.noorvoice.tts.system

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.noorvoice.tts.R
import com.noorvoice.tts.engine.TtsEngineManager
import com.noorvoice.tts.ui.SystemLinks

/** Opened by Android when the user configures this engine. */
class TtsSettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tts_settings)

        val status = findViewById<TextView>(R.id.settingsStatus)
        val engineStatus = TtsEngineManager.status(this)
        status.text = if (engineStatus.loaded) {
            getString(R.string.model_status_loaded)
        } else {
            getString(R.string.model_status_missing)
        }

        findViewById<MaterialButton>(R.id.openSystemTtsButton).setOnClickListener {
            SystemLinks.openTtsSettings(this)
        }
        findViewById<MaterialButton>(R.id.closeButton).setOnClickListener { finish() }
    }
}
