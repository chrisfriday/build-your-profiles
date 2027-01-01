# Changelog

Notable changes to the app, newest first. Version numbers follow `versionName` in `app/AndroidManifest.xml`.

## 1.0.8

- **Seat position works on more Sealion 7s.** Some of them do not have the reading the app uses to follow the seat forward and back, so the app hid the whole seat setting. It now uses the car's other reading there. Backrest and height work straight away. Forward and back has not been tried with that reading, so it stays hidden until **Check settings** has passed it on that car. That also goes for **Move the seat back when you park**. Cars where the seat already worked are not affected. Found and fixed by @schatk.
- **The Car report shows both seat readings**, and says which one is not used on that car.

## 1.0.7

- **Move the seat back when you park.** A new choice under **Settings > Parking**, off until you switch it on. Each time the car is put into Park, the driver's seat goes back and down, so a taller person can get in. Two sliders set how far, and **Try it now** shows it. It works for every driver, never moves the seat forward or up, and stops if the driver's door opens or the car leaves Park. It takes a few seconds, so wait for it before you open the door. Switching the car off does not stop it, opening the driver's door does. It also only moves when you are in Park. The car's own **Automatic Driver Seat** moves the same seat, so it is switched off and kept off while this is on, even if a profile has it on. Load a profile with a saved seat position to bring the seat back.
- **Each driver can have their own car language.** **Car language**, under **Cabin** in a profile, changes the language of the car's own screens when the profile loads. It offers all the languages the car supports. The change is made in Park, because every open screen is drawn again. A profile loaded on the road changes it at the next stop in Park, and nothing happens if the car is already in that language. The app itself stays in English. On a Sealion 7 Premium it works without a pass in Check settings. It needs one new permission: run the last `adb` line in the README's install steps, or tap Start on the Background helper row.
- **Lists to choose from show what is chosen now.** They open at the current choice with it marked, a row gives when you press it, and the marker moves to your choice before the list closes. This covers the app's own **Language** list and the longer choices in a profile.

## 1.0.6

- **Moving CarPlay works straight away on a Sealion 7 Premium.** It no longer needs a pass in Check settings first. A profile that already has a phone moves CarPlay to it from now on, unless **Move CarPlay to this phone** is switched off.
- **Driving mode works straight away on a Sealion 7 Premium**, like the other settings checked on that model.

## 1.0.5

- **CarPlay moves to the profile's phone when another phone is on it.** The app used to wait for the profile's phone to connect first, which it does not do while another phone has CarPlay. It now waits 10 seconds, then asks for CarPlay on it directly, as the car's own Connected Devices page does. If that phone is not in the car, CarPlay goes back to the phone that had it after about a minute.
- **A seat move cut short by driving off is not offered for saving.** The car stops the seat when it is put into Drive. Parking used to ask whether to save that half-way position to the profile. The same goes for mirrors, and for a move that never began. A part you move yourself afterwards is still offered.
- **Driving mode is no longer hidden when the car does not say which mode it is in.** Check settings asks what the car shows, tries each mode and puts the first one back. Until it passes there, a profile does not change the mode. Undo cannot put the mode back on a car that does not report it.
- **Disconnect other phones is gone.** The car's own command for it disconnects the wrong phone, and stops the car connecting that phone by itself afterwards. CarPlay still moves from the other phone.
- **Connect it when this profile loads is gone.** The car is always asked to connect a chosen phone when its profile loads. To stop that, remove the phone from the profile. This also applies to a profile that had it switched off.
- **The CarPlay log says what the car listed** while a load waits for a phone, with phones as numbers only.

## 1.0.4

- **The floating picker shows at every switch-on.** It no longer skips the picker when the car is already out of Park or in a special mode, and driving off no longer closes it. It hides while the car is in Reverse and comes back after.
- **A switch-on is noticed sooner.** While the car reads as off, the app reads it every 10 seconds.
- **The picker is no longer lost when the screen wakes before the car is on.** That early check used to count as having asked, so a switch-on in the next two minutes was passed over.
- **Lane assist set to Alert is warning only.** The app used to put lane assist back in its last mode, or in Both, whichever of Alert and Assist the profile said. Assist now keeps the car's own steering mode.
- **One damaged profile file no longer takes the others with it.** It is set aside and kept, and the other drivers still work.
- **Seat ventilation you turn off stays off.** Turning the screen off and on during a drive used to send the profile's level again.
- **Two quick changes in the car are both noticed.** The second one could be missed for up to a minute.
- **A reading the car fails to give no longer hides a change.** Switching off, changing gear, unlocking or opening the door across one failed reading is still noticed.
- **The app opens while a slow load is running.** The screen used to wait for the load to finish.
- **Automatic Driver Seat stays off.** Turning it off when the app offers to also turns it off in the profile, which used to switch it on again at the next load. The offer now also comes when only the profile has it on.
- **Seat ventilation that has not been read yet is no longer taken as off.** Seat by weather and Undo wait for a real answer.
- **Turning recirculation off is offered for saving**, also with Auto Internal Circulation upon Parking on. The car only ever turns it on by itself.
- **Saving a change or the current settings keeps a value the car could not give at that moment.**
- **A seat or mirror move is no longer cut short by the one before it.**
- **A skipped re-check stays on the list.** After a car software update, skipping a setting in Check settings used to mark it as checked on the new software.
- **More of the app can be translated.** The photo messages, the sunshade's Open and Closed and a few labels are now in the language file.

## 1.0.3

- **Seat by weather is part of the load.** Undo now turns the seat off again. A car that connects a few seconds late still gets the seat. A refused seat is named in the Loaded bubble, and a special mode that has the seat is left to it. A car with only seat heating or only ventilation can use the rule.
- **Check settings asks about Dual the right way round.** It used to ask whether the car showed Off when Dual was on.
- **The Last driver label on the floating picker** has room around its text.

## 1.0.2

- **New app icon.** Three driver cards behind a car, on a deep blue.
- **CarPlay follows a phone after you set off.** Moving CarPlay to a profile's phone no longer stops when the car starts moving. A request already sent finishes, and the wait for the phone to join carries on. It still stops if a newer load, Guest or an Undo takes over.

## 1.0.1

- **Seat by weather.** A driver can have their seat heated or ventilated from the outside temperature when their profile loads. Set it under Seat heating / ventilation by choosing Automatic by weather, then picking the temperature to heat below and the temperature to ventilate above, each with a Low or High level. It only acts on the driver's seat, and only if that seat is off. The temperature is the car's outside reading, because the head unit has no cabin reading to use. Checked on a Sealion 7 Premium.
- **Settings last used is gone.** Climate control, Seat heating / ventilation and the heated steering wheel now apply the values saved in the profile, like every other setting. A profile that used Settings last used keeps the values it had recorded as its fixed values.
- **Climate.** Sync is now Dual, as on the car's own screen, and sits above the temperatures. With Dual off there is one Temperature and the passenger's folds away.
- **Short lists are switches.** A choice of a few short options, such as Cluster centre display, is drawn as a row of segments, not a drop-down.
- **Automatic Driver Seat.** Ticking the driver seat position, or saving seat and mirror positions, now offers to turn off the car's Automatic Driver Seat, because it can interfere when a saved position is restored. You can leave it on. The seat position editor carries a note too.
- **Recirculation at Park.** When the car's Auto Internal Circulation upon Parking is on, the car turns recirculation on by itself as it is parked. The changes prompt no longer offers that as something you changed.
- **Start-up picker.** The picker could look frozen when the car was slow to answer, for example after the A/C was started remotely a while before getting in. A tap now closes it at once and the profile loads in the background.
- **Start-up log.** `startup-log.txt` records each sign of arrival and what was done with it. The Car report has a Start-up section, a CarPlay section and a Temperatures section.
- **Your phone.** Adding a phone to a profile that had none starts the connection and CarPlay again.
- **Seat and mirror moves.** Once the car has answered for the driver's door, an unknown door reading counts as open.

## 1.0.0

- **Moving CarPlay to a profile's phone works on a real car.** Checked in both directions between two phones. Following a phone that joins later (up to four minutes after a load) has not been tried on a car yet.
- **Instrument mileage.** The car numbers it 1 ODO, 2 Trip A, 3 Trip B (4 and 5 are hybrid trips); the app had 4 and 5 for Trip A and B, so a car showing Trip A was held, with Instrument brightness beside it.
- **Check settings.** The log now records the car's own numbers for every pass and hold, not only for a fail, and results for rows the app no longer has are dropped.
- **The settings validated on a real car now show to every owner of that model.** 88 fields checked on a Sealion 7 Premium (model code 208) are listed in its vehicle file and shown without each owner checking them again; an owner's own failed check still hides a field on their car. A car update does not hide anything. A model the app does not know has an opt-in in Settings to use those settings, with a warning.
- **Three more alert rows** under Safety Alert Broadcast: Leaving the Vehicle Not in P, No Key Detected and Driver Monitoring Assist. Check settings tests Safety Alert Broadcast last and alone, because BYD's page hides the others while it is off.
- **Instrument mileage fixed.** BYD's page writes Trip A as 4 and Trip B as 5 but reads them back as 2 and 3; the app wrote the read numbers, so a car without a hybrid battery ignored it.
- **Home screen card removed from Settings.** The car already has an app under the name the card needs, so the add-on cannot be installed.
- **Navigation display on the dashboard** (Off, Simple, Small, Full) is offered again, written as the Android setting BYD's own page uses (`moet_extension_navi_display_mode`). Not yet run on a car: it stays hidden until Check settings shows it works.
- **Tailgate opening height removed.** It belongs to the car, not to a driver, and the car did not take writes of it.
- **The driver picks.** Settings no longer has detection sources or a picker style: at switch-on a floating window waits for a tap, or pick in the app. The car key and card, memory slots, NFC tag and hotspot are no longer ways to recognise a driver.
- **Car probe.** The key, card and seat-memory steps are gone; the seat step stays for the position scale.
- **Changes at park.** The prompt reads "Was: X, Now: Y". Drivers screen cards slide when the status line appears.
- **Sunshade.** Opens and closes on profile load (the car needs a 255 after the position), and the slider reads Closed to Open.
- **Controls.** Checkboxes, sliders and On | Off switches share one look; the soft shading option is gone because it is always on.
- **Depth.** The screens now share one physical hierarchy of heights (floor, sunk, control, main action, card, featured, overlay), soft gradient fills, and a single press that sinks the whole card or button. Every height and every movement comes from `Elevation`, and tests keep new screens in line.
- Profile photos, CarPlay move, the check-panel log and the debug state dump were pulled out into their own modules with tests.

## 0.8.5

The version the app was at when this changelog started. Earlier history is in the commit log.
