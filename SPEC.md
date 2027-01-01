# Driver Profiles: Specification

How the app is meant to behave and what has been shown to work. It is a fork of [jasoisjaso/byd-nag-killer](https://github.com/jasoisjaso/byd-nag-killer) (v0.8.2). The target car is the 2025 Australian BYD Sealion 7 Premium (DiLink 5.0, Android 11, API 30). The history is in the git log and [`CHANGELOG.md`](CHANGELOG.md).

## 1. Goals

- Several driver profiles, each with a photo, preferences, an optional phone and a set of car settings applied when the profile loads.
- A picker that appears by itself when the car comes on, without opening the app.
- Offer to save changes when the driver has moved something during the drive.
- Keep what the original app did (alerts switched off at the start of a drive, seat fans, watchdog), as per-profile settings.

## 2. Non-goals

- No change to how the app is installed (ADB over Wi-Fi, no root).
- No cloud service or account. Everything stays on the head unit.
- No guessing who is driving (section 8).
- No promise for other models. Each model is described by a vehicle file (section 11) and nothing is assumed to carry over.

## 3. Evidence labels

Every car-touching feature is in one of these states. The app hides a feature the car does not report as fitted. It does not show it greyed out.

| Label | Meaning |
|---|---|
| **Checked on a car** | Written and read back on the maintainer's Sealion 7 with **Check settings**, and the car followed. |
| **Assumed** | Taken from a published equipment list or inferred. Not run. |
| **Unlikely** | Probably closed to an ordinary app. |

## 4. Architecture

### 4.1 Car backends

A `CarBackend` interface is all that the UI and profile logic talk to. Each capability exposes `isSupported()`, `read()`, `write(value)` and a change listener.

- **`BydCarBackend`** is the Sealion 7's: binder calls to the car's adapter service, looked up by name on the car, never by number.
- **`EvoCarBackend`** is the Atto 3 Evo's (different platform, `bydauto` SDK). Early and not checked on a car.
- **`FakeCarBackend`** is an in-memory car for tests, drivable with `adb` broadcasts: power, gear and speed, doors, phones, seat and mirror positions, changes made "from outside", faults (a write that reads back differently, a setter that throws, a capability that vanishes, events delayed or dropped).

Selection is `profiles/BuildPolicy.backend`. Debug builds use the fake car unless told otherwise. **A release build always gets the Sealion's backend.**

### 4.2 Storage

- One JSON file per profile in app-private storage, plus an index with the order and the drivers loaded most recently. A schema version is in every file.
- Photos are JPEG, at most 512 by 512. The original (at most 1600 px on its long side) is kept beside it with the framing, so a photo can be moved and zoomed again.
- At most 8 profiles.

### 4.3 The pure modules

The rules live in plain Java modules under `app/src/com/chrisfriday/driverprofiles/profiles/`, each with a small interface and a unit test that runs on a Mac (`app/test/run.sh`). The Android classes call them and draw the result. The main ones:

- `LoadFlow` (who is loaded), `Capture` (reading the car into a profile), `ChangeDetector` (what changed during a drive), `Arrival` and `ArrivalSequence` (when to ask who is driving), `StartupPickerRule` (what the car does to the picker once up), `PickerDismissal`.
- `PartsCapability` and `SealionPartsPort` (a setting made of several car calls), `Wire` (every number sent to the car, with how far it is trusted), `Gates` (every fitment question), `CarReads` (every question the app asks the car).
- `ValidationStore`, `ValidationWrite` and `BuildPolicy` (which settings a release build shows).

### 4.4 Safety rules (apply everywhere)

- **The sunshade is exempt from the movement rules.** It applies when a profile loads in any gear and is not queued. A moving shade changes glare, not the driver's position or control, and BYD's own My Car screen lets it be operated while driving. It still needs the roof-type gate, a position reading in range, a read-back, and a watch until it arrives or 25 s pass.
- **Seat and mirrors only move when** the gear is P, the speed is 0 and the driver's door is shut. The move stops at once if the gear leaves P, the door opens or the car stops answering. A car that has once answered for the driver's door and then gives no answer is treated as having the door open. (A car that has never answered for it keeps moving, since the reading may not exist there.) The car gives an ordinary app **no signal that a manual seat or mirror switch is in use**, so the app cannot give way to it.
- **A seat reading that was not proven waits for a check.** The app watches `body.getDriverSeatHorizontalPosition` while it moves the seat forward or back. A car that lacks it is read with `setting.getSeatHorizationDriver` instead. On such a car, forward and back stays hidden, for profiles and for the seat going back in Park, until Check settings has passed it there. The backrest and the height are not affected.
- **Safety systems** (AEB, cross traffic brake, lane keeping, child detection, blind spot detection, door open warning, the collision and cross traffic warnings, spoken alerts) are never touched unless the driver adds them, and each asks for confirmation.
- **The picker never covers the reverse camera.** It steps aside while the car is in Reverse and comes back after.
- **A load while moving** applies everything except the seat, the mirrors and the car language, and holds those for the next stop in Park. The wait is cleared by another load, by Guest, by switching the car off, or after 10 minutes.
- **The car language changes only in Park**, because every open screen is drawn again, the camera's and the map's among them. Park is enough: an open door does not hold it up.
- **Every write is read back.** A mismatch is shown, not ignored.
- **A special car mode** (camping, nap, baby, car wash) is never fought: no automatic load, no save prompt. The picker still asks at switch-on.
- When a loaded profile turns off a safety system, the "Loaded" bubble names it.

## 5. Screens

- **Drivers.** A card for each profile (photo, name, an Edit button), a Guest card that loads nothing, and Add driver. The loaded driver is highlighted.
- **Edit, Car settings tab.** Every setting the car supports, grouped. Each has a tick box in the driver's accent colour. Unticked means the profile leaves that setting alone. Ticked expands the controls for it.
- **Edit, Phone tab.** The driver's phone, from the car's own list. A chosen phone is always connected when the profile loads, so there is no switch for it. "Move CarPlay to this phone" is offered when the vehicle file lists it as validated for the model, or once Check settings has passed it on this car.
- **Edit, Profile preferences tab.** Name, photo (including moving and zooming it on the car's screen), accent colour, whether to offer to save changes after parking, delete.
- **Settings.** The app's own switches, **Check settings**, **Car report** and the read-only **Car probe**.

**Depth.** The screens are one physical picture with the light above. A height is how far a thing stands above what it sits on, and it comes only from `Elevation` (rules in its comment): floor 0, sunk 2 (the loaded driver's card, the current tab, a note), control 4 (a button, key or avatar on a card), main action 7, card 8 (the same for every card), featured 9 (the picker's suggested driver), overlay 16 (the bubble, the floating picker) and page slide 30. Raised surfaces are drawn by `Ui.Surface` with a soft vertical gradient, and nothing else makes depth: no outlines, no second shadow. Motion follows height: every press goes through `Motion.press`, and taller things squeeze less, spring back less and take longer to settle. `DepthRulesTest` fails the build if a height is written as a number at a call or anything but `Motion` reacts to a press.

**Look and motion.** A change on a screen moves rather than jumps: switches, selectors, tick boxes and changing lines animate where they are, and blocks under a row fold in and out. Do not redraw a whole screen for a change the control itself can show. A view has one motion of a kind at a time: a new one takes over from where the old one got to. Text that reads as a sentence ends with a full stop. Headings, labels, buttons and short captions do not (the rule is at the top of `app/lang/en.txt`). The app follows the system's light or dark setting, and the driver's accent is recomputed for each so text keeps its contrast (`ThemeColorsTest`).

## 6. Getting photos onto the head unit

The car has no camera an app can use. The app starts a small temporary web server and shows a QR code. A phone on the same Wi-Fi scans it, picks a photo and frames it, and the app cuts the avatar from the original. The address carries a random one-time token, and the server stops after the upload or 5 minutes. It starts only when the driver asks. Photos can also be pushed at install time with `adb push`, and a profile without one gets a coloured circle with its initial.

## 7. Loading and saving profiles

### 7.1 Loading

- All ticked settings are applied: non-movement settings first, then the car language, then the seat and mirrors, under the rules in 4.4. A language the car is already in is not sent and does not wait for Park.
- The car's current values are saved first, so **Undo** (10 seconds, on the "Loaded" bubble) can put them back.
- The "Loaded [name]" bubble lists anything the load did not do as asked.
- Automatic HUD brightness is one choice for the whole app: Guest, or a profile without it, switches it off.
- A profile with a phone then asks the car to prefer and connect it. If "Move CarPlay to this phone" is on, the app waits up to 4 minutes for that phone to join and moves CarPlay to it, even if the car has set off by then. Moving does not stop it. Only a newer load, Guest or Undo does. If CarPlay does not end up there, a message says why.

### 7.2 Offering to save changes

A profile is applied once, at the start of a drive. After that the driver is in charge: the app never forces a setting back. When the car is next in Park and a setting the profile manages differs, a prompt lists each change with a tick box: **Save N changes**, **Not now** or **Don't ask again**. Safety systems start unticked. A question waits until it is answered. When the car turns recirculation on by itself as it is parked (its Auto Internal Circulation upon Parking is on), that is not offered as a change. Turning it off is. A seat, mirror or sunshade that the load left short, because the car was put into Drive before it arrived or because the move never began, is not a change either. Each part that is still where it was left reads as saved, and a part the driver has moved since is offered as usual. While such a move is still running, the prompt waits for it. A value the car could not give when a change is saved stays as it was in the profile. Ticking the driver seat position, or saving seat and mirror positions, offers to turn off the car's Automatic Driver Seat, because it can interfere when a saved position is restored. Turning it off also turns it off in the profile, so the next load does not switch it on again. The driver may leave it on.

### 7.3 Seat by weather

Seat heating / ventilation can be applied as **Fixed settings** or **Automatic by weather**. Automatic by weather heats the driver's seat when the outside temperature is below a limit the driver sets and ventilates it when the temperature is above another limit, each at Low or High. It acts only on the driver's seat and only if that seat is off. It is part of the load: Undo takes it back, a late connection tries it again, a special mode that controls the seats keeps it away, and a seat the car refuses is reported like any other setting. The temperature is the car's outside reading, because the head unit has no cabin reading. Nothing else is recorded or remembered between drives: every setting applies the values saved in the profile.

### 7.4 Special modes

BYD's Scene Mode app publishes the mode as the Android global setting `byd.scene.mode.state` (1 none, 2 baby, 3 nap, 5 camping, 8 car wash, 10 screen wipe, and absent means none). That has not been tried on a car. The Sealion 7 backend does not read it yet and reports no mode.

### 7.5 Move the seat back when you park

One choice for the car in Settings > Parking, off until the owner switches it on, and not part of any profile. Each time the car is put into Park, the driver's seat goes back and then down, whoever is loaded and also when nobody is.

- Two sliders say where it ends up: 100% is all the way, 0 leaves that part alone. They are places, not distances, so parking twice moves the seat no further. A seat already further back or lower stays there. The backrest does not move.
- The rules in 4.4 hold. The driver's door opening or the car leaving Park stops it part-way, and nothing is said about that. Switching the car off does not stop it: the app asks the seat to stop, and on a Sealion 7 the seat carries on. The driver's door opening still stops it then.
- The car must have been out of Park since the app started. A Load at work keeps the seat. A seat still waiting for Park from a load made on the move is dropped.
- The car's own Automatic Driver Seat moves the same seat, so it is kept off while this is on. It is switched off with the choice, and again at Park if someone has switched it on in the car's menu. A load leaves it off even if the profile has it on. The profile keeps its own value, and the difference is not offered for saving. If the car will not switch it off, the seat does not move. Switching the choice off does not switch Automatic Driver Seat back on: the next load of a profile that has it on does.
- Nothing brings the seat back by itself. Loading a profile with a saved seat position does.
- What it did is not offered for saving (7.2). A seat the driver changed on the way is still offered, as it stood on arriving.

## 8. Choosing who is driving

The app does not try to recognise the driver. The car does not tell an ordinary app which key, card or phone opened it, and a wrong guess is worse than asking. There are no detection sources, no countdown and no automatic load.

### 8.1 The start-up picker

- It shows every time the car comes on: the car switching on, the screen waking, or the app starting with the car already on. The gear and any special mode make no difference. A screen wake while the car is being driven is not a switch-on. The screen can also wake before the car is on: that shows nothing, and the switch-on that follows still shows the picker.
- It is a compact floating window over whatever is on screen with every profile and Guest, the last driver highlighted. It loads nothing by itself and stays until someone taps a profile or Guest or closes it.
- It does not show with the car off. Without the overlay permission the driver picks in the app.
- It goes away on a tap, on a load made anywhere else, or when the car switches off. Driving off leaves it up. In Reverse it is hidden until the car leaves Reverse.
- BYD's swipe-down quick panel draws above it.

## 9. Car settings

Every setting is a tick box per profile. The table lists the settings the Sealion 7 Premium file offers and whether Check settings has passed them on a car. Fields inside a setting are checked one by one, and the vehicle file lists exactly which.

| Setting | State |
|---|---|
| A/C extras | Checked on a car |
| Adaptive brightness | Checked on a car |
| Ambient lighting | Checked on a car |
| Auto wipers | Checked on a car |
| Brake pedal feel | Checked on a car |
| Child presence detection | Checked on a car |
| Climate control | Checked on a car |
| Comfort parking | Checked on a car |
| Display mode | Checked on a car |
| Distraction driving warning | Checked on a car |
| Driver monitoring | Checked on a car |
| Easy entry / exit | Checked on a car |
| Emergency braking (AEB) | Checked on a car |
| Emergency lane keeping (ELKA) | Checked on a car |
| Fatigue driving warning | Checked on a car |
| Forward collision warning | Checked on a car |
| Front cross traffic brake | Checked on a car |
| Head-up display | Checked on a car |
| Headlight height | Checked on a car |
| Headlights after exit / before entering | Checked on a car |
| Instrument brightness | Checked on a car |
| Instrument cluster display | Checked on a car |
| Intelligent Courtesy Light | Checked on a car |
| Intelligent cruise control | Checked on a car |
| Key sounds | Checked on a car |
| Lane assist | Checked on a car |
| Lane assist alert | Checked on a car |
| Mirror auto-fold / reverse tilt | Checked on a car |
| Mirror positions | Checked on a car |
| Range display mode | Checked on a car |
| Regenerative braking | Checked on a car |
| Screen brightness | Checked on a car |
| Screensaver | Checked on a car |
| Seat heating / ventilation | Checked on a car |
| Seat position | Checked on a car |
| Speed limit change prompt tone | Checked on a car |
| Steering feel | Checked on a car |
| Sunshade | Checked on a car |
| Time format | Checked on a car |
| Traffic sign recognition | Checked on a car |
| Voice alert broadcast | Checked on a car |
| Windows from the key and door switch | Checked on a car |
| Adaptive front light | Not checked on a car |
| Blind spot detection | Not checked on a car |
| Car language | Checked on a car |
| Door open warning | Not checked on a car |
| Driving mode | Checked on a car, which does not report its mode |
| Front cross traffic alert | Not checked on a car |
| Media volume | Not checked on a car |
| Rear collision warning | Not checked on a car |
| Rear cross traffic alert | Not checked on a car |
| Rear cross traffic brake | Not checked on a car |
| Speed limit control | Not checked on a car |

Notes on the ones with more to them:

- **Ambient lighting.** The car's own colour palette, by index (7, 31, 64 or 127 colours by the fitment tier), a brightness of 0 to 5 (the car has no on/off), area (whole, front, rear), and Dynamic Colors and Rhythm Ambient with a style each.
- **Sunshade.** A percent from 0 (closed) to 100, written through `body.setWindowOpenPercentPanel`, then 255 as BYD's own screen does. 254 is stop.
- **HUD.** Switch, brightness (1 to 11), height (1 to 21), angle (1 to 11), mode, and the content switches. **Automatic brightness** is app-side: the app sets the HUD level from the sun's height and the car's light sensor, between a minimum and a maximum.
- **9.12 Phone and CarPlay.** The car's connection manager (`ts-dcm-service`) takes `setFavoritePhone` and `connectBtProfile`, but those alone do not move CarPlay. `connectCarPlay` does, with a normal permission. A connected phone is asked for at once. A phone that is not connected gets 10 seconds to come by itself, then is asked for anyway, once, as the car's own Connected Devices page does: while another phone has CarPlay it never connects by itself. Two of the car's calls are never used: `connectBtDevice` connects nothing, and `disconnectOtherBtDevices` disconnects the phone it should keep. Asking for a phone that is not there drops the one that is, so if CarPlay has not arrived after 60 seconds it is given back to the phone that had it. Checked on a car in both directions between two phones. Only CarPlay has been tested. Android Auto has not.
- **9.13 Seat and mirrors.** Moved by holding the car's own jog while reading the position and releasing at the target, because the percent setters overshoot and cannot be stopped. Lumbar, headrest, leg support and sit point are not restored.
- **Instrument page.** Mileage is written as ODO 1, Trip A 4, Trip B 5 but read back as 1, 2 and 3. The navigation display is the Android setting `moet_extension_navi_display_mode` (1 off, 2 simple, 3 small, 4 full).
- **Car language.** The two things the car's own Language page does: the car is told the language's number (`setting.setInternationalLanguage`, 1 to 40), and Android's language is changed. That needs `CHANGE_CONFIGURATION`, granted over adb. The keyboard follows too. The languages offered are the ones in the car's own list (the system setting `LANGUAGE_SUPPORT_ARR`). Check settings tries one other language and goes back.
- **Spoken alerts.** BYD hides the other rows while the master switch is off, so Check settings tests the master alone and last.

Left out on purpose: one-pedal driving and the steering column position (not on this car), the equaliser (needs a signature permission), tailgate height (the car's setting, not a driver's), and the home screen card (the card add-on's package name is already a system app on the car).

## 10. Testing

- **Unit tests** run on a Mac (`app/test/run.sh`): profile storage, migration, load order, change detection, every wire codec, the language files, every vehicle definition and the validation tools.
- **Call check.** `DexConstsTest` checks that every call the Sealion backend makes exists with the right argument and answer types. It needs a reference file that is not in this repository.
- **On the car.** **Settings > Check settings** writes a different value, asks whether the car followed, and puts the original back. It records the car's own numbers for every pass and fail. **Settings > Car report** saves the results.
- Layout is checked only at 1920 by 1080, plus languages.

## 11. Vehicle definitions and languages

- `app/vehicles/<id>.json` describes one model: how to recognise it (`body.getAutoType`), its settings with a state, the fitment gates they need and a `validated` list of the fields Check settings has passed (and `phone.carplay|move` for moving CarPlay). A release build shows a field when the owner's own check passed it or the file lists it as validated for that model. A car software update does not hide anything. Check settings asks again.
- A car whose model code no file lists is **unknown**. It offers only what was proven on the original app, plus an opt-in switch in Settings, with a warning, to use the Sealion 7 Premium settings.
- Text the driver reads is looked up by key in `app/lang/<code>.txt`, English being the full list and the fallback. No translation ships yet. Right-to-left is not supported.

## 12. Open questions

- Which model codes do other Sealion 7 trims, including the Performance, report?
- Automatic HUD brightness: does the car's light level answer 1 to 5 on a real car, is 5 the brightest, and does the HUD take a write every few seconds without flicker?

## 13. Risks

- This is unofficial software calling undocumented systems. A BYD software update can break any of it or close ADB access.
- Some settings switch off safety systems. The warranty and insurance risk sits with the owner.
- The car's software may change, so calls are always looked up by name on the car.
- Asking CarPlay for a phone that is not there disconnects the one that is.
- Only the 2025 Australian Sealion 7 Premium has been checked on a car.
