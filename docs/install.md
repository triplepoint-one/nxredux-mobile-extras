# Install NX Extras

Slowly, one step after the other. Everything here can be undone, and further down it says how.

## Before you start

| You need | Why | Where |
|---|---|---|
| A TrimUI Brick Hammer Pro U, or another device with buttons, Android 11 or newer and a 64-bit ARM chip | The apps are made for its screen and its 15 buttons | |
| NX Redux Mobile, if you want everything in one plain list | The nine apps go into its Tools. They work without it too | [Its release page](https://github.com/nx-redux/nx-mobile/releases) |
| A Mac or Linux computer and a USB-C cable that carries data | The installer runs there and sets everything up in one go | |
| Android's platform tools on that computer | They bring `adb`, the program that talks to the console | [developer.android.com](https://developer.android.com/tools/releases/platform-tools) |

No computer at hand? [It works without one](#without-a-computer), with more tapping.

## Install

1. On the console, open Settings, then About, and tap "Build number" seven times. Android says that you are a developer now. Congratulations.
2. Go to Settings, System, Developer options and switch on USB debugging.
3. On the computer, download `NX-Extras-1.1.0.apk` and `install.sh` from the [releases page](https://github.com/triplepoint-one/nxredux-mobile-extras/releases) into the same folder.
4. Plug in the cable. Open a terminal in that folder. On a Mac, that's the app called Terminal: type `cd` and a space, drag the folder into its window and press Return. Then run:

```bash
bash install.sh
```

5. The console asks whether it may trust this computer. Say yes, and run the line again if it stopped there.
6. In NX Redux Mobile, open Tools and then All Apps. On Music, Reader, Weather, Feeds, Clock, Racing, Speed, Lights and Shortcuts, press Menu and then Add to Tools.
7. Put your songs into a folder called `Music` on the card, and your books wherever you like.
8. F1, F2, Fn, and lights that follow your game or the battery need a small helper in the background. It's off until you want it. [This is what it sees](privacy.md#the-helper), and this switches it on:

```bash
bash install.sh --helper
```

The names in step 6 are the ones in NX Redux Mobile 0.8.1 and 0.9.0. Its developers have already renamed them for the next version: Tools becomes Apps, All Apps becomes App Drawer, and the last one is called Add to Apps.

On a Hammer Pro U, press the button marked B where this page says A, or [put the buttons right](printed-buttons.md) first.

The installer deletes nothing, and you can run it as often as you want. It prints a line for everything it does. One of them says that the app is being translated for the console's processor. Android would do that by itself, a little every night. This way it's quicker from the first evening. There are a few extras too:

| Add this | And it also |
|---|---|
| `--nx NXReduxMobile.apk` | Installs or updates NX Redux Mobile from the file you downloaded |
| `--check-buttons` | Opens a page on the console that shows what each button sends |
| `--printed-buttons` | Makes A, B, X and Y send what's printed on them, on a Hammer Pro U. `--factory-buttons` takes it back. [What that changes](printed-buttons.md) |
| `--helper` | Switches on the helper behind Shortcuts and Lights, and lets it change the brightness and the warmth of the screen. `--no-helper` takes both back |
| `--speed-server http://ADDRESS:8080` | Tells Speed where your home server is |
| `--no-battery-exempt` | Leaves Android's battery saver in charge. Then it may stop the music behind a game |

Both apps are signed by Triple Point, so an update only goes on if it comes from the same place. If you'd like to check the download as well, put `SHA256SUMS.txt` from the releases page into the same folder and run `shasum -a 256 --ignore-missing -c SHA256SUMS.txt`. You want to see OK behind each name.

## Without a computer

1. Copy `NX-Extras-1.1.0.apk` onto the card, or download it on the console.
2. Open it with the console's file manager. Android asks whether that app may install others. Allow it, and go back once.
3. Open Music and allow it to read your music. Open Reader and allow all files.
4. To keep the music going behind a game, open Settings, Apps, NX Extras, Battery and choose Unrestricted.
5. For the shortcuts and the cleverer lights, open Shortcuts, go down to Helper and press A. Android's accessibility page opens. Pick NX Extras helper there and switch it on. If Android says that this setting is restricted, open Settings, Apps, NX Extras, press the three dots at the top, choose Allow restricted settings, and try again.

Two things only work after the installer has been there once: the warmer screen at night, and switching the helper on and off without a detour through Android's page.

The names of these settings can differ a little from one Android to the next.

## Check that it works

Open Music. If your songs are there, start one and press START. You're back in the launcher and the song is still playing.

If a button does something odd, plug in the cable and run this. The console shows 15 tiles, and each one lights up when its button arrives:

```bash
bash install.sh --check-buttons
```

![A page with one tile for each of the 15 buttons. Five are lit](media/14-button-check.png)

## Good to know on a Hammer Pro U

These were found on the console, with the firmware `TG4070_B15_EN_U_02_20261207`.

| You see | It means | Do this |
|---|---|---|
| A goes back and B opens | The console reports A as B and X as Y, and the other way round. Every Android app sees it that way | Go by the place: the lower button opens, the right one goes back. Or [put them right](printed-buttons.md) |
| TrimUI Station opens at every start | It's set to start by itself | Switch off "Run Trimui Station when startup" |
| A picture for two or three seconds before NX Redux Mobile appears | That's Android's wallpaper | Choose a black one |
| Save and load buttons lie on top of a game in NX Redux Mobile | They're for touch | In NX Redux Mobile: Tools, NX Settings, Controls, Shortcuts. Set Touch button 3 and 4 to None |
| F1 and F2 are both called "Key 0" in NX Redux Mobile | They don't have a name there, so it can't tell them apart | The [printed buttons](printed-buttons.md) give them one |

## A home server for Speed

Over the internet, Speed measures your provider as much as your Wi-Fi. To leave the provider out, run the server from this repository on a computer that hangs on the router by cable. It needs Python 3 and nothing else:

```bash
python3 tools/speed-server.py
```

Then tell the console where it is, with the address of that computer in your network:

```bash
bash install.sh --speed-server http://ADDRESS:8080
```

In Speed, L1 and R1 switch between the internet and your server. The server answers every device in your network as long as it runs, so stop it with Ctrl and C when you're done.

## Update

Download the new app and the new `install.sh`, put both in one folder and run the installer again. Settings, places, subscriptions and your lights stay, and so do the helper and the printed buttons. If you use those, take the new Printed Buttons along and add `--printed-buttons`.

## Remove it

1. If you switched on the printed buttons, run `bash install.sh --factory-buttons` first.
2. If you changed the lights, open Lights and switch off My lights. TrimUI's own come back.
3. On the console, open Settings, Apps, NX Extras and choose Uninstall. All nine go together, with their settings, and the helper goes with them.
4. Two things stay on the card, if you used them: the folder `Podcasts`, and the file `.scrobbler.log`. Delete them if you don't need them.
5. Switch USB debugging off again if you don't use it for anything else.

## If something goes wrong

| You see | It means | Do this |
|---|---|---|
| "adb is missing" | The computer doesn't have Android's platform tools | Install them, or put the path of `adb` in front: `ADB=/path/to/adb bash install.sh` |
| "No device found" | The cable only charges, or USB debugging is off | Try another cable, then step 2. If the computer shows the console's storage and nothing else, switch USB debugging off and on with the cable in |
| The console disappears while something large is copied | `adb` 37.0.3 can lose it, and so can a bad cable | Pull the cable and plug it in again. If it keeps happening, try another cable |
| "The console is asking for permission" | The question is waiting on its screen | Wake it, say Allow, run the installer again |
| "signed with another key" | There's an NX Extras on it from somebody else's build, or from an earlier key | Uninstall that one first. Its settings go with it |
| Music is empty, or new songs are missing | Android hasn't noticed the files yet, or the app may not read them | In Music, open Settings, Rescan library. If it still says 0 songs, allow music in Settings, Apps, NX Extras, Permissions and rescan. Songs that came over the cable may need [one more push](#songs-that-came-over-the-cable) |
| The music stops behind a game | Android's battery saver stopped it | Settings, Apps, NX Extras, Battery, Unrestricted |
| F1, F2 or Fn do nothing | The helper is off, or that button has no job yet | Open Shortcuts. The helper is the last line, and each button has a page |
| NX Redux Mobile shows an empty library after a restart | It opened before the memory card was ready | Press Power twice, so the screen goes off and on. The games come back, and nothing has to be scanned. [The helper](features.md#the-helper) keeps it from happening |
| The lights don't follow the picture or the battery | The same helper is off | Switch it on at the bottom of Lights |
| Reader asks for "All files access" every time | It's still off | Switch it on for NX Extras and open Reader again |
| Speed shows a dash behind "Wi-Fi" | Location is switched off on the console, so Android won't say which access point it's on | Switch it on, or live with the dash |

### Songs that came over the cable

Android doesn't always notice songs that `adb` has copied. This makes it look again at the storage inside the console:

```bash
adb shell content call --uri content://media/ --method scan_volume --arg external_primary
```

For songs on the card, put the card's name in place of `external_primary`, in small letters. `adb shell ls /storage` shows it. It has two groups of four signs with a line between them.

## Build it yourself

You need a JDK 21 and the Android SDK with platform 37.1, NDK 29.0.14206865 and CMake 3.31.6. The first two scripts fetch the font and build the libraries for Reader. They need about 650 MB and a few minutes:

```bash
bash tools/fetch-fonts.sh
bash tools/reader-deps.sh
./gradlew assembleRelease
```

The app is then in `app/build/outputs/apk/release`, signed with your test key. For a key that lasts, put a file called `keystore.properties` next to `settings.gradle.kts` with the lines `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. It's on the list of files Git ignores.
