package com.nxextras.keys

import org.junit.Assert.assertEquals
import org.junit.Test

class FrontTest {
    private fun front(pkg: String, cls: String, home: String? = "com.nxredux.mobile") = Front.of(pkg, cls, "com.nxextras", home)

    @Test fun nxReduxIsTheHomeScreen() = assertEquals(Front.HOME, front("com.nxredux.mobile", "com.nxredux.mobile.HomeAlias"))

    @Test fun nxReduxPlaysGamesItself() = assertEquals(Front.GAME, front("com.nxredux.mobile", "com.nxredux.mobile.runner.GameActivity"))

    @Test fun ourToolsAndAndroidsSettingsAreTools() {
        assertEquals(Front.TOOL, front("com.nxextras", "com.nxextras.music.MusicActivity"))
        assertEquals(Front.TOOL, front("com.android.settings", "com.android.settings.Settings"))
    }

    @Test fun everythingElseCountsAsAGame() = assertEquals(Front.GAME, front("org.ppsspp.ppsspp", "org.ppsspp.ppsspp.PpssppActivity"))

    @Test fun anotherHomeScreenIsHomeToo() {
        assertEquals(Front.HOME, front("com.android.launcher3", "com.android.launcher3.Launcher", home = "com.android.launcher3"))
        assertEquals(Front.GAME, front("com.nxredux.mobile", "com.nxredux.mobile.MainActivity", home = "com.android.launcher3"))
    }
}
