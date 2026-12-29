# The clean setup

No bloat, no ugly menus, nothing on the screen you didn't ask for. You press power, your animation plays, and there's one plain list with your games. The music, the weather, the books and the rest are a shoulder button away. It's simple, it's minimal, and it still does everything.

It feels like a different system. It isn't one. Underneath is the same Android the console came with, straight from TrimUI: no root, no other firmware, none of its files replaced or deleted. You add a few apps and flip a few switches, and [you can flip them all back](#take-it-back).

This is mine, from the start animation to the last tool:

https://github.com/user-attachments/assets/6665c322-bbf0-4e81-8f8a-a24604305c50

Set aside an evening. Most of it is copying games.

## What changes, and what doesn't

| What you change | What stays the way it came |
|---|---|
| Four things in Android's settings: the screen lock, the wallpaper, USB debugging, and which app is home | Android, the way TrimUI made it |
| One switch, so that TrimUI Station stops opening by itself | TrimUI Station. It's still there if you ever miss it |
| Four more apps: NX Redux Mobile, NX Extras, Printed Buttons and Boot Animation | The apps that were there |
| What the four letter buttons send: a key map, one TrimUI setting, and four lines each for some of the emulators | The buttons' settings in the firmware, which come back when you switch it off |
| What plays at the start: one setting and one folder | The TrimUI logo before it |
| The lights, and what F1, F2 and Fn do | TrimUI's own light settings. They're back when you switch off My lights |
| The layouts and two touch buttons inside NX Redux Mobile | Your games and your saves |

## What you need

| What | Why | Where |
|---|---|---|
| A TrimUI Brick Hammer Pro U | The steps for the buttons and the animation are for its firmware. The rest works on other Android handhelds too | |
| A Mac or Linux computer, a USB-C cable that carries data, and Android's platform tools | Three of the steps run from there | [developer.android.com](https://developer.android.com/tools/releases/platform-tools) |
| NX Redux Mobile 0.9.0 | The launcher. Most of the good looks are its doing | [Its release page](https://github.com/nx-redux/nx-mobile/releases) |
| NX Extras and Printed Buttons | The nine tools, and the buttons put right | [Releases](https://github.com/triplepoint-one/nxredux-mobile-extras/releases) |
| Boot Animation | The first thing you see | [Its page](https://github.com/triplepoint-one/hammer-boot-animation) |
| A card with your games and your music | You bring the games. There are none here, and no links to any | |

## 1. Tell Android to keep it down

1. Go through Android's first start. For the screen lock, choose None. Nobody wants to type a PIN before every game.
2. TrimUI Station says hello at every start. Open it, go to the Homepage tab, and switch off "Run Trimui Station when startup". Now it waits until it's asked.
3. Choose a black wallpaper. You'll see it for two or three seconds before the launcher appears, and black looks as if you meant it.
4. Switch on USB debugging, as in [the first two steps here](install.md#install).

## 2. Install the launcher and the tools

Put `NXReduxMobile-v0.9.0.apk`, the two apps from here and `install.sh` into one folder on the computer. Plug in the cable, and in that folder run:

```bash
bash install.sh --nx NXReduxMobile-v0.9.0.apk
```

If the computer doesn't find the console, or loses it halfway, try another cable before you blame anything else. Ask me how I know.

Now open NX Redux Mobile on the console. Allow it to see all files and pick the folder it should call home. I'd take the card, because then everything moves along with it. It makes a folder for every console in there, and that's where your games go.

## 3. Make it the home screen

In NX Redux Mobile, open Tools, NX Settings, System and switch on "Use as home screen". Android asks once whether you're sure. You are. Choose NX Redux Mobile, and Always.

From now on the console starts there, and that's where you land when you leave an app. This is the moment it stops feeling like a tablet with buttons.

## 4. Take everything off the screen that isn't a list

This is the big one. In Tools, NX Settings, Layouts:

| Page | Set this |
|---|---|
| Home | Layout to List |
| Games | Layout to List |
| Consoles | Layout to List, and Background to None |
| Collections | Layout to Minimal |
| Tools | Layout to List |

To change a layout, press A on it, go left or right, and press B.

What's left is five pages of plain words, and L1 and R1 take you from one to the next. That's what you see in the film. When nobody's filming, my Consoles page is on Carousel, with a drawing of each console.

Still too much? Switch Visible off for Home and Games, and Name and Count off under Page title. "Reset to defaults" at the bottom of Layouts brings all of it back.

## 5. Put the tools in the list

1. In Tools, open All Apps.
2. On Music, Reader, Weather, Feeds, Clock, Racing, Speed, Lights and Shortcuts, press Menu and then Add to Tools.
3. Do the same with any other Android app you'd miss.

## 6. Put the buttons right

The console tells every app that A is B and X is Y. I don't know who won that argument either. This line on the computer settles it, and [this page](printed-buttons.md) says what it changes:

```bash
bash install.sh --printed-buttons
```

If save and load buttons are floating on top of your games, those are for fingers. In NX Settings, Controls, Shortcuts, set Touch button 3 and Touch button 4 to None.

## 7. Choose how it starts

Install [Boot Animation](https://github.com/triplepoint-one/hammer-boot-animation/blob/main/docs/install.md), open it, look through the six and press A on the one you like. The TrimUI logo still comes first, because it lives where an app can't reach. After that, the stage is yours.

## 8. Pick a colour, and give F1 and F2 a job

1. Open Lights, switch on My lights, and go left and right on Look until one of them looks like you.
2. For F1, F2, Fn and the lights that follow your game, switch on the helper. It's one more line on the computer, and [here's what it sees](privacy.md#the-helper):

```bash
bash install.sh --helper
```

3. Open Shortcuts and press F1. Pick a job for it, and then one for F2. If you can't decide, take the next look for one and the next song for the other.
4. Want to save your game without opening a menu? Give Save State the shortcut MENU and F1, and Load State MENU and F2. [How that works](features.md#shortcuts).

## Check that it works

Switch the console off and on. You should see TrimUI's logo, your animation, a black screen for two or three seconds, and then your list. No dock, no TrimUI Station, no questions.

## Take it back

| Step | How |
|---|---|
| The animation | `bash install.sh remove`, with the installer from Boot Animation |
| The buttons | `bash install.sh --factory-buttons`, with the one from here |
| The lights | In Lights, switch off My lights |
| F1, F2 and Fn | `bash install.sh --no-helper`, with the one from here |
| The lists | NX Settings, Layouts, Reset to defaults |
| The home screen | Switch off "Use as home screen" |
| TrimUI Station | In its Homepage tab, switch "Run Trimui Station when startup" on again |
| The screen lock, the wallpaper, USB debugging | Android's Settings, where you changed them |
| The apps | Android's Settings, Apps, Uninstall |

## What was tried where

| Step | State | Where |
|---|---|---|
| The five layouts in step 4 | Tested | My Hammer Pro U, NX Redux Mobile 0.9.0, 28 December 2026. They're the ones in the film |
| Hiding pages in step 4, and the names of the pages and switches in steps 3, 5 and 6 | Bench only | NX Redux Mobile 0.9.0 in an Android 15 emulator, 27 December 2026 |
| TrimUI Station, the black wallpaper, the start into NX Redux Mobile | Tested | My Hammer Pro U, 27 December 2026 |
| The lights, F1, F2 and Fn | Tested | My Hammer Pro U, 28 December 2026, with [a few gaps](limits.md#tested-where) |
| Boot Animation | Tested | [Its list](https://github.com/triplepoint-one/hammer-boot-animation/blob/main/docs/limits.md) |
| All eight steps in one go, on a console fresh from the box | Not tested yet | |

NX Redux Mobile is the work of Mohammad Syuhada ([@mohammadsyuhada](https://github.com/mohammadsyuhada)) and [everybody behind NX Redux](https://github.com/nx-redux). If your console looks better after this, that's mostly them.
