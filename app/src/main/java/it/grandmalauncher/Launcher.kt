// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher

import android.Manifest
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import it.grandmalauncher.data.AppInfo
import it.grandmalauncher.data.AppsRepository
import it.grandmalauncher.data.LauncherSettings
import it.grandmalauncher.data.Tile
import it.grandmalauncher.data.TileKind

/** Cosa succede quando si tocca un pulsante. */
sealed interface Target {
    /** Intent non implementa equals: confronta la forma testuale, così pulsanti identici non si ridisegnano. */
    class LaunchIntent(val intent: Intent) : Target {
        private val key: String = intent.toUri(0)
        override fun equals(other: Any?) = other is LaunchIntent && other.key == key
        override fun hashCode() = key.hashCode()
    }
    data class LaunchComponent(val component: ComponentName) : Target
    data class Call(val number: String) : Target
    data object Search : Target
    data object AllApps : Target
}

/** Un pulsante pronto da disegnare: etichetta, icona e azione già risolte sul telefono. */
data class ResolvedTile(
    val tile: Tile,
    val label: String,
    /** App la cui icona va mostrata (caricata da IconCache); null = usa [iconRes]. */
    val app: AppInfo?,
    @param:DrawableRes val iconRes: Int?,
    /** Pacchetti le cui notifiche accendono il pallino verde. */
    val notificationPackages: Set<String>,
    val target: Target,
    /** true = chiede sempre conferma (SOS), anche se la conferma generale è disattivata. */
    val alwaysConfirm: Boolean = false,
)

class Launcher(private val context: Context, private val apps: AppsRepository) {
    private val pm: PackageManager = context.packageManager

    // ---------- Risoluzione dei pulsanti ----------

    /**
     * Risolve tutti i pulsanti (anche quelli disattivati, servono alle impostazioni).
     * Fa chiamate al PackageManager: va eseguita fuori dal thread principale.
     * Precarica le icone dei pulsanti attivi, così la schermata principale appare già completa.
     */
    fun resolveAll(settings: LauncherSettings, installed: List<AppInfo>): List<ResolvedTile> {
        val byPackage = installed.groupBy { it.packageName }
        return settings.tiles
            .mapNotNull { resolve(it, settings, byPackage) }
            .onEach { if (it.tile.enabled) it.app?.let(apps.icons::loadBlocking) }
    }

    fun resolve(tile: Tile, settings: LauncherSettings, byPackage: Map<String, List<AppInfo>>): ResolvedTile? {
        fun iconOf(pkg: String?) = pkg?.let { byPackage[it]?.firstOrNull() }
        fun str(id: Int) = context.getString(id)

        return when (tile.kind) {
            TileKind.PHONE -> {
                val pkg = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
                    ?: resolvePackage(Intent(Intent.ACTION_DIAL))
                val intent = Intent(Intent.ACTION_DIAL)
                if (pkg == null && !canHandle(intent)) return null
                ResolvedTile(
                    tile, str(R.string.tile_phone), iconOf(pkg), R.drawable.ic_phone,
                    setOfNotNull(pkg, "com.android.server.telecom", "com.android.phone"),
                    Target.LaunchIntent(intent),
                )
            }

            TileKind.WHATSAPP -> {
                val pkg = WHATSAPP_PACKAGES.firstOrNull { byPackage.containsKey(it) } ?: return null
                val intent = pm.getLaunchIntentForPackage(pkg) ?: return null
                ResolvedTile(tile, str(R.string.tile_whatsapp), iconOf(pkg), null, setOf(pkg), Target.LaunchIntent(intent))
            }

            TileKind.MESSAGES -> {
                val pkg = Telephony.Sms.getDefaultSmsPackage(context)
                val intent = pkg?.let { pm.getLaunchIntentForPackage(it) }
                    ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING)
                if (!canHandle(intent)) return null
                ResolvedTile(
                    tile, str(R.string.tile_messages), iconOf(pkg ?: resolvePackage(intent)), null,
                    setOfNotNull(pkg), Target.LaunchIntent(intent),
                )
            }

            TileKind.INTERNET -> {
                val pkg = resolvePackage(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
                val intent = pkg?.let { pm.getLaunchIntentForPackage(it) }
                    ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
                if (!canHandle(intent)) return null
                ResolvedTile(tile, str(R.string.tile_internet), iconOf(pkg), R.drawable.ic_web, setOfNotNull(pkg), Target.LaunchIntent(intent))
            }

            TileKind.PHOTOS -> {
                val pkg = GOOGLE_PHOTOS.takeIf { byPackage.containsKey(it) }
                    ?: resolvePackage(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY))
                    ?: resolvePackage(Intent(Intent.ACTION_VIEW).setType("image/*"))
                    ?: return null
                val intent = pm.getLaunchIntentForPackage(pkg) ?: return null
                ResolvedTile(tile, str(R.string.tile_photos), iconOf(pkg), null, setOf(pkg), Target.LaunchIntent(intent))
            }

            TileKind.CAMERA -> {
                val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                if (!canHandle(intent)) return null
                val pkg = resolvePackage(intent)
                ResolvedTile(tile, str(R.string.tile_camera), iconOf(pkg), null, setOfNotNull(pkg), Target.LaunchIntent(intent))
            }

            TileKind.SEARCH ->
                ResolvedTile(tile, str(R.string.tile_search), null, R.drawable.ic_search, emptySet(), Target.Search)

            TileKind.ALL_APPS ->
                ResolvedTile(tile, str(R.string.tile_all_apps), null, R.drawable.ic_apps, emptySet(), Target.AllApps)

            TileKind.SOS -> {
                if (settings.sosNumber.isBlank()) return null
                ResolvedTile(
                    tile, str(R.string.tile_sos), null, R.drawable.ic_sos, emptySet(),
                    Target.Call(settings.sosNumber), alwaysConfirm = true,
                )
            }

            TileKind.APP -> {
                val pkg = tile.packageName ?: return null
                val app = byPackage[pkg]?.let { list -> list.firstOrNull { it.component.className == tile.className } ?: list.first() }
                    ?: return null
                ResolvedTile(tile, app.label, app, null, setOf(pkg), Target.LaunchComponent(app.component))
            }

            TileKind.CONTACT -> {
                val number = tile.phone ?: return null
                ResolvedTile(tile, tile.label ?: number, null, R.drawable.ic_person, emptySet(), Target.Call(number))
            }
        }
    }

    private fun canHandle(intent: Intent) = intent.resolveActivity(pm) != null

    /** Pacchetto dell'app predefinita per un intent; se non c'è una predefinita, la prima disponibile. */
    private fun resolvePackage(intent: Intent): String? {
        val def = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        if (def != null && def != "android") return def
        return pm.queryIntentActivities(intent, 0).firstOrNull()?.activityInfo?.packageName
    }

    // ---------- Azioni ----------

    fun launch(target: Target): Boolean = when (target) {
        is Target.LaunchIntent -> start(target.intent)
        is Target.LaunchComponent -> runCatching { apps.launch(target.component) }
            .onFailure { toastFailure() }.isSuccess
        is Target.Call -> call(target.number)
        Target.Search, Target.AllApps -> true
    }

    fun call(number: String): Boolean {
        val uri = Uri.fromParts("tel", number, null)
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        return start(Intent(if (granted) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri))
    }

    fun searchWeb(query: String): Boolean {
        val webSearch = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)
        if (webSearch.resolveActivity(pm) != null) return start(webSearch)
        return start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))))
    }

    fun start(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        toastFailure(); false
    } catch (_: SecurityException) {
        toastFailure(); false
    }

    private fun toastFailure() {
        Toast.makeText(context, R.string.open_failed, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
        const val GOOGLE_PHOTOS = "com.google.android.apps.photos"
    }
}
