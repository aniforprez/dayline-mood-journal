package com.dayline.app.ui.settings

import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dayline.app.data.JournalRepository
import com.dayline.app.data.backup.Backup
import com.dayline.app.data.backup.BackupException
import com.dayline.app.data.backup.BackupFiles
import com.dayline.app.data.backup.ImportResult
import com.dayline.app.data.backup.JournalExporter
import com.dayline.app.data.backup.JsonImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Why an import stopped, which the screen turns into a message. */
enum class ImportError { NOT_A_BACKUP, NEWER_VERSION, UNREADABLE, IMPORT_FAILED }

/** The import dialog: nothing, working, asking the user to confirm the dry-run counts, or an error to show. */
sealed interface ImportState {
    data object Idle : ImportState

    data object Reading : ImportState

    data class Confirm(
        val result: ImportResult,
    ) : ImportState

    data object Importing : ImportState

    data class Failed(
        val error: ImportError,
    ) : ImportState
}

/** One-shot results for the snackbar. A finished import is [Imported]; its state goes back to idle. */
sealed interface BackupEvent {
    data class Exported(
        val entries: Int,
    ) : BackupEvent

    data object ExportFailed : BackupEvent

    data class Imported(
        val result: ImportResult,
    ) : BackupEvent
}

/**
 * Export and import from Settings. Import runs idle, reading, confirm (with the dry-run counts), importing, then
 * back to idle with an [BackupEvent.Imported]; a problem is [ImportState.Failed]. Nothing is written until
 * [confirm]. The file is read and parsed on [io]; the writes are one transaction in the repository.
 */
class ImportViewModel(
    private val repository: JournalRepository,
    private val files: BackupFiles,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()

    private val eventChannel = Channel<BackupEvent>(Channel.BUFFERED)
    val events: Flow<BackupEvent> = eventChannel.receiveAsFlow()

    /** The parsed file the user is being asked about. */
    private var pending: Backup? = null

    /** Reads the file at [uri], does a dry run, and asks to confirm. Does nothing while another import is open. */
    @Suppress("TooGenericExceptionCaught") // Whatever the file provider throws, the user gets a message.
    fun startImport(uri: Uri) {
        if (_state.value != ImportState.Idle) return
        _state.value = ImportState.Reading
        viewModelScope.launch {
            _state.value =
                try {
                    val backup = withContext(io) { JsonImporter.parse(files.read(uri)) }
                    val result = JsonImporter.preview(repository, backup)
                    pending = backup
                    ImportState.Confirm(result)
                } catch (_: BackupException.NewerVersion) {
                    ImportState.Failed(ImportError.NEWER_VERSION)
                } catch (_: BackupException.NotABackup) {
                    ImportState.Failed(ImportError.NOT_A_BACKUP)
                } catch (_: SQLiteException) {
                    ImportState.Failed(ImportError.IMPORT_FAILED)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // An IOException, or whatever else a file provider throws for a URI it cannot open.
                    ImportState.Failed(ImportError.UNREADABLE)
                }
        }
    }

    /** Writes what the dry run counted, in one transaction. Does nothing unless a file is waiting for it. */
    @Suppress("TooGenericExceptionCaught") // Whatever the database throws, the user gets a message, not a crash.
    fun confirm() {
        val backup = pending
        if (backup == null || _state.value !is ImportState.Confirm) return
        _state.value = ImportState.Importing
        viewModelScope.launch {
            try {
                val result = JsonImporter.import(repository, backup)
                pending = null
                _state.value = ImportState.Idle
                eventChannel.trySend(BackupEvent.Imported(result))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                pending = null
                _state.value = ImportState.Failed(ImportError.IMPORT_FAILED)
            }
        }
    }

    /** Closes the dialog (Cancel, OK or an error's OK) and forgets the file. */
    fun dismiss() {
        if (_state.value == ImportState.Importing) return
        pending = null
        _state.value = ImportState.Idle
    }

    /** Writes the whole journal to [uri] and reports how many entries it holds. */
    @Suppress("TooGenericExceptionCaught") // Whatever the file provider throws, the user gets a message.
    fun export(uri: Uri) {
        viewModelScope.launch {
            val event =
                try {
                    val backup = JournalExporter.backup(repository)
                    withContext(io) { files.write(uri, JournalExporter.encode(backup)) }
                    BackupEvent.Exported(backup.entries.size)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A full disk, a SQLite error, or whatever else a file provider throws.
                    BackupEvent.ExportFailed
                }
            eventChannel.trySend(event)
        }
    }

    companion object {
        fun factory(
            repository: JournalRepository,
            files: BackupFiles,
        ) = viewModelFactory { initializer { ImportViewModel(repository, files) } }
    }
}
