package com.thurble.editor.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.thurble.editor.domain.ExportCodec
import com.thurble.editor.domain.ExportFormat
import com.thurble.editor.domain.ExportResolution
import com.thurble.editor.domain.ExportSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore by preferencesDataStore(name = "thurble_settings")

enum class SortOrder(val label: String) { DATE("Tanggal"), NAME("Nama"), DURATION("Durasi") }

@Singleton
class SettingsStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val kSort = stringPreferencesKey("sort")
    private val kRes = stringPreferencesKey("export_res")
    private val kFps = intPreferencesKey("export_fps")
    private val kBitrate = intPreferencesKey("export_bitrate")
    private val kCodec = stringPreferencesKey("export_codec")
    private val kWelcomeComplete = booleanPreferencesKey("welcome_complete")
    private val kProfilePhoto = stringPreferencesKey("profile_photo_uri")
    private val kExperience = intPreferencesKey("profile_experience")

    val welcomeComplete: Flow<Boolean> = context.settingsDataStore.data.map { it[kWelcomeComplete] ?: false }
    val profilePhotoUri: Flow<String?> = context.settingsDataStore.data.map { it[kProfilePhoto] }
    val experience: Flow<Int> = context.settingsDataStore.data.map { it[kExperience] ?: 0 }

    suspend fun completeWelcome() { context.settingsDataStore.edit { it[kWelcomeComplete] = true } }
    suspend fun setProfilePhotoUri(uri: String?) {
        context.settingsDataStore.edit { prefs -> if (uri == null) prefs.remove(kProfilePhoto) else prefs[kProfilePhoto] = uri }
    }
    suspend fun addEditExperience(points: Int = 5) {
        context.settingsDataStore.edit { prefs -> prefs[kExperience] = (prefs[kExperience] ?: 0) + points.coerceAtLeast(0) }
    }
    private val kFormat = stringPreferencesKey("export_format")

    val sortOrder: Flow<SortOrder> = context.settingsDataStore.data.map { p: Preferences ->
        runCatching { SortOrder.valueOf(p[kSort] ?: "DATE") }.getOrDefault(SortOrder.DATE)
    }

    suspend fun setSortOrder(order: SortOrder) {
        context.settingsDataStore.edit { it[kSort] = order.name }
    }

    val exportSettings: Flow<ExportSettings> = context.settingsDataStore.data.map { p: Preferences ->
        ExportSettings(
            resolution = runCatching { ExportResolution.valueOf(p[kRes] ?: "P1080") }.getOrDefault(ExportResolution.P1080),
            fps = p[kFps] ?: 30,
            bitrateMbps = p[kBitrate] ?: 8,
            codec = runCatching { ExportCodec.valueOf(p[kCodec] ?: "H264") }.getOrDefault(ExportCodec.H264),
            format = runCatching { ExportFormat.valueOf(p[kFormat] ?: "MP4") }.getOrDefault(ExportFormat.MP4)
        ).normalized()
    }

    suspend fun saveExportSettings(s: ExportSettings) {
        context.settingsDataStore.edit {
            it[kRes] = s.resolution.name
            it[kFps] = s.fps
            it[kBitrate] = s.bitrateMbps
            it[kCodec] = s.codec.name
            it[kFormat] = s.format.name
        }
    }
}
