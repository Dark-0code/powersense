# PowerSense Android prototype

Native Java Android app for the PowerSense Arduino Nano / ACS712 project. Reads newline-delimited AC RMS amperes via Bluetooth Classic SPP (HC-05 / HC-06).

## Try it
1. Keep the mains side disconnected until you have a safe, rated setup.
2. Pair the module through Android Settings.
3. Disconnect Serial Bluetooth Terminal so the module is not occupied by another connection.
4. Open PowerSense, permit Nearby devices, select your paired module.
5. Live amperage, recent samples and raw serial lines appear. The app marks stale data and rejects nonnumeric error lines.

The Arduino's hardware UART is configured at 9600 baud; the module's UART baud must match. The Android RFCOMM socket itself does not set UART baud.

## Build in VS Code
Requires Java 17, Android SDK platform 35, Android build-tools 35.0.0, and Gradle 8.9.
Set JAVA_HOME and ANDROID_HOME and run `gradle :app:assembleDebug` (or `gradlew.bat :app:assembleDebug` if wrapper is available).
APK: `app/build/outputs/apk/debug/app-debug.apk`.

The app shows current, not true power or energy cost. Cloud ingestion, account security and forecasting are planned next; this prototype does not send any data to the internet. No secrets are embedded in the app.
