# What stays, what leaves

Everything the apps remember stays on the console. They go online to fetch things, and a request like that always shows the other side your internet address, as every web page you open does. There's no account, no advert and no counting of what you do.

## What stays

| What | Where it is kept | Who can see it | How to delete it |
|---|---|---|---|
| Settings, places, feeds, favourites, looks and shortcuts, the page you're on in a book | In the app's private folder | The app | Remove the app, or Android's settings, Apps, NX Extras, Clear storage |
| Your key for WeatherAPI.com, if you have one | In the same private folder, as plain text | The app | Weather, Y, or press X where you typed it |
| Radio stations, subscriptions, how far you got in an episode | `Android/data/com.nxextras/files/music-player` | You, with a computer and a cable | Remove the app |
| Covers and lyrics it has fetched | The app's cache | The app | Music, Settings, Clear art cache and Clear lyrics cache. In the Boombrick look: Settings, Storage, Clear caches |
| The queue and your place in it | In the app's private folder | The app | Android's settings, Apps, NX Extras, Clear storage |
| The last 100 speed tests, each with the hardware address of the access point it ran on | `Android/data/com.nxextras/files/Speed` | You, with a computer and a cable | Delete the folder, or remove the app |
| Podcasts you downloaded | The folder `Podcasts` on the card | Every app that may read the card | Music, Podcasts, Downloads, then X. Or delete the folder. It stays when you remove the app |
| The log of what you heard, if you switch it on | `.scrobbler.log` on the card | Every app that may read the card | Delete the file. It stays when you remove the app |

Android can keep a backup of an app's private folder in your Google account. If yours does that, NX Extras is part of it, like every other app.

## What leaves

| App | Who gets asked | What for | When |
|---|---|---|---|
| Music | lrclib.net | Lyrics. It sends the title, the artist and the length of the song | Only while lyrics are on. In the Boombrick look: only for songs without words of their own, once you've switched on Missing lyrics |
| Music, the Boombrick look | musicbrainz.org and coverartarchive.org | Covers. It sends the artist and the title of the album | Only for albums without a cover, once you've switched on Missing covers |
| Music | Radio Browser, and the station you pick | The list of stations, then the station itself | When you manage stations or listen to one. In the Boombrick look: also when you open Radio, and for the logos of the stations |
| Music | Apple's podcast directory, and the hosts of your podcasts | Search, charts, covers, episodes. It sends what you type, and for the charts the country your clock is set to | When you search, and when you open or refresh a podcast |
| Racing | api.jolpi.ca | Calendar, results and standings | When you open it or press Y |
| Racing | api.open-meteo.com | The forecast at the track | With the calendar |
| Weather | get.geojs.io | A guess at your town from your internet address | The first time, while there's no place in the list |
| Weather | open-meteo.com | The search for a place, and its forecast | When you open it, change the place or add one |
| Weather | weatherapi.com | The little pictures, and the forecast if you use a key | When it needs a picture it doesn't have, or with a key |
| Clock | wttr.in | The weather for the city you typed | On the weather page, every 30 minutes |
| Feeds | The sites in your list | Their feeds and the first picture of an article | When you open the app and the last fetch is more than an hour old |
| Speed | librespeed.org and a few of its servers | The list of servers, and which of them is quickest. Then lots of meaningless data in both directions | When you open it, and when you start a test over the internet |
| Speed | Your computer at home | The same meaningless data | When you use the home server |
| Reader, Lights, Shortcuts, the helper | Nobody | They never go online | |

This list was made by reading every line that opens a connection. The addresses of your radio stations, podcasts and feeds are up to you.

Some stations and feeds still come without encryption, so the app allows that. Whoever runs the network in between can see which station it is. The same goes for the home server of Speed, and for the page that takes your WeatherAPI.com key: while the QR code is on the screen, the console opens a small web page for your phone. It's meant for your home network, and it closes with the QR code.

## The helper

It's the small program behind F1, F2, Fn and the lights that follow something. It's off until you switch it on. Android calls it an accessibility service and shows you a warning first. That's fair, because such a service can see a lot. This one could see the following, and this is what it does with it:

| What it could see | What it does with it |
|---|---|
| Every button you press, while a shortcut is set | It looks for F1, F2 and what you press together with them. Everything else goes straight on to your game. Nothing is written down |
| The picture on the screen | Only if you let the lights follow the picture. Then it takes one a few times a second, works out two colours and throws it away. It's never saved |
| Which app is in front | Only if you keep shortcuts out of your games, and in the first three minutes after a restart. It has to know whether you're in a game |
| Whether the memory card is ready | Only in those three minutes, so NX Redux Mobile finds your games |
| Whether the screen is on, how full the battery is, and how loud Music is playing right now | It needs that for the lights |
| What's written on the screen | Nothing. It told Android that it doesn't want to know, so it isn't shown |

You can switch it off in Lights, in Shortcuts, in Android's accessibility settings or with `bash install.sh --no-helper`.

## The permissions

| Permission | Why | Without it |
|---|---|---|
| Music and audio | To find your songs | Music stays empty |
| All files | Reader's file browser, and podcasts and the log on the card | Reader asks for it. Podcasts go into the app's folder |
| Notifications | The player in the notifications | It plays all the same |
| Location | Android won't tell an app which Wi-Fi access point it's on without it. Speed shows the end of its hardware address, so you can tell the router from the repeater upstairs | Speed measures all the same. It shows a dash there and can't count how often the console changes over |
| No battery limits | So that the music plays on behind a game | Android may stop it after a while |
| Accessibility | The helper, see above | F1, F2 and Fn do what they always did, and the lights keep to the look you chose |
| Change system settings | Shortcuts that change the brightness of the screen | The brightness stays as it is |
| Secure settings. Only the installer can give it | The warmer screen at night, and the switch for the helper on the pages | The colours stay as they are, and the switch takes you to Android's page instead |
| Start with the console | Your lights come back after a restart | Android gives this one to every app that wants it, without asking |

The accessibility access and the two after it only come with `--helper`, or when you give them yourself.

The location itself is never read. Weather guesses your town from the internet address once, and after that you type the places.

## What it never does

It never sends anything to Triple Point, and there's nobody at the other end who could look at it. It doesn't send your files, your song list or your log to anyone. The requests for lyrics and missing covers are the two that come close, which is why both are off at first.
