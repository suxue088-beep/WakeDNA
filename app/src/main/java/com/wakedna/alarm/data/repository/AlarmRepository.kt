package com.wakedna.alarm.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wakedna.alarm.data.model.AlarmConfig
import com.wakedna.alarm.data.model.AppSettings
import com.wakedna.alarm.data.model.PersistedAlarmState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.wakeDnaDataStore: DataStore<Preferences> by preferencesDataStore(name = "wakedna_store")

class AlarmRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val stateKey = stringPreferencesKey("persisted_alarm_state_v1")

    private val stateFlowRaw: Flow<PersistedAlarmState> = context.wakeDnaDataStore.data.map { prefs ->
        val raw = prefs[stateKey]
        if (raw.isNullOrBlank()) {
            defaultInitialState()
        } else {
            runCatching { json.decodeFromString<PersistedAlarmState>(raw) }
                .getOrElse { defaultInitialState() }
        }
    }

    val state: StateFlow<PersistedAlarmState> = stateFlowRaw.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = defaultInitialState()
    )

    val alarms: StateFlow<List<AlarmConfig>> = state
        .map { it.alarms.sortedWith(compareBy<AlarmConfig> { a -> a.hour }.thenBy { a -> a.minute }.thenBy { a -> a.id }) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val settings: StateFlow<AppSettings> = state
        .map { it.settings }
        .stateIn(scope, SharingStarted.Eagerly, AppSettings())

    suspend fun getSnapshot(): PersistedAlarmState = stateFlowRaw.first()

    suspend fun getAlarmById(id: Long): AlarmConfig? =
        getSnapshot().alarms.firstOrNull { it.id == id }

    suspend fun saveAlarm(alarm: AlarmConfig): AlarmConfig {
        var saved = alarm
        context.wakeDnaDataStore.edit { prefs ->
            val current = decodeOrDefault(prefs[stateKey])
            val exists = current.alarms.any { it.id == alarm.id && alarm.id > 0L }
            val updated = if (exists) {
                saved = alarm
                current.copy(
                    alarms = current.alarms.map { if (it.id == alarm.id) alarm else it }
                )
            } else {
                val assignedId = current.nextId
                saved = alarm.copy(id = assignedId)
                current.copy(
                    alarms = current.alarms + saved,
                    nextId = assignedId + 1L
                )
            }
            prefs[stateKey] = json.encodeToString(updated)
        }
        return saved
    }

    suspend fun deleteAlarm(id: Long) {
        context.wakeDnaDataStore.edit { prefs ->
            val current = decodeOrDefault(prefs[stateKey])
            val updated = current.copy(alarms = current.alarms.filterNot { it.id == id })
            prefs[stateKey] = json.encodeToString(updated)
        }
    }

    suspend fun setAlarmEnabled(id: Long, enabled: Boolean): AlarmConfig? {
        var target: AlarmConfig? = null
        context.wakeDnaDataStore.edit { prefs ->
            val current = decodeOrDefault(prefs[stateKey])
            val updatedAlarms = current.alarms.map { alarm ->
                if (alarm.id == id) {
                    alarm.copy(enabled = enabled).also { target = it }
                } else {
                    alarm
                }
            }
            prefs[stateKey] = json.encodeToString(current.copy(alarms = updatedAlarms))
        }
        return target
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.wakeDnaDataStore.edit { prefs ->
            val current = decodeOrDefault(prefs[stateKey])
            val updated = current.copy(settings = transform(current.settings))
            prefs[stateKey] = json.encodeToString(updated)
        }
    }

    private fun decodeOrDefault(raw: String?): PersistedAlarmState {
        if (raw.isNullOrBlank()) return defaultInitialState()
        return runCatching { json.decodeFromString<PersistedAlarmState>(raw) }
            .getOrElse { defaultInitialState() }
    }

    private fun defaultInitialState(): PersistedAlarmState {
        return PersistedAlarmState(
            alarms = listOf(
                AlarmConfig(
                    id = 1L,
                    hour = 7,
                    minute = 30,
                    enabled = false,
                    repeatDays = setOf(1, 2, 3, 4, 5),
                    label = "工作日早起",
                    bigNote = "别再睡了，早起赢一天！",
                    maxSnoozeCount = 2
                )
            ),
            settings = AppSettings(),
            nextId = 2L
        )
    }
}
