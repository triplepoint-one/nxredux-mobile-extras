package com.nxextras.racing

/** RaceSlate's screen state and button handling (rs_app.c), unchanged apart from MENU leaving through the caller. */
enum class Route { NEXT, CALENDAR, STANDINGS }
enum class Overlay { NONE, ABOUT, DETAIL, DISCLAIMER }
enum class StandingsMode { DRIVERS, CONSTRUCTORS }
enum class DetailMode { HISTORY, RACE, QUALIFYING, SPRINT }
enum class Setting { HAPTICS, TEXT_SIZE, CLEAR_CACHE, LICENSES }
enum class Action { UP, DOWN, LEFT, RIGHT, A, B, X, Y, L1, R1, L2, R2, SELECT, START, MENU }

class RacingApp {
    var route = Route.NEXT; private set
    var overlay = Overlay.NONE
    var standingsMode = StandingsMode.DRIVERS; private set
    private val cursors = IntArray(3)
    var detailMode = DetailMode.HISTORY; private set
    var detailCursor = 0
    var trackTime = false; private set
    var settingsCursor = 0; private set
    var refreshRequested = false
    var favoriteRequested = false
    var acknowledgementRequested = false
    var settingsActionRequested = false
    var seasonDelta = 0
    var exitRequested = false

    var cursor: Int
        get() = cursors[route.ordinal]
        set(v) { cursors[route.ordinal] = maxOf(0, v) }
    fun setCursor(r: Route, v: Int) { cursors[r.ordinal] = maxOf(0, v) }

    fun dispatch(a: Action) {
        if (a == Action.MENU) { exitRequested = true; return }
        if (overlay != Overlay.NONE) {
            if (overlay == Overlay.DISCLAIMER) { if (a == Action.A) { acknowledgementRequested = true; overlay = Overlay.NONE }; return }
            when {
                a == Action.B || a == Action.START -> overlay = Overlay.NONE
                overlay == Overlay.ABOUT && a == Action.UP && settingsCursor > 0 -> settingsCursor--
                overlay == Overlay.ABOUT && a == Action.DOWN && settingsCursor < Setting.entries.size - 1 -> settingsCursor++
                overlay == Overlay.ABOUT && a == Action.A -> settingsActionRequested = true
                overlay == Overlay.DETAIL && a == Action.X -> {
                    detailMode = if (route == Route.STANDINGS) (if (detailMode == DetailMode.HISTORY) DetailMode.RACE else DetailMode.HISTORY)
                        else DetailMode.entries[(detailMode.ordinal + 1) % 4]
                    detailCursor = 0
                }
                overlay == Overlay.DETAIL && a == Action.DOWN -> detailCursor++
                overlay == Overlay.DETAIL && a == Action.UP && detailCursor > 0 -> detailCursor--
                overlay == Overlay.DETAIL && a == Action.SELECT && route == Route.STANDINGS -> favoriteRequested = true
            }
            return
        }
        when (a) {
            Action.L1 -> route = Route.entries[(route.ordinal + 2) % 3]
            Action.R1 -> route = Route.entries[(route.ordinal + 1) % 3]
            Action.UP -> if (cursor > 0) cursor--
            Action.DOWN -> cursor++
            Action.X -> if (route == Route.NEXT) trackTime = !trackTime
                else if (route == Route.STANDINGS) standingsMode = if (standingsMode == StandingsMode.DRIVERS) StandingsMode.CONSTRUCTORS else StandingsMode.DRIVERS
            Action.Y -> refreshRequested = true
            Action.A -> if (route != Route.NEXT) { overlay = Overlay.DETAIL; detailMode = DetailMode.HISTORY; detailCursor = 0 }
            Action.L2 -> if (route == Route.CALENDAR || route == Route.STANDINGS) seasonDelta = -1
            Action.R2 -> if (route == Route.CALENDAR || route == Route.STANDINGS) seasonDelta = 1
            Action.START -> overlay = Overlay.ABOUT
            else -> {}
        }
    }
}
