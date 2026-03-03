package com.alarmclock.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.alarmclock.databinding.ActivityAlarmRingBinding
import com.alarmclock.service.AlarmRingService
import com.alarmclock.util.AlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.random.Random

class AlarmRingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAlarmRingBinding

    private var alarmId: Int = -1
    private var repeatAlarm: Boolean = false
    private var repeatCount: Int = 0
    private var repeatInterval: Int = 10
    private var currentRepeatIndex: Int = 0
    private var snoozeEnabled: Boolean = false
    private var snoozeDuration: Int = 9

    private var vibrator: Vibrator? = null

    private var mathAnswer: Int = 0
    private var isPreview: Boolean = false
    private var mathChallenge: Boolean = true
    private var cancelRepeatsTimer: CountDownTimer? = null

    companion object {
        var isActive = false

        /**
         * Set to true by AlarmRingService when the notification "Dismiss" button is tapped.
         * Checked in onResume so the activity closes itself even if it was backgrounded
         * when the notification action fired.
         */
        var isDismissedFromNotification = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
            WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        // Extend into display cutout (notch) area so nothing is clipped on lock screen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        // Make the content fill the entire screen behind status/nav bars
        window.decorView.systemUiVisibility = (
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        )

        binding = ActivityAlarmRingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        alarmId = intent.getIntExtra("alarm_id", -1)
        val hour = intent.getIntExtra("alarm_hour", 0)
        val minute = intent.getIntExtra("alarm_minute", 0)
        repeatAlarm = intent.getBooleanExtra("repeat_alarm", false)
        repeatCount = intent.getIntExtra("repeat_count", 4)
        repeatInterval = intent.getIntExtra("repeat_interval", 10)
        currentRepeatIndex = intent.getIntExtra("repeat_index", 0)
        isPreview = intent.getBooleanExtra("is_preview", false)
        mathChallenge = intent.getBooleanExtra("math_challenge", true)
        snoozeEnabled = intent.getBooleanExtra("snooze_enabled", false)
        snoozeDuration = intent.getIntExtra("snooze_duration", 9)
        val smoothWake = intent.getBooleanExtra("smooth_wake", false)
        val smoothWakeRepeatCount = intent.getIntExtra("smooth_wake_repeat_count", 4)
        val smoothWakeRepeatInterval = intent.getIntExtra("smooth_wake_repeat_interval", 10)

        binding.alarmTimeText.text = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)

        if (isPreview) {
            binding.previewBanner.visibility = View.VISIBLE
        } else {
            binding.previewBanner.visibility = View.GONE
        }
        binding.previewStopButton.visibility = View.GONE

        updateTimeRemaining(hour, minute)

        if (smoothWake) {
            binding.smoothWakeStatusText.text = "🌅 Smooth wake · x$smoothWakeRepeatCount · ${smoothWakeRepeatInterval}m"
            binding.smoothWakeStatusText.visibility = View.VISIBLE
        } else {
            binding.smoothWakeStatusText.visibility = View.GONE
        }

        if (repeatAlarm && currentRepeatIndex < repeatCount) {
            val remaining = repeatCount - currentRepeatIndex
            binding.repeatStatusText.text = "🔁 Repeating: $remaining more time${if (remaining != 1) "s" else ""} · Every ${repeatInterval}m"
            binding.repeatStatusText.visibility = View.VISIBLE
            binding.cancelRepeatsButton.visibility = View.VISIBLE
        } else {
            binding.repeatStatusText.visibility = View.GONE
            binding.cancelRepeatsButton.visibility = View.GONE
        }

        setupDismissButton()
        setupCancelRepeatsButton()
        setupSnoozeButton()
        setupPreviewStopButton()
        startVibration()
        updateCurrentTime()
    }

    override fun onResume() {
        super.onResume()
        isActive = true

        // If the notification "Dismiss" button was tapped while this activity was
        // backgrounded, finish now that the user is returning to the app.
        if (isDismissedFromNotification) {
            isDismissedFromNotification = false
            stopVibration()
            finish()
            return
        }

        // App is now in the foreground — dismiss the notification so it doesn't
        // linger in the shade while the alarm screen is already visible.
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        nm.cancel(AlarmRingService.NOTIF_ID)
    }

    override fun onPause() {
        super.onPause()
        isActive = false
    }

    override fun onDestroy() {
        stopVibration()
        super.onDestroy()
    }

    private fun updateTimeRemaining(alarmHour: Int, alarmMinute: Int) {
        val now = java.util.Calendar.getInstance()
        val nowMinutes = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE)
        val alarmMinutes = alarmHour * 60 + alarmMinute
        var diff = alarmMinutes - nowMinutes
        if (diff < -720) diff += 1440
        if (diff > 720) diff -= 1440

        val text = when {
            diff <= 0 && diff > -1 -> "Now"
            diff < 0 -> "${-diff}m ago"
            diff < 60 -> "In ${diff}m"
            else -> {
                val h = diff / 60
                val m = diff % 60
                if (m == 0) "In ${h}h" else "In ${h}h ${m}m"
            }
        }
        binding.timeRemainingText.text = text
        Handler(Looper.getMainLooper()).postDelayed({ updateTimeRemaining(alarmHour, alarmMinute) }, 30000)
    }

    private fun updateCurrentTime() {
        val cal = java.util.Calendar.getInstance()
        binding.currentTimeText.text = String.format(
            Locale.getDefault(), "%02d:%02d",
            cal.get(java.util.Calendar.HOUR_OF_DAY),
            cal.get(java.util.Calendar.MINUTE)
        )
        Handler(Looper.getMainLooper()).postDelayed({ updateCurrentTime() }, 30000)
    }

    private fun setupSnoozeButton() {
        if (snoozeEnabled) {
            binding.snoozeButton.text = "💤 SNOOZE ${snoozeDuration}m"
            binding.snoozeButton.visibility = View.VISIBLE
            binding.snoozeButton.setOnClickListener {
                if (isPreview) {
                    // In preview mode snooze just stops the preview
                    stopVibration()
                    AlarmRingService.stopAlarm(this)
                    finish()
                } else {
                    snoozeAlarm()
                }
            }
        } else {
            binding.snoozeButton.visibility = View.GONE
        }
    }

    private fun snoozeAlarm() {
        stopVibration()
        AlarmRingService.stopAlarm(this)
        // Schedule a one-shot alarm after snoozeDuration minutes
        val triggerMs = System.currentTimeMillis() + snoozeDuration * 60_000L
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val snoozeIntent = android.content.Intent(this, com.alarmclock.receiver.AlarmReceiver::class.java).apply {
            putExtra("alarm_id", alarmId)
            putExtra("repeat_index", 0)
        }
        val pi = android.app.PendingIntent.getBroadcast(this, alarmId + 20000, snoozeIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, triggerMs, pi)
        } else {
            alarmManager.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, triggerMs, pi)
        }
        android.widget.Toast.makeText(this, "Snoozed for ${snoozeDuration}m", android.widget.Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun setupDismissButton() {
        binding.holdDismissButton.text = "DISMISS"
        binding.dismissProgress.visibility = View.GONE
        binding.holdDismissButton.setOnClickListener { dismissAlarm() }
    }

    private fun startCancelHoldTimer() {
        binding.cancelRepeatsButton.text = "HOLD..."
        cancelRepeatsTimer = object : CountDownTimer(2000L, 50) {
            override fun onTick(millisUntilFinished: Long) {
                val pct = ((2000L - millisUntilFinished) * 100 / 2000L).toInt()
                binding.cancelRepeatsButton.alpha = 0.6f + 0.4f * pct / 100f
            }
            override fun onFinish() {
                binding.cancelRepeatsButton.alpha = 1f
                binding.cancelRepeatsButton.text = "CANCEL REPEATS"
                cancelAllRepeats()
            }
        }.start()
    }

    private fun stopCancelHoldTimer() {
        cancelRepeatsTimer?.cancel()
        cancelRepeatsTimer = null
        binding.cancelRepeatsButton.text = "CANCEL REPEATS"
        binding.cancelRepeatsButton.alpha = 1f
    }

    private fun dismissAlarm() {
        stopVibration()
        AlarmRingService.stopAlarm(this)

        if (!isPreview && repeatAlarm && currentRepeatIndex < repeatCount) {
            scheduleNextRepeat()
            showRepeatScheduledMessage()
        }

        if (isPreview) {
            Toast.makeText(this, "Preview ended", Toast.LENGTH_SHORT).show()
        }

        finish()
    }

    private fun scheduleNextRepeat() {
        val nextIndex = currentRepeatIndex + 1
        val prefs = getSharedPreferences("alarm_repeats", Context.MODE_PRIVATE)
        prefs.edit()
            .putInt("repeat_alarm_id_$alarmId", alarmId)
            .putInt("repeat_remaining_$alarmId", repeatCount - nextIndex + 1)
            .apply()

        CoroutineScope(Dispatchers.IO).launch {
            val db = com.alarmclock.data.AlarmDatabase.getDatabase(this@AlarmRingActivity)
            val alarm = db.alarmDao().getAlarmById(alarmId)
            if (alarm != null) {
                AlarmScheduler.scheduleRepeatAlarm(this@AlarmRingActivity, alarm, nextIndex)
            }
        }
    }

    private fun showRepeatScheduledMessage() {
        Toast.makeText(this, "⏰ Alarm repeating in ${repeatInterval} minute${if (repeatInterval != 1) "s" else ""}", Toast.LENGTH_LONG).show()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupCancelRepeatsButton() {
        if (mathChallenge) {
            binding.cancelRepeatsButton.setOnClickListener {
                showCancelRepeatsChallenge()
            }
        } else {
            binding.cancelRepeatsButton.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> { startCancelHoldTimer(); true }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { stopCancelHoldTimer(); true }
                    else -> false
                }
            }
        }
    }

    private fun showCancelRepeatsChallenge() {
        val a = Random.nextInt(15, 60)
        val b = Random.nextInt(8, 30)
        val ops = listOf('+', '-')
        val op = ops.random()
        mathAnswer = if (op == '+') a + b else a - b

        val problemText = "Solve to cancel repeats:\n\n$a $op $b = ?"

        val editText = android.widget.EditText(this).apply {
            hint = "Your answer"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
            textSize = 24f
            gravity = android.view.Gravity.CENTER
        }

        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(60, 20, 60, 20)
        }

        val problemView = android.widget.TextView(this).apply {
            text = problemText
            textSize = 22f
            gravity = android.view.Gravity.CENTER
            setPadding(0, 0, 0, 30)
        }
        container.addView(problemView)
        container.addView(editText)

        AlertDialog.Builder(this)
            .setTitle("Cancel Repeating Alarm?")
            .setView(container)
            .setPositiveButton("CONFIRM CANCEL") { dialog, _ ->
                val userAnswer = editText.text.toString().toIntOrNull()
                if (userAnswer == mathAnswer) {
                    cancelAllRepeats()
                    dialog.dismiss()
                } else {
                    Toast.makeText(this, "❌ Wrong answer! Try again.", Toast.LENGTH_SHORT).show()
                    binding.cancelRepeatsButton.animate()
                        .translationX(20f).setDuration(50)
                        .withEndAction {
                            binding.cancelRepeatsButton.animate()
                                .translationX(-20f).setDuration(50)
                                .withEndAction {
                                    binding.cancelRepeatsButton.animate()
                                        .translationX(0f).setDuration(50).start()
                                }.start()
                        }.start()
                }
            }
            .setNegativeButton("Go Back", null)
            .show()

        editText.requestFocus()
        editText.postDelayed({
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(editText, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }, 200)
    }

    private fun cancelAllRepeats() {
        CoroutineScope(Dispatchers.IO).launch {
            val db = com.alarmclock.data.AlarmDatabase.getDatabase(this@AlarmRingActivity)
            val alarm = db.alarmDao().getAlarmById(alarmId)
            if (alarm != null) {
                AlarmScheduler.cancelAllRepeatAlarms(this@AlarmRingActivity, alarmId, repeatCount)
            }
        }

        stopVibration()
        AlarmRingService.stopAlarm(this)
        Toast.makeText(this, "✅ All repeating alarms cancelled", Toast.LENGTH_LONG).show()
        finish()
    }

    private fun setupPreviewStopButton() {
        binding.previewStopButton.setOnClickListener {
            stopVibration()
            AlarmRingService.stopAlarm(this)
            Toast.makeText(this, "Preview stopped", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun startVibration() {
        val pattern = longArrayOf(0, 500, 500, 500, 500, 500)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibrator = vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(pattern, 0)
        }
    }

    private fun stopVibration() {
        vibrator?.cancel()
    }

    override fun onBackPressed() {
        Toast.makeText(this, "Hold the button to dismiss the alarm", Toast.LENGTH_SHORT).show()
    }
}
