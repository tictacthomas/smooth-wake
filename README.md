# AlarmClock App

A feature-rich Android alarm clock with **Smooth Wake** and **Repeat Alarm** built in Kotlin.

---

## Features

### 🌙 Smooth Wake
Plays a soft, few second gentle sound at a low volume to wake you up only if you are not in deep sleep

### 🔁 Repeat Alarm (Forced Snooze)
- Alarm auto-repeats a set number of times at a custom interval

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


