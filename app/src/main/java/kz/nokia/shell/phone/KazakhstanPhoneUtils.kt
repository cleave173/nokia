package kz.nokia.shell.phone

/**
 * Утилиты для работы с телефонными номерами, USSD-кодами, экстренными номерами
 * и операторами связи Республики Казахстан.
 */
object KazakhstanPhoneUtils {

    private val MOBILE_PREFIXES = setOf(
        "700", "701", "702", "705", "706", "707", "708",
        "747", "771", "775", "776", "777", "778"
    )

    private val EMERGENCY_NUMBERS = setOf("112", "101", "102", "103", "104")

    const val ADMIN_SECRET_CODE = "*#9999#"

    private val USSD_REGEX = Regex("^[*#]\\d[\\d*]*#$")

    /**
     * Извлекает только цифры номера.
     */
    fun extractDigits(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            if (ch.isDigit()) append(ch)
        }
    }

    /**
     * Нормализует казахстанский номер (`+7 7xx...`, `8 7xx...`, `007 7xx...`, `7xx...`)
     * к единому 10-значному ключу вида `7012345678` для сопоставления контактов,
     * входящих вызовов, журнала звонков и SMS.
     *
     * Возвращает `null`, если строка не является полным 10/11-значным номером РК.
     */
    fun normalizeToTenDigits(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.contains('*') || trimmed.contains('#')) return null

        val digits = extractDigits(trimmed)
        return when {
            digits.length == 10 && digits.startsWith("7") -> digits
            digits.length == 11 &&
                (digits.startsWith("7") || digits.startsWith("8")) &&
                digits[1] == '7' -> digits.substring(1)
            digits.length == 13 && digits.startsWith("0077") -> digits.substring(3)
            else -> null
        }
    }

    /**
     * Возвращает канонический ключ сравнения: 10 цифр для номеров РК либо очищенные символы
     * для коротких, экстренных и сервисных номеров.
     */
    fun normalizeForComparison(raw: String): String {
        normalizeToTenDigits(raw)?.let { return it }
        return buildString(raw.length) {
            for (ch in raw) {
                if (ch.isDigit() || ch == '*' || ch == '#') append(ch)
            }
        }
    }

    /**
     * Проверяет, соответствуют ли два номера одному и тому же абоненту (включая пары `+7` и `8`).
     */
    fun areEquivalent(first: String, second: String): Boolean {
        val keyA = normalizeForComparison(first)
        val keyB = normalizeForComparison(second)
        return keyA.isNotEmpty() && keyA == keyB
    }

    /**
     * Проверяет, является ли номер казахстанским мобильным номером.
     */
    fun isKazakhstanMobile(raw: String): Boolean {
        val tenDigits = normalizeToTenDigits(raw) ?: return false
        return tenDigits.substring(0, 3) in MOBILE_PREFIXES
    }

    /**
     * Проверяет, является ли номер казахстанским городским номером (`71x` / `72x`).
     */
    fun isKazakhstanLandline(raw: String): Boolean {
        val tenDigits = normalizeToTenDigits(raw) ?: return false
        return tenDigits.startsWith("71") || tenDigits.startsWith("72")
    }

    /**
     * Проверяет, относится ли номер к мобильным или городским кодам Казахстана.
     */
    fun isKazakhstanNumber(raw: String): Boolean =
        isKazakhstanMobile(raw) || isKazakhstanLandline(raw)

    /**
     * Проверяет, является ли ввод экстренным номером Казахстана (`112`, `101`, `102`, `103`, `104`).
     */
    fun isKazakhstanEmergency(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.contains('*') || trimmed.contains('#')) return false
        return extractDigits(trimmed) in EMERGENCY_NUMBERS
    }

    /**
     * Проверяет, является ли ввод секретным сервисным кодом администратора `*#9999#`.
     */
    fun isAdminCode(input: String): Boolean = input.trim() == ADMIN_SECRET_CODE

    /**
     * Проверяет, является ли ввод USSD-запросом оператора (`*100#`, `*102#`, `*111#` и т.п.).
     * Сервисный код `*#9999#` USSD-запросом не считается.
     */
    fun isUssdCode(input: String): Boolean {
        val trimmed = input.trim()
        if (isAdminCode(trimmed)) return false
        return USSD_REGEX.matches(trimmed)
    }

    /**
     * Форматирует номер или вводимую строку для читаемого отображения на LCD:
     * - `+7 701 234-56-78`
     * - `8 701 234-56-78`
     * - `701 234-56-78`
     * - короткие/экстренные и USSD-коды отображаются без искажений.
     */
    fun formatForLcd(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""

        if (trimmed.contains('*') || trimmed.contains('#')) {
            return trimmed.filterNot { it.isWhitespace() }
        }

        val hasLeadingPlus = trimmed.startsWith("+")
        val digits = extractDigits(trimmed)
        if (digits.isEmpty()) {
            return if (hasLeadingPlus) "+" else ""
        }

        return when {
            hasLeadingPlus && digits.startsWith("7") -> {
                if (digits.length == 1) {
                    "+7"
                } else {
                    val national = digits.drop(1)
                    if (national.length <= 10) {
                        "+7 ${groupKazakhstanTenDigits(national)}"
                    } else {
                        "+$digits"
                    }
                }
            }

            hasLeadingPlus -> "+$digits"

            digits.startsWith("8") && (digits.length == 1 || (digits.length <= 11 && digits[1] == '7')) -> {
                if (digits.length == 1) {
                    "8"
                } else {
                    "8 ${groupKazakhstanTenDigits(digits.drop(1))}"
                }
            }

            digits.startsWith("7") && digits.length in 4..10 -> {
                groupKazakhstanTenDigits(digits)
            }

            else -> digits
        }
    }

    /**
     * Приводит имя оператора связи РК к компактному виду, чтобы оно гарантированно
     * помещалось в статус-бар LCD и не сдвигало крупный индикатор батареи.
     */
    fun formatOperatorName(rawName: String?, maxLength: Int = 10): String {
        val safeMax = maxLength.coerceAtLeast(1)
        val cleaned = rawName
            ?.trim()
            ?.replace(Regex("\\s+"), " ")
            .orEmpty()

        if (cleaned.isEmpty()) {
            return truncateToMax("Нет сети", safeMax)
        }

        val lower = cleaned.lowercase()
        val canonical = when {
            "beeline" in lower || "kar-tel" in lower || "kartel" in lower -> "Beeline"
            "kcell" in lower -> "Kcell"
            "activ" in lower -> "Activ"
            "tele2" in lower -> "Tele2"
            "altel" in lower -> "Altel"
            lower == "izi" || lower.startsWith("izi ") || " izi" in lower -> "IZI"
            else -> cleaned
        }

        return truncateToMax(canonical, safeMax)
    }

    private fun groupKazakhstanTenDigits(national: String): String = buildString {
        append(national.take(3))
        if (national.length > 3) {
            append(' ')
            append(national.substring(3, minOf(6, national.length)))
        }
        if (national.length > 6) {
            append('-')
            append(national.substring(6, minOf(8, national.length)))
        }
        if (national.length > 8) {
            append('-')
            append(national.substring(8, minOf(10, national.length)))
        }
    }

    private fun truncateToMax(value: String, maxLength: Int): String {
        if (value.length <= maxLength) return value
        return if (maxLength >= 4) {
            value.take(maxLength - 1) + "…"
        } else {
            value.take(maxLength)
        }
    }
}
