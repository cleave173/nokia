package kz.nokia.shell.data

import android.Manifest
import android.content.ContentProviderOperation
import android.content.Context
import android.content.OperationApplicationException
import android.content.pm.PackageManager
import android.os.RemoteException
import android.provider.ContactsContract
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

/**
 * Читает, добавляет и кэширует системную телефонную книгу (`ContactsContract`) с защитой от гонок и отсутствия прав.
 */
class AndroidContactsRepository(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val asyncLock = Any()
    private var activeRefreshJob: Job? = null

    private val _state = MutableStateFlow<ContactsLoadState>(ContactsLoadState.Loading)
    val state: StateFlow<ContactsLoadState> = _state.asStateFlow()

    fun refreshAsync() {
        synchronized(asyncLock) {
            if (activeRefreshJob?.isActive == true) return
            activeRefreshJob = scope.launch {
                refreshBlocking()
            }
        }
    }

    suspend fun ensureLoaded(): ContactsLoadState {
        val current = _state.value
        if (current !is ContactsLoadState.Loading) return current
        return refreshMutex.withLock {
            val lockedCurrent = _state.value
            if (lockedCurrent !is ContactsLoadState.Loading) lockedCurrent else loadContactsLocked()
        }
    }

    suspend fun refreshBlocking(): ContactsLoadState = refreshMutex.withLock {
        loadContactsLocked()
    }

    suspend fun addContact(name: String, phone: String): Boolean = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        if (cleanName.isEmpty() || cleanPhone.isEmpty()) return@withContext false
        if (!hasWriteContactsPermission()) return@withContext false

        val ops = arrayListOf(
            ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                .build(),
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                .build(),
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                )
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanPhone)
                .withValue(
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                )
                .build()
        )

        val inserted = try {
            appContext.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        } catch (_: SecurityException) {
            false
        } catch (_: OperationApplicationException) {
            false
        } catch (_: RemoteException) {
            false
        } catch (_: RuntimeException) {
            false
        }

        if (inserted) {
            refreshBlocking()
        }
        inserted
    }

    private suspend fun loadContactsLocked(): ContactsLoadState = withContext(Dispatchers.IO) {
        if (!hasReadContactsPermission()) {
            val denied = ContactsLoadState.PermissionDenied
            _state.value = denied
            return@withContext denied
        }

        val rows = mutableListOf<RawContactRow>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone._ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        try {
            appContext.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone._ID)
                val nameCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val phoneCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                while (cursor.moveToNext()) {
                    val id = if (idCol >= 0) cursor.getLong(idCol) else 0L
                    val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                    val phone = if (phoneCol >= 0) cursor.getString(phoneCol).orEmpty() else ""
                    if (phone.isNotBlank()) {
                        rows += RawContactRow(id = id, name = name, phone = phone)
                    }
                }
            }
        } catch (_: SecurityException) {
            val denied = ContactsLoadState.PermissionDenied
            _state.value = denied
            return@withContext denied
        }

        val processed = ContactsProcessor.processRawContacts(rows)
        val loaded = ContactsLoadState.Loaded(processed)
        _state.value = loaded
        loaded
    }

    fun findCachedContactName(rawNumber: String): String? {
        val loaded = _state.value as? ContactsLoadState.Loaded ?: return null
        return ContactsProcessor.findContactNameByNumber(loaded.contacts, rawNumber)
    }

    suspend fun resolveContactName(rawNumber: String): String? {
        findCachedContactName(rawNumber)?.let { return it }
        if (!hasReadContactsPermission()) return null
        val refreshed = refreshBlocking() as? ContactsLoadState.Loaded ?: return null
        return ContactsProcessor.findContactNameByNumber(refreshed.contacts, rawNumber)
    }

    private fun hasReadContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

    private fun hasWriteContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.WRITE_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
}
