package com.nxextras.keys

import java.io.File
import java.io.IOException

/** The Fn switch, which the console's own driver shows to every app as a line like "fn_key=0". */
class FnSwitch(private val file: File = File("/sys/class/fn_key/fn_key_gpio/fn")) {
    /** Null on a console without one. */
    fun read(): Boolean? = try { file.readText().trim().substringAfterLast('=').toIntOrNull()?.let { it != 0 } } catch (e: IOException) { null }
}
