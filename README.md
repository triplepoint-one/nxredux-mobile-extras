<p align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/media/banner.png">
    <img src="docs/media/banner.gif" alt="NX Extras. Everything on a handheld except the games." width="100%">
  </picture>
</p>

I have two handhelds. One runs Linux and has a drawer full of lovely little apps: a music player, a clock made of dots, the weather. The other runs Android and can have every app in the world, except those. I missed them. So I carried them over, one by one, and now both feel like mine when I press power.

> [!IMPORTANT]
> This is a beta, so be gentle. All seven apps run on my Hammer Pro U, but they've only just moved in. They haven't met headphones yet, or an hour of a real game. [What I tried, and what I didn't](docs/limits.md)

| Version | Runs on | Needs | Licence | State |
|---|---|---|---|---|
| 1.0.0-beta.1, 28 December 2026 | TrimUI Brick Hammer Pro U. Should start on most handhelds with Android 11 or newer | A Mac or Linux computer and a USB cable, once | [GPL-3.0](LICENSE), and AGPL-3.0 for Reader | Tested on my Hammer Pro U, with gaps |

https://github.com/user-attachments/assets/570b9931-10bc-4e9c-97ca-844b4c6ab323

<p align="center">
  <img src="docs/media/01-seven-apps.gif" alt="Seven screens one after the other: a song with its lyrics, the next race, the weather in Reykjavik, a clock made of dots, an article about a lost socket, a page of a book, and the result of a Wi-Fi test" width="880">
</p>
<p align="center"><em>Seven apps, one install, no fingerprints on the screen.</em></p>

## What it does

**One song, three players.** There's the NX one, there's a little green one you may remember from 2005, and there's a cassette with the album cover on its label. Switch in the middle of a song and the song just carries on.

**The music stays when you leave.** It plays on behind other apps. It should do that behind a game too, but ask me again after a long evening. Lyrics, internet radio and podcasts live in there as well.

**Racing, all of it.** It counts down to the next session in your time zone and tells you if it's going to rain at the track. Behind that sits every season since 1950, for settling arguments.

| | |
|---|---|
| ![The same song on a turning cassette, on a black screen with lyrics and rainbow bars, and on a small green screen with a progress bar](docs/media/02-one-song-three-looks.gif) | ![The racing app goes from the countdown to the next race through the calendar, a track, a result and the standings to one driver](docs/media/03-race-weekend.gif) |
| Same song, three outfits. | The season is invented, the tracks are real. The app gets you the real one. |

**Weather and a clock that want nothing from you.** No account and no adverts. Weather keeps ten places and throws in the sun and the moon. Clock is made of dots, and better looking than a timer needs to be.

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
2. Download `NX-Extras-1.0.0-beta.1.apk` and `install.sh` from the [releases page](https://github.com/triplepoint-one/nxredux-mobile-extras/releases). Put both in one folder.
3. Plug in the cable, run `bash install.sh` in that folder, and say yes when the console asks.
4. In NX Redux Mobile, open Tools and All Apps. Press Menu on each of the seven, then Add to Tools.
5. Put some songs into a folder called `Music` on the card, and open Music.

Never opened a terminal in your life? The [long version](docs/install.md) goes slower, works without a computer too, and says how to undo it all.

And if you'd like the whole console to be this tidy, there's a guide for that: [the clean setup](docs/clean-setup.md). No bloat, no ugly menus, just your games and your tools. Underneath, it's still the Android it came with.

Playing something heavy? [These settings](docs/heavy-games.md) got two PS2 racing games running smoothly on mine.

## Try these first

| Do this | What you get |
|---|---|
| Start a song, then Settings, Player style, Cassette | The same song on a turning tape. It didn't skip a beat |
| Press SELECT while it plays | The screen goes to sleep and the music doesn't. SELECT and A together wake it |
| Open Speed and press A, then carry the console to the worst corner of the house and press A again | Two graphs, and a new place for the router |

## The numbers

Seven apps in one 67 MB download. 77 seasons of racing, seven kinds of music file, ten places for the weather, and no account anywhere. How each of those was counted, along with a few drier ones, is [over here](docs/how-it-works.md#the-numbers).

## What it can't do

**It's new here.** It has spent one day on one console. All seven apps opened and did their job, and the small print of each was tried on a computer that was pretending to be a handheld.

**It can't read your buttons.** The Hammer Pro U says B when you press A, and Y when you press X. So where this page says A, press B, or let the installer [talk some sense into it](docs/printed-buttons.md).

**No Spotify, no video, no live timing.** And books with copy protection stay shut.

**Feeds shows what a site gives away,** which is often two sentences and a picture. Reddit gives nothing at all these days.

**Clock thinks you live in Taipei.** It's a lovely city. Press X on its weather page to move.

What I tried on the real thing, and what I didn't: [the honest list](docs/limits.md).

## What it changes on your console

You get one app that shows up as seven. NX Redux Mobile stays as it is, unless you ask for the [printed buttons](docs/printed-buttons.md).

It gets five permissions: your music, all files, notifications, location, and to play on when the battery saver would rather it didn't. Location sounds nosy. It's there because Android won't say which Wi-Fi box you're on without it.

Six of the seven go online to fetch things, like the weather or the races. Nobody counts what you do, there's no account, and there are no adverts. Who gets asked for what: [privacy](docs/privacy.md).

## How it's made

Six of the apps are drawn by hand, pixel by pixel, to look like the ones I missed. Reader is the original itself, talked into running on Android. The insides are in [how it works](docs/how-it-works.md).

Made by Rohan Vimal at [Triple Point](https://triplepoint.one). The code was developed with Claude, who has never held a handheld and has opinions about shoulder buttons anyway.

## Thanks

I carried the boxes. These people made what's in them. If you like an app in here, its original is one click away.

| Who | What for |
|---|---|
| Mohammad Syuhada ([@mohammadsyuhada](https://github.com/mohammadsyuhada)) and everybody behind [NX Redux](https://github.com/nx-redux) | The launcher all of this lives in, and the NX look of Music |
| [LoveRetro](https://github.com/LoveRetro) and everybody behind [NextUI](https://github.com/LoveRetro/NextUI) | Where it all began, and the home of most of the apps in here |
| Werewolf Camp ([@tyrannotorus](https://github.com/tyrannotorus)), [Rockbox](https://www.rockbox.org), and Monica G. for the theme [1ST_GEN_REMIX](https://themes.rockbox.org/index.php?themeid=3958) | [Trimpod Classic](https://github.com/tyrannotorus/c-trimui-trimpod-classic-pak), the Classic look of Music |
| Charlex ([@CharlexH](https://github.com/CharlexH)) | [SideB](https://github.com/CharlexH/SideB), the cassette |
| [@Lin0u0](https://github.com/Lin0u0) | [RaceSlate](https://github.com/Lin0u0/nextui-raceslate-pak) and [NothingClock](https://github.com/Lin0u0/NextUI-NothingClock-Pak), which became Racing and Clock |
| Eric Reinsmidt ([@ericreinsmidt](https://github.com/ericreinsmidt)) | [Nimbus](https://github.com/ericreinsmidt/nextui-nimbus) and [NextFeed](https://github.com/ericreinsmidt/nextui-rss-reader), which became Weather and Feeds |
| [@evolver79](https://github.com/evolver79) | [Speed](https://github.com/evolver79/nextui-speed-pak), and the way it judges Wi-Fi |
| Kevin Vranken ([@Helaas](https://github.com/Helaas)) | [SDLReader](https://github.com/Helaas/SDLReader-brick), which is Reader |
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
