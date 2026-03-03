package com.alarmclock.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.viewModelScope
import com.alarmclock.data.Alarm
import com.alarmclock.data.AlarmDatabase
import com.alarmclock.data.AlarmRepository
import com.alarmclock.util.AlarmScheduler
import kotlinx.coroutines.launch

class AlarmViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: AlarmRepository
    val allAlarms: LiveData<List<Alarm>>

    init {
        val dao = AlarmDatabase.getDatabase(application).alarmDao()
        repository = AlarmRepository(dao)
        allAlarms = repository.allAlarms
    }

    fun addAlarm(alarm: Alarm) = viewModelScope.launch {
        val id = repository.insert(alarm).toInt()
        val savedAlarm = alarm.copy(id = id)
        if (savedAlarm.isEnabled) {
            AlarmScheduler.scheduleAlarm(getApplication(), savedAlarm)
        }
    }

    fun updateAlarm(alarm: Alarm) = viewModelScope.launch {
        repository.update(alarm)
        AlarmScheduler.cancelAlarm(getApplication(), alarm)
        if (alarm.isEnabled) {
            AlarmScheduler.scheduleAlarm(getApplication(), alarm)
        }
    }

    fun deleteAlarm(alarm: Alarm) = viewModelScope.launch {
        AlarmScheduler.cancelAlarm(getApplication(), alarm)
        repository.delete(alarm)
    }

    fun toggleAlarm(alarm: Alarm, enabled: Boolean) = viewModelScope.launch {
        val updated = alarm.copy(isEnabled = enabled)
        repository.update(updated)
        if (enabled) {
            AlarmScheduler.scheduleAlarm(getApplication(), updated)
        } else {
            AlarmScheduler.cancelAlarm(getApplication(), alarm)
        }
    }
}
