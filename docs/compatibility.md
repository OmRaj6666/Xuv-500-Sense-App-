# Compatibility and feature matrix

One car is confirmed: the owner's 2018 XUV500 W7. On 29 December 2026 Xuv 500 Sense connected to it and
range, economy, doors, climate, media and EcoSense readings arrived. The day
after, playback, volume, source, temperature, fan, AC and third-row AC were filmed working from the
phone. Car health did not work there. Every other car is unconfirmed.

## Which XUV500 has what

The original app has no list of models. The car sends one configuration code, and 18 of the
app's screens show "Feature Not Available" when it is missing. Everything else depends on what
was built into the car. Sources: Mahindra's 2018 brochure for the April 2018 car; press
reports for the rest. "?" means no source says so for certain.

| Car | BlueSense | Climate control | Tyre sensors | EcoSense | Connected Apps |
| --- | --- | --- | --- | --- | --- |
| 2015 to early 2018: W4 | No | No | No | No | No |
| W6 | Yes | Yes | Reported without | Manual, from April 2017 | No |
| W8 | Yes | Yes | Yes | Manual, from April 2017 | No |
| W10 | Yes | Yes | Yes | Manual, from April 2017 | Yes |
| April 2018 on: W3 | No | No | No | No | No |
| W5 | No | No | No | No | No |
| **W7** | Yes | Yes | **No** | Manual | No |
| W9 | Yes | Yes | Yes | Manual | No |
| W11, W11 (O) | Yes | Yes | Yes | Manual | Yes |
| G AT | Yes | Yes | Yes | No | ? |
| 2020 BS6: W5 | No | No | No | No | No |
| BS6 W7 / W9 / W11 (O) | Yes | Yes | From W9 | Manual on W7 and W9; W11 (O) ? | ? |

The app store text asks for infotainment software 7.0.0 or newer, and 9.0.0 for EcoSense. The
first generation (2011 to 2014) used a different, older app and is not supported by Xuv 500 Sense.

## Evidence for each feature

Evidence labels: **S** = inspected APK static path; **H** = historical developer
or manufacturer description; **U** = hardware/firmware support needs-confirmation.
See [research](research.md) for hashes, sources and scope, and [protocol](protocol.md)
for the incompatible message formats. The table was written before the first car connection.

| Feature | Original APK/documentation evidence | Required hardware / data source | Applicable variant evidence | Protocol status | Xuv 500 Sense implementation |
| --- | --- | --- | --- | --- | --- |
| Bluetooth discovery/status | S: both transport paths use Classic SPP | Compatible factory/replacement head unit and Android adapter | H: legacy W8; newer New Age/facelift leads; W7 U | Separate framing profiles recovered statically; car session U | Explicit family-specific RFCOMM plus discovery/SDP; hardware untested |
| Music/media | S: legacy RadioActivity/audio functions; newer AudioControl and media IDs 19/20/21/23 | Head-unit source/playback service; supported media source | Exact per-trim availability U | Raw framing decoded offline; control behavior U | Live source/playback/volume commands and status; radio details partial |
| Climate display | S: legacy climate data holder, newer ClimateControl/192-bit path | Compatible HVAC-to-head-unit integration | W7 and each head-unit firmware U | Static consumer paths; scaling/units U | Live nullable climate status; unit confirmation pending |
| Climate controls | H: newer developer listing; S: newer controls/code paths | Suitable HVAC/control interface | Legacy write support not established; newer per-trim U | APK-derived encoders; physical effects unverified | Newer switches/fan/vent; Celsius temperature after unit report; legacy status only |
| Fuel/economy/range | S: legacy vehicle holder; newer message 10/economy/DTE path | Vehicle data made available by infotainment | Per-variant and firmware U | Static assignments found; capture/units U | Live DTE/economy; no guessed fuel percentage |
| Tyre pressure/temperature | S: legacy TPMS parser; newer Tiretronics consumer | TPMS sensors, receiver and exposed signals | Do not assume W7 has factory TPMS; U | Payload candidates; masks/scaling U | Legacy five-wheel codes/newer four-wheel decimals; units/fitment unverified |
| Door/body status | S: legacy alert/door module; newer vehicle/status consumers | Body signals exposed by infotainment | All exact trims U | Static paths found; validity/bit mapping U | Live status codes; unknown stays blank |
| Trips/EcoSense | S: newer GreenDrive modules/local DB/wearable paths; H: developer listing | Compatible transmission/firmware and exposed trip signals | Historical older manual W6/W8/W10 restriction; W7 U | Current EcoSense fields recovered; archives U | Phone GPS diary and current head-unit EcoSense; distinct sources |
| Last parked location | H: developer location feature; S: newer location modules/preferences | Phone location and/or head-unit GPS; source selection unresolved | No per-trim verified matrix | Parking trigger/source needs more tracing | Explicit phone-location save, note, distance and maps handoff |
| Warnings, lamps/wipers, speed | S: legacy warnings/lamp/speed modules; newer related dispatch | Applicable sensors/body data/head-unit integration | Exact hardware U | Some raw consumers mapped; masks/units U | Live mapped codes/speed; no safety-system claim |
| Reminders/personal records | S: local legacy SQLite/reminder activities; newer reminder modules | Primarily phone-local storage, not proof of a vehicle service | App-generation feature | Local feature rather than vehicle protocol | Private records, fuel diary, reminders and document/manual links |
| Emergency assist | S: newer emergency/SMS/location/call paths | Exact infotainment event and phone/network permissions | Variant/region/firmware U | Not validated; no emergency testing performed | Manual contact/dial/share handoff; no automatic SMS/calls |
| Wearable companion/social/cloud | S: newer wearable and third-party namespaces | Companion device/services/accounts where applicable | App feature, not car capability | App-to-watch/network boundaries need further mapping | Excluded by user: private phone/Android sharing; no cloud or Wear OS |

## Vehicle profiles in the app

Variants W3 to W11 (O), G AT and Other / unsure. The variant labels the car and explains what
it can never send, such as tyre pressures on a W7;
every connection uses the newer `com.contus.mahindra.xuv500` protocol.

Variants are choices for evidence collection, not promises of support. New Age
and facelift naming overlap across model years/markets; a head-unit replacement
can invalidate a year-based assumption. Selecting W7 does not claim
that the newer 3.5 APK was proven on this specific car. An unknown or contradictory
head unit should remain unavailable.

## Record needed for each future verification

Use the compatibility issue form with model/year/trim/transmission, stock versus
replacement head unit, firmware/build information, phone/API level, selected
profile, APK hash if relevant, capture/action-log identity, exact observed feature,
parked test conditions and reproducible outcomes. Never publish VIN, MAC address,
precise location, personal data or unredacted bugreports. A connected socket,
successful checksum or visible UI does not establish every feature's correctness.
