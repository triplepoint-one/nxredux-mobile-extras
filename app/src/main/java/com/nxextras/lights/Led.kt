package com.nxextras.lights

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

/** Lights that share one brightness. [cap] is the most TrimUI's own light page ever sets, so nothing here runs brighter. */
enum class Group(val file: String, val cap: Int) {
    BAR("max_scale", 60), KEYS("max_scale_f1f2", 46), STICKS("max_scale_lr", 100), TRIGGERS("max_scale_rear", 100);

    /** 0 to 100 percent as the driver's number. Anything above 0 still glows. */
    fun scale(percent: Int): Int {
        val p = percent.coerceIn(0, 100)
        return if (p == 0) 0 else maxOf(1, (p * cap + 50) / 100)
    }
}

/** The light driver's zones. A look is made of the five in [LOOK]; the two single sticks are for [LedDriver.paint]. */
enum class Zone(val id: String, val group: Group) {
    STICKS("lr", Group.STICKS), BAR("m", Group.BAR), TRIGGERS("rear", Group.TRIGGERS),
    KEY1("f1", Group.KEYS), KEY2("f2", Group.KEYS), STICK_L("l", Group.STICKS), STICK_R("r", Group.STICKS);

    companion object { val LOOK = listOf(STICKS, BAR, TRIGGERS, KEY1, KEY2) }
}

/** What the driver can do by itself, under the names NX Redux gives them on the Brick Pro. */
enum class Effect(val code: Int, val label: String) {
    LINEAR(1, "Linear"), BREATHE(2, "Breathe"), INTERVAL(3, "Interval breathe"), STATIC(4, "Static"),
    BLINK1(5, "Blink 1"), BLINK2(6, "Blink 2"), BLINK3(7, "Blink 3");

    companion object { fun of(code: Int) = entries.firstOrNull { it.code == code } }
}

/**
 * Puts values into the driver's files. In time with the music that's up to 150 colours and starts a second, so their
 * files stay open. Both always have the same number of letters, so nothing of the last value can be left behind.
 */
class LedFiles(
    private val root: File,
    private val open: (File) -> FileChannel = { FileChannel.open(it.toPath(), StandardOpenOption.WRITE) },
) : (String, String) -> Unit {
    private val files = HashMap<String, FileChannel>()

    override fun invoke(name: String, value: String) {
        val bytes = value.toByteArray()
        if (name !in LedDriver.STARTS && !name.startsWith("effect_rgb_hex_")) { FileOutputStream(File(root, name)).use { it.write(bytes) }; return }
        try { files.getOrPut(name) { open(File(root, name)) }.write(ByteBuffer.wrap(bytes), 0) }
        catch (e: IOException) { files.remove(name)?.close(); throw e }
    }
}

/**
 * The console's lights, through the files TrimUI's light driver leaves open to every app (the Brick Pro has the same
 * ones). The driver runs the effects by itself, so nothing has to stay awake for them. On a device without these files
 * every call does nothing.
 */
class LedDriver(
    private val root: File = File("/sys/class/led_anim"),
    private val write: (String, String) -> Unit = LedFiles(root),
) {
    private val names: Set<String> by lazy { root.list()?.filter { it in OURS }?.toSet() ?: emptySet() }
    val available: Boolean get() = "effect_m" in names && File(root, "effect_m").canWrite()

    /** What was written last. Values stay in the driver, so the same one again would be a wasted write. */
    private val last = HashMap<String, String>()
    /** For when somebody else may have changed the lights. */
    fun forget() { last.clear() }

    /** Starts [effect] on a zone and leaves the driver to it. */
    fun show(zone: Zone, effect: Effect, rgb: Int, speedMs: Int, percent: Int) {
        wake()
        put(zone.group.file, zone.group.scale(percent))
        put("effect_cycles_${zone.id}", FOREVER)
        put("effect_duration_${zone.id}", speedMs.coerceIn(0, 4900))
        put("effect_rgb_hex_${zone.id}", hex(rgb))
        // Writing the effect starts all of it. At brightness 0 a running effect would keep glowing, so it's stopped.
        put("effect_${zone.id}", if (percent <= 0) STOP else effect.code)
    }

    /** Fades a zone from whatever it shows to one colour, at the brightness it has. */
    fun paint(zone: Zone, rgb: Int, fadeMs: Int) {
        wake()
        put("effect_cycles_${zone.id}", 1)
        put("effect_duration_${zone.id}", fadeMs.coerceIn(0, 4900))
        put("effect_rgb_hex_${zone.id}", hex(rgb))
        put("effect_${zone.id}", Effect.LINEAR.code)
    }

    fun brightness(group: Group, percent: Int) { put(group.file, group.scale(percent)) }

    fun dark(zone: Zone) {
        put(zone.group.file, 0)
        stop(zone)
    }

    fun stop(zone: Zone) { put("effect_${zone.id}", STOP) }

    /** What the lights are set to right now, whoever did it. */
    fun now(): Map<Zone, ZoneLook> {
        val s = snapshot()
        fun n(name: String) = s[name]?.toIntOrNull()
        val off = n("effect_enable") == 0
        return Zone.LOOK.associateWith { z ->
            val e = n("effect_${z.id}") ?: 0
            ZoneLook(Effect.of(e) ?: Effect.STATIC, s["effect_rgb_hex_${z.id}"]?.toIntOrNull(16) ?: 0, (n("effect_duration_${z.id}") ?: 0).coerceIn(0, 4900),
                if (off || e == STOP) 0 else ((n(z.group.file) ?: 0) * 100 / z.group.cap).coerceIn(0, 100))
        }
    }

    /** Everything this app ever writes, as it is now. */
    fun snapshot(): Map<String, String> = names.sorted().mapNotNull { n ->
        try { File(root, n).readText().trim().takeIf { it.isNotEmpty() }?.let { n to it } } catch (e: IOException) { null }
    }.toMap()

    fun restore(saved: Map<String, String>) {
        forget()
        val effects = Zone.entries.map { "effect_${it.id}" }.toSet()
        for ((n, v) in saved) if (n !in effects) put(n, if (n.startsWith("effect_rgb_hex_")) "$v " else v)
        // The two sticks together come after each one alone, so that the pair has the last word.
        for (z in Zone.entries.sortedByDescending { it !in Zone.LOOK }) saved["effect_${z.id}"]?.let { put("effect_${z.id}", it) }
    }

    /** Lights switched off somewhere else don't take an effect. */
    private fun wake() {
        if ("effect_enable" in last) return
        last["effect_enable"] = "1"
        val off = try { "effect_enable" in names && File(root, "effect_enable").readText().trim() == "0" } catch (e: IOException) { false }
        if (off) { last.remove("effect_enable"); put("effect_enable", 1) }
    }

    private fun put(name: String, value: Any) {
        if (name !in names) return
        val text = value.toString()
        // Writing an effect starts it, so that one always goes out.
        if (last.put(name, text) == text && !starts(name)) return
        try { write(name, "$text\n") } catch (e: IOException) { last.remove(name) /* closed by a firmware update: the page says so */ }
    }

    private fun starts(name: String) = STARTS.any { it == name }

    /** By hand, because String.format would take longer than writing it. */
    private fun hex(rgb: Int) = String(CharArray(7) { if (it == 6) ' ' else "0123456789ABCDEF"[rgb shr (20 - 4 * it) and 15] })

    internal companion object {
        private const val FOREVER = -1
        private const val STOP = 0
        val STARTS = Zone.entries.map { "effect_${it.id}" }
        private val OURS = Group.entries.map { it.file }.toSet() + "effect_enable" +
            Zone.entries.flatMap { listOf("effect_${it.id}", "effect_rgb_hex_${it.id}", "effect_duration_${it.id}", "effect_cycles_${it.id}") }
    }
}
