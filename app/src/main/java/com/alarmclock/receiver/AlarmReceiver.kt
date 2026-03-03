package com.alarmclock.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.alarmclock.data.AlarmDatabase
import com.alarmclock.service.AlarmRingService
import com.alarmclock.util.AlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getIntExtra("alarm_id", -1)
        val repeatIndex = intent.getIntExtra("repeat_index", 0)
        if (alarmId == -1) return

        CoroutineScope(Dispatchers.IO).launch {
            val db = AlarmDatabase.getDatabase(context)
            val alarm = db.alarmDao().getAlarmById(alarmId) ?: return@launch

            val serviceIntent = Intent(context, AlarmRingService::class.java).apply {
                putExtra("alarm_id", alarm.id)
                putExtra("alarm_hour", alarm.hour)
                putExtra("alarm_minute", alarm.minute)
                putExtra("alarm_label", alarm.label)
                putExtra("smooth_wake", alarm.smoothWake)
                putExtra("repeat_alarm", alarm.repeatAlarm)
                putExtra("repeat_count", alarm.repeatCount)
                putExtra("repeat_interval", alarm.repeatInterval)
                putExtra("math_challenge", alarm.mathChallenge)
                putExtra("repeat_index", repeatIndex)
                putExtra("alarm_sound_uri", alarm.alarmSoundUri)
                putExtra("alarm_volume", alarm.alarmVolume)
                putExtra("smooth_wake_repeat_count", alarm.smoothWakeRepeatCount)
                putExtra("smooth_wake_repeat_interval", alarm.smoothWakeRepeatInterval)
                putExtra("snooze_enabled", alarm.snoozeEnabled)
                putExtra("snooze_duration", alarm.snoozeDuration)
            }
            context.startForegroundService(serviceIntent)

            // If this alarm repeats on specific days, schedule the next occurrence
            if (alarm.isEnabled && alarm.repeatDays.isNotEmpty()) {
                AlarmScheduler.rescheduleForNextDay(context, alarm)
            }
        }
    }
}
