# How NX Extras works

It's one Android app with nine doors. Behind each door is a separate program that draws its screen by hand and listens to the same 15 buttons. NX Redux Mobile sees nine apps and lists each of them.

```mermaid
flowchart LR
  launcher["NX Redux Mobile"] --> apps["Music, Racing, Weather, Clock, Feeds, Speed"]
  launcher --> reader["Reader"]
  buttons["15 buttons"] --> pad["One translator for all of them"]
  pad --> apps
  pad --> reader
  apps --> kotlin["Kotlin, drawn pixel by pixel"]
  reader --> sdl["SDLReader and MuPDF in C++, in a separate process"]
  apps --> card["Music, podcasts and settings on the console"]
  apps --> net["Weather, races, feeds, radio"]
  launcher --> two["Lights and Shortcuts"]
  pad --> two
  two --> helper["The helper, in a separate process"]
  keys["F1, F2 and Fn"] --> helper
  helper --> jobs["What you gave them to do"]
  two --> led["The console's light driver"]
  helper --> led
```

| Part | Folder | What it does |
|---|---|---|
| Buttons, files, network | `app/src/main/java/com/nxextras/core` | Turns whatever the console sends into 15 buttons, finds the card, fetches pages |
| The two toolkits | `app/src/main/java/com/nxextras/ui` | The looks that Weather, Feeds and Speed had on the Linux handhelds, drawn again for Android. And NX Redux's settings, which Lights and Shortcuts wear |
| Music | `app/src/main/java/com/nxextras/music` | One player with four faces: `nx`, `classic`, `cassette` and `boombrick` |
| Racing, Clock, Weather, Feeds, Speed | A folder each, next to Music | One program each |
| Reader | `app/src/main/cpp/reader`, `app/src/main/java/com/nxextras/reader` | The small layer that lets SDLReader believe it's still on a TrimUI Brick |
| Lights | `app/src/main/java/com/nxextras/lights` | The looks, the rules for which light wins, and the few lines that talk to the console's light driver |
| Shortcuts | `app/src/main/java/com/nxextras/keys` | What F1, F2 and Fn do, and the helper that listens for them |
| Pictures, fonts, licences | `app/src/main/assets` | One folder for each program, with the licence of whatever came from elsewhere |
| The installer | `tools/install.sh` | Puts the app on the console, sets its permissions, checks the buttons |
| Printed Buttons | `tools/printed-buttons/` | A key map for the four buttons of the Hammer Pro U, with names for F1 and F2, [only if you ask for it](printed-buttons.md) |
| The home server | `tools/speed-server.py` | Seventy lines of Python for Speed to measure against |
| The two fetchers | `tools/fetch-fonts.sh`, `tools/reader-deps.sh` | Get what the build needs and the repository doesn't hold |

## Decisions worth knowing

1. One app, nine entries. Music has to go on playing while you're in Racing, and one app needs its permissions only once.
2. The originals are the measure. Screens, wording and buttons follow the programs they come from, down to the small habits. Where something is different, there was a reason: no Spotify, no YouTube, no pictures of other people's brands.
3. The four looks share one player. A look only draws and asks, so the song doesn't notice the change.
4. Reader is the original. Books are hard, and SDLReader does them well, so it was built for Android as it is. A thin layer turns the console's buttons into the Brick's.
5. Racing downloads its data. The original brings all seasons along. Their licence rules out commercial use and this one's doesn't, so the two can't share a package. The first start needs Wi-Fi, and after that the last download is kept.
6. Speed looks at the slowest second. An average hides the gaps, and the gaps are what make a film stop.
7. Every press goes through one translator. Consoles send different codes for the same button. If one is wrong, there's one file to change, and the button check shows which.
8. The console's light driver does the breathing and the blinking by itself. Lights only tells it what to do, so nothing has to stay awake for a glow. Only following something keeps the helper busy. For the picture, version 1.0.0 took about 2 percent of one processor core on my Hammer. Now the graphics chip shrinks the picture to 64 by 48 dots first, and in the emulator the helper gets by with half.
9. The helper asks Android for the buttons only while there's a shortcut to listen for. Android lets go of every held button when an app starts or stops listening. In a race that's the accelerator, which is how I found out. So the helper never stops while you're holding something.
10. NX Redux Mobile looks for the memory card when it opens, and again whenever it comes back to the front. After a restart it's too early by about half a second. So the helper puts an empty, see-through screen in front of it and takes it away once the card is there. That's enough to make NX Redux look again, and nothing in it has to be changed.
11. Lights never goes brighter than TrimUI's own settings do. They're small lights, and I'd like to keep them.

## The numbers

| What | Value | How it was measured |
|---|---|---|
| Apps in one install | 9 | Counted. Every one of them began as somebody else's idea, [here is whose](../README.md#thanks) |
| Kinds of music file that play | 7 | MP3, FLAC, OGG, Opus, WAV, M4A and AAC, each played in the emulator, 23 December 2026 |
| Seasons of racing | 77 | 1950 to 2026. The first and the last were opened in the emulator |
| Wi-Fi samples per second | 4 | Read in the code. A test takes about 20 seconds |
| Lights you can set | 5 | The sticks, the triggers, the bar on the back, SELECT and START. Inside there are 24 small ones |
| Shortcuts on two buttons | 18 | Nine ways to press F1, and the same nine for F2 |
| What the helper adds to a press | About 1 ms | 40 presses on the Hammer Pro U arrived after 1.6 to 1.8 ms without it and after 2.5 to 2.6 ms with it, 28 December 2026 |
| A PlayStation 2 race with the helper | 59.8 pictures a second | The same as without. Three rounds of 40 seconds each way on the Hammer Pro U, 28 December 2026 |
| Size of the download | 68 MB | The release build. Reader and its fonts take 27 of them |
| Code | About 20,200 lines of Kotlin | Counted. Reader's C++ comes on top and is SDLReader's |

## Run the tests

`bash tests/test-install.sh` tries the installer on a pretend console, 51 checks in all: which file it takes, what it does with the printed buttons, whether it has the app translated for the processor, and whether it switches the helper on and off and otherwise leaves it alone.

`./gradlew testDebugUnitTest` runs 463 tests, for Lights, Shortcuts, the wait for the memory card, the Boombrick look and the parts of Music that have to do sums. A wrong colour is a matter of taste, but a button that stays stuck in a game isn't.

Everything else has none that run by themselves yet. It was checked by hand and by scripts that press the buttons in an emulator and take pictures. [Limits](limits.md) says what was looked at and what wasn't.
