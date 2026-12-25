package com.noorvoice.tts.system

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech

/**
 * Answers android.speech.tts.engine.CHECK_TTS_DATA for the system settings and
 * for reader apps that ask the engine what it can speak.
 */
class CheckVoiceDataActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val available = ArrayList<String>()
        available.add("ben-BGD")
        available.add("ben-IND")
        available.add("ara-SAU")
        available.add("ara-")
        available.add("eng-USA")
        available.add("eng-GBR")

        val unavailable = ArrayList<String>()

        val result = Intent()
        result.putStringArrayListExtra(TextToSpeech.Engine.EXTRA_AVAILABLE_VOICES, available)
        result.putStringArrayListExtra(TextToSpeech.Engine.EXTRA_UNAVAILABLE_VOICES, unavailable)
        setResult(RESULT_OK, result)
        finish()
    }
}
