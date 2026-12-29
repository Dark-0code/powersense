# PowerSense Android prototype

Native Java Android app for the PowerSense Arduino Nano / ACS712 project. Reads newline-delimited AC RMS amperes via Bluetooth Classic SPP (HC-05 / HC-06) or BLE UART notifications.

## Try it
1. Keep the mains side disconnected until you have a safe, rated setup.
2. For Classic, pair the module through Android Settings. For BLE, choose Bluetooth LE and scan for the module inside PowerSense. On Android 8-11, scanning requires Location permission and Location enabled.
3. Disconnect Serial Bluetooth Terminal so the module is not occupied by another connection.
4. Open PowerSense, allow Bluetooth/Nearby devices, choose Classic or LE, select the module. If a custom BLE UART profile is detected, select the receive/notify characteristic matching its terminal profile.
5. Live amperage, recent samples and raw serial lines appear. The app marks stale data and rejects nonnumeric error lines.

For BLE, the app subscribes to UART notifications/indications (HM-10/CC254x, Nordic UART and Microchip receive characteristics, plus custom selection). Proprietary credit-based UART protocols may need device-specific handling. Connection failures display actual Android status/errors.

The Arduino's hardware UART is configured at 9600 baud; the module's UART baud must match. The Android RFCOMM socket itself does not set UART baud.

## Build in VS Code
Requires Java 17, Android SDK platform 35, Android build-tools 35.0.0, and Gradle 8.9.
Set JAVA_HOME and ANDROID_HOME and run `gradle :app:assembleDebug` (or `gradlew.bat :app:assembleDebug` if wrapper is available).
APK: `app/build/outputs/apk/debug/app-debug.apk`.

The app shows current, not true power or energy cost. Cloud ingestion, account security and forecasting are planned next; this prototype does not send any data to the internet. No secrets are embedded in the app.
