package io.github.leerumax.babystrava

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** Delen buiten de wifi: twee of drie "telefoons" (databases) praten via een nagebootste ntfy-server. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RelayTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val sleutel = Code.sleutel("ABCD-EFGH-JKMN")
    private lateinit var a: Db
    private lateinit var b: Db

    @Before
    fun zetOp() {
        Db.naWijziging = null
        a = Db(ctx, "ra-${System.nanoTime()}.db").apply { set("naam", "Ouder A") }
        b = Db(ctx, "rb-${System.nanoTime()}.db").apply { set("naam", "Ouder B") }
    }

    /** Wat de een stuurt komt bij de anderen aan die online zijn; "bewaar" blijft liggen voor wie offline was (ntfy bewaart 12 uur). */
    private class Nepserver {
        val kernen = linkedMapOf<String, RelayKern>()
        val aan = mutableSetOf<String>()
        val bewaard = mutableListOf<Pair<String, String>>()
        var berichten = 0

        fun bus(wie: String) = object : Brievenbus {
            override fun stuur(tekst: String, bewaar: Boolean) {
                berichten++
                if (bewaar) bewaard += wie to tekst
                kernen.filterKeys { it != wie && it in aan }.values.toList().forEach { it.ontvang(tekst) }
            }
        }

        /** [wie] krijgt internet: eerst de bewaarde berichten terug, dan vraagt hij wat hij mist (zoals Relay bij het verbinden). */
        fun online(wie: String, terugspelen: Boolean = true) {
            aan += wie
            if (terugspelen) bewaard.filter { it.first != wie }.toList().forEach { kernen[wie]!!.ontvang(it.second) }
            kernen[wie]!!.vraag(forceer = true)
        }

        fun offline(wie: String) { aan -= wie }
    }

    private fun twee(limiet: Int = 100, klokA: () -> Long = System::currentTimeMillis): Triple<Nepserver, RelayKern, RelayKern> {
        val net = Nepserver()
        val ka = RelayKern(a, sleutel, net.bus("A"), limiet, klokA)
        val kb = RelayKern(b, sleutel, net.bus("B"), limiet)
        net.kernen["A"] = ka
        net.kernen["B"] = kb
        net.aan += setOf("A", "B")
        return Triple(net, ka, kb)
    }

    @Test
    fun wijzigingenEnInstellingenKomenAanOpDeAndereTelefoon() {
        val (_, ka, _) = twee()
        a.put(Ev("slaap1", T.SLAAP, 1_000))
        ka.duw()
        assertEquals(1_000L, b.een("slaap1")!!.start)
        assertNull(b.een("slaap1")!!.eind)

        // Het wakker worden wordt aangepast op A, en Opstaan/Bed ook: allebei bij B.
        a.put(a.een("slaap1")!!.copy(eind = 5_000))
        zetSlaapInst(a, SlaapInst(op = 7 * 60, bed = 20 * 60 + 30))
        ka.duw()
        assertEquals(5_000L, b.een("slaap1")!!.eind)
        assertEquals(20 * 60 + 30, slaapInst(b).bed)
        assertEquals("Ouder A", b.een("slaap1")!!.wie)
        assertEquals(listOf("Ouder A"), Delen.peers(b).map { it.second })
    }

    @Test
    fun gemistBerichtWordtNagevraagdAlsDeServerHetNietMeerHeeft() {
        val (net, ka, _) = twee()
        a.put(Ev("r1", T.LUIER, 1_000, kant = "nat"))
        ka.duw()
        assertNotNull(b.een("r1"))
        net.offline("B")
        a.put(Ev("r2", T.LUIER, 2_000, kant = "poep"))
        ka.duw()
        a.put(Ev("r3", T.FLES, 3_000, ml = 90))
        ka.duw()
        assertNull(b.een("r2"))
        net.bewaard.clear() // ntfy heeft het niet meer
        net.online("B", terugspelen = false)
        assertNotNull(b.een("r2"))
        assertNotNull(b.een("r3"))
    }

    @Test
    fun eenGatInDeBerichtenLeidtVanzelfTotVragen() {
        val (net, ka, _) = twee()
        a.put(Ev("r1", T.LUIER, 1_000))
        ka.duw()
        net.offline("B")
        a.put(Ev("r2", T.LUIER, 2_000))
        ka.duw()
        net.aan += "B" // weer online, zonder terugspelen en zonder te vragen
        a.put(Ev("r3", T.LUIER, 3_000))
        ka.duw() // dit bericht begint na r2: B mist r2 en vraagt het na
        assertNotNull(b.een("r2"))
        assertNotNull(b.een("r3"))
    }

    @Test
    fun bewaardeBerichtenWordenTerugGespeeldZonderDubbelWerk() {
        val (net, ka, _) = twee()
        net.offline("B")
        a.put(Ev("r1", T.LUIER, 1_000))
        ka.duw()
        a.put(Ev("r2", T.LUIER, 2_000))
        ka.duw()
        net.online("B")
        assertEquals(setOf("r1", "r2"), b.alle().map { it.id }.toSet())
        // nog een keer terugspelen (bijvoorbeeld na een herverbinding): niets verandert
        val voor = b.sinds(0).second
        net.bewaard.toList().forEach { net.kernen["B"]!!.ontvang(it.second) }
        assertEquals(voor, b.sinds(0).second)
    }

    @Test
    fun nieuweTelefoonHaaltAllesInInStukken() {
        // Voor A zijn de regels "oud": er wordt niets nagestuurd, B moet erom vragen.
        val toekomst = { System.currentTimeMillis() + 10 * 60_000L }
        val (net, ka, _) = twee(limiet = 100, klokA = toekomst)
        a.put(*Array(250) { Ev("e$it", T.LUIER, 1_000L + it, kant = "nat") })
        ka.duw()
        assertEquals(0, b.alle().size)
        assertEquals(0, net.berichten)
        net.online("B")
        assertEquals(250, b.alle().size)
        assertEquals(a.hoogsteLseq(), b.get("rwm.${a.dev}")!!.toLong())
        assertEquals(6, net.berichten) // drie keer vragen, drie antwoorden (100, 100 en 50 regels)
    }

    @Test
    fun geluidsvoorbeeldenBlijvenVoorDeWifiEnHoudenDeRelayNietOp() {
        val (net, ka, _) = twee()
        a.put(Ev("l1", T.LUIER, 1_000, kant = "nat"))
        a.put(Ev("huil-1", T.HUIL, 2_000, label = 2, probs = floatArrayOf(.1f, .1f, .6f, .1f, .1f), emb = FloatArray(1024) { it / 1024f }))
        a.put(Ev("l2", T.LUIER, 3_000, kant = "poep"))
        ka.duw()
        assertNotNull(b.een("l1"))
        assertNotNull(b.een("l2"))
        assertNull(b.een("huil-1"))
        // De wifi-route heeft hem nog te leveren: de relay heeft het wifi-volgnummer niet aangeraakt.
        assertNull(b.get("wm.${a.dev}"))
        assertTrue(a.sinds(0).first.any { it.id == "huil-1" && it.emb != null })

        // Alleen een regel met geluidsvoorbeeld erbij: niets te sturen. Daarna gaat de volgende gewoon door, zonder gat.
        val voor = net.berichten
        a.put(Ev("huil-2", T.HUIL, 4_000, label = 1, emb = FloatArray(1024) { 0.5f }))
        ka.duw()
        assertEquals(voor, net.berichten)
        a.put(Ev("l3", T.LUIER, 5_000, kant = "nat"))
        ka.duw()
        assertNotNull(b.een("l3"))
        assertEquals(voor + 1, net.berichten) // één duw, geen vraag erachteraan
    }

    @Test
    fun verkeerdeCodeEnEigenBerichtenDoenNiets() {
        val net = Nepserver()
        val ka = RelayKern(a, sleutel, net.bus("A"))
        val kb = RelayKern(b, Code.sleutel("ZZZZ-ZZZZ-ZZZZ"), net.bus("B"))
        net.kernen["A"] = ka
        net.kernen["B"] = kb
        net.aan += setOf("A", "B")
        a.put(Ev("geheim", T.LUIER, 1_000))
        ka.duw()
        assertTrue(b.alle().isEmpty())
        assertTrue(Delen.peers(b).isEmpty())

        // Een eigen bericht dat terugkomt wordt genegeerd.
        val eigen = mutableListOf<String>()
        val k2 = RelayKern(a, sleutel, object : Brievenbus { override fun stuur(tekst: String, bewaar: Boolean) { eigen += tekst } })
        a.put(Ev("x", T.LUIER, 2_000))
        k2.duw()
        val voor = a.sinds(0).second
        eigen.forEach { k2.ontvang(it) }
        assertEquals(voor, a.sinds(0).second)
        assertTrue(Delen.peers(a).isEmpty())
    }

    @Test
    fun eenGroteHoeveelheidGaatInKleinerePortiesEnKomtHeelAan() {
        val (_, ka, _) = twee()
        val rnd = java.util.Random(7)
        repeat(60) { i -> a.put(Ev("d$i", T.DAGBOEK, 1_000L + i, tekst = String(CharArray(3_000) { 'a' + rnd.nextInt(26) }))) }
        ka.duw()
        assertEquals(60, b.alle().size)
        assertEquals(a.hoogsteLseq(), b.get("rwm.${a.dev}")!!.toLong())
    }

    @Test
    fun drieTelefoonsKomenOpHetzelfdeUit() {
        val c = Db(ctx, "rc-${System.nanoTime()}.db").apply { set("naam", "Camera") }
        val (net, ka, kb) = twee()
        net.kernen["C"] = RelayKern(c, sleutel, net.bus("C"))
        a.put(Ev("x1", T.LUIER, 1_000))
        ka.duw()
        b.put(Ev("x2", T.FLES, 2_000, ml = 60))
        kb.duw()
        net.online("C")
        val allebei = setOf("x1", "x2")
        assertEquals(allebei, a.alle().map { it.id }.toSet())
        assertEquals(allebei, b.alle().map { it.id }.toSet())
        assertEquals(allebei, c.alle().map { it.id }.toSet())
    }

    @Test(timeout = 30_000)
    fun ntfyStuurtMetOfZonderBewarenEnLeestMetSinds() {
        val verzoeken = java.util.concurrent.CopyOnWriteArrayList<String>()
        val cacheKop = java.util.concurrent.CopyOnWriteArrayList<String>()
        val stroom = "{\"id\":\"1\",\"time\":10,\"event\":\"open\",\"topic\":\"t\"}\n" +
            "{\"id\":\"2\",\"time\":1795765803,\"event\":\"message\",\"topic\":\"t\",\"message\":\"hallo\"}\n" +
            "{\"id\":\"3\",\"time\":1795765810,\"event\":\"keepalive\",\"topic\":\"t\"}\n"
        // Een minuscule HTTP-server: ntfy-stroom op GET, 200 op POST. (com.sun.net.httpserver bestaat niet op het Android-testklassenpad.)
        ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { srv ->
            thread(isDaemon = true) {
                while (!srv.isClosed) {
                    val s = runCatching { srv.accept() }.getOrNull() ?: break
                    s.use {
                        val inp = it.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        val start = inp.readLine() ?: return@use
                        val kop = mutableMapOf<String, String>()
                        while (true) {
                            val l = inp.readLine() ?: break
                            if (l.isEmpty()) break
                            kop[l.substringBefore(':').lowercase()] = l.substringAfter(':').trim()
                        }
                        verzoeken += start.substringBeforeLast(' ')
                        val uit = it.getOutputStream()
                        if (start.startsWith("POST")) {
                            cacheKop += kop["x-cache"] ?: "-"
                            if (kop["transfer-encoding"]?.contains("chunked") == true) {
                                while (true) {
                                    val n = (inp.readLine() ?: break).trim().toInt(16)
                                    if (n == 0) { inp.readLine(); break }
                                    repeat(n) { inp.read() }
                                    inp.readLine()
                                }
                            } else repeat(kop["content-length"]?.toIntOrNull() ?: 0) { inp.read() }
                            uit.write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        } else {
                            val body = stroom.toByteArray()
                            uit.write("HTTP/1.1 200 OK\r\nContent-Type: application/x-ndjson\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                            uit.write(body)
                        }
                        uit.flush()
                    }
                }
            }
            val ntfy = Ntfy(Server("http://127.0.0.1:${srv.localPort}"), "huiltje-test")
            ntfy.stuur("bewaard", bewaar = true)
            ntfy.stuur("vluchtig")
            var open = 0
            var levend = 0
            val kwam = mutableListOf<Pair<String, Long>>()
            val tot = System.currentTimeMillis() + 15_000
            ntfy.luisterMet(stop = { levend >= 3 || System.currentTimeMillis() > tot }, sinds = { 1795765700L }, verbonden = { open++ }, levend = { levend++ }) { t, tijd -> kwam += t to tijd }
            assertEquals(listOf("-", "no"), cacheKop.toList())
            assertTrue(verzoeken.contains("GET /huiltje-test/json?since=1795765700"))
            assertEquals(1, open)
            assertEquals(listOf("hallo" to 1795765803L), kwam)
        }
    }

    @Test
    fun hetLogboekEnDeBabyfoonHebbenEigenTopics() {
        val l = Bericht.topic(sleutel, "log")
        val f = Bericht.topic(sleutel)
        assertTrue(l.startsWith("huiltje-") && f.startsWith("huiltje-"))
        assertTrue(l != f)
        assertEquals(f, Bericht.topic(sleutel, "babyfoon"))
    }
}
