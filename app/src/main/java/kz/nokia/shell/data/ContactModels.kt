package kz.nokia.shell.data

import kz.nokia.shell.phone.KazakhstanPhoneUtils
import java.text.Collator
import java.util.Locale

data class RawContactRow(
    val id: Long,
    val name: String,
    val phone: String
)

data class ContactItem(
    val id: Long,
    val name: String,
    val phone: String,
    val normalizedKey: String,
    val formattedPhone: String = KazakhstanPhoneUtils.formatForLcd(phone)
)

sealed interface ContactsLoadState {
    data object Loading : ContactsLoadState
    data object PermissionDenied : ContactsLoadState
    data class Loaded(val contacts: List<ContactItem>) : ContactsLoadState
}

/**
 * Чистые функции обработки, дедупликации (+7/8), казахской сортировки и поиска контактов.
 */
object ContactsProcessor {

    private val KAZAKHSTAN_COLLATOR: Collator
        get() = Collator.getInstance(Locale("ru", "KZ")).apply {
            strength = Collator.PRIMARY
        }

    fun processRawContacts(rows: List<RawContactRow>): List<ContactItem> {
        val deduplicated = linkedMapOf<String, ContactItem>()
        for (row in rows) {
            val cleanPhone = row.phone.trim()
            if (cleanPhone.isEmpty()) continue

            val cleanName = row.name.trim().ifEmpty {
                KazakhstanPhoneUtils.formatForLcd(cleanPhone)
            }
            val normalizedKey = KazakhstanPhoneUtils.normalizeForComparison(cleanPhone)
            if (normalizedKey.isEmpty()) continue

            val dedupKey = "${cleanName.lowercase(Locale("ru", "KZ"))}|$normalizedKey"
            val candidate = ContactItem(
                id = row.id,
                name = cleanName,
                phone = cleanPhone,
                normalizedKey = normalizedKey
            )

            val existing = deduplicated[dedupKey]
            if (existing == null || (!existing.phone.startsWith("+") && candidate.phone.startsWith("+"))) {
                deduplicated[dedupKey] = candidate
            }
        }

        val collator = KAZAKHSTAN_COLLATOR
        return deduplicated.values.sortedWith { a, b ->
            val byName = collator.compare(a.name, b.name)
            if (byName != 0) byName else a.normalizedKey.compareTo(b.normalizedKey)
        }
    }

    fun findContactNameByNumber(contacts: List<ContactItem>, rawNumber: String): String? {
        if (rawNumber.isBlank()) return null
        return contacts.firstOrNull { KazakhstanPhoneUtils.areEquivalent(it.phone, rawNumber) }?.name
    }

    fun findBestDialerMatch(contacts: List<ContactItem>, dialedInput: String): ContactItem? {
        val trimmed = dialedInput.trim()
        if (trimmed.isEmpty() || trimmed.contains('*') || trimmed.contains('#')) return null

        val exact = contacts.firstOrNull { KazakhstanPhoneUtils.areEquivalent(it.phone, trimmed) }
        if (exact != null) return exact

        val digits = KazakhstanPhoneUtils.extractDigits(trimmed)
        if (digits.length < 3) return null

        val partialNationalKey = when {
            digits.startsWith("007") && digits.length > 3 -> digits.drop(3)
            digits.startsWith("8") -> digits.drop(1)
            trimmed.startsWith("+7") -> digits.drop(1)
            digits.startsWith("7") && digits.length >= 2 && digits[1] == '7' -> digits.drop(1)
            else -> digits
        }

        val matches = contacts.filter { contact ->
            (partialNationalKey.length >= 3 && contact.normalizedKey.startsWith(partialNationalKey)) ||
                KazakhstanPhoneUtils.extractDigits(contact.phone).endsWith(digits)
        }
        if (matches.isEmpty()) return null

        if (partialNationalKey.length >= 6 || digits.length >= 6) {
            return matches.first()
        }

        val uniqueNormalizedKeys = matches.mapTo(mutableSetOf()) { it.normalizedKey }
        return if (uniqueNormalizedKeys.size == 1) matches.first() else null
    }
}
