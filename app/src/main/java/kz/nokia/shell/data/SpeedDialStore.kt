package kz.nokia.shell.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kz.nokia.shell.phone.KazakhstanPhoneUtils

data class SpeedDialEntry(
    val digit: Char,
    val name: String,
    val phone: String
) {
    val formattedPhone: String
        get() = KazakhstanPhoneUtils.formatForLcd(phone)
}

interface SpeedDialStore {
    val assignments: StateFlow<Map<Char, SpeedDialEntry>>

    fun getEntry(digit: Char): SpeedDialEntry?
    fun findDigitForPhone(phone: String): Char?
    fun assign(digit: Char, name: String, phone: String)
    fun clear(digit: Char)
    fun findNextFreeDigit(): Char?

    companion object {
        val ALLOWED_DIGITS: List<Char> = listOf('2', '3', '4', '5', '6', '7', '8', '9')

        fun isValidDigit(digit: Char): Boolean = digit in '2'..'9'
    }
}

/**
 * In-memory реализация быстрого набора для unit-тестов и предпросмотра.
 */
class InMemorySpeedDialStore(
    initial: Map<Char, SpeedDialEntry> = emptyMap()
) : SpeedDialStore {

    private val _assignments = MutableStateFlow(initial.filterKeys { SpeedDialStore.isValidDigit(it) })
    override val assignments: StateFlow<Map<Char, SpeedDialEntry>> = _assignments.asStateFlow()

    override fun getEntry(digit: Char): SpeedDialEntry? = _assignments.value[digit]

    override fun findDigitForPhone(phone: String): Char? =
        _assignments.value.entries.firstOrNull {
            KazakhstanPhoneUtils.areEquivalent(it.value.phone, phone)
        }?.key

    override fun assign(digit: Char, name: String, phone: String) {
        if (!SpeedDialStore.isValidDigit(digit)) return
        val next = _assignments.value.toMutableMap()
        next[digit] = SpeedDialEntry(digit = digit, name = name, phone = phone)
        _assignments.value = next.toSortedMap()
    }

    override fun clear(digit: Char) {
        if (!SpeedDialStore.isValidDigit(digit)) return
        val next = _assignments.value.toMutableMap()
        next.remove(digit)
        _assignments.value = next.toSortedMap()
    }

    override fun findNextFreeDigit(): Char? =
        SpeedDialStore.ALLOWED_DIGITS.firstOrNull { !_assignments.value.containsKey(it) }
}

/**
 * Хранилище быстрого набора (`2–9`) на `SharedPreferences`.
 */
class SharedPreferencesSpeedDialStore(context: Context) : SpeedDialStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _assignments = MutableStateFlow(loadAll())
    override val assignments: StateFlow<Map<Char, SpeedDialEntry>> = _assignments.asStateFlow()

    override fun getEntry(digit: Char): SpeedDialEntry? = _assignments.value[digit]

    override fun findDigitForPhone(phone: String): Char? =
        _assignments.value.entries.firstOrNull {
            KazakhstanPhoneUtils.areEquivalent(it.value.phone, phone)
        }?.key

    override fun assign(digit: Char, name: String, phone: String) {
        if (!SpeedDialStore.isValidDigit(digit)) return
        prefs.edit()
            .putString(keyName(digit), name)
            .putString(keyPhone(digit), phone)
            .apply()
        _assignments.value = loadAll()
    }

    override fun clear(digit: Char) {
        if (!SpeedDialStore.isValidDigit(digit)) return
        prefs.edit()
            .remove(keyName(digit))
            .remove(keyPhone(digit))
            .apply()
        _assignments.value = loadAll()
    }

    override fun findNextFreeDigit(): Char? =
        SpeedDialStore.ALLOWED_DIGITS.firstOrNull { !_assignments.value.containsKey(it) }

    private fun loadAll(): Map<Char, SpeedDialEntry> {
        val result = sortedMapOf<Char, SpeedDialEntry>()
        for (digit in SpeedDialStore.ALLOWED_DIGITS) {
            val phone = prefs.getString(keyPhone(digit), null)?.trim().orEmpty()
            if (phone.isNotEmpty()) {
                val name = prefs.getString(keyName(digit), null)?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: KazakhstanPhoneUtils.formatForLcd(phone)
                result[digit] = SpeedDialEntry(digit = digit, name = name, phone = phone)
            }
        }
        return result
    }

    private fun keyName(digit: Char) = "sd_name_$digit"
    private fun keyPhone(digit: Char) = "sd_phone_$digit"

    private companion object {
        const val PREFS_NAME = "nokia_speed_dial_prefs"
    }
}
