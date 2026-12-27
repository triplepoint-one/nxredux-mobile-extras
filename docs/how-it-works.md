# How NX Extras works

It's one Android app with seven doors. Behind each door is a separate program that draws its screen by hand and listens to the same 15 buttons. NX Redux Mobile sees seven apps and lists each of them.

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
```

| Part | Folder | What it does |
|---|---|---|
| Buttons, files, network | `app/src/main/java/com/nxextras/core` | Turns whatever the console sends into 15 buttons, finds the card, fetches pages |
| The two toolkits | `app/src/main/java/com/nxextras/ui` | The looks that Weather, Feeds and Speed had on the Linux handhelds, drawn again for Android |
| Music | `app/src/main/java/com/nxextras/music` | One player with three faces: `nx`, `classic` and `cassette` |
| Racing, Clock, Weather, Feeds, Speed | A folder each, next to Music | One program each |
| Reader | `app/src/main/cpp/reader`, `app/src/main/java/com/nxextras/reader` | The small layer that lets SDLReader believe it's still on a TrimUI Brick |
| Pictures, fonts, licences | `app/src/main/assets` | One folder for each program, with the licence of whatever came from elsewhere |
| The installer | `tools/install.sh` | Puts the app on the console, sets its permissions, checks the buttons |
| Printed Buttons | `tools/printed-buttons/` | A key map for the four buttons of the Hammer Pro U, [only if you ask for it](printed-buttons.md) |
| The home server | `tools/speed-server.py` | Seventy lines of Python for Speed to measure against |
| The two fetchers | `tools/fetch-fonts.sh`, `tools/reader-deps.sh` | Get what the build needs and the repository doesn't hold |

## Decisions worth knowing

1. One app, seven entries. Music has to go on playing while you're in Racing, and one app needs its permissions only once.
2. The originals are the measure. Screens, wording and buttons follow the programs they come from, down to the small habits. Where something is different, there was a reason: no Spotify, no YouTube, no pictures of other people's brands.
3. The three looks share one player. A look only draws and asks, so the song doesn't notice the change.
4. Reader is the original. Books are hard, and SDLReader does them well, so it was built for Android as it is. A thin layer turns the console's buttons into the Brick's.
5. Racing downloads its data. The original brings all seasons along. Their licence rules out commercial use and this one's doesn't, so the two can't share a package. The first start needs Wi-Fi, and after that the last download is kept.
6. Speed looks at the slowest second. An average hides the gaps, and the gaps are what make a film stop.
7. Every press goes through one translator. Consoles send different codes for the same button. If one is wrong, there's one file to change, and the button check shows which.

## The numbers

| What | Value | How it was measured |
|---|---|---|
| Apps in one install | 7 | Counted. Every one of them began as somebody else's idea, [here is whose](../README.md#thanks) |
| Kinds of music file that play | 7 | MP3, FLAC, OGG, Opus, WAV, M4A and AAC, each played in the emulator, 23 December 2026 |
| Seasons of racing | 77 | 1950 to 2026. The first and the last were opened in the emulator |
| Wi-Fi samples per second | 4 | Read in the code. A test takes about 20 seconds |
| Size of the download | 67 MB | The release build. Reader and its fonts take 27 of them |
| Code | About 11,600 lines of Kotlin | Counted. Reader's C++ comes on top and is SDLReader's |

## Run the tests

There are none that run by themselves yet. Everything was checked by hand and by scripts that press the buttons in an emulator and take pictures. [Limits](limits.md) says what was looked at and what wasn't.
