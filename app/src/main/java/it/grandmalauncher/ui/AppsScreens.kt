// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import it.grandmalauncher.R
import it.grandmalauncher.data.AppInfo
import it.grandmalauncher.data.normalizeForSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Elenco verticale di tutte le app, con ricerca. Usato anche per scegliere un'app da aggiungere. */
@Composable
fun AppListScreen(
    title: String,
    apps: List<AppInfo>,
    notificationPackages: Set<String>,
    onBack: () -> Unit,
    onAppClick: (AppInfo) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(apps, query) { filterApps(apps, query) }
    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTopBar(title, onBack)
        BigTextField(
            query, { query = it }, stringResource(R.string.apps_search_hint),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            autoFocus = false,
        )
        LazyColumn(Modifier.fillMaxSize().padding(top = 6.dp)) {
            if (filtered.isEmpty()) item { EmptyText() }
            appRows(filtered, notificationPackages, onAppClick)
        }
    }
}

private fun LazyListScope.appRows(apps: List<AppInfo>, notificationPackages: Set<String>, onClick: (AppInfo) -> Unit) {
    items(apps, key = { it.component.flattenToString() }) { app ->
        AppRow(app, app.packageName in notificationPackages) { onClick(app) }
    }
}

@Composable
private fun AppRow(app: AppInfo, hasNotifications: Boolean, onClick: () -> Unit) {
    val c = LocalLauncherColors.current
    BigListRow(onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                TileIcon(app, null, size = 60.dp)
                if (hasNotifications) NotificationDot(22.dp, Modifier.align(Alignment.TopEnd))
            }
            Spacer(Modifier.width(18.dp))
            Text(
                app.label, color = c.onSurface, fontSize = ts(24f), fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptyText() {
    val c = LocalLauncherColors.current
    Text(
        stringResource(R.string.no_results), color = c.secondaryText, fontSize = ts(22f),
        modifier = Modifier.padding(24.dp),
    )
}

// ---------- Ricerca: Google, contatti, app ----------

data class ContactResult(val id: Long, val lookupKey: String, val name: String, val number: String, val photoUri: String?)

@Composable
fun SearchScreen(
    apps: List<AppInfo>,
    notificationPackages: Set<String>,
    onBack: () -> Unit,
    onSearchWeb: (String) -> Unit,
    onAppClick: (AppInfo) -> Unit,
    onCallContact: (ContactResult) -> Unit,
    onOpenContact: (ContactResult) -> Unit,
) {
    val c = LocalLauncherColors.current
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var hasContactsPermission by remember { mutableStateOf(context.hasPermission(Manifest.permission.READ_CONTACTS)) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasContactsPermission = it
    }
    val q = query.trim()
    val appResults = remember(apps, q) { if (q.isEmpty()) emptyList() else filterApps(apps, q).take(8) }
    val contacts by produceState(emptyList<ContactResult>(), q, hasContactsPermission) {
        value = if (q.isEmpty() || !hasContactsPermission) emptyList()
        else {
            // Attende che si smetta di scrivere: niente query ai contatti a ogni lettera.
            delay(200)
            withContext(Dispatchers.IO) { searchContacts(context, q) }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTopBar(stringResource(R.string.tile_search), onBack)
        BigTextField(
            query, { query = it }, stringResource(R.string.search_hint),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            onSubmit = { if (q.isNotEmpty()) onSearchWeb(q) },
        )
        LazyColumn(Modifier.fillMaxSize().padding(top = 6.dp)) {
            if (q.isNotEmpty()) {
                item {
                    BigListRow({ onSearchWeb(q) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TileIcon(null, R.drawable.ic_web, size = 56.dp)
                            Spacer(Modifier.width(18.dp))
                            Text(
                                stringResource(R.string.search_google, q), color = c.onSurface,
                                fontSize = ts(23f), fontWeight = FontWeight.Bold, maxLines = 3,
                            )
                        }
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.search_contacts)) }
            if (!hasContactsPermission) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(stringResource(R.string.contacts_permission), color = c.secondaryText, fontSize = ts(20f))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
                            modifier = Modifier.padding(top = 8.dp).heightIn(min = 60.dp),
                        ) { Text(stringResource(R.string.allow), fontSize = ts(22f)) }
                    }
                }
            } else if (q.isNotEmpty() && contacts.isEmpty()) {
                item { EmptyText() }
            }
            items(contacts, key = { "c" + it.id + it.number }) { contact ->
                ContactRow(contact, { onCallContact(contact) }, { onOpenContact(contact) })
            }
            if (q.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.search_apps)) }
                if (appResults.isEmpty()) item { EmptyText() }
                appRows(appResults, notificationPackages, onAppClick)
            }
        }
    }
}

@Composable
private fun ContactRow(contact: ContactResult, onCall: () -> Unit, onOpen: () -> Unit) {
    val c = LocalLauncherColors.current
    BigListRow(onOpen) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TileIcon(null, R.drawable.ic_person, size = 56.dp, photoUri = contact.photoUri)
                Spacer(Modifier.width(18.dp))
                Column {
                    Text(contact.name, color = c.onSurface, fontSize = ts(24f), fontWeight = FontWeight.Bold)
                    Text(contact.number, color = c.secondaryText, fontSize = ts(20f))
                }
            }
            Row(Modifier.padding(top = 10.dp)) {
                Button(
                    onClick = onCall,
                    colors = ButtonDefaults.buttonColors(containerColor = c.dot, contentColor = androidx.compose.ui.graphics.Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 60.dp),
                ) { Text(stringResource(R.string.call), fontSize = ts(22f), fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(12.dp))
                OutlinedButton(
                    onClick = onOpen,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 60.dp),
                ) { Text(stringResource(R.string.open), fontSize = ts(22f), fontWeight = FontWeight.Bold, color = c.onSurface) }
            }
        }
    }
}

private fun searchContacts(context: Context, query: String): List<ContactResult> {
    val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(query))
    val projection = arrayOf(Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.PHOTO_THUMBNAIL_URI)
    val out = LinkedHashMap<Long, ContactResult>()
    runCatching {
        context.contentResolver.query(uri, projection, null, null, Phone.DISPLAY_NAME + " ASC")?.use { cur ->
            while (cur.moveToNext() && out.size < 20) {
                val id = cur.getLong(0)
                if (id in out) continue
                out[id] = ContactResult(
                    id = id,
                    lookupKey = cur.getString(1) ?: "",
                    name = cur.getString(2) ?: "",
                    number = cur.getString(3) ?: "",
                    photoUri = cur.getString(4),
                )
            }
        }
    }
    return out.values.toList()
}

fun Context.hasPermission(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

/** Il testo cercato si normalizza una volta; le etichette sono già normalizzate in [AppInfo.searchKey]. */
private fun filterApps(apps: List<AppInfo>, query: String): List<AppInfo> {
    val q = normalizeForSearch(query.trim())
    return if (q.isEmpty()) apps else apps.filter { q in it.searchKey }
}
