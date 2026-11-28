package kz.nokia.shell.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Читает и кэширует системную телефонную книгу (`ContactsContract`) с защитой от отсутствия разрешения.
 */
class AndroidContactsRepository(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<ContactsLoadState>(ContactsLoadState.Loading)
    val state: StateFlow<ContactsLoadState> = _state.asStateFlow()

    fun refreshAsync() {
        scope.launch {
            refreshBlocking()
        }
    }

    suspend fun refreshBlocking(): ContactsLoadState = withContext(Dispatchers.IO) {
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
}
