// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.text.Normalizer

/**
 * Un'app avviabile. L'icona NON è qui: viene caricata solo quando serve, tramite [IconCache],
 * così l'elenco si carica subito e la memoria resta limitata anche con centinaia di app.
 */
class AppInfo(
    val component: ComponentName,
    val label: String,
    internal val info: LauncherActivityInfo,
) {
    val packageName: String get() = component.packageName

    /** Etichetta normalizzata (minuscole, senza accenti), calcolata una volta sola per la ricerca. */
    val searchKey: String = normalizeForSearch(label)

    override fun equals(other: Any?) = other is AppInfo && other.component == component && other.label == label
    override fun hashCode() = component.hashCode() * 31 + label.hashCode()
}

/** Elenco delle app avviabili, aggiornato quando si installa o disinstalla qualcosa. */
class AppsRepository(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val user: UserHandle = Process.myUserHandle()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loadJob: Job? = null

    val icons = IconCache(context)

    /** null = elenco non ancora caricato. */
    private val _apps = MutableStateFlow<List<AppInfo>?>(null)
    val apps: StateFlow<List<AppInfo>?> = _apps.asStateFlow()

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle?) = changed(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle?) = changed(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle?) = changed(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle?, replacing: Boolean) =
            packageNames.forEach(::changed)
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle?, replacing: Boolean) =
            packageNames.forEach(::changed)
    }

    init {
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        reload(debounceMs = 0)
    }

    private fun changed(packageName: String) {
        icons.invalidate(packageName)
        reload()
    }

    /** Un aggiornamento d'app genera più eventi di fila: li raggruppa in un solo ricaricamento. */
    fun reload(debounceMs: Long = 300) {
        loadJob?.cancel()
        loadJob = scope.launch {
            if (debounceMs > 0) delay(debounceMs)
            _apps.value = load()
        }
    }

    fun launch(component: ComponentName) {
        launcherApps.startMainActivity(component, user, null, null)
    }

    fun close() {
        launcherApps.unregisterCallback(callback)
        scope.cancel()
    }

    private fun load(): List<AppInfo> {
        val collator = Collator.getInstance()
        return launcherApps.getActivityList(null, user)
            .asSequence()
            .filter { it.componentName.packageName != context.packageName }
            .map { AppInfo(it.componentName, it.label.toString(), it) }
            .sortedWith(compareBy(collator) { it.label })
            .toList()
    }
}

/**
 * Cache delle icone con tetto in byte (1/8 della memoria dell'app): le icone si caricano
 * fuori dal thread principale solo per le app visibili, e le meno usate vengono liberate.
 */
class IconCache(context: Context) {
    private val iconPx = (80 * context.resources.displayMetrics.density).toInt()
    private val cache = object : LruCache<ComponentName, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
    ) {
        override fun sizeOf(key: ComponentName, value: ImageBitmap) = value.width * value.height * 4
    }

    fun peek(app: AppInfo): ImageBitmap? = cache.get(app.component)

    /** Carica in modo bloccante: da chiamare solo fuori dal thread principale. */
    fun loadBlocking(app: AppInfo): ImageBitmap? = cache.get(app.component) ?: runCatching {
        app.info.getIcon(0).toBitmap(iconPx, iconPx).asImageBitmap()
    }.getOrNull()?.also { cache.put(app.component, it) }

    suspend fun load(app: AppInfo): ImageBitmap? = peek(app) ?: withContext(Dispatchers.IO) { loadBlocking(app) }

    fun invalidate(packageName: String) {
        cache.snapshot().keys.filter { it.packageName == packageName }.forEach { cache.remove(it) }
    }
}

private val DIACRITICS = Regex("\\p{Mn}+")

/** Confronto che ignora maiuscole e accenti ("citta" trova "Città"). */
fun normalizeForSearch(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(DIACRITICS, "").lowercase()
