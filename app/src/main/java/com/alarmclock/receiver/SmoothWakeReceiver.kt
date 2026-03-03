package com.alarmclock.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import com.alarmclock.data.AlarmDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmoothWakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getIntExtra("alarm_id", -1)
        // Direct sound_uri from preview takes priority
        val directUri = intent.getStringExtra("sound_uri")?.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) }
        val previewVolume = intent.getIntExtra("smooth_wake_volume", -1)

        if (directUri != null) {
            val vol = if (previewVolume >= 0) previewVolume else 35
            Handler(Looper.getMainLooper()).post { playSoftSound(context, directUri, vol) }
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            val alarm = if (alarmId > 0) {
                AlarmDatabase.getDatabase(context).alarmDao().getAlarmById(alarmId)
            } else null

            val uri = alarm?.smoothWakeSoundUri?.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val vol = alarm?.smoothWakeVolume ?: 35

            Handler(Looper.getMainLooper()).post {
                playSoftSound(context, uri, vol)
            }
        }
    }

    private fun playSoftSound(context: Context, uri: Uri, volumePct: Int) {
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

            // Normalize the system alarm stream to max so our setVolume() fraction
            // is the true percentage the user configured — unaffected by system level
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val prevVol = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)

            val vol = volumePct.coerceIn(0, 100) / 100f

            // USAGE_ALARM bypasses Do Not Disturb — same stream as the main alarm
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                setVolume(vol, vol)
                isLooping = false
                prepare()
                start()
            }

            Handler(Looper.getMainLooper()).postDelayed({
                try { player.apply { if (isPlaying) stop(); release() } } catch (_: Exception) {}
                // Restore original system alarm volume
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, prevVol, 0)
            }, 3000)

        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
