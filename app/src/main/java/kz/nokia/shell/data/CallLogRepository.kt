package kz.nokia.shell.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/**
 * Читает до 50 последних записей из `CallLog.Calls` с нормализацией имён по `+7`/`8` РК.
 */
class AndroidCallLogRepository(
    context: Context,
    private val contactsRepository: AndroidContactsRepository
) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val asyncLock = Any()
    private var activeRefreshJob: Job? = null

    private val _state = MutableStateFlow<CallLogLoadState>(CallLogLoadState.Loading)
    val state: StateFlow<CallLogLoadState> = _state.asStateFlow()

    fun refreshAsync() {
        synchronized(asyncLock) {
            if (activeRefreshJob?.isActive == true) return
            activeRefreshJob = scope.launch {
                refreshBlocking()
            }
        }
    }

    suspend fun refreshBlocking(): CallLogLoadState = refreshMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!hasReadCallLogPermission()) {
                val denied = CallLogLoadState.PermissionDenied
                _state.value = denied
                return@withContext denied
            }

            contactsRepository.ensureLoaded()

            val entries = mutableListOf<CallLogEntry>()
            val now = LocalDateTime.now()
            val projection = arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE
            )

            try {
                appContext.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${CallLog.Calls.DATE} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndex(CallLog.Calls._ID)
                    val numberCol = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                    val nameCol = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                    val typeCol = cursor.getColumnIndex(CallLog.Calls.TYPE)
                    val dateCol = cursor.getColumnIndex(CallLog.Calls.DATE)

                    while (cursor.moveToNext() && entries.size < MAX_ENTRIES) {
                        val id = if (idCol >= 0) cursor.getLong(idCol) else entries.size.toLong()
                        val rawNumber = if (numberCol >= 0) cursor.getString(numberCol).orEmpty() else ""
                        val cachedName = if (nameCol >= 0) cursor.getString(nameCol) else null
                        val type = if (typeCol >= 0) cursor.getInt(typeCol) else CallLog.Calls.INCOMING_TYPE
                        val timestampMs = if (dateCol >= 0) cursor.getLong(dateCol) else 0L

                        val resolvedName = contactsRepository.findCachedContactName(rawNumber)
                        entries += CallLogFormatter.buildCallLogEntry(
                            id = id,
                            rawNumber = rawNumber,
                            cachedName = cachedName,
                            resolvedContactName = resolvedName,
                            callType = type,
                            timestampMs = timestampMs,
                            now = now
                        )
                    }
                }
            } catch (_: SecurityException) {
                val denied = CallLogLoadState.PermissionDenied
                _state.value = denied
                return@withContext denied
            }

            val loaded = CallLogLoadState.Loaded(entries)
            _state.value = loaded
            loaded
        }
    }

    private fun hasReadCallLogPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CALL_LOG
        ) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val MAX_ENTRIES = 50
    }
}
