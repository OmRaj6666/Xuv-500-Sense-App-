# The original app, screen by screen

What the newer BlueSense 3.5 offers and where it is in Xuv 500 Sense 0.6.1. Read from the original's
screens and message builders on 29 December 2026. The exact bytes are in
[protocol-new.md](protocol-new.md).

**Tested here** means: the button was pressed in an automatic test and, for the car, sent the
same bytes as the original to a simulated head unit. **Readings arrive
from a real 2018 W7 since 29 December 2026; the controls have not been ticked off one by one.**

## Screens that talk to the car

| Original | Button or reading | In Xuv 500 Sense |
| --- | --- | --- |
| Audio | iPod, USB, AUX, Bluetooth | Cabin → Media, the row of sources |
| Audio | Radio / band | Sources → Radio; Stations → band button |
| Audio | Play, pause, next, previous, hold to run through a track | Media, Drive view (without holding) |
| Audio | Volume, mute | Media, Stations |
| Audio | Six stations, hold to store, refresh on the automatic bands | Stations |
| Audio | Song title, station, stored stations | Media, Stations |
| Climate | Temperature, fan, fan off, air direction | Cabin → Climate |
| Climate | AC, econ, auto, recirculate, rear AC | Cabin → Climate. As in the original, a reminder follows to turn on the blower at the third row |
| Climate | Outside temperature | Cabin → Climate, inside the dial |
| Tyres | Pressure and temperature of five wheels, unit | Tyres |
| Tyres | High, low, hot, much lower than the others | Warnings, on the car, notification |
| Vehicle info | Range, economy | Car |
| Doors, lamps, wipers | Readings only, as in the original | Doors and lights |
| EcoSense | Score, events, driver, ranking, history, reset | Trips → Score |
| Settings | Units on the car's displays | Settings → Connection, while connected |
| Hidden | Test screen with engine, brake and lamp readings, which nothing opens | Car → Health (beta); did not work when tried in a 2018 W7 |
| Alerts | Doors, service, range, over speed | Settings → Notifications, each with its own switch |

## Screens of the phone alone

| Original | In Xuv 500 Sense |
| --- | --- |
| Fuel log | Garage → Fuel log |
| Reminders | Garage → Reminders, by date, distance or both |
| Document wallet, owner's manual | Garage → Papers. You add your own manual; Mahindra's is not included |
| Owner and vehicle details | Garage → Owner and car |
| Car finder, petrol pumps, share location, favourite places | Garage → Find my car |
| Emergency message and contact | SOS: up to five people or only one, with your place, repeated if you move |
| Assistance call | Garage → Owner and car; your own number or Mahindra's |
| Mahindra on the web | Settings → Mahindra's website |

New in Xuv 500 Sense: 3D car with live state, drive view, recorded trips, notifications for everything,
widget, tiles, shortcuts, backup and restore, tablets and sideways, practice SOS.

## Left out on purpose

- Photos of the owner and car, Mahindra account and sync, watch app.
- Posting to Facebook and Twitter. Android's own share sheet is used instead.
- Search by date in the EcoSense history. The list turns in pages.
- Not working in the original either: lounge light screen (nothing opens it), brake pad warning
  (no reading exists), volume limit (saved, never used). It has no automatic crash message.
- Screens that exist in the original but that nothing opens: a test screen that asks the car for
  gear, engine temperature, battery, lamps and more (see [protocol-new.md](protocol-new.md)), a
  lounge light screen without a light command, a car location screen, a page of links with the
  manual, and an older fuel log.
- The older BlueSense generation, removed in 0.4.0.

## Limits

`GarageStore` keeps a private versioned JSON file: 1,000 fills, 200 reminders, 100 papers, 50
trips of up to 2,000 points, 50 favourite places. A damaged file is kept and blocks writing
rather than being reset. SMS needs the permission and a SIM; without it, the messages app opens
with the text filled in. Calls always open the dialer.
