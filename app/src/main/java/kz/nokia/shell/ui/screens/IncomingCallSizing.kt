package kz.nokia.shell.ui.screens

/**
 * Подбирает размер шрифта (в `sp`) для имени абонента на LCD при входящем звонке
 * с поддержкой коротких имён (1 слово) и длинных ФИО (до 3 слов и более).
 */
fun calculateCallerNameFontSizeSp(callerName: String): Int {
    val trimmed = callerName.trim()
    val words = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }.size
    return when {
        trimmed.length <= 10 && words <= 1 -> 29
        trimmed.length <= 14 && words <= 2 -> 25
        trimmed.length <= 24 -> 21
        else -> 18
    }
}
