package com.alarmclock.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "alarms")
data class Alarm(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val hour: Int,
    val minute: Int,
    val label: String = "Alarm",
    val isEnabled: Boolean = true,
    val smoothWake: Boolean = false,
    val repeatAlarm: Boolean = false,
    val repeatCount: Int = 4,
    val repeatInterval: Int = 10,
    val alarmSoundUri: String = "",
    val smoothWakeSoundUri: String = "",
    val mathChallenge: Boolean = true,
    val alarmVolume: Int = 80,
    val smoothWakeVolume: Int = 35,
    val smoothWakeRepeatCount: Int = 4,
    val smoothWakeRepeatInterval: Int = 10,
    val repeatDays: String = "",
    val snoozeEnabled: Boolean = false,
    val snoozeDuration: Int = 9,
    val bedtimeEnabled: Boolean = false,
    val bedtimeMinutesBefore: Int = 30,
    val bedtimeType: String = "notification",
    val bedtimeReminders: String = "",
)
