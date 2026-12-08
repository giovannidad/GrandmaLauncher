// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Tipi di pulsante. I primi sono quelli predefiniti; APP e CONTACT sono aggiunti dall'utente. */
enum class TileKind(val isDefault: Boolean) {
    PHONE(true), WHATSAPP(true), SEARCH(true), MESSAGES(true), INTERNET(true),
    PHOTOS(true), CAMERA(true), ALL_APPS(true), SOS(true),
    APP(false), CONTACT(false),
}

data class Tile(
    val id: String,
    val kind: TileKind,
    val enabled: Boolean = true,
    /** APP: pacchetto e activity da avviare. */
    val packageName: String? = null,
    val className: String? = null,
    /** CONTACT: nome mostrato, numero e foto. */
    val label: String? = null,
    val phone: String? = null,
    val photoUri: String? = null,
) {
    companion object {
        fun app(packageName: String, className: String) =
            Tile(id = "app:$packageName/$className", kind = TileKind.APP, packageName = packageName, className = className)

        fun contact(name: String, phone: String, photoUri: String?) =
            Tile(id = "contact:" + UUID.randomUUID(), kind = TileKind.CONTACT, label = name, phone = phone, photoUri = photoUri)
    }
}

enum class ThemeMode { LIGHT, DARK, CONTRAST }

enum class TextSize(val scale: Float) { NORMAL(1f), LARGE(1.2f), XLARGE(1.4f) }

data class LauncherSettings(
    val tiles: List<Tile> = defaultTiles(),
    val theme: ThemeMode = ThemeMode.LIGHT,
    val textSize: TextSize = TextSize.NORMAL,
    val vibration: Boolean = true,
    val confirmBeforeOpen: Boolean = false,
    val sosNumber: String = "",
    val sosName: String = "",
    val weatherEnabled: Boolean = true,
    /** Città scelta per il meteo; vuota = usa la posizione del telefono. */
    val weatherCity: String = "",
    val weatherLat: Double? = null,
    val weatherLon: Double? = null,
    /** Controllo e installazione automatica degli aggiornamenti, una volta al giorno. */
    val autoUpdate: Boolean = true,
)

fun defaultTiles(): List<Tile> = TileKind.entries
    .filter { it.isDefault }
    .map { Tile(id = it.name, kind = it, enabled = it != TileKind.SOS) }

/** Impostazioni salvate in SharedPreferences come JSON, esposte come StateFlow. */
class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("launcher_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<LauncherSettings> = _state.asStateFlow()

    fun update(transform: (LauncherSettings) -> LauncherSettings) {
        val next = transform(_state.value)
        _state.value = next
        prefs.edit().putString(KEY, toJson(next).toString()).apply()
    }

    private fun load(): LauncherSettings {
        val raw = prefs.getString(KEY, null) ?: return LauncherSettings()
        return runCatching { fromJson(JSONObject(raw)) }.getOrElse { LauncherSettings() }
    }

    private fun toJson(s: LauncherSettings) = JSONObject().apply {
        put("theme", s.theme.name)
        put("textSize", s.textSize.name)
        put("vibration", s.vibration)
        put("confirmBeforeOpen", s.confirmBeforeOpen)
        put("sosNumber", s.sosNumber)
        put("sosName", s.sosName)
        put("weatherEnabled", s.weatherEnabled)
        put("weatherCity", s.weatherCity)
        s.weatherLat?.let { put("weatherLat", it) }
        s.weatherLon?.let { put("weatherLon", it) }
        put("autoUpdate", s.autoUpdate)
        put("tiles", JSONArray().apply {
            s.tiles.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("kind", t.kind.name)
                    put("enabled", t.enabled)
                    t.packageName?.let { put("packageName", it) }
                    t.className?.let { put("className", it) }
                    t.label?.let { put("label", it) }
                    t.phone?.let { put("phone", it) }
                    t.photoUri?.let { put("photoUri", it) }
                })
            }
        })
    }

    private fun fromJson(o: JSONObject): LauncherSettings {
        val arr = o.optJSONArray("tiles") ?: JSONArray()
        val tiles = (0 until arr.length()).mapNotNull { i ->
            val t = arr.getJSONObject(i)
            val kind = runCatching { TileKind.valueOf(t.getString("kind")) }.getOrNull() ?: return@mapNotNull null
            Tile(
                id = t.getString("id"),
                kind = kind,
                enabled = t.optBoolean("enabled", true),
                packageName = t.optStringOrNull("packageName"),
                className = t.optStringOrNull("className"),
                label = t.optStringOrNull("label"),
                phone = t.optStringOrNull("phone"),
                photoUri = t.optStringOrNull("photoUri"),
            )
        }
        // Se una versione futura aggiunge pulsanti predefiniti, li accoda disattivati.
        val missing = defaultTiles().filter { d -> tiles.none { it.kind == d.kind } }.map { it.copy(enabled = false) }
        return LauncherSettings(
            tiles = tiles + missing,
            theme = enumOr(o.optString("theme"), ThemeMode.LIGHT),
            textSize = enumOr(o.optString("textSize"), TextSize.NORMAL),
            vibration = o.optBoolean("vibration", true),
            confirmBeforeOpen = o.optBoolean("confirmBeforeOpen", false),
            sosNumber = o.optString("sosNumber", ""),
            sosName = o.optString("sosName", ""),
            weatherEnabled = o.optBoolean("weatherEnabled", true),
            weatherCity = o.optString("weatherCity", ""),
            weatherLat = if (o.has("weatherLat")) o.getDouble("weatherLat") else null,
            weatherLon = if (o.has("weatherLon")) o.getDouble("weatherLon") else null,
            autoUpdate = o.optBoolean("autoUpdate", true),
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null

    private inline fun <reified E : Enum<E>> enumOr(name: String, default: E): E =
        runCatching { enumValueOf<E>(name) }.getOrDefault(default)

    private companion object {
        const val KEY = "settings_json"
    }
}
