package com.noorvoice.tts.system

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech

/** Answers android.speech.tts.engine.GET_SAMPLE_TEXT. */
class GetSampleTextActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The framework sends "language", "country" and "variant" extras here.
        val locale = intent.getStringExtra("language") ?: ""
        val sample = when {
            locale.startsWith("ben") || locale.startsWith("bn") ->
                "আসসালামু আলাইকুম। এটি নূরভয়েস। বাংলা, আরবি আর ইংরেজি একসাথে বলা যায়।"
            locale.startsWith("ara") || locale.startsWith("ar") ->
                "السلام عليكم. هذا صوت نور. نتكلم العربية والإنجليزية والبنغالية."
            else ->
                "Hello, this is NoorVoice. It speaks Bengali, Arabic and English offline."
        }

        val result = Intent()
        result.putExtra(TextToSpeech.Engine.EXTRA_SAMPLE_TEXT, sample)
        setResult(RESULT_OK, result)
        finish()
    }
}
