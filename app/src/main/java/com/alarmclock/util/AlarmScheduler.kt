package com.alarmclock.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.alarmclock.data.Alarm
import com.alarmclock.receiver.AlarmReceiver
import com.alarmclock.receiver.BedtimeReceiver
import com.alarmclock.receiver.SmoothWakeReceiver
import java.util.Calendar

object AlarmScheduler {

    fun scheduleAlarm(context: Context, alarm: Alarm) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerTime = getNextAlarmTime(alarm.hour, alarm.minute, alarm.repeatDays)

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra("alarm_id", alarm.id)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context, alarm.id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = context.packageManager
            .getLaunchIntentForPackage(context.packageName)
            ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }

        alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerTime, showIntent), pendingIntent)

        if (alarm.smoothWake) scheduleSmoothWakeAlarms(context, alarm, triggerTime)
        if (alarm.bedtimeEnabled) scheduleBedtimeReminder(context, alarm, triggerTime)
    }

    fun rescheduleForNextDay(context: Context, alarm: Alarm) {
        if (alarm.repeatDays.isEmpty()) return
        scheduleAlarm(context, alarm)
    }

    private fun scheduleSmoothWakeAlarms(context: Context, alarm: Alarm, alarmTriggerTime: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val count = alarm.smoothWakeRepeatCount.coerceIn(1, 20)
        val intervalMin = alarm.smoothWakeRepeatInterval.coerceIn(1, 60)
        for (i in 1..count) {
            val minutesBefore = intervalMin * i
            val trigger = alarmTriggerTime - minutesBefore * 60_000L
            if (trigger <= System.currentTimeMillis()) continue
            val reqCode = getSmoothWakeRequestCode(alarm.id, minutesBefore)
            val intent = Intent(context, SmoothWakeReceiver::class.java).apply {
                putExtra("alarm_id", alarm.id)
                putExtra("minutes_before", minutesBefore)
                putExtra("smooth_wake_sound_uri", alarm.smoothWakeSoundUri)
                putExtra("smooth_wake_volume", alarm.smoothWakeVolume)
            }
            val pi = PendingIntent.getBroadcast(context, reqCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            scheduleExact(alarmManager, trigger, pi)
        }
    }

    fun cancelAlarm(context: Context, alarm: Alarm) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(PendingIntent.getBroadcast(context, alarm.id,
            Intent(context, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        val maxMin = alarm.smoothWakeRepeatCount * alarm.smoothWakeRepeatInterval + 60
        for (m in 1..maxMin) {
            alarmManager.cancel(PendingIntent.getBroadcast(context,
                getSmoothWakeRequestCode(alarm.id, m),
                Intent(context, SmoothWakeReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        for (i in 0..2) {
            alarmManager.cancel(PendingIntent.getBroadcast(context, alarm.id + 9000 + i,
                Intent(context, BedtimeReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
    }

    fun scheduleRepeatAlarm(context: Context, alarm: Alarm, repeatIndex: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val trigger = System.currentTimeMillis() + alarm.repeatInterval * 60_000L
        val pi = PendingIntent.getBroadcast(context, getRepeatRequestCode(alarm.id, repeatIndex),
            Intent(context, AlarmReceiver::class.java).apply {
                putExtra("alarm_id", alarm.id); putExtra("repeat_index", repeatIndex)
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        scheduleExact(alarmManager, trigger, pi)
    }

    fun cancelRepeatAlarm(context: Context, alarmId: Int, repeatIndex: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(PendingIntent.getBroadcast(context, getRepeatRequestCode(alarmId, repeatIndex),
            Intent(context, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    fun cancelAllRepeatAlarms(context: Context, alarmId: Int, totalRepeats: Int) {
        for (i in 1..totalRepeats) cancelRepeatAlarm(context, alarmId, i)
    }

    private fun scheduleExact(alarmManager: AlarmManager, triggerTime: Long, pi: PendingIntent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (alarmManager.canScheduleExactAlarms())
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pi)
            else
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pi)
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pi)
        }
    }


    /**
     * Returns next trigger time applying per-day offsets.
     * repeatDays: comma-separated Calendar.DAY_OF_WEEK ints (empty = fire once)
     */
    /**
     * Parse repeatDayOffsets string "7,120|1,-70" into a map of dayOfWeek -> offsetMinutes.
     */
    fun parseOffsets(repeatDayOffsets: String): Map<Int, Int> {
        if (repeatDayOffsets.isBlank()) return emptyMap()
        return repeatDayOffsets.split("|").mapNotNull { entry ->
            val parts = entry.split(",")
            val day = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            val offset = parts.getOrNull(1)?.toIntOrNull() ?: 0
            day to offset
        }.toMap()
    }

    fun getNextAlarmTime(
        hour: Int, minute: Int,
        repeatDays: String = "",
        repeatDayOffsets: String = ""
    ): Long {
        val now = Calendar.getInstance()
        val offsets = parseOffsets(repeatDayOffsets)

        val days = if (repeatDays.isBlank()) emptySet()
            else repeatDays.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()

        if (days.isEmpty()) {
            // One-shot alarm, no day repeat
            val c = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            if (c.timeInMillis <= now.timeInMillis) c.add(Calendar.DAY_OF_YEAR, 1)
            return c.timeInMillis
        }

        // Find nearest upcoming occurrence, applying the per-day offset
        for (offsetDays in 0..7) {
            val check = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_YEAR, offsetDays)
            }
            val dow = check.get(Calendar.DAY_OF_WEEK)
            if (dow in days) {
                // Apply offset for this day
                val offsetMin = offsets[dow] ?: 0
                check.add(Calendar.MINUTE, offsetMin)
                if (check.timeInMillis > now.timeInMillis) return check.timeInMillis
            }
        }

        // Fallback
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, 1)
        }
        return c.timeInMillis
    }

    private fun scheduleBedtimeReminder(context: Context, alarm: Alarm, alarmTriggerTime: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val remindersStr = alarm.bedtimeReminders.ifBlank { "${alarm.bedtimeMinutesBefore},${alarm.bedtimeType}" }
        remindersStr.split("|").take(3).forEachIndexed { i, entry ->
            val parts = entry.split(",")
            val totalMin = parts.getOrNull(0)?.toIntOrNull() ?: 30
            val type = parts.getOrNull(1) ?: "notification"
            val trigger = alarmTriggerTime - totalMin * 60_000L
            if (trigger <= System.currentTimeMillis()) return@forEachIndexed
            val pi = PendingIntent.getBroadcast(context, alarm.id + 9000 + i,
                Intent(context, BedtimeReceiver::class.java).apply {
                    putExtra("alarm_id", alarm.id); putExtra("bedtime_type", type)
                    putExtra("alarm_hour", alarm.hour); putExtra("alarm_minute", alarm.minute)
                }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            scheduleExact(alarmManager, trigger, pi)
        }
    }

    private fun getSmoothWakeRequestCode(alarmId: Int, minutesBefore: Int) = alarmId * 1000 + minutesBefore
    private fun getRepeatRequestCode(alarmId: Int, repeatIndex: Int) = alarmId * 10000 + repeatIndex
}
