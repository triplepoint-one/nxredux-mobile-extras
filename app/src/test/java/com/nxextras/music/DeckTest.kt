package com.nxextras.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The queue, stations and the sleep timer together (internal/player/player.go, station.go, sleep.go). */
class DeckTest {
    /** A player that remembers what it was told. A song is "Album/Title", a station "~Name". */
    internal class Fake : Reel<String> {
        val items = ArrayList<String>()
        var own: IntArray? = null
        val late = HashSet<String>()
        override var version = 0
        override val count get() = items.size
        override var at = 0
        override var ms = 0L
        override var length = 200_000L
        override var on = false
        override var ended = false
        override var flows = false
        override var down = false
        override val shuffled get() = own != null
        override val order get() = own ?: IntArray(count) { it }
        override var repeat = Repeat.OFF
        var volume = 1f; var held = false; var opened = 0; var closed = 0
        override fun id(i: Int) = if (live(i)) 0 else 100L + items[i].hashCode() % 50
        override fun album(i: Int) = AlbumKey("Odalys", items[i].substringBefore('/', ""))
        override fun live(i: Int) = items[i].startsWith("~")
        override fun name(i: Int) = items[i].substringAfter('/').removePrefix("~")
        override fun put(items: List<String>, start: Int, ms: Long) { version++; this.items.clear(); this.items += items; late.clear(); own = own?.let { IntArray(0) }; at = start; this.ms = ms; ended = false; opened++ }
        override fun added(i: Int) = items[i] in late
        override fun add(place: Int, items: List<String>) { version++; if (place <= at && count > 0) at += items.size; this.items.addAll(place, items); late += items }
        override fun remove(i: Int) { version++; items.removeAt(i); own = own?.filter { it != i }?.map { if (it > i) it - 1 else it }?.toIntArray(); if (i < at) at-- }
        override fun move(from: Int, to: Int) { version++; items.add(to, items.removeAt(from)) }
        override fun order(o: IntArray?) { version++; own = o }
        override fun go(i: Int, ms: Long, load: Boolean) { at = i; this.ms = ms; ended = false; down = false; flows = false; if (load) opened++ else closed++ }
        override fun play() { on = true }
        override fun pause() { on = false; flows = false }
        override fun close() { on = false; flows = false; closed++ }
        override fun volume(v: Float) { volume = v }
        override fun holdAtEnd(on: Boolean) { held = on }
    }

    private val reel = Fake()
    private var now = 1_000_000L
    private var online = true
    private val said = ArrayList<String>()
    private val deck = Deck(reel, { now }, { online }, { said += it })
    private val five = listOf("Rust/1", "Rust/2", "Rust/3", "Ember/1", "Ember/2")
    private val stations = listOf("~Nada", "~Fip", "~Kexp")

    private fun on() = reel.items.getOrNull(reel.at)
    private fun playOrder() = reel.order.map { reel.items[it] }
    private fun pass(ms: Long, flows: Boolean? = null) {
        val end = now + ms
        while (now < end) {
            if (flows != null) reel.flows = flows && reel.on
            now += deck.tick().coerceIn(1, end - now)
        }
        if (flows != null) reel.flows = flows && reel.on
        deck.tick()
    }

    @Test fun `it plays from the chosen song, or from the middle of one`() {
        deck.play(five, 1)
        assertEquals("Rust/2", on()); assertTrue(reel.on); assertEquals(1, deck.pos)
        deck.play(five, 9, 61_000)
        assertEquals("a place past the end is the last", "Ember/2", on()); assertEquals(61_000L, reel.ms)
    }

    @Test fun `with shuffle on the chosen song comes first and the rest is mixed`() {
        deck.shuffle(true)
        deck.play(five, 3)
        assertEquals("Ember/1", on()); assertEquals(0, deck.pos)
        assertEquals(five.sorted(), playOrder().sorted())
    }

    @Test fun `shuffle goes on and off without leaving the song`() {
        deck.play(five, 2); reel.ms = 5000
        val opened = reel.opened
        deck.shuffle(true)
        assertEquals(0, deck.pos); assertEquals("Rust/3", on())
        deck.shuffle(false)
        assertEquals(five, playOrder()); assertEquals(2, deck.pos); assertEquals(5000L, reel.ms)
        assertEquals("nothing was opened again", opened, reel.opened)
    }

    @Test fun `next stops at the last song unless everything repeats`() {
        deck.play(five, 3)
        deck.next(); assertEquals("Ember/2", on())
        reel.ms = 9000
        deck.next(); assertEquals("Ember/2", on()); assertEquals("it isn't started again", 9000L, reel.ms)
        deck.cycleRepeat(); assertEquals(Repeat.ALL, reel.repeat)
        deck.next(); assertEquals("Rust/1", on())
        deck.cycleRepeat(); deck.cycleRepeat(); assertEquals(Repeat.OFF, reel.repeat)
    }

    @Test fun `previous starts the song again after three seconds, or goes back`() {
        deck.play(five, 2)
        reel.ms = 3001; deck.prev(); assertEquals("Rust/3", on()); assertEquals(0L, reel.ms)
        reel.ms = 3000; deck.prev(); assertEquals("Rust/2", on())
        deck.playIndex(0); reel.ms = 1000; deck.prev(); assertEquals("nothing before the first", "Rust/1", on()); assertEquals(0L, reel.ms)
        deck.playIndex(4); reel.ms = 200_000; reel.ended = true
        deck.prev(); assertEquals("played out it goes back at once", "Ember/1", on())
    }

    @Test fun `skipping plays, even when it was paused`() {
        deck.play(five, 0); deck.toggle(); assertFalse(reel.on)
        deck.next(); assertTrue(reel.on)
        deck.toggle(); deck.prev(); assertTrue(reel.on)
        deck.toggle(); deck.playIndex(4); assertTrue(reel.on)
        deck.playIndex(5); deck.playIndex(-1); assertEquals("Ember/2", on())
    }

    @Test fun `play and pause, and once more from the start when the queue has played`() {
        deck.toggle(); assertFalse("nothing to play", reel.on)
        deck.play(five, 4); reel.ms = 7000
        deck.toggle(); assertFalse(reel.on)
        deck.toggle(); assertTrue(reel.on); assertEquals(7000L, reel.ms)
        reel.ms = 200_000; reel.ended = true
        assertFalse(deck.playing)
        deck.toggle(); assertEquals("Ember/2", on()); assertEquals(0L, reel.ms); assertTrue(reel.on); assertFalse(reel.ended)
    }

    @Test fun `added songs play right after this one, in the order they were added`() {
        deck.play(five, 1)
        deck.enqueue(listOf("Ash/1")); assertEquals("Rust/2", on()); assertEquals(listOf("Rust/1", "Rust/2", "Ash/1", "Rust/3", "Ember/1", "Ember/2"), playOrder())
        deck.enqueue(listOf("Fog/1", "Fog/2")); assertEquals(listOf("Rust/2", "Ash/1", "Fog/1", "Fog/2", "Rust/3"), playOrder().slice(1..5))
        deck.next(); assertEquals("Ash/1", on())
        deck.enqueue(listOf("Elm/1")); assertEquals("behind those still waiting", listOf("Ash/1", "Fog/1", "Fog/2", "Elm/1", "Rust/3"), playOrder().slice(2..6))
        repeat(4) { deck.next() }; assertEquals("then the album goes on", "Rust/3", on())
        deck.enqueue(listOf("Oak/1")); assertEquals(listOf("Rust/3", "Oak/1", "Ember/1"), playOrder().slice(6..8))
        deck.enqueue(emptyList()); assertEquals(10, reel.count)
    }

    @Test fun `songs added to an empty queue wait there in their order`() {
        deck.enqueue(five.take(2)); deck.enqueue(five.slice(3..3)); assertEquals(listOf("Rust/1", "Rust/2", "Ember/1"), playOrder()); assertFalse(reel.on)
        deck.toggle(); assertEquals("Rust/1", on()); assertTrue(reel.on)
        deck.shuffle(true); reel.items.clear(); reel.own = IntArray(0); reel.at = 0
        deck.enqueue(five.take(3)); assertEquals("mixed or not", five.take(3), playOrder())
    }

    @Test fun `added songs come next among mixed ones too, and stay there when the mixing ends`() {
        deck.play(five, 1); reel.order(intArrayOf(3, 4, 1, 0, 2))
        deck.enqueue(listOf("Ash/1")); deck.enqueue(listOf("Fog/1"))
        assertEquals(listOf("Ember/1", "Ember/2", "Rust/2", "Ash/1", "Fog/1", "Rust/1", "Rust/3"), playOrder()); assertEquals("Rust/2", on())
        deck.shuffle(false); assertEquals(listOf("Rust/1", "Rust/2", "Ash/1", "Fog/1", "Rust/3", "Ember/1", "Ember/2"), playOrder())
    }

    @Test fun `what was carried away or taken out doesn't hold a place for the next one`() {
        deck.play(five, 0); deck.enqueue(listOf("Ash/1", "Fog/1"))
        deck.move(2, 5); deck.enqueue(listOf("Elm/1")); assertEquals(listOf("Rust/1", "Ash/1", "Elm/1", "Rust/2"), playOrder().take(4))
        deck.remove(1); deck.remove(1); deck.enqueue(listOf("Oak/1")); assertEquals(listOf("Rust/1", "Oak/1", "Rust/2"), playOrder().take(3))
    }

    @Test fun `when the queue has played, play starts the first song added since`() {
        deck.play(five.take(2), 1); reel.ended = true
        deck.enqueue(five.drop(2))
        assertEquals("Rust/3", on()); assertFalse("it waits for the button", reel.on)
        deck.toggle(); assertEquals("Rust/3", on()); assertTrue(reel.on)
        deck.shuffle(true); reel.order(intArrayOf(4, 0, 3, 1, 2)); reel.at = 2; reel.ended = true
        deck.enqueue(listOf("Ash/1")); assertEquals("mixed too", "Ash/1", on()); assertEquals(5, deck.pos)
    }

    @Test fun `songs are taken out and moved in the order they play`() {
        deck.play(five, 1)
        deck.remove(1); assertEquals("not the one that's on", 5, reel.count)
        deck.remove(0); assertEquals("Rust/2", on()); assertEquals(0, deck.pos)
        deck.move(1, 3); assertEquals(listOf("Rust/2", "Ember/1", "Ember/2", "Rust/3"), playOrder())
        deck.move(2, 0); deck.move(0, 2); deck.move(1, 4); assertEquals(listOf("Rust/2", "Ember/1", "Ember/2", "Rust/3"), playOrder())
        deck.remove(7); deck.remove(-1); assertEquals(4, reel.count)
    }

    @Test fun `mixed songs move without changing the queue underneath`() {
        deck.play(five, 0); reel.order(intArrayOf(0, 3, 1, 4, 2))
        deck.move(1, 4)
        assertEquals(listOf("Rust/1", "Rust/2", "Ember/2", "Rust/3", "Ember/1"), playOrder())
        deck.remove(2); assertEquals(listOf("Rust/1", "Rust/2", "Rust/3", "Ember/1"), playOrder())
        deck.shuffle(false); assertEquals(listOf("Rust/1", "Rust/2", "Rust/3", "Ember/1"), playOrder())
    }

    @Test fun `seeking stays inside the song`() {
        deck.play(five, 0)
        deck.seek(50_000); assertEquals(50_000L, reel.ms)
        deck.seek(-5); assertEquals(0L, reel.ms)
        deck.seek(900_000); assertEquals(200_000L, reel.ms)
        reel.ended = true; deck.seek(1000); assertTrue("a queue that has played stays so", reel.ended)
    }

    @Test fun `what follows depends on repeat`() {
        assertEquals(-1, deck.upcoming())
        deck.play(five, 3); assertEquals(4, deck.upcoming())
        deck.next(); assertEquals(-1, deck.upcoming())
        reel.repeat = Repeat.ALL; assertEquals(0, deck.upcoming())
        reel.repeat = Repeat.ONE; assertEquals(4, deck.upcoming())
    }

    @Test fun `one album in its own order keeps its levels`() {
        assertFalse(deck.oneAlbum)
        deck.play(five.take(3), 0); assertTrue(deck.oneAlbum)
        deck.shuffle(true); assertFalse(deck.oneAlbum)
        deck.shuffle(false); deck.enqueue(five.drop(3)); assertFalse(deck.oneAlbum)
    }

    @Test fun `the sleep timer stops after the song with the next one ready`() {
        deck.play(five, 0); deck.sleep.set(Sleep.SONG); pass(1000)
        assertTrue(reel.held)
        reel.on = false; deck.sleep.songEnded()
        assertEquals("Rust/2", on()); assertFalse(reel.on); assertFalse(reel.held)
    }

    @Test fun `the end of the album is where no song of it follows`() {
        deck.play(five, 1); deck.sleep.set(Sleep.ALBUM); pass(1000)
        assertFalse(reel.held)
        deck.next(); pass(1000); assertTrue(reel.held)
        deck.playIndex(4); pass(1000); assertTrue("nor after the last song", deck.lastOfAlbum)
        reel.repeat = Repeat.ONE; assertTrue(deck.lastOfAlbum)
        reel.repeat = Repeat.ALL; deck.play(five.take(3), 2); assertTrue("starting over counts as the end", deck.lastOfAlbum)
    }

    @Test fun `songs put in between don't end the album`() {
        deck.play(five, 1); deck.enqueue(listOf("Ash/1"))
        assertFalse("the album goes on after it", deck.lastOfAlbum)
        deck.next(); assertEquals("Ash/1", on()); assertFalse("nor does the one put in", deck.lastOfAlbum)
        deck.next(); assertEquals("Rust/3", on()); assertTrue(deck.lastOfAlbum)
        deck.enqueue(listOf("Fog/1")); assertTrue("what waits behind the last one isn't the album", deck.lastOfAlbum)
        deck.next(); assertTrue(deck.lastOfAlbum)
        deck.play(five, 0); deck.enqueue(listOf("Fog/1", "Fog/2")); deck.next(); assertFalse(deck.lastOfAlbum)
        deck.next(); assertTrue("a whole album put in has an end of its own", deck.lastOfAlbum)
        deck.play(five.take(1), 0); reel.items.clear(); assertTrue(deck.lastOfAlbum)
    }

    @Test fun `a button during the fade plays on`() {
        deck.play(five, 0); deck.sleep.set(Sleep.MIN15)
        pass(15 * 60_000L - 5000); assertTrue(reel.volume < 1f)
        deck.toggle(); assertTrue("it doesn't pause", reel.on); assertEquals(1f, reel.volume)
        deck.toggle(); assertFalse("the next press does", reel.on)
    }

    @Test fun `a button during the fade plays on and still does its job`() {
        for (press in listOf<Pair<String, () -> Unit>>("Rust/2" to { deck.next() }, "Ember/2" to { deck.playIndex(4) }, "Rust/1" to { deck.seek(10) })) {
            deck.play(five, 0); deck.sleep.set(Sleep.MIN15)
            pass(15 * 60_000L - 5000); assertTrue(reel.volume < 1f)
            press.second(); assertEquals(press.first, on()); assertEquals(1f, reel.volume)
            pass(20_000); assertTrue(reel.on)
        }
    }

    @Test fun `pause closes a station and play connects again`() {
        deck.play(stations, 1); assertTrue(deck.live); assertTrue(deck.opening)
        assertTrue("a stream that ends doesn't run on into the next station", reel.held)
        pass(2000, flows = true); assertFalse(deck.opening)
        val opened = reel.opened
        deck.toggle(); assertFalse(reel.on); assertEquals(1, reel.closed); assertFalse(deck.opening)
        pass(60_000); assertEquals("it stays closed", opened, reel.opened)
        deck.toggle(); assertTrue(reel.on); assertEquals(opened + 1, reel.opened); assertTrue(deck.opening); assertEquals("~Fip", on())
    }

    @Test fun `a station can't be wound, and previous always goes back`() {
        deck.play(stations, 1); pass(60_000, flows = true); reel.ms = 60_000
        deck.seek(1000); assertEquals(60_000L, reel.ms)
        deck.prev(); assertEquals("~Nada", on())
    }

    @Test fun `skipping through stations connects only to the one it stops on`() {
        deck.play(stations, 0); pass(1000, flows = true)
        val opened = reel.opened
        deck.next(); pass(300); deck.next(); assertEquals("~Kexp", on())
        pass(400); assertEquals(opened, reel.opened)
        assertTrue("it says that it connects", deck.opening)
        pass(200); assertEquals(opened + 1, reel.opened); assertTrue(reel.on)
        pass(1000, flows = true); deck.prev(); deck.toggle(); pass(2000)
        assertEquals("paused before it connected", opened + 1, reel.opened); assertFalse(reel.on)
    }

    @Test fun `a station that can't be reached is said so and stays chosen`() {
        deck.play(stations, 0); reel.down = true; pass(500)
        assertEquals(listOf("Couldn’t play Nada"), said); assertFalse(reel.on); assertFalse(deck.opening); assertEquals("~Nada", on())
        deck.toggle(); assertTrue(reel.on); assertTrue(deck.opening)
    }

    @Test fun `a station that breaks off is connected again, for two minutes`() {
        deck.play(stations, 0); pass(5000, flows = true)
        val opened = reel.opened
        reel.flows = false; reel.down = true
        pass(2500); assertTrue(deck.stalled || reel.opened > opened); assertTrue(reel.opened > opened); assertTrue(reel.on)
        pass(5000, flows = true); assertFalse(deck.stalled); assertEquals(emptyList<String>(), said)
        val end = now + 130_000
        while (now < end) { reel.flows = false; reel.down = true; now += deck.tick().coerceIn(1, 500) }
        assertEquals(listOf("Lost Nada"), said); assertFalse(reel.on); assertEquals("~Nada", on())
    }

    @Test fun `a station switches a timer off that waits for an end`() {
        deck.play(five, 0); deck.sleep.set(Sleep.ALBUM)
        deck.play(stations, 0)
        assertEquals(Sleep.OFF, deck.sleep.mode); assertEquals(listOf("Sleep timer off"), said); assertTrue(reel.held)
        deck.sleep.set(Sleep.MIN15); deck.next(); assertEquals("minutes stay", Sleep.MIN15, deck.sleep.mode)
        deck.play(five, 0); assertFalse("songs run on again", reel.held)
    }

    @Test fun `the sleep timer closes a station's stream`() {
        deck.play(stations, 0); deck.sleep.set(Sleep.MIN15)
        pass(15 * 60_000L + 1000, flows = true)
        assertFalse(reel.on); assertEquals(1, reel.closed); assertEquals(1f, reel.volume)
        pass(60_000); assertEquals(emptyList<String>(), said)
    }

    @Test fun `music another style put in is left alone`() {
        reel.items += stations; reel.on = true; reel.down = true
        pass(200_000); assertEquals(0, reel.opened + reel.closed); assertEquals(emptyList<String>(), said)
        deck.play(stations, 0); pass(1000, flows = true)
        reel.items.clear(); reel.items += five; reel.at = 0; reel.on = true; reel.flows = false
        pass(200_000); assertEquals("no station is missed when songs play", emptyList<String>(), said); assertTrue(reel.on)
    }

    @Test fun `a station paused or started by a headphone's button is looked after`() {
        deck.play(stations, 0); pass(2000, flows = true)
        deck.adopt(); assertFalse("it's looked after already", deck.opening)
        reel.pause(); pass(1000)
        assertEquals("its stream is let go", 1, reel.closed); assertFalse(deck.stalled)
        reel.go(0, 0); reel.play(); assertFalse(deck.opening)
        deck.adopt(); assertTrue(deck.opening)
        reel.down = true; pass(500); assertEquals(listOf("Couldn’t play Nada"), said)
        deck.play(five, 0); deck.adopt(); assertFalse("songs need no looking after", deck.opening)
    }

    @Test fun `songs added behind a station play on by themselves`() {
        deck.play(stations.take(1), 0); pass(1000, flows = true)
        deck.enqueue(five); assertEquals("~Nada", on()); assertTrue(reel.on)
        deck.next(); assertEquals("Rust/1", on()); assertFalse(reel.held); assertFalse(deck.live)
    }
}
