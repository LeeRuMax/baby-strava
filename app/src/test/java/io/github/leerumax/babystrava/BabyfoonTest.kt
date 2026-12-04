package io.github.leerumax.babystrava

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BabyfoonTest {
    @Test
    fun kijkerRoeptSteedsMinderVaak() {
        assertEquals(listOf(20, 20, 20, 40, 40, 40, 80), (0..6).map { (zoekPauze(it) / 1000).toInt() })
        assertEquals(300_000L, zoekPauze(12))
        assertEquals(300_000L, zoekPauze(10_000))
        // Een hele dag zoeken zonder camera blijft ver onder de daglimiet van de meldingsserver (2000).
        var t = 0L
        var n = 0
        while (t < DAG) { t += zoekPauze(n++) }
        assertTrue("$n berichten per dag", n < 400)
    }

    private val k = Code.sleutel("ABCD-EFGH-JKMN")
    private val t0 = 1_800_000_000_000L

    @Test
    fun topicIsGeheimEnVast() {
        assertEquals(Bericht.topic(k), Bericht.topic(k))
        assertNotEquals(Bericht.topic(k), Bericht.topic(Code.sleutel("ZZZZ-ZZZZ-ZZZZ")))
        assertTrue(Bericht.topic(k).matches(Regex("huiltje-[0-9a-f]{24}")))
    }

    @Test
    fun alleenPartnerKanLezenEnAlleenVers() {
        val b = Bericht.maak(k, JSONObject().put("t", "offer").put("van", "camera").put("naar", "kijker").put("sdp", "v=0"), t0)
        assertTrue("past in een ntfy-bericht", b.length < 4096)
        assertEquals("v=0", Bericht.lees(k, b, "kijker", t0 + 1_000)!!.getString("sdp"))
        assertNull("andere code", Bericht.lees(Code.sleutel("ZZZZ-ZZZZ-ZZZZ"), b, "kijker", t0))
        assertNull("voor een ander toestel", Bericht.lees(k, b, "iemand-anders", t0))
        assertNull("van mezelf", Bericht.lees(k, b, "camera", t0))
        assertNull("te oud (afgespeeld)", Bericht.lees(k, b, "kijker", t0 + Bericht.MAX_LEEFTIJD + 1))
        val geknoeid = b.substring(0, 20) + (if (b[20] == 'A') 'B' else 'A') + b.substring(21)
        assertNull("geknoeid", Bericht.lees(k, geknoeid, "kijker", t0))
        assertNull("rommel", Bericht.lees(k, "geen-base64!", "kijker", t0))
    }

    @Test
    fun echteSdpPastInEenBericht() {
        // Een SDP met video + audio + datachannel en kandidaten is ±4-6 kB; gzip + AES moet onder 4096 tekens blijven.
        val sdp = buildString { repeat(120) { append("a=candidate:$it 1 udp 2122260223 10.0.0.$it 4${it}0 typ host generation 0 network-id 1\r\n") } }
        val b = Bericht.maak(k, JSONObject().put("t", "offer").put("van", "a").put("sdp", sdp), t0)
        assertTrue("lengte ${b.length}", b.length < 4096)
    }

    @Test
    fun grootBerichtInStukkenEnWeerHeel() {
        // Echte offers bevatten willekeurige sleutels en ssrc's en comprimeren slecht: simuleer met willekeur.
        val rnd = java.util.Random(1)
        val sdp = buildString { repeat(400) { append("a=x-${rnd.nextLong()}:${rnd.nextLong()}\r\n") } }
        val heel = Bericht.maak(k, JSONObject().put("t", "offer").put("van", "camera").put("naar", "kijker").put("sdp", sdp), t0)
        assertTrue("moet groter zijn dan één ntfy-bericht", heel.length > 4096)
        val delen = Bericht.knip(heel)
        assertTrue(delen.size > 1 && delen.all { it.length <= 4096 })
        val buf = mutableMapOf<String, Array<String?>>()
        val terug = delen.shuffled(rnd).mapNotNull { Bericht.plak(it, buf) }
        assertEquals(1, terug.size)
        assertEquals(sdp, Bericht.lees(k, terug.single(), "kijker", t0)!!.getString("sdp"))
        assertEquals("klein", Bericht.plak("klein", buf))
        assertNull(Bericht.plak("~kapot", buf))
    }

    @Test
    fun naar16kHz() {
        val pcm = ShortArray(48_000) { (it % 100).toShort() }
        assertEquals(16_000, naar16k(pcm, 48_000).size)
        assertEquals(16_000, naar16k(ShortArray(44_100), 44_100).size)
        assertEquals(1600, naar16k(ShortArray(1600), 16_000).size)
    }

    @Test
    fun serverUitLogregel() {
        val s = Server("https://push.voorbeeld.nl", "tk", "turn:turn.voorbeeld.nl:3478", "u", "p")
        val terug = Server.van(listOf(Ev(T.SERVER, T.SERVER, 0, tekst = s.json())))
        assertEquals(s, terug)
        assertEquals(STANDAARD_NTFY, Server.van(emptyList()).ntfy)
        assertNotNull(Server.van(listOf(Ev(T.SERVER, T.SERVER, 0, tekst = "kapot"))))
    }

    @Test
    fun lensZoomStappen() {
        assertEquals(1.5f, Lens.volgendeZoom(1f, 8f, 1), 0f)
        assertEquals(3.5f, Lens.volgendeZoom(3f, 3.5f, 1), 0f) // niet voorbij het maximum van de camera
        assertEquals(3.5f, Lens.volgendeZoom(3.5f, 3.5f, 1), 0f)
        assertEquals(3f, Lens.volgendeZoom(3.5f, 3.5f, -1), 0f)
        assertEquals(1f, Lens.volgendeZoom(1f, 8f, -1), 0f)
        assertEquals(1f, Lens.volgendeZoom(1f, 1f, 1), 0f) // camera zonder zoom
        assertEquals(listOf(1000, 750, 3000, 2250), Lens.uitsnede(4000, 3000, 2f).toList())
        assertEquals(listOf(0, 0, 4000, 3000), Lens.uitsnede(4000, 3000, 1f).toList())
    }

    @Test
    fun lensFpsLangerBelichtenInHetDonker() {
        val r = listOf(15 to 15, 7 to 15, 24 to 24, 7 to 30, 30 to 30)
        assertEquals(7 to 15, Lens.fpsBereik(r, 15))
        assertEquals(30 to 30, Lens.fpsBereik(listOf(30 to 30), 15))
        assertEquals(5 to 10, Lens.fpsBereik(listOf(5 to 10, 10 to 10), 15)) // haalt 15 niet: het snelste
    }

    @Test
    fun lensStandOpdrachtenEnJson() {
        val s = Lens.Stand(maxZoom = 4f, minLicht = -2, maxLicht = 3, lampKan = true)
        assertTrue(s.na("lamp").lamp)
        assertTrue(!s.na("lamp").na("lamp").lamp)
        assertTrue("geen lamp = blijft uit", !s.copy(lampKan = false).na("lamp").lamp)
        assertEquals("licht doet Lens zelf", s, s.na("licht+"))
        val t = s.na("zoom+").na("lamp").copy(licht = 2, iso = 1600, sluiterNs = 125_000_000)
        assertEquals(t, Lens.Stand.van(JSONObject(t.json().toString())))
        assertEquals("lens", t.json().getString("t"))
        assertEquals("Licht +2 · ISO 1600 · 1/8 s", t.lichtTekst())
        assertEquals("Licht automatisch", s.lichtTekst())
        assertEquals("Licht −1", s.copy(licht = -1).lichtTekst())
    }

    @Test
    fun meerLichtEerstSluiterDanIso() {
        val max = Lens.MAX_SLUITER_NS
        // Automaat: 1/30 s bij ISO 400. Stap 1 en 2: alleen langere sluiter (1/15, 1/7,5), stap 3: sluiter op 1/4 s + ISO.
        val e0 = 33_333_333L
        assertEquals(66_666_666L to 400, Lens.nachtWaarden(e0, 400, 1, max, 3200))
        assertEquals(133_333_332L to 400, Lens.nachtWaarden(e0, 400, 2, max, 3200))
        val (e3, i3) = Lens.nachtWaarden(e0, 400, 3, max, 3200)
        assertEquals(max, e3)
        assertEquals(427, i3) // 8 × 1/30 = 0,267 s; 0,25 s → ISO × 1,07
        assertEquals(3200, Lens.nachtWaarden(e0, 400, 9, max, 3200).second) // nooit boven het maximum
        // Ruimte: 1/4 s × 3200 tegenover 1/30 × 400 = 60× → 5 stappen.
        assertEquals(5, Lens.maxStappen(e0, 400, max, 3200))
        assertEquals(0, Lens.maxStappen(max, 3200, max, 3200))
        assertEquals(0, Lens.maxStappen(0, 0, max, 3200))
    }
}
