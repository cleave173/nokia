package kz.nokia.shell.data

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/**
 * Читает до 50 последних входящих SMS (`Telephony.Sms.Inbox`) и обновляется при приходе новых.
 */
class AndroidSmsRepository(
    context: Context,
    private val contactsRepository: AndroidContactsRepository
) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val asyncLock = Any()
    private var activeRefreshJob: Job? = null
    private var incomingSmsJob: Job? = null

    private val _state = MutableStateFlow<SmsLoadState>(SmsLoadState.Loading)
    val state: StateFlow<SmsLoadState> = _state.asStateFlow()

    fun refreshAsync() {
        synchronized(asyncLock) {
            if (activeRefreshJob?.isActive == true) return
            activeRefreshJob = scope.launch {
                refreshBlocking()
            }
        }
    }

    fun refreshAfterIncomingSms() {
        synchronized(asyncLock) {
            incomingSmsJob?.cancel()
            incomingSmsJob = scope.launch {
                refreshBlocking()
                delay(INCOMING_SMS_SETTLE_DELAY_MS)
                refreshBlocking()
            }
        }
    }

    suspend fun refreshBlocking(): SmsLoadState = refreshMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!hasReadSmsPermission()) {
                val denied = SmsLoadState.PermissionDenied
                _state.value = denied
                return@withContext denied
            }

            contactsRepository.ensureLoaded()
            val contacts = (contactsRepository.state.value as? ContactsLoadState.Loaded)?.contacts.orEmpty()

            val items = mutableListOf<SmsItem>()
            val now = LocalDateTime.now()
            val projection = arrayOf(
                Telephony.Sms._ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE
            )

            try {
                appContext.contentResolver.query(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${Telephony.Sms.DATE} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndex(Telephony.Sms._ID)
                    val addressCol = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                    val bodyCol = cursor.getColumnIndex(Telephony.Sms.BODY)
                    val dateCol = cursor.getColumnIndex(Telephony.Sms.DATE)

                    while (cursor.moveToNext() && items.size < MAX_MESSAGES) {
                        val id = if (idCol >= 0) cursor.getLong(idCol) else items.size.toLong()
                        val address = if (addressCol >= 0) cursor.getString(addressCol).orEmpty() else ""
                        val body = if (bodyCol >= 0) cursor.getString(bodyCol).orEmpty() else ""
                        val timestampMs = if (dateCol >= 0) cursor.getLong(dateCol) else 0L

                        items += SmsProcessor.buildSmsItem(
                            id = id,
                            rawAddress = address,
                            body = body,
                            timestampMs = timestampMs,
                            contacts = contacts,
                            now = now
                        )
                    }
                }
            } catch (_: SecurityException) {
                val denied = SmsLoadState.PermissionDenied
                _state.value = denied
                return@withContext denied
            }

            val loaded = SmsLoadState.Loaded(items)
            _state.value = loaded
            loaded
        }
    }

    private fun hasReadSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_SMS
        ) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val MAX_MESSAGES = 50
        const val INCOMING_SMS_SETTLE_DELAY_MS = 450L
    }
}

/**
 * Динамический ресивер уведомления о новом входящем SMS при активном приложении.
 */
class SmsBroadcastReceiver(
    private val context: Context,
    private val onSmsReceived: () -> Unit
) {

    private val appContext = context.applicationContext
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
                onSmsReceived()
            }
        }
    }

    fun start() {
        if (registered) return
        val filter = IntentFilter(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        registered = true
    }

    fun stop() {
        if (!registered) return
        try {
            appContext.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        } finally {
            registered = false
        }
    }
}
