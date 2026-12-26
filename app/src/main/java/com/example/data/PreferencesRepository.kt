package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.PaddingMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.iso2GodDataStore by preferencesDataStore(name = "iso2god_settings")

data class UserPreferences(
    val defaultPaddingMode: PaddingMode = PaddingMode.FULL,
    val outputTreeUri: String = "",
    val outputFolderName: String = "",
    val createTitleFolder: Boolean = true,
    val verifySha1: Boolean = true,
    val keepScreenAwake: Boolean = true,
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val PADDING_MODE = stringPreferencesKey("default_padding_mode")
        val OUTPUT_TREE_URI = stringPreferencesKey("output_tree_uri")
        val OUTPUT_FOLDER_NAME = stringPreferencesKey("output_folder_name")
        val CREATE_TITLE_FOLDER = booleanPreferencesKey("create_title_folder")
        val VERIFY_SHA1 = booleanPreferencesKey("verify_sha1")
        val KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake")
    }

    val preferences: Flow<UserPreferences> = context.iso2GodDataStore.data.map { prefs ->
        val modeName = prefs[Keys.PADDING_MODE] ?: PaddingMode.FULL.name
        val mode = PaddingMode.entries.firstOrNull { it.name == modeName } ?: PaddingMode.FULL
        UserPreferences(
            defaultPaddingMode = mode,
            outputTreeUri = prefs[Keys.OUTPUT_TREE_URI] ?: "",
            outputFolderName = prefs[Keys.OUTPUT_FOLDER_NAME] ?: "",
            createTitleFolder = prefs[Keys.CREATE_TITLE_FOLDER] ?: true,
            verifySha1 = prefs[Keys.VERIFY_SHA1] ?: true,
            keepScreenAwake = prefs[Keys.KEEP_SCREEN_AWAKE] ?: true,
        )
    }

    suspend fun setDefaultPaddingMode(mode: PaddingMode) {
        context.iso2GodDataStore.edit { it[Keys.PADDING_MODE] = mode.name }
    }

    suspend fun setOutputFolder(uri: String, displayName: String) {
        context.iso2GodDataStore.edit {
            it[Keys.OUTPUT_TREE_URI] = uri
            it[Keys.OUTPUT_FOLDER_NAME] = displayName
        }
    }

    suspend fun setCreateTitleFolder(enabled: Boolean) {
        context.iso2GodDataStore.edit { it[Keys.CREATE_TITLE_FOLDER] = enabled }
    }

    suspend fun setVerifySha1(enabled: Boolean) {
        context.iso2GodDataStore.edit { it[Keys.VERIFY_SHA1] = enabled }
    }

    suspend fun setKeepScreenAwake(enabled: Boolean) {
        context.iso2GodDataStore.edit { it[Keys.KEEP_SCREEN_AWAKE] = enabled }
    }
}
