# Driver Profiles 1.0.7

Two features people asked for: the seat can move out of the way when you park, and each driver can have their own car language. Update over 1.0.6 by installing the new APK. It is signed with the same key.

**New**

- **Move the seat back when you park.** Switch it on in **Settings > Parking**. Each time you shift into Park, the driver's seat goes back and down, so a taller person can get in. Two sliders set how far. It is off until you switch it on, and it works for every driver.
  - Give it a few seconds before you open the door. Opening the driver's door stops the seat. Switching the car off does not.
  - It also only moves when you are in Park.
  - The car's own **Automatic Driver Seat** is kept off while this is on, because both move the same seat.
  - Load a profile with a saved seat position to bring the seat back. Make sure nobody is in the way behind the driver.
- **Car language.** Tick it under **Cabin** in a profile, and the car's screens change to that language when the profile loads in Park. It offers all the languages supported by the car. The app itself stays in English.
  - It needs one new permission. Tap **Start** on the **Background helper** row in Settings, or run `adb shell pm grant com.chrisfriday.driverprofiles android.permission.CHANGE_CONFIGURATION`.

Both new features work straight away on a Sealion 7 Premium. On other models, Car language needs a pass in Check settings first, and the seat option appears once the seat position has passed there.

The full list is in the changelog.

**Tested on** an Australian Sealion 7 Premium. Android Auto is still untested.

**Safety.** Use it only while parked. Some settings switch off driver-assistance and safety systems. That is your choice and your risk. Read the README disclaimer before installing.

**Installing.** Download `driverprofiles.apk` below. Only install APKs from this page, since an update must be signed with the same key.
