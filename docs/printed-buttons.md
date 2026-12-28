# Buttons that do what's printed on them

The Hammer Pro U has the letters of a Nintendo handheld on its buttons, A on the right and B at the bottom. Inside, it tells Android that it's an Xbox controller, where A is at the bottom. So every app that says "press A" gets it wrong by one thumb.

This is optional, and it puts that right in every app. Without it the apps work too, with [the lower button as A](install.md#good-to-know-on-a-hammer-pro-u).

| Marked | Where | What apps hear today | What they hear with it |
|---|---|---|---|
| A | Right | B | A |
| B | Bottom | A | B |
| X | Top | Y | X |
| Y | Left | X | Y |
| F1, F2 | | Two buttons without a name | F1 and F2 |

The last line is for NX Redux Mobile. Without a name it can't tell the two apart. With one, you can [save with MENU and F1 and load with MENU and F2](features.md#shortcuts).

## Switch it on

1. Download `Printed-Buttons-1.0.0.apk` from the [releases page](https://github.com/triplepoint-one/nxredux-mobile-extras/releases) into the folder with `install.sh` and NX Extras.
2. If a game is open in NX Redux Mobile, leave it.
3. Plug in the cable and run this:

```bash
bash install.sh --printed-buttons
```

4. The console opens the button check. Press the button marked A once. If an A arrives, the installer does the rest. If a B arrives, or nothing within a minute, it takes everything back and says so.

## Switch it off

```bash
bash install.sh --factory-buttons
```

The console is then as it came. Buttons you mapped yourself stay the way you mapped them, both times.

## What it does

| Part | What changes | Why |
|---|---|---|
| Printed Buttons, an app of 21 KB without code and without permissions | Android gets a key map for these four buttons, and a name for F1 and F2 | It's the way Android itself offers for this, so nothing has to be unlocked |
| One setting of TrimUI's, "Confirmation button" | TrimUI's own menus follow | They'd be the wrong way round otherwise |
| Four lines in the settings of up to 24 emulators in NX Redux Mobile | Games on PlayStation, Sega, arcade and the like keep their buttons in place | NX Redux Mobile plays those by place, and the places have just moved |

Game Boy, NES, Super Nintendo, Nintendo 64, DS, Dreamcast and the others that NX Redux Mobile plays by letter don't need the third part. A is simply A there now.

The four lines are the ones NX Redux Mobile writes itself when you change the buttons under Settings, Emulation, Default settings, then the emulator, then Button Mapping. If you'd rather do it by hand, that's the page.

## What it can't do

1. It's made for one console and one firmware, `TG4070_B15_EN_U_02_20261207`. Android keeps the names of two things it needs to itself, so they're in there as numbers. If an update of the console moves them, the buttons go back to the factory order. Run the installer with `--printed-buttons` again after an update. It checks, and takes the rest back if the key map no longer works.
2. To Android, the console's buttons and a real Xbox 360 controller look the same. Plug one in, and its A and B change places too.
3. Android games that go by place notice it as well. There, choose the buttons in the game, if it lets you.
4. A single game that you mapped by hand keeps its mapping. If its buttons feel swapped afterwards, change them on that game's Button Mapping page.
5. The settings it writes are the ones of NX Redux Mobile 0.9.0. Its next version keeps some of them in other folders, so run the installer once more after that update.
6. If you let TrimUI's settings reset the buttons, TrimUI's menus go back. The other two parts stay.

## Tested where

| What | State | On what | Version and day |
|---|---|---|---|
| The key map: A arrives as A | Tested | The Hammer Pro U, switched on with this installer. B, X and Y come from the same map, and an emulator with pretend buttons got them right | 1.0.0-beta.1, 28 December 2026 |
| TrimUI's own menus | Tested | The Hammer Pro U, in TrimUI's settings | 1.0.0-beta.1, 28 December 2026 |
| In a game | Tested | The Hammer Pro U with NX Redux Mobile 0.9.0: one Game Boy game, which goes by letter, and one PlayStation game, which goes by place | 1.0.0-beta.1, 28 December 2026 |
| In games for the other consoles | Bench only | The Button Mapping page of NX Redux Mobile 0.9.0 in the emulator, for both Mega Drive emulators. The rest get the same four lines | 1.0.0-beta.1, 27 December 2026 |
| Switching it on | Tested | A Mac and the Hammer Pro U. Its 24 sets of game settings had the four lines already, and the installer left them alone | 1.0.0-beta.1, 28 December 2026 |
| Updating it from the beta | Tested | The Hammer Pro U. A still arrives as A, and the game settings stayed as they were | 1.0.0, 28 December 2026 |
| F1 and F2 with a name: saving and loading in NX Redux Mobile with MENU held | Tested | The Hammer Pro U, in a game | 1.0.0, 28 December 2026 |
| Switching it off, and on again | Tested | The Hammer Pro U. Off, A arrives as B again, as from the factory, and the game settings are back to how they came | 1.0.0, 28 December 2026 |

## Build it yourself

The app is a handful of small files in [`tools/printed-buttons`](../tools/printed-buttons). You need the Android SDK with build-tools 36.0.0 and platform 36, and Python 3:

```bash
ANDROID_HOME=/path/to/your/sdk bash tools/printed-buttons/build.sh
```
