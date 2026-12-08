// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import android.os.CancellationSignal
import it.grandmalauncher.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Meteo pronto da mostrare: temperature già arrotondate in °C. */
data class Weather(
    val code: Int,
    val isDay: Boolean,
    val current: Int,
    val min: Int,
    val max: Int,
    val fetchedAt: Long,
    val placeKey: String,
) {
    @get:DrawableRes
    val iconRes: Int get() = weatherIcon(code, isDay)
}

/** Codici WMO usati da Open-Meteo → icona. */
@DrawableRes
fun weatherIcon(code: Int, isDay: Boolean): Int = when (code) {
    0 -> if (isDay) R.drawable.weather_sun else R.drawable.weather_moon
    1, 2 -> if (isDay) R.drawable.weather_partly else R.drawable.weather_moon
    3 -> R.drawable.weather_cloud
    45, 48 -> R.drawable.weather_fog
    in 51..67, in 80..82 -> R.drawable.weather_rain
    in 71..77, 85, 86 -> R.drawable.weather_snow
    in 95..99 -> R.drawable.weather_storm
    else -> R.drawable.weather_cloud
}

data class Place(val name: String, val lat: Double, val lon: Double)

/**
 * Meteo da Open-Meteo (gratuito, senza chiave e senza registrazione).
 * Al servizio arrivano solo coordinate arrotondate a ~1 km. Il risultato resta in cache
 * per [MAX_AGE_MS] e viene salvato, così all'avvio la Home lo mostra subito.
 */
class WeatherRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("weather_cache", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _weather = MutableStateFlow(loadCached())
    val weather: StateFlow<Weather?> = _weather.asStateFlow()

    /** Aggiorna se il dato è vecchio o la località è cambiata. Non fa nulla se è già in corso. */
    fun refresh(settings: LauncherSettings, force: Boolean = false) {
        if (!settings.weatherEnabled) return
        if (job?.isActive == true && !force) return
        job?.cancel()
        job = scope.launch {
            val coords = coordinates(settings) ?: return@launch
            val key = placeKey(coords.first, coords.second)
            val cached = _weather.value
            val fresh = cached != null && cached.placeKey == key &&
                System.currentTimeMillis() - cached.fetchedAt < MAX_AGE_MS
            if (fresh && !force) return@launch
            fetch(coords.first, coords.second, key)?.let {
                _weather.value = it
                save(it)
            }
        }
    }

    fun close() = scope.cancel()

    /** Cerca una città per nome (es. "Bari") con il geocoding di Open-Meteo. */
    suspend fun findPlace(name: String): Place? = withContext(Dispatchers.IO) {
        val lang = Locale.getDefault().language
        val url = "https://geocoding-api.open-meteo.com/v1/search?count=1&format=json" +
            "&language=$lang&name=" + Uri.encode(name.trim())
        val json = httpGet(url) ?: return@withContext null
        val first = json.optJSONArray("results")?.optJSONObject(0) ?: return@withContext null
        val admin = first.optString("admin1").takeIf { it.isNotBlank() && it != first.optString("name") }
        Place(
            name = listOfNotNull(first.optString("name"), admin).joinToString(", "),
            lat = first.getDouble("latitude"),
            lon = first.getDouble("longitude"),
        )
    }

    fun hasLocationPermission() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private suspend fun coordinates(s: LauncherSettings): Pair<Double, Double>? {
        if (s.weatherLat != null && s.weatherLon != null) return s.weatherLat to s.weatherLon
        if (!hasLocationPermission()) return null
        val loc = currentLocation() ?: return null
        return loc.latitude to loc.longitude
    }

    @SuppressLint("MissingPermission") // verificato in hasLocationPermission()
    private suspend fun currentLocation(): Location? {
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val recent = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (recent != null && System.currentTimeMillis() - recent.time < 3 * 60 * 60 * 1000L) return recent

        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> return recent
        }
        val fresh = withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                LocationManagerCompat.getCurrentLocation(
                    lm, provider, signal, ContextCompat.getMainExecutor(context),
                ) { cont.resume(it) }
            }
        }
        return fresh ?: recent
    }

    private fun fetch(lat: Double, lon: Double, key: String): Weather? {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${round2(lat)}&longitude=${round2(lon)}" +
            "&current=temperature_2m,weather_code,is_day" +
            "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"
        val json = httpGet(url) ?: return null
        return runCatching {
            val cur = json.getJSONObject("current")
            val daily = json.getJSONObject("daily")
            Weather(
                code = cur.getInt("weather_code"),
                isDay = cur.optInt("is_day", 1) == 1,
                current = cur.getDouble("temperature_2m").roundToInt(),
                min = daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(),
                max = daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(),
                fetchedAt = System.currentTimeMillis(),
                placeKey = key,
            )
        }.getOrNull()
    }

    private fun httpGet(url: String): JSONObject? = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            conn.setRequestProperty("User-Agent", "GrandmaLauncher")
            if (conn.responseCode != 200) return@runCatching null
            JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun loadCached(): Weather? {
        val raw = prefs.getString("last", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            Weather(
                o.getInt("code"), o.getBoolean("isDay"), o.getInt("current"), o.getInt("min"), o.getInt("max"),
                o.getLong("fetchedAt"), o.getString("placeKey"),
            )
        }.getOrNull()?.takeIf { System.currentTimeMillis() - it.fetchedAt < STALE_MS }
    }

    private fun save(w: Weather) {
        val o = JSONObject()
            .put("code", w.code).put("isDay", w.isDay).put("current", w.current)
            .put("min", w.min).put("max", w.max).put("fetchedAt", w.fetchedAt).put("placeKey", w.placeKey)
        prefs.edit().putString("last", o.toString()).apply()
    }

    private companion object {
        const val MAX_AGE_MS = 30 * 60 * 1000L
        /** Oltre questo tempo un dato salvato non viene più mostrato. */
        const val STALE_MS = 6 * 60 * 60 * 1000L

        fun round2(v: Double) = String.format(Locale.US, "%.2f", v)
        fun placeKey(lat: Double, lon: Double) = round2(lat) + "," + round2(lon)
    }
}
