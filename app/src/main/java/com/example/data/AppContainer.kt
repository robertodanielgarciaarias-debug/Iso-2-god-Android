package com.example.data

import android.content.Context
import com.example.core.GodConverter
import com.example.core.XgdIsoParser

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }

    val historyRepository: HistoryRepository by lazy {
        HistoryRepository(database.conversionHistoryDao())
    }
    val preferencesRepository: PreferencesRepository by lazy {
        PreferencesRepository(appContext)
    }
    val isoParser: XgdIsoParser by lazy { XgdIsoParser(appContext) }
    val godConverter: GodConverter by lazy { GodConverter(appContext) }
}
