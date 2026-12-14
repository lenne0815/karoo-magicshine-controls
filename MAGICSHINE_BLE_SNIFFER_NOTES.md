# Magicshine BLE Sniffer Notes

## Preview test (1.2)

The separate BLE Sniffer replaces OFFICIAL BURST with PREVIEW CC. This is
a bench test, not the two-second ride action. Firmware support, duration and
effects on stored gears have not been verified. No Preview frame is sent by
the production app.

1. Record your custom modes and the remote's full cycle first. Use a lamp
   whose configuration you can restore. Point it away from people.
2. Disconnect the production and phone apps, connect the sniffer and verify
   the target address. Set a steady beam with the remote and mark the log.
3. Tap PREVIEW CC and confirm Send. The sniffer sends one low-beam blink
   request with brightness byte 20 and flag CC. It sends no follow-up OFF,
   ADD_UPDATE or reset. Do not rely on the light stopping by itself.
4. Note whether it blinks, whether the original beam returns, and what the
   remote does next. Mark the log again, disconnect and check the gear cycle
   after a power cycle. A write acknowledgement alone is not a successful test.
5. Turn the lamp off manually when finished. Do not use DRAIN as part of this
   experiment; it changes a stored gear.

Older sniffer builds still have the destructive A6 burst. Do not use it.

## Official app reinspection (2026-11-15)

See [the detailed source and packet audit](docs/magicshine-official-app-protocol.md).
Follow-up: downloaded newer `com.zhongben.magicshine` 1.2.6/code 107 from
APKPure, checked APK signatures and decompiled it. Its legacy EVO code still
uses A2/BB gear writes and the same B4 battery byte, displayed as a percentage.
Its richer VeloLink state/preview commands use a different GATT service absent
from our EVO survey; they are not confirmed usable by our lamp.
Important new evidence: production A2 frames use the official ADD_UPDATE flag
(BB), including OFF as a zero-brightness slot-1 write. PREVIEW (CC) exists as a
separate encoding but is not yet hardware-verified. This gives a second,
profile-mutation explanation for the remote's unexpected dark gear.

The official 1.2.91 app also distinguishes percentages from High/Middle/Low by
device name; earlier notes overstated its percentage-display behavior.
The full B4 capture has no changing data beyond the coarse battery byte.
The old OFFICIAL BURST contained A6, which deletes custom gears.

## FLASH and physical remote: report on 2026-11-15

A user supplied a Reddit screenshot reporting that after using the ride-field
FLASH, cycling steady modes with the physical remote includes an unexpected
off state. They also report entering that state when temporary FLASH ends after
steady lighting, but not when switching between flashing modes. Their follow-up
specifies double-pressing the remote's circle button to switch mode groups.
This is a reported hardware symptom, not yet reproduced locally.

Code inspection of v1.1 confirms that:

- FLASH snapshots local SharedPreferences via SharedLightState, not lamp state.
- Incoming notifications update battery and temperature only. Remote changes
  cannot refresh the saved beam, brightness or mode.
- If the saved state is OFF, restoration explicitly sends OFF even if the lamp
  was turned on independently. This can explain going dark after FLASH, but
  does not prove the cause of the additional off step in the remote's cycle.
- Temporary FLASH sends A2 BLITZ frames and restores steady light with another
  A2 preset frame. Whether these writes also alter the remote's configured
  mode slots is unconfirmed. Do not describe them as a verified temporary
  override of the lamp's configuration.

Next capture: record the configured steady/flashing slots and remote cycle
before FLASH, after FLASH, and after power cycling. Compare starting a mode in
our app against starting it with the remote. Capture every TX/RX frame, and test
both low/high beams and steady/flashing starting states. Check whether profile
queries return anything on the reporter's firmware; A5 produced no reply on
our previously tested EVO 1700 v1. Do not invent a state query or restoration
frame without evidence.

No Karoo was attached during this inspection. The Google Photos configuration
link in the screenshot could not be retrieved through the web tool. No
production commands or release were changed on the basis of this report.

### Single-field regression comparison

Compared commit de214d7 (before 1.0), v1.0 (e752082) and v1.1 (d6f0c55).
Both the single FLASH tile and the combined strip bind FlashLightAction,
which sends the same ACTION_FLASH intent without a layout-specific parameter.
The flash handler, restore function and callback are byte-for-byte unchanged
between 1.0 and 1.1. Restore is also unchanged from de214d7.

Version 1.1 changes field visibility handling, not the flash command sequence:
live FLASH and COMBINED fields both count toward the same connection lifetime;
editor previews and the standalone APP tile do not. Hiding the last lamp field
disconnects after 750 ms unless another lamp field appears or the app is active.
Version 1.0 disconnected immediately. Thus a page without any lamp field can
still interrupt FLASH, but there is no separate single-FLASH restoration path.

A relevant earlier change is in 1.0: service disconnect() now explicitly saves
SharedLightState.OFF. Previously it sent OFF to the lamp without clearing the
saved output state. After a service disconnect, turning the lamp on using the
remote leaves that saved OFF unchanged. FLASH then snapshots OFF and sends OFF
on restoration. This is a concrete code path consistent with the report that
the problem did not happen previously, but it has not been established as the
reporter's actual sequence. It affects both layouts.

Simply removing the saved-OFF update would restore an inconsistent state after
disconnect, not provide remote-state synchronization. Confirm this sequence on
hardware before choosing a correction. This comparison was source-level only;
no new hardware test or release was performed.

## Production integration: version 1.0

- Production now sends only A4 (`DE06A400A2ED`) and A1 (`DE06A100A7ED`)
  for telemetry, immediately after connecting and every 30 seconds thereafter.
- The previous initialization mixed queries with A6, a steady-mode command,
  and OFF. Its delayed execution could overwrite a user command. That sequence
  is removed rather than reused for polling.
- Repeated identical B4 responses refresh freshness just like changed values.
  At each poll, values older than 90 seconds become unavailable.
- Each connection owns its polling/connection observer; disconnection cancels
  polling and repeating light commands. Telemetry never initiates a reconnect.
- Coarse battery mapping remains HIGH/MID/LOW for the measured 100/50/30 values.
  No new percentage or physical LED-range inference is made.

## Purpose

`magicshine-sniffer` is a separate diagnostic Karoo app. It connects directly to a
Magicshine M1-B0/M2-B0 lamp, sends known protocol requests, records every response
as full hex, and validates frame length, end marker, and XOR checksum.

It intentionally does not share state with the released control app. Only one app
may connect to the lamp during a capture.

## Build and package

- Gradle module: `magicshine-sniffer`
- Android package: `com.lenne0815.magicshinesniffer`
- Karoo extension ID: `karoo-magicshine-sniffer`
- Build task: `./gradlew :magicshine-sniffer:assembleDebug`
- Device log directory: `files/ble-sniffer/` inside the app sandbox

## Capture workflow

1. Stop or disable `com.lenne0815.karoomagicshine` and disconnect the official
   Magicshine phone app.
2. Open **Magicshine BLE Sniffer** on the Karoo.
3. Press **CONNECT** and wait for `READY notifications enabled`.
4. Press **MARK CURRENT** to mark the known physical battery state in the log.
5. Press **A4 CANDIDATE** once. Use **POLL A4** only for a controlled discharge
   test where the lamp remains on and its physical indicator is observed.
   **DRAIN 100%** sets the tested M2 output to full power, polls A4 every five
   seconds, and records A1/AB/AC support telemetry every minute until disconnect.
6. Use **SUPPORT SWEEP** to query A1, A4, A5, A9, AB, AC, and AD.
7. For read-only inspection, skip PREVIEW CC and DRAIN. Never use OFFICIAL
   BURST from older builds.
8. Pull the newest text file from the app's `files/ble-sniffer/` directory.
9. Re-enable the released control app after the sniffer disconnects.

## Capture on 2026-07-20

Device under test:

- Advertised name: `M2-B0 EVO_1700`
- Address shown by Android: `02:04:00:00:56:FF`
- Proprietary service: `FFE1`
- Notification/write characteristic: `FFE0`
- No standard BLE Battery Service (`180F` / `2A19`) is exposed.
- Reported firmware revision in the B1 response: `v1`

The A4 request and response were:

```text
TX DE06A400A2ED
RX DE13B40000000000640000000000000000C3ED
```

The response is structurally valid:

- Actual and declared length are both 19 bytes.
- The final marker is `ED`.
- The received and calculated XOR checksum are both `C3`.
- The B4 payload is `00 00 00 00 00 64 00 00 00 00 00 00 00 00`.

Repeating A4 by itself, in the support sweep, and after the official sequence
produced the exact same response. Therefore the production parser is reading the
captured byte correctly, but there is no evidence that payload byte 5 is a live
battery percentage. Naming `0x64` as 100% was based on a single official-app
capture that already displayed 100%, so that interpretation was circular.

### Controlled discharge test

The light remained on for ten minutes while A4 was polled every five seconds and
the full support sweep was sent every minute. All 135 valid B4 frames were
byte-for-byte identical:

```text
DE13B40000000000640000000000000000C3ED
```

During the same connection, the B1 temperature changed from 25 C (`0x19`) to
27 C (`0x1B`). This proves the device was returning live telemetry while the
supposed battery byte remained fixed. The complete capture is stored at
`.artifacts/magicshine-discharge-10min.txt` (SHA-256
`a51d370d17ad08b75ee0a433bf9d5687cdef9557082f13276d65cb983cb669c8`).

### Official app comparison

Magicshine Android app 1.2.91 was decompiled for protocol comparison. Its
`BatteryInfo` implementation sends A4 and reads `content[4]`, which is the same
B4 data byte that this project parsed. It has no second battery measurement.
The short initial capture stayed at 100; the subsequent full discharge changed
to 50 and 30. Reinspection of the UI in November confirmed that this app version
uses High/Middle/Low except for exact device names M2 and T2.

The official app also defines these read requests:

```text
A1 query info       DE06A100A7ED
A4 battery          DE06A400A2ED
A5 profiles         DE06A500A3ED
A9 endurance        DE06A900AFED
AB speed sensor     DE06AB00ADED
AC light sensor     DE06AC00AAED
AD product model    DE06AD00ABED
```

On the tested EVO 1700 firmware v1, A5 and A9 writes are accepted but produce no
notification response. A9 would contain hours, minutes, and brightness on devices
that implement it, but it cannot provide a runtime estimate on this firmware.

### GATT survey

The complete GATT database was inspected and all readable characteristics were
queried:

- `FFE0` is notify/read/write. A direct read only returned a stale command buffer,
  not independent telemetry.
- `FFE2` is notify/read/write but returned no data.
- `FEB3` with `FED4` through `FED8` is the PHY OTA service. Its readable values
  were empty or zero-filled and contained no changing battery data.
- No standard Battery Service (`180F`) or Battery Level characteristic (`2A19`)
  exists.

Other responses from the same capture:

```text
A1 -> DE0DB10000111703170101AEED
A6 -> DE07B70001B1ED
AB -> DE08BB0000FF4CED
AC -> DE08BC0000FF4BED
AD -> DE13BD0045564F5F3137303020000000008BED
mode write -> DE07B60001B0ED
```

The AD payload contains the ASCII device name `EVO_1700`. AB and AC both contain
`00 00 FF`; A6 and the mode write return short acknowledgements. None of these
responses exposes an obvious live percentage in this capture.

## Current conclusion

EVO 1700 firmware v1 does not expose an exact, continuously changing battery
percentage over its available BLE interface. B4 payload byte 5 is live battery
telemetry, but a complete discharge proves that it is heavily quantized. The
official 1.2.91 app supports coarse labels; percentage behavior differs by device
name and must not be generalized to every official app version. The
official A5/A9 reads, standard Battery Service, alternate readable GATT
characteristics, and other known query responses provide no better replacement.

The production app must not display B4 as a valid percentage for M2-B0/M2-BO
lights. Production now shows HIGH/MID/LOW for the confirmed 100/50/30 values,
and an unavailable indicator for unknown or missing values. Obtaining an exact
percentage or an estimate beyond these coarse labels would require one of the
following:

- a calibrated consumption estimator initialized after a confirmed full charge;
- different lamp firmware that implements changing B4 or BA data;
- hardware/firmware access to the lamp's battery-voltage ADC.

The lamp's power-button LED documents only three local battery ranges:

- green: 21-100%;
- red: 11-20%;
- flashing red: 1-10%.

These ranges explain why the lamp can warn the rider without exposing an exact
percentage. They cannot be mapped directly to A4: the complete BLE capture
returned 100, 50, and 30, not the documented LED range boundaries 100, 20, and
10. The power-button LED color at the A4 transitions was not remotely observable.

### Complete full-power discharge

A full-power discharge started at 10:04:32 and disconnected at 12:50:03 on
2026-07-20, for a total runtime of 2:45:30. A4 changed in discrete steps rather
than continuously:

```text
10:04:33.845 - 11:37:57.615  0x64  100 decimal  1,078 frames
11:38:02.756 - 11:52:00.088  0x32   50 decimal    162 frames
11:52:05.225 - 12:49:57.560  0x1E   30 decimal    669 frames
12:50:03.236                  BLE disconnected
```

All 1,909 B4 frames had valid length, end marker, and checksum. There were no
intermediate values or one-off outliers. AB and AC also remained fixed for all 160
support sweeps. A1 temperature rose from 28 C to a peak of 61 C, then declined to
30 C before shutdown; it did not provide battery information.

This disproves the initial `100/20/10` range-ceiling hypothesis. The only truthful
UI based on A4 is categorical, not a percentage. The production parser maps the
confirmed M2-B0/M2-BO values to `HIGH`, `MID`, and `LOW`; any unobserved value is
left unavailable rather than guessed.

Final capture: `.artifacts/magicshine-discharge-full-2026-07-20.txt`, 4,790 lines,
609,688 bytes, SHA-256
`1e5952b00c1c635190e873ff827687b4423d3e0a029cecb905544bd01fc46c94`.

Related implementation: [KarooFireFly](https://github.com/derstrassi/karoofirefly)
also sends A4 and reads the same B4 field, so it is not an independent source for
the battery percentage.
