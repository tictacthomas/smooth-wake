package com.alarmclock.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.alarmclock.data.AlarmDatabase
import com.alarmclock.service.AlarmRingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BedtimeReceiver : BroadcastReceiver() {

    companion object {
        const val CHANNEL_ID = "bedtime_channel"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getIntExtra("alarm_id", -1)
        val bedtimeType = intent.getStringExtra("bedtime_type") ?: "notification"
        val alarmHour = intent.getIntExtra("alarm_hour", 0)
        val alarmMinute = intent.getIntExtra("alarm_minute", 0)

        if (bedtimeType == "alarm") {
            // Fire a full alarm ring for bedtime
            CoroutineScope(Dispatchers.IO).launch {
                val db = AlarmDatabase.getDatabase(context)
                val alarm = if (alarmId > 0) db.alarmDao().getAlarmById(alarmId) else null
                val serviceIntent = Intent(context, AlarmRingService::class.java).apply {
                    putExtra("alarm_id", -alarmId - 1000) // negative = bedtime, won't reschedule
                    putExtra("alarm_hour", alarmHour)
                    putExtra("alarm_minute", alarmMinute)
                    putExtra("alarm_label", "Bedtime reminder")
                    putExtra("smooth_wake", false)
                    putExtra("repeat_alarm", false)
                    putExtra("repeat_count", 0)
                    putExtra("repeat_interval", 0)
                    putExtra("repeat_index", 0)
                    putExtra("math_challenge", false)
                    putExtra("alarm_sound_uri", alarm?.alarmSoundUri ?: "")
                    putExtra("alarm_volume", alarm?.alarmVolume ?: 60)
                    putExtra("is_bedtime", true)
                }
                context.startForegroundService(serviceIntent)
            }
        } else {
            // Show a notification
            showBedtimeNotification(context, alarmId, alarmHour, alarmMinute)
        }
    }

    private fun showBedtimeNotification(context: Context, alarmId: Int, hour: Int, minute: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Bedtime Reminders",
                    NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Reminds you to sleep before your alarm"
                }
            )
        }

        val openIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pi = PendingIntent.getActivity(context, alarmId + 5000, openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val alarmTime = String.format("%02d:%02d", hour, minute)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("🌙 Bedtime reminder")
            .setContentText("Your alarm is set for $alarmTime — time to wind down")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        nm.notify(alarmId + 5000, notification)
    }
}
