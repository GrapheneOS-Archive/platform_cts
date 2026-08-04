# Android CTS Virtual Input Device & HID Testing Guide

This guide explains how Android Compatibility Test Suite (CTS) virtual HID hardware tests work, how to record descriptors and generate keycode mappings for new devices, how to add delays for probing scenarios, and how to debug test executions from the command line.

---

## 1. How Android CTS Virtual Input Device Testing Works

Android CTS tests HID hardware devices (gamepads, keyboards, mice, touchpads) without physical hardware using the **Virtual Input Device (`/dev/uhid`)** infrastructure.

### 1.1 End-to-End Architecture

```
+----------------+       +---------------------+       +---------------+       +---------------------+       +----------------------+
|  InputTestCase |       | VirtualInputDevice  |       |  Device.java  |       | Linux Kernel Driver |       | InputManagerService  |
|  (CTS Java)    |       |  (CTS Input Lib)    |       | (/dev/uhid)   |       |  (hid-nintendo.c)   |       | (Android Framework)  |
+-------+--------+       +----------+----------+       +-------+-------+       +----------+----------+       +----------+-----------+
        |                           |                          |                          |                             |
        | 1. new VirtualInputDevice |                          |                          |                             |
        |-------------------------->|                          |                          |                             |
        |                           | 2. Spawn 'hid' binary    |                          |                             |
        |                           |    pipe register.json    |                          |                             |
        |                           |------------------------->|                          |                             |
        |                           |                          | 3. Create /dev/uhid dev  |                             |
        |                           |                          |------------------------->|                             |
        |                           |                          |                          | 4. driver->probe() starts   |
        |                           |                          |                          |    (SPI flash / LED / IMU)  |
        |                           |                          |                          |---\                         |
        |                           |                          |                          |   |                         |
        |                           |                          | 5. UHID_OUTPUT (Subcmd)  |<--/                         |
        |                           |                          |<-------------------------|                             |
        |                           |                          | 6. Lookup in mOutputs    |                             |
        |                           |                          |---\                      |                             |
        |                           |                          |   |                      |                             |
        |                           |                          |<--/                      |                             |
        |                           |                          | 7. UHID_INPUT (Response) |                             |
        |                           |                          |------------------------->|                             |
        |                           |                          |                          | 8. Register input event dev |
        |                           |                          |                          |---------------------------->|
        |                           |                          |                          |                             | 9. onInputDeviceAdded()
        |                           | 10. Unblocks await(20s)  |                          |                             |<----------------------|
        |<--------------------------|                          |                          |                             |
        |                           |                          |                          |                             |
        | 11. sendReport(bytes)     |                          |                          |                             |
        |-------------------------->| 12. Send UHID_INPUT                                 |                             |
        |                           |---------------------------------------------------->|                             |
        |                           |                          |                          | 13. Deliver EV_KEY/ABS      |
        |                           |                          |                          |---------------------------->|
        |                           |                          |                          |                             | 14. Emit MotionEvent/KeyEvent
        |<--------------------------------------------------------------------------------------------------------------|
```

### 1.2 Key Infrastructure Components

| Component | Path / Location | Purpose |
| :--- | :--- | :--- |
| **`InputTestCase.java`** | `cts/tests/tests/hardware/.../InputTestCase.java` | Base test class providing assertions (`assertReceivedKeyEvent`, `assertReceivedMotionEvent`). |
| **`VirtualInputDevice.java`** | `cts/libs/input/.../VirtualInputDevice.java` | Loads `register.json` raw resources, launches the on-device `hid` executable, pipes JSON commands over stdin, and awaits device registration. |
| **`Device.java`** | `frameworks/base/cmds/hid/.../Device.java` | On-device Java handler for `/dev/uhid`. Maps incoming kernel output reports (`UHID_OUTPUT`) to expected JSON responses (`mOutputs`). |
| **Linux HID Drivers** | `kernel/.../drivers/hid/` | Linux kernel HID subsystem (`hid-generic`, `hid-nintendo`, `hid-sony`). Executes `probe()`, parses descriptors, and creates `/dev/input/eventX` nodes. |

---

## 2. Generating Keycodes, Descriptor Mappings & `register.json`

To add a CTS test for a new HID device, you must record its HID Report Descriptor from a physical reference device and create a `register.json` file.

### 2.1 Recording a Physical Device (`getevent` & DebugFS)

1. **Connect Physical Device & Mount DebugFS:**
   Connect the controller to a rooted Android device (`adb root`):
   ```bash
   adb shell mount -t debugfs none /sys/kernel/debug
   adb shell ls /sys/kernel/debug/hid
   # Example directory: 0005:0B05:4500.000F (<bus>:<vid>:<pid>.<instance>)
   ```
2. **Extract the HID Report Descriptor:**
   Print the raw HID report descriptor bytes:
   ```bash
   adb shell cat /sys/kernel/debug/hid/<identifier>/rdesc
   ```
3. **Record Input & Output Reports:**
   Inspect live HID reports while pressing buttons or moving sticks:
   ```bash
   adb shell cat /sys/kernel/debug/hid/<identifier>/events
   ```
4. **Inspect Android Event Routing:**
   Verify Linux input event code mapping:
   ```bash
   adb shell getevent -l /dev/input/eventX
   ```

### 2.2 File Structure & Keycode Mappings

A `register.json` file defines the device registration attributes, HID descriptor, and expected kernel subcommand responses (`outputs`):

```json
{
  "id": 1,
  "command": "register",
  "name": "Example Custom Gamepad (Test)",
  "vid": 0x1234,
  "pid": 0x5678,
  "bus": "usb",
  "source": "KEYBOARD | GAMEPAD | JOYSTICK",
  "descriptor": [
    0x05, 0x01, 0x09, 0x05, 0xa1, 0x01, 0x85, 0x01, 0x09, 0x30, 0x09, 0x31,
    0x15, 0x00, 0x26, 0xff, 0x00, 0x75, 0x08, 0x95, 0x02, 0x81, 0x02, 0xc0
  ],
  "outputs": [
    {
      "description": "Probe Command -> Expected Response",
      "output": [0x01, 0x03, 0x00, 0x00, 0x10],
      "response": [0x21, 0x03, 0x00, 0x00, 0x10, 0x00, 0x42]
    }
  ]
}
```
---

## 3. Adding Delay for Probing Scenarios

When testing how kernel drivers handle asynchronous timing, slow hardware buses, or initialization latency during `probe()`, you can introduce controlled delays into the test execution.

### 3.1 Using the `"delay"` Command in Test Sequences

In addition to `"register"` and `"report"` commands, the virtual input JSON parser (`Event.java`) supports an explicit `"delay"` command. This pauses execution between registration and subsequent report generation to allow slow kernel probing to settle:

```json
{
  "id": 1,
  "command": "register",
  "name": "Slow Probing Gamepad (Test)",
  "vid": 0x1234,
  "pid": 0x5678,
  "descriptor": [0x05, 0x01, 0x09, 0x05, 0xa1, 0x01, 0xc0]
},
{
  "command": "delay",
  "duration": 1500
},
{
  "command": "report",
  "report": [0x01, 0x80, 0x7f]
}
```

### 3.2 Injecting Subcommand Processing Delays (`addDelay`)

When simulating hardware latency for specific kernel output reports (`UHID_OUTPUT`) during `probe()`, use `addDelay(int delay)` in `Device.java`. This defers when the mock response is sent back to `/dev/uhid`:

```java
// Inside Device.java -> DeviceCallback.onDeviceOutput()
public void onDeviceOutput(byte rtype, byte[] data) {
    ByteBuffer key = ByteBuffer.wrap(data);
    byte[] response = mOutputs.get(key);

    if (response != null) {
        // Simulating 500ms hardware latency for SPI / Firmware reads during probe
        if (data.length > 2 && data[0] == (byte) 0x80) {
            Log.i(TAG, "Injecting 500ms response delay for probe subcommand");
            addDelay(500);
        }

        Message msg = mHandler.obtainMessage(MSG_SEND_REPORT, response);
        msg.setAsynchronous(true);
        mHandler.sendMessageAtTime(msg, mTimeToSend);
    }
}
```

---

## 4. CLI Debugging

**UHID Logs:**

* Enable dynamic runtime tracing for `/dev/uhid` command payloads (`sendReport`, `UHID_OUTPUT`, `UHID_GET_REPORT`, `SET_REPORT`) including report size, ID, and data.
>```adb shell setprop log.tag.HidCommandDevice DEBUG```

* Observe `/dev/uhid` command tracing logs in a separate terminal.
> ```adb logcat HidCommandDevice:I *:S```

**Virtual HID Logs:**
* Enable dynamic runtime logging for virtual HID test case lifecycle events and registration progress.
> ```adb shell setprop log.tag.InputHidTestCase DEBUG```

* Observe virtual HID test case lifecycle logs in a separate terminal.
> ```adb logcat InputHidTestCase:I *:S```

**STDERR Logs:**
* View captured `stderr` logs from the on-device `hid` executable when device registration times out. Shows exact unmatched hex arrays (`Requested response for output [hex] is not found`) or retry counts (`was missing X times`).

**Verbose Logging:**
* Run a specific CTS input test case locally with maximum verbose logging.
> ```atest CtsHardwareTestCases:android.hardware.input.cts.tests.InputTestCase -- --test-arg com.android.tradefed.testtype.AndroidJUnitTest:log-level:VERBOSE```
