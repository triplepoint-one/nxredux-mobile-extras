package com.nxextras.music.nx

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadHandler
import com.nxextras.ui.NxColors
import com.nxextras.ui.NxFonts
import com.nxextras.ui.NxGlyph
import com.nxextras.ui.NxHintBar
import com.nxextras.ui.NxInset
import com.nxextras.ui.NxListPitch
import com.nxextras.ui.Text
import com.nxextras.ui.listStep
import kotlinx.coroutines.delay

/*
 * The NX Redux music player's shared widgets (workspace/all/common/ui): the MENU context menu (ui_contextmenu.c),
 * the confirm and Yes/No/Cancel modals (ui_confirmdialog.c), toasts (ui_toast.c), empty states (ui_emptystate.c),
 * the Add to Playlist list dialog and the on-screen keyboard (ui_keyboard.c), drawn in NX Extras' NX look.
 * Every modal takes all buttons while it is open.
 */

const val TOAST_MS = 3000L

class NxOverlay {
    class Item(val label: String, val run: () -> Unit)
    class Confirm(val title: String, val subtitle: String?, val hints: List<Pair<String, String>>, val onYes: () -> Unit,
                  val onNo: (() -> Unit)? = null, val onCancel: () -> Unit = {})
    class Keyboard(val prompt: String, val initial: String, val done: (String?) -> Unit)
    class ListDialog(val title: String, val items: List<Pair<String, String?>>, val pick: (Int) -> Unit)

    var menu by mutableStateOf<List<Item>?>(null)
    var confirm by mutableStateOf<Confirm?>(null)
    var keyboard by mutableStateOf<Keyboard?>(null)
    var list by mutableStateOf<ListDialog?>(null)
    var toast by mutableStateOf("")
    var toastAt by mutableLongStateOf(0L)
    /** UI_renderLoadingOverlay: a title and a message while something loads; buttons wait. */
    var loading by mutableStateOf<Pair<String, String>?>(null)

    val open: Boolean get() = menu != null || confirm != null || keyboard != null || list != null || loading != null

    fun toast(s: String) { toast = s; toastAt = System.currentTimeMillis() }
    fun clearToast() { toast = "" }
    fun menu(items: List<Item>) { menu = items }
    /** UI_confirmModal: A confirms, B cancels. */
    fun confirm(title: String, subtitle: String?, onYes: () -> Unit) {
        confirm = Confirm(title, subtitle, listOf("B" to "Cancel", "A" to "Confirm"), onYes)
    }
    /** UI_choiceModal: A yes, X no, B cancel. */
    fun choice(title: String, subtitle: String?, onYes: () -> Unit, onNo: () -> Unit) {
        confirm = Confirm(title, subtitle, listOf("B" to "Cancel", "X" to "No", "A" to "Yes"), onYes, onNo)
    }
    fun keyboard(prompt: String, initial: String = "", done: (String?) -> Unit) { keyboard = Keyboard(prompt, initial, done) }
    fun listDialog(title: String, items: List<Pair<String, String?>>, pick: (Int) -> Unit) { list = ListDialog(title, items, pick) }
}

/** Draws whichever modal is open (and the toast). Compose it last, so its buttons come first. */
@Composable
fun NxOverlays(o: NxOverlay) {
    NxToast(o)
    o.menu?.let { ContextMenu(it) { o.menu = null } }
    o.list?.let { ListDialogView(it) { o.list = null } }
    o.confirm?.let { ConfirmView(it) { o.confirm = null } }
    o.keyboard?.let { KeyboardView(it) { o.keyboard = null } }
    o.loading?.let { LoadingView(it) }
}

@Composable
private fun LoadingView(l: Pair<String, String>) {
    PadHandler(LocalPad.current) { true }
    Column(Modifier.fillMaxSize().background(Color.Black), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(l.first, color = Color.White, fontFamily = NxFonts.misans, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))
        Text(l.second, color = NxColors.hint, fontFamily = NxFonts.misans, fontSize = 15.sp)
    }
}

/**
 * NX Redux's dark screen (module_common.c): Select shows "Press SELECT + A to wake screen" for 4 s, then the
 * screen goes dark (backlight at its lowest); A still plays/pauses in the dark; Select + A wakes it. Playing pages
 * also go dark by themselves after Settings > Auto Screen Off without a button press.
 */
class DarkScreen {
    var off by mutableStateOf(false)
    var hintAt by mutableLongStateOf(0L)
    var lastInput = android.os.SystemClock.uptimeMillis()
    private var selectHeld = false
    private var aHeld = false
    val dark: Boolean get() = off || hintAt > 0

    fun start() { hintAt = android.os.SystemClock.uptimeMillis() }
    fun input() { lastInput = android.os.SystemClock.uptimeMillis() }

    /** Sees every button: which are held, and the idle timer. */
    fun observe(e: com.nxextras.core.PadEvent) {
        if (e.pad == Pad.SELECT) selectHeld = e.down
        if (e.pad == Pad.A) aHeld = e.down
        if (e.down && !dark) input()
    }

    /** Takes every button while dark; [toggle] is A's play/pause. */
    fun handleDark(e: com.nxextras.core.PadEvent, toggle: () -> Unit) {
        if (!e.down || e.repeat) return
        if ((e.pad == Pad.A && selectHeld) || (e.pad == Pad.SELECT && aHeld)) { off = false; hintAt = 0; input() }
        else if (e.pad == Pad.A) toggle()
    }
}

/** The dark screen itself, and the timers: compose it last on a page. [auto] is the Auto Screen Off timeout (0 = off). */
@Composable
fun DarkScreenView(d: DarkScreen, autoSec: Int, playing: Boolean, toggle: () -> Unit) {
    val router = LocalPad.current
    androidx.compose.runtime.DisposableEffect(router, d) {
        val o: (com.nxextras.core.PadEvent) -> Unit = { d.observe(it) }
        router.observers.add(o)
        onDispose { router.observers.remove(o) }
    }
    if (d.dark) PadHandler(router) { e -> d.handleDark(e, toggle); true }
    LaunchedEffect(d, autoSec, playing) {
        while (true) {
            val now = android.os.SystemClock.uptimeMillis()
            if (d.hintAt > 0 && now - d.hintAt >= 4000) { d.hintAt = 0; d.off = true }
            if (!d.dark && playing && autoSec > 0 && now - d.lastInput >= autoSec * 1000L) d.start()
            delay(250)
        }
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(d.off) {
        (ctx as? android.app.Activity)?.window?.let { w ->
            val lp = w.attributes
            lp.screenBrightness = if (d.off) android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF else android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            w.attributes = lp
        }
    }
    if (d.off) Box(Modifier.fillMaxSize().background(Color.Black))
    else if (d.hintAt > 0) Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Text("Press SELECT + A to wake screen", color = Color.White, fontFamily = NxFonts.misans, fontSize = 17.sp)
    }
}

@Composable
private fun NxToast(o: NxOverlay) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(o.toastAt) { now = System.currentTimeMillis(); delay(TOAST_MS + 50); now = System.currentTimeMillis() }
    if (o.toast.isEmpty() || now - o.toastAt >= TOAST_MS) return
    Box(Modifier.fillMaxSize().padding(bottom = 64.dp), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.border(2.dp, Color(0xFFC8C8C8)).background(Color(0xFF282828)).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(o.toast, color = Color.White, fontFamily = NxFonts.misans, fontSize = 17.sp, maxLines = 1)
        }
    }
}

/** ui_contextmenu.c: a dimmed backdrop, a dark rounded panel three quarters wide, the accent pill on the row. */
@Composable
private fun ContextMenu(items: List<NxOverlay.Item>, close: () -> Unit) {
    var sel by remember(items) { mutableIntStateOf(0) }
    var armed by remember(items) { mutableStateOf(false) }
    PadHandler(LocalPad.current) { e ->
        // MENU closes on its release, as in NX Redux; the release of the press that opened the menu doesn't count.
        if (e.pad == Pad.MENU) { if (e.down) armed = true else if (armed) close(); return@PadHandler true }
        if (!e.down) return@PadHandler true
        when (e.pad) {
            Pad.UP -> sel = listStep(sel, items.size, -1)
            Pad.DOWN -> sel = listStep(sel, items.size, 1)
            Pad.B -> if (!e.repeat) close()
            Pad.A -> if (!e.repeat) { close(); items[sel].run() }
            else -> {}
        }
        true
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 178 / 255f)), contentAlignment = Alignment.Center) {
        val itemH = 40.dp
        Column(Modifier.width(maxWidth * 0.75f).background(Color(0xFF1E1E1E), RoundedCornerShape(8.dp)).padding(12.dp)) {
            items.forEachIndexed { i, it ->
                val on = i == sel
                Box(Modifier.fillMaxWidth().height(itemH)
                    .let { m -> if (on) m.background(NxColors.accent, RoundedCornerShape(itemH / 3)) else m }
                    .padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                    Text(it.label, color = if (on) NxColors.onAccent else NxColors.ink, fontFamily = NxFonts.misans, fontSize = 15.sp, maxLines = 1)
                }
            }
        }
    }
}

/** ui_confirmdialog.c: black screen, a large title, the wrapped subtitle, the button row centred under them. */
@Composable
private fun ConfirmView(c: NxOverlay.Confirm, close: () -> Unit) {
    PadHandler(LocalPad.current) { e ->
        if (!e.down || e.repeat) return@PadHandler true
        when (e.pad) {
            Pad.A -> { close(); c.onYes() }
            Pad.X -> if (c.onNo != null) { close(); c.onNo.invoke() }
            Pad.B -> { close(); c.onCancel() }
            else -> {}
        }
        true
    }
    Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 50.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(c.title, color = Color.White, fontFamily = NxFonts.misans, fontSize = 26.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!c.subtitle.isNullOrEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(c.subtitle, color = Color.White, fontFamily = NxFonts.misans, fontSize = 15.sp, maxLines = 4, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(14.dp))
        CenteredButtons(c.hints)
    }
}

@Composable
fun CenteredButtons(hints: List<Pair<String, String>>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        hints.forEachIndexed { i, (k, w) ->
            if (i > 0) Spacer(Modifier.width(16.dp))
            NxGlyph(k); Spacer(Modifier.width(6.dp))
            Text(w.uppercase(), color = NxColors.hint, fontFamily = NxFonts.misans, fontSize = 10.8.sp)
        }
    }
}

/** UI_renderEmptyStateButtons: the message, its grey subtitle and the button row, centred. */
@Composable
fun EmptyState(title: String, subtitle: String?, hints: List<Pair<String, String>>) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Color.White, fontFamily = NxFonts.misans, fontSize = 18.sp)
        if (subtitle != null) { Spacer(Modifier.height(10.dp)); Text(subtitle, color = NxColors.hint, fontFamily = NxFonts.misans, fontSize = 14.sp) }
        if (hints.isNotEmpty()) { Spacer(Modifier.height(12.dp)); CenteredButtons(hints) }
    }
}

@Composable
fun CenterMessage(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontFamily = NxFonts.misans, fontSize = 18.sp)
    }
}

/** The list dialog Add to Playlist opens: a titled panel over the page. */
@Composable
private fun ListDialogView(d: NxOverlay.ListDialog, close: () -> Unit) {
    var sel by remember(d) { mutableIntStateOf(0) }
    PadHandler(LocalPad.current) { e ->
        if (!e.down) return@PadHandler true
        when (e.pad) {
            Pad.UP -> sel = listStep(sel, d.items.size, -1)
            Pad.DOWN -> sel = listStep(sel, d.items.size, 1)
            Pad.B -> if (!e.repeat) close()
            Pad.A -> if (!e.repeat) { close(); d.pick(sel) }
            else -> {}
        }
        true
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 178 / 255f)), contentAlignment = Alignment.Center) {
        val itemH = 40.dp
        val visible = 7
        val first = (sel - visible + 1).coerceAtLeast(0).coerceAtMost(maxOf(0, d.items.size - visible))
        Column(Modifier.width(maxWidth * 0.75f).background(Color(0xFF1E1E1E), RoundedCornerShape(8.dp)).padding(12.dp)) {
            Text(d.title, color = NxColors.hint, fontFamily = NxFonts.misans, fontSize = 14.sp, modifier = Modifier.padding(start = 14.dp, bottom = 6.dp))
            for (i in first until minOf(d.items.size, first + visible)) {
                val (label, detail) = d.items[i]
                val on = i == sel
                Row(Modifier.fillMaxWidth().height(itemH)
                    .let { m -> if (on) m.background(NxColors.accent, RoundedCornerShape(itemH / 3)) else m }
                    .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = if (on) NxColors.onAccent else NxColors.ink, fontFamily = NxFonts.misans, fontSize = 15.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (detail != null) Text(detail, color = if (on) NxColors.onAccent.copy(alpha = .55f) else NxColors.hint,
                        fontFamily = NxFonts.misans, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            NxHintBar(listOf("B" to "Back", "A" to "Select"))
        }
    }
}

/* ---------------------------------------------------------------- the on-screen keyboard (ui_keyboard.c) */

private val KB_LOWER = listOf(
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
    listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
    listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", ";"),
    listOf("z", "x", "c", "v", "b", "n", "m", ",", ".", "/"),
    listOf("`", "'", "-", "=", "[", "]", "\\"),
    listOf("Space", "Confirm"))
private val KB_UPPER = listOf(
    listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")"),
    listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
    listOf("A", "S", "D", "F", "G", "H", "J", "K", "L", ":"),
    listOf("Z", "X", "C", "V", "B", "N", "M", "<", ">", "?"),
    listOf("~", "\"", "_", "+", "{", "}", "|"),
    listOf("Space", "Confirm"))
private const val KB_MAX = 128
private const val KB_INPUT = -1

@Composable
private fun KeyboardView(k: NxOverlay.Keyboard, close: () -> Unit) {
    var text by remember(k) { mutableStateOf(k.initial.take(KB_MAX)) }
    var caret by remember(k) { mutableIntStateOf(text.length) }
    var row by remember(k) { mutableIntStateOf(0) }
    var col by remember(k) { mutableIntStateOf(0) }
    var shift by remember(k) { mutableStateOf(false) }
    val layout = if (shift) KB_UPPER else KB_LOWER
    fun clampCol() { if (row != KB_INPUT) col = col.coerceAtMost(layout[row].size - 1) }
    fun insert(s: String) { if (text.length < KB_MAX) { text = text.substring(0, caret) + s + text.substring(caret); caret += s.length } }
    PadHandler(LocalPad.current) { e ->
        if (!e.down) return@PadHandler true
        when (e.pad) {
            Pad.B -> if (!e.repeat) { close(); k.done(null) }
            Pad.UP -> { row = if (row == KB_INPUT) layout.size - 1 else row - 1; clampCol() }
            Pad.DOWN -> { row = if (row == layout.size - 1) KB_INPUT else row + 1; clampCol() }
            Pad.LEFT -> if (row == KB_INPUT) caret = (caret - 1).coerceAtLeast(0) else { val n = layout[row].size; col = (col + n - 1) % n }
            Pad.RIGHT -> if (row == KB_INPUT) caret = (caret + 1).coerceAtMost(text.length) else { val n = layout[row].size; col = (col + 1) % n }
            Pad.L1 -> caret = (caret - 1).coerceAtLeast(0)
            Pad.R1 -> caret = (caret + 1).coerceAtMost(text.length)
            Pad.X -> if (!e.repeat) shift = !shift
            Pad.Y -> if (caret > 0) { text = text.removeRange(caret - 1, caret); caret-- }
            Pad.A -> when {
                row == KB_INPUT -> if (!e.repeat) { close(); k.done(text) }
                layout[row][col] == "Space" -> insert(" ")
                layout[row][col] == "Confirm" -> if (!e.repeat) { close(); k.done(text) }
                else -> insert(layout[row][col])
            }
            else -> {}
        }
        true
    }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val cellW = minOf((maxWidth - 28.dp) / 10, 80.dp)
            val cellH = minOf((maxHeight - 120.dp) / 6, 54.dp)
            val kbW = cellW * 10
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(k.prompt, color = NxColors.hint, fontFamily = NxFonts.misans, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                val focused = row == KB_INPUT
                Box(Modifier.width(kbW).height(44.dp)
                    .let { if (focused) it.background(NxColors.accent, RoundedCornerShape(22.dp)) else it }, contentAlignment = Alignment.Center) {
                    val ink = if (focused) NxColors.onAccent else Color.White
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(text.substring(0, caret), color = ink, fontFamily = NxFonts.misans, fontSize = 26.sp, maxLines = 1)
                        Box(Modifier.width(2.dp).height(26.dp).background(ink))
                        Text(text.substring(caret), color = ink, fontFamily = NxFonts.misans, fontSize = 26.sp, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(16.dp))
                layout.forEachIndexed { r, keys ->
                    Row(Modifier.height(cellH), verticalAlignment = Alignment.CenterVertically) {
                        if (r == layout.size - 1) {
                            keys.forEachIndexed { c, key ->
                                val on = r == row && c == col
                                Box(Modifier.width(kbW / 2), contentAlignment = Alignment.Center) {
                                    Box(Modifier.let { if (on) it.background(NxColors.accent, RoundedCornerShape(50)) else it }.padding(horizontal = 16.dp, vertical = 3.dp)) {
                                        Text(key, color = if (on) NxColors.onAccent else Color.White, fontFamily = NxFonts.misans, fontSize = 24.sp)
                                    }
                                }
                            }
                        } else keys.forEachIndexed { c, key ->
                            val on = r == row && c == col
                            Box(Modifier.width(cellW), contentAlignment = Alignment.Center) {
                                Box(Modifier.size(minOf(cellH - 2.dp, 44.dp)).let { if (on) it.background(NxColors.accent, CircleShape) else it },
                                    contentAlignment = Alignment.Center) {
                                    Text(key, color = if (on) NxColors.onAccent else Color.White, fontFamily = NxFonts.misans, fontSize = 24.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        NxHintBar(listOf("Y" to "Delete", "X" to "Shift", "B" to "Exit", "A" to "Select"))
    }
}

/* ---------------------------------------------------------------- rich rows (podcasts) */

class RichRow(val title: String, val subtitle: String?, val art: ImageBitmap? = null, val badge: String? = null,
              val progress: Int = -1, val icons: List<String> = emptyList(), val header: String? = null,
              val badgeAfter: Boolean = false, val gap: Boolean = false, val subtitleColor: Color? = null)

/**
 * UI_renderListItemPillRich: two-line rows at 1.5x the list pitch, an optional square thumbnail, the title in the
 * list font and a grey subtitle; a theme-coloured badge ("New") and a download bar can sit on the subtitle line.
 * Section headers ("Continue Listening", "Subscriptions") go above their first row.
 */
@Composable
fun RichList(rows: List<RichRow>, selected: Int, modifier: Modifier = Modifier, top: (@Composable () -> Unit)? = null) {
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val rowH: Dp = NxListPitch * 1.5f
        val headerH = 22.dp
        // content y of each row (headers add space before the first row of a section)
        val ys = ArrayList<Dp>(rows.size)
        var y = 0.dp
        val topH = if (top != null) maxHeight - rowH else 0.dp
        y += topH
        rows.forEachIndexed { i, r ->
            if (i > 0 && (r.header != null || r.gap)) y += 18.dp
            if (r.header != null) y += headerH
            ys += y; y += rowH
        }
        val total = y
        val scroll = remember { floatArrayOf(0f) }
        if (rows.isNotEmpty() && selected in rows.indices) {
            val sy = ys[selected].value; val sb = sy + rowH.value
            if (selected == 0) scroll[0] = 0f
            if (sb - scroll[0] > maxHeight.value) scroll[0] = sb - maxHeight.value
            if (sy - (rows[selected].header?.let { headerH.value } ?: 0f) < scroll[0]) scroll[0] = sy - (rows[selected].header?.let { headerH.value } ?: 0f)
        }
        scroll[0] = scroll[0].coerceIn(0f, maxOf(0f, total.value - maxHeight.value))
        val off = scroll[0].dp
        if (top != null) Box(Modifier.offset(y = -off).height(topH).fillMaxWidth()) { top() }
        rows.forEachIndexed { i, r ->
            val ry = ys[i] - off
            if (ry + rowH < 0.dp || ry > maxHeight) return@forEachIndexed
            if (r.header != null) Text(r.header, color = NxColors.hint, fontFamily = NxFonts.misans, fontSize = 12.sp,
                modifier = Modifier.offset(x = NxInset, y = ry - headerH + 2.dp))
            val on = i == selected
            Row(Modifier.offset(y = ry).padding(start = 4.dp, end = 12.dp).height(rowH).fillMaxWidth()
                .let { if (on) it.background(NxColors.accent, RoundedCornerShape(rowH / 3)) else it }
                .padding(horizontal = NxInset - 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (r.art != null) {
                    Image(r.art, null, Modifier.size(rowH - 10.dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(r.title, color = if (on) NxColors.onAccent else NxColors.ink, fontFamily = NxFonts.misans, fontSize = 17.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (r.badge != null && !r.badgeAfter) {
                            Box(Modifier.background(NxColors.nxTeal).padding(horizontal = 4.dp)) {
                                Text(r.badge, color = Color.White, fontFamily = NxFonts.misans, fontSize = 10.sp)
                            }
                            Spacer(Modifier.width(5.dp))
                        }
                        if (r.progress >= 0) {
                            Box(Modifier.width(50.dp).height(4.dp).background(Color(0xFF3C3C3C))) {
                                Box(Modifier.width(50.dp * (r.progress / 100f)).height(4.dp).background(NxColors.nxTeal))
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        if (r.subtitle != null) Text(r.subtitle, color = r.subtitleColor ?: if (on) NxColors.onAccent.copy(alpha = .6f) else NxColors.hint,
                            fontFamily = NxFonts.misans, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (r.badge != null && r.badgeAfter) {
                            Spacer(Modifier.width(5.dp))
                            Box(Modifier.background(NxColors.nxTeal).padding(horizontal = 4.dp)) {
                                Text(r.badge, color = Color.White, fontFamily = NxFonts.misans, fontSize = 10.sp)
                            }
                        }
                    }
                }
                r.icons.forEach { ic ->
                    Spacer(Modifier.width(4.dp))
                    Text(ic, color = if (on) NxColors.onAccent else NxColors.hint, fontSize = 14.sp)
                }
            }
        }
    }
}
