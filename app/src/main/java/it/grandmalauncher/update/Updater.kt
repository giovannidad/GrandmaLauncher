// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher.update

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import it.grandmalauncher.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    /** APK scaricato e verificato, in attesa di installazione (o della conferma dell'utente). */
    data class Ready(val version: String) : UpdateState
    data object Installing : UpdateState
    data object Error : UpdateState
}

/**
 * Aggiornamenti dalle Release di GitHub.
 *
 * 1. Legge l'ultima release ([REPO]) e confronta la versione con quella installata.
 * 2. Scarica l'APK e verifica che abbia lo stesso nome pacchetto, una versione più alta
 *    e la **stessa firma** dell'app installata.
 * 3. Lo installa con PackageInstaller. Da Android 12, se GrandmaLauncher ha già installato
 *    sé stessa una volta, l'aggiornamento è silenzioso; altrimenti Android chiede conferma.
 *
 * Un aggiornamento mantiene i dati dell'app: le impostazioni scelte dall'utente non cambiano.
 */
object Updater {
    /** Repository da cui arrivano gli aggiornamenti. Chi fa un fork deve cambiarlo. */
    const val REPO = "giovannidad/GrandmaLauncher"

    private const val JOB_ID = 4201
    private const val MAX_APK_BYTES = 50L * 1024 * 1024
    private const val PREFS = "updater"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** true mentre il launcher è visibile: si può mostrare subito la conferma di Android. */
    @Volatile var inForeground: Boolean = false

    fun currentVersion(context: Context): String = packageInfo(context).versionName ?: "?"

    /** Programma il controllo giornaliero (solo con rete). Idempotente. */
    fun schedule(context: Context) {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(JOB_ID) != null) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, UpdateJobService::class.java))
            .setPeriodic(24 * 60 * 60 * 1000L)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        // Il launcher non deve mai chiudersi perché il sistema rifiuta il lavoro pianificato.
        runCatching { js.schedule(job) }.onFailure { Log.w("Updater", "Cannot schedule update check", it) }
    }

    /** Se all'avvio c'è un aggiornamento già scaricato, lo ripropone. */
    fun restorePending(context: Context) {
        val version = prefs(context).getString("pending_version", null) ?: return
        if (pendingFile(context).exists() && _state.value == UpdateState.Idle) _state.value = UpdateState.Ready(version)
    }

    fun checkNow(context: Context, autoInstall: Boolean) {
        scope.launch { check(context.applicationContext, autoInstall) }
    }

    suspend fun check(context: Context, autoInstall: Boolean) = mutex.withLock {
        _state.value = UpdateState.Checking
        val result = runCatching { downloadIfNewer(context) }
        _state.value = when {
            result.isFailure -> UpdateState.Error
            result.getOrNull() == null -> UpdateState.UpToDate
            else -> UpdateState.Ready(result.getOrNull()!!)
        }
        if (autoInstall && _state.value is UpdateState.Ready) install(context)
    }

    /** @return la versione scaricata, oppure null se si ha già l'ultima. */
    private fun downloadIfNewer(context: Context): String? {
        val release = httpJson("https://api.github.com/repos/$REPO/releases/latest")
        val tag = release.getString("tag_name").removePrefix("v")
        if (compareVersions(tag, currentVersion(context)) <= 0) return null

        val assets = release.getJSONArray("assets")
        val apkUrl = (0 until assets.length())
            .map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk") }
            ?.getString("browser_download_url") ?: return null

        val file = pendingFile(context)
        file.parentFile?.mkdirs()
        download(apkUrl, file)
        verify(context, file)
        prefs(context).edit().putString("pending_version", tag).apply()
        return tag
    }

    /** Rifiuta APK di altre app, versioni non più nuove o firmati con un'altra chiave. */
    private fun verify(context: Context, apk: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES
        else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apk.path, flags)
            ?: fail(apk, "not a valid APK")
        val installed = packageInfo(context, flags)
        if (archive.packageName != context.packageName) fail(apk, "wrong package")
        if (archive.longVersionCodeCompat() <= installed.longVersionCodeCompat()) fail(apk, "not newer")
        if (signatures(archive) != signatures(installed)) fail(apk, "signature mismatch")
    }

    fun install(context: Context) {
        val file = pendingFile(context)
        if (!file.exists()) { _state.value = UpdateState.Idle; return }
        _state.value = UpdateState.Installing
        scope.launch {
            runCatching {
                val installer = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                }
                val sessionId = installer.createSession(params)
                installer.openSession(sessionId).use { session ->
                    session.openWrite("base.apk", 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    val callback = PendingIntent.getBroadcast(
                        context, sessionId,
                        Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                    )
                    session.commit(callback.intentSender)
                }
            }.onFailure { _state.value = UpdateState.Error }
        }
    }

    internal fun onInstallResult(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                val version = prefs(context).getString("pending_version", null) ?: ""
                if (inForeground && confirm != null) {
                    runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                // Se l'utente rifiuta o il launcher non è visibile, l'aggiornamento resta pronto
                // e verrà riproposto dalla schermata Home.
                _state.value = UpdateState.Ready(version)
            }
            PackageInstaller.STATUS_SUCCESS -> clearPending(context)
            else -> {
                clearPending(context)
                _state.value = UpdateState.Error
            }
        }
    }

    private fun clearPending(context: Context) {
        pendingFile(context).delete()
        prefs(context).edit().remove("pending_version").apply()
        _state.value = UpdateState.Idle
    }

    // ---------- Utilità ----------

    private fun pendingFile(context: Context) = File(context.cacheDir, "updates/GrandmaLauncher-update.apk")
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun packageInfo(context: Context, flags: Int = 0): PackageInfo =
        context.packageManager.getPackageInfo(context.packageName, flags)

    private fun PackageInfo.longVersionCodeCompat(): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) longVersionCode else @Suppress("DEPRECATION") versionCode.toLong()

    private fun signatures(info: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        } else {
            @Suppress("DEPRECATION") info.signatures
        }
        return sigs.orEmpty().map { it.toCharsString() }.toSet()
    }

    private fun fail(apk: File, reason: String): Nothing {
        apk.delete()
        throw SecurityException("Update rejected: $reason")
    }

    /** Confronta "1.10.0" e "1.9.2" numericamente. */
    internal fun compareVersions(a: String, b: String): Int {
        val pa = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val pb = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    private fun httpJson(url: String): JSONObject {
        val conn = open(url)
        try {
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    private fun download(url: String, dest: File) {
        val conn = open(url)
        try {
            if (conn.responseCode != 200) error("HTTP ${conn.responseCode}")
            if (conn.contentLengthLong > MAX_APK_BYTES) error("APK too large")
            val tmp = File(dest.path + ".part")
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_APK_BYTES) error("APK too large")
                        out.write(buf, 0, n)
                    }
                }
            }
            if (!tmp.renameTo(dest)) error("cannot save APK")
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "GrandmaLauncher")
        setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream")
    }
}

/** Controllo giornaliero eseguito da JobScheduler (anche dopo un riavvio del telefono). */
class UpdateJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        val settings = SettingsRepository(applicationContext).state.value
        if (!settings.autoUpdate) return false
        scope.launch {
            withContext(Dispatchers.IO) { Updater.check(applicationContext, autoInstall = true) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}

/** Riceve l'esito dell'installazione da PackageInstaller. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updater.onInstallResult(context.applicationContext, intent)
}
