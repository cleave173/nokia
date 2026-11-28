package kz.nokia.shell.telecom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kz.nokia.shell.phone.KazakhstanPhoneUtils
import kz.nokia.shell.system.AndroidTelephonyMonitor

data class UssdResponse(
    val code: String,
    val message: String,
    val isError: Boolean
)

/**
 * Контроллер исходящих звонков, экстренных вызовов РК (`112`, `101`–`104`) и USSD-кодов.
 */
class PhoneCallController(
    context: Context,
    private val telephonyMonitor: AndroidTelephonyMonitor
) {

    private val appContext = context.applicationContext
    private val telecomManager = appContext.getSystemService(TelecomManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun placeVoiceCall(rawNumber: String): Boolean {
        val dialTarget = sanitizeDialString(rawNumber)
        if (dialTarget.isEmpty()) return false

        val uri = Uri.fromParts("tel", dialTarget, null)
        val hasCallPermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        if (hasCallPermission && telecomManager != null) {
            try {
                telecomManager.placeCall(uri, Bundle())
                return true
            } catch (_: SecurityException) {
                // Fall through to ACTION_CALL / ACTION_DIAL fallback.
            } catch (_: RuntimeException) {
                // Fall through to ACTION_CALL / ACTION_DIAL fallback.
            }
        }

        if (hasCallPermission || KazakhstanPhoneUtils.isKazakhstanEmergency(dialTarget)) {
            try {
                val callIntent = Intent(Intent.ACTION_CALL, uri).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                appContext.startActivity(callIntent)
                return true
            } catch (_: SecurityException) {
                // Fall back to system dialer below.
            } catch (_: RuntimeException) {
                // Fall back to system dialer below.
            }
        }

        return openSystemDialer(uri)
    }

    fun sendUssd(
        rawCode: String,
        onResult: (UssdResponse) -> Unit
    ) {
        val ussdCode = sanitizeDialString(rawCode)
        if (ussdCode.isEmpty()) {
            onResult(UssdResponse(rawCode, "Неверный USSD-код", isError = true))
            return
        }

        val hasCallPermission = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val tm = telephonyMonitor.activeTelephonyManager()
        if (!hasCallPermission || tm == null) {
            val placed = placeVoiceCall(ussdCode)
            onResult(
                UssdResponse(
                    code = ussdCode,
                    message = if (placed) {
                        "Запрос передан в систему вызова"
                    } else {
                        "Нет разрешения на USSD-запрос"
                    },
                    isError = !placed
                )
            )
            return
        }

        try {
            tm.sendUssdRequest(
                ussdCode,
                object : TelephonyManager.UssdResponseCallback() {
                    override fun onReceiveUssdResponse(
                        telephonyManager: TelephonyManager,
                        request: String,
                        response: CharSequence
                    ) {
                        onResult(
                            UssdResponse(
                                code = request,
                                message = response.toString().ifBlank { "Запрос выполнен" },
                                isError = false
                            )
                        )
                    }

                    override fun onReceiveUssdResponseFailed(
                        telephonyManager: TelephonyManager,
                        request: String,
                        failureCode: Int
                    ) {
                        val fallbackPlaced = placeVoiceCall(request)
                        onResult(
                            UssdResponse(
                                code = request,
                                message = if (fallbackPlaced) {
                                    "Запрос передан оператору"
                                } else {
                                    "Не удалось выполнить USSD ($failureCode)"
                                },
                                isError = !fallbackPlaced
                            )
                        )
                    }
                },
                mainHandler
            )
        } catch (_: SecurityException) {
            val placed = placeVoiceCall(ussdCode)
            onResult(
                UssdResponse(
                    code = ussdCode,
                    message = if (placed) "Запрос передан в систему вызова" else "Нет доступа к USSD",
                    isError = !placed
                )
            )
        } catch (_: RuntimeException) {
            val placed = placeVoiceCall(ussdCode)
            onResult(
                UssdResponse(
                    code = ussdCode,
                    message = if (placed) "Запрос передан в систему вызова" else "Ошибка отправки USSD",
                    isError = !placed
                )
            )
        }
    }

    private fun openSystemDialer(uri: Uri): Boolean {
        if (telecomManager?.defaultDialerPackage == appContext.packageName) {
            return false
        }
        return try {
            val dialIntent = Intent(Intent.ACTION_DIAL, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            appContext.startActivity(dialIntent)
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun sanitizeDialString(raw: String): String = buildString(raw.length) {
        for (ch in raw.trim()) {
            if (ch.isDigit() || ch == '+' || ch == '*' || ch == '#') {
                append(ch)
            }
        }
    }
}
