package kz.nokia.shell.kiosk

import android.content.Context

object AdminPinValidator {
    const val DEFAULT_PIN = "0000"
    const val PIN_LENGTH = 4

    fun isValidPinFormat(pin: String): Boolean =
        pin.length == PIN_LENGTH && pin.all { it.isDigit() }

    fun verifyPin(candidate: String, storedPin: String): Boolean =
        isValidPinFormat(candidate) && candidate == storedPin

    fun maskPin(pin: String): String = "•".repeat(pin.length)
}

interface AdminPinStore {
    fun getPin(): String
    fun verify(candidate: String): Boolean
    fun updatePin(newPin: String): Boolean
}

class InMemoryAdminPinStore(
    initialPin: String = AdminPinValidator.DEFAULT_PIN
) : AdminPinStore {

    private var currentPin: String = if (AdminPinValidator.isValidPinFormat(initialPin)) {
        initialPin
    } else {
        AdminPinValidator.DEFAULT_PIN
    }

    override fun getPin(): String = currentPin

    override fun verify(candidate: String): Boolean =
        AdminPinValidator.verifyPin(candidate, currentPin)

    override fun updatePin(newPin: String): Boolean {
        if (!AdminPinValidator.isValidPinFormat(newPin)) return false
        currentPin = newPin
        return true
    }
}

class SharedPreferencesAdminPinStore(context: Context) : AdminPinStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getPin(): String {
        val saved = prefs.getString(KEY_ADMIN_PIN, null).orEmpty()
        return if (AdminPinValidator.isValidPinFormat(saved)) {
            saved
        } else {
            AdminPinValidator.DEFAULT_PIN
        }
    }

    override fun verify(candidate: String): Boolean =
        AdminPinValidator.verifyPin(candidate, getPin())

    override fun updatePin(newPin: String): Boolean {
        if (!AdminPinValidator.isValidPinFormat(newPin)) return false
        prefs.edit().putString(KEY_ADMIN_PIN, newPin).apply()
        return true
    }

    private companion object {
        const val PREFS_NAME = "nokia_admin_pin_prefs"
        const val KEY_ADMIN_PIN = "admin_pin"
    }
}
