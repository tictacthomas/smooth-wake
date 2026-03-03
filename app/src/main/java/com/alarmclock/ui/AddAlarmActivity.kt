package com.alarmclock.ui

import android.media.RingtoneManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.RadioButton
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.alarmclock.data.Alarm
import com.alarmclock.data.AlarmDatabase
import com.alarmclock.databinding.ActivityAddAlarmBinding
import com.alarmclock.databinding.ItemBedtimeReminderBinding
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

class AddAlarmActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddAlarmBinding
    private val viewModel: AlarmViewModel by viewModels()
    private var existingAlarm: Alarm? = null

    private var selectedAlarmSoundUri: String = ""
    private var selectedAlarmSoundName: String = "Default Alarm"
    private var selectedSmoothWakeSoundUri: String = ""
    private var selectedSmoothWakeSoundName: String = "Default Notification"

    // Bedtime reminder rows (up to 3)
    private val reminderBindings = mutableListOf<ItemBedtimeReminderBinding>()

    private val dayButtons by lazy {
        listOf(
            binding.dayMon to Calendar.MONDAY,
            binding.dayTue to Calendar.TUESDAY,
            binding.dayWed to Calendar.WEDNESDAY,
            binding.dayThu to Calendar.THURSDAY,
            binding.dayFri to Calendar.FRIDAY,
            binding.daySat to Calendar.SATURDAY,
            binding.daySun to Calendar.SUNDAY
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddAlarmBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        selectedAlarmSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.toString() ?: ""
        selectedSmoothWakeSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.toString() ?: ""

        setupTimeInputs()
        setupSoundButtons()
        setupDayToggles()
        setupSwitches()

        val alarmId = intent.getIntExtra("alarm_id", -1)
        if (alarmId != -1) {
            lifecycleScope.launch {
                val alarm = AlarmDatabase.getDatabase(this@AddAlarmActivity).alarmDao().getAlarmById(alarmId)
                alarm?.let { loadAlarm(it) }
            }
            supportActionBar?.title = "Edit Alarm"
        } else {
            supportActionBar?.title = "New Alarm"
            val cal = Calendar.getInstance()
            binding.hourInput.setText(String.format(Locale.getDefault(), "%02d", cal.get(Calendar.HOUR_OF_DAY)))
            binding.minuteInput.setText(String.format(Locale.getDefault(), "%02d", cal.get(Calendar.MINUTE)))
            updateTimeUntil()
        }

        binding.saveButton.setOnClickListener { saveAlarm() }
        binding.previewAlarmButton.setOnClickListener { previewAlarm() }
        binding.previewSmoothWakeButton.setOnClickListener { previewSmoothWake() }
    }

    // ── Bedtime reminder rows ────────────────────────────────────────────────

    private fun addReminderRow(hours: Int = 0, minutes: Int = 30, type: String = "notification") {
        if (reminderBindings.size >= 3) return
        val rowBinding = ItemBedtimeReminderBinding.inflate(
            LayoutInflater.from(this), binding.bedtimeRemindersContainer, true
        )
        val index = reminderBindings.size
        rowBinding.reminderLabel.text = "Reminder ${index + 1}"
        rowBinding.reminderDivider.visibility = if (index == 0) View.GONE else View.VISIBLE
        rowBinding.hoursInput.setText(hours.toString())
        rowBinding.minutesInput.setText(minutes.toString())
        if (type == "alarm") rowBinding.typeAlarm.isChecked = true
        else rowBinding.typeNotification.isChecked = true

        rowBinding.removeButton.visibility = if (reminderBindings.size > 0) View.VISIBLE else View.GONE
        rowBinding.removeButton.setOnClickListener { removeReminderRow(rowBinding) }

        reminderBindings.add(rowBinding)
        updateAddButtonVisibility()
        updateRemoveButtonVisibility()
    }

    private fun removeReminderRow(rowBinding: ItemBedtimeReminderBinding) {
        binding.bedtimeRemindersContainer.removeView(rowBinding.root)
        reminderBindings.remove(rowBinding)
        // Re-label remaining rows
        reminderBindings.forEachIndexed { i, rb ->
            rb.reminderLabel.text = "Reminder ${i + 1}"
            rb.reminderDivider.visibility = if (i == 0) View.GONE else View.VISIBLE
        }
        updateAddButtonVisibility()
        updateRemoveButtonVisibility()
    }

    private fun updateAddButtonVisibility() {
        binding.addReminderButton.visibility = if (reminderBindings.size < 3) View.VISIBLE else View.GONE
    }

    private fun updateRemoveButtonVisibility() {
        reminderBindings.forEachIndexed { i, rb ->
            rb.removeButton.visibility = if (reminderBindings.size > 1) View.VISIBLE else View.GONE
        }
    }

    private fun getRemindersString(): String =
        reminderBindings.joinToString("|") { rb ->
            val h = rb.hoursInput.text?.toString()?.toIntOrNull()?.coerceIn(0, 23) ?: 0
            val m = rb.minutesInput.text?.toString()?.toIntOrNull()?.coerceIn(0, 59) ?: 30
            val totalMin = (h * 60 + m).coerceIn(1, 720)
            val type = if (rb.typeAlarm.isChecked) "alarm" else "notification"
            "$totalMin,$type"
        }

    private fun loadReminders(remindersStr: String) {
        binding.bedtimeRemindersContainer.removeAllViews()
        reminderBindings.clear()
        if (remindersStr.isBlank()) {
            addReminderRow()
            return
        }
        remindersStr.split("|").take(3).forEach { entry ->
            val parts = entry.split(",")
            val totalMin = parts.getOrNull(0)?.toIntOrNull() ?: 30
            val type = parts.getOrNull(1) ?: "notification"
            addReminderRow(totalMin / 60, totalMin % 60, type)
        }
    }

    // ── Day toggles ─────────────────────────────────────────────────────────

    private fun setupDayToggles() {
        for ((btn, _) in dayButtons) btn.setOnCheckedChangeListener { _, _ -> updateRepeatDaysHint() }
        updateRepeatDaysHint()

    }

    private fun getSelectedDays(): String =
        dayButtons.filter { (btn, _) -> btn.isChecked }.joinToString(",") { (_, day) -> day.toString() }

    private fun setSelectedDays(repeatDays: String) {
        val days = repeatDays.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        for ((btn, day) in dayButtons) btn.isChecked = day in days
    }

    private fun updateRepeatDaysHint() {
        val names = dayButtons.filter { (btn, _) -> btn.isChecked }.map { (_, day) ->
            when (day) {
                Calendar.MONDAY -> "Mon"; Calendar.TUESDAY -> "Tue"; Calendar.WEDNESDAY -> "Wed"
                Calendar.THURSDAY -> "Thu"; Calendar.FRIDAY -> "Fri"; Calendar.SATURDAY -> "Sat"
                Calendar.SUNDAY -> "Sun"; else -> ""
            }
        }
        binding.repeatDaysHint.text =
            if (names.isEmpty()) "No days selected — alarm fires once"
            else "Repeats every: ${names.joinToString(" · ")}"
    }

    // ── Switches ─────────────────────────────────────────────────────────────

    private fun setupSwitches() {
        binding.smoothWakeSwitch.setOnCheckedChangeListener { _, checked ->
            binding.smoothWakeSoundGroup.visibility = if (checked) View.VISIBLE else View.GONE
            updateTimeUntil()
        }
        binding.snoozeSwitch.setOnCheckedChangeListener { _, checked ->
            binding.snoozeOptionsGroup.visibility = if (checked) View.VISIBLE else View.GONE
            if (checked && binding.repeatAlarmSwitch.isChecked) {
                binding.repeatAlarmSwitch.isChecked = false
                Toast.makeText(this, "Snooze and Repeat can't both be on", Toast.LENGTH_SHORT).show()
            }
        }
        binding.repeatAlarmSwitch.setOnCheckedChangeListener { _, checked ->
            binding.repeatOptionsGroup.visibility = if (checked) View.VISIBLE else View.GONE
            if (checked && binding.snoozeSwitch.isChecked) {
                binding.snoozeSwitch.isChecked = false
                Toast.makeText(this, "Repeat and Snooze can't both be on", Toast.LENGTH_SHORT).show()
            }
            updateTimeUntil()
        }
        binding.bedtimeSwitch.setOnCheckedChangeListener { _, checked ->
            binding.bedtimeOptionsGroup.visibility = if (checked) View.VISIBLE else View.GONE
            if (checked && reminderBindings.isEmpty()) addReminderRow()
            updateTimeUntil()
        }
        binding.addReminderButton.setOnClickListener { addReminderRow() }
    }

    // ── Sound pickers ────────────────────────────────────────────────────────

    private fun setupSoundButtons() {
        binding.alarmSoundButton.setOnClickListener {
            SoundPickerHelper.showPicker(this, "Choose Alarm Sound", selectedAlarmSoundUri) { sound ->
                selectedAlarmSoundUri = sound.uri.toString()
                binding.alarmSoundName.text = sound.name
            }
        }
        binding.smoothWakeSoundButton.setOnClickListener {
            SoundPickerHelper.showPicker(this, "Choose Smooth Wake Sound", selectedSmoothWakeSoundUri) { sound ->
                selectedSmoothWakeSoundUri = sound.uri.toString()
                binding.smoothWakeSoundName.text = sound.name
            }
        }
    }

    // ── Time inputs ──────────────────────────────────────────────────────────

    private fun setupTimeInputs() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { updateTimeUntil() }
        }
        binding.hourInput.addTextChangedListener(watcher)
        binding.minuteInput.addTextChangedListener(watcher)
        binding.hourInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val h = s?.toString()?.toIntOrNull()
                if (s?.length == 2 && h != null && h in 0..23) {
                    binding.minuteInput.requestFocus(); binding.minuteInput.selectAll()
                }
                updateTimeUntil()
            }
        })
        listOf(
            binding.repeatCountInput, binding.repeatIntervalInput,
            binding.smoothWakeRepeatCountInput, binding.smoothWakeRepeatIntervalInput
        ).forEach { it.addTextChangedListener(watcher) }
    }

    private fun minutesToLabel(totalMin: Int, targetCal: Calendar): String {
        val h = totalMin / 60; val m = totalMin % 60
        val hhmm = String.format(Locale.getDefault(), "%02d:%02d",
            targetCal.get(Calendar.HOUR_OF_DAY), targetCal.get(Calendar.MINUTE))
        val t = when { h == 0 -> "in ${m}m"; m == 0 -> "in ${h}h"; else -> "in ${h}h ${m}m" }
        return "$t ($hhmm)"
    }

    private fun updateTimeUntil() {
        val h = binding.hourInput.text?.toString()?.toIntOrNull()
        val m = binding.minuteInput.text?.toString()?.toIntOrNull()
        if (h == null || m == null || h !in 0..23 || m !in 0..59) {
            binding.timeUntilText.text = ""; binding.lastRepeatText.text = ""; binding.firstSmoothWakeText.text = ""
            return
        }
        val now = Calendar.getInstance().apply {
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val alarmCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        val alarmMs = alarmCal.timeInMillis
        val alarmMin = ((alarmMs - now.timeInMillis) / 60000).toInt()
        binding.timeUntilText.text = "⏰ Alarm ${minutesToLabel(alarmMin, alarmCal)}"

        if (binding.repeatAlarmSwitch.isChecked) {
            val count = binding.repeatCountInput.text?.toString()?.toIntOrNull()?.coerceIn(1, 20) ?: 4
            val interval = binding.repeatIntervalInput.text?.toString()?.toIntOrNull()?.coerceIn(1, 60) ?: 10
            val lastMs = alarmMs + count.toLong() * interval * 60_000L
            val lastCal = Calendar.getInstance().apply { timeInMillis = lastMs }
            binding.lastRepeatText.text = "🔁 Last repeat ${minutesToLabel(((lastMs - now.timeInMillis) / 60000).toInt(), lastCal)}"
            binding.lastRepeatText.visibility = View.VISIBLE
        } else binding.lastRepeatText.visibility = View.GONE

        if (binding.smoothWakeSwitch.isChecked) {
            val swCount = binding.smoothWakeRepeatCountInput.text?.toString()?.toIntOrNull()?.coerceIn(1, 20) ?: 4
            val swInterval = binding.smoothWakeRepeatIntervalInput.text?.toString()?.toIntOrNull()?.coerceIn(1, 60) ?: 10
            val firstSwMs = alarmMs - swCount.toLong() * swInterval * 60_000L
            if (firstSwMs > now.timeInMillis) {
                val firstSwCal = Calendar.getInstance().apply { timeInMillis = firstSwMs }
                binding.firstSmoothWakeText.text = "🌙 First smooth wake ${minutesToLabel(((firstSwMs - now.timeInMillis) / 60000).toInt(), firstSwCal)}"
            } else binding.firstSmoothWakeText.text = "🌙 Smooth wake (already passed today)"
            binding.firstSmoothWakeText.visibility = View.VISIBLE
        } else binding.firstSmoothWakeText.visibility = View.GONE
    }

    // ── Preview ──────────────────────────────────────────────────────────────

    private fun previewAlarm() {
        val hour = binding.hourInput.text?.toString()?.toIntOrNull() ?: 0
        val minute = binding.minuteInput.text?.toString()?.toIntOrNull() ?: 0
        val alarmVolume = binding.alarmVolumeInput.text?.toString()?.toIntOrNull()?.coerceIn(0, 100) ?: 80
        val snoozeEnabled = binding.snoozeSwitch.isChecked
        val snoozeDuration = binding.snoozeDurationInput.text?.toString()?.toIntOrNull()?.coerceIn(1, 60) ?: 9
        startForegroundService(android.content.Intent(this, com.alarmclock.service.AlarmRingService::class.java).apply {
            putExtra("alarm_id", -99); putExtra("alarm_hour", hour); putExtra("alarm_minute", minute)
            putExtra("alarm_label", "Alarm"); putExtra("smooth_wake", false); putExtra("repeat_alarm", false)
            putExtra("repeat_count", 0); putExtra("repeat_interval", 0); putExtra("repeat_index", 0)
            putExtra("math_challenge", false); putExtra("alarm_sound_uri", selectedAlarmSoundUri)
            putExtra("alarm_volume", alarmVolume); putExtra("is_preview", true)
            putExtra("snooze_enabled", snoozeEnabled); putExtra("snooze_duration", snoozeDuration)
        })
    }

    private fun previewSmoothWake() {
        if (!binding.smoothWakeSwitch.isChecked) {
            Toast.makeText(this, "Enable Smooth Wake first", Toast.LENGTH_SHORT).show(); return
        }
        val smoothWakeVolume = binding.smoothWakeVolumeInput.text?.toString()?.toIntOrNull()?.coerceIn(0, 100) ?: 35
        Toast.makeText(this, "🌙 Playing smooth wake sound...", Toast.LENGTH_SHORT).show()
        sendBroadcast(android.content.Intent(this, com.alarmclock.receiver.SmoothWakeReceiver::class.java).apply {
            putExtra("alarm_id", -99); putExtra("minutes_before", 10)
            putExtra("sound_uri", selectedSmoothWakeSoundUri); putExtra("smooth_wake_volume", smoothWakeVolume)
        })
    }

    // ── Load / Save ──────────────────────────────────────────────────────────

    private fun loadAlarm(alarm: Alarm) {
        existingAlarm = alarm
        binding.hourInput.setText(String.format(Locale.getDefault(), "%02d", alarm.hour))
        binding.minuteInput.setText(String.format(Locale.getDefault(), "%02d", alarm.minute))
        binding.smoothWakeSwitch.isChecked = alarm.smoothWake
        binding.snoozeSwitch.isChecked = alarm.snoozeEnabled
        binding.repeatAlarmSwitch.isChecked = alarm.repeatAlarm
        binding.repeatCountInput.setText(alarm.repeatCount.toString())
        binding.repeatIntervalInput.setText(alarm.repeatInterval.toString())
        binding.mathChallengeSwitch.isChecked = alarm.mathChallenge
        binding.alarmVolumeInput.setText(alarm.alarmVolume.toString())
        binding.smoothWakeVolumeInput.setText(alarm.smoothWakeVolume.toString())
        binding.smoothWakeRepeatCountInput.setText(alarm.smoothWakeRepeatCount.toString())
        binding.smoothWakeRepeatIntervalInput.setText(alarm.smoothWakeRepeatInterval.toString())
        binding.snoozeDurationInput.setText(alarm.snoozeDuration.toString())
        binding.bedtimeSwitch.isChecked = alarm.bedtimeEnabled
        setSelectedDays(alarm.repeatDays)
        if (alarm.smoothWake) binding.smoothWakeSoundGroup.visibility = View.VISIBLE
        if (alarm.repeatAlarm) binding.repeatOptionsGroup.visibility = View.VISIBLE
        if (alarm.snoozeEnabled) binding.snoozeOptionsGroup.visibility = View.VISIBLE
        if (alarm.bedtimeEnabled) {
            binding.bedtimeOptionsGroup.visibility = View.VISIBLE
            // Load reminders: prefer new field, fall back to legacy single-reminder
            val remindersStr = alarm.bedtimeReminders.ifBlank {
                "${alarm.bedtimeMinutesBefore},${alarm.bedtimeType}"
            }
            loadReminders(remindersStr)
        }
        if (alarm.alarmSoundUri.isNotEmpty()) {
            selectedAlarmSoundUri = alarm.alarmSoundUri
            binding.alarmSoundName.text = RingtoneManager.getRingtone(this,
                android.net.Uri.parse(alarm.alarmSoundUri))?.getTitle(this) ?: "Custom"
        }
        if (alarm.smoothWakeSoundUri.isNotEmpty()) {
            selectedSmoothWakeSoundUri = alarm.smoothWakeSoundUri
            binding.smoothWakeSoundName.text = RingtoneManager.getRingtone(this,
                android.net.Uri.parse(alarm.smoothWakeSoundUri))?.getTitle(this) ?: "Custom"
        }
        updateTimeUntil()
    }

    private fun saveAlarm() {
        val hour = binding.hourInput.text?.toString()?.trim()?.toIntOrNull()
        val minute = binding.minuteInput.text?.toString()?.trim()?.toIntOrNull()
        if (hour == null || hour !in 0..23) { binding.hourInput.error = "0–23"; return }
        if (minute == null || minute !in 0..59) { binding.minuteInput.error = "0–59"; return }

        val smoothWake       = binding.smoothWakeSwitch.isChecked
        val snoozeEnabled    = binding.snoozeSwitch.isChecked
        val repeatAlarm      = binding.repeatAlarmSwitch.isChecked
        val bedtimeEnabled   = binding.bedtimeSwitch.isChecked
        val repeatCount      = binding.repeatCountInput.text?.toString()?.toIntOrNull()?.coerceIn(1, 20) ?: 4
        val repeatInterval   = binding.repeatIntervalInput.text?.toString()?.toIntOrNull()?.coerceIn(1, 60) ?: 10
        val mathChallenge    = binding.mathChallengeSwitch.isChecked
        val swRepeatCount    = binding.smoothWakeRepeatCountInput.text?.toString()?.toIntOrNull()?.coerceIn(1, 20) ?: 4
        val swRepeatInterval = binding.smoothWakeRepeatIntervalInput.text?.toString()?.toIntOrNull()?.coerceIn(1, 60) ?: 10
        val alarmVolume      = binding.alarmVolumeInput.text?.toString()?.toIntOrNull()?.coerceIn(0, 100) ?: 80
        val smoothWakeVolume = binding.smoothWakeVolumeInput.text?.toString()?.toIntOrNull()?.coerceIn(0, 100) ?: 35
        val snoozeDuration   = binding.snoozeDurationInput.text?.toString()?.toIntOrNull()?.coerceIn(1, 60) ?: 9
        val repeatDays       = getSelectedDays()
        val bedtimeReminders = if (bedtimeEnabled) getRemindersString() else ""

        val alarm = existingAlarm?.copy(
            hour = hour, minute = minute, label = "Alarm",
            smoothWake = smoothWake, repeatAlarm = repeatAlarm,
            repeatCount = repeatCount, repeatInterval = repeatInterval,
            mathChallenge = mathChallenge, alarmSoundUri = selectedAlarmSoundUri,
            smoothWakeSoundUri = selectedSmoothWakeSoundUri, alarmVolume = alarmVolume,
            smoothWakeVolume = smoothWakeVolume, smoothWakeRepeatCount = swRepeatCount,
            smoothWakeRepeatInterval = swRepeatInterval, repeatDays = repeatDays,
            snoozeEnabled = snoozeEnabled, snoozeDuration = snoozeDuration,
            bedtimeEnabled = bedtimeEnabled, bedtimeReminders = bedtimeReminders,
        ) ?: Alarm(
            hour = hour, minute = minute, label = "Alarm",
            smoothWake = smoothWake, repeatAlarm = repeatAlarm,
            repeatCount = repeatCount, repeatInterval = repeatInterval,
            mathChallenge = mathChallenge, alarmSoundUri = selectedAlarmSoundUri,
            smoothWakeSoundUri = selectedSmoothWakeSoundUri, alarmVolume = alarmVolume,
            smoothWakeVolume = smoothWakeVolume, smoothWakeRepeatCount = swRepeatCount,
            smoothWakeRepeatInterval = swRepeatInterval, repeatDays = repeatDays,
            snoozeEnabled = snoozeEnabled, snoozeDuration = snoozeDuration,
            bedtimeEnabled = bedtimeEnabled, bedtimeReminders = bedtimeReminders,
        )
        if (existingAlarm != null) viewModel.updateAlarm(alarm) else viewModel.addAlarm(alarm)
        Toast.makeText(this, "Alarm set for %02d:%02d".format(hour, minute), Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun onPause() { super.onPause(); SoundPickerHelper.stopPreview() }
    override fun onSupportNavigateUp(): Boolean { onBackPressedDispatcher.onBackPressed(); return true }
}
