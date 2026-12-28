<p align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/media/banner.png">
    <img src="docs/media/banner.gif" alt="NX Extras. Everything on a handheld except the games." width="100%">
  </picture>
</p>

I have two handhelds. One runs Linux and has a drawer full of lovely little apps: a music player, a clock made of dots, the weather. The other runs Android and can have every app in the world, except those. I missed them. So I carried them over, one by one, and now both feel like mine when I press power.

> [!IMPORTANT]
> All nine apps run on my Hammer Pro U, but they've only just moved in. Music has sat through a PS2 race, a whole hour of gaming and a pulled headphone cable. A few quieter corners have only been tried on a computer. [What I tried, and what I didn't](docs/limits.md)

| Version | Runs on | Needs | Licence | State |
|---|---|---|---|---|
| 1.1.0, 28 December 2026 | TrimUI Brick Hammer Pro U. Should start on most handhelds with Android 11 or newer | A Mac or Linux computer and a USB cable, once | [GPL-3.0](LICENSE), and AGPL-3.0 for Reader | Tested on my Hammer Pro U, with gaps |

https://github.com/user-attachments/assets/570b9931-10bc-4e9c-97ca-844b4c6ab323

## Marquee features

Nine apps, one install, no fingerprints on the screen. Every name leads to the long version.

<p align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/media/15-lights.png">
    <img src="docs/media/01-lights-nine-looks.webp" alt="The Lights page flips through its nine looks. A drawing of the console's lights changes with each one, from a warm Reading lamp and a breathing Campfire to Arcade in pink, blue and yellow" width="880">
  </picture>
</p>
<p align="center"><strong><a href="docs/features.md#lights">Lights</a></strong>. Nine looks come with it, from Reading lamp to Traffic light. Picky? Mix your own.</p>

| | |
|---|---|
| ![Pressing F1 opens its page. A press gets Lights on or off, holding it gets Play or pause, and pressing it twice gets Next look](docs/media/17-three-jobs-for-f1.gif) | <picture><source media="(prefers-reduced-motion: reduce)" srcset="docs/media/20-player-styles.png"><img src="docs/media/02-one-song-four-looks.webp" alt="The same song in four looks: on Boombrick's smoky page and in its lyrics, on a turning cassette, on a black screen with rainbow bars, and on a slate screen with a progress bar"></picture> |
| **[Shortcuts](docs/features.md#shortcuts)**. F1 and F2 finally have a job. Up to nine each. | **[Music](docs/features.md#music)**. Same song, four outfits, and it doesn't stop to change. |
| ![The racing app goes from the countdown to the next race through the calendar, a track, a result and the standings to one driver](docs/media/03-race-weekend.gif) | ![The speed test counts Mbit/s while dots fill a graph, white for download and blue for upload](docs/media/05-speed-second-by-second.gif) |
| **[Racing](docs/features.md#racing)**. The season is invented, the tracks are real. The app gets you the real one. | **[Speed](docs/features.md#speed)**. For blaming the Wi-Fi with evidence. |
| ![The weather app shows Reykjavik now, for three days and by the hour, then sunrise and sunset there, in Lisbon and in Wellington](docs/media/04-weather-in-three-places.gif) | ![The feed reader opens an invented newspaper, then an article about a man who found his 10 mm socket](docs/media/06-feeds-one-article.gif) |
| **[Weather](docs/features.md#weather)**. No account, no adverts, ten places. | **[Feeds](docs/features.md#feeds)**. The news you picked, kept for the train. |
| ![A clock in dotted digits, then a timer that starts to run, then a stopwatch that counts two laps](docs/media/18-clock-made-of-dots.gif) | ![A book called The Manual Nobody Read. Its pages are turned, made larger and moved about](docs/media/19-the-manual-nobody-read.gif) |
| **[Clock](docs/features.md#clock)**. Better looking than a timer needs to be. | **[Reader](docs/features.md#reader)**. For the manual nobody read, and for actual books. |

## What it does

**Lights in your colours.** The Hammer glows in five places. Pick a look or build your own, light by light. It can take its colours from your game, pulse with your music, or breathe green while it charges.

**A job for F1 and F2.** Press them, hold them, press them twice, or press them with another button. Skip a song, open an app, take a screenshot, kill the lights, all without leaving the game. The Fn switch does nights: quieter, darker, warmer, and back to normal when you flip it again.

**One song, four players.** There's the NX one, there's a little one with big letters that you may remember from 2005, and there's a cassette with the album cover on its label. The fourth is Boombrick, with big covers, words that light up as they're sung, an equaliser and eight colour themes. Switch in the middle of a song and the song just carries on.

**The music stays when you leave.** It plays on behind other apps, and behind a game. Lyrics, internet radio and podcasts live in there as well.

**Racing, all of it.** It counts down to the next session in your time zone and tells you if it's going to rain at the track. Behind that sits every season since 1950, for settling arguments.

**Weather and a clock that want nothing from you.** Weather keeps ten places and throws in the sun and the moon. Clock is made of dots and does a timer and a stopwatch too.

**Something to read.** Feeds brings the news from the sites you pick and keeps it for the train. Reader does books and comics (PDF, EPUB and CBZ) and remembers your page, which is more than I do.

**Somebody to blame for the Wi-Fi.** Speed goes by the worst second of a test, because that's the second that freezes your film. Then it tells you in plain words what the connection is good for.

**Thumbs only.** Everything works with the buttons, and most screens say which.

One app at a time, with pictures: [features](docs/features.md).

## How we got here

The short version: I liked one thing, found another that fit both of my handhelds, and then couldn't leave it alone.

The thing I liked was [NextUI](https://github.com/LoveRetro/NextUI). [This video by Adin Walls](https://youtu.be/xA9XntRZfr4) got me hooked on it, and on all of this, really. If you have 38 minutes, spend them there. But NextUI is for the Linux ones, and the Hammer is Android: icons everywhere, and about as charming as a settings menu.

[NX Redux](https://nxredux.com) runs on both. It grew out of NextUI, and it shows. Now the two look alike and feel alike, and they can [pass their saves to each other](https://nxredux.com/mobile/device-sync/), by cable or over Wi-Fi.

All this trouble has a reason: the Hammer is my endgame device. It's literally a tank. It looks stunning, the LEDs are cool, and it feels like the good old Game Boys with a modern take. So I put the work in to make it my end-all machine.

Disclaimer: I do have Nintendo Switches for the powerful stuff of today. I just wanted the retro feel and the simplicity of yesteryear, like many of us. This is one happy owner's opinion, and nobody pays me for it.

The Hammer just had fewer toys. No music player, no weather, no clock. So I brought those, and then I kept going: [an animation when it starts](https://github.com/triplepoint-one/hammer-boot-animation), buttons that do what's printed on them, [one plain list](docs/clean-setup.md) and nothing else. I stopped when nothing felt missing.

The Brick Pro had the opposite problem. It had all the toys, and some of them wouldn't open. That's [the other half of the story](https://github.com/triplepoint-one/nxredux-compat-pak#how-we-got-here).

## Get it running

You need a computer for this part, and only once. A Mac or a Linux one, a USB cable that carries data, and [Android's platform tools](https://developer.android.com/tools/releases/platform-tools), the little kit that lets the two talk to each other.

1. On the console, open Settings, About and tap "Build number" seven times. Yes, really. Then switch on USB debugging under System, Developer options.
2. Download `NX-Extras-1.1.0.apk` and `install.sh` from the [releases page](https://github.com/triplepoint-one/nxredux-mobile-extras/releases). Put both in one folder.
3. Plug in the cable, run `bash install.sh` in that folder, and say yes when the console asks.
4. In NX Redux Mobile, open Tools and All Apps. Press Menu on each of the nine, then Add to Tools.
5. Put some songs into a folder called `Music` on the card, and open Music.
6. For F1, F2 and the cleverer lights, run it once more as `bash install.sh --helper`. That switches on [a small helper](docs/privacy.md#the-helper) in the background.

Never opened a terminal in your life? The [long version](docs/install.md) goes slower, works without a computer too, and says how to undo it all.

And if you'd like the whole console to be this tidy, there's a guide for that: [the clean setup](docs/clean-setup.md). No bloat, no ugly menus, just your games and your tools. Underneath, it's still the Android it came with.

Playing something heavy? [These settings](docs/heavy-games.md) got two PS2 racing games running smoothly on mine.

## Try these first

| Do this | What you get |
|---|---|
| Start a song, then Settings, Player style, and pick Cassette | The same song on a turning tape. It didn't skip a beat |
| Press SELECT while it plays | The screen goes to sleep and the music doesn't. SELECT and A together wake it |
| Open Lights, switch on My lights, then go left and right on Look | Nine moods. One of them is a traffic light |
| In Shortcuts, give F1 the job "Next song", then go and lose a race | A better soundtrack for it, without pausing |
| Open Speed and press A, then carry the console to the worst corner of the house and press A again | Two graphs, and a new place for the router |

## The numbers

Nine apps in one 68 MB download. 77 seasons of racing, seven kinds of music file, 18 shortcuts on two buttons, and no account anywhere. How each of those was counted, along with a few drier ones, is [over here](docs/how-it-works.md#the-numbers).

## What it can't do

**It's new here.** It has spent two days on one console. All nine apps opened and did their job, and the small print of each was tried on a computer that was pretending to be a handheld.

**It can't read your buttons.** The Hammer Pro U says B when you press A, and Y when you press X. So where this page says A, press B, or let the installer [talk some sense into it](docs/printed-buttons.md).

**No Spotify, no video, no live timing.** And books with copy protection stay shut.

**Feeds shows what a site gives away,** which is often two sentences and a picture. Reddit gives nothing at all these days.

**Lights and Shortcuts are made for one console.** They know the lights, F1, F2 and Fn of the Hammer Pro U. Anywhere else, Lights tells you it can't find any.

**Clock thinks you live in Taipei.** It's a lovely city. Press X on its weather page to move.

What I tried on the real thing, and what I didn't: [the honest list](docs/limits.md).

## What it changes on your console

You get one app that shows up as nine. NX Redux Mobile stays as it is, unless you ask for the [printed buttons](docs/printed-buttons.md).

It gets five permissions: your music, all files, notifications, location, and to play on when the battery saver would rather it didn't. Location sounds nosy. It's there because Android won't say which Wi-Fi box you're on without it.

The helper behind F1, F2 and some of the lights stays off until you switch it on. Android shows it every button before your game gets it, which is the only way a shortcut can work in the middle of one. It remembers none of them. It also gets to change the brightness and the warmth of the screen, and [here's the rest of what it sees](docs/privacy.md#the-helper).

Six of the nine go online to fetch things, like the weather or the races. Nobody counts what you do, there's no account, and there are no adverts. Who gets asked for what: [privacy](docs/privacy.md).

## How it's made

Six of the apps are drawn by hand, pixel by pixel, to look like the ones I missed. Lights and Shortcuts dress like NX Redux's own settings. Reader is the original itself, talked into running on Android. The insides are in [how it works](docs/how-it-works.md).

Made by Rohan Vimal at [Triple Point](https://triplepoint.one). The code was developed with Claude, who has never held a handheld and has opinions about shoulder buttons anyway.

## Thanks

I carried the boxes. These people made what's in them. If you like an app in here, its original is one click away.

| Who | What for |
|---|---|
| Mohammad Syuhada ([@mohammadsyuhada](https://github.com/mohammadsyuhada)) and everybody behind [NX Redux](https://github.com/nx-redux) | The launcher all of this lives in, and the NX look of Music. Lights and Shortcuts follow its LED Control, FN Switch and F1/F2 Keys pages on the Brick Pro |
| [LoveRetro](https://github.com/LoveRetro) and everybody behind [NextUI](https://github.com/LoveRetro/NextUI) | Where it all began, and the home of most of the apps in here |
| Werewolf Camp ([@tyrannotorus](https://github.com/tyrannotorus)), [Rockbox](https://www.rockbox.org), and Monica G. for the theme [1ST_GEN_REMIX](https://themes.rockbox.org/index.php?themeid=3958) | [Trimpod Classic](https://github.com/tyrannotorus/c-trimui-trimpod-classic-pak), the Classic look of Music |
| Charlex ([@CharlexH](https://github.com/CharlexH)) | [SideB](https://github.com/CharlexH/SideB), the cassette |
| [@ujjwal313](https://github.com/ujjwal313) | [Boombrick](https://github.com/ujjwal313/boombrick), the music player I use on my Brick Pro and missed on the Hammer. It's the fourth look of Music |
| [@Lin0u0](https://github.com/Lin0u0) | [RaceSlate](https://github.com/Lin0u0/nextui-raceslate-pak) and [NothingClock](https://github.com/Lin0u0/NextUI-NothingClock-Pak), which became Racing and Clock |
| Eric Reinsmidt ([@ericreinsmidt](https://github.com/ericreinsmidt)) | [Nimbus](https://github.com/ericreinsmidt/nextui-nimbus) and [NextFeed](https://github.com/ericreinsmidt/nextui-rss-reader), which became Weather and Feeds |
| [@evolver79](https://github.com/evolver79) | [Speed](https://github.com/evolver79/nextui-speed-pak), and the way it judges Wi-Fi |
| Kevin Vranken ([@Helaas](https://github.com/Helaas)) | [SDLReader](https://github.com/Helaas/SDLReader-brick), which is Reader |
| Everybody behind [ROCKNIX](https://github.com/ROCKNIX/distribution) | Their light driver, which told me where the Hammer's lights are |
| [F1DB](https://github.com/f1db/f1db), [Jolpica](https://github.com/jolpica/jolpica-f1), [Open-Meteo](https://open-meteo.com), [LRCLIB](https://lrclib.net), [Radio Browser](https://www.radio-browser.info) and [LibreSpeed](https://librespeed.org) | The tracks, results, forecasts, lyrics, stations and test servers |
| Adin Walls ([@adinwalls](https://github.com/adinwalls)) on [YouTube](https://www.youtube.com/@adinwalls) | [The video](https://youtu.be/xA9XntRZfr4) that got me hooked. Not to blame for anything that came after |
| Alfredo Marco Pradil ([@marcologous](https://github.com/marcologous)) | [Hanken Grotesk](https://github.com/marcologous/hanken-grotesk), the lettering in the banner |

There are many more, with versions and licences: [third-party notices](THIRD_PARTY_NOTICES.md).

## Small print

It comes as it is, without a warranty of any kind. The licence says it in longer words.

Back up your card first. It can rename and delete files when you tell it to.

If something breaks here, please don't send it to the authors of the originals. The fault is most likely ours.

Made by Triple Point. Not affiliated with, endorsed by or sponsored by the companies named here, nor by NX Redux, NextUI or the authors of the originals. Racing is unofficial and has nothing to do with the Formula 1 companies.

The licence covers the code. The names and logos of the Roe tools and Triple Point aren't part of it.

Android is a trademark of Google LLC. Mac, macOS and Apple Podcasts are trademarks of Apple Inc., registered in the U.S. and other countries and regions. F1 and FORMULA 1 are trade marks of Formula One Licensing B.V. Claude is a trademark of Anthropic, PBC. All other names belong to their owners.

Licensed under [GPL-3.0](LICENSE), with Reader under [AGPL-3.0](app/src/main/assets/reader/LICENSE-SDLReader.txt). Other people's code in here: [third-party notices](THIRD_PARTY_NOTICES.md).
