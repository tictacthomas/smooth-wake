package com.alarmclock.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.alarmclock.ui.AlarmRingActivity

class AlarmRingService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var storedAlarmId: Int = -1
    private var storedRepeatCount: Int = 4
    private var storedRepeatAlarm: Boolean = false
    private var storedSnoozeEnabled: Boolean = false
    private var storedSnoozeDuration: Int = 9
    private var storedAlarmId2: Int = -1
    // Stored so ACTION_OPEN_CANCEL_REPEATS can re-launch the activity
    private var storedRingIntent: Intent? = null

    companion object {
        const val CHANNEL_ID = "alarm_ring_channel"
        const val NOTIF_ID = 9001
        const val ACTION_STOP = "com.alarmclock.ACTION_STOP_ALARM"
        const val ACTION_DISMISS = "com.alarmclock.ACTION_DISMISS_ALARM"
        const val ACTION_SNOOZE  = "com.alarmclock.ACTION_SNOOZE_ALARM"

        /** Routes "Cancel Repeats" button through the service so we can
         *  cancel the notification before opening the alarm screen. */
        const val ACTION_OPEN_CANCEL_REPEATS = "com.alarmclock.ACTION_OPEN_CANCEL_REPEATS"

        fun stopAlarm(context: Context) {
            context.startService(Intent(context, AlarmRingService::class.java).apply {
                action = ACTION_STOP
            })
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        acquireWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_DISMISS -> {
                AlarmRingActivity.isDismissedFromNotification = true
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_SNOOZE -> {
                AlarmRingActivity.isDismissedFromNotification = true
                val duration = intent.getIntExtra("snooze_duration", storedSnoozeDuration)
                val alarmId  = intent.getIntExtra("alarm_id", storedAlarmId2)
                val triggerMs = System.currentTimeMillis() + duration * 60_000L
                val am = getSystemService(ALARM_SERVICE) as android.app.AlarmManager
                val snoozeIntent = Intent(this, com.alarmclock.receiver.AlarmReceiver::class.java).apply {
                    putExtra("alarm_id", alarmId); putExtra("repeat_index", 0)
                }
                val pi = PendingIntent.getBroadcast(this, alarmId + 20000, snoozeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, triggerMs, pi)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_OPEN_CANCEL_REPEATS -> {
                // Cancel the notification first, then bring the alarm screen forward
                val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(NOTIF_ID)
                storedRingIntent?.let { startActivity(it) }
                return START_NOT_STICKY
            }
        }

        // --- Normal alarm start ---
        val alarmId = intent?.getIntExtra("alarm_id", -1) ?: -1
        val alarmLabel = intent?.getStringExtra("alarm_label") ?: "Alarm"
        val alarmHour = intent?.getIntExtra("alarm_hour", 0) ?: 0
        val alarmMinute = intent?.getIntExtra("alarm_minute", 0) ?: 0
        val smoothWake = intent?.getBooleanExtra("smooth_wake", false) ?: false
        val smoothWakeRepeatCount = intent?.getIntExtra("smooth_wake_repeat_count", 4) ?: 4
        val smoothWakeRepeatInterval = intent?.getIntExtra("smooth_wake_repeat_interval", 10) ?: 10
        val repeatAlarm = intent?.getBooleanExtra("repeat_alarm", false) ?: false
        val repeatCount = intent?.getIntExtra("repeat_count", 4) ?: 4
        val repeatInterval = intent?.getIntExtra("repeat_interval", 10) ?: 10
        val repeatIndex = intent?.getIntExtra("repeat_index", 0) ?: 0
        val alarmSoundUri = intent?.getStringExtra("alarm_sound_uri") ?: ""
        val alarmVolume = intent?.getIntExtra("alarm_volume", 80) ?: 80

        val snoozeEnabled  = intent?.getBooleanExtra("snooze_enabled", false) ?: false
        val snoozeDuration = intent?.getIntExtra("snooze_duration", 9) ?: 9

        storedAlarmId = alarmId
        storedAlarmId2 = alarmId
        storedRepeatCount = repeatCount
        storedRepeatAlarm = repeatAlarm
        storedSnoozeEnabled = snoozeEnabled
        storedSnoozeDuration = snoozeDuration

        val ringIntent = Intent(this, AlarmRingActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("alarm_id", alarmId)
            putExtra("alarm_hour", alarmHour)
            putExtra("alarm_minute", alarmMinute)
            putExtra("alarm_label", alarmLabel)
            putExtra("smooth_wake", smoothWake)
            putExtra("smooth_wake_repeat_count", smoothWakeRepeatCount)
            putExtra("smooth_wake_repeat_interval", smoothWakeRepeatInterval)
            putExtra("repeat_alarm", repeatAlarm)
            putExtra("repeat_count", repeatCount)
            putExtra("repeat_interval", repeatInterval)
            putExtra("repeat_index", repeatIndex)
            putExtra("is_preview", intent?.getBooleanExtra("is_preview", false) ?: false)
            putExtra("math_challenge", intent?.getBooleanExtra("math_challenge", true) ?: true)
            putExtra("snooze_enabled", snoozeEnabled)
            putExtra("snooze_duration", snoozeDuration)
        }
        storedRingIntent = ringIntent

        val notification = buildNotification(alarmLabel, ringIntent, snoozeEnabled, snoozeDuration, alarmId)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        playAlarmSound(alarmSoundUri, alarmVolume)
        startActivity(ringIntent)

        return START_STICKY
    }

    private fun playAlarmSound(soundUriString: String = "", volumePct: Int = 80) {
        try {
            val alarmUri = if (soundUriString.isNotEmpty()) {
                android.net.Uri.parse(soundUriString)
            } else {
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            }

            // Set system alarm stream to max so setVolume() is the true user-configured
            // percentage rather than a fraction of whatever the system level happens to be
            val audioManager = getSystemService(android.content.Context.AUDIO_SERVICE)
                    as android.media.AudioManager
            val maxVol = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM)
            audioManager.setStreamVolume(android.media.AudioManager.STREAM_ALARM, maxVol, 0)

            val vol = volumePct.coerceIn(0, 100) / 100f
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmRingService, alarmUri)
                isLooping = true
                prepare()
                setVolume(vol, vol)
                start()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun buildNotification(
        label: String,
        ringIntent: Intent,
        snoozeEnabled: Boolean = false,
        snoozeDuration: Int = 9,
        alarmId: Int = -1
    ): Notification {

        val priority = if (AlarmRingActivity.isActive)
            NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_MAX

        // "Dismiss" button — stops alarm, activity finishes without scheduling next repeat
        val dismissPendingIntent = PendingIntent.getService(
            this, 0,
            Intent(this, AlarmRingService::class.java).apply { action = ACTION_DISMISS },
            PendingIntent.FLAG_IMMUTABLE
        )

        val fullScreenPendingIntent = PendingIntent.getActivity(
            this, 1, ringIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("⏰ Alarm")
            .setContentText(label)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setPriority(priority)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPendingIntent)

        if (snoozeEnabled) {
            val snoozePi = PendingIntent.getService(this, 2,
                Intent(this, AlarmRingService::class.java).apply {
                    action = ACTION_SNOOZE
                    putExtra("snooze_duration", snoozeDuration)
                    putExtra("alarm_id", alarmId)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            builder.addAction(android.R.drawable.ic_popup_sync, "Snooze ${snoozeDuration}m", snoozePi)
        }

        return builder.build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "Alarm Ring", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alarm ring notifications"
            setSound(null, null)
            enableVibration(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "AlarmClock:AlarmWakeLock"
        ).also { it.acquire(10 * 60 * 1000L) }
    }

    override fun onDestroy() {
        mediaPlayer?.apply { if (isPlaying) stop(); release() }
        mediaPlayer = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
