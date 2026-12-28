package com.nxextras.lights

/** What one zone does. [speed] is how long one round takes, in milliseconds; [brightness] is in percent. */
data class ZoneLook(val effect: Effect = Effect.STATIC, val rgb: Int = 0xFFFFFF, val speed: Int = 1000, val brightness: Int = 50)

/** A name and what each of the five zones does. */
data class Look(val name: String, val zones: Map<Zone, ZoneLook>) {
    operator fun get(z: Zone): ZoneLook = zones[z] ?: ZoneLook()

    /** SELECT and START hang on one brightness in the driver, so one takes the other along. */
    fun with(z: Zone, l: ZoneLook): Look = copy(zones = zones.mapValues { (k, v) ->
        if (k == z) l else if (k.group == z.group) v.copy(brightness = l.brightness) else v
    })

    fun all(change: (ZoneLook) -> ZoneLook): Look = copy(zones = zones.mapValues { change(it.value) })

    /** One line: the name, then every zone as id:effect,colour,speed,brightness. */
    fun encode(): String = escape(name) + Zone.LOOK.joinToString("") { z ->
        val l = this[z]
        ";${z.id}:${l.effect.code},${"%06X".format(l.rgb)},${l.speed},${l.brightness}"
    }

    companion object {
        fun decode(line: String): Look? {
            val parts = line.split(';')
            val found = parts.drop(1).mapNotNull { p ->
                val z = Zone.LOOK.firstOrNull { it.id == p.substringBefore(':') } ?: return@mapNotNull null
                val v = p.substringAfter(':', "").split(',')
                if (v.size < 4) return@mapNotNull null
                z to ZoneLook(v[0].toIntOrNull()?.let { Effect.of(it) } ?: Effect.STATIC,
                    ((v[1].toLongOrNull(16) ?: 0xFFFFFF) and 0xFFFFFF).toInt(),
                    (v[2].toIntOrNull() ?: 1000).coerceIn(0, 4900), (v[3].toIntOrNull() ?: 50).coerceIn(0, 100))
            }.toMap()
            if (found.isEmpty() || parts[0].isBlank()) return null
            return Look(unescape(parts[0]), Zone.LOOK.associateWith { found[it] ?: ZoneLook() })
        }

        private val ODD = listOf('%', ';', '\n', '\r')
        private fun escape(s: String) = s.map { if (it in ODD) "%%%02X".format(it.code) else it.toString() }.joinToString("")
        private fun unescape(s: String) = Regex("%([0-9A-F]{2})").replace(s) { it.groupValues[1].toInt(16).toChar().toString() }
    }
}

private fun look(name: String, sticks: ZoneLook, bar: ZoneLook = sticks, triggers: ZoneLook = sticks, select: ZoneLook = sticks, start: ZoneLook = select) =
    Look(name, mapOf(Zone.STICKS to sticks, Zone.BAR to bar, Zone.TRIGGERS to triggers, Zone.KEY1 to select, Zone.KEY2 to start.copy(brightness = select.brightness)))

private fun still(rgb: Int, brightness: Int = 50) = ZoneLook(Effect.STATIC, rgb, 500, brightness)
private fun breathe(rgb: Int, speed: Int, brightness: Int = 50) = ZoneLook(Effect.BREATHE, rgb, speed, brightness)

/** Looks to start from. They can't be changed or deleted: changing one makes a copy of your own. */
val BUILT_IN: List<Look> = listOf(
    look("Reading lamp", still(0xFFB060, 40)),
    look("Green screen", still(0x46FF1E, 40)),
    look("Campfire", breathe(0xFF4A00, 2600), breathe(0xFF7A10, 3400), breathe(0xFF2A00, 2100), still(0xFF5A00, 40)),
    look("Deep end", breathe(0x0060FF, 4200), breathe(0x00C8C8, 4900), breathe(0x0030FF, 4200), still(0x00A0FF, 40)),
    look("Arcade", still(0xFF1E8C), still(0x00C8FF), still(0xFFC800), still(0xFF1E8C, 60), still(0x00C8FF, 60)),
    look("Bubble gum", still(0xFF5AA0), still(0x5AA0FF), still(0xFF5AA0), still(0x5AA0FF)),
    look("Traffic light", still(0x00FF30), still(0xFF0000), still(0xFFA000), still(0x00FF30), still(0xFF0000)),
    look("Night shift", still(0xFF0A00, 10)),
    look("Just the back", still(0xFFFFFF, 0), still(0xFFB060, 60), still(0xFFFFFF, 0), still(0xFFFFFF, 0)),
)

/** What the lights go along with. */
enum class React { NOTHING, PICTURE, MUSIC }
/** When charging has its own light. */
enum class Charge { OFF, SCREEN_OFF, ALWAYS }
/** What happens when the screen goes off. */
enum class Sleep { OFF, STAY }

/** Everything the Lights page sets. [mine] off leaves the lights to TrimUI, [dark] turns them off altogether. */
data class LightsConfig(
    val mine: Boolean = false,
    val dark: Boolean = false,
    val current: String = BUILT_IN[0].name,
    val saved: List<Look> = emptyList(),
    val react: React = React.NOTHING,
    val charge: Charge = Charge.SCREEN_OFF,
    val low: Boolean = true,
    val info: Map<Group, Int> = Group.entries.associateWith { 50 },
    val sleep: Sleep = Sleep.OFF,
) {
    val looks: List<Look> get() = BUILT_IN + saved
    val look: Look get() = looks.firstOrNull { it.name == current } ?: BUILT_IN[0]
    val own: Boolean get() = saved.any { it.name == current }

    fun step(by: Int): LightsConfig {
        val all = looks
        return copy(current = all[(all.indexOfFirst { it.name == look.name } + by).mod(all.size)].name)
    }

    fun edit(change: (Look) -> Look): LightsConfig {
        val now = look
        val new = change(now)
        if (new == now) return this
        if (own) return copy(saved = saved.map { if (it.name == current) new.copy(name = current) else it })
        val name = free("My look 1") { "My look $it" }
        return copy(current = name, saved = saved + new.copy(name = name))
    }

    fun choose(name: String): LightsConfig = if (looks.any { it.name == name }) copy(current = name) else this

    fun duplicate(): LightsConfig {
        val name = free("${look.name} 2") { "${look.name} $it" }
        return copy(current = name, saved = saved + look.copy(name = name))
    }

    fun rename(to: String): LightsConfig {
        val want = to.trim()
        if (!own || want.isEmpty() || want == current) return this
        val name = free(want) { "$want $it" }
        return copy(current = name, saved = saved.map { if (it.name == current) it.copy(name = name) else it })
    }

    fun delete(): LightsConfig = if (own) copy(current = BUILT_IN[0].name, saved = saved.filterNot { it.name == current }) else this

    private fun free(first: String, next: (Int) -> String): String {
        val taken = looks.map { it.name }.toSet()
        return if (first !in taken) first else generateSequence(2) { it + 1 }.map(next).first { it !in taken }
    }

    fun encode(): String = buildString {
        appendLine("mine=${if (mine) 1 else 0}")
        appendLine("dark=${if (dark) 1 else 0}")
        appendLine("current=${current.replace("\n", "%0A")}")
        for (l in saved) appendLine("saved=${l.encode()}")
        appendLine("react=$react")
        appendLine("charge=$charge")
        appendLine("low=${if (low) 1 else 0}")
        appendLine("info=" + info.entries.joinToString(",") { "${it.key.file}:${it.value}" })
        appendLine("sleep=$sleep")
    }

    companion object {
        fun decode(text: String): LightsConfig {
            val lines = text.lines().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }
            fun last(k: String) = lines.lastOrNull { it.first == k }?.second
            val d = LightsConfig()
            val info = (last("info") ?: "").split(',').mapNotNull { p ->
                val g = Group.entries.firstOrNull { it.file == p.substringBefore(':') } ?: return@mapNotNull null
                p.substringAfter(':', "").toIntOrNull()?.let { g to it.coerceIn(0, 100) }
            }
            return LightsConfig(
                mine = (last("mine") ?: "0") == "1",
                dark = (last("dark") ?: "0") == "1",
                current = last("current")?.replace("%0A", "\n") ?: d.current,
                saved = lines.filter { it.first == "saved" }.mapNotNull { Look.decode(it.second) }.distinctBy { it.name },
                react = React.entries.firstOrNull { it.name == last("react") } ?: d.react,
                charge = Charge.entries.firstOrNull { it.name == last("charge") } ?: d.charge,
                low = last("low")?.let { it == "1" } ?: d.low,
                info = d.info + info,
                sleep = Sleep.entries.firstOrNull { it.name == last("sleep") } ?: d.sleep,
            )
        }
    }
}
