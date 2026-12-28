# Heavy games on the Hammer

Getting a PS2 racing game to run smoothly on something this small is no joke. It took a lot of quitting and starting again. Here's what helped, so you can skip to the driving.

This is about NX Redux Mobile, and you don't need NX Extras for any of it. I did it on my Hammer Pro U with version 0.9.0. Your console and your games will have opinions of their own, so take the numbers as a place to start.

For the Brick Pro there's [a page like this one](https://github.com/triplepoint-one/nxredux-compat-pak/blob/main/docs/heavy-games.md) too.

## PS2: get the driver first

Do this one before you touch anything else. A driver is what tells the graphics chip what to do, and for PS2 games the one that comes with the console isn't great at it. There's a better one called Turnip, and it's free.

1. On the console, download `turnip-axfl3-007-android.zip` from [its release page](https://github.com/bmdhacks/armsx2-turnip/releases/tag/axfl3-007). Leave it zipped.
2. In NX Redux, open Tools, NX Settings, Emulation, GPU driver. Choose Add driver and pick the file.
3. Press A on the driver and choose Use this driver. Its row should now say In use.

Need for Speed Underground 2 went from a slideshow to almost a game with this step alone.

A driver is somebody else's code running inside the app. NX Redux says to add only the ones you trust, and [its own page](https://nxredux.com/mobile/emulators/#gpu-driver) tells you how to take one out again.

## PS2: then these two

Press Menu on the game in the list and open Game Settings. Both are under Emulator. Start the game again afterwards.

**EE Cycle Skip: off.** It sounds like free speed. With it on, the counter said 60 fps and my eyes said 15, maybe 20. I believed my eyes.

**EE Cycle Rate: different for every game.** This is how hard the console pretends to be a PS2. Two games from the same series didn't even agree:

| Game | EE Cycle Rate | Blending Accuracy | Performance | How it went |
|---|---|---|---|---|
| Need for Speed Carbon | 100% | Basic | Performance | Could always be better, but playable for sure |
| Need for Speed Underground 2 | 130% | Basic | High | Smooth |

I first had Carbon on 75%. That was playable, with a laggy moment here and there. At 100% it draws 55 new pictures a second. At 75% it was 46, on the same Performance mode. The price is a processor with hardly any room left, and that's why Carbon at 130% was a disaster: the sound came out in pieces.

Changed it in the middle of a game? Go to Options, Save Changes, Save for game. Otherwise it's gone when you quit.

Both also had Hardware Download Mode on Disable Readbacks, from the very start. So I can't tell you what that one does by itself.

## Performance mode

Press HOME once, choose Performance and press A to change it. High isn't faster than Balanced at its best. It just doesn't let the console slow down in between, and your battery probably pays for that.

On Carbon it's worth it. At 75%, three races on Balanced ran at 93 to 96% of the game's full speed, and the one on Performance at 98%.

In runs of two to five minutes nothing slowed down from the heat. I haven't checked a whole evening.

## Music behind the game: go ahead

I blamed my music for a laggy race. So I raced twice on Balanced, once in silence and once with big FLAC files playing, and looked up in the game's log how many pictures it had drawn. It managed 44 new pictures a second in silence and 46 with the music. My FLACs are innocent.

## N64 and PSP: leave them alone

Star Wars: Rogue Squadron, GTA: Vice City Stories and Wipeout Pure ran smoothly without me changing a thing. If a game is fine, don't help it.

## What was tried where

| Tip | State | Where |
|---|---|---|
| Turnip axfl3-007 for PS2 | Tested | My Hammer Pro U, NX Redux Mobile 0.9.0, 27 December 2026. Better at once in Underground 2 |
| Cycle Skip off, Cycle Rate 130% and High, together | Tested | The same, Underground 2. All three changed at once, so I don't know who deserves the medal |
| Cycle Rate 100% and Performance, Carbon | Tested | My Hammer Pro U, NX Redux Mobile 0.9.0, 28 December 2026. One race of about three minutes |
| Cycle Rate 75%, Carbon | Tested | The same, 27 and 28 December 2026. Playable, with fewer new pictures |
| N64 and PSP as they come | Tested | The same, the three games above |
| If the sound breaks up, a lower EE Cycle Rate | Not tested yet | It should help, because Carbon's sound broke up when the rate was high |
| Carbon with FLAC files playing behind it | Tested | My Hammer Pro U, NX Redux Mobile 0.9.0 and NX Extras 1.0.0, 28 December 2026. One race each way, about two and a half minutes |
| Any of this for longer than five minutes, or on another console | Not tested yet | |

NX Redux Mobile is by Mohammad Syuhada ([@mohammadsyuhada](https://github.com/mohammadsyuhada)) and [everybody behind NX Redux](https://github.com/nx-redux). The PS2 part is [ARMSX2](https://github.com/ARMSX2/ARMSX2), and its Turnip is put together by [@bmdhacks](https://github.com/bmdhacks), on top of [Mesa](https://www.mesa3d.org). I only turned the knobs.

The games belong to their makers. None of them are here, and I can't help you find any.
