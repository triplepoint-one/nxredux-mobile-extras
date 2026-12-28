# What NX Extras can do

One part for each app, in the order you'll probably open them. Every button is [on a page by itself](buttons.md). Under each app it says how much of it has met my Hammer. "On a computer" means that an Android emulator on my Mac stood in for it. The versions and the days are on [the honest list](limits.md#tested-where).

## Music

It plays what's in the folder `Music` on the card: MP3, FLAC, OGG, Opus, WAV, M4A and AAC. You can go through it by folder, album, artist, song or playlist. A file it can't read is skipped, and the album carries on.

The player has three looks. Settings, Player style shows you a picture of each, and nothing changes until you press A. The song doesn't notice.

![The same song on a turning cassette, on a black screen with lyrics and rainbow bars, and on a small green screen with a progress bar](media/02-one-song-three-looks.gif)

| Look | What it's like |
|---|---|
| NX | NX Redux's player, screen by screen, with the cover behind the words, the file's format on top and four kinds of dancing bars |
| Classic | A small screen with big letters, in 36 colour themes. You may have had one of these in 2005 |
| Cassette | A tape with the album cover on its label. The reels show how much is left, as reels do |

**Lyrics that follow the song.** They're off until you switch them on, because the app has to ask [LRCLIB](https://lrclib.net) for them. Then the line that's being sung stands out.

**The screen can sleep.** SELECT turns it dark and the music stays. It can also do that by itself after 60, 90 or 120 seconds.

**It keeps going behind other apps.** Press START and the song carries on while you do something else. When the headphones come out, it pauses.

**Internet radio.** Pick a country and choose from its hundred most popular stations in the [Radio Browser](https://www.radio-browser.info) directory. The list holds 32. It starts out empty, because everybody's taste in radio is somebody else's nightmare.

**Podcasts.** Search Apple's directory or look at the charts, subscribe to up to 50, and download what you want to hear. Downloads keeps those episodes in one short list, to play, to finish or to delete, so you don't have to dig through a show's other 400. It remembers where you stopped, plays at half to double speed, and marks what's new.

**A log of what you heard.** If you use Last.fm or ListenBrainz, it can write the `.scrobbler.log` their tools understand. It's a file on your card and the app never sends it anywhere.

| | |
|---|---|
| ![The page with the three looks. The Cassette is in front, large, with NX and Classic beside it](media/20-player-styles.png) | ![Four downloaded episodes from two podcasts, each with its length, how far it's been played and its size](media/21-downloads.png) |
| Try them on before you buy. | Every episode on the card, and how far you got. |
| ![Two podcasts, The Spare Screw and Warranty Void, each with a mark for one new episode](media/07-podcasts.png) | ![The radio plays the station Radio Workbench and shows the name of the song](media/08-radio.png) |

Tested on my Hammer: folders, playing, pausing, the NX look, the radio, podcasts from the page of their show, and playing on behind a PlayStation 2 race. The page with the three looks, the list of downloads and the rest are Bench only, checked on a computer. The pause when the headphones come out and an hour behind a game are Not tested yet.

## Racing

The first page counts down to the next session of the weekend and shows the forecast for that hour at the track. The second is the calendar, the third the standings of drivers and constructors. Times are yours, and one button makes them the track's.

Open a race and you get the result, qualifying and the sprint. Open a track and you get its shape, its length, its lap record and everybody who has won there. Open a driver and you get the season as a line, going up or down. L2 and R2 go through the seasons, all the way back to 1950.

![The racing app goes from the countdown to the next race through the calendar, a track, a result and the standings to one driver](media/03-race-weekend.gif)

![The page of the Suzuka circuit with its outline, lap record, most wins and the times of the weekend](media/09-race-track.png)

It keeps the last download, so the calendar also works on a train. It has no live timing. The season in the pictures is invented, the tracks and their history are real.

Tested on my Hammer. The season was over by then, so the countdown to a next race is Bench only, checked on a computer.

## Weather

Up to ten places, and four pages for each: now, three days, the next 24 hours, and the sun and the moon. The first time, it guesses where you are from your internet address. After that you add places by name.

![The weather app shows Reykjavik now, for three days and by the hour, then sunrise and sunset there, in Lisbon and in Wellington](media/04-weather-in-three-places.gif)

The forecast comes from [Open-Meteo](https://open-meteo.com) and needs no account. If you have a key for WeatherAPI.com, it takes that too. You type it on your phone: the console shows a QR code and the phone does the typing. Without Wi-Fi it shows the last forecast and says when it's from.

Tested on my Hammer, all four pages. Keeping several places is Bench only, checked on a computer. The key and the QR code are Not tested yet.

## Clock

A clock, the weather, a timer and a stopwatch, drawn in dots, dark or light. The timer goes up to a day minus a second, the stopwatch keeps 20 laps.

![A timer in dotted digits, set to one hour and three minutes](media/10-timer.png)

Its weather starts out in Taipei, as in the original. Press X on the weather page to pick your city.

Tested on my Hammer, all four pages.

## Feeds

The news from the sites you choose, up to 64 of them, with 32 articles each. It comes with six, mostly about handhelds and technology, and you can throw all of them out. R1 goes to the next article, so you can read the paper with one finger.

![The feed reader opens an invented newspaper, then an article about a man who found his 10 mm socket](media/06-feeds-one-article.gif)

It shows what the site puts into its feed: a headline, a picture, and a few lines or the whole story. What it has fetched stays for when the Wi-Fi is gone.

Tested on my Hammer: reading, with pictures. Adding and sorting feeds is Bench only, checked on a computer.

## Reader

Books and comics: PDF, EPUB and CBZ. L1 and R1 turn the page, L2 and R2 jump ten. It zooms, rotates, and fits the page to the width. In an EPUB, L1 and R1 together open the settings for the font, its size and the colours. It remembers the page you were on.

| | |
|---|---|
| ![A page of a book called The Manual Nobody Read](media/11-book-page.png) | ![The settings of the reader with font family, font size and reading style](media/12-reading-style.png) |
| People who have done this before are quicker at taking things apart. | It has settings for people who care about fonts. |

The first time, it opens its manual. After that it opens your files: the ones on the card if there's a card in, and the console's own storage if there isn't. This one is [SDLReader](https://github.com/Helaas/SDLReader-brick) itself, built for Android, so the manual fits too.

Tested on my Hammer with a short PDF. EPUB, CBZ and the settings are Bench only, checked on a computer with files made for the test. A thick PDF is Not tested yet.

## Speed

A Wi-Fi test for people who want to watch a film. It measures ping, download and upload four times a second and draws every dot. Then it takes the slowest second, because that's the one that stops a film, and says what fits through it.

![The speed test counts Mbit/s while dots fill a graph, white for download and blue for upload](media/05-speed-second-by-second.gif)

Out of the box it asks a [LibreSpeed](https://librespeed.org) server on the internet. To leave the internet out of it, run the small server on a computer at home. Then the test sees your Wi-Fi and nothing else:

```bash
python3 tools/speed-server.py
```

With that server there's also a walk mode. It measures for as long as you like while you carry the console through the house, with the signal next to the speed. The last 100 tests are kept, so you can prove that it was better before somebody moved the router.

![The walk mode shows the speed now, the slowest moment of the last minute and the signal](media/13-walk-through-the-house.png)

Tested on my Hammer over the internet. The home server and the walk mode are Bench only, checked on a computer with a server that was told to wobble. On the console, those two are Not tested yet.

## Lights

The Hammer Pro U glows in five places: around the sticks, at the triggers, behind SELECT and START, and in a bar on its back. This page runs all of them. Until you switch on My lights, TrimUI's own look stays, and it comes back the moment you switch it off.

There are nine looks to start from:

| Look | What it's like |
|---|---|
| Reading lamp | Warm and quiet |
| Green screen | The green of a very old handheld |
| Campfire | It breathes, and it doesn't smoke |
| Deep end | Slow blue, like the far side of the pool |
| Arcade | Pink sticks, yellow triggers, a blue back. Insert coin |
| Bubble gum | Pink and blue, no apologies |
| Traffic light | START is red. I thought about it, and I'm keeping it |
| Night shift | A faint red, for when somebody next to you is asleep |
| Just the back | One warm bar behind the console and nothing in your eyes |

**Make your own.** Colours and effects has a page for each light, with seven effects, twelve colours or one you mix yourself, speed and brightness. Change anything and the look is yours, with a name you can choose. It never gets brighter than TrimUI lets it.

**Follow the picture.** The lights take their colours from the game, or from whatever else is on the screen. A race through a sunset looks expensive.

**Follow Music.** Your look, to the beat of the song.

**Keep an eye on the battery.** The lights breathe green while the console charges and go steady when it's full. Under 20 percent they turn orange, under 10 red. You can switch each of these off, and choose whether anything glows while the screen sleeps.

Looks work by themselves and come back after a restart. Following something, and the battery, need [the helper](#the-helper).

![The Lights page with a drawing of the five lights, a look called Arcade and the switches under it](media/15-lights.png)

Tested on my Hammer: all five lights, the looks, charging, a low battery, sleeping, two restarts, and TrimUI's own lights coming back exactly. The lights followed the picture behind a PlayStation 2 race, too. Following Music is Bench only, checked on a computer.

## Shortcuts

Out of the box, F1 and F2 don't do much. Here, each of them gets up to nine jobs: one for a press, one for holding it, one for pressing it twice, and six more together with A, B, X, Y, L1 or R1. They work on the home screen, in apps, and in the middle of a game.

| Kind | What you can choose |
|---|---|
| Apps | Any app on the console |
| Lights | On or off, the next look |
| Music | Play or pause, the next song, the one before |
| Sound | Louder, quieter, mute |
| Screen | Brighter, darker, night mode, a screenshot, screen off |
| Android | Home, recent apps, quick settings, notifications |

Press F1 or F2 while the page is open and it jumps to the right line.

![The page for F1: a press switches the lights, holding it opens Music, pressing it twice brings the next look](media/16-shortcuts.png)

**Fn is the night shift.** Choose what the switch changes: volume, lights, brightness, a warmer screen, or all of it. Flip it and the console whispers. Flip it back and everything is as it was.

**Save with MENU and F1, load with MENU and F2.** While you hold MENU, F1 and F2 belong to NX Redux Mobile, which can save, load, fast forward or rewind with them. You set that up once:

1. Switch on the [printed buttons](printed-buttons.md). They give F1 and F2 a name, and without one NX Redux Mobile can't tell them apart.
2. In NX Redux Mobile, open Tools, NX Settings, Controls, Shortcuts.
3. On Save State, press A, then hold MENU and press F1.
4. Do the same on Load State, with F2.

**Your games won't notice.** With the helper on, a press takes a millisecond or two longer, and a PlayStation 2 race ran just as smoothly as without. If you'd still rather keep it out of your games, switch off Work in games.

Tested on my Hammer: F1 and F2 pressed, held and pressed twice, Fn, night mode, brighter and darker, saving and loading with MENU, and the PlayStation 2 race. The other jobs are Bench only, checked on a computer.

## The helper

Shortcuts, and the lights that follow something, need a small program that runs in the background. Android calls it an accessibility service. It's off until you switch it on, at the bottom of Lights or Shortcuts, or with `bash install.sh --helper`. What it sees, and what it does with that, is on [the privacy page](privacy.md#the-helper).

## Made for buttons

Nothing here needs a touch screen. If a button does something odd, the button check shows what the console sends for each of the 15. `bash install.sh --check-buttons` opens it.

![A page with one tile for each of the 15 buttons. Five are lit](media/14-button-check.png)

Tested on my Hammer. All 15 arrive, but A and B are swapped, and so are X and Y. The installer can [put them right](printed-buttons.md).
