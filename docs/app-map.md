# Xuv 500 Sense app map

The plan for the next Xuv 500 Sense app. The mockups and the native build both follow this page.
Written 29 December 2026. What exists today is described in [architecture.md](architecture.md).

**Built in 0.5.0 (29 December 2026):** stages 1 to 3 below, and from stage 4 the widget, tiles
and shortcuts. The notes on readiness describe the plan as it was written before that.

**Words used here.** *Works today*: in 0.4.0. *Ready to build*: nothing outside our control
stands in the way. *Needs the car*: a meaning or signal has to be confirmed in the XUV500.
*Needs Google Play*: Google blocks it for apps installed from a file.

## 1. The idea

One 3D car stays on screen for the whole app. Screens do not replace it; they slide over it
while the camera moves to the part you are looking at. The car shows the live state itself:
open doors, lights, tyres, airflow, warnings. Text and controls say the same thing in words.

## 2. How the pieces fit

```mermaid
flowchart LR
    CAR[Head unit] <--> BT[bluetooth: sockets, finding the car]
    BT <--> ENG[core: VehicleEngine]
    ENG --> ST[CarState]
    REC[(Records: fuel, trips, reminders, contacts)] --> ST
    ST --> STAGE[3D car]
    ST --> UI[Screens]
    ST --> NOTE[Notifications]
    ST --> SOS[Emergency]
    ST --> OUT[Widget, tile, Gemini, Android Auto]
    UI --> ACT[CarActions]
    NOTE --> ACT
    OUT --> ACT
    ACT --> ENG
```

- **CarState** is the only source of truth. It joins the live readings, the connection, the
  names you gave to unknown codes, and the alerts worked out from them. The 3D car, screens,
  notifications and voice all read it, so they can never disagree.
- **CarActions** is the only way to control the car. Buttons, notification actions, the tile,
  Gemini and Android Auto all use it, so the same limits apply everywhere. Every action ends
  as *done* (the car reported the new value), *sent* (no confirmation within 3 seconds),
  or *not possible* with the reason. The app never shows a change the car has not confirmed.

| Module | Holds | Change |
| --- | --- | --- |
| `core` | Protocol, engine, CarState, alert rules, SOS steps, fuel and trip maths | Extended; stays free of Android code so it can be tested on a PC |
| `bluetooth` | Sockets, finding the car | Companion link added (section 8) |
| `car3d` | The 3D car: mesh, shaders, camera moves | New |
| `app` | Screens, services, notifications, storage, voice, widget | Screens rebuilt; storage and services kept |

**3D engine.** OpenGL ES 3.0, drawn by our own small renderer. The mockups use WebGL 2, which
runs the same shader language, so the approved shaders and the exported car mesh move into the
app unchanged. It draws only when something moves, pauses when hidden, and falls back to a
still picture if the phone cannot run it.

**Records** stay in the existing private file, with new sections for emergency contacts and
notification choices. No account and no cloud.

## 3. Screens and what the car does on each

Four tabs: **Car, Cabin, Trips, Garage**. SOS and Settings sit at the top of every tab.

| # | Screen | What it is for | The 3D car |
| --- | --- | --- | --- |
| 1 | Welcome and permissions | Says why each permission is needed, asks one at a time | Rises out of the dark |
| 2 | Connect | Finding, connecting, retrying, what went wrong | Unlit shape; headlights sweep on when connected |
| 3 | **Car** (home) | Range, connection, warnings, shortcuts | Front three-quarter; drag to turn it |
| 4 | Doors and lights | Each door, bonnet, tailgate, lamps, wipers | Camera rises; open parts swing open, lamps glow |
| 5 | Tyres | Pressure and temperature at each wheel | Body fades; four wheels lit with their readings |
| 6 | Warnings | Everything needing attention, most serious first | Turns to the affected part and lights it |
| 7 | **Cabin: climate** | Temperature, fan, airflow, AC, recirculate, rear | Camera goes in through the windscreen; body turns to glass; air ribbons flow |
| 8 | **Cabin: media** | Source, track, volume, playback | Same cabin, turned to the head unit |
| 9 | Radio | Band, six presets, storing a preset | Same as media |
| 10 | Drive view | Large speed, range, media; for a phone on a mount | Seen from behind; wheels turn with speed |
| 11 | **Trips** | This week, recent trips | Side view, rolling slowly |
| 12 | Trip recording | Distance, time, speed | Wheels turn; road moves underneath |
| 13 | Trip details | Route, numbers, delete | Shrinks to a dot that runs along the route |
| 14 | EcoSense | The car's own driving score | Side view, glass body |
| 15 | **Garage** | Fuel, reminders, papers, records | Three-quarter from the rear, smaller |
| 16 | Fuel log and economy | Fill-ups, full-to-full chart | Side view, filler side to camera |
| 17 | Add or edit fill-up | Form | Steps back to the header |
| 18 | Reminders | Service, insurance, PUC, custom | Part the reminder is about glows |
| 19 | Add or edit reminder | Form | Steps back |
| 20 | Papers and manual | RC, insurance, licence, manual | Steps back |
| 21 | Owner and car details | Saved privately | Steps back |
| 22 | Find my car | Saved place, distance, maps, note | Top view, shrinks to a map marker |
| 23 | **SOS** | Hold to start, who gets told, ambulance | Dims; hazard lights blink |
| 24 | SOS countdown | Cancel or send now | Hazard lights only |
| 25 | SOS running | Who has been reached, calls, "I'm safe" | Hazard lights only |
| 26 | SOS setup | Contacts, message, what starts it | Steps back |
| 27 | Settings | Theme, units, demo, car variant | Hidden; drawing stops |
| 28 | Notifications | Every alert, on or off, with its limit | Hidden |
| 29 | Name the signals | Give meaning to unknown codes | Turns to the part being named |
| 30 | Connection details | Attempts, events, picking a device | Hidden |
| 31 | Car health | Asks the car once, then its state and ten lamps | Turns clear; engine, battery, tank, filter and brakes glow |
| 32 | Engine, battery, brakes, fuel | One value, its normal range, related readings | Flies to the part |
| 33 | All readings, compare once, health alerts | Raw numbers, teaching Xuv 500 Sense what is normal, switches | Hidden on phones |
| 34 | Health problem | What is wrong and what to do now | The part glows amber or red |

Every live screen has the same five states: **not connected, connecting, live, live but this
reading has not arrived, demo**. Demo is always labelled. Empty records show how to add one.

## 4. Movement

| Moment | What happens | Time |
| --- | --- | --- |
| Tab or screen change | Camera travels to the new view while the panel slides 24 dp and fades | 650 ms, spring without bounce |
| Going back | Same move reversed; follows your finger during Android's back gesture | Follows the finger |
| Into the cabin | Camera passes the windscreen, body turns to glass from front to back | 900 ms |
| Connected | Light sweeps the body, headlights fade up, range counts up | 1200 ms, once per connection |
| Door opens | Door swings, its edge lights, label appears | 450 ms |
| Warning appears | Camera turns only if you are on the Car tab; otherwise a badge appears | 650 ms |
| Temperature change | Air colour shifts from cool to warm; ribbon speed follows the fan | 300 ms |
| Nothing happening | The car is completely still and nothing is drawn | — |

If "Remove animations" is on in Android, camera moves become a 150 ms cross-fade and the air
ribbons stand still. In the car, on the Drive view, nothing moves except wheels and numbers.

## 5. Phone, landscape, tablet

| Size | Layout |
| --- | --- |
| Phone portrait | Car on top 45%, panel below, tabs at the bottom |
| Phone landscape | Car on the left 55%, panel on the right, slim tabs at the side |
| Tablet portrait | Car on top 45%, two columns below, tabs at the side |
| Tablet landscape | Tabs at the side, car in the middle, panel on the right; lists open next to their details |

Decided by window size, not by device, so split screen and foldables work too. Touch targets
are at least 48 dp, 64 dp on the Drive view. Text can grow to 200%.

## 6. Notifications

| Group | Notification | Ready? |
| --- | --- | --- |
| Connection | Connected or reconnecting, with Disconnect | Works today |
| Connection | Could not connect, with the reason and Retry | Ready to build |
| Car alerts | Tyre much lower than the others, or hot | Ready to build; limits need the car |
| Car alerts | Low range, at your chosen distance | Ready to build |
| Car alerts | Door open, lights left on, service due | Built; the codes were found in the original app |
| Car alerts | Over your own speed limit; off until switched on | Built |
| Car alerts | Stop now: hot engine, oil, brake fluid, not charging; and other lamps | Built; unconfirmed until a car answers |
| Trips | Recording, as a live update with Stop | Works today, simple version |
| Trips | Trip finished: distance, time, economy | Ready to build |
| Trips | Parked place saved, with Navigate | Ready to build |
| Fuel | "Filled up?" when range jumps up, with Add | Ready to build |
| Reminders | Service, insurance, PUC, custom; Done or Later | Works today without the buttons |
| Emergency | Countdown and SOS status, on the lock screen | Ready to build |

Rules: one notification per problem until it is fixed; it must clear by a margin before it can
return; while the car is moving only tyre and emergency alerts make a sound; every row can be
switched off separately.

## 7. Emergency (SOS)

```mermaid
flowchart LR
    A[Hold SOS 2 s, tile, or car signal] --> B[Countdown with sound: Cancel or Send now]
    B -->|cancel| X[Nothing sent]
    B --> C[SMS to chosen contacts with location]
    C --> D[Call: ambulance, 112, or a contact]
    C --> E[New location by SMS while you move]
    D --> F[I'm safe: tells everyone, stops]
    E --> F
```

- **Contacts:** up to five. Each can get the SMS, be called, or both. At the countdown you can
  switch from *everyone* to *just one person*.
- **Message:** your words, a map link, accuracy, time, and the registration number if you allow.
- **Live location:** there is no server, so it is sent as further SMS: when you have moved
  200 m, at most every 2 minutes, for 30 minutes, or until "I'm safe". Normal SMS charges apply.
- **Ambulance:** 108 or 112 opens the phone's dialer with the number filled in and you press
  call. Android does not let ordinary apps call emergency numbers by themselves. The app can
  ring your own contacts directly.
- **Proof:** each contact shows waiting, sent, delivered or failed. Failed messages are retried.
- **Practice mode** runs everything without sending.
- **Starting by itself:** the original app reacts to an emergency message from the car. Its
  format is not confirmed, so this stays off until it is. The app will not guess a crash from
  the phone's movement. Google's own crash detection on Pixel phones does that and reached
  India in 2023; the setup screen will point to it.

| Android rule | What we do |
| --- | --- |
| Sending SMS is a restricted permission | Works when installed over USB. Installed from a file, the user must also choose "Allow restricted settings" |
| Google Play limits SMS sending to a few kinds of app | The Play version opens the message ready to send unless Google approves automatic sending |
| Location cannot start from the background | Starting by itself needs "Allow all the time"; the button does not |
| Screens over the lock screen need permission | Asked for during SOS setup |

## 8. Staying connected

0.4.0 starts when the phone joins the car for calls. Android's Bluetooth code allows this, but
Google's published list of exceptions does not mention it. The new app also registers the car
through Android's **companion device** feature, which is on that list: one system question,
asked on the Connect screen. The present method stays as the second way.

Automatic trip recording and automatic "parked here" use the same moment. Both need location
"Allow all the time", so both are off until switched on.

## 9. Voice: Gemini

Google Assistant was removed from Android phones from September 2026 and Gemini took over,
according to press reports. Google's pages do not say whether the old Assistant commands still
work in Gemini, so nothing is built on them.

The way in for apps is **AppFunctions**: the app lists what it can do and Gemini calls it.
The library is stable (1.0.0, November 2026), needs Android 16, and this project already meets
its build requirements.

| You say something like | Function | Notes |
| --- | --- | --- |
| "How far can my car go?" | `getCarStatus` | Range, economy, doors, tyres, with how old each reading is |
| "Check my car's tyres" | `getTyres` | |
| "Set my car to 22 degrees" | `setTemperature` | 17–32 °C in half steps |
| "Turn the car AC on", "fan to 3" | `setClimate` | |
| "Switch the car to radio", "volume 12" | `setMedia` | |
| "Where did I park?" | `findCar` | |
| "Start a trip", "how was my last trip?" | `startTrip`, `stopTrip`, `getTrips` | |
| "Log 40 litres for 3,800 rupees" | `addFuel` | Reads back before saving |
| "Remind me about service in March" | `addReminder` | |

SOS is not started by voice; Gemini can only open its screen. Changing the cabin works only
while connected; otherwise Gemini gets the reason in words.

**What Google allows now:** Gemini can use an app's functions only through its Connected Apps
preview: apply, link a Google Play app, upload it, and add testers by Gmail address. Until then
the functions can be tested on your own phone over USB, but Gemini will not answer with them.

**Works without Google's approval:** a home-screen widget, a quick-settings tile for SOS and
AC, and app shortcuts. While the car plays radio, USB or CD, Xuv 500 Sense also appears as the media
player, so the lock-screen buttons control the car. (The media player part is planned, not built yet.)

## 10. Android Auto

Xuv 500 Sense can have its own Android Auto screen in the "connected devices" (IoT) category: status,
climate and warnings, drawn with Google's own layouts. The 3D car cannot appear there. Android
Auto's "Unknown sources" switch does not cover this kind of app, so on a real car it must come
from Google Play, where a private test release is enough.

**So one step unlocks both Gemini and Android Auto: a Google Play developer account and a
private test release.** It also changes the app's signature, which means uninstalling once. A
full backup and restore must exist before that.

## 11. Still to learn from the car

| Question | How we find out |
| --- | --- |
| Does the new connection work? | First drive; every attempt is recorded in the app |
| Whether the door, lamp, wiper, service, fan and airflow meanings read from the original app hold | Open one door at a time and compare with the Doors screen |
| Tyre pressure unit and normal values | Compare with the car's own display |
| Whether climate and media commands take effect | Try each once while parked |
| Whether it answers the Health question, and what its numbers mean | Ask once while parked, compare with the dashboard |
| The emergency message | Look for unknown messages in the connection record; never trigger it on purpose |

## 12. Build order

1. **Shell and car:** 3D car, camera moves, Car, Connect, Cabin, Tyres, Doors, Warnings, Drive view.
2. **Records:** Trips, Garage, Find my car, Settings, all notifications, backup and restore.
3. **SOS**, with practice mode.
4. **Outside the app:** widget, tile, shortcuts, media controls, AppFunctions tested over USB.
5. **Google Play test release:** Gemini and Android Auto.

Each stage is installed and tested on the phone before the next one starts. The present app
stays installed until stage 2 is complete, so nothing is lost on the way.

## Sources

Read 29 December 2026.
AppFunctions: [overview](https://developer.android.com/ai/appfunctions),
[adding](https://developer.android.com/ai/appfunctions/add-appfunctions),
[connected apps](https://developer.android.com/ai/appfunctions/create-manage-connected-apps),
[releases](https://developer.android.com/jetpack/androidx/releases/appfunctions).
Assistant: [App Actions](https://developer.android.com/develop/devices/assistant/overview),
[press report on its removal](https://pc-tablet.com/google-retires-assistant-on-android-phones-as-gemini-takes-over-permanently/195289/).
Android Auto: [IoT apps](https://developer.android.com/training/cars/apps/iot),
[testing and unknown sources](https://developer.android.com/training/cars/testing).
Emergency: [SEND_SMS](https://developer.android.com/reference/android/Manifest.permission#SEND_SMS),
[Play SMS policy](https://support.google.com/googleplay/android-developer/answer/9047303),
[ACTION_CALL](https://developer.android.com/reference/android/content/Intent#ACTION_CALL),
[India's 112](https://112.gov.in/about),
[108](https://en.wikipedia.org/wiki/108_(emergency_telephone_number)),
[Pixel crash detection in India](https://9to5google.com/2023/10/31/google-pixel-car-crash-detection-new-countries/).
Background start: [exceptions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start),
[Android's Bluetooth source](https://android.googlesource.com/platform/packages/modules/Bluetooth/+/refs/heads/main/android/app/src/com/android/bluetooth/Utils.java).
