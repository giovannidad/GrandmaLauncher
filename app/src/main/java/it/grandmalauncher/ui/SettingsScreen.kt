// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher.ui

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.grandmalauncher.NotificationDotService
import it.grandmalauncher.R
import it.grandmalauncher.ResolvedTile
import it.grandmalauncher.data.LauncherSettings
import it.grandmalauncher.data.Place
import it.grandmalauncher.update.UpdateState
import it.grandmalauncher.update.Updater
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.grandmalauncher.data.TextSize
import it.grandmalauncher.data.ThemeMode
import it.grandmalauncher.data.Tile
import it.grandmalauncher.data.TileKind

private enum class PickFor { TILE, SOS }

@Composable
fun SettingsScreen(
    settings: LauncherSettings,
    resolved: Map<String, ResolvedTile>,
    resumeTick: Int,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onAddApp: () -> Unit,
    onFindPlace: suspend (String) -> Place?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val c = LocalLauncherColors.current
    var pickFor by rememberSaveable { mutableStateOf(PickFor.TILE) }

    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun askCallPermission() {
        if (!context.hasPermission(Manifest.permission.CALL_PHONE)) callPermission.launch(Manifest.permission.CALL_PHONE)
    }

    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode != Activity.RESULT_OK || uri == null) return@rememberLauncherForActivityResult
        val picked = readPickedContact(context, uri)
        if (picked == null) {
            Toast.makeText(context, R.string.contact_no_number, Toast.LENGTH_LONG).show()
            return@rememberLauncherForActivityResult
        }
        when (pickFor) {
            PickFor.TILE -> onUpdate { s -> s.copy(tiles = s.tiles + Tile.contact(picked.name, picked.number, picked.photoUri)) }
            PickFor.SOS -> onUpdate { s ->
                s.copy(sosNumber = picked.number, sosName = picked.name, tiles = s.tiles.setEnabled(TileKind.SOS.name, true))
            }
        }
        Toast.makeText(context, R.string.added, Toast.LENGTH_SHORT).show()
        askCallPermission()
    }
    fun pickContact(target: PickFor) {
        pickFor = target
        runCatching {
            contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
        }
    }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    LazyColumn(Modifier.fillMaxSize().imePadding()) {
        item { ScreenTopBar(stringResource(R.string.settings), onBack) }

        // ---------- Pulsanti ----------
        item {
            SectionTitle(stringResource(R.string.settings_buttons))
            Hint(stringResource(R.string.settings_buttons_desc))
        }
        itemsIndexed(settings.tiles, key = { _, t -> t.id }) { index, tile ->
            TileEditorRow(
                tile = tile,
                resolved = resolved[tile.id],
                isFirst = index == 0,
                isLast = index == settings.tiles.lastIndex,
                onToggle = { on ->
                    if (on && tile.kind == TileKind.SOS && settings.sosNumber.isBlank()) {
                        Toast.makeText(context, R.string.sos_needs_number, Toast.LENGTH_LONG).show()
                    } else {
                        onUpdate { s -> s.copy(tiles = s.tiles.setEnabled(tile.id, on)) }
                    }
                },
                onMove = { delta -> onUpdate { s -> s.copy(tiles = s.tiles.move(index, index + delta)) } },
                onRemove = if (tile.kind.isDefault) null else {
                    { onUpdate { s -> s.copy(tiles = s.tiles.filterNot { it.id == tile.id }) } }
                },
            )
        }
        item {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton(stringResource(R.string.add_app), Modifier.weight(1f), onAddApp)
                ActionButton(stringResource(R.string.add_contact), Modifier.weight(1f)) { pickContact(PickFor.TILE) }
            }
        }

        // ---------- SOS ----------
        item {
            SectionTitle(stringResource(R.string.settings_sos))
            SosEditor(
                settings = settings,
                onSave = { number ->
                    onUpdate { s ->
                        s.copy(
                            sosNumber = number, sosName = "",
                            tiles = s.tiles.setEnabled(TileKind.SOS.name, number.isNotBlank()),
                        )
                    }
                    if (number.isNotBlank()) askCallPermission()
                },
                onPickContact = { pickContact(PickFor.SOS) },
            )
        }

        // ---------- Meteo ----------
        item {
            SectionTitle(stringResource(R.string.weather_section))
            SwitchRow(stringResource(R.string.weather_show), settings.weatherEnabled) { v ->
                onUpdate { it.copy(weatherEnabled = v) }
            }
            if (settings.weatherEnabled) WeatherEditor(settings, resumeTick, onUpdate, onFindPlace)
        }

        // ---------- Aspetto ----------
        item {
            SectionTitle(stringResource(R.string.settings_appearance))
            Hint(stringResource(R.string.theme))
            ChoiceRow(
                options = listOf(
                    ThemeMode.LIGHT to stringResource(R.string.theme_light),
                    ThemeMode.DARK to stringResource(R.string.theme_dark),
                    ThemeMode.CONTRAST to stringResource(R.string.theme_contrast),
                ),
                selected = settings.theme,
                onSelect = { mode -> onUpdate { it.copy(theme = mode) } },
                preview = { mode -> ThemeSwatch(colorsFor(mode)) },
            )
            Spacer(Modifier.height(8.dp))
            Hint(stringResource(R.string.text_size))
            ChoiceRow(
                options = listOf(
                    TextSize.NORMAL to stringResource(R.string.text_normal),
                    TextSize.LARGE to stringResource(R.string.text_large),
                    TextSize.XLARGE to stringResource(R.string.text_xlarge),
                ),
                selected = settings.textSize,
                onSelect = { size -> onUpdate { it.copy(textSize = size) } },
                preview = { size -> Text("Aa", fontSize = (24 * size.scale).sp, fontWeight = FontWeight.Bold, color = c.onSurface) },
            )
        }

        // ---------- Comportamento ----------
        item {
            SectionTitle(stringResource(R.string.settings_behavior))
            SwitchRow(stringResource(R.string.vibration), settings.vibration) { v -> onUpdate { it.copy(vibration = v) } }
            SwitchRow(stringResource(R.string.confirm_before_open), settings.confirmBeforeOpen) { v ->
                onUpdate { it.copy(confirmBeforeOpen = v) }
            }
        }

        // ---------- Aggiornamenti ----------
        item { UpdatesSection(settings, resumeTick, onUpdate) }

        // ---------- Sistema ----------
        item {
            // resumeTick forza il ricalcolo degli stati quando si torna dalle impostazioni di Android.
            val notifOn = remember(resumeTick) { NotificationDotService.isAccessGranted(context) }
            val callOn = remember(resumeTick) { context.hasPermission(Manifest.permission.CALL_PHONE) }
            val isHome = remember(resumeTick) { isDefaultHome(context) }

            SectionTitle(stringResource(R.string.settings_system))
            LinkRow(
                stringResource(R.string.notif_access),
                stringResource(if (notifOn) R.string.notif_access_on else R.string.notif_access_off),
                ok = notifOn,
            ) { openNotificationAccess(context) }
            LinkRow(
                stringResource(R.string.default_launcher),
                stringResource(R.string.default_launcher_desc),
                ok = isHome,
            ) {
                val intent = requestHomeRoleIntent(context)
                if (intent != null) roleLauncher.launch(intent) else openSettings(context, Settings.ACTION_HOME_SETTINGS)
            }
            LinkRow(
                stringResource(R.string.call_permission),
                stringResource(if (callOn) R.string.granted else R.string.call_permission_desc),
                ok = callOn,
            ) { if (!callOn) callPermission.launch(Manifest.permission.CALL_PHONE) else openAppDetails(context) }
            LinkRow(stringResource(R.string.system_font), stringResource(R.string.system_font_desc)) {
                openSettings(context, Settings.ACTION_DISPLAY_SETTINGS)
            }
            LinkRow(stringResource(R.string.language), stringResource(R.string.language_desc)) { openLanguage(context) }
            Spacer(Modifier.height(32.dp))
        }
    }
}

// ---------- Righe e controlli ----------

@Composable
private fun Hint(text: String) {
    val c = LocalLauncherColors.current
    Text(text, color = c.secondaryText, fontSize = ts(19f), modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
}

@Composable
private fun SettingsCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val c = LocalLauncherColors.current
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .clip(shape)
            .background(c.surface)
            .border(c.borderWidth, c.border, shape)
            .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) { content() }
}

@Composable
private fun TileEditorRow(
    tile: Tile,
    resolved: ResolvedTile?,
    isFirst: Boolean,
    isLast: Boolean,
    onToggle: (Boolean) -> Unit,
    onMove: (Int) -> Unit,
    onRemove: (() -> Unit)?,
) {
    val c = LocalLauncherColors.current
    val label = resolved?.label ?: defaultLabel(tile)
    val missing = resolved == null && tile.kind != TileKind.SOS
    SettingsCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TileIcon(resolved?.app, resolved?.iconRes ?: iconFor(tile.kind), size = 44.dp, photoUri = tile.photoUri)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(label, color = c.onSurface, fontSize = ts(21f), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (missing) Text(stringResource(R.string.not_available), color = c.secondaryText, fontSize = ts(16f))
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SmallIconButton(R.drawable.ic_up, stringResource(R.string.move_up), enabled = !isFirst) { onMove(-1) }
                SmallIconButton(R.drawable.ic_down, stringResource(R.string.move_down), enabled = !isLast) { onMove(1) }
                if (onRemove != null) SmallIconButton(R.drawable.ic_delete, stringResource(R.string.remove), tint = c.danger, onClick = onRemove)
                Spacer(Modifier.weight(1f))
                BigSwitch(tile.enabled, onToggle)
            }
        }
    }
}

@Composable
private fun SmallIconButton(
    icon: Int,
    description: String,
    enabled: Boolean = true,
    tint: androidx.compose.ui.graphics.Color = LocalLauncherColors.current.onSurface,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(56.dp)) {
        Icon(
            painterResource(icon), description,
            tint = if (enabled) tint else tint.copy(alpha = 0.25f),
            modifier = Modifier.size(34.dp),
        )
    }
}

@Composable
private fun BigSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalLauncherColors.current
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        modifier = Modifier.scale(1.25f).padding(horizontal = 8.dp),
        colors = SwitchDefaults.colors(
            checkedTrackColor = c.accent, checkedThumbColor = c.onAccent,
            uncheckedTrackColor = c.background, uncheckedThumbColor = c.secondaryText, uncheckedBorderColor = c.border,
        ),
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalLauncherColors.current
    SettingsCard(onClick = { onChange(!checked) }) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 52.dp)) {
            Text(label, color = c.onSurface, fontSize = ts(21f), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            BigSwitch(checked, onChange)
        }
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, ok: Boolean? = null, onClick: () -> Unit) {
    val c = LocalLauncherColors.current
    SettingsCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 52.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, color = c.onSurface, fontSize = ts(21f), fontWeight = FontWeight.Bold)
                Text(subtitle, color = if (ok == false) c.danger else c.secondaryText, fontSize = ts(17f))
            }
            if (ok != null) {
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).background(if (ok) c.dot else c.danger))
            }
        }
    }
}

@Composable
private fun ActionButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalLauncherColors.current
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.heightIn(min = 68.dp),
    ) { Text("+ $text", fontSize = ts(19f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
}

@Composable
private fun <T> ChoiceRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    preview: @Composable (T) -> Unit,
) {
    val c = LocalLauncherColors.current
    Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { (value, label) ->
            val isSel = value == selected
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(c.surface)
                    .border(if (isSel) 4.dp else c.borderWidth, if (isSel) c.accent else c.border, shape)
                    .clickable(role = Role.RadioButton) { onSelect(value) }
                    .padding(vertical = 12.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) { preview(value) }
                // Dimensione fissa: con testo enorme "Alto contrasto" verrebbe spezzato a metà parola.
                Text(
                    label, color = c.onSurface, fontSize = 17.sp, textAlign = TextAlign.Center,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun ThemeSwatch(colors: LauncherColors) {
    Box(
        Modifier
            .size(width = 64.dp, height = 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.background)
            .border(2.dp, colors.border, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text("Aa", color = colors.onSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SosEditor(settings: LauncherSettings, onSave: (String) -> Unit, onPickContact: () -> Unit) {
    val c = LocalLauncherColors.current
    var number by rememberSaveable(settings.sosNumber) { mutableStateOf(settings.sosNumber) }
    SettingsCard {
        Column {
            val current = when {
                settings.sosNumber.isBlank() -> stringResource(R.string.sos_not_set)
                settings.sosName.isNotBlank() -> "${settings.sosName} · ${settings.sosNumber}"
                else -> settings.sosNumber
            }
            Text(current, color = c.onSurface, fontSize = ts(21f), fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            BigTextField(
                value = number,
                onValueChange = { v -> number = v.filter { it.isDigit() || it in "+ " } },
                placeholder = stringResource(R.string.sos_number_hint),
                autoFocus = false,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                onSubmit = { onSave(number.trim()) },
            )
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onSave(number.trim()) },
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                    modifier = Modifier.weight(1f).heightIn(min = 60.dp),
                ) { Text(stringResource(R.string.save), fontSize = ts(19f), fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = onPickContact,
                    modifier = Modifier.weight(1f).heightIn(min = 60.dp),
                ) { Text(stringResource(R.string.sos_pick_contact), fontSize = ts(17f), color = c.onSurface, textAlign = TextAlign.Center) }
            }
        }
    }
}

// ---------- Funzioni di supporto ----------

@Composable
private fun defaultLabel(tile: Tile): String = when (tile.kind) {
    TileKind.PHONE -> stringResource(R.string.tile_phone)
    TileKind.WHATSAPP -> stringResource(R.string.tile_whatsapp)
    TileKind.SEARCH -> stringResource(R.string.tile_search)
    TileKind.MESSAGES -> stringResource(R.string.tile_messages)
    TileKind.INTERNET -> stringResource(R.string.tile_internet)
    TileKind.PHOTOS -> stringResource(R.string.tile_photos)
    TileKind.CAMERA -> stringResource(R.string.tile_camera)
    TileKind.ALL_APPS -> stringResource(R.string.tile_all_apps)
    TileKind.SOS -> stringResource(R.string.tile_sos)
    TileKind.APP -> tile.packageName ?: "?"
    TileKind.CONTACT -> tile.label ?: tile.phone ?: "?"
}

private fun iconFor(kind: TileKind): Int = when (kind) {
    TileKind.PHONE -> R.drawable.ic_phone
    TileKind.SEARCH -> R.drawable.ic_search
    TileKind.INTERNET -> R.drawable.ic_web
    TileKind.ALL_APPS -> R.drawable.ic_apps
    TileKind.SOS -> R.drawable.ic_sos
    TileKind.CONTACT -> R.drawable.ic_person
    else -> R.drawable.ic_apps
}

private fun List<Tile>.setEnabled(id: String, enabled: Boolean) = map { if (it.id == id) it.copy(enabled = enabled) else it }

private fun List<Tile>.move(from: Int, to: Int): List<Tile> {
    if (to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

private data class PickedContact(val name: String, val number: String, val photoUri: String?)

private fun readPickedContact(context: Context, uri: Uri): PickedContact? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.PHOTO_THUMBNAIL_URI), null, null, null)?.use { cur ->
            if (!cur.moveToFirst()) return@use null
            val number = cur.getString(1)?.takeIf { it.isNotBlank() } ?: return@use null
            PickedContact(cur.getString(0) ?: number, number, cur.getString(2))
        }
    }.getOrNull()
}

private fun openSettings(context: Context, action: String) {
    runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

private fun openNotificationAccess(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, NotificationDotService.component(context).flattenToString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(detail) }.isSuccess) return
    }
    openSettings(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
}

private fun openAppDetails(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun openLanguage(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
    openSettings(context, Settings.ACTION_LOCALE_SETTINGS)
}

private fun isDefaultHome(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        return context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
    }
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    return context.packageManager.resolveActivity(home, 0)?.activityInfo?.packageName == context.packageName
}

private fun requestHomeRoleIntent(context: Context): Intent? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val rm = context.getSystemService(RoleManager::class.java) ?: return null
    if (!rm.isRoleAvailable(RoleManager.ROLE_HOME) || rm.isRoleHeld(RoleManager.ROLE_HOME)) return null
    return rm.createRequestRoleIntent(RoleManager.ROLE_HOME)
}

@Composable
private fun WeatherEditor(
    settings: LauncherSettings,
    resumeTick: Int,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onFindPlace: suspend (String) -> Place?,
) {
    val context = LocalContext.current
    val c = LocalLauncherColors.current
    val scope = rememberCoroutineScope()
    var granted by remember(resumeTick) { mutableStateOf(context.hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)) }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (ok) onUpdate { it.copy(weatherCity = "", weatherLat = null, weatherLon = null) }
    }
    val usingCity = settings.weatherCity.isNotBlank()

    LinkRow(
        stringResource(R.string.weather_location_current),
        stringResource(if (granted) R.string.weather_location_on else R.string.weather_location_off),
        ok = !usingCity && granted,
    ) {
        if (granted) onUpdate { it.copy(weatherCity = "", weatherLat = null, weatherLon = null) }
        else locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    var city by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    val notFound = stringResource(R.string.weather_city_not_found)
    fun search() {
        val q = city.trim()
        if (q.isEmpty() || searching) return
        searching = true
        scope.launch {
            val place = onFindPlace(q)
            searching = false
            if (place == null) {
                Toast.makeText(context, notFound, Toast.LENGTH_LONG).show()
            } else {
                city = ""
                onUpdate { it.copy(weatherCity = place.name, weatherLat = place.lat, weatherLon = place.lon) }
            }
        }
    }
    SettingsCard {
        Column {
            if (usingCity) {
                Text(
                    stringResource(R.string.weather_using_city, settings.weatherCity),
                    color = c.onSurface, fontSize = ts(21f), fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
            }
            BigTextField(
                value = city,
                onValueChange = { city = it },
                placeholder = stringResource(R.string.weather_city_hint),
                autoFocus = false,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onSubmit = ::search,
            )
            Button(
                onClick = ::search,
                enabled = !searching,
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                modifier = Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(min = 60.dp),
            ) { Text(stringResource(R.string.weather_city_search), fontSize = ts(19f), fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun UpdatesSection(
    settings: LauncherSettings,
    resumeTick: Int,
    onUpdate: ((LauncherSettings) -> LauncherSettings) -> Unit,
) {
    val context = LocalContext.current
    val c = LocalLauncherColors.current
    val state by Updater.state.collectAsStateWithLifecycle()
    val version = remember { Updater.currentVersion(context) }
    val canInstall = remember(resumeTick) { context.packageManager.canRequestPackageInstalls() }

    SectionTitle(stringResource(R.string.settings_updates))
    SettingsCard {
        Text(stringResource(R.string.version_label, version), color = c.onSurface, fontSize = ts(22f), fontWeight = FontWeight.Bold)
    }
    SwitchRow(stringResource(R.string.auto_update), settings.autoUpdate) { v -> onUpdate { it.copy(autoUpdate = v) } }
    LinkRow(
        stringResource(R.string.update_install_permission),
        stringResource(if (canInstall) R.string.granted else R.string.update_install_permission_desc),
        ok = canInstall,
    ) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
    val status = when (val s = state) {
        UpdateState.Checking -> stringResource(R.string.update_checking)
        UpdateState.UpToDate -> stringResource(R.string.update_none)
        is UpdateState.Ready -> stringResource(R.string.update_ready, s.version)
        UpdateState.Installing -> stringResource(R.string.update_installing)
        UpdateState.Error -> stringResource(R.string.update_error)
        UpdateState.Idle -> null
    }
    if (status != null) {
        val ready = state is UpdateState.Ready
        SettingsCard(onClick = if (ready) ({ Updater.install(context) }) else null) {
            Text(
                status, color = if (state == UpdateState.Error) c.danger else c.onSurface,
                fontSize = ts(20f), fontWeight = if (ready) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
    Button(
        onClick = { Updater.checkNow(context, autoInstall = true) },
        enabled = state != UpdateState.Checking && state != UpdateState.Installing,
        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().heightIn(min = 64.dp),
    ) { Text(stringResource(R.string.check_now), fontSize = ts(20f), fontWeight = FontWeight.Bold) }
}
