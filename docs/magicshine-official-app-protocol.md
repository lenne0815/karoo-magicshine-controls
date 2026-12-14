# Official Magicshine app: protocol inspection

Inspected 2026-11-15 to investigate temporary FLASH followed by unwanted OFF
and changes to the remote's steady-mode cycle. No lamp commands were sent.

## Evidence and scope

- Decompiled the existing Android APK, package `com.magic.zhuoapp`, version
  1.2.91 / code 91. SHA-256:
  `81b72f0bafb318edfff31e132f13db7ec0fbe3e7bdfcfd5a1efdf6bf113c740f`.
- Decompiled sources are kept locally, not committed, under
  `.artifacts/magicshine-official-source/zhuoapp/`. JADX reported eight errors
  across the APK; the protocol classes and receive dispatcher examined below
  contain decoded implementations, not unsupported-method placeholders.
- Rechecked the July 20 EVO 1700 v1 captures, including every full-discharge
  B4 frame. These are existing measurements, not a new remote-operation test.
- Read the manufacturer's
  [app manual](https://manuals.plus/m/0460cb880a248a9dc253cf326df3bd15237f8a1433092ec48768f454ef3f134c.pdf)
  (a third-party-hosted copy) and the
  [EVO 1700 manual linked by Magicshine](https://magicshine.com/cdn/shop/files/MS-EVO_1700.pdf?v=12015922240695849669).
  The app manual describes temperature, battery and custom lighting profiles,
  not a documented BLE API for the live state after remote operation.
- The [current Google Play listing](https://play.google.com/store/apps/details?id=com.zhongben.magicshine)
  is a different package, `com.zhongben.magicshine`. Its 1.2.6 binary was
  obtained and inspected in the follow-up below. Keep the two codebases'
  behavior separate. No official app was run against hardware in this review.

## Follow-up: newer Android app 1.2.6

Downloaded and decompiled on 2026-11-15:

- Package: `com.zhongben.magicshine`, version 1.2.6, code 107, min SDK 24,
  target SDK 36, checked from the base APK with Android aapt.
- Source: [APKPure 1.2.6 download page](https://apkpure.net/de/magicshine/com.zhongben.magicshine/download/1.2.6),
  which lists November 5, 2026. This is a mirror download, not a direct Play
  download, and is the newest release found during this search.
- Bundle: `.artifacts/Magicshine_1.2.6_apkpure.xapk`; SHA-256
  `4588e04d67cac663e154411fe6dbe501022df97906c3b05d10bc9b192f9a2df7`.
  Matches the hash published on the download page.
- Base APK SHA-256:
  `21f7f9a9c0077cbeae3924259aa48ede892d979ff44ec369f6637c7e3c207517`.
- Android apksigner verifies the base and both splits (arm64_v8a and xxhdpi).
  All three share signer SHA-256
  `b1f688f2d3d60e84178401e8b735e870e989e1ab1ede896fe50cdd9968c65c0e`.
  Signer SHA-1 `a68b59b486b7a3f51a65b1dc3e650cecea959142` matches the mirror
  listing. This establishes file integrity and mirror consistency, not an
  independent publisher identity check against a Play-installed copy.
- Decompiled with JADX 1.5.5 on the 93 server. It processed 8,849 classes and
  reported 28 errors, including some coroutine/UI methods. Relevant decoded
  command builders and receive branches are readable. Do not describe the
  entire APK as perfectly reconstructed source.
- App-owned sources copied to
  `.artifacts/magicshine-1.2.6-source/magicshine/`; extracted APKs in
  `.artifacts/magicshine-1.2.6-package/`. Nothing installed or executed on
  Android; no lamp commands sent.

### Legacy EVO command path

`ui/home/presenter/BleGetCommand.java` still builds DE-framed A1, A4, AB,
AC and AD queries. Its LampGroup builder emits A2 with slot = indexInAll + 1,
four channel triples, and AA for deletion or BB otherwise. This independently
supports the old app's interpretation of our commands as gear writes.
EliminateLampGroup emits A6 with 01EF, confirming the destructive reset.

This builder has no CC preview option. No A5/A9 query or B5/BA receive branch
was found in the examined legacy builder and dispatcher. The old PREVIEW
constant is therefore not promoted into a verified EVO solution by this app.

`ui/home/presenter/BlePresenter.onCharacteristicChanged()` handles B1, B4,
B7, BB, BC, BD, BE and BF for the legacy protocol. B1 supplies temperature,
type and firmware; BB/BC sensor states; BE/BF sensor-command acknowledgements;
B7 a clear-gear completion notification. No live beam/mode restoration path
was found in this branch.

**Battery difference:** the B4 branch takes hex substring(16,18), i.e. absolute
byte 8, parses it as an integer and unconditionally appends "%". Unlike the
old 1.2.91 app's device-dependent labels, this path will display our measured
100/50/30 values as percentages. It does not extract additional battery or
lamp-state bytes. This reconciles the user's percentage-display observation
with the old APK's High/Middle/Low code.

### Separate VeloLink protocol

The new app also contains `ble/velolink/`, with GET/SET properties for battery,
temperature, light switch, brightness and runtime mode. In VeloLinkSession's
received LIGHT properties, iid 1 updates lightOn, iid 3 brightnessPercent and
iid 4 runtimeLightModePwmStyle. This is real additional receive code, not just
unused names in a state model.

VeloLinkCommands.gearPreviewFrame builds a compound SET of group, color
temperature, brightness, mode and on/off. It uses TLVs with an AA frame header,
not the legacy A2/CC format. It is not evidence of timed automatic restoration.

The app selects this protocol by device type or the GATT service
`00000008-50D8-A2DC-4723-16028B388895`, with FF01/FF02 characteristics on
the same custom UUID base. Our recorded EVO 1700 GATT survey has FFE1/FFE0
instead and does not list that service. Thus there is no current evidence that
our EVO can use these richer state queries. Do not send VeloLink packets to
the legacy characteristic or assume a software update adds firmware support.

## Important: our A2 commands are profile writes

`cmd/BrightWrite.java` serializes A2 with status 01, then:

| Absolute byte offset (zero-based) | Meaning in the official serializer |
| --- | --- |
| 4 | `whitch`: gear/slot number, populated from `Gear.getNumber()` |
| 5-16 | Four channel triples: index/enable, mode, brightness |
| 17 | Operation flag |
| 18-19 | XOR checksum, ED terminator |

The flag mapping in `BrightWrite.flag()` is:

| Flag | Official name |
| --- | --- |
| BB | ADD_UPDATE |
| AA | DELETE |
| CC | PREVIEW |
| 00 | SCENE_START |
| FF | SCENE_END |

The control adapter and `data/Scene.java` use ADD_UPDATE for editing and
writing gear lists. All current production A2 presets/mode frames use BB,
including the OFF frame. Low-beam frames address slot 1; high-beam frames
address slot 2. These slot numbers are separate from the LED channel triples.
Both module-specific OFF builders produce the same slot-1 frame with channel
1 enabled, steady mode, brightness zero and ADD_UPDATE.

**Inference:** these writes can explain a new dark gear in the remote's cycle,
not merely a stale app display. The source establishes that we are using the
profile-editing encoding; persistence and the exact remote sequence still need
hardware confirmation. A saved local OFF state after disconnect is a separate,
confirmed software path that can cause FLASH to end with this zero-brightness
write.

PREVIEW is a promising alternative to investigate. No call site using PREVIEW
or the SCENE_START/SCENE_END flags was found in this APK's app sources.
Their names alone do not prove firmware support, persistence behavior, timeout,
or automatic restoration. Do not ship a BB-to-CC substitution as a verified fix.

### Destructive diagnostic command

`cmd/BrightAllDelete.java` serializes `DE07A601EF4FED`. It deletes all custom
gears. This is the exact A6 frame in the old sniffer's OFFICIAL BURST (removed in 1.2).
That burst is **not** a read-only query or a harmless connection initialization.
Do not replay it during state discovery; it can destroy a user's lamp setup.
Version 1.0 already removed it from the production connection sequence.

## What the app can receive

BaseModel separates the header/status from content: content starts at absolute
byte 4. Do not confuse the status byte with lamp on/off state.

| Request / response | Decoded fields | Evidence on our EVO 1700 v1 |
| --- | --- | --- |
| A1 / B1 | Temperature with separate sign; firmware version | Temperature changes; firmware value 1 |
| A4 / B4 | Temperature at content[2]*10 + content[3]; battery at content[4] | B4 temperature bytes stay zero; battery takes 100/50/30 |
| A5 / B5 | Gear/slot, four channel index/mode/brightness triples, total gear count | No response in recorded A5 tests |
| A9 / BA | Remaining hours, minutes and brightness | No response in recorded A9 tests |
| AB / BB | Sensor state (named speed sensor in code) | Constant 00 FF content |
| AC / BC | Light-sensor state | Constant 00 FF content |
| AD / BD | Model string | EVO_1700 |

`cmd/BrightRead.java` defines the B5 decoder, but `ble/ReceiveManager.java`
explicitly returns without processing B5. Thus its presence is evidence of a
profile-read protocol definition, not evidence of active remote synchronization.
The displayed gear list and profile selection come from app data objects.

The B4 handler copies only battery into the Light model; its temperature
decoder is not used there. Displayed temperature comes from B1 instead.
The A9 runtime screen is enabled only for exact device names M2 or T2 in
`FragmentLightControl.setEnduranceVisiable()`, not generically for EVO 1700.

The sensor replies are not the main lamp's on/off state. In the sensor decoders,
00 FF maps to state 0; UI code associates this with the sensor control. The app
manual identifies EVO 1700/M2-B0 as having neither smart sensor. Acknowledgements
B6/B7 likewise do not supply beam, mode or brightness in our recordings.

No decoded unsolicited remote-event or live-mode handler was found in the
examined receive dispatcher. This does not prove the firmware cannot send one.

## Battery: full payload audit

Rechecked `.artifacts/magicshine-discharge-full-2026-07-20.txt`:
1,909 B4 frames; all pass length, terminator and XOR validation.

| First log timestamp | Battery byte | Frame count |
| --- | --- | --- |
| 10:04:33.845 | 64 (100) | 1,078 |
| 11:38:02.756 | 32 (50) | 162 |
| 11:52:05.225 | 1E (30) | 669 |

Only absolute byte 8 and the checksum change. Absolute bytes 4-7 and 9-16 are
zero in every B4 reply. Absolute byte 3 (status) is also zero, including while
the lamp is on at full power. There is no changing voltage, current, runtime,
mode or second battery estimate in these recorded B4 bytes.

The ten-minute and initial query captures also contain no additional varying
B4 fields. The live-discharge copy duplicates the full capture; do not count
it as a second independent experiment. Constant full-power discharge does not
test whether any currently zero byte reacts to remote presses or mode changes.

**Correction to earlier notes:** in app 1.2.91,
`FragmentLightControl.initHeadData()` displays percentages only when realName
equals M2 or T2. Otherwise it displays High (>50), Middle (>30) or Low (<=30).
The parser's integer battery value does not by itself imply percentage display.
This supports the coarse-state interpretation, not the earlier blanket claim
that every official app version incorrectly presents EVO telemetry as percent.
It also does not identify the physical state-of-charge thresholds of our three
measured transitions; the lamp LED's published ranges are a separate indicator.

## Next hardware test

1. Record the existing lamp profile and complete remote cycle before changing
   anything. Do not use OFFICIAL BURST or A6.
2. Subscribe to notifications; query A1/A4/A5 while changing beam, brightness,
   on/off and steady/flashing groups using only the remote. Compare all bytes,
   including response status, not only the known battery field.
3. Test the A2 PREVIEW encoding on a controlled setup; verify its immediate
   effect, subsequent remote cycle, disconnect and power-cycle behavior.
   Do not assume it restores automatically or introduce guessed end commands.
4. Compare our current FLASH sequence with preview only after recording a
   recoverable baseline. Check both live output restoration and whether a
   zero-brightness slot remains in the remote's cycle.

Production behavior was not changed and no release was published in this
investigation. The findings justify a targeted test, not a promise that the
lamp's current state is already readable.
