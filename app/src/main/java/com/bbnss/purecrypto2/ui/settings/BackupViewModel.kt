package com.bbnss.purecrypto2.ui.settings

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bbnss.purecrypto2.data.repository.BackupFile
import com.bbnss.purecrypto2.data.repository.InvalidBackupException
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.ui.appViewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupCounts(val favorites: Int = 0, val transactions: Int = 0, val alerts: Int = 0)

enum class BackupEvent { EXPORTED, RESTORED, INVALID, NEWER, IO_ERROR }

class BackupViewModel(private val c: AppContainer, private val resolver: ContentResolver) : ViewModel() {

    val counts: StateFlow<BackupCounts> = combine(
        c.watchlist.observe(), c.portfolio.observeTransactions(), c.alerts.observe(),
    ) { f, t, a -> BackupCounts(f.size, t.size, a.size) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupCounts())

    /** A valid backup the user picked, waiting for confirmation. */
    private val _pending = MutableStateFlow<BackupFile?>(null)
    val pending: StateFlow<BackupFile?> = _pending.asStateFlow()

    private val _events = Channel<BackupEvent>(Channel.BUFFERED)
    val events: Flow<BackupEvent> = _events.receiveAsFlow()

    /** "specula-backup-2026-12-05.json" */
    fun suggestedFileName(now: Long = System.currentTimeMillis()): String =
        "specula-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(now)) + ".json"

    fun export(uri: Uri) {
        viewModelScope.launch {
            val event = try {
                val json = c.backup.export(System.currentTimeMillis())
                withContext(Dispatchers.IO) {
                    // "wt": truncate, in case the user picked an existing, longer file.
                    val out = resolver.openOutputStream(uri, "wt") ?: throw IOException("no output stream")
                    out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }
                BackupEvent.EXPORTED
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                BackupEvent.IO_ERROR
            }
            _events.send(event)
        }
    }

    fun open(uri: Uri) {
        viewModelScope.launch {
            try {
                val text = withContext(Dispatchers.IO) { readLimited(uri) }
                _pending.value = c.backup.parse(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidBackupException) {
                _events.send(if (e.newerVersion) BackupEvent.NEWER else BackupEvent.INVALID)
            } catch (_: Exception) {
                _events.send(BackupEvent.IO_ERROR)
            }
        }
    }

    fun confirmRestore() {
        val file = _pending.value ?: return
        _pending.value = null
        viewModelScope.launch {
            val event = try {
                c.backup.restore(file)
                BackupEvent.RESTORED
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                BackupEvent.IO_ERROR
            }
            _events.send(event)
        }
    }

    fun cancelRestore() {
        _pending.value = null
    }

    /** Reads at most [MAX_BYTES]; anything bigger is not one of our backups. */
    private fun readLimited(uri: Uri): String {
        val input = resolver.openInputStream(uri) ?: throw IOException("no input stream")
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_BYTES) throw InvalidBackupException("file too large")
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    companion object {
        private const val MAX_BYTES = 5 * 1024 * 1024

        val Factory = appViewModelFactory { container ->
            val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!
            BackupViewModel(container, app.contentResolver)
        }
    }
}
