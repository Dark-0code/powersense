// PowerSense - AC RMS current sender (classic Nano and ACS712-30A).
// Hardware UART: 9600 baud, one current reading in amperes per line.
// Use only a properly rated, enclosed, isolated sensing setup.
// Never connect socket voltage to a breadboard or Arduino.
// Disconnect the Bluetooth signal wires and external power before uploading.
#include <Arduino.h>
#include <math.h>

const uint8_t SENSOR_PIN = A0;
const float ADC_REFERENCE_V = 5.0f;
const float SENSOR_SENSITIVITY = 0.066f; // V/A for ACS712 30A
const float CURRENT_CAL = 1.0f;        // Adjust only against a trusted reference meter.
const float NOISE_RMS_A = 0.0f;        // Optional measured zero-current noise floor.
const uint16_t SAMPLE_COUNT = 800;
const uint32_t SAMPLE_INTERVAL_US = 500; // 400 ms, 20 cycles at 50 Hz.

void setup() {
  analogReference(DEFAULT);
  Serial.begin(9600);
  analogRead(SENSOR_PIN);
}

void loop() {
  int32_t sum = 0;
  uint32_t sumSq = 0;
  bool clipped = false;
  uint32_t start = micros();

  for (uint16_t i = 0; i < SAMPLE_COUNT; ++i) {
    uint32_t target = (uint32_t)i * SAMPLE_INTERVAL_US;
    while ((uint32_t)(micros() - start) < target) {}
    int raw = analogRead(SENSOR_PIN);
    if (raw <= 1 || raw >= 1022) clipped = true;
    int32_t centered = (int32_t)raw - 512;
    sum += centered;
    sumSq += (uint32_t)(centered * centered);
  }

  // Remove sensor DC offset, then compute RMS of the AC component.
  float mean = (float)sum / SAMPLE_COUNT;
  float variance = (float)sumSq / SAMPLE_COUNT - mean * mean;
  if (variance < 0.0f) variance = 0.0f;
  float rms = sqrtf(variance) * (ADC_REFERENCE_V / 1024.0f)
              / SENSOR_SENSITIVITY * CURRENT_CAL;
  float corrected = rms * rms - NOISE_RMS_A * NOISE_RMS_A;
  if (corrected < 0.0f) corrected = 0.0f;

  if (clipped) Serial.println(F("ERR:ADC_CLIP"));
  else Serial.println(sqrtf(corrected), 2);

  delay(100);
}
