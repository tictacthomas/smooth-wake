# AlarmClock App

A feature-rich Android alarm clock with **Smooth Wake** and **Repeat Alarm** built in Kotlin.

---

## Features

### 🌙 Smooth Wake
Plays a soft, 2-second gentle sound (at ~15% volume) at:
- 40 minutes before alarm
- 30 minutes before alarm
- 20 minutes before alarm
- 10 minutes before alarm

The idea is to wake you naturally during light sleep phases before the full alarm fires.

### 🔁 Repeat Alarm (Forced Snooze)
- Alarm auto-repeats a set number of times at a custom interval
- To **cancel** the repeats early, you must solve a random math problem (e.g. "What is 38 + 17?")
- This makes it hard to cancel in a sleepy daze, but possible once alert

### Dismissing
- The alarm screen requires you to **hold** the dismiss button for **3 full seconds**
- Back button is disabled
- No accidental dismissals

---

## How to Build

### Prerequisites
- Android Studio Hedgehog or newer
- Android SDK 34

### Steps

1. **Open project** in Android Studio:
   - File → Open → select this `AlarmClock/` folder

2. **Sync Gradle** — Android Studio will prompt you; click "Sync Now"

3. **Generate Gradle wrapper** if needed:
   - In terminal: `gradle wrapper` or let Android Studio handle it

4. **Connect your phone**:
   - Enable USB Debugging: Settings → Developer Options → USB Debugging
   - Connect via USB and trust your computer on the phone

5. **Grant permissions** when prompted on first launch:
   - Post notifications
   - Exact alarm (takes you to settings — tap "Allow")

6. **Run**: Click the ▶ button in Android Studio

---

## Permissions Required

- `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` — for accurate alarm timing
- `WAKE_LOCK` — to wake screen when alarm fires
- `POST_NOTIFICATIONS` — for alarm notification on Android 13+
- `RECEIVE_BOOT_COMPLETED` — to reschedule alarms after phone restart
- `VIBRATE` — for haptic feedback
- `FOREGROUND_SERVICE` — to keep alarm running

---

## Usage

1. Tap **+** to add an alarm
2. Set time using the clock picker
3. Enable **Smooth Wake** to get pre-alarm gentle sounds
4. Enable **Repeat Alarm** and set how many times (e.g. 3) and interval (e.g. 5 min)
5. Tap **SAVE ALARM**
6. Tap an alarm card to edit it; **long press** to delete

---

## Testing Tips

- To test immediately: set the alarm 1-2 minutes in the future
- To test Smooth Wake: set alarm 41+ minutes away (smooth wake fires at -40, -30, -20, -10 min)
- To test Repeat Alarm: dismiss the alarm when it rings and watch it re-fire after your set interval
- To test Cancel Repeats: when the ring screen shows, tap "CANCEL REPEATS" and solve the math problem
