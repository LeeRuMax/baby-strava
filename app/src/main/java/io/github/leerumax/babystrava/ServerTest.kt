package io.github.leerumax.babystrava

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/** Uitslag van één controle voor het scherm. [ok] null = niet getest (bijvoorbeeld niets ingevuld). */
class Uitslag(val naam: String, val ok: Boolean?, val tekst: String)

/**
 * Net genoeg STUN/TURN (RFC 5389 en 5766) om aan een TURN-server te vragen of gebruiker en wachtwoord kloppen:
 * een Allocate zonder inloggegevens (de server antwoordt 401 met realm en nonce) en daarna met. Puur, dus testbaar op de JVM.
 */
object Stun {
    const val KOEKJE = 0x2112A442
    const val ALLOCATE = 0x0003
    const val ALLOCATE_OK = 0x0103
    const val REFRESH = 0x0004
    const val USERNAME = 0x0006
    const val INTEGRITEIT = 0x0008
    const val FOUTCODE = 0x0009
    const val REALM = 0x0014
    const val NONCE = 0x0015
    const val LEVENSDUUR = 0x000D
    const val VERVOER = 0x0019

    fun attr(type: Int, waarde: ByteArray): ByteArray {
        val pad = (4 - waarde.size % 4) % 4
        return ByteBuffer.allocate(4 + waarde.size + pad).putShort(type.toShort()).putShort(waarde.size.toShort()).put(waarde).array()
    }

    /** Kop (20 bytes) plus attributen. [extraLengte] telt mee in het lengteveld (voor de integriteit die erna komt). */
    fun bericht(type: Int, tid: ByteArray, attrs: List<ByteArray>, extraLengte: Int = 0): ByteArray {
        val body = attrs.fold(ByteArray(0)) { a, b -> a + b }
        return ByteBuffer.allocate(20 + body.size).putShort(type.toShort()).putShort((body.size + extraLengte).toShort())
            .putInt(KOEKJE).put(tid).put(body).array()
    }

    /** Met MESSAGE-INTEGRITY: HMAC-SHA1 over alles ervoor, met het lengteveld al inclusief die 24 bytes (RFC 5389 §15.4). */
    fun metIntegriteit(type: Int, tid: ByteArray, attrs: List<ByteArray>, sleutel: ByteArray): ByteArray {
        val kop = bericht(type, tid, attrs, extraLengte = 24)
        val mac = Mac.getInstance("HmacSHA1").run { init(SecretKeySpec(sleutel, "HmacSHA1")); doFinal(kop) }
        return kop + attr(INTEGRITEIT, mac)
    }

    /** De sleutel voor "long-term credentials": MD5(gebruiker:realm:wachtwoord). */
    fun sleutel(gebruiker: String, realm: String, wachtwoord: String): ByteArray =
        MessageDigest.getInstance("MD5").digest("$gebruiker:$realm:$wachtwoord".toByteArray())

    class Antwoord(val type: Int, val tid: ByteArray, val attrs: Map<Int, ByteArray>) {
        /** De STUN-foutcode (401, 438, 486, …) of null. */
        val fout: Int? get() = attrs[FOUTCODE]?.takeIf { it.size >= 4 }?.let { (it[2].toInt() and 7) * 100 + (it[3].toInt() and 0xFF) }
    }

    fun lees(b: ByteArray, n: Int = b.size): Antwoord? {
        if (n < 20) return null
        val bb = ByteBuffer.wrap(b, 0, n)
        val type = bb.short.toInt() and 0xFFFF
        val len = bb.short.toInt() and 0xFFFF
        if (bb.int != KOEKJE || 20 + len > n) return null
        val tid = ByteArray(12).also { bb.get(it) }
        val attrs = mutableMapOf<Int, ByteArray>()
        var i = 20
        while (i + 4 <= 20 + len) {
            val t = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
            val l = ((b[i + 2].toInt() and 0xFF) shl 8) or (b[i + 3].toInt() and 0xFF)
            if (i + 4 + l > 20 + len) return null
            attrs[t] = b.copyOfRange(i + 4, i + 4 + l)
            i += 4 + l + (4 - l % 4) % 4
        }
        return Antwoord(type, tid, attrs)
    }
}

/** Controleert de babyfoon-servers (Meer → Babyfoon-server → Test). Blokkeert tot een paar seconden: niet op de hoofddraad aanroepen. */
object ServerTest {
    private val rnd = SecureRandom()

    fun alles(s: Server): List<Uitslag> = listOf(ntfy(s), turn(s))

    private fun host(url: String) = runCatching { URL(url).host }.getOrDefault(url)

    private fun uitleg(e: Throwable?, adres: String): String {
        val m = e?.message.orEmpty()
        return when {
            e is UnknownHostException -> "adres $adres niet gevonden"
            e is SocketTimeoutException || e is java.net.ConnectException || m.contains("connect", ignoreCase = true) -> "geen verbinding met $adres"
            "403" in m || "401" in m -> "geen toegang (${if ("403" in m) 403 else 401}): de server wil een ntfy-token of staat dit niet toe"
            "429" in m -> "te veel verzoeken, probeer het zo opnieuw"
            else -> m.ifBlank { e?.javaClass?.simpleName ?: "onbekende fout" }
        }
    }

    /**
     * Meeluisteren op een wegwerp-topic, daar een bericht naartoe sturen en kijken of het terugkomt. Dat is hetzelfde pad als het delen
     * en de babyfoon gebruiken: publiceren, de stroom en de proxy ertussen.
     */
    fun ntfy(s: Server): Uitslag {
        val adres = host(s.ntfy)
        val code = "test-" + ByteArray(6).also(rnd::nextBytes).joinToString("") { "%02x".format(it) }
        val n = Ntfy(s, "huiltje-test-" + code.takeLast(8))
        val open = CountDownLatch(1)
        val terug = CountDownLatch(1)
        val klaar = AtomicBoolean(false)
        val geopend = AtomicBoolean(false)
        val fout = AtomicReference<Throwable?>(null)
        thread(isDaemon = true) {
            n.luisterMet(
                stop = { klaar.get() }, sinds = { null },
                verbonden = { geopend.set(true); open.countDown() },
                fout = { fout.set(it); klaar.set(true); open.countDown() },
            ) { t, _ -> if (t == code) terug.countDown() }
        }
        try {
            if (!open.await(8, TimeUnit.SECONDS) || !geopend.get()) return Uitslag("ntfy", false, uitleg(fout.get(), adres))
            val t0 = System.nanoTime()
            n.stuur(code, bewaar = false)
            if (!terug.await(8, TimeUnit.SECONDS)) return Uitslag("ntfy", false, "bericht verstuurd, maar niet teruggekomen: houdt iets tussen jou en de server de stroom vast?")
            return Uitslag("ntfy", true, "bereikbaar, bericht heen en terug in ${(System.nanoTime() - t0) / 1_000_000} ms")
        } catch (e: Exception) {
            return Uitslag("ntfy", false, uitleg(e, adres))
        } finally {
            klaar.set(true)
            n.verbreek()
        }
    }

    /**
     * Vraagt de TURN-server een relay aan met de ingevulde gebruiker en wachtwoord, en geeft die meteen weer terug. Alleen UDP-adressen
     * (`turn:host:poort`). [verstuur] stuurt een bericht en geeft het antwoord (of null bij geen antwoord); alleen de test geeft dat mee.
     */
    fun turn(s: Server, verstuur: ((ByteArray) -> ByteArray?)? = null): Uitslag {
        val url = s.turn.split(',', ' ', '\n').map { it.trim() }.firstOrNull { it.startsWith("turn:") || it.startsWith("turns:") }
            ?: return Uitslag("TURN", null, "niet ingevuld: de babyfoon werkt dan alleen als de telefoons elkaar rechtstreeks vinden")
        if (url.startsWith("turns:") || "transport=tcp" in url) return Uitslag("TURN", null, "alleen UDP-adressen (turn:host:poort) kunnen getest worden")
        val adres = url.removePrefix("turn:").substringBefore('?')
        val host = adres.substringBefore(':')
        val poort = adres.substringAfter(':', "3478").toIntOrNull() ?: 3478
        return runCatching {
            if (verstuur != null) turnMet(s, "$host:$poort", verstuur)
            else DatagramSocket().use { sok ->
                val ip = InetAddress.getByName(host)
                turnMet(s, "$host:$poort") { pak ->
                    var antwoord: ByteArray? = null
                    for (wacht in listOf(500, 1000, 2000)) {
                        sok.soTimeout = wacht
                        sok.send(DatagramPacket(pak, pak.size, ip, poort))
                        val p = DatagramPacket(ByteArray(2048), 2048)
                        if (runCatching { sok.receive(p) }.isSuccess) { antwoord = p.data.copyOf(p.length); break }
                    }
                    antwoord
                }
            }
        }.getOrElse { Uitslag("TURN", false, uitleg(it, host)) }
    }

    private fun turnMet(s: Server, adres: String, verstuur: (ByteArray) -> ByteArray?): Uitslag {
        fun id() = ByteArray(12).also(rnd::nextBytes)
        val vervoer = Stun.attr(Stun.VERVOER, byteArrayOf(17, 0, 0, 0)) // UDP
        val eerste = verstuur(Stun.bericht(Stun.ALLOCATE, id(), listOf(vervoer)))?.let { Stun.lees(it) }
            ?: return Uitslag("TURN", false, "geen antwoord van $adres (UDP): staat de poort open en klopt het adres?")
        if (eerste.type == Stun.ALLOCATE_OK) return Uitslag("TURN", true, "bereikbaar (de server vraagt geen gebruiker of wachtwoord)")
        if (eerste.fout != 401) return Uitslag("TURN", false, "onverwacht antwoord van $adres (${eerste.fout ?: eerste.type}): is dit een TURN-server?")
        val realm = eerste.attrs[Stun.REALM] ?: return Uitslag("TURN", false, "de server geeft geen realm: dit lijkt geen TURN-server")
        var nonce = eerste.attrs[Stun.NONCE] ?: return Uitslag("TURN", false, "de server geeft geen nonce: dit lijkt geen TURN-server")
        if (s.turnUser.isBlank()) return Uitslag("TURN", false, "de server wil een gebruiker en wachtwoord, en die zijn leeg")
        val sleutel = Stun.sleutel(s.turnUser, String(realm), s.turnPass)
        fun inloggen(extra: List<ByteArray>) = extra + listOf(Stun.attr(Stun.USERNAME, s.turnUser.toByteArray()), Stun.attr(Stun.REALM, realm), Stun.attr(Stun.NONCE, nonce))
        repeat(2) { // een tweede keer als de nonce verlopen is (438)
            val a = verstuur(Stun.metIntegriteit(Stun.ALLOCATE, id(), inloggen(listOf(vervoer)), sleutel))?.let { Stun.lees(it) }
                ?: return Uitslag("TURN", false, "geen antwoord meer nadat gebruiker en wachtwoord zijn verstuurd")
            if (a.type == Stun.ALLOCATE_OK) {
                // De relay meteen weer vrijgeven (levensduur 0), zodat een test niet aan het quotum van de server knabbelt.
                runCatching { verstuur(Stun.metIntegriteit(Stun.REFRESH, id(), inloggen(listOf(Stun.attr(Stun.LEVENSDUUR, ByteArray(4)))), sleutel)) }
                return Uitslag("TURN", true, "gebruiker en wachtwoord kloppen")
            }
            if (a.fout == 401) return Uitslag("TURN", false, "gebruiker of wachtwoord wordt geweigerd")
            if (a.fout == 486) return Uitslag("TURN", false, "te veel relays tegelijk voor deze gebruiker (486): probeer het over een paar minuten opnieuw")
            if (a.fout != 438) return Uitslag("TURN", false, "TURN-fout ${a.fout ?: a.type}")
            nonce = a.attrs[Stun.NONCE] ?: return Uitslag("TURN", false, "de server geeft geen nieuwe nonce")
        }
        return Uitslag("TURN", false, "de server vraagt steeds opnieuw om in te loggen")
    }
}
