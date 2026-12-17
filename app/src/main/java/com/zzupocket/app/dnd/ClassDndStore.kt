package com.zzupocket.app.dnd

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.classDndData by preferencesDataStore("class_dnd")
data class ClassDndSettings(
    val enabled: Boolean = false,
    val ruleId: String? = null,
    val reminderEnabled: Boolean = false,
    val hiddenClassStart: Long? = null,
    val useSystemAlarmClock: Boolean = false,
    val reminderLeadMinutes: Int = 15,
    val bookedDndClassStart: Long? = null,
    val skippedDndClassStart: Long? = null,
)

class ClassDndStore(private val data: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.classDndData)
    private val enabledKey = booleanPreferencesKey("enabled")
    private val ruleKey = stringPreferencesKey("rule_id")
    private val reminderKey = booleanPreferencesKey("reminder_enabled")
    private val hiddenKey = longPreferencesKey("hidden_class_start")
    private val alarmClockKey = booleanPreferencesKey("use_system_alarm_clock")
    private val leadMinutesKey = intPreferencesKey("reminder_lead_minutes")
    private val bookedDndKey = longPreferencesKey("booked_dnd_class_start")
    private val skippedDndKey = longPreferencesKey("skipped_dnd_class_start")
    val flow = data.data.map {
        ClassDndSettings(
            enabled = it[enabledKey] ?: false,
            ruleId = it[ruleKey],
            reminderEnabled = it[reminderKey] ?: false,
            hiddenClassStart = it[hiddenKey],
            useSystemAlarmClock = it[alarmClockKey] ?: false,
            reminderLeadMinutes = (it[leadMinutesKey] ?: 15).coerceIn(5, 60),
            bookedDndClassStart = it[bookedDndKey],
            skippedDndClassStart = it[skippedDndKey],
        )
    }
    suspend fun current() = flow.first()
    suspend fun save(enabled: Boolean, ruleId: String?) {
        data.edit {
            it[enabledKey] = enabled
            if (ruleId == null) it.remove(ruleKey) else it[ruleKey] = ruleId
            if (!enabled) it.remove(skippedDndKey)
        }
    }
    suspend fun setReminder(enabled: Boolean) {
        data.edit { it[reminderKey] = enabled; it.remove(hiddenKey) }
    }
    suspend fun hideReminder(start: Long) {
        data.edit { it[hiddenKey] = start }
    }
    suspend fun setUseSystemAlarmClock(enabled: Boolean) {
        data.edit { it[alarmClockKey] = enabled }
    }
    suspend fun setReminderLeadMinutes(minutes: Int) {
        data.edit { it[leadMinutesKey] = minutes.coerceIn(5, 60) }
    }
    suspend fun setBookedDndClassStart(start: Long?) {
        data.edit { if (start == null) it.remove(bookedDndKey) else it[bookedDndKey] = start }
    }
    suspend fun setSkippedDndClassStart(start: Long?) {
        data.edit { if (start == null) it.remove(skippedDndKey) else it[skippedDndKey] = start }
    }
}
