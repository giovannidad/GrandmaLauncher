// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Legge le notifiche attive per mostrare il pallino verde sui pulsanti.
 * Funziona solo se l'utente attiva "Accesso alle notifiche" per GrandmaLauncher.
 */
class NotificationDotService : NotificationListenerService() {

    override fun onListenerConnected() = refresh()
    override fun onListenerDisconnected() { packagesFlow.value = emptySet() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        packagesFlow.value = active
            .filter { it.isClearable && it.notification.flags and Notification.FLAG_ONGOING_EVENT == 0 }
            .map { it.packageName }
            .toSet()
    }

    companion object {
        private val packagesFlow = MutableStateFlow<Set<String>>(emptySet())

        /** Pacchetti che hanno almeno una notifica da leggere. */
        val packagesWithNotifications: StateFlow<Set<String>> = packagesFlow.asStateFlow()

        fun isAccessGranted(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun component(context: Context) = ComponentName(context, NotificationDotService::class.java)
    }
}
