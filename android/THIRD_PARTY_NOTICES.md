# Bluetooth reference and license

PowerSense's receive-only transport is informed by Kai Morich's public example projects:
- https://github.com/kai-morich/SimpleBluetoothTerminal
- https://github.com/kai-morich/SimpleBluetoothLeTerminal

These are MIT-licensed simplified examples, not the closed Play Store binary. PowerSense implements its own UI, source and state handling. The BLE UART service/characteristic mappings are adapted from the BLE example. We support Classic SPP, CC254x/HM-10, Nordic UART and Microchip transparent UART receive notifications, and user-selectable custom notification characteristics. Credit-based protocols may require further device-specific flow control.

MIT License

Copyright (c) 2019 Kai Morich

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
