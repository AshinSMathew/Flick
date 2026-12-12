package com.anonymous.scrollmeter.updates

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.anonymous.scrollmeter.BuildConfig
import com.anonymous.scrollmeter.ScrollMeterApp
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

private val Context.updateStore by preferencesDataStore("updates")
private val automatic = booleanPreferencesKey("automatic")
private val checked = longPreferencesKey("checked")
private val dismissed = longPreferencesKey("dismissed")
private val cached = stringPreferencesKey("metadata")

internal data class UpdateState(
    val installed: String = "", val auto: Boolean = true, val last: Long = 0,
    val release: Release? = null, val visible: Boolean = false,
    val busy: Boolean = true, val ready: Boolean = false,
    val bytes: Long? = null, val total: Long? = null, val message: String = "",
)

internal class Updates(private val app: ScrollMeterApp, private val scope: CoroutineScope) {
    val state = MutableStateFlow(UpdateState())
    private lateinit var installed: Identity
    private var download: Job? = null
    private val directory = File(app.filesDir, "updates")
    private val partial = File(app.filesDir, "pending-update.apk")
    private fun apk(r: Release) = File(directory, r.hash + ".apk")

    private var loading = false
    fun opened() {
        if (loading) return
        if (state.value.installed.isNotEmpty()) {
            if (!state.value.busy && !state.value.visible) autoCheck()
            return
        }
        loading = true
        scope.launch {
            try {
                installed = withContext(Dispatchers.IO) { app.identity() }
                val prefs = app.updateStore.data.first()
                val r = prefs[cached]?.let { runCatching { parseRelease(it) }.getOrNull() }
                    ?.takeIf { it.newerThan(installed.code) }
                val interrupted = withContext(Dispatchers.IO) {
                    directory.listFiles()?.filter { r == null || it != apk(r) }?.forEach { it.delete() }
                    partial.delete()
                }
                val ready = r != null && withContext(Dispatchers.IO) { apk(r).exists() }
                state.value = UpdateState(installed.name, prefs[automatic] ?: true, prefs[checked] ?: 0,
                    r, visible = r != null && (interrupted || ready && prefs[dismissed] != r.code), busy = false, ready = ready,
                    message = if (interrupted && !ready) "Download interrupted. Retry to continue." else "")
                if (!state.value.visible) autoCheck()
            } catch (_: Exception) {
                state.update { it.copy(message = "Unable to load update settings.", busy = false) }
            } finally { loading = false }
        }
    }

    private var attemptedAt = 0L

    private fun autoCheck() {
        val s = state.value
        val now = System.currentTimeMillis()
        if (s.auto && checkDue(now, s.last, attemptedAt)) {
            attemptedAt = now
            check(false)
        }
    }

    fun toggle(value: Boolean) {
        scope.launch {
            try {
                app.updateStore.edit { it[automatic] = value }
                state.update { it.copy(auto = value) }
            } catch (_: Exception) { errorMessage("Unable to save update settings.") }
        }
    }

    fun check(manual: Boolean = true) {
        if (state.value.busy) return
        if (state.value.installed.isEmpty()) return opened()
        state.update { it.copy(busy = true, message = "Checking for updates…") }
        scope.launch {
            try {
                val (text, release) = withContext(Dispatchers.IO) {
                    val text = fetch(URI(BuildConfig.UPDATE_URL), false) { input, length ->
                        val buffer = ByteArrayOutputStream()
                        transfer(input, buffer, length, 65536)
                        buffer.toByteArray().decodeToString(throwOnInvalidSequence = true)
                    }
                    text to parseRelease(text).takeIf { it.newerThan(installed.code) }
                }
                val prefs = app.updateStore.edit {
                    it[checked] = System.currentTimeMillis()
                    it[cached] = text
                }
                val show = release != null && (manual || state.value.auto && release.code != prefs[dismissed])
                val ready = withContext(Dispatchers.IO) {
                    directory.listFiles()?.filter { release == null || it != apk(release) }?.forEach { it.delete() }
                    release != null && apk(release).exists()
                }
                state.update { it.copy(busy = false, last = prefs[checked]!!, release = release,
                    ready = ready, visible = show,
                    message = if (release == null) "You’re using the latest version." else "") }
            } catch (_: Exception) {
                state.update { it.copy(busy = false, message = if (manual) "Unable to check for updates." else "") }
            }
        }
    }

    fun show() = state.update { it.copy(visible = true, message = "") }

    fun later() {
        val code = state.value.release?.code ?: return
        state.update { it.copy(visible = false) }
        scope.launch {
            try { app.updateStore.edit { it[dismissed] = code } }
            catch (_: Exception) { errorMessage("Unable to save reminder.") }
        }
    }

    fun cancel() = download?.cancel()

    fun start() {
        val r = state.value.release ?: return
        if (state.value.busy || BuildConfig.DEBUG) return
        state.update { it.copy(busy = true, bytes = 0, total = r.size, message = "") }
        download = scope.launch {
            var result = "Download cancelled."
            var ready = false
            try {
                withContext(Dispatchers.IO) {
                    try {
                        app.updateStore.edit { it.remove(dismissed) }
                        directory.mkdirs()
                        fetch(r.url, true) { input, length ->
                            if (length != null && r.size != null && length != r.size) throw InvalidApk()
                            val total = r.size ?: length
                            if (total != null) {
                                val storage = app.getSystemService(StorageManager::class.java)
                                if (storage != null && total > storage.getAllocatableBytes(storage.getUuidForPath(directory))) {
                                    throw NoSpace()
                                }
                            }
                            partial.outputStream().use { output ->
                                transfer(input, output, total, MAX_SIZE) { count ->
                                    ensureActive()
                                    state.update { it.copy(bytes = count, total = total) }
                                }
                            }
                        }
                        ensureActive()
                        app.validate(partial, r, installed)
                        ensureActive()
                        kotlin.check(partial.renameTo(apk(r)))
                    } finally { partial.delete() }
                }
                ready = true
                result = ""
            } catch (_: CancellationException) {
                // The partial file is removed before another download is enabled.
            } catch (_: InvalidApk) { result = "Update verification failed." }
            catch (_: NoSpace) { result = "Not enough storage. Free up space and retry." }
            catch (_: Exception) { result = "Download failed. Check your connection and storage." }
            finally {
                state.update { it.copy(bytes = null, busy = false, ready = ready, message = result) }
            }
        }
    }

    fun install(context: Context) {
        val r = state.value.release ?: return
        if (!state.value.ready || state.value.busy || BuildConfig.DEBUG) return
        state.update { it.copy(busy = true, message = "Verifying update…") }
        scope.launch {
            try {
                val file = apk(r)
                withContext(Dispatchers.IO) { app.validate(file, r, installed) }
                if (app.packageManager.canRequestPackageInstalls()) {
                    val uri = FileProvider.getUriForFile(app, app.packageName + ".updates", file)
                    app.stats.flush()
                    if (app.stats.error.value) {
                        errorMessage("Unable to save statistics. Check storage and retry.")
                        return@launch
                    }
                    context.startActivity(Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } else {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + app.packageName)))
                }
                errorMessage("")
            } catch (_: InvalidApk) {
                state.update { it.copy(ready = false, message = "Update verification failed.") }
            } catch (_: Exception) { errorMessage("Unable to open Android installer or settings.") }
            finally { state.update { it.copy(busy = false) } }
        }
    }

    private fun errorMessage(message: String) = state.update { it.copy(message = message) }
    private class NoSpace : Exception()
}
