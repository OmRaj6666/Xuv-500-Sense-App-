# Architecture

This page describes the current app. The plan for the next one is in [app-map.md](app-map.md).

Xuv 500 Sense uses native Kotlin/Compose with four modules. Live integration is
experimental and APK-derived; physical car and phone radio behavior are unverified.

| Module | Responsibility |
| --- | --- |
| app | The screens, notifications, widget, tiles, SOS, trips, the garage records and preferences |
| core | Live model, framing, command encoders, connection engine, alerts, SOS and record rules, the demo car |
| bluetooth | Classic discovery/SDP, RFCOMM sockets and finding the connected car |
| car3d | The 3D car: its shape, its poses and an OpenGL ES 3.0 view. Knows nothing about the vehicle connection |

## Reading and controlling

VehicleEngine (core) owns the whole life of a connection: opening, startup, silence
timeouts, retries and commands. It has no Android dependency and is tested against a
simulated head unit. VehicleConnection (bluetooth) supplies the real RFCOMM sockets.
Each attempt gets a fresh VehicleSession, which applies checked frames from
NewBlueSenseStreamDecoder to nullable LiveVehicle and produces the startup messages.
VehicleCommands encodes allowlisted media, climate and settings actions. There is no
arbitrary hex editor, ECU or firmware API.

Screens never call the engine directly. CarActions joins quick taps into one command,
tries again when the link is busy, and says so when the car does not confirm. A screen
shows a wish in grey until the car reports it. DemoCar implements the same CarControls,
so the demo exercises the same path; it is always labelled as a demo.

Beyond what is on screen, the engine asks for what the audio screen lacks: song title,
station and stored stations. See [the protocol](protocol-new.md).

## Connection and lifecycle

VehicleHub (app) holds the one connection of the process, so it outlives the screen.
VehicleService, a connected-device foreground service, keeps it running with the screen
off and stops with it. HeadUnitReceiver hears the protected hands-free broadcast when
the phone joins or leaves the car and starts or ends the connection, even if the app is
closed. Opening the app also looks for an already joined car. "Connect automatically"
in Connection turns this off. Disconnecting by hand holds until the car is rejoined.

The advertised serial service is tried without pairing security, as the original does,
then with it. Each has a 15-second deadline. A fixed channel number is never used: it can
open another service of the car, which connects and stays silent.

The app says hello (message 0) 1.5 seconds after connecting and, until the head unit
answers, again every 4 seconds together with the configuration. Message 2 or a first poll
makes the session active. Every poll is answered with the configuration and, a second
later, the poll reply. The open screen is named to the head unit (message 3) when a
session starts and when it changes. Disconnecting by hand says goodbye first. A session
ends after 20 seconds without a valid frame.

Failed or dropped sessions are retried after 2, 4, 8, 15, 30 and 60 seconds, then every
60 seconds while the phone still reports the car as connected. Otherwise the app stops
and says why. User controls are never replayed. Damaged data is skipped, not fatal.

Writes use a bounded queue and one writer; scheduled work is capped and user
commands have a 300 ms rate limit. Generation checks prevent old jobs from
overwriting or closing a newer session. Permission revocation ends the session.

## UI and storage

One activity. `XuvApp` holds a single 3D car that stays put while screens change over it;
each screen names a pose and the car moves there. `Room` picks between phone, phone
sideways, tablet and tablet sideways. `Nav` is a plain back stack of route names, which
notifications, shortcuts, tiles and the widget also use. See the [app map](app-map.md).

Private AtomicFile JSON stores fuel, reminders, owner records, document links, the parked
place, favourite places, SOS contacts and trips. A backup is one file the user places
themselves; "records for sharing" leaves out identity, contacts and places. CarMemory
keeps the last readings, seen stations and EcoSense drives on the phone.
TripService and SosService are separate location foreground services.
Diagnostics hold at most 100 timestamped codes, and the last 40 connection attempts as
reasons, counts and message kinds: never raw packets or exception text.

## Verification boundary

JVM tests cover every command against bytes written out from the original app, damaged and
fragmented data, whole connections against a simulated head unit, alerts, SOS and record
rules. Screen tests draw every screen in four layouts and press every button. None of this
establishes that a real head unit accepts a command.
