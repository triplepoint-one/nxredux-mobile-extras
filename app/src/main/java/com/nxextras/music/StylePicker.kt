package com.nxextras.music

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nxextras.core.LocalPad
import com.nxextras.core.Pad
import com.nxextras.core.PadEvent
import com.nxextras.core.PadHandler
import com.nxextras.ui.NxColors
import com.nxextras.ui.SetHints
import com.nxextras.ui.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One of the player's looks. [from]: whose it is. Its picture is assets/styles/[id].webp. */
class PlayerStyle(val id: String, val name: String, val from: String, val about: String)

/**
 * Looking through the player styles. Left and right only bring another one to the front: the style changes when A
 * takes it ([take]) and never before. B leaves everything as it was. Every button stays here, so that the style
 * underneath, which is still there, doesn't play along.
 */
class StylePicker(private val styles: List<String>, private val inUse: String, private val take: (String) -> Unit, private val close: () -> Unit) {
    var at by mutableIntStateOf(styles.indexOf(inUse).coerceAtLeast(0)); private set

    private fun step(d: Int, held: Boolean) {
        val to = at + d
        at = if (held) to.coerceIn(0, styles.lastIndex) else (to + styles.size) % styles.size
    }

    fun onPad(e: PadEvent): Boolean {
        if (!e.down) return true
        when (e.pad) {
            Pad.LEFT, Pad.UP, Pad.L1 -> step(-1, e.repeat)
            Pad.RIGHT, Pad.DOWN, Pad.R1 -> step(1, e.repeat)
            Pad.A -> if (!e.repeat) { if (styles[at] != inUse) take(styles[at]); close() }
            Pad.B, Pad.MENU -> if (!e.repeat) close()
            else -> {}
        }
        return true
    }
}

private val EDGE = 23.dp
private val FRAME = Color(0xFF333335)

/** The page: the style in front large with a few words, all of them in a row underneath. */
@Composable
fun StylePage(styles: List<PlayerStyle>, inUse: String, take: (String) -> Unit, close: () -> Unit) {
    val ctx = LocalContext.current
    val picker = remember { StylePicker(styles.map { it.id }, inUse, take, close) }
    val pictures = remember { mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(Unit) {
        for (s in styles) withContext(Dispatchers.IO) {
            try { ctx.assets.open("styles/${s.id}.webp").use { BitmapFactory.decodeStream(it)?.asImageBitmap() } } catch (e: Exception) { null }
        }?.let { pictures[s.id] = it }
    }
    PadHandler(LocalPad.current, picker::onPad)
    val s = styles[picker.at]
    val used = s.id == inUse
    Column(Modifier.fillMaxSize().background(NxColors.bg)) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(start = EDGE, end = EDGE, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Music / ", color = NxColors.hint.copy(alpha = .7f), fontSize = 15.sp)
            Text("Player style", color = NxColors.ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text("${picker.at + 1} of ${styles.size}", color = NxColors.hint, fontSize = 13.sp)
        }
        Row(Modifier.weight(1f).fillMaxWidth().padding(start = EDGE, end = EDGE, top = 4.dp)) {
            Picture(pictures[s.id], 252.dp, 10.dp)
            Column(Modifier.weight(1f).padding(start = 20.dp, top = 10.dp)) {
                Text(s.name, color = NxColors.ink, fontSize = 27.sp)
                Text(s.from, color = NxColors.hint, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Text(s.about, color = NxColors.ink, fontSize = 14.5.sp, maxLines = 5)
                Spacer(Modifier.height(12.dp))
                Box(Modifier.height(24.dp).let { if (used) it.background(NxColors.nxTeal, CircleShape).padding(horizontal = 11.dp) else it }, contentAlignment = Alignment.Center) {
                    if (used) Text("In use", color = Color.White, fontSize = 12.sp)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = EDGE - 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            styles.forEachIndexed { i, st ->
                val on = i == picker.at
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.border(2.5.dp, if (on) NxColors.accent else Color.Transparent, RoundedCornerShape(11.dp)).padding(5.dp)) {
                        Picture(pictures[st.id], 114.dp, 7.dp, dim = !on)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (st.id == inUse) { Box(Modifier.size(7.dp).background(NxColors.teal, CircleShape)); Spacer(Modifier.width(6.dp)) }
                        Text(st.name, color = if (on) NxColors.ink else NxColors.hint, fontSize = 13.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        SetHints(listOf("A" to if (used) "Keep it" else "Use this one", "B" to "Back", "←→" to "Look through"))
    }
}

@Composable
private fun Picture(img: ImageBitmap?, w: Dp, round: Dp, dim: Boolean = false) {
    val shape = RoundedCornerShape(round)
    Box(Modifier.size(w, w * .75f).clip(shape).background(Color(0xFF111112)).border(1.dp, FRAME, shape)) {
        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = if (dim) .55f else 1f, filterQuality = FilterQuality.Medium)
    }
}
