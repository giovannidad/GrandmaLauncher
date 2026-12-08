// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.grandmalauncher.data.AppInfo
import it.grandmalauncher.data.AppsRepository
import it.grandmalauncher.data.SettingsRepository
import it.grandmalauncher.data.ThemeMode
import it.grandmalauncher.data.Tile
import it.grandmalauncher.data.WeatherRepository
import it.grandmalauncher.update.UpdateState
import it.grandmalauncher.update.Updater
import it.grandmalauncher.ui.AppListScreen
import it.grandmalauncher.ui.ConfirmDialog
import it.grandmalauncher.ui.GrandmaTheme
import it.grandmalauncher.ui.HomeScreen
import it.grandmalauncher.ui.LocalIconCache
import it.grandmalauncher.ui.LocalLauncherColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import it.grandmalauncher.ui.SearchScreen
import it.grandmalauncher.ui.SettingsScreen

private enum class Screen { HOME, ALL_APPS, SEARCH, SETTINGS, PICK_APP }

/** Richiesta di conferma in attesa ("Vuoi aprire WhatsApp?"). */
private data class PendingConfirm(val message: String, val danger: Boolean, val action: () -> Unit)

class MainActivity : ComponentActivity() {

    private lateinit var settingsRepo: SettingsRepository
    private lateinit var appsRepo: AppsRepository
    private lateinit var launcher: Launcher
    private lateinit var weatherRepo: WeatherRepository

    private var screen by mutableStateOf(Screen.HOME)
    private var pending by mutableStateOf<PendingConfirm?>(null)
    private var resumeTick by mutableIntStateOf(0)
    private var dismissedUpdate by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsRepo = SettingsRepository(applicationContext)
        appsRepo = AppsRepository(applicationContext)
        launcher = Launcher(this, appsRepo)
        weatherRepo = WeatherRepository(applicationContext)
        Updater.schedule(applicationContext)
        Updater.restorePending(applicationContext)

        setContent {
            val settings by settingsRepo.state.collectAsStateWithLifecycle()
            val loadedApps by appsRepo.apps.collectAsStateWithLifecycle()
            val apps = loadedApps.orEmpty()
            val notified by NotificationDotService.packagesWithNotifications.collectAsStateWithLifecycle()
            val weather by weatherRepo.weather.collectAsStateWithLifecycle()
            val update by Updater.state.collectAsStateWithLifecycle()

            // Aggiorna il meteo al ritorno sulla Home (al massimo ogni 30 minuti, vedi WeatherRepository)
            // e subito quando cambia la località scelta.
            LaunchedEffect(resumeTick) { weatherRepo.refresh(settings) }
            LaunchedEffect(settings.weatherEnabled, settings.weatherCity, settings.weatherLat) {
                weatherRepo.refresh(settings, force = true)
            }

            LaunchedEffect(settings.theme) {
                val dark = settings.theme != ThemeMode.LIGHT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                )
            }

            // Ricalcola i pulsanti quando cambiano impostazioni, app installate o si torna al launcher
            // (l'utente potrebbe aver cambiato l'app predefinita per telefono, SMS, browser...).
            // La risoluzione interroga il PackageManager: gira in background e, finché non finisce,
            // resta visibile il risultato precedente (nessuno sfarfallio). Se il risultato è identico
            // al precedente lo stato non cambia e la Home non viene ridisegnata.
            val tick = resumeTick
            val resolved by produceState<List<ResolvedTile>?>(null, settings, loadedApps, tick) {
                val installed = loadedApps ?: return@produceState // attende il primo caricamento delle app
                val next = withContext(Dispatchers.IO) { launcher.resolveAll(settings, installed) }
                if (next != value) value = next
            }
            val homeTiles = remember(resolved) { resolved.orEmpty().filter { it.tile.enabled } }
            val allResolved = remember(resolved) { resolved.orEmpty().associateBy { it.tile.id } }

            CompositionLocalProvider(LocalIconCache provides appsRepo.icons) {
            GrandmaTheme(settings.theme, settings.textSize.scale) {
                val c = LocalLauncherColors.current
                Box(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
                    BackHandler { if (screen == Screen.PICK_APP) screen = Screen.SETTINGS else screen = Screen.HOME }

                    val openApp: (AppInfo) -> Unit = { app ->
                        confirmIfNeeded(getString(R.string.confirm_open, app.label), settings.confirmBeforeOpen) {
                            launcher.launch(Target.LaunchComponent(app.component))
                        }
                    }

                    when (screen) {
                        Screen.HOME -> HomeScreen(
                            tiles = homeTiles,
                            notificationPackages = notified,
                            weather = weather.takeIf { settings.weatherEnabled },
                            onTileClick = { onTileClick(it, settings.confirmBeforeOpen) },
                            onOpenSettings = { haptic(); screen = Screen.SETTINGS },
                        )

                        Screen.ALL_APPS -> AppListScreen(
                            title = stringResource(R.string.tile_all_apps),
                            apps = apps,
                            notificationPackages = notified,
                            onBack = { screen = Screen.HOME },
                            onAppClick = { haptic(); openApp(it) },
                        )

                        Screen.SEARCH -> SearchScreen(
                            apps = apps,
                            notificationPackages = notified,
                            onBack = { screen = Screen.HOME },
                            onSearchWeb = { haptic(); launcher.searchWeb(it) },
                            onAppClick = { haptic(); openApp(it) },
                            onCallContact = { contact ->
                                haptic()
                                pending = PendingConfirm(getString(R.string.confirm_call, contact.name), false) {
                                    launcher.call(contact.number)
                                }
                            },
                            onOpenContact = { contact ->
                                haptic()
                                val uri = ContactsContract.Contacts.getLookupUri(contact.id, contact.lookupKey)
                                launcher.start(Intent(Intent.ACTION_VIEW, uri))
                            },
                        )

                        Screen.SETTINGS -> SettingsScreen(
                            settings = settings,
                            resolved = allResolved,
                            resumeTick = tick,
                            onUpdate = settingsRepo::update,
                            onAddApp = { screen = Screen.PICK_APP },
                            onFindPlace = weatherRepo::findPlace,
                            onBack = { screen = Screen.HOME },
                        )

                        Screen.PICK_APP -> AppListScreen(
                            title = stringResource(R.string.choose_app),
                            apps = apps,
                            notificationPackages = emptySet(),
                            onBack = { screen = Screen.SETTINGS },
                            onAppClick = { app ->
                                val tile = Tile.app(app.packageName, app.component.className)
                                settingsRepo.update { s ->
                                    if (s.tiles.any { it.id == tile.id }) {
                                        s.copy(tiles = s.tiles.map { if (it.id == tile.id) it.copy(enabled = true) else it })
                                    } else {
                                        s.copy(tiles = s.tiles + tile)
                                    }
                                }
                                screen = Screen.SETTINGS
                            },
                        )
                    }

                    // Aggiornamento pronto che Android non ha potuto installare da solo:
                    // lo propone una volta per sessione, solo sulla Home.
                    val ready = update as? UpdateState.Ready
                    if (ready != null && screen == Screen.HOME && pending == null && dismissedUpdate != ready.version) {
                        ConfirmDialog(
                            message = stringResource(R.string.update_prompt, ready.version),
                            onConfirm = { dismissedUpdate = ready.version; Updater.install(applicationContext) },
                            onDismiss = { dismissedUpdate = ready.version },
                        )
                    }

                    pending?.let { p ->
                        ConfirmDialog(
                            message = p.message,
                            danger = p.danger,
                            onConfirm = { pending = null; haptic(); p.action() },
                            onDismiss = { pending = null },
                        )
                    }
                }
            }
            }
        }
    }

    private fun onTileClick(t: ResolvedTile, confirmSetting: Boolean) {
        haptic()
        when (val target = t.target) {
            Target.Search -> screen = Screen.SEARCH
            Target.AllApps -> screen = Screen.ALL_APPS
            is Target.Call -> {
                val message = if (t.alwaysConfirm) getString(R.string.sos_confirm, target.number)
                else getString(R.string.confirm_call, t.label)
                // Le chiamate chiedono sempre conferma: un tocco accidentale non deve far partire una telefonata.
                pending = PendingConfirm(message, danger = t.alwaysConfirm) { launcher.launch(target) }
            }
            else -> confirmIfNeeded(getString(R.string.confirm_open, t.label), confirmSetting) { launcher.launch(target) }
        }
    }

    private fun confirmIfNeeded(message: String, confirm: Boolean, action: () -> Unit) {
        if (confirm) pending = PendingConfirm(message, false, action) else action()
    }

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            getSystemService(Vibrator::class.java)
        }
    }
    private val tapEffect by lazy { VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE) }

    private fun haptic() {
        if (!settingsRepo.state.value.vibration) return
        runCatching { vibrator?.vibrate(tapEffect) }
    }

    /** Il tasto Home riporta sempre alla schermata principale. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.action == Intent.ACTION_MAIN) {
            pending = null
            screen = Screen.HOME
        }
    }

    override fun onStart() {
        super.onStart()
        Updater.inForeground = true
    }

    override fun onStop() {
        Updater.inForeground = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onDestroy() {
        appsRepo.close()
        weatherRepo.close()
        super.onDestroy()
    }
}
