# PowerSense

A household energy-monitoring prototype by Gideon Idoko Ojonugwa. PowerSense combines an Arduino Nano, ACS712 30 A current sensor, Bluetooth serial connectivity, and a native Android app to help people understand electricity usage and manage estimated spending.

[Download PowerSense Android v0.3.0](https://github.com/Dark-0code/powersense/releases/download/android-v0.3.0/PowerSense.apk) · [Full technical documentation](docs/PROJECT_REPORT.md) · [PDF report](docs/PowerSense_Technical_Report.pdf) · [Firmware](firmware/PowerSense_AC/PowerSense_AC.ino)

![PowerSense mobile UI design preview, using illustrative values](android/PowerSense_UI_Design_Reference.png)

*Design preview, not live sensor measurements or emulator screenshots.*

## Features

- Live AC RMS current and estimated power with a streaming graph; Bluetooth Classic SPP and BLE UART.
- Persistent timestamped SQLite history, today/7-day/30-day views, monitored time and CSV export.
- Estimated energy and electricity cost from user-configured voltage, power factor and tariff; spending budget and current reminders.
- **On-device machine learning:** AR-3 ridge autoregression validated against persistence, and weighted k-nearest-neighbor classification trained on owner-labeled appliance windows. No Internet permission or AI API key. Optional cloud source is retained; hosting is paused.
- GitHub Actions build, signature verification and debug APK release pipeline.

PowerSense is a monitoring and educational prototype, not a certified electricity meter or protective device. Do not connect wall-socket voltage to a breadboard or Arduino. See the safety and low-voltage connection steps in the technical documentation.

## Quick start

1. Install Arduino IDE and Arduino AVR Boards. Open `firmware/PowerSense_AC/PowerSense_AC.ino` for the ACS712 30 A module on analog pin A0, 9600 baud UART.
2. **Keep mains and external power disconnected.** Disconnect Bluetooth D0/D1 signals before uploading; select Arduino Nano and its actual COM port and bootloader.
3. Install [the APK](https://github.com/Dark-0code/powersense/releases) on Android 8.0+. Export history before uninstalling a prior debug-signed build if signatures differ.
4. Disconnect other Bluetooth terminal apps, launch PowerSense and tap **Connect**. Choose Classic for paired SPP modules, or LE for nearby BLE UART modules. Grant Nearby devices permissions, select the module and check live data.
5. Use Manage to enter actual tariff and assumptions, Usage for saved data and CSV export. Collect 30 consecutive seconds, then tap Insights → Run AI analysis. Train at least two independent windows for each of two appliances to enable possible classifications. Cloud hosting is paused.

## Repository

| Directory | Purpose |
|---|---|
| [firmware/](firmware/) | Arduino RMS sender |
| [android/](android/) | Native Java Android app, tests, previews and attribution |
| [cloud/](cloud/) | Stateless optional internet analytics API and tests |
| [docs/](docs/) | Full technical report, connection instructions and archived web README |
| root Flask files | Original legacy power-log analysis web app |

The legacy web application is preserved. Its historic documentation is [here](docs/LEGACY_WEB_README.md); it is separate from the mobile cloud API.

## Verification and limitations

The owner confirmed v0.1.2 Bluetooth connection and live readings on a phone. Arduino compilation and upload, serial parser, energy calculations, and cloud-model unit tests passed. New interface hardware testing and calibrated loaded accuracy testing remain pending; no fabricated test measurements are provided. Energy/cost and appliance estimates are approximate. The local model tests passed on controlled synthetic data; real appliance training and validation remain pending. Cloud hosting is not active.

See [the detailed report](docs/PROJECT_REPORT.md) for architecture, formulas, setup, test evidence, AI-assisted-development disclosure and source acknowledgments.
