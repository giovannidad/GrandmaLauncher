// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.clickable
import androidx.annotation.DrawableRes
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import it.grandmalauncher.R
import it.grandmalauncher.ResolvedTile
import it.grandmalauncher.data.AppInfo
import it.grandmalauncher.data.TileKind
import it.grandmalauncher.data.Weather
import androidx.lifecycle.compose.LifecycleStartEffect
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@Composable
fun HomeScreen(
    tiles: List<ResolvedTile>,
    notificationPackages: Set<String>,
    weather: Weather?,
    onTileClick: (ResolvedTile) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val c = LocalLauncherColors.current
    val settingsLabel = stringResource(R.string.settings)
    // Il pulsante Impostazioni è sempre l'ultimo; se il totale è dispari, l'ultimo occupa tutta la riga.
    val total = tiles.size + 1
    val lastIsWide = total % 2 == 1
    Column(Modifier.fillMaxSize()) {
        Header(weather)
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().background(c.background),
        ) {
            items(tiles, key = { it.tile.id }) { t ->
                HomeTile(
                    label = t.label,
                    app = t.app,
                    iconRes = t.iconRes,
                    photoUri = t.tile.photoUri,
                    isSos = t.tile.kind == TileKind.SOS,
                    hasNotifications = t.notificationPackages.any { it in notificationPackages },
                    onClick = { onTileClick(t) },
                )
            }
            item(key = "settings", span = { GridItemSpan(if (lastIsWide) 2 else 1) }) {
                HomeTile(
                    label = settingsLabel,
                    app = null,
                    iconRes = R.drawable.ic_settings,
                    photoUri = null,
                    isSos = false,
                    hasNotifications = false,
                    onClick = onOpenSettings,
                    circleColor = c.secondaryText,
                    glyphColor = c.surface,
                )
            }
        }
    }
}

@Composable
private fun Header(weather: Weather?) {
    val c = LocalLauncherColors.current
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val now = rememberNow()
    val battery = rememberBattery()

    val dateFormat = remember(locale) { DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", locale) }
    val dateText = remember(now.toLocalDate(), dateFormat) {
        dateFormat.format(now).replaceFirstChar { it.titlecase(locale) }
    }
    val timeText = remember(now) { TIME_FORMAT.format(now) }

    // Riduce tutta l'intestazione sugli schermi stretti o bassi rispetto al riferimento (392 x 780 dp).
    // In più ogni testo si adatta allo spazio rimasto: nulla va mai a capo.
    val k = minOf(configuration.screenWidthDp / 392f, configuration.screenHeightDp / 780f).coerceIn(0.6f, 1f)
    val maxWeatherWidth = (configuration.screenWidthDp * 0.46f).dp

    Column(
        Modifier
            .fillMaxWidth()
            .background(c.surface)
            .padding(horizontal = (20 * k).dp, vertical = (12 * k).dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OneLineText(
                timeText, color = c.onSurface, maxSize = tsCapped(68f * k), fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (weather != null) {
                Spacer(Modifier.width((8 * k).dp))
                WeatherBox(weather, k, Modifier.widthIn(max = maxWeatherWidth))
            }
        }
        OneLineText(
            dateText, color = c.onSurface, maxSize = tsCapped(26f * k), fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height((6 * k).dp))
        BatteryRow(battery, k)
    }
    Box(Modifier.fillMaxWidth().height(c.borderWidth).background(c.border))
}

/** Testo su una sola riga: parte da [maxSize] e si rimpicciolisce finché sta nello spazio disponibile. */
@Composable
private fun OneLineText(
    text: String,
    color: Color,
    maxSize: TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text,
        modifier = modifier,
        style = TextStyle(color = color, fontWeight = fontWeight, lineHeight = 1.15.em),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = maxSize, stepSize = 0.5.sp),
    )
}

/** Icona del tempo, temperatura attuale e, sotto, minima e massima della giornata. */
@Composable
private fun WeatherBox(w: Weather, k: Float, modifier: Modifier = Modifier) {
    val c = LocalLauncherColors.current
    val a11y = stringResource(R.string.weather_a11y, w.current, w.min, w.max)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = a11y },
    ) {
        Image(painterResource(w.iconRes), null, modifier = Modifier.size((60 * k).dp))
        Spacer(Modifier.width((6 * k).dp))
        // IntrinsicSize.Max: la colonna è larga quanto la riga più lunga (minima e massima).
        Column(Modifier.width(IntrinsicSize.Max), horizontalAlignment = Alignment.End) {
            Text(
                "${w.current}°", color = c.onSurface, fontSize = tsCapped(40f * k), fontWeight = FontWeight.Bold,
                lineHeight = tsCapped(44f * k), maxLines = 1, softWrap = false,
            )
            Text(
                "↓${w.min}° ↑${w.max}°", color = c.secondaryText, fontSize = tsCapped(19f * k),
                fontWeight = FontWeight.SemiBold, lineHeight = tsCapped(23f * k), maxLines = 1, softWrap = false,
            )
        }
    }
}

@Composable
private fun BatteryRow(b: BatteryState, k: Float) {
    val c = LocalLauncherColors.current
    val low = b.percent in 0..20 && !b.charging
    val color = if (low) c.danger else c.onSurface
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BatteryIcon(b.percent, color, if (low) c.danger else c.dot)
        Spacer(Modifier.width((10 * k).dp))
        Text(
            if (b.percent >= 0) "${b.percent}%" else "—",
            color = color, fontSize = tsCapped(26f * k), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
        )
        if (b.charging) {
            Spacer(Modifier.width((8 * k).dp))
            Image(
                painterResource(R.drawable.ic_bolt), null,
                colorFilter = ColorFilter.tint(c.dot), modifier = Modifier.size((30 * k).dp),
            )
            OneLineText(
                stringResource(R.string.battery_charging), color = c.onSurface, maxSize = tsCapped(22f * k),
                fontWeight = FontWeight.Normal, modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Batteria orizzontale disegnata a mano, con riempimento proporzionale alla carica. */
@Composable
private fun BatteryIcon(percent: Int, outline: Color, fill: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 52.dp, height = 28.dp)
                .border(3.dp, outline, RoundedCornerShape(6.dp))
                .padding(5.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction = (percent.coerceIn(0, 100) / 100f).coerceAtLeast(0.06f))
                    .fillMaxSize()
                    .clip(RoundedCornerShape(2.dp))
                    .background(fill),
            )
        }
        Box(Modifier.size(width = 4.dp, height = 12.dp).background(outline))
    }
}

@Composable
private fun HomeTile(
    label: String,
    app: AppInfo?,
    @DrawableRes iconRes: Int?,
    photoUri: String?,
    isSos: Boolean,
    hasNotifications: Boolean,
    onClick: () -> Unit,
    circleColor: Color = if (isSos) LocalLauncherColors.current.onDanger else LocalLauncherColors.current.accent,
    glyphColor: Color = if (isSos) LocalLauncherColors.current.danger else LocalLauncherColors.current.onAccent,
) {
    val c = LocalLauncherColors.current
    val bg = if (isSos) c.danger else c.surface
    val fg = if (isSos) c.onDanger else c.onSurface
    val notifText = stringResource(R.string.notifications_badge)
    val shape = RoundedCornerShape(24.dp)

    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 170.dp)
            .clip(shape)
            .background(bg)
            .border(c.borderWidth, if (isSos) c.danger else c.border, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = if (hasNotifications) "$label, $notifText" else label
            },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 16.dp).align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            TileIcon(
                app = app,
                iconRes = iconRes,
                photoUri = photoUri,
                size = 80.dp,
                circleColor = circleColor,
                glyphColor = glyphColor,
            )
            Spacer(Modifier.height(12.dp))
            // Una parola sola resta su una riga e si rimpicciolisce se non ci sta ("Fotocamera"),
            // invece di essere spezzata a metà.
            val singleWord = !label.trim().contains(' ')
            val maxSize = ts(23f)
            BasicText(
                label,
                style = TextStyle(color = fg, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 1.2.em),
                maxLines = if (singleWord) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = maxSize, stepSize = 1.sp),
            )
        }
        if (hasNotifications) {
            NotificationDot(size = 30.dp, modifier = Modifier.align(Alignment.TopEnd).padding(10.dp))
        }
    }
}

// ---------- Ora e batteria ----------
// I ricevitori sono attivi solo mentre il launcher è visibile (onStart → onStop):
// quando la nonna usa un'altra app non si spreca CPU né batteria per ridisegnare la Home.

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun currentMinute(): LocalDateTime = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)

@Composable
private fun rememberNow(): LocalDateTime {
    val context = LocalContext.current
    // Troncato al minuto: lo stato cambia (e la UI si ridisegna) al massimo una volta al minuto.
    var now by remember { mutableStateOf(currentMinute()) }
    LifecycleStartEffect(Unit) {
        now = currentMinute()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) { now = currentMinute() }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onStopOrDispose { context.unregisterReceiver(receiver) }
    }
    return now
}

private data class BatteryState(val percent: Int, val charging: Boolean)

@Composable
private fun rememberBattery(): BatteryState {
    val context = LocalContext.current
    // data class + mutableStateOf: se percentuale e stato non cambiano, nessun ridisegno.
    var state by remember { mutableStateOf(BatteryState(-1, false)) }
    LifecycleStartEffect(Unit) {
        fun parse(intent: Intent?) {
            intent ?: return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            state = BatteryState(
                percent = if (level >= 0 && scale > 0) level * 100 / scale else -1,
                charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
            )
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) = parse(intent)
        }
        parse(
            ContextCompat.registerReceiver(
                context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
            ),
        )
        onStopOrDispose { context.unregisterReceiver(receiver) }
    }
    return state
}
