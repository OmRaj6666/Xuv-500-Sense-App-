# New BlueSense XUV500 profile

Status: **verified static artifact evidence; needs-confirmation on hardware**.
Target APK: `com.contus.mahindra.xuv500` version 3.5/code 28, SHA-256
`ebaedc28da5ccc1d5f09d9f95f4c95762d97082cde9ea50f47c6b8e077f2ad06`.
REA 6.5.0 with pinned JADX headless 0.7.1 inspected the APK without running it.

## Bluetooth connection

The transport constant in `com.contus.mahindra.xuv500.utils.b` is SPP UUID
`00001101-0000-1000-8000-00805F9B34FB`. Its inner connection thread `b.a` calls
`createInsecureRfcommSocketToServiceRecord`. An IOException path tries the hidden
`createRfcommSocket(1)` method reflectively, but nothing reads from that socket and the
state never becomes connected, so the path is dead. Xuv 500 Sense does not use it;
see [current implementation and limits](live-integration.md).

`utils.a.a(Context)` obtains Android's HEADSET profile and inspects connected
devices, accepting the names `XUV500` or the `device_name_mahindra` resource value
`MAHINDRA`. These names are selection heuristics, not authenticated identities.
The source expects Android pairing/HFP connectivity; pairing success and current
Android behavior are untested. No BLE GATT path appears in this connection flow.

## Incoming envelope

`utils.n.a(byte[])`, overload 2 / DEX descriptor `([B)V`, subtracts decimal 80
from every received byte. Helpers join the resulting four-bit values in high,
then low order to form logical bytes. Thus incoming wire symbols are 0x50–0x5F.

| Logical byte offset | Meaning | Evidence |
| --- | --- | --- |
| 0 | Message identifier | Feature dispatch inspects first eight logical bits |
| 1 | Additive checksum | `utils.o.a(String[])`, overload 13 |
| 2 | Payload length N | Receive splitter reads nibble offsets 4 and 5 |
| 3 onward | N payload bytes | Receive size is `6 + 2*N` wire bytes |

Checksum: sum logical bytes at offsets 0 and 2 onward, retaining the low eight
bits; compare with byte 1. The original app calls this a CRC in some logging,
but the inspected routine is an additive checksum, not polynomial CRC-16.
The structural upper bound is 258 logical / 516 incoming wire bytes.

`utils.o.a(String)` constructs **outgoing raw nibbles** from bit strings, and the
socket write path passes them directly to `OutputStream.write`. The incoming
0x50 offset must not be assumed in the outgoing direction. `VehicleCommands` now
implements independent outgoing encoders for reviewed startup/media/HVAC commands.

There is no confirmed sync delimiter in this format. Xuv 500 Sense's
`NewBlueSenseStreamDecoder` supports fragments and concatenation. After a bad
symbol or checksum it slides forward one byte at a time until a frame has a valid
checksum and an ID/length the head unit is known to send. A partial frame is
given up when 1.5 seconds pass without the rest of it. These are defensive
design choices, not observed head-unit recovery behavior.

## Session and feature traces

The phone opens the session. Reviewed again on 29 December 2026; earlier versions of this
page wrongly said the app only reacts to the head unit.

| Step | Message (ID / payload) | Direction and timing |
| --- | --- | --- |
| Hello | 0 / `0` | Phone, 1.5 s after connecting from the home screen (0.1 s after Connect is tapped), 10 s from the background service |
| Accepted | 2 / `0` | Head unit. Only now does the original show "Connected" |
| Poll | 1 / `0`, or `1` while busy | Head unit, repeatedly |
| Configuration | 46 / `0 1 1 1 2 1` | Phone, on every poll and on returning to the home screen |
| Poll reply | 1 / `0` | Phone, 1 s after the poll |
| Open screen | 3 / screen number | Phone, 0.5 to 1 s after a screen opens |
| Goodbye | 0 / `1` | Phone, just before closing |
| Ended | 2 / `2` | Head unit |
| Refused | 4 / `4` | Head unit; the original closes the connection |

Screen numbers: 1 audio, 8 tyres, 11 climate, doors, lamps and others, 30 emergency call,
31 menus and settings. Three more are questions the audio screen asks after opening: 23 the
song title (source is USB, iPod or Bluetooth and no title came), 24 the station (source is
radio and no station came), both after 3 seconds, and 29 the six stored stations. That the head unit sends a
screen's readings only after this message is an inference from the code, not an observation.
A watch every 11 seconds marks data stale once nothing has arrived for 20 seconds.

Static dispatch in `utils.n.e(byte[])` includes:

| Logical message ID / length | Static consumer |
| --- | --- |
| 1 / 4 bytes | Poll/session state |
| 2 / 4 bytes | Hello accepted (0) or session ended (2) |
| 4 / 4 bytes | Refused (4) |
| 5 / 48 bytes | Vehicle configuration / identity fields |
| 6 / 10 bytes | Speed-related value |
| 7 / 4 bytes | Ignition on (1) or accessory (2) |
| 13 / 64 bytes | Doors, tyre warnings, service |
| 10 / 10 bytes | Fuel-economy fields and distance to empty |
| 19 / 15 bytes | Available media sources |
| 20 / 9 bytes | Playback / volume status |
| 21 / 4 bytes | Radio preset position |
| 23 / 64 bytes | Song information |
| Other length-based paths | TPMS, climate, lamps, EcoSense and emergency data |

Some handlers dispatch by length alone. These are static observations, not a
validated complete command catalogue. Units, masks, firmware-specific IDs,
unavailable values and variant-specific signals need captures. Identity fields
and location are sensitive; the replacement does not log or display those bytes.

## Meanings of the codes

Payload positions count from 0. Bit 0 is the lowest.

| Reading | Position | Meaning |
| --- | --- | --- |
| Doors (ID 13) | 2 | Bit 0 tailgate, 1 bonnet, 2 front left, 3 front right, 4 rear left, 5 rear right |
| High / low tyre pressure, high tyre temperature (ID 13) | 5 / 8 / 11 | Bit 0 front left, 1 front right, 2 rear right, 3 rear left, 4 spare |
| Service due (ID 13) | 52 | 1 or more |
| Automatic wipers / automatic lamps / park lamp (length 11) | 1 / 3 / 5 | 1 on, otherwise off |
| Outside temperature (length 11) | 7 to 10 | Sign and whole number, `46`, decimal digit |
| Tyres (length 50) | 1, 11, 21, 31, 41 | Pressure then temperature, for front left, front right, rear left, rear right, spare |
| Air direction (length 21) | 18 | 0 none, 1 face, 2 face and feet, 3 feet, 4 feet and windscreen, 5 windscreen |
| Units (length 2) | 1 | 0 metric, otherwise US |
| Stored stations (length 60) | 1 + 10i | Number of entry i (0 to 5); its name is the 8 characters from 2 + 10i |
| Source (ID 20) | 3 | 0 iPod, 1 USB, 2 AUX, 3 Bluetooth, 4 radio, 5 CD |
| Playback (ID 20) | 1 | 0 playing, 1 paused; for radio 5 sound on, 6 muted |
| Fan (length 21) | 5 | Level shown to the user plus 1 |
| Radio band (length 14) | 1 | 0 FM, 1 FM 1, 2 FM 2, 3 Auto FM, 4 AM, 5 AM 1, 6 AM 2, 7 Auto AM, 8 DRM, 9 DAB |

## Every control of the original

Read from the original's screens on 29 December 2026. `VehicleEngineTest` checks that each
control here sends exactly these bytes, written out by hand in the test.

| Control in the original | Message (ID / payload) |
| --- | --- |
| Play, pause, next, previous | 17 / `0`, `1`, `3`, `4` |
| Radio sound on, mute | 17 / `5`, `6` |
| Hold next, hold previous; letting go | 17 / `7`, `8`; then `0` |
| iPod, USB, AUX, Bluetooth, radio, CD | 18 / `0` to `5`. The original has no CD button |
| Volume | 21 / `0` to `30` |
| Station 1 to 6; store | 25 / `1` to `6`; 32 |
| Refresh, on the automatic bands only | 25 / `1` on FM, `0` on AM |
| Next band | 26 / `1` |
| Units: UK, US | 33 / `0 0`, `0 1` |
| AC, econ, recirculate, auto, rear | 36 / selector `0`, `1`, `4`, `6`, `8`, then `1` or `0` |
| Air direction | 36 / `7`, then `0` to `5` |
| Fan off; fan 1 to 7 | 36 / `5 0`; `2`, then level plus 1 |
| Temperature | 38 / two bytes of whole degrees, `46`, `0` or `5` |
| EcoSense reset | 44 / `1 1` |

Not real in the original, so not copied: a lounge light screen nothing opens, a brake pad
warning without a reading, a volume limit that is saved but never used. It has no automatic
crash message either.

## The hidden test screen

`TestActivity` exists in the original, but nothing opens it. Every half second it sends message 3
(open screen) with number 60: nibbles `00 03 04 00 00 01 03 0c`. The answer starts with `3c` and
is 158 bytes long. The screen reads from it the gear and suggested gear, engine speed and
temperature, oil pressure, battery voltage, brake pedal, fluid and wear, clutch, accelerator,
warning lamps, ESC, ABS and hill functions, seat belts, airbag lamp, fuel level, water in fuel,
air filter, odometer and parts of the vehicle number. It only reads. **Xuv 500 Sense asks for it since 0.6.0 (Car → Health), every
10 seconds, or faster while one of its screens is open. No car has answered yet.** The answer has
no units and no list of fault codes, so Xuv 500 Sense shows a meaning only after the owner compared it with
the dashboard. The bytes of the vehicle number are skipped: never decoded, shown or logged.

Byte positions in the unpacked answer (first byte 0, which is `3c`; the byte before each value is skipped;
the original prints every value as a plain number, so units and which code means "fault" are unknown):

| Byte | Reading | Byte | Reading | Byte | Reading |
|---|---|---|---|---|---|
| 4 | gear | 6 | engine temperature | 8 | brake pedal |
| 10-11 | engine speed | 13 | AC compressor | 15 | accelerator |
| 17 | clutch | 19 | oil pressure | 21 | engine lamp |
| 23 | system lamp | 25-45 | vehicle number, never read | 47-48 | engine on time |
| 50 | suggested gear | 52 | charge lamp | 54 | ESC |
| 56 | ABS | 58 | EBD | 60 | hill descent |
| 62 | hill hold | 64-65 | speed | 67 | torque management fault |
| 69 | ignition | 71 | brake fluid | 73, 75 | belts: passenger, driver |
| 77 | doors | 79 | brake vacuum | 81 | brake wear |
| 83-93, odd | six tyre warnings | 95 | remote key battery | 97-103, odd | tyres: FL, FR, RL, RR |
| 105 | battery voltage | 107 | steering lock fault | 109 | smart key battery |
| 111 | key outside | 113 | airbag lamp | 115 | crash |
| 117, 119 | automatic: gear, target | 121 | automatic fault | 123 | gear lever |
| 125-133, odd | AC, auto, blower, compressor, rear AC | 135 | air filter | 137-138 | average km/l |
| 140-141 | range | 143-144 | fuel level | 146 | low fuel |
| 148-149 | km/l now | 151 | service | 153 | water in fuel |
| 155-157 | odometer | | | | |

After the car confirms rear AC, the original asks the user to switch on the rear blower, which
has its own knob. Xuv 500 Sense says the same.

## Evidence anchors and coverage

- Package/manifest: `ev_ed97e968dc824a8449cf5040afff44907e05a992eeff2628baa8b442a3f7b64e`.
- Receive transformation and frame splitting, `utils.n.a([B)V`:
  `ev_b17566a73e66469b6dcaaefcd583f5a669440a2c11044ebaebe0058f2d7c6b73`.
- Additive checksum, `utils.o.a([Ljava/lang/String;)Z`:
  `ev_467ef1d4abf4a30ae1d6d36100a7370d94f294ce16f9d79c935be601402c6acc`.
- Connection class inventory, `utils.b.a`:
  `ev_4c8c704ee4a6daad42aad6300738c66dfc45b421d09b6654a078ba572574274d`.
- Connection constructor, `utils.b.a.<init>`:
  `ev_fdd1c90bbc520ed5b8a00a4e7b2a4a097f9b5de7d7ae7dedddcd073547324373`.
- Incoming references to receive decoder:
  `ev_74aef822d4290a5918525ea0352f8cd2701c6c9a8fd3922070faf2293ebe21ad`.

The package overview reports 2,095 top-level classes. Full export inventories
4,170 rows including inner classes, of which 527 are under the app namespace.
Java/resources export reports eight errors and forty warnings, with corresponding
Smali exported for inspection. All proprietary outputs stay in ignored private
folders. This is a whole-package static inventory/export and focused protocol
investigation, not complete runtime equivalence or recovery of original source.
