# PowerSense | Technical documentation

**Project owner:** Gideon Idoko Ojonugwa
**Project purpose:** Household energy awareness, especially for low-income households.
**Software status:** Android prototype with Bluetooth, on-device history, forecasting and trainable local appliance classifier; cloud deployment paused by the owner.
**Repository:** https://github.com/Dark-0code/powersense

## 1. Problem and scope

Households often cannot see how electrical loads vary throughout the day. PowerSense is an affordable monitoring prototype intended to make current measurements understandable, retain the readings, and support practical energy-management decisions. The sensor node streams AC RMS current into an Android app. The app displays it, maintains timestamped history, estimates energy and cost using clearly stated assumptions, and helps a user monitor a self-selected spending target.

This is monitoring and decision support rather than automatic power control. It does not switch appliances, diagnose electrical faults, prevent overloads, replace a utility meter, or certify any installation. True real power and billing accuracy require measurement of voltage and phase/power factor, calibration and a suitable meter.

## 2. System architecture

```mermaid
flowchart LR
    S[ACS712 30A sensor output] -->|Analog A0| N[Arduino Nano]
    N -->|9600 baud; RMS amps per line| B[Bluetooth UART module]
    B -->|Classic SPP or BLE UART| A[PowerSense Android]
    A --> D[(On-device SQLite)]
    D --> U[Overview / Usage / Manage / CSV]
    D --> M[On-device ML: AR-3 and k-NN]
    M --> A
    C[Optional cloud analytics source - paused]
```

- **Sensor and firmware:** Arduino Nano, 30 A ACS712, analog pin A0, hardware serial D0/D1 at 9600 baud. One newline-delimited numeric RMS current sample is normally emitted about twice per second.
- **Transport:** Bluetooth Classic SPP for HC-05/HC-06-style modules and BLE GATT UART for compatible BLE modules. Pair Classic modules in Android settings; BLE modules are discovered inside the application.
- **Android:** Native Java, Android 8.0 or later, permission handling, connection diagnostics, line framing, live chart, timestamped SQLite data, usage history, CSV export, configurable voltage, power factor, tariff, budget and reminder threshold, appliance reference profiles and locally trained machine-learning models.
- **Cloud:** `cloud/` contains a separate stateless Python Flask/Gunicorn API. It was designed to receive bounded recent readings and hourly aggregates on an explicit HTTPS request, perform current-based forecasting and matching, and return results without maintaining a server-side reading database. It is not deployed or used by the current local-AI Android build. The earlier Flask web application is preserved separately as the legacy analysis interface.

## 3. Hardware, electrical safety and low-voltage connections

| Component | Role |
|---|---|
| Classic Arduino Nano (ATmega328P) | ADC, RMS calculation and UART output |
| ACS712 30 A module | Current sensor analog output |
| Bluetooth serial converter | Compatible Classic SPP or BLE UART |
| USB power for development | Low-voltage firmware upload and bench checks |
| Rated isolation, enclosure, protection and qualified installation | Required for any mains-side measurement |

**Safety:** The household socket is hazardous mains voltage. Keep the socket/load side physically disconnected during breadboard assembly, uploading, debugging, or USB connection. Do not put mains conductors on a breadboard or connect them to the Arduino/USB ground. A sensor IC's isolation rating alone does not certify an inexpensive breakout, wiring or enclosure. Have an appropriately qualified person verify a correctly rated isolated, enclosed measurement system before any mains test. Use a rated reference instrument; do not place a multimeter's current terminals across a live wall socket.

The table covers only the sensor's isolated low-voltage logic side, with equipment unpowered when changing wiring:

| Module pin | Nano connection | Note |
|---|---|---|
| ACS712 OUT | A0 | Confirmed pin in this prototype |
| ACS712 low-voltage VCC | Regulated 5 V | 30 A sensor uses the 5 V supply |
| ACS712 low-voltage GND | GND | Common low-voltage reference |
| Bluetooth TX | D0 / RX | Cross UART transmit to receive |
| Bluetooth RX | D1 / TX | Use proper logic-level conversion if module input is 3.3 V |
| Bluetooth GND | GND | Common low-voltage ground |
| Bluetooth VCC | According to the exact breakout specification | Bare 3.3 V modules and regulated 5 V breakouts differ; do not assume |

Do not connect an unregulated battery to the 5 V rail or module. Disconnect Bluetooth D0/D1 signals during Nano firmware upload because the USB-to-serial adapter shares these pins.

## 4. Firmware and measurement design

Source: [firmware/PowerSense_AC/PowerSense_AC.ino](../firmware/PowerSense_AC/PowerSense_AC.ino). The 30 A ACS712 nominal sensitivity is 66 mV/A. Its analog output is centered near half its supply at zero current.

The Arduino samples 800 ADC readings at nominal 500 microsecond intervals (400 ms, approximately 20 cycles of 50 Hz or 24 cycles of 60 Hz). It computes the mean of the ADC readings, removes the DC offset, and calculates the RMS of the alternating component. The nominal ADC reference and nominal sensor sensitivity convert ADC variation into amperes. ADC clipping emits `ERR:ADC_CLIP` instead of pretending the measurement is valid.

For zero-mean AC current, the implemented calculation is:

```
variance = mean((adc - 512)^2) - mean(adc - 512)^2
current_RMS = sqrt(max(0, variance)) * (5.0 / 1024) / 0.066 * calibration
```

The firmware includes a configurable calibration factor and optional measured no-current noise-floor correction. With the mains/load side disconnected and USB-only power, the sensor OUT-to-GND DC voltage should be approximately half its supply. Sensor noise may produce small nonzero displayed values. Compare RMS readings against a properly rated calibrated reference in a safe setup before relying on them. A 30 A sensor on a 10-bit ADC has limited sensitivity to very small currents.

### Build and upload

1. Install the official Arduino IDE and Arduino AVR Boards package.
2. Open `firmware/PowerSense_AC/PowerSense_AC.ino`.
3. Disconnect mains/external power and Bluetooth TX/RX from D0/D1; connect USB only.
4. Select **Arduino Nano**, its actual COM/serial port, and the correct ATmega328P processor/bootloader. Some classic clones use the Old Bootloader setting.
5. Verify the sketch, then upload. Confirm the IDE reports success.
6. Unplug USB before reconnecting low-voltage sensor/module wiring. Reconnect USB only after verifying the logic-side setup. Keep mains disconnected.
7. For an initial safe test, verify serial output at 9600 baud with a terminal. Close that terminal before opening PowerSense.

## 5. Install and connect the Android app

1. Download the latest suitable Android APK from [GitHub releases](https://github.com/Dark-0code/powersense/releases). The testing APK is debug-signed; a signature mismatch may require uninstalling an older prototype. Export any existing data first, because uninstalling removes app-local history.
2. Open the application on an Android 8.0+ device and grant the requested Bluetooth permissions.
3. Ensure Kai Morich's Serial Bluetooth Terminal or any other existing serial connection is disconnected so only one client owns the UART module.
4. On Overview, tap **Connect** and select **Bluetooth Classic** or **Bluetooth LE**.
   - Classic: pair the module in Android Bluetooth Settings, then choose its paired entry.
   - LE: scan for nearby modules and select the correct one. Android 8–11 requires location permission and may require the device's location setting enabled for BLE scans; the app uses no location records.
5. BLE discovers GATT services and subscribes to the UART notification/indication characteristic. Common profiles supported include CC254x/HM-10, Nordic UART, Microchip transparent UART, and a manual custom receive-characteristic option. Other proprietary or credit-based profiles may need specialized support.
6. The live status should indicate receiving data and the current chart should update. The serial diagnostic view exposes raw lines and connection errors. If you receive `ERR:ADC_CLIP`, don't use that measurement.
7. Use **Disconnect** to end the connection. An interrupted stream is marked stale; the app does not fabricate missing readings.

## 6. Energy management and persistent data

Readings are locally stored in `powersense_readings.db` in an app-private SQLite table:

| Field | Meaning |
|---|---|
| t | Device timestamp in milliseconds |
| amps | AC RMS current in A |
| est_w | Estimated real power in W using current settings |
| kwh | Estimated energy for a short observed interval |
| seconds | Covered time for the interval |

The frontend estimates power as `P_est = I_RMS × V_nominal × PF_assumed`. This is not measured real power. `PF=1` gives an apparent-power-based upper-assumption estimate, not the actual watts of every device. The time integration uses consecutive valid readings (trapezoidal average); gaps over three seconds, invalid readings and reconnects are excluded. Energy in kWh is estimated power in W multiplied by covered seconds divided by 3,600,000.

The Overview screen shows current, estimated power, live chart, estimated energy/cost today, and monthly budget progress. Usage history offers today, seven-day and 30-day totals, latest hourly aggregates and CSV export. The chart displays recent populated hourly buckets; gaps do not count as electricity usage. Manage lets a user enter nominal voltage, an assumed power factor, their actual applicable tariff in NGN/kWh, their monthly cost goal, a current reminder threshold and named reference current profiles.

Enter the rate from the user's own utility tariff; the application has no authoritative live tariff feed. Estimates apply to the monitored load only. The cost summary uses the current configured tariff; setting changes affect the energy calculation of subsequent recordings, not already stored values. The reminder is informational, not a protective trip or safety alarm. App storage persists across normal restarts but may be lost on uninstall, clearing data or device loss. It is not a background service: reconnect to continue live sampling after a session ends. Export via Android's document picker to keep a portable CSV.

## 7. On-device machine learning and privacy


**Active implementation:** `android/app/src/main/java/com/powersense/mobile/LocalModels.java`. Version 0.3.0 performs inference on the phone and does not request Internet permission. It is not an LLM or a paid AI API. The app fits models to locally recorded samples and labeled appliance windows without sending them anywhere.

### Time-series forecasting

Recent samples are aggregated into a regular one-second time series. Missing seconds split the window; the system does not interpolate missing data. At least 30 consecutive one-second values are required. A regularized autoregressive linear model (AR-3) learns current from the preceding three observations. Feature values are standardized and ridge regularization stabilizes the least-squares fit. The implementation solves the four-variable normal equations with pivoting and does not depend on any third-party ML library.

A chronological 70/30 train-validation split compares the one-step mean absolute error of AR-3 with a last-observation persistence baseline. Only if the AR model beats the baseline by at least 2% is it selected and refit on the complete contiguous window; otherwise the honest persistence baseline is reported. Recursive forecasts produce a next-reading estimate and next-minute mean, with values clamped to a plausible nonnegative range. The Insights tab shows the selected method, validation MAE and baseline MAE. A conditional next-hour energy estimate assumes that the predicted average current continues; it is not a measured future bill. Tomorrow's coverage-adjusted historical baseline needs at least 18 monitored hours within a recent 24-hour window and is labeled as a baseline, not as learned daily forecasting.

### Trainable appliance classification

In Manage or Insights choose **Train an appliance**, then label a new, uninterrupted 20-second window of a known single monitored load. Keep the existing, safely rated measurement arrangement; never change live mains wiring for training. Examples are saved in app-private preferences as five feature values: mean, standard deviation, range, mean absolute successive difference and median RMS current. A training capture must contain fresh nonoverlapping data, with a measurable non-idle load.

The model is weighted k-nearest neighbors (k=3), with feature scaling learned from labeled examples and minimum scale floors to avoid exaggerating ADC noise. Labels need at least two independent windows each for at least two appliances. The classifier rejects ambiguous or distant examples rather than forcing a match. It presents a possible label and neighboring-example count, not a calibrated probability. Multiple simultaneous loads, similar device signatures and changing operating states can still be confused. Additional independent training windows improve the comparison set; higher-quality voltage/current waveforms and formal labeled testing would be needed for reliable aggregate nonintrusive load monitoring.

### Use the local intelligence

1. Connect to the sensor and collect at least 30 seconds of contiguous live readings.
2. Open **Insights → Run AI analysis**. Forecasts and recommendations are computed locally from saved readings. If history is too short, the app says so; sample results are never fabricated.
3. For appliance guesses, use **Train an appliance** twice or more for one known device with separate new windows and twice or more for a second known device. Use the same label spelling for each repeat example. Then rerun analysis while a trained device is the monitored load.
4. The app may return unknown/no reliable match. That is expected and safer than claiming an unsupported identity.

### Optional cloud implementation (not deployed)

The separate `cloud/analytics.py` Flask/Gunicorn API contains a tested exponential smoothing model, daily coverage checks, reference matching and recommendations. It is kept in source for future opt-in internet-based analytics. Hosting is paused at the owner's request. The current Android build runs offline AI, does not call this service, and does not include an Internet permission. A future deployment must be authenticated, rate-limited and secured; the existing legacy web endpoints should not be exposed as the mobile backend.

Local API tests, if exploring the optional backend on a development computer:

```bash
cd cloud
python -m unittest -v
```

## 8. Repository structure, build and test

```
powersense/
  firmware/PowerSense_AC/    Arduino RMS sender
  android/                  Java Android project, tests, previews
  cloud/                    Optional stateless forecast / matching service, unit tests
  docs/                     Technical documentation and prior web documentation
  .github/workflows/        Android build and signed debug APK publication
  app.py, ml_service.py, models.py, templates/   Original legacy web system
```

Android build prerequisites: JDK 17, Android SDK platform 35, build tools 35.0.0, Gradle 8.9. From the `android/` directory, run `gradlew.bat :app:assembleDebug` in Windows or `gradle :app:assembleDebug` using a configured Gradle environment. The APK is produced under `app/build/outputs/apk/debug/`. A GitHub Actions release workflow automatically builds and verifies the APK when an `android-v*` tag is pushed.

### Verified results and pending validation

| Check | Status |
|---|---|
| Arduino Nano firmware compilation, A0 RMS version | Passed; compilation reported 3924 bytes flash used, 200 bytes SRAM globals |
| Nano firmware upload | Owner reported Arduino IDE "Done uploading" |
| Low-voltage no-load reading | Owner observed approximately zero, sometimes 0.09 A; no-load noise not a loaded calibration |
| Serial parser | Passed fragmentation, CR/LF, numerical and invalid-data checks |
| Physical Android Bluetooth link and live readings (v0.1.2) | Owner confirmed connection and updating current; transport mode not independently recorded |
| Energy math tests | Passed known values, interval integration and gap exclusion |
| Cloud algorithm tests | Passed five cases: constant signal, missing/gapped samples, coverage, unknown appliance, invalid values |
| Android v0.2.1 | CI build and APK signature verification passed ([run](https://github.com/Dark-0code/powersense/actions/runs/52503724442)) |
| Local ML unit tests | Passed synthetic waveform AR-3 MAE 0.0161 A versus persistence 0.0861 A; verified baseline choice for constant data, classification of a labeled synthetic signature, rejection of unknown loads, and inadequate training handling. Not physical-sensor accuracy. |
| Android v0.3.0 | CI build, tests and APK signature verification passed ([run](https://github.com/Dark-0code/powersense/actions/runs/52504738081)); [download v0.3.0](https://github.com/Dark-0code/powersense/releases/tag/android-v0.3.0) |
| Polished interface on actual target phone | Pending the owner's installation and hands-on review |
| Accuracy under a known AC load | Pending safe calibrated reference test; no error percentage claimed |
| Phone-side ML against real labeled appliances | Pending the owner's training and physical-device tests; do not claim field prediction/classification accuracy |
| Online phone-to-cloud request | Not deployed at owner's request; local ML requires no Internet |

## 9. UI/UX and future work

The revised design adapts a clear report-oriented energy app layout: cool light surfaces, a navy consumption chart, compact report rows, readable values and bottom navigation. The v0.2.1 design preview illustrates the visual layout (prior to the local AI addition); its values are samples, not actual measurements or an emulator screenshot.

![Reference-inspired Android design preview](../android/PowerSense_UI_Design_Reference.png)

Priority improvements: validate and calibrate safely against a reference meter; extend data collection into a resilient permission-compliant foreground service; improve accuracy with actual voltage and power-factor measurement; train and evaluate device classifiers using labeled data; add secure account-based analytics if cloud hosting is enabled; establish stable production signing for persistent upgrades.

## 10. Contribution and references

PowerSense is Gideon Idoko Ojonugwa's existing project. He defined the household energy-management problem, assembled/rewired the Arduino and sensor/Bluetooth prototype, tested uploads and serial data, specified the mobile features, and confirmed live app readings on his device. The original Python analysis web repository predates the December mobile updates. The RMS firmware revision, native Android/BLE implementation, UI refactoring, CI, on-device ML and optional cloud analytics code and documentation were developed with AI coding assistance during this collaboration. The owner must review these descriptions for accuracy and identify any teammates, other tools or individual contribution percentages required by a school before submitting. Do not present AI-assisted work as independently written code.

- ACS712 30 A datasheet: https://www.allegromicro.com/-/media/files/datasheets/acs712-datasheet.ashx
- Android Bluetooth Classic and BLE APIs: https://developer.android.com/develop/connectivity/bluetooth
- Kai Morich's MIT-licensed simplified Bluetooth terminal references: https://github.com/kai-morich/SimpleBluetoothTerminal and https://github.com/kai-morich/SimpleBluetoothLeTerminal (see `android/THIRD_PARTY_NOTICES.md`).
- Visual design inspiration: Ileana Marcut / Creative Glue Lab, [Energy Management Mobile App](https://dribbble.com/shots/25445027-Energy-Management-Mobile-App). Original PowerSense assets and screen implementation are separate from the reference.
