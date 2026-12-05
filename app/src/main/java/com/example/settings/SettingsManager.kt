package com.example.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.particle.QualityPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.neuroDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "neurosphere_settings"
)

data class NeuroSettings(
    val qualityPreset: QualityPreset = QualityPreset.BALANCED,
    val particleDensity: Float = 1.0f,
    val particleSize: Float = 1.0f,
    val animationSpeed: Float = 1.0f,
    val glowIntensity: Float = 1.0f,
    val connectionLinesEnabled: Boolean = true,
    val connectionDensity: Float = 0.9f,
    val connectionDistance: Float = 0.22f,
    val connectionBrightness: Float = 1.0f,
    val connectionAnimationEnabled: Boolean = true,
    val neuralSpeechWavesEnabled: Boolean = true,
    val autoRotationEnabled: Boolean = true,
    val interactionSensitivity: Float = 1.0f,
    val audioSensitivity: Float = 1.15f,
    val adaptiveFpsEnabled: Boolean = true,
    val backgroundTheme: Int = 0
)

class SettingsManager(private val context: Context) {

    private object Keys {
        val QUALITY_PRESET = stringPreferencesKey("quality_preset")
        val PARTICLE_DENSITY = floatPreferencesKey("particle_density")
        val PARTICLE_SIZE = floatPreferencesKey("particle_size")
        val ANIMATION_SPEED = floatPreferencesKey("animation_speed")
        val GLOW_INTENSITY = floatPreferencesKey("glow_intensity")
        val CONNECTION_LINES = booleanPreferencesKey("connection_lines")
        val CONNECTION_DENSITY = floatPreferencesKey("connection_density")
        val CONNECTION_DISTANCE = floatPreferencesKey("connection_distance")
        val CONNECTION_BRIGHTNESS = floatPreferencesKey("connection_brightness")
        val CONNECTION_ANIMATED = booleanPreferencesKey("connection_animated")
        val NEURAL_SPEECH_WAVES = booleanPreferencesKey("neural_speech_waves")
        val AUTO_ROTATION = booleanPreferencesKey("auto_rotation")
        val INTERACTION_SENS = floatPreferencesKey("interaction_sensitivity")
        val AUDIO_SENS = floatPreferencesKey("audio_sensitivity")
        val ADAPTIVE_FPS = booleanPreferencesKey("adaptive_fps")
        val BACKGROUND_THEME = intPreferencesKey("background_theme")
    }

    val settingsFlow: Flow<NeuroSettings> = context.neuroDataStore.data.map { prefs ->
        val presetName = prefs[Keys.QUALITY_PRESET] ?: QualityPreset.BALANCED.name
        val preset = runCatching { QualityPreset.valueOf(presetName) }
            .getOrDefault(QualityPreset.BALANCED)

        NeuroSettings(
            qualityPreset = preset,
            particleDensity = (prefs[Keys.PARTICLE_DENSITY] ?: 1.0f).coerceIn(0.45f, 1.15f),
            particleSize = (prefs[Keys.PARTICLE_SIZE] ?: 1.0f).coerceIn(0.5f, 1.8f),
            animationSpeed = (prefs[Keys.ANIMATION_SPEED] ?: 1.0f).coerceIn(0.35f, 2.2f),
            glowIntensity = (prefs[Keys.GLOW_INTENSITY] ?: 1.0f).coerceIn(0.3f, 1.8f),
            connectionLinesEnabled = prefs[Keys.CONNECTION_LINES] ?: (preset != QualityPreset.LOW),
            connectionDensity = (prefs[Keys.CONNECTION_DENSITY] ?: 0.9f).coerceIn(0.2f, 1.5f),
            connectionDistance = (prefs[Keys.CONNECTION_DISTANCE] ?: 0.22f).coerceIn(0.12f, 0.42f),
            connectionBrightness = (prefs[Keys.CONNECTION_BRIGHTNESS] ?: 1.0f).coerceIn(0.2f, 1.8f),
            connectionAnimationEnabled = prefs[Keys.CONNECTION_ANIMATED] ?: true,
            neuralSpeechWavesEnabled = prefs[Keys.NEURAL_SPEECH_WAVES] ?: true,
            autoRotationEnabled = prefs[Keys.AUTO_ROTATION] ?: true,
            interactionSensitivity = (prefs[Keys.INTERACTION_SENS] ?: 1.0f).coerceIn(0.4f, 2.0f),
            audioSensitivity = (prefs[Keys.AUDIO_SENS] ?: 1.15f).coerceIn(0.4f, 2.2f),
            adaptiveFpsEnabled = prefs[Keys.ADAPTIVE_FPS] ?: true,
            backgroundTheme = (prefs[Keys.BACKGROUND_THEME] ?: 0).coerceIn(0, 3)
        )
    }

    suspend fun updateSettings(transform: (NeuroSettings) -> NeuroSettings) {
        context.neuroDataStore.edit { prefs ->
            val currentPreset = runCatching {
                QualityPreset.valueOf(prefs[Keys.QUALITY_PRESET] ?: QualityPreset.BALANCED.name)
            }.getOrDefault(QualityPreset.BALANCED)

            val current = NeuroSettings(
                qualityPreset = currentPreset,
                particleDensity = prefs[Keys.PARTICLE_DENSITY] ?: 1.0f,
                particleSize = prefs[Keys.PARTICLE_SIZE] ?: 1.0f,
                animationSpeed = prefs[Keys.ANIMATION_SPEED] ?: 1.0f,
                glowIntensity = prefs[Keys.GLOW_INTENSITY] ?: 1.0f,
                connectionLinesEnabled = prefs[Keys.CONNECTION_LINES] ?: true,
                connectionDensity = prefs[Keys.CONNECTION_DENSITY] ?: 0.9f,
                connectionDistance = prefs[Keys.CONNECTION_DISTANCE] ?: 0.22f,
                connectionBrightness = prefs[Keys.CONNECTION_BRIGHTNESS] ?: 1.0f,
                connectionAnimationEnabled = prefs[Keys.CONNECTION_ANIMATED] ?: true,
                neuralSpeechWavesEnabled = prefs[Keys.NEURAL_SPEECH_WAVES] ?: true,
                autoRotationEnabled = prefs[Keys.AUTO_ROTATION] ?: true,
                interactionSensitivity = prefs[Keys.INTERACTION_SENS] ?: 1.0f,
                audioSensitivity = prefs[Keys.AUDIO_SENS] ?: 1.15f,
                adaptiveFpsEnabled = prefs[Keys.ADAPTIVE_FPS] ?: true,
                backgroundTheme = prefs[Keys.BACKGROUND_THEME] ?: 0
            )

            val updated = transform(current)
            prefs[Keys.QUALITY_PRESET] = updated.qualityPreset.name
            prefs[Keys.PARTICLE_DENSITY] = updated.particleDensity
            prefs[Keys.PARTICLE_SIZE] = updated.particleSize
            prefs[Keys.ANIMATION_SPEED] = updated.animationSpeed
            prefs[Keys.GLOW_INTENSITY] = updated.glowIntensity
            prefs[Keys.CONNECTION_LINES] = updated.connectionLinesEnabled
            prefs[Keys.CONNECTION_DENSITY] = updated.connectionDensity
            prefs[Keys.CONNECTION_DISTANCE] = updated.connectionDistance
            prefs[Keys.CONNECTION_BRIGHTNESS] = updated.connectionBrightness
            prefs[Keys.CONNECTION_ANIMATED] = updated.connectionAnimationEnabled
            prefs[Keys.NEURAL_SPEECH_WAVES] = updated.neuralSpeechWavesEnabled
            prefs[Keys.AUTO_ROTATION] = updated.autoRotationEnabled
            prefs[Keys.INTERACTION_SENS] = updated.interactionSensitivity
            prefs[Keys.AUDIO_SENS] = updated.audioSensitivity
            prefs[Keys.ADAPTIVE_FPS] = updated.adaptiveFpsEnabled
            prefs[Keys.BACKGROUND_THEME] = updated.backgroundTheme
        }
    }

    suspend fun applyPreset(preset: QualityPreset) {
        updateSettings { current ->
            when (preset) {
                QualityPreset.LOW -> current.copy(
                    qualityPreset = QualityPreset.LOW,
                    particleDensity = 0.85f,
                    connectionLinesEnabled = false,
                    glowIntensity = 0.85f,
                    adaptiveFpsEnabled = true
                )
                QualityPreset.BALANCED -> current.copy(
                    qualityPreset = QualityPreset.BALANCED,
                    particleDensity = 1.0f,
                    connectionLinesEnabled = true,
                    connectionDensity = 0.9f,
                    glowIntensity = 1.0f,
                    adaptiveFpsEnabled = true
                )
                QualityPreset.HIGH -> current.copy(
                    qualityPreset = QualityPreset.HIGH,
                    particleDensity = 1.0f,
                    connectionLinesEnabled = true,
                    connectionDensity = 1.1f,
                    glowIntensity = 1.15f,
                    adaptiveFpsEnabled = true
                )
                QualityPreset.ULTRA -> current.copy(
                    qualityPreset = QualityPreset.ULTRA,
                    particleDensity = 1.05f,
                    connectionLinesEnabled = true,
                    connectionDensity = 1.25f,
                    glowIntensity = 1.25f,
                    adaptiveFpsEnabled = false
                )
            }
        }
    }

    suspend fun resetDefaults() {
        updateSettings { NeuroSettings() }
    }
}
