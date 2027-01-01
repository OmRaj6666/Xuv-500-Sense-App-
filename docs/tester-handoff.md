# Xuv 500 Sense first tester handoff

Use the Xuv 500 Sense debug APK (`org.opensense.app`, `0.5.0`) for an
experimental test. Do not send either original research APK from `apk-input/`.
Local checks do not establish vehicle compatibility or full BlueSense parity.

## Before starting

Record phone model, Android version, vehicle year/variant, head-unit model and
firmware, selected BlueSense generation, and APK SHA-256. Do not include a VIN,
registration number or Bluetooth address. Preserve existing app records before
uninstalling: a debug-signature mismatch can prevent an in-place update.

## Phone-only check

1. Choose **Look around first**, or Settings → Demo mode. Open Car, Cabin, Trips and Garage,
   upright and sideways, and with the phone's larger text setting.
2. In the demo, try climate, sources, stations and volume. Turn the demo off and confirm the
   sample values are gone.
3. Add, edit and delete a made-up fill-up and reminder. Restart and check they are kept.
4. Refuse Nearby devices, then allow it. Turn Bluetooth off and on. Expect guidance and no
   invented values.
5. Try SOS with **practice** in SOS setup before relying on it. A real test text needs a SIM and
   a person who knows it is a test.
6. Check papers, notification times and a recorded trip on the phone itself.

## First parked vehicle check

1. Use an authorized vehicle while safely parked. Identify the original working
   BlueSense generation; only the newer one is supported.
2. Pair through Android Bluetooth settings and keep ordinary head-unit phone
   pairing connected. Close any other BlueSense app that could hold the connection.
3. Settings → Connection. The app connects by itself when the phone is joined
   to the car; if not, press **Connect** on the Car screen.
4. Record the time, connection message, received/rejected counters, and whether
   readings agree with the head unit. A socket connection alone is insufficient.
5. Only after status reception and explicit owner agreement, try one supported
   media or climate action at a time and record the observed result. Stop if behavior
   is unexpected. Temperature writes
   require reported Celsius units. Do not test controls while driving.
6. Lock the phone for a minute: the notification should stay and readings should still
   be live on return. Switch the car off and on: the app should reconnect by itself.

## Logs and feedback

Open **Settings → Connection → Send a problem report** and share the text. It holds the app
and Android version, counts of accepted and rejected messages, whether the hello was answered
(`hellos`, `welcomed`) and the latest connection attempts, never their contents. Attempts are
kept after a restart; the shorter event list is not. Send the report privately with the time
and what you did.

Include expected versus actual behavior, reproducible steps, phone/Android version,
head-unit firmware, selected profile and APK hash in each report. Keep full phone
bugreports and Bluetooth HCI captures private; arrange a separate scoped capture
only if needed. See [vehicle evidence plan](vehicle-test-plan.md).

## Remaining work

- Confirm physical Bluetooth connection/handshake, units, stale-data clearing,
  command effects, permissions and radio coexistence on the exact head unit.
- Confirm physical GPS, battery/background behavior, reminder timing and external
  document/map/dial/share handoffs.
- Corroborate packet mappings and unsupported firmware/variant behavior with
  authorized captures. Full original-app parity remains incomplete.
- Add explicit redacted diagnostic export and more granular session reason codes
  if remote protocol diagnosis requires them; currently screenshots are necessary.
- Establish stable signing/versioning before a broader update/distribution cycle.
