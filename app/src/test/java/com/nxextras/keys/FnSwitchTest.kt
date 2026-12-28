package com.nxextras.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FnSwitchTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun readsTheSwitch() {
        val f = tmp.newFile("fn"); val s = FnSwitch(f)
        for ((text, want) in listOf("fn_key=0\n" to false, "fn_key=1\n" to true, "1" to true, "0" to false, "" to null, "fn_key=\n" to null, "what" to null)) {
            f.writeText(text); assertEquals(text, want, s.read())
        }
    }

    @Test fun aConsoleWithoutOneSaysSo() { assertNull(FnSwitch(File(tmp.root, "none")).read()) }
}
