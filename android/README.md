# PowerSense Android

Native Java application for Bluetooth Classic SPP and BLE UART current monitoring. Android 8.0+, JDK 17, SDK platform 35, Gradle 8.9.

## Installation and connection

Download a debug APK from [GitHub Releases](https://github.com/Dark-0code/powersense/releases). Close other terminal apps before trying to connect. Grant Bluetooth permissions; choose Classic or LE, then choose the module. BLE scans nearby devices and subscribes to UART notifications for supported profiles. The serial diagnostic view provides raw lines and actual connection errors. Export the CSV first if an older debug signature requires uninstalling a prototype. Don't connect exposed mains equipment to a breadboard.

## Features

Overview: live current, estimated watts, live chart, daily energy/cost and monthly budget. Usage: timestamped SQLite history, today/7 days/30 days and CSV. Manage: editable assumptions, tariff, budget, reminders and named current profiles. Insights: on-device AR-3 ridge forecasting with chronological validation and weighted k-NN from labeled appliance examples. Cloud API source exists for future use, but latest Android build has no Internet permission.

## Build

```powershell
gradlew.bat :app:assembleDebug
```

Use the configured Android SDK and JDK; APK output is app/build/outputs/apk/debug/app-debug.apk. Tests cover serial parsing, estimation math, and local ML forecast/classification behavior. The CI workflow builds and verifies the APK before publishing a debug prerelease.

[Full technical documentation and connection guide](../docs/PROJECT_REPORT.md) · [BLE reference license](THIRD_PARTY_NOTICES.md)

To train, capture two nonoverlapping 20-second windows for each of two known single monitored appliances. After 30 contiguous one-second current samples, tap Run AI analysis in Insights. Unknown or ambiguous classifications are intentionally rejected.

The UI references the work of Creative Glue Lab (Ileana Marcut), not a copied visual asset. [Reference design](https://dribbble.com/shots/25445027-Energy-Management-Mobile-App).
