package com.nxextras.music.boombrick

import android.graphics.Path
import androidx.core.graphics.PathParser

/**
 * The icons Boombrick 0.7.1 by ujjwal313 uses (GPL-3.0: internal/ui/icons/paths.go), and "queue", which it doesn't have. They
 * come from Lucide (ISC, parts of it from Feather, MIT), drawn with a line on a sheet of 24 by 24.
 */
internal object Icons {
    private val made = HashMap<String, Path>()
    /** One path for all of an icon, so that lines that cross don't show where they do. Each of its lines starts from the sheet's corner, also one with a small m. */
    fun path(name: String): Path = made.getOrPut(name) { Path().apply { LINES.getValue(name).split(APART).forEach { addPath(PathParser.createPathFromPathData(it)) } } }
    fun has(name: String) = name in LINES
    private val APART = Regex(" (?=[mM])")

    private val LINES = mapOf(
        "play" to "M6 3l14 9-14 9V3z",
        "pause" to "M6 4h4v16H6z M14 4h4v16h-4z",
        "prev" to "M19 20 9 12l10-8v16z M5 19V5",
        "next" to "M5 4l10 8-10 8V4z M19 5v14",
        "shuffle" to "m18 14 4 4-4 4 m18 2 4 4-4 4 M2 18h1.973a4 4 0 0 0 3.3-1.7l5.454-7.6a4 4 0 0 1 3.3-1.7H22 M2 6h1.972a4 4 0 0 1 3.392 1.88 M22 18h-6.041a4 4 0 0 1-3.3-1.8l-.359-.45",
        "repeat" to "m17 2 4 4-4 4 M3 11v-1a4 4 0 0 1 4-4h14 m7 22-4-4 4-4 M21 13v1a4 4 0 0 1-4 4H3",
        "wifi" to "M12 20h.01 M2 8.82a15 15 0 0 1 20 0 M5 12.859a10 10 0 0 1 14 0 M8.5 16.429a5 5 0 0 1 7 0",
        "wifioff" to "M12 20h.01 M8.5 16.429a5 5 0 0 1 7 0 M5 12.859a10 10 0 0 1 5.17-2.69 M19 12.859a10 10 0 0 0-2.007-1.523 M2 8.82a15 15 0 0 1 4.177-2.643 M22 8.82a15 15 0 0 0-11.288-3.764 m2 2 20 20",
        "headphones" to "M3 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a9 9 0 0 1 18 0v7a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3",
        "search" to "m21 21-4.34-4.34 M11 3a8 8 0 1 0 0 16a8 8 0 1 0 0 -16z",
        "lyrics" to "m11 7.601-5.994 8.19a1 1 0 0 0 .1 1.298l.817.818a1 1 0 0 0 1.314.087L15.09 12 M16.5 21.174C15.5 20.5 14.372 20 13 20c-2.058 0-3.928 2.356-6 2-2.072-.356-2.775-3.369-1.5-4.5 M16 2a5 5 0 1 0 0 10a5 5 0 1 0 0 -10z",
        "music" to "M9 18V5l12-2v13 M6 15a3 3 0 1 0 0 6a3 3 0 1 0 0 -6z M18 13a3 3 0 1 0 0 6a3 3 0 1 0 0 -6z",
        "queue" to "M21 15V6 M18.5 13a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0 -5z M12 12H3 M16 6H3 M12 18H3",
        "sd" to "M6 22a2 2 0 0 1-2-2V6l4-4h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2Z M10 6v2 M14 6v2 M18 6v2",
        "radio" to "M4.9 16.1C1 12.2 1 5.8 4.9 1.9 M7.8 4.7a6.14 6.14 0 0 0-.8 7.5 M12 7a2 2 0 1 0 0 4a2 2 0 1 0 0 -4z M16.2 4.8c2 2 2.26 5.11.8 7.47 M19.1 1.9a9.96 9.96 0 0 1 0 14.1 M9.5 18h5 m8 22 4-11 4 11",
        "refresh" to "M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8 M21 3v5h-5",
        "moon" to "M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z",
        "grip" to "M9 5h.01 M9 12h.01 M9 19h.01 M15 5h.01 M15 12h.01 M15 19h.01",
        "updown" to "m21 16-4 4-4-4 M17 20V4 m3 8 4-4 4 4 M7 4v16",
        "trash" to "M3 6h18 M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6 M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2",
        "heart" to "M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z",
        "clock" to "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0 -20z M12 6v6l4 2",
        "right" to "m9 18 6-6-6-6",
        "left" to "m15 18-6-6 6-6",
        "up" to "m18 15-6-6-6 6",
        "down" to "m6 9 6 6 6-6",
        "backspace" to "M10 5a2 2 0 0 0-1.344.519l-6.328 5.74a1 1 0 0 0 0 1.481l6.328 5.741A2 2 0 0 0 10 19h10a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2z m12 9 6 6 m18 9-6 6",
        "logout" to "m16 17 5-5-5-5 M21 12H9 M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4",
        "palette" to "M12 22a1 1 0 0 1 0-20 10 9 0 0 1 10 9 5 5 0 0 1-5 5h-2.25a1.75 1.75 0 0 0-1.4 2.8l.3.4a1.75 1.75 0 0 1-1.4 2.8z M13.5 6.5h.01 M17.5 10.5h.01 M6.5 12.5h.01 M8.5 7.5h.01",
        "cassette" to "M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z M6 10a2 2 0 1 0 4 0a2 2 0 1 0-4 0z M8 12h8 M14 10a2 2 0 1 0 4 0a2 2 0 1 0-4 0z m6 20 .7-2.9A1.4 1.4 0 0 1 8.1 16h7.8a1.4 1.4 0 0 1 1.4 1l.7 3",
        "space" to "M22 17v1c0 .5-.5 1-1 1H3c-.5 0-1-.5-1-1v-1",
        "sliders" to "M4 21v-7 M4 10V3 M12 21v-9 M12 8V3 M20 21v-5 M20 12V3 M2 14h4 M10 8h4 M18 16h4",
        "blocks" to "M15 3h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z M10 21V8a1 1 0 0 0-1-1H4a1 1 0 0 0-1 1v12a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-5a1 1 0 0 0-1-1H3",
        "power" to "M12 2v10 M18.4 6.6a9 9 0 1 1-12.77.04",
        "eq" to "M2 10v3 M6 6v11 M10 3v18 M14 8v7 M18 5v13 M22 10v3",
        "speaker" to "M6 2h12a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z M12 6h.01 M12 10a4 4 0 1 0 0 8a4 4 0 1 0 0 -8z M12 14h.01",
        "bluetooth" to "m7 7 10 10-5 5V2l5 5L7 17",
        "settings" to "M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0 -6z",
        "folder" to "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z",
    )
}
