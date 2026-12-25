package com.noorvoice.tts

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.noorvoice.tts.engine.ClauseSplitter
import com.noorvoice.tts.engine.KeepAliveService
import com.noorvoice.tts.engine.LowLatencyAudioPlayer
import com.noorvoice.tts.engine.ModelStore
import com.noorvoice.tts.engine.TtsEngineManager
import com.noorvoice.tts.text.TrilingualTextRepair
import com.noorvoice.tts.ui.CustomWordsActivity
import com.noorvoice.tts.ui.SystemLinks
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var statusHint: TextView
    private lateinit var speechInput: TextInputEditText
    private lateinit var keepAliveSwitch: MaterialSwitch

    private val player = LowLatencyAudioPlayer()
    private var speechThread: Thread? = null

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNullOrEmpty()) return@registerForActivityResult
            importModel(uris)
        }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) KeepAliveService.start(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        statusHint = findViewById(R.id.statusHint)
        speechInput = findViewById(R.id.speechInput)
        keepAliveSwitch = findViewById(R.id.keepAliveSwitch)

        findViewById<MaterialButton>(R.id.speakButton).setOnClickListener { speak() }
        findViewById<MaterialButton>(R.id.stopButton).setOnClickListener { stopSpeaking() }
        findViewById<MaterialButton>(R.id.importButton).setOnClickListener { pickModel() }
        findViewById<MaterialButton>(R.id.customWordsButton).setOnClickListener {
            startActivity(android.content.Intent(this, CustomWordsActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.batteryButton).setOnClickListener {
            if (!SystemLinks.openBatterySettings(this)) {
                Toast.makeText(this, R.string.battery_dialog_message, Toast.LENGTH_LONG).show()
            }
        }
        findViewById<MaterialButton>(R.id.ttsSettingsButton).setOnClickListener {
            SystemLinks.openTtsSettings(this)
        }

        keepAliveSwitch.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    KeepAliveService.start(this)
                }
            } else {
                KeepAliveService.stop(this)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        TtsEngineManager.loadDictionary(this)
        refreshStatus()
        thread(name = "noorvoice-warmup") {
            val loaded = TtsEngineManager.ensureLoaded(applicationContext)
            runOnUiThread {
                refreshStatus()
                keepAliveSwitch.isChecked = loaded && isKeepAliveRunning()
            }
        }
    }

    override fun onDestroy() {
        player.release()
        speechThread?.interrupt()
        super.onDestroy()
    }

    private fun refreshStatus() {
        val status = TtsEngineManager.status(this)
        if (status.loaded) {
            statusText.setText(R.string.model_status_loaded)
            val source = if (status.source == "bundled") "bundled in the app" else "imported"
            statusHint.text = getString(
                R.string.model_hint_loaded
            ) + "\n" + source + " • " + status.sampleRate + " Hz"
        } else {
            statusText.setText(R.string.model_status_missing)
            statusHint.setText(R.string.model_hint_missing)
        }
    }

    private fun isKeepAliveRunning(): Boolean = keepAliveSwitch.isChecked

    private fun pickModel() {
        importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
    }

    private fun importModel(uris: List<android.net.Uri>) {
        statusText.setText(R.string.model_status_loading)
        thread(name = "noorvoice-import") {
            val ok = ModelStore.import(applicationContext, uris)
            if (ok) TtsEngineManager.reload(applicationContext)
            runOnUiThread {
                Toast.makeText(
                    this,
                    if (ok) R.string.import_done else R.string.import_failed,
                    Toast.LENGTH_LONG
                ).show()
                refreshStatus()
            }
        }
    }

    private fun speak() {
        val raw = speechInput.text?.toString().orEmpty()
        val text = TrilingualTextRepair.repair(raw)
        if (text.isBlank()) return

        stopSpeaking()
        if (!TtsEngineManager.ensureLoaded(this)) {
            Toast.makeText(this, R.string.no_model, Toast.LENGTH_LONG).show()
            refreshStatus()
            return
        }

        player.start(TtsEngineManager.currentSampleRate())
        val clauses = ClauseSplitter.split(text)
        speechThread = thread(name = "noorvoice-test-speech") {
            for (clause in clauses) {
                if (Thread.currentThread().isInterrupted) break
                TtsEngineManager.synthesizeClause(clause, 1.0f) { samples ->
                    player.write(samples)
                    !Thread.currentThread().isInterrupted
                }
            }
        }
    }

    private fun stopSpeaking() {
        TtsEngineManager.stopSpeaking()
        speechThread?.interrupt()
        speechThread = null
        player.stop()
    }
}
