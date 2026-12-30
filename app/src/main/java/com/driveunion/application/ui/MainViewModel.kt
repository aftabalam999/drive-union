package com.driveunion.application.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.driveunion.application.core.Placement
import com.driveunion.application.core.Quota
import com.driveunion.application.core.formatBytes
import com.driveunion.application.data.AccountStore
import com.driveunion.application.data.ConsentRequired
import com.driveunion.application.data.DriveApi
import com.driveunion.application.data.DriveItem
import com.driveunion.application.data.GoogleAuth

data class AccountState(val email: String, val quota: Quota? = null, val error: String? = null)
data class Folder(val account: String, val id: String, val name: String)
data class UploadProgress(val name: String, val account: String, val sent: Long, val total: Long, val index: Int, val count: Int)

data class UiState(
    val accounts: List<AccountState> = emptyList(),
    val items: List<DriveItem> = emptyList(),
    val path: List<Folder> = emptyList(),
    val query: String = "",
    val loading: Boolean = false,
    val upload: UploadProgress? = null,
    val message: String? = null,
    val consent: ConsentRequired? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AccountStore(app)
    private val auth = GoogleAuth(app)
    private val drive = DriveApi(auth)

    private val _state = MutableStateFlow(UiState(accounts = store.list().map { AccountState(it) }))
    val state: StateFlow<UiState> = _state

    /** The account waiting for the user's approval before it is added. */
    private var pendingAdd: String? = null
    private var refreshJob: Job? = null

    init { refresh() }

    // ---- accounts ----

    fun addAccount(email: String) {
        if (email in store.list()) return say("$email is already connected")
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { auth.token(email) }
                finishAdd(email)
            } catch (e: ConsentRequired) {
                pendingAdd = email
                _state.update { it.copy(consent = e) }
            } catch (e: Exception) {
                say("Could not connect $email: ${e.message}")
            }
        }
    }

    /** The approval screen is on its way; don't launch it twice. */
    fun consentLaunched() = _state.update { it.copy(consent = null) }

    fun consentResult(granted: Boolean) {
        val adding = pendingAdd
        pendingAdd = null
        if (!granted) return say(if (adding != null) "$adding was not connected" else "Permission was not given")
        if (adding != null) finishAdd(adding) else refresh()
    }

    private fun finishAdd(email: String) {
        store.add(email)
        syncAccounts()
        refresh()
    }

    fun removeAccount(email: String) {
        store.remove(email)
        syncAccounts()
        _state.update { s -> if (s.path.firstOrNull()?.account == email) s.copy(path = emptyList()) else s }
        refresh()
    }

    fun makePrimary(email: String) {
        store.makePrimary(email)
        syncAccounts()
    }

    private fun syncAccounts() = _state.update { s ->
        s.copy(accounts = store.list().map { e -> s.accounts.firstOrNull { it.email == e } ?: AccountState(e) })
    }

    // ---- browsing ----

    fun open(folder: DriveItem) {
        _state.update { it.copy(path = it.path + Folder(folder.account, folder.id, folder.name), query = "", items = emptyList()) }
        refresh()
    }

    /** True when it went up one folder; false when already at the top. */
    fun back(): Boolean {
        val s = _state.value
        if (s.query.isNotEmpty()) { search(""); return true }
        if (s.path.isEmpty()) return false
        _state.update { it.copy(path = it.path.dropLast(1), items = emptyList()) }
        refresh()
        return true
    }

    fun search(query: String) {
        _state.update { it.copy(query = query) }
        refresh()
    }

    fun refresh() {
        refreshJob?.cancel()
        val emails = store.list()
        if (emails.isEmpty()) { _state.update { it.copy(items = emptyList(), loading = false) }; return }
        refreshJob = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            val s = _state.value
            val folder = s.path.lastOrNull()
            val query = s.query.trim()
            try {
                val (accounts, items) = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val quotas = emails.map { e ->
                            async {
                                try { AccountState(e, drive.quota(e)) }
                                catch (c: ConsentRequired) { throw c }
                                catch (x: Exception) { AccountState(e, error = x.message ?: "Could not load") }
                            }
                        }
                        val lists = when {
                            query.isNotEmpty() -> emails.map { e -> async { runCatching { drive.list(e, "root", query) }.rethrowConsent().getOrDefault(emptyList()) } }
                            folder != null -> listOf(async { drive.list(folder.account, folder.id) })
                            else -> emails.map { e -> async { runCatching { drive.list(e, "root") }.rethrowConsent().getOrDefault(emptyList()) } }
                        }
                        quotas.awaitAll() to lists.awaitAll().flatten()
                    }
                }
                val sorted = items.sortedWith(compareBy<DriveItem>({ !it.isFolder }, { it.name.lowercase() }))
                _state.update { it.copy(accounts = accounts, items = sorted, loading = false) }
            } catch (e: ConsentRequired) {
                _state.update { it.copy(loading = false, consent = e) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, message = e.message ?: "Could not load files") }
            }
        }
    }

    private fun <T> Result<T>.rethrowConsent(): Result<T> = onFailure { if (it is ConsentRequired) throw it }

    // ---- changes ----

    fun upload(uris: List<Uri>) {
        if (uris.isEmpty() || _state.value.upload != null) return
        viewModelScope.launch {
            val folder = _state.value.path.lastOrNull()
            val done = mutableListOf<String>()
            try {
                withContext(Dispatchers.IO) {
                    uris.forEachIndexed { index, uri ->
                        val (name, size) = describe(uri)
                        // Fresh numbers before each file, so the spill-over decision is never stale.
                        val quotas = store.list().map { drive.quota(it) }
                        val target = if (folder != null) {
                            quotas.first { it.email == folder.account }.takeIf { Placement.fits(it, size) }
                                ?: throw IllegalStateException("${folder.account} has no room for $name. Go back to the top level and upload there, so it can go to another account.")
                        } else {
                            Placement.pick(quotas, size) ?: throw IllegalStateException(
                                "No single account has room for $name (${formatBytes(size.coerceAtLeast(0))}). " +
                                    "The most free space in one account is ${formatBytes(quotas.maxOf { it.free })}."
                            )
                        }
                        val resolver = getApplication<Application>().contentResolver
                        val mime = resolver.getType(uri) ?: "application/octet-stream"
                        _state.update { it.copy(upload = UploadProgress(name, target.email, 0, size, index + 1, uris.size)) }
                        (resolver.openInputStream(uri) ?: throw IllegalStateException("Could not read $name")).use { input ->
                            drive.upload(target.email, name, mime, size, folder?.id ?: "root", input) { sent ->
                                _state.update { it.copy(upload = it.upload?.copy(sent = sent)) }
                            }
                        }
                        done += "$name → ${target.email}"
                    }
                }
                say(if (done.size == 1) "Uploaded ${done[0]}" else "Uploaded ${done.size} files")
            } catch (e: ConsentRequired) {
                _state.update { it.copy(consent = e) }
            } catch (e: Exception) {
                say(e.message ?: "Upload failed")
            } finally {
                _state.update { it.copy(upload = null) }
                refresh()
            }
        }
    }

    private fun describe(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment ?: "file"
        var size = -1L
        getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { c.getString(it)?.let { n -> name = n } }
                c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
            }
        }
        return name to size
    }

    fun trash(item: DriveItem) = change("Moved ${item.name} to trash") { drive.trash(item.account, item.id) }

    fun createFolder(name: String) {
        val folder = _state.value.path.lastOrNull()
        val account = folder?.account ?: store.list().firstOrNull() ?: return
        change("Created $name in $account") { drive.createFolder(account, name, folder?.id ?: "root") }
    }

    private fun change(doneText: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
                say(doneText)
                refresh()
            } catch (e: ConsentRequired) {
                _state.update { it.copy(consent = e) }
            } catch (e: Exception) {
                say(e.message ?: "Something went wrong")
            }
        }
    }

    private fun say(text: String) = _state.update { it.copy(message = text) }
    fun messageShown() = _state.update { it.copy(message = null) }
}
