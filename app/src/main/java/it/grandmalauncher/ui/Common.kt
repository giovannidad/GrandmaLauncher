// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher.ui

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.grandmalauncher.R
import it.grandmalauncher.data.AppInfo
import it.grandmalauncher.data.IconCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Barra in cima alle schermate secondarie: grande pulsante "Indietro" e titolo. */
@Composable
fun ScreenTopBar(title: String, onBack: () -> Unit) {
    val c = LocalLauncherColors.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onBack,
            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.heightIn(min = 60.dp),
        ) {
            Icon(painterResource(R.drawable.ic_back), contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.back), fontSize = ts(20f), fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(16.dp))
        Text(
            title, color = c.onSurface, fontSize = ts(26f), fontWeight = FontWeight.Bold,
            maxLines = 2, modifier = Modifier.weight(1f),
        )
    }
}

/** Campo di testo grande, con il cursore già pronto. */
@Composable
fun BigTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    onSubmit: () -> Unit = {},
) {
    val c = LocalLauncherColors.current
    val focus = remember { FocusRequester() }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, fontSize = ts(22f), color = c.secondaryText) },
        textStyle = TextStyle(fontSize = ts(24f), color = c.onSurface),
        singleLine = true,
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, tint = c.onSurface, modifier = Modifier.size(32.dp)) },
        trailingIcon = if (value.isNotEmpty()) {
            { Icon(painterResource(R.drawable.ic_close), null, tint = c.onSurface, modifier = Modifier.size(32.dp).clickable { onValueChange("") }) }
        } else null,
        keyboardOptions = keyboardOptions,
        keyboardActions = KeyboardActions(onAny = { onSubmit() }),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.accent, unfocusedBorderColor = c.border,
            focusedContainerColor = c.surface, unfocusedContainerColor = c.surface,
            cursorColor = c.accent,
        ),
        modifier = modifier.fillMaxWidth().focusRequester(focus),
    )
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** Cache delle icone delle app, fornita dalla MainActivity. */
val LocalIconCache = staticCompositionLocalOf<IconCache?> { null }

/**
 * Icona di un pulsante: icona dell'app, foto del contatto oppure simbolo disegnato su cerchio colorato.
 * Lo spazio dell'icona è sempre riservato, così il layout non "salta" mentre l'icona si carica.
 */
@Composable
fun TileIcon(
    app: AppInfo?,
    @DrawableRes iconRes: Int?,
    size: Dp,
    photoUri: String? = null,
    circleColor: Color = LocalLauncherColors.current.accent,
    glyphColor: Color = LocalLauncherColors.current.onAccent,
) {
    val photo = photoUri?.let { rememberContactPhoto(it) }
    val appIcon = app?.let { rememberAppIcon(it) }
    when {
        photo != null -> Image(
            photo, null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape),
        )
        appIcon != null -> Image(appIcon, null, modifier = Modifier.size(size))
        app != null -> Spacer(Modifier.size(size)) // icona in caricamento
        iconRes != null -> Box(
            Modifier.size(size).clip(CircleShape).background(circleColor),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(iconRes), null,
                colorFilter = ColorFilter.tint(glyphColor),
                modifier = Modifier.size(size * 0.58f),
            )
        }
    }
}

@Composable
private fun rememberAppIcon(app: AppInfo): ImageBitmap? {
    val cache = LocalIconCache.current ?: return null
    val icon by produceState(cache.peek(app), app) {
        if (value == null) value = cache.load(app)
    }
    return icon
}

/** Foto dei contatti già decodificate: tornando alla Home non vengono rilette dal disco. */
private val contactPhotoCache = LruCache<String, ImageBitmap>(48)

@Composable
fun rememberContactPhoto(uri: String): ImageBitmap? {
    val context = LocalContext.current
    val bmp by produceState(contactPhotoCache.get(uri), uri) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(uri))?.use {
                    BitmapFactory.decodeStream(it)?.asImageBitmap()
                }
            }.getOrNull()
        }?.also { contactPhotoCache.put(uri, it) }
    }
    return bmp
}

/** Pallino verde: indica che l'app ha notifiche da leggere. */
@Composable
fun NotificationDot(size: Dp, modifier: Modifier = Modifier) {
    val c = LocalLauncherColors.current
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(c.dot)
            .border(3.dp, if (c.isDark) Color.Black else Color.White, CircleShape),
    )
}

/** Finestra di conferma con due pulsanti grandi. */
@Composable
fun ConfirmDialog(
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
) {
    val c = LocalLauncherColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        modifier = Modifier.border(c.borderWidth, c.border, RoundedCornerShape(28.dp)),
        text = {
            Text(message, fontSize = ts(26f), fontWeight = FontWeight.Bold, color = c.onSurface)
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (danger) c.danger else c.accent,
                    contentColor = if (danger) c.onDanger else c.onAccent,
                ),
                modifier = Modifier.heightIn(min = 64.dp).width(120.dp),
            ) { Text(stringResource(R.string.yes), fontSize = ts(24f), fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 64.dp).width(120.dp),
            ) { Text(stringResource(R.string.no), fontSize = ts(24f), fontWeight = FontWeight.Bold, color = c.onSurface) }
        },
    )
}

/** Riga di elenco grande e toccabile (usata in "Tutte le app", ricerca, scelta app). */
@Composable
fun BigListRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val c = LocalLauncherColors.current
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(c.surface)
            .border(c.borderWidth, c.border, RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 84.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) { content() }
}

@Composable
fun SectionTitle(text: String) {
    val c = LocalLauncherColors.current
    Text(
        text, color = c.onSurface, fontSize = ts(24f), fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}
