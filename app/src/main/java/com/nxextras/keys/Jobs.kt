package com.nxextras.keys

/** Things a key can do besides opening an app. [group] is the heading they stand under on the page. */
enum class Do(val label: String, val group: String) {
    LIGHTS("Lights on or off", "Lights"), NEXT_LOOK("Next look", "Lights"),
    PLAY("Play or pause", "Music"), NEXT_SONG("Next song", "Music"), LAST_SONG("Previous song", "Music"),
    MUTE("Mute", "Sound"), VOLUME_UP("Volume up", "Sound"), VOLUME_DOWN("Volume down", "Sound"),
    BRIGHTER("Brighter screen", "Screen"), DARKER("Darker screen", "Screen"), NIGHT("Night mode on or off", "Screen"), SCREENSHOT("Take a screenshot", "Screen"),
    LOCK("Turn the screen off", "Screen"),
    HOME("Home", "Android"), RECENTS("Recent apps", "Android"), QUICK_SETTINGS("Quick settings", "Android"), NOTIFICATIONS("Notifications", "Android"),
}

/** What a gesture does. */
sealed interface Job {
    val label: String
    fun encode(): String

    data class Run(val what: Do) : Job {
        override val label get() = what.label
        override fun encode() = "run:$what"
    }

    data class Open(val pkg: String, val cls: String, val name: String) : Job {
        override val label get() = name
        override fun encode() = "open:$pkg/$cls ${name.replace("%", "%25").replace("\n", "%0A").replace("\r", "%0D")}"
    }

    companion object {
        fun decode(s: String): Job? = when (s.substringBefore(':')) {
            "run" -> Do.entries.firstOrNull { it.name == s.substringAfter(':') }?.let { Run(it) }
            "open" -> {
                val where = s.substringAfter(':').substringBefore(' ')
                val pkg = where.substringBefore('/'); val cls = where.substringAfter('/', "")
                if (pkg.isEmpty() || cls.isEmpty()) null
                else Open(pkg, cls, s.substringAfter(' ', cls).replace("%0D", "\r").replace("%0A", "\n").replace("%25", "%"))
            }
            else -> null
        }
    }
}

/** What happens while Fn is on. Null leaves a thing alone; volume 0 is mute. All in percent. */
data class NightConfig(val volume: Int? = null, val lightsOff: Boolean = false, val brightness: Int? = null, val warm: Int? = null) {
    val any: Boolean get() = volume != null || lightsOff || brightness != null || warm != null
}

/** Everything the Shortcuts page sets. */
data class KeysConfig(val jobs: Map<Gesture, Job> = emptyMap(), val inGames: Boolean = true, val night: NightConfig = NightConfig()) {
    fun set(g: Gesture, job: Job?): KeysConfig = copy(jobs = if (job == null) jobs - g else jobs + (g to job))

    fun encode(): String = buildString {
        appendLine("inGames=${if (inGames) 1 else 0}")
        for ((g, j) in jobs) appendLine("${g.key}.${g.way}=${j.encode()}")
        night.volume?.let { appendLine("nightVolume=$it") }
        if (night.lightsOff) appendLine("nightLightsOff=1")
        night.brightness?.let { appendLine("nightBrightness=$it") }
        night.warm?.let { appendLine("nightWarm=$it") }
    }

    companion object {
        fun decode(text: String): KeysConfig {
            val lines = text.lines().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }
            fun last(k: String) = lines.lastOrNull { it.first == k }?.second
            fun percent(k: String) = last(k)?.toIntOrNull()?.coerceIn(0, 100)
            val jobs = LinkedHashMap<Gesture, Job>()
            for ((k, v) in lines) {
                val f = FKey.entries.firstOrNull { it.name == k.substringBefore('.') } ?: continue
                val w = Way.entries.firstOrNull { it.name == k.substringAfter('.', "") } ?: continue
                Job.decode(v)?.let { jobs[Gesture(f, w)] = it }
            }
            return KeysConfig(jobs, last("inGames") != "0", NightConfig(percent("nightVolume"), last("nightLightsOff") == "1", percent("nightBrightness"), percent("nightWarm")))
        }
    }
}
