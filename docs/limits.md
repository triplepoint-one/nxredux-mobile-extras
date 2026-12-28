# What it can't do, and what was tested

## Limits

1. It has had two days on one console. All nine apps opened and worked, but nobody has gone through every screen there. The details come from an emulator, which knows Android and doesn't know the speaker, the battery or your thumbs.
2. The installer, Lights, Shortcuts and a few parts of Music have tests that run by themselves. Everywhere else, every screen was opened and looked at, once or many times.
3. Music plays MP3, FLAC, OGG, Opus, WAV, M4A and AAC. AIFF, WMA, APE and WavPack don't show up in the lists. Apple Lossless in an M4A file only plays if the console can decode it. If it can't, the song is skipped.
4. There's no Spotify, no YouTube, no other streaming account and no video.
5. Lyrics come from a public collection. For many songs it has none, and now and then it has the wrong ones.
6. Racing has no live timing. Results show up when the archive has them, so don't cancel the evening news. The forecast reaches 16 days ahead. One old track has no drawing: Casablanca, 1958. Sorry, Casablanca.
7. Weather's sun and moon are calculated or forecast for the place, and the hours are written the American way, 03:30 PM.
8. Clock's weather starts out in Taipei until you choose a city.
9. Feeds shows what a site puts into its feed. Reddit wants a login since December 2026, so its feeds stay empty.
10. Reader can't open books with copy protection.
11. Speed's walk mode and its cleanest numbers need a computer at home that runs the small server.
12. NX Extras wants a wide screen. On an upright phone it turns itself sideways.
13. The Hammer Pro U reports A as B and X as Y, and the other way round. NX Extras takes what it's told, as NX Redux Mobile does. The lower button, marked B, opens, and the right one, marked A, goes back. On the day of the test, an earlier build of the [printed buttons](printed-buttons.md) had put them right, so nobody has used the apps with swapped buttons for long.
14. In the pictures, the lists and menus of Music's NX look have smaller letters than on the Hammer Pro U, by about a quarter. The emulator had finer print than the console.
15. Lights and Shortcuts are made for the Hammer Pro U. On other consoles Lights finds nothing to light, and Shortcuts needs two buttons that call themselves F1 and F2.
16. Shortcuts can't press a button for you inside a game. Saving, loading and fast forward go through NX Redux Mobile's own shortcuts, with MENU held.
17. On the Brick Pro, NX Redux's Fn switch also does contrast, saturation and exposure. Here it doesn't.
18. The helper has to be switched on by hand or with the installer, and Android warns you about it. That's Android being careful, and it's right to be.
19. The wait for the memory card after a restart needs the helper too. It stops after 20 seconds, in case the card never comes.

## Tested where

"Tested" means it ran on the real thing. "Bench only" means something stood in for the real thing. "Not tested yet" means nobody has run it.

The console was a TrimUI Brick Hammer Pro U with Android 15, firmware `TG4070_B15_EN_U_02_20261207`, and NX Redux Mobile 0.9.0. The emulator is Android 15 on a Mac with 2048 by 1536 pixels, which is the console's screen doubled.

| Feature | State | On what | Version and day |
|---|---|---|---|
| The first seven apps, opened and used | Tested | The Hammer Pro U, with NX Redux Mobile 0.9.0 and its A, B, X and Y put right. The details are in the rows below | 1.0.0-beta.1, 27 December 2026 |
| The installer from a Mac | Tested | The Hammer Pro U, with NX Redux Mobile 0.8.1, and with the signed apps next to 0.9.0 | 1.0.0-beta.1, 27 and 28 December 2026 |
| The installer from Linux | Not tested yet | | |
| Updating from the beta | Tested | The Hammer Pro U, next to NX Redux Mobile 0.9.0. The settings I compared were the same before and after | 1.0.0, 28 December 2026 |
| Updating from 1.0.0 | Tested | The Hammer Pro U. It took ten seconds, and the helper and the downloaded episodes were still there | 1.0.1, 28 December 2026 |
| Updating from 1.0.1 | Tested | The Hammer Pro U. The helper and the permissions were still there | 1.1.0, 28 December 2026 |
| The installer's other options | Bench only | The emulator, next to NX Redux Mobile 0.8.1 | 1.0.0-beta.1, 23 December 2026 |
| Music: folders, playing, pausing, the next song, the NX look with its bars | Tested | The Hammer Pro U, with invented songs in FLAC | 1.0.0-beta.1, 28 December 2026 |
| Music: albums, playlists, the Classic and the Cassette look, lyrics | Bench only | The emulator, with invented songs. Lyrics fetched for one real title | 1.0.0-beta.1, 23 December 2026 |
| Music: MP3, FLAC, OGG, Opus, WAV, M4A, AAC, and skipping broken files | Bench only | The emulator, one file of each | 1.0.0-beta.1, 23 December 2026 |
| Music: the page with the looks | Tested | The Hammer Pro U | 1.0.1, and 1.1.0 with the fourth look, 28 December 2026 |
| Music, the Boombrick look: the library, playing, the quick menu, the settings, the themes, lyrics, the queue, the equaliser, the sleep timer | Tested | The Hammer Pro U, with my own music | 1.1.0, 28 December 2026 |
| Music, the Boombrick look: missing covers | Tested | The Hammer Pro U. It has found one cover so far, while MusicBrainz was busy | 1.1.0, 28 December 2026 |
| Music, the Boombrick look: its other pages, drawn covers, sweeping | Bench only | The emulator, with invented songs, two real stations and no connection for a while | 1.1.0, 28 December 2026 |
| Music, the Boombrick look: evening out songs that are too loud or too quiet | Bench only | Measured on a computer | 1.1.0, 28 December 2026 |
| Music, the Boombrick look: the buttons on Bluetooth headphones | Not tested yet | | |
| Music plays on behind a game | Tested | The Hammer Pro U, with FLAC files behind a PlayStation 2 race, and the same race without them. I couldn't feel a difference, and the game drew as many new pictures with the music as without | 1.0.0, 28 December 2026 |
| Music, and lights that follow something, with less work for the processor | Bench only | The emulator, against 1.0.0 | 1.0.1, 28 December 2026 |
| An hour of music behind a game | Tested | The Hammer Pro U | 28 December 2026 |
| Music with the screen off | Tested | The Hammer Pro U | 28 December 2026 |
| Music pauses when the headphones come out | Tested | The Hammer Pro U, with a cable pulled out | 28 December 2026 |
| Radio: finding a station and playing it | Tested | The Hammer Pro U | 1.0.0, 28 December 2026 |
| Podcasts: downloading two episodes, and playing them from the page of their show | Tested | The Hammer Pro U | 1.0.0, 28 December 2026 |
| Podcasts: Downloads, with playing, carrying on and deleting | Tested | The Hammer Pro U | 1.0.1, 28 December 2026 |
| Podcasts: the charts | Bench only | The emulator, with the real charts | 1.0.0-beta.1, 23 December 2026 |
| Racing: calendar, results, standings, tracks | Tested | The Hammer Pro U, with the real seasons | 1.0.0, 28 December 2026 |
| Racing: the countdown to the next race | Bench only | The emulator, with an invented season. The real one was over | 1.0.0-beta.1, 23 December 2026 |
| Weather: its four pages | Tested | The Hammer Pro U, with a real forecast | 1.0.0-beta.1, 28 December 2026 |
| Weather: a key for WeatherAPI.com, typed on a phone | Not tested yet | Somebody with a key has to try it | |
| Clock, timer, stopwatch, its weather | Tested | The Hammer Pro U | 1.0.0-beta.1, 28 December 2026 |
| Timer: B while it's paused | Bench only | The emulator | 1.0.0, 28 December 2026 |
| Feeds: reading, pictures | Tested | The Hammer Pro U, with an invented newspaper | 1.0.0-beta.1, 28 December 2026 |
| Feeds: adding, and the six it brings along | Bench only | The emulator | 1.0.0-beta.1, 23 December 2026 |
| Reader: a short PDF, turning pages, zooming | Tested | The Hammer Pro U, with a file made for the test | 1.0.0-beta.1, 28 December 2026 |
| Reader: EPUB, CBZ, settings, remembering the page | Bench only | The emulator, with files made for the test | 1.0.0-beta.1, 23 December 2026 |
| Reader with a thick PDF | Tested | The Hammer Pro U | 1.0.0, 28 December 2026 |
| Speed: over the internet | Tested | The Hammer Pro U, over Wi-Fi | 1.0.0-beta.1, 28 December 2026 |
| Speed: home server, walk mode, history | Bench only | The emulator, which has no real Wi-Fi | 1.0.0-beta.1, 23 December 2026 |
| Lights: the five lights and their colours, and TrimUI's own look coming back | Tested | The Hammer Pro U. The values before and after were the same | A trial build of 1.0.0, 28 December 2026 |
| Lights: following the picture | Tested | The Hammer Pro U, behind a PlayStation 2 race | 1.0.0, 28 December 2026 |
| Lights: following the picture on after Android has lost a screenshot | Bench only | The emulator, where I could make it lose one | 1.0.1, 28 December 2026 |
| Lights: charging, low battery, screen off, your look after a restart | Tested | The Hammer Pro U, with pretended battery levels, and two restarts, one with the helper and one without | A trial build of 1.0.0, 28 December 2026 |
| Lights: following Music | Bench only | The emulator, with a folder that stands in for the light driver | 1.0.0, 28 December 2026 |
| Shortcuts: F1 and F2 pressed, held and pressed twice, Fn | Tested | The Hammer Pro U, with the lights, the next look and opening an app as their jobs. F1 and F2 once more in the finished version | A trial build of 1.0.0, and 1.0.0, 28 December 2026 |
| Shortcuts: night mode, brighter and darker | Tested | The Hammer Pro U. Volume, brightness, warmth and lights were back where they had been afterwards | A trial build of 1.0.0, 28 December 2026 |
| Shortcuts: the other jobs, and F1 and F2 together with another button | Bench only | The emulator with pretend buttons | 1.0.0, 28 December 2026 |
| The helper behind a heavy game | Tested | The Hammer Pro U, with a PlayStation 2 race. As smooth as without, and the accelerator stayed down | A trial build of 1.0.0, 28 December 2026 |
| The library after a restart: waiting for the memory card | Tested | The Hammer Pro U, with NX Redux Mobile 0.9.0. It was all there after five restarts out of five | 1.1.0, 28 December 2026 |
| The library after a restart: a slow card, and B to go on without it | Bench only | The emulator, with NX Redux Mobile 0.9.0 and a pretend card | 1.1.0, 28 December 2026 |
| Saving with MENU and F1, loading with MENU and F2 | Tested | The Hammer Pro U, with NX Redux Mobile 0.9.0 in a game, after a round in the emulator | 1.0.0, 28 December 2026 |
| The installer's `--helper` | Tested | The Hammer Pro U. It stayed on while the printed buttons were updated | 1.0.0, 28 December 2026 |
| The installer's `--no-helper` | Bench only | The emulator, next to another app's helper, which stayed on | 1.0.0, 28 December 2026 |
| All 15 buttons | Tested | The Hammer Pro U, with the button check. All arrive | 1.0.0-beta.1, 27 December 2026 |
| Printed buttons, switched on | Tested | The Hammer Pro U, with NX Redux Mobile 0.9.0: in an app, in TrimUI's settings, in one Game Boy game and in one PlayStation game. [More about it](printed-buttons.md#tested-where) | 1.0.0-beta.1, 28 December 2026 |
| Printed buttons, switched off and on again | Tested | The Hammer Pro U, with NX Redux Mobile 0.9.0. The settings of the games were back to how they came, and then as before | 1.0.0, 28 December 2026 |
| Building the app | Tested | macOS 27.3 with the libraries for Reader built before. The full download from nothing hasn't been run in one go | 1.0.0-beta.1, 23 December 2026 |
| Any other console | Not tested yet | | |

## The console's turn

These are the questions for the real Hammer Pro U, and what it has answered so far.

| Question | Answer |
|---|---|
| Does the installer get through? | Yes, from a Mac |
| Do all 15 buttons arrive? | Yes. MENU is a button like the others. A and B are swapped, and so are X and Y |
| Do the printed buttons go on and off with this installer? | Yes, both ways. On, they were right in an app, in TrimUI's settings and in two games |
| Does a game notice the helper? | No. A PlayStation 2 race ran at 59.8 pictures a second with it and without it |
| Is the text the right size, in all nine apps? | Yes, it's easy to read everywhere |
| Does the music go on behind a game? | Yes, behind a PlayStation 2 race, for a whole hour behind a game, and with the screen off |
| Does it pause when the headphones come out? | Yes |
| Does Speed notice when the console changes to another access point, and does walk mode follow you around? | Not tested yet |
| How much battery does an hour of music take? | Not tested yet. A mix of music, a PlayStation 2 race, radio and podcasts took it from 100 to 93 percent in 41 minutes |
| Does Reader open a thick PDF without a break for coffee? | Yes. It works fine |
