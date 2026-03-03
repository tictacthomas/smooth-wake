package com.alarmclock.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import androidx.appcompat.app.AlertDialog

data class SoundOption(val name: String, val uri: Uri)

object SoundPickerHelper {

    private var previewPlayer: MediaPlayer? = null

    fun getSoundOptions(context: Context): List<SoundOption> {
        val sounds = mutableListOf<SoundOption>()

        // Default alarm
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let {
            sounds.add(SoundOption("Default Alarm", it))
        }

        // All alarm ringtones
        val alarmManager = RingtoneManager(context).apply {
            setType(RingtoneManager.TYPE_ALARM)
        }
        val alarmCursor = alarmManager.cursor
        while (alarmCursor.moveToNext()) {
            val title = alarmCursor.getString(RingtoneManager.TITLE_COLUMN_INDEX)
            val uri = alarmManager.getRingtoneUri(alarmCursor.position)
            if (sounds.none { it.name == title }) {
                sounds.add(SoundOption(title, uri))
            }
        }
        alarmCursor.close()

        // Notification sounds
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let {
            sounds.add(SoundOption("Default Notification", it))
        }
        val notifManager = RingtoneManager(context).apply {
            setType(RingtoneManager.TYPE_NOTIFICATION)
        }
        val notifCursor = notifManager.cursor
        while (notifCursor.moveToNext()) {
            val title = notifCursor.getString(RingtoneManager.TITLE_COLUMN_INDEX)
            val uri = notifManager.getRingtoneUri(notifCursor.position)
            if (sounds.none { it.name == title }) {
                sounds.add(SoundOption(title, uri))
            }
        }
        notifCursor.close()

        return sounds
    }

    fun showPicker(
        context: Context,
        title: String,
        currentUri: String,
        onSelected: (SoundOption) -> Unit
    ) {
        val sounds = getSoundOptions(context)
        if (sounds.isEmpty()) return

        val names = sounds.map { it.name }.toTypedArray()
        val currentIndex = sounds.indexOfFirst { it.uri.toString() == currentUri }.coerceAtLeast(0)
        var selectedIndex = currentIndex

        AlertDialog.Builder(context)
            .setTitle(title)
            .setSingleChoiceItems(names, currentIndex) { _, which ->
                selectedIndex = which
                previewSound(context, sounds[which].uri)
            }
            .setPositiveButton("Select") { _, _ ->
                stopPreview()
                onSelected(sounds[selectedIndex])
            }
            .setNegativeButton("Cancel") { _, _ ->
                stopPreview()
            }
            .setOnDismissListener { stopPreview() }
            .show()
    }

    private fun previewSound(context: Context, uri: Uri) {
        stopPreview()
        try {
            previewPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = false
                prepare()
                start()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun stopPreview() {
        previewPlayer?.apply {
            if (isPlaying) stop()
            release()
        }
        previewPlayer = null
    }
}
