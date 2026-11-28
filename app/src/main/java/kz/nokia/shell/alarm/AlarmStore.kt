package kz.nokia.shell.alarm

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface AlarmStore {
    val config: StateFlow<AlarmConfig>

    fun update(config: AlarmConfig)
    fun toggleEnabled(): AlarmConfig
    fun adjustHour(delta: Int): AlarmConfig
    fun adjustMinute(deltaStepsOfFive: Int): AlarmConfig
}

class InMemoryAlarmStore(
    initial: AlarmConfig = AlarmConfig()
) : AlarmStore {

    private val _config = MutableStateFlow(initial)
    override val config: StateFlow<AlarmConfig> = _config.asStateFlow()

    override fun update(config: AlarmConfig) {
        _config.value = config.copy(
            hour = config.hour.coerceIn(0, 23),
            minute = config.minute.coerceIn(0, 59)
        )
    }

    override fun toggleEnabled(): AlarmConfig {
        val next = _config.value.copy(enabled = !_config.value.enabled)
        _config.value = next
        return next
    }

    override fun adjustHour(delta: Int): AlarmConfig {
        val next = _config.value.copy(hour = AlarmTimeCalculator.stepHour(_config.value.hour, delta))
        _config.value = next
        return next
    }

    override fun adjustMinute(deltaStepsOfFive: Int): AlarmConfig {
        val next = _config.value.copy(
            minute = AlarmTimeCalculator.stepMinute(_config.value.minute, deltaStepsOfFive)
        )
        _config.value = next
        return next
    }
}

class SharedPreferencesAlarmStore(context: Context) : AlarmStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    override val config: StateFlow<AlarmConfig> = _config.asStateFlow()

    override fun update(config: AlarmConfig) {
        val normalized = config.copy(
            hour = config.hour.coerceIn(0, 23),
            minute = config.minute.coerceIn(0, 59)
        )
        prefs.edit()
            .putInt(KEY_HOUR, normalized.hour)
            .putInt(KEY_MINUTE, normalized.minute)
            .putBoolean(KEY_ENABLED, normalized.enabled)
            .apply()
        _config.value = normalized
    }

    override fun toggleEnabled(): AlarmConfig {
        val next = _config.value.copy(enabled = !_config.value.enabled)
        update(next)
        return next
    }

    override fun adjustHour(delta: Int): AlarmConfig {
        val next = _config.value.copy(hour = AlarmTimeCalculator.stepHour(_config.value.hour, delta))
        update(next)
        return next
    }

    override fun adjustMinute(deltaStepsOfFive: Int): AlarmConfig {
        val next = _config.value.copy(
            minute = AlarmTimeCalculator.stepMinute(_config.value.minute, deltaStepsOfFive)
        )
        update(next)
        return next
    }

    private fun load(): AlarmConfig {
        val hour = prefs.getInt(KEY_HOUR, 7).coerceIn(0, 23)
        val minute = prefs.getInt(KEY_MINUTE, 30).coerceIn(0, 59)
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        return AlarmConfig(hour = hour, minute = minute, enabled = enabled)
    }

    private companion object {
        const val PREFS_NAME = "nokia_alarm_prefs"
        const val KEY_HOUR = "alarm_hour"
        const val KEY_MINUTE = "alarm_minute"
        const val KEY_ENABLED = "alarm_enabled"
    }
}
