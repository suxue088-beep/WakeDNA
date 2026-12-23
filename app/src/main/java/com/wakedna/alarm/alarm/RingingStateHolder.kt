package com.wakedna.alarm.alarm

import com.wakedna.alarm.data.model.AlarmConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveRingingState(
    val alarm: AlarmConfig,
    val snoozeUsedCount: Int,
    val dormMuteActive: Boolean,
    val startedAtMillis: Long = System.currentTimeMillis()
) {
    val canSnooze: Boolean
        get() = alarm.maxSnoozeCount > 0 && snoozeUsedCount < alarm.maxSnoozeCount

    val remainingSnoozeCount: Int
        get() = (alarm.maxSnoozeCount - snoozeUsedCount).coerceAtLeast(0)
}

object RingingStateHolder {
    private val _activeState = MutableStateFlow<ActiveRingingState?>(null)
    val activeState: StateFlow<ActiveRingingState?> = _activeState.asStateFlow()

    fun update(state: ActiveRingingState?) {
        _activeState.value = state
    }
}
