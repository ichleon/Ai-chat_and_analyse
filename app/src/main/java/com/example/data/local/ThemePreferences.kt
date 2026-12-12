package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "datamind_preferences")

enum class ThemeMode(val labelDe: String) {
  SYSTEM("System"),
  DARK("Dunkel"),
  LIGHT("Hell"),
}

data class AccentPreset(
  val id: String,
  val nameDe: String,
  val argb: Long,
)

val AccentPresets =
  listOf(
    AccentPreset("cyan", "Elektro-Cyan", 0xFF00D2FF),
    AccentPreset("emerald", "Smaragd-Matrix", 0xFF10B981),
    AccentPreset("amber", "Bernstein-Terminal", 0xFFF59E0B),
    AccentPreset("violet", "Violett-Puls", 0xFF8B5CF6),
    AccentPreset("coral", "Koralle-Signal", 0xFFF43F5E),
    AccentPreset("cobalt", "Kobalt-Blau", 0xFF3B82F6),
  )

data class AppSettings(
  val themeMode: ThemeMode = ThemeMode.DARK,
  val accentColorArgb: Long = 0xFF00D2FF,
  val activeProvider: AiProviderType = AiProviderType.LOCAL_GGUF,
  val activeLocalModelId: Long = -1L,
  val activeOllamaServerId: Long = -1L,
  val systemPrompt: String =
    "Du bist ein präziser deutscher Daten- und API-Assistent. Nutze die bereitgestellten Werkzeuge für SQLite-Tabellen, API-Endpunkte und Diagramme.",
  val temperature: Float = 0.3f,
  val contextSize: Int = 2048,
)

class AppPreferencesRepository(private val context: Context) {

  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val ACCENT_COLOR = longPreferencesKey("accent_color")
    val ACTIVE_PROVIDER = stringPreferencesKey("active_provider")
    val ACTIVE_LOCAL_MODEL_ID = longPreferencesKey("active_local_model_id")
    val ACTIVE_OLLAMA_SERVER_ID = longPreferencesKey("active_ollama_server_id")
    val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
    val TEMPERATURE = floatPreferencesKey("temperature")
    val CONTEXT_SIZE = intPreferencesKey("context_size")
  }

  val settingsFlow: Flow<AppSettings> =
    context.dataStore.data.map { prefs ->
      AppSettings(
        themeMode =
          runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name) }
            .getOrDefault(ThemeMode.DARK),
        accentColorArgb = prefs[Keys.ACCENT_COLOR] ?: 0xFF00D2FF,
        activeProvider =
          runCatching {
              AiProviderType.valueOf(prefs[Keys.ACTIVE_PROVIDER] ?: AiProviderType.LOCAL_GGUF.name)
            }
            .getOrDefault(AiProviderType.LOCAL_GGUF),
        activeLocalModelId = prefs[Keys.ACTIVE_LOCAL_MODEL_ID] ?: -1L,
        activeOllamaServerId = prefs[Keys.ACTIVE_OLLAMA_SERVER_ID] ?: -1L,
        systemPrompt =
          prefs[Keys.SYSTEM_PROMPT]
            ?: "Du bist ein präziser deutscher Daten- und API-Assistent. Nutze die bereitgestellten Werkzeuge für SQLite-Tabellen, API-Endpunkte und Diagramme.",
        temperature = prefs[Keys.TEMPERATURE] ?: 0.3f,
        contextSize = prefs[Keys.CONTEXT_SIZE] ?: 2048,
      )
    }

  suspend fun setThemeMode(mode: ThemeMode) {
    context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setAccentColor(argb: Long) {
    context.dataStore.edit { it[Keys.ACCENT_COLOR] = argb }
  }

  suspend fun setActiveProvider(provider: AiProviderType) {
    context.dataStore.edit { it[Keys.ACTIVE_PROVIDER] = provider.name }
  }

  suspend fun setActiveLocalModelId(modelId: Long) {
    context.dataStore.edit { it[Keys.ACTIVE_LOCAL_MODEL_ID] = modelId }
  }

  suspend fun setActiveOllamaServerId(serverId: Long) {
    context.dataStore.edit { it[Keys.ACTIVE_OLLAMA_SERVER_ID] = serverId }
  }

  suspend fun updateInferenceConfig(systemPrompt: String, temperature: Float, contextSize: Int) {
    context.dataStore.edit {
      it[Keys.SYSTEM_PROMPT] = systemPrompt
      it[Keys.TEMPERATURE] = temperature
      it[Keys.CONTEXT_SIZE] = contextSize
    }
  }
}
