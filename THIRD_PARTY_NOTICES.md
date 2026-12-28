# Other people's code

NX Extras stands on these. "Yes" in the last column means it's in this repository, and "in the app" means the build adds it.

## The originals

| Name | Version | Licence | Used for | Here? |
|---|---|---|---|---|
| [NX Redux](https://github.com/nx-redux/nx-handheld) | 2.5.1 | [GPL-3.0](LICENSE) | The NX look of Music, its bars, and ten icons. The pages LED Control, FN Switch and F1/F2 Keys were the model for Lights and Shortcuts | Yes, rewritten in Kotlin. The icons are the originals |
| [Trimpod Classic](https://github.com/tyrannotorus/c-trimui-trimpod-classic-pak) by Werewolf Camp (tyrannotorus), on top of [Rockbox](https://www.rockbox.org) | 1.1.1 | GPL-2.0 or later | The Classic look of Music | Yes, rewritten. Five small pictures and three fonts are the originals |
| The theme [1ST_GEN_REMIX](https://themes.rockbox.org/index.php?themeid=3958) by Monica G. | | [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) | The pictures of the Classic look | Yes, unchanged |
| [SideB](https://github.com/CharlexH/SideB) by CharlexH | 1.2.2 | [Apache-2.0](app/src/main/assets/cassette/LICENSE-SideB-Apache-2.0.txt) | The Cassette look of Music | Yes, rewritten. The pictures are the originals. [What was changed](app/src/main/assets/cassette/NOTICE.txt) |
| [Boombrick](https://github.com/ujjwal313/boombrick) by ujjwal313. Copyright (C) 2026 The Boombrick authors | 0.7.1, commit c32bc61 | [GPL-3.0](LICENSE) | The Boombrick look of Music | Yes, rewritten in Kotlin. Seven of the eight colour themes are new, its Spotify and YouTube parts are left out, and songs added with Y play next |
| [RaceSlate](https://github.com/Lin0u0/nextui-raceslate-pak) by Lin0u0 | 0.1.0 | [GPL-3.0](app/src/main/assets/racing/LICENSE-RaceSlate.txt) | Racing. It has another name and icon here, as RaceSlate asks | Yes, rewritten |
| [Nimbus](https://github.com/ericreinsmidt/nextui-nimbus) by Eric Reinsmidt | 1.2.0 | [MIT](app/src/main/assets/weather/LICENSE-Nimbus.txt) | Weather | Yes, rewritten |
| [NextFeed](https://github.com/ericreinsmidt/nextui-rss-reader) by Eric Reinsmidt | 1.3.0 | [MIT](app/src/main/assets/feeds/LICENSE-NextFeed.txt) | Feeds | Yes, rewritten |
| [NothingClock](https://github.com/Lin0u0/NextUI-NothingClock-Pak) by Lin0u0 | 0.1.1 | [MIT](app/src/main/assets/licences/NothingClock-MIT.txt) | Clock | Yes, rewritten |
| [Speed](https://github.com/evolver79/nextui-speed-pak) by evolver79 | 1.2.0 | [MIT](app/src/main/assets/speed/LICENSE-Speed.txt) | Speed | Yes, rewritten |
| [SDLReader](https://github.com/Helaas/SDLReader-brick) by Kevin Vranken (Helaas) | 2.5.3, commit bf4f0f7 | [AGPL-3.0](app/src/main/assets/reader/LICENSE-SDLReader.txt) | Reader | Its fonts and its manual. The build fetches the code |
| [ROCKNIX](https://github.com/ROCKNIX/distribution) | | GPL-2.0 | Its light driver for the Hammer Pro U shows where the 24 lights are | No, it was only read |

## The toolkits they draw with

| Name | Version | Licence | Used for | Here? |
|---|---|---|---|---|
| [PakKit](https://github.com/ericreinsmidt/pakkit) by Eric Reinsmidt | | [MIT](app/src/main/assets/weather/LICENSE-Nimbus.txt) | The look of Weather and Feeds | Yes, rewritten |
| [Apostrophe](https://github.com/Helaas/Apostrophe) by Kevin Vranken | | [MIT](app/src/main/assets/weather/LICENSE-Nimbus.txt) | The same | Yes, rewritten |
| [Dot](https://github.com/evolver79/nextui-dotui) by evolver79 | commit b1c4d06 | [MIT](app/src/main/assets/speed/LICENSE-Speed.txt) | The look of Speed | Yes, rewritten |
| [Lucide](https://github.com/lucide-icons/lucide) by Lucide Icons and Contributors, with parts of Feather by Cole Bemis | | [ISC and MIT](app/src/main/assets/licences/Lucide-ISC.txt) | The icons of the Boombrick look | Yes |
| [SunCalc](https://github.com/mourner/suncalc) by Volodymyr Agafonkin | | [BSD-2-Clause](app/src/main/assets/licences/SunCalc-BSD-2-Clause.txt) | The moon in Weather | Yes, rewritten |

## The libraries

| Name | Version | Licence | Used for | Here? |
|---|---|---|---|---|
| AndroidX with Compose and [Media3](https://github.com/androidx/media), Kotlin, Guava | Compose 2026.12.00, Media3 1.11.1, Kotlin 2.5.0 | [Apache-2.0](app/src/main/assets/licences/Apache-2.0.txt) | The screens and the player | In the app |
| [QR Code generator](https://github.com/nayuki/QR-Code-generator) by Project Nayuki | 1.8.0 | [MIT](app/src/main/assets/licences/QR-Code-generator-MIT.txt) | The QR code in Weather | In the app |
| [SDL2](https://github.com/libsdl-org/SDL) and [SDL2_ttf](https://github.com/libsdl-org/SDL_ttf) | 2.32.10 and 2.24.0 | zlib: [SDL2](app/src/main/assets/licences/SDL2-zlib.txt), [SDL2_ttf](app/src/main/assets/licences/SDL2_ttf-zlib.txt) | Reader | SDL2's Java files, changed in one place. The build fetches the rest |
| [MuPDF](https://mupdf.com) and jbig2dec by Artifex | 1.26.7 | [AGPL-3.0](app/src/main/assets/reader/LICENSE-SDLReader.txt) | Reader | In the app |
| WebP patch for MuPDF from [KOReader](https://github.com/koreader/koreader-base) | commit 30ddfa0 | [AGPL-3.0](app/src/main/assets/reader/LICENSE-SDLReader.txt) | Reader | In the app |
| [libarchive](https://github.com/libarchive/libarchive) | 3.7.2 | [BSD](app/src/main/assets/licences/libarchive-BSD.txt) | Reader | In the app |
| [libwebp](https://github.com/webmproject/libwebp) | 1.3.2 | [BSD-3-Clause](app/src/main/assets/licences/libwebp-BSD-3-Clause.txt), [patents](app/src/main/assets/licences/libwebp-PATENTS.txt) | Reader | In the app |
| [Nuklear](https://github.com/Immediate-Mode-UI/Nuklear) | 4.12.8 | [MIT](app/src/main/assets/licences/Nuklear-MIT.txt) | Reader | In the app |
| FreeType, HarfBuzz | As in SDL2_ttf and MuPDF | [FreeType License](app/src/main/assets/licences/FreeType-FTL.txt), [MIT](app/src/main/assets/licences/HarfBuzz-MIT.txt) | Reader | In the app |
| libjpeg, OpenJPEG, Little CMS, Gumbo, zlib | As in MuPDF | [IJG](app/src/main/assets/licences/libjpeg-IJG.txt), [BSD-2-Clause](app/src/main/assets/licences/OpenJPEG-BSD-2-Clause.txt), [MIT](app/src/main/assets/licences/lcms2-MIT.txt), [Apache-2.0](app/src/main/assets/licences/gumbo-parser-Apache-2.0.txt), [zlib](app/src/main/assets/licences/zlib.txt) | Reader | In the app |

## The typefaces

| Name | Licence | Used for | Here? |
|---|---|---|---|
| MiSans by Xiaomi. This app uses the MiSans font | [Xiaomi's terms](https://hyperos.mi.com/font/en/). It may sit in an app, but not be handed out by itself | Music, the NX look. Lights and Shortcuts | In the app. `tools/fetch-fonts.sh` fetches it from Xiaomi |
| Rounded M+ 1c with the Nerd Fonts symbols | [M+ and SIL OFL 1.1](app/src/main/assets/fonts/RoundedMplus1cNerdFont-Bold.LICENSE.txt) | Weather, Feeds | Yes |
| [Hanken Grotesk](https://github.com/marcologous/hanken-grotesk) by Alfredo Marco Pradil | SIL OFL 1.1 | The lettering in the banner | No, only the picture |
| Doto, Geist, Geist Mono | SIL OFL 1.1: [Doto](app/src/main/assets/fonts/LICENSE-Doto.txt), [Geist](app/src/main/assets/fonts/LICENSE-Geist.txt) | Clock, Speed | Yes |
| Space Grotesk, Space Mono | SIL OFL 1.1: [Grotesk](app/src/main/assets/licences/SpaceGrotesk-OFL-1.1.txt), [Mono](app/src/main/assets/licences/SpaceMono-OFL-1.1.txt) | Clock | Yes |
| [Outfit](https://github.com/Outfitio/Outfit-Fonts), [Figtree](https://github.com/erikdkennedy/figtree) | SIL OFL 1.1: [Outfit](app/src/main/assets/licences/Outfit-OFL-1.1.txt), [Figtree](app/src/main/assets/licences/Figtree-OFL-1.1.txt) | Music, the Boombrick look | Yes |
| Barlow Condensed | [SIL OFL 1.1](app/src/main/assets/racing/licenses/OFL-Barlow.txt) | Racing | Yes |
| Inter, JetBrains Mono, Noto Serif Condensed, Roboto | [SIL OFL 1.1 and Apache-2.0](app/src/main/assets/reader/fonts/LICENSES.txt) | Reader, Music's Cassette look | Yes |
| ChicagoFLF by Robin Casady, PixelMplus, Schumacher Clean | [Public domain and free licences](app/src/main/assets/classic/FONTS-COPYING.txt) | Music, the Classic look | Yes |
| Noto, Charis SIL, URW base 35, Droid Sans Fallback | SIL OFL 1.1: [Noto](app/src/main/assets/licences/Noto-OFL-1.1.txt), [Charis SIL](app/src/main/assets/licences/CharisSIL-OFL-1.1.txt), [URW](app/src/main/assets/licences/URW-base35-OFL-1.1.txt). Droid: [Apache-2.0](app/src/main/assets/licences/Apache-2.0.txt) | Books that come without letters | In the app, inside MuPDF |

## The data

| Name | Licence | Used for | Here? |
|---|---|---|---|
| [F1DB](https://github.com/f1db/f1db), circuit drawings by Jules Roy | [CC BY 4.0](app/src/main/assets/racing/licenses/CC-BY-4.0.txt) | The tracks and their history, at commit 0921cd9 | Yes, turned into pictures and tables |
| [Jolpica](https://github.com/jolpica/jolpica-f1) | [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/) | Seasons, results, standings | No. The app asks for it when you open Racing |
| [Open-Meteo](https://open-meteo.com) | [CC BY 4.0](app/src/main/assets/racing/licenses/CC-BY-4.0.txt) | Forecasts | No. The app asks for them |
| [wttr.in](https://wttr.in), [WeatherAPI.com](https://www.weatherapi.com), [GeoJS](https://www.geojs.io) | Each service's terms | Clock's weather, the little weather pictures, the first guess at your town | No |
| [MusicBrainz](https://musicbrainz.org) and the [Cover Art Archive](https://coverartarchive.org) | Each service's terms | Missing covers in the Boombrick look | No. The app asks them when you allow it |
| [LRCLIB](https://lrclib.net), [Radio Browser](https://www.radio-browser.info), Apple's podcast directory, [LibreSpeed](https://librespeed.org) | Each service's terms | Lyrics, stations, podcasts, test servers | No |
