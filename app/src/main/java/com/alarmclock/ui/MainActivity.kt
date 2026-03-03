package com.alarmclock.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.alarmclock.R
import com.alarmclock.data.Alarm
import com.alarmclock.databinding.ActivityMainBinding
import com.alarmclock.databinding.ItemAlarmBinding
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: AlarmViewModel by viewModels()
    private lateinit var adapter: AlarmAdapter
    private val tickHandler = Handler(Looper.getMainLooper())
    private val tickRunnable: Runnable = object : Runnable {
        override fun run() {
            adapter.notifyDataSetChanged()
            tickHandler.postDelayed(this, 60_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)

        adapter = AlarmAdapter(
            onToggle = { alarm, enabled -> viewModel.toggleAlarm(alarm, enabled) },
            onEdit = { alarm ->
                val intent = Intent(this, AddAlarmActivity::class.java).apply {
                    putExtra("alarm_id", alarm.id)
                }
                startActivity(intent)
            },
            onDelete = { alarm ->
                AlertDialog.Builder(this)
                    .setTitle("Delete Alarm")
                    .setMessage("Delete alarm at %02d:%02d?".format(alarm.hour, alarm.minute))
                    .setPositiveButton("Delete") { _, _ -> viewModel.deleteAlarm(alarm) }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        )

        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        viewModel.allAlarms.observe(this) { alarms ->
            adapter.submitList(alarms)
            binding.emptyView.visibility = if (alarms.isEmpty()) View.VISIBLE else View.GONE
        }

        binding.fab.setOnClickListener {
            startActivity(Intent(this, AddAlarmActivity::class.java))
        }



        requestPermissions()
        checkExactAlarmPermission()
        checkFullScreenIntentPermission()
    }

    private fun requestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
            }
        }
    }

    private fun checkExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!alarmManager.canScheduleExactAlarms()) {
                AlertDialog.Builder(this)
                    .setTitle("Exact Alarm Permission Required")
                    .setMessage("For accurate alarm times, please grant exact alarm permission.")
                    .setPositiveButton("Grant") { _, _ ->
                        startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            data = Uri.parse("package:$packageName")
                        })
                    }
                    .setNegativeButton("Later", null)
                    .show()
            }
        }
    }

    private fun checkFullScreenIntentPermission() {
        // Android 14+ (API 34): USE_FULL_SCREEN_INTENT must be granted for non alarm/call apps.
        // Alarm apps get it auto-granted, but we check and prompt just in case.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (!notificationManager.canUseFullScreenIntent()) {
                AlertDialog.Builder(this)
                    .setTitle("Full Screen Alarm Permission")
                    .setMessage("To show the alarm over your lock screen, please grant the full screen notification permission.")
                    .setPositiveButton("Grant") { _, _ ->
                        startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                            data = Uri.parse("package:$packageName")
                        })
                    }
                    .setNegativeButton("Later", null)
                    .show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Refresh time-until labels every minute while the screen is visible
        tickHandler.post(tickRunnable)
    }

    override fun onPause() {
        super.onPause()
        tickHandler.removeCallbacks(tickRunnable)
    }
}

class AlarmAdapter(
    private val onToggle: (Alarm, Boolean) -> Unit,
    private val onEdit: (Alarm) -> Unit,
    private val onDelete: (Alarm) -> Unit
) : RecyclerView.Adapter<AlarmAdapter.ViewHolder>() {

    private var alarms = listOf<Alarm>()

    fun submitList(newList: List<Alarm>) {
        alarms = newList
        notifyDataSetChanged()
    }

    inner class ViewHolder(val binding: ItemAlarmBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemAlarmBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val alarm = alarms[position]
        with(holder.binding) {
            timeText.text = String.format(Locale.getDefault(), "%02d:%02d", alarm.hour, alarm.minute)
            // Time until alarm fires
            if (alarm.isEnabled) {
                val now = java.util.Calendar.getInstance()
                val target = java.util.Calendar.getInstance().apply {
                    set(java.util.Calendar.HOUR_OF_DAY, alarm.hour)
                    set(java.util.Calendar.MINUTE, alarm.minute)
                    set(java.util.Calendar.SECOND, 0)
                    if (timeInMillis <= now.timeInMillis) add(java.util.Calendar.DAY_OF_YEAR, 1)
                }
                val totalMin = ((target.timeInMillis - now.timeInMillis) / 60000).toInt()
                val hours = totalMin / 60
                val mins = totalMin % 60
                labelText.text = when {
                    hours == 0 -> "In ${mins}m"
                    mins == 0  -> "In ${hours}h"
                    else       -> "In ${hours}h ${mins}m"
                }
                labelText.visibility = View.VISIBLE
            } else {
                labelText.visibility = View.GONE
            }
            enableSwitch.isChecked = alarm.isEnabled

            // Smooth Wake badge
            if (alarm.smoothWake) {
                smoothWakeBadge.text = "🌙 Smooth Wake x${alarm.smoothWakeRepeatCount} ${alarm.smoothWakeRepeatInterval}m"
                smoothWakeBadge.visibility = View.VISIBLE
            } else {
                smoothWakeBadge.visibility = View.GONE
            }

            // Repeat badge
            if (alarm.repeatAlarm) {
                repeatBadge.text = "🔁 Repeat ×${alarm.repeatCount} ${alarm.repeatInterval}m"
                repeatBadge.visibility = View.VISIBLE
            } else {
                repeatBadge.visibility = View.GONE
            }

            // Days badge
            if (alarm.repeatDays.isNotEmpty()) {
                val days = alarm.repeatDays.split(",").mapNotNull { it.trim().toIntOrNull() }
                fun dayName(d: Int) = when (d) {
                    java.util.Calendar.MONDAY -> "Mon"; java.util.Calendar.TUESDAY -> "Tue"
                    java.util.Calendar.WEDNESDAY -> "Wed"; java.util.Calendar.THURSDAY -> "Thu"
                    java.util.Calendar.FRIDAY -> "Fri"; java.util.Calendar.SATURDAY -> "Sat"
                    java.util.Calendar.SUNDAY -> "Sun"; else -> "?"
                }
                val weekdays = setOf(java.util.Calendar.MONDAY, java.util.Calendar.TUESDAY,
                    java.util.Calendar.WEDNESDAY, java.util.Calendar.THURSDAY, java.util.Calendar.FRIDAY)
                val parts = mutableListOf<String>()
                val hasAllWeekdays = weekdays.all { it in days }
                if (hasAllWeekdays) {
                    parts.add("Weekdays")
                    days.filter { it !in weekdays }.forEach { parts.add(dayName(it)) }
                } else {
                    days.forEach { parts.add(dayName(it)) }
                }
                daysBadge.text = "📅 ${parts.joinToString(" · ")}"
                daysBadge.visibility = View.VISIBLE
            } else {
                daysBadge.visibility = View.GONE
            }

                        enableSwitch.setOnCheckedChangeListener(null)
            enableSwitch.isChecked = alarm.isEnabled
            enableSwitch.setOnCheckedChangeListener { _, checked ->
                onToggle(alarm, checked)
            }

            root.setOnClickListener { onEdit(alarm) }
            root.setOnLongClickListener { onDelete(alarm); true }
        }
    }

    override fun getItemCount() = alarms.size
}
