package io.github.leerumax.babystrava

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/** De controle in Meer → Babyfoon-server: TURN-gebruiker en -wachtwoord (STUN-berichten) en ntfy heen en terug. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ServerTestTest {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    @Test
    fun integriteitKloptMetHetVoorbeeldUitRfc5769() {
        // RFC 5769 §2.4: aanvraag met long-term credentials. Gebruiker (in UTF-8), nonce, realm en wachtwoord staan in de RFC.
        val gebruiker = "マトリックス"
        val tid = "78ad3433c6ad72c029da412e".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val attrs = listOf(
            Stun.attr(Stun.USERNAME, gebruiker.toByteArray()),
            Stun.attr(Stun.NONCE, "f//499k954d6OL34oL9FSTvy64sA".toByteArray()),
            Stun.attr(Stun.REALM, "example.org".toByteArray()),
        )
        val bericht = Stun.metIntegriteit(0x0001, tid, attrs, Stun.sleutel(gebruiker, "example.org", "TheMatrIX"))
        assertEquals(0x60, ((bericht[2].toInt() and 0xFF) shl 8) or (bericht[3].toInt() and 0xFF)) // lengteveld telt de integriteit mee
        assertEquals("f67024656dd64a3e02b8e0712e85c9a28ca89666", hex(bericht.copyOfRange(bericht.size - 20, bericht.size)))
    }

    @Test
    fun berichtenWordenWeerGelezen() {
        val tid = ByteArray(12) { it.toByte() }
        val fout = Stun.bericht(0x0113, tid, listOf(Stun.attr(Stun.FOUTCODE, byteArrayOf(0, 0, 4, 1, 'N'.code.toByte())), Stun.attr(Stun.REALM, "r".toByteArray())))
        val a = Stun.lees(fout)!!
        assertEquals(0x0113, a.type)
        assertEquals(401, a.fout)
        assertEquals("r", String(a.attrs[Stun.REALM]!!))
        assertNull(Stun.lees(fout.copyOf(10)))
        assertNull(Stun.lees(ByteArray(40))) // geen STUN: het koekje klopt niet
    }

    /** Een nagebootste TURN-server op UDP: 401 zonder inloggen, een relay met de juiste integriteit (gecontroleerd op de ruwe bytes). */
    private class NepTurn(private val gebruiker: String, wachtwoord: String, private val realm: String = "turn.test") {
        val sok = DatagramSocket(0, InetAddress.getLoopbackAddress())
        val toegekend = AtomicInteger()
        val vrijgegeven = AtomicInteger()
        private val sleutel = Stun.sleutel(gebruiker, realm, wachtwoord)

        init {
            thread(isDaemon = true) {
                while (!sok.isClosed) {
                    val p = DatagramPacket(ByteArray(2048), 2048)
                    if (runCatching { sok.receive(p) }.isFailure) break
                    val raw = p.data.copyOf(p.length)
                    val m = Stun.lees(raw) ?: continue
                    val antwoord = when {
                        Stun.INTEGRITEIT !in m.attrs -> fout(m, 401, nonce = "nonce1")
                        !integriteitKlopt(raw) || String(m.attrs[Stun.USERNAME]!!) != gebruiker -> fout(m, 401, nonce = "nonce1")
                        m.type == Stun.ALLOCATE -> { toegekend.incrementAndGet(); Stun.bericht(Stun.ALLOCATE_OK, m.tid, emptyList()) }
                        else -> { vrijgegeven.incrementAndGet(); Stun.bericht(0x0104, m.tid, emptyList()) }
                    }
                    sok.send(DatagramPacket(antwoord, antwoord.size, p.socketAddress))
                }
            }
        }

        private fun fout(m: Stun.Antwoord, code: Int, nonce: String): ByteArray = Stun.bericht(
            (m.type and 0x3EEF) or 0x0110, m.tid,
            listOf(
                Stun.attr(Stun.FOUTCODE, byteArrayOf(0, 0, (code / 100).toByte(), (code % 100).toByte())),
                Stun.attr(Stun.REALM, realm.toByteArray()), Stun.attr(Stun.NONCE, nonce.toByteArray()),
            ),
        )

        private fun integriteitKlopt(raw: ByteArray): Boolean {
            val mac = Mac.getInstance("HmacSHA1").run { init(SecretKeySpec(sleutel, "HmacSHA1")); doFinal(raw.copyOfRange(0, raw.size - 24)) }
            return mac.contentEquals(raw.copyOfRange(raw.size - 20, raw.size))
        }

        fun sluit() = sok.close()
    }

    @Test
    fun turnMetGoedWachtwoordKloptEnGeeftDeRelayWeerTerug() {
        val srv = NepTurn("huiltje", "geheim")
        try {
            val u = ServerTest.turn(Server(turn = "turn:127.0.0.1:${srv.sok.localPort}", turnUser = "huiltje", turnPass = "geheim"))
            assertEquals(true, u.ok)
            assertTrue(u.tekst, "kloppen" in u.tekst)
            assertEquals(1, srv.toegekend.get())
            assertEquals(1, srv.vrijgegeven.get()) // de test laat geen relay achter
        } finally { srv.sluit() }
    }

    @Test
    fun turnMetFoutWachtwoordOfGebruikerWordtGeweigerd() {
        val srv = NepTurn("huiltje", "geheim")
        try {
            val s = "turn:127.0.0.1:${srv.sok.localPort}"
            val fout = ServerTest.turn(Server(turn = s, turnUser = "huiltje", turnPass = "geheiM"))
            assertEquals(false, fout.ok)
            assertTrue(fout.tekst, "geweigerd" in fout.tekst)
            assertEquals(false, ServerTest.turn(Server(turn = s, turnUser = "iemand", turnPass = "geheim")).ok)
            assertEquals(0, srv.toegekend.get())
        } finally { srv.sluit() }
    }

    private fun fout401(tid: ByteArray, nonce: String = "n1") = Stun.bericht(
        0x0113, tid,
        listOf(Stun.attr(Stun.FOUTCODE, byteArrayOf(0, 0, 4, 1)), Stun.attr(Stun.REALM, "r".toByteArray()), Stun.attr(Stun.NONCE, nonce.toByteArray())),
    )

    @Test
    fun turnZonderAntwoordZonderInvullingOfMetEenOnbekendAdres() {
        val geen = ServerTest.turn(Server(turn = "turn:turn.voorbeeld.nl:3478", turnUser = "u", turnPass = "p")) { null }
        assertEquals(false, geen.ok)
        assertTrue(geen.tekst, "geen antwoord" in geen.tekst)
        assertNull(ServerTest.turn(Server(turn = "")).ok) // niet ingevuld is geen fout
        assertNull(ServerTest.turn(Server(turn = "turn:x.nl:3478?transport=tcp")).ok)
        assertNull(ServerTest.turn(Server(turn = "turns:x.nl:5349")).ok)
    }

    @Test
    fun turnWatInlogVraagtMaarLegeGebruikerKrijgtEenDuidelijkeMelding() {
        val u = ServerTest.turn(Server(turn = "turn:x.nl:3478", turnUser = "", turnPass = "")) { fout401(Stun.lees(it)!!.tid) }
        assertEquals(false, u.ok)
        assertTrue(u.tekst, "leeg" in u.tekst)
    }

    @Test
    fun eenVerlopenNonceWordtEenKeerOpnieuwGeprobeerd() {
        var n = 0
        val u = ServerTest.turn(Server(turn = "turn:x.nl:3478", turnUser = "u", turnPass = "p")) { pak ->
            val m = Stun.lees(pak)!!
            n++
            when (n) {
                1 -> fout401(m.tid)
                2 -> Stun.bericht(0x0113, m.tid, listOf(Stun.attr(Stun.FOUTCODE, byteArrayOf(0, 0, 4, 38)), Stun.attr(Stun.NONCE, "nieuw".toByteArray()))) // 438
                3 -> { assertEquals("nieuw", String(m.attrs[Stun.NONCE]!!)); Stun.bericht(Stun.ALLOCATE_OK, m.tid, emptyList()) }
                else -> Stun.bericht(0x0104, m.tid, emptyList())
            }
        }
        assertEquals(true, u.ok)
    }

    /** Een minuscule ntfy: GET /<topic>/json is een stroom, POST zet het bericht op die stroom; [weiger] geeft overal 403. */
    private fun nepNtfy(weiger: Boolean = false): ServerSocket {
        val srv = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        val berichten = LinkedBlockingQueue<String>()
        thread(isDaemon = true) {
            while (!srv.isClosed) {
                val s = runCatching { srv.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    s.use {
                        val inp = it.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        val start = inp.readLine() ?: return@use
                        val kop = mutableMapOf<String, String>()
                        while (true) {
                            val l = inp.readLine() ?: break
                            if (l.isEmpty()) break
                            kop[l.substringBefore(':').lowercase()] = l.substringAfter(':').trim()
                        }
                        val uit = it.getOutputStream()
                        if (weiger) {
                            uit.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                            uit.flush()
                        } else if (start.startsWith("POST")) {
                            val tekst = StringBuilder()
                            if (kop["transfer-encoding"]?.contains("chunked") == true) {
                                while (true) {
                                    val n = (inp.readLine() ?: break).trim().toInt(16)
                                    if (n == 0) { inp.readLine(); break }
                                    repeat(n) { tekst.append(inp.read().toChar()) }
                                    inp.readLine()
                                }
                            } else repeat(kop["content-length"]?.toIntOrNull() ?: 0) { tekst.append(inp.read().toChar()) }
                            berichten.put(tekst.toString())
                            uit.write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                            uit.flush()
                        } else {
                            uit.write("HTTP/1.1 200 OK\r\nContent-Type: application/x-ndjson\r\nConnection: close\r\n\r\n{\"event\":\"open\",\"topic\":\"t\"}\n".toByteArray())
                            uit.flush()
                            val tot = System.currentTimeMillis() + 15_000
                            while (System.currentTimeMillis() < tot) {
                                val m = berichten.poll(100, TimeUnit.MILLISECONDS) ?: continue
                                uit.write(("{\"event\":\"message\",\"time\":1,\"message\":" + JSONObject.quote(m) + "}\n").toByteArray())
                                uit.flush()
                            }
                        }
                    }
                }
            }
        }
        return srv
    }

    @Test(timeout = 40_000)
    fun ntfyBerichtKomtHeenEnTerug() {
        val srv = nepNtfy()
        try {
            val u = ServerTest.ntfy(Server("http://127.0.0.1:${srv.localPort}"))
            assertEquals(u.tekst, true, u.ok)
            assertTrue(u.tekst, "heen en terug" in u.tekst)
        } finally { srv.close() }
    }

    @Test(timeout = 40_000)
    fun ntfyZonderToegangOfNietBereikbaarGeeftEenDuidelijkeMelding() {
        val dicht = nepNtfy(weiger = true)
        try {
            val u = ServerTest.ntfy(Server("http://127.0.0.1:${dicht.localPort}"))
            assertEquals(false, u.ok)
            assertTrue(u.tekst, "geen toegang (403)" in u.tekst)
        } finally { dicht.close() }
        val poort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort } // niemand luistert meer
        val weg = ServerTest.ntfy(Server("http://127.0.0.1:$poort"))
        assertEquals(false, weg.ok)
        assertNotNull(weg.tekst)
        assertTrue(weg.tekst, "geen verbinding" in weg.tekst)
    }
}
