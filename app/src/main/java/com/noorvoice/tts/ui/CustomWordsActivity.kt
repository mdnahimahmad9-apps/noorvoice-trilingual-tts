package com.noorvoice.tts.ui

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.noorvoice.tts.R
import com.noorvoice.tts.engine.ModelStore
import com.noorvoice.tts.engine.TtsEngineManager
import com.noorvoice.tts.text.PronunciationDictionary

/** Permanent word -> IPA overrides, stored in the app's internal storage. */
class CustomWordsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_custom_words)

        val input = findViewById<TextInputEditText>(R.id.wordsInput)
        val saved = ModelStore.readCustomWords(this)
        input.setText(
            if (saved.isBlank()) {
                "# word = /ipa/\n# নূর = nuːr\n# hello = həˈloʊ\n# Islam = ɪsˈlɑːm"
            } else {
                saved
            }
        )

        findViewById<MaterialButton>(R.id.saveButton).setOnClickListener {
            val text = input.text?.toString().orEmpty()
            ModelStore.writeCustomWords(this, text)
            TtsEngineManager.setDictionary(this, PronunciationDictionary.parse(text))
            Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
        }
    }
}
