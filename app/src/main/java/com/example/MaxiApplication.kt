package com.example

import android.app.Application
import com.example.brain.GeminiClient
import com.example.data.MaxiDatabase
import com.example.data.MaxiRepository
import com.example.data.SecurePreferences
import com.example.voice.KwsModelManager
import com.example.voice.SpeechOutputManager

class MaxiApplication : Application() {

    lateinit var securePrefs: SecurePreferences
        private set

    lateinit var repository: MaxiRepository
        private set

    lateinit var kwsModelManager: KwsModelManager
        private set

    lateinit var geminiClient: GeminiClient
        private set

    lateinit var speechOutputManager: SpeechOutputManager
        private set

    lateinit var coordinator: MaxiAssistantCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        securePrefs = SecurePreferences(this)
        val db = MaxiDatabase.getInstance(this)
        repository = MaxiRepository(db.chatMessageDao(), db.logEntryDao())
        kwsModelManager = KwsModelManager(this, repository)
        geminiClient = GeminiClient()
        speechOutputManager = SpeechOutputManager(this, repository)
        coordinator = MaxiAssistantCoordinator(
            context = this,
            prefs = securePrefs,
            repository = repository,
            geminiClient = geminiClient,
            speechOutput = speechOutputManager
        )
    }
}
