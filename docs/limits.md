# What it can't do, and what was tested

## Limits

1. It has had one day on one console. All seven apps opened and worked, but nobody has gone through every screen there. The details come from an emulator, which knows Android and doesn't know the speaker, the battery or your thumbs.
2. The apps have no tests that run by themselves. Only the installer's button step has some. Every screen was opened and looked at, once or many times.
3. Music plays MP3, FLAC, OGG, Opus, WAV, M4A and AAC. AIFF, WMA, APE and WavPack don't show up in the lists. Apple Lossless in an M4A file only plays if the console can decode it. If it can't, the song is skipped.
4. There's no Spotify, no other streaming account and no video.
5. Lyrics come from a public collection. For many songs it has none, and now and then it has the wrong ones.
6. Racing has no live timing. Results show up when the archive has them, so don't cancel the evening news. The forecast reaches 16 days ahead. One old track has no drawing: Casablanca, 1958. Sorry, Casablanca.
7. Weather's sun and moon are calculated or forecast for the place, and the hours are written the American way, 03:30 PM.
8. Clock's weather starts out in Taipei until you choose a city.
9. Feeds shows what a site puts into its feed. Reddit wants a login since December 2026, so its feeds stay empty.
10. Reader can't open books with copy protection.
11. Speed's walk mode and its cleanest numbers need a computer at home that runs the small server.
12. NX Extras wants a wide screen. On an upright phone it turns itself sideways.
13. The Hammer Pro U reports A as B and X as Y, and the other way round. NX Extras takes what it's told, as NX Redux Mobile does. The lower button, marked B, opens, and the right one, marked A, goes back. On the day of the test, an earlier build of the [printed buttons](printed-buttons.md) had put them right, so nobody has used the seven apps with swapped buttons for long.
14. In the pictures, the lists and menus of Music's NX look have smaller letters than on the Hammer Pro U, by about a quarter. The emulator had finer print than the console.

## Tested where

"Tested" means it ran on the real thing. "Bench only" means something stood in for the real thing. "Not tested yet" means nobody has run it.

The console was a TrimUI Brick Hammer Pro U with Android 15, firmware `TG4070_B15_EN_U_02_20261207`, and NX Redux Mobile 0.9.0. The emulator is Android 15 on a Mac with 2048 by 1536 pixels, which is the console's screen doubled.

| Feature | State | On what | Version and day |
|---|---|---|---|
| All seven apps, opened and used | Tested | The Hammer Pro U, with NX Redux Mobile 0.9.0 and its A, B, X and Y put right. The details are in the rows below | 1.0.0-beta.1, 27 December 2026 |
| The installer from a Mac | Tested | The Hammer Pro U, with NX Redux Mobile 0.8.1, and with the signed apps next to 0.9.0 | 1.0.0-beta.1, 27 and 28 December 2026 |
| The installer from Linux | Not tested yet | | |
| Updating, and the installer's options | Bench only | The emulator, next to NX Redux Mobile 0.8.1 | 1.0.0-beta.1, 23 December 2026 |
| Music: folders, albums, playlists, three looks, bars, lyrics | Bench only | The emulator, with invented songs. Lyrics fetched for one real title | 1.0.0-beta.1, 23 December 2026 |
| Music: MP3, FLAC, OGG, Opus, WAV, M4A, AAC, and skipping broken files | Bench only | The emulator, one file of each | 1.0.0-beta.1, 23 December 2026 |
| Music plays on behind another app | Bench only | The emulator, behind NX Redux Mobile | 1.0.0-beta.1, 23 December 2026 |
| An hour of music behind a game | Not tested yet | | |
| Music pauses when the headphones come out | Not tested yet | | |
| Radio: countries, stations, playing | Bench only | The emulator. The directory was the real one, the station an invented one | 1.0.0-beta.1, 23 December 2026 |
| Podcasts: charts, subscribing, episodes, downloading | Bench only | The emulator. The charts were the real ones, the podcasts invented | 1.0.0-beta.1, 23 December 2026 |
| Racing: next race, calendar, results, standings, tracks | Bench only | The emulator, with the real seasons 2026 and 1950 and an invented one | 1.0.0-beta.1, 23 December 2026 |
| Weather: places, four pages | Bench only | The emulator, with real forecasts for three cities | 1.0.0-beta.1, 23 December 2026 |
| Weather: a key for WeatherAPI.com, typed on a phone | Not tested yet | Somebody with a key has to try it | |
| Clock, timer, stopwatch, its weather | Bench only | The emulator | 1.0.0-beta.1, 23 December 2026 |
| Feeds: reading, adding, pictures | Bench only | The emulator, with the six real feeds it brings along and four invented ones | 1.0.0-beta.1, 23 December 2026 |
| Reader: PDF, EPUB, CBZ, settings, remembering the page | Bench only | The emulator, with files made for the test | 1.0.0-beta.1, 23 December 2026 |
| Reader with a thick PDF | Not tested yet | | |
| Speed: over the internet, home server, walk mode, history | Bench only | The emulator, which has no real Wi-Fi | 1.0.0-beta.1, 23 December 2026 |
| All 15 buttons | Tested | The Hammer Pro U, with the button check. All arrive | 1.0.0-beta.1, 27 December 2026 |
| Printed buttons, switched on | Tested | The Hammer Pro U, with NX Redux Mobile 0.9.0: in an app, in TrimUI's settings, in one Game Boy game and in one PlayStation game. [More about it](printed-buttons.md#tested-where) | 1.0.0-beta.1, 28 December 2026 |
| Printed buttons, switched off again | Bench only | The emulator, with NX Redux Mobile 0.9.0 | 1.0.0-beta.1, 27 December 2026 |
| Building the app | Tested | macOS 27.3 with the libraries for Reader built before. The full download from nothing hasn't been run in one go | 1.0.0-beta.1, 23 December 2026 |
| Any other console | Not tested yet | | |

## The console's turn

These are the questions for the real Hammer Pro U, and what it has answered so far.

| Question | Answer |
|---|---|
| Does the installer get through? | Yes, from a Mac |
| Do all 15 buttons arrive? | Yes. MENU is a button like the others. A and B are swapped, and so are X and Y |
| Do the printed buttons go on and off with this installer? | On, yes, and they were right in an app, in TrimUI's settings and in two games. Off is Not tested yet |
| Is the text the right size, in all seven apps? | Not tested yet |
| Does the music go on for an hour behind a game, and with the screen off? | Not tested yet |
| Does it pause when the headphones come out? | Not tested yet |
| Does Speed notice when the console changes to another access point, and does walk mode follow you around? | Not tested yet |
| How much battery does an hour of music take? | Not tested yet |
| Does Reader open a thick PDF without a break for coffee? | Not tested yet |
