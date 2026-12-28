package com.nxextras.lights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

/** How the values get into the driver's files, up to 150 times a second. */
class LedFilesTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var root: File
    private var opened = 0
    private var broken = 0

    @Before fun console() {
        root = tmp.root
        for ((f, v) in listOf("effect_m" to "0\n", "effect_rgb_hex_m" to "00FF33 \n", "effect_duration_m" to "1500\n", "max_scale" to "100\n")) File(root, f).writeText(v)
    }

    private fun files() = LedFiles(root) { f -> opened++; FileChannel.open(f.toPath(), StandardOpenOption.WRITE).also { if (broken-- > 0) it.close() } }
    private fun now(name: String) = File(root, name).readText()

    @Test fun `the last value is the one that's there`() {
        val f = files()
        for (c in listOf("123456 \n", "00000A \n", "ABCDEF \n")) { f("effect_rgb_hex_m", c); f("effect_m", "1\n"); assertEquals(c, now("effect_rgb_hex_m")) }
        assertEquals("1\n", now("effect_m"))
    }

    @Test fun `a short value leaves nothing of a long one`() {
        val f = files(); f("effect_duration_m", "66\n"); f("max_scale", "5\n"); f("max_scale", "0\n")
        assertEquals("66\n", now("effect_duration_m")); assertEquals("0\n", now("max_scale"))
    }

    @Test fun `in time with the music it doesn't open the same files over and over`() {
        val f = files(); repeat(100) { f("effect_rgb_hex_m", "%06X \n".format(it)); f("effect_m", "1\n") }
        assertEquals(2, opened); assertEquals("000063 \n", now("effect_rgb_hex_m"))
    }

    @Test fun `a file that stops taking values is said and opened anew the next time`() {
        val f = files(); broken = 1
        assertThrows(IOException::class.java) { f("effect_m", "1\n") }
        f("effect_m", "4\n"); assertEquals("4\n", now("effect_m")); assertEquals(2, opened)
    }
}
