package io.github.leerumax.babystrava

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** Twee "telefoons" (twee databases) die over een echte socket op localhost met elkaar bijwerken. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DelenTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private lateinit var a: Db
    private lateinit var b: Db
    private val sleutel = Code.sleutel("ABCD-EFGH-JKMN")

    @Before
    fun zetOp() {
        Db.naWijziging = null
        a = Db(ctx, "a-${System.nanoTime()}.db").apply { set("naam", "Ouder A") }
        b = Db(ctx, "b-${System.nanoTime()}.db").apply { set("naam", "Ouder B") }
    }

    private fun sync(): Pair<String, String> {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { srv ->
            var bZag = ""
            val t = thread {
                srv.accept().use { s -> bZag = Protocol.alsGever(b, sleutel, DataInputStream(s.getInputStream().buffered()), DataOutputStream(s.getOutputStream().buffered())) }
            }
            val aZag = Socket(InetAddress.getLoopbackAddress(), srv.localPort).use { s ->
                Protocol.alsVrager(a, sleutel, DataInputStream(s.getInputStream().buffered()), DataOutputStream(s.getOutputStream().buffered()), null)
            }
            t.join(10_000)
            return aZag to bZag
        }
    }

    @Test
    fun beideKantenKrijgenAllesEnWieWintKlopt() {
        a.put(Ev("x", T.LUIER, 1000, kant = "nat"))
        val emb = FloatArray(1024) { it / 1024f }
        b.put(Ev("huil-1", T.HUIL, 2000, label = 2, probs = floatArrayOf(.1f, .1f, .6f, .1f, .1f), emb = emb))
        val (aZag, bZag) = sync()
        assertEquals(b.dev, aZag)
        assertEquals(a.dev, bZag)
        assertEquals("nat", b.een("x")!!.kant)
        assertEquals("Ouder A", b.een("x")!!.wie)
        assertTrue(a.een("huil-1")!!.emb!!.contentEquals(emb))
        assertEquals(1, a.eigenVoorbeelden().samples.size) // bevestiging van B leert ook de telefoon van A

        // Allebei dezelfde regel gewijzigd: de laatste wijziging wint, op beide telefoons.
        a.put(a.een("x")!!.copy(kant = "poep"))
        Thread.sleep(5)
        b.put(b.een("x")!!.copy(kant = "nat", ml = 1))
        sync()
        assertEquals(1, a.een("x")!!.ml)
        assertEquals(1, b.een("x")!!.ml)

        // Weghalen gaat ook mee.
        a.put(a.een("x")!!.copy(weg = true))
        sync()
        assertTrue(b.alle().none { it.id == "x" })

        // Daarna niets meer te doen: geen eindeloos heen en weer.
        sync()
        val voor = a.sinds(0).second to b.sinds(0).second
        sync()
        assertEquals(voor, a.sinds(0).second to b.sinds(0).second)
    }

    private fun fotoMap(naam: String) = File(ctx.cacheDir, "fotos-$naam-${System.nanoTime()}").apply { mkdirs() }

    /** Regels en daarna foto's over één verbinding, zoals DelenService en Delen.verbind het doen. Geeft wat A en B kregen (-1 = fout). */
    private fun syncMetFotos(mapA: File, mapB: File, bKentFotos: Boolean = true): Pair<Int, Int> {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { srv ->
            var bKreeg = -1
            val t = thread {
                srv.accept().use { s ->
                    val inp = DataInputStream(s.getInputStream().buffered())
                    val out = DataOutputStream(s.getOutputStream().buffered())
                    Protocol.alsGever(b, sleutel, inp, out)
                    if (bKentFotos) bKreeg = runCatching { Protocol.fotosGever(b, mapB, sleutel, inp, out) }.getOrDefault(-1)
                }
            }
            val aKreeg = Socket(InetAddress.getLoopbackAddress(), srv.localPort).use { s ->
                val inp = DataInputStream(s.getInputStream().buffered())
                val out = DataOutputStream(s.getOutputStream().buffered())
                Protocol.alsVrager(a, sleutel, inp, out, null)
                runCatching { Protocol.fotosVrager(a, mapA, sleutel, inp, out) }.getOrDefault(-1)
            }
            t.join(10_000)
            return aKreeg to bKreeg
        }
    }

    @Test
    fun fotosGaanBeideKantenOp() {
        val mapA = fotoMap("a")
        val mapB = fotoMap("b")
        val vanA = nieuwId()
        val vanB = nieuwId()
        File(mapA, "$vanA.jpg").writeBytes(ByteArray(300_000) { (it % 251).toByte() })
        File(mapB, "$vanB.jpg").writeBytes(byteArrayOf(9, 8, 7))
        a.put(Ev("m1", T.DAGBOEK, 1000, tekst = "Eerste lach", sessie = vanA))
        b.put(Ev(T.BABY, T.BABY, 500, tekst = "Baby", sessie = vanB))
        assertEquals(listOf(vanA), Fotos.ontbrekend(a, fotoMap("leeg")))

        assertEquals(1 to 1, syncMetFotos(mapA, mapB))
        assertTrue(File(mapB, "$vanA.jpg").readBytes().contentEquals(File(mapA, "$vanA.jpg").readBytes()))
        assertEquals(3L, File(mapA, "$vanB.jpg").length())
        assertEquals(vanA, b.alle().first { it.id == "m1" }.foto)

        // Daarna is er niets meer te halen, en een weggehaalde foto wordt niet opnieuw gevraagd.
        assertEquals(0 to 0, syncMetFotos(mapA, mapB))
        a.put(a.een("m1")!!.copy(sessie = null))
        File(mapB, "$vanA.jpg").delete()
        assertEquals(0 to 0, syncMetFotos(mapA, mapB))
        assertTrue(Fotos.ontbrekend(b, mapB).isEmpty())
    }

    /** Een partner met een oudere versie hangt na de regels op: de regels zijn dan binnen, de foto volgt na zijn update. */
    @Test
    fun oudereVersieZonderFotos() {
        val mapA = fotoMap("a")
        val mapB = fotoMap("b")
        val f = nieuwId()
        File(mapB, "$f.jpg").writeBytes(byteArrayOf(1))
        b.put(Ev("m1", T.DAGBOEK, 1000, tekst = "Met foto", sessie = f))
        assertEquals(-1, syncMetFotos(mapA, mapB, bKentFotos = false).first)
        assertEquals("Met foto", a.een("m1")!!.tekst)
        assertEquals(listOf(f), Fotos.ontbrekend(a, mapA))
    }

    @Test
    fun fotoAlleenMetNetIdEnNooitOverschrijven() {
        val map = fotoMap("x")
        val id = nieuwId()
        assertTrue(Fotos.schrijf(map, id, byteArrayOf(1, 2)))
        assertTrue(!Fotos.schrijf(map, id, byteArrayOf(3))) // staat er al
        assertEquals(2L, File(map, "$id.jpg").length())
        assertTrue(!Fotos.schrijf(map, "../../kwaad", byteArrayOf(1)))
        assertTrue(!Fotos.schrijf(map, nieuwId(), ByteArray(Fotos.MAX_BYTES + 1)))
        assertEquals(null, Fotos.lees(map, "../$id"))
        assertEquals(listOf("$id.jpg"), map.list()!!.toList())

        // Opruimen: alleen wat niet meer in het logboek staat en ouder is dan een dag.
        val los = nieuwId()
        File(map, "$los.jpg").writeBytes(byteArrayOf(1))
        a.put(Ev("m", T.DAGBOEK, 1000, tekst = "x", sessie = id))
        assertEquals(0, Fotos.ruimOp(a, map))
        assertEquals(1, Fotos.ruimOp(a, map, System.currentTimeMillis() + 2 * DAG))
        assertEquals(listOf("$id.jpg"), map.list()!!.toList())
    }

    @Test
    fun verkeerdeCodeKrijgtNiets() {
        a.put(Ev("geheim", T.LUIER, 1000, kant = "nat"))
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { srv ->
            val t = thread { srv.accept().use { s -> runCatching { Protocol.alsGever(a, sleutel, DataInputStream(s.getInputStream()), DataOutputStream(s.getOutputStream())) } } }
            val r = runCatching {
                Socket(InetAddress.getLoopbackAddress(), srv.localPort).use { s ->
                    Protocol.alsVrager(b, Code.sleutel("ZZZZ-ZZZZ-ZZZZ"), DataInputStream(s.getInputStream()), DataOutputStream(s.getOutputStream()), null)
                }
            }
            t.join(10_000)
            assertTrue(r.isFailure)
        }
        assertTrue(b.alle().none { it.id == "geheim" })
    }

    @Test
    fun backupHeenEnTerug() {
        a.put(Ev("f", T.FLES, 1000, ml = 120, kant = "moedermelk"), Ev("g", T.GROEI, 2000, gram = 4210, cm = 54.5f))
        val zip = ByteArrayOutputStream().also { Backup.maak(ctx, a, it) }.toByteArray()
        assertEquals(2, Backup.terug(ctx, b, ByteArrayInputStream(zip)))
        assertEquals(120, b.een("f")!!.ml)
        assertEquals(54.5f, b.een("g")!!.cm!!, 1e-4f)
        assertEquals(0, Backup.terug(ctx, b, ByteArrayInputStream(zip))) // nog een keer: niets dubbel
    }

    /** Zoals op de telefoon: echte haak van HuiltjeApp actief, oude csv aanwezig, eerste Db.get bij het openen. */
    @Test(timeout = 30_000)
    fun opstartenMetOudeCsvLooptNietRond() {
        Db.vergeet()
        ApplicationProvider.getApplicationContext<HuiltjeApp>().onCreate()
        java.io.File(ctx.filesDir, "geschiedenis.csv").writeText("1700000002000;0.1,0.2,0.3,0.2,0.2;2\n")
        val db = Db.get(ctx)
        assertEquals(1, db.alle().count { it.id == "huil-1700000002000" })
        assertTrue(java.io.File(ctx.filesDir, "geschiedenis.csv.oud").exists())
        Db.naWijziging = null
    }

    @Test
    fun oudeCsvWordtOvergezet() {
        val dir = ctx.filesDir
        java.io.File(dir, "geschiedenis.csv").writeText("1700000000000;0.1,0.2,0.3,0.2,0.2;2\n1700000001000;0.5,0.1,0.1,0.2,0.1;\n")
        val opn = opnamesMap(ctx)
        java.io.File(opn, "1700000000000.emb").writeText((0 until 1024).joinToString(",") { "0.5" })
        val c = Db(ctx, "m-${System.nanoTime()}.db")
        c.migreerCsv(ctx)
        assertEquals(2, c.alle().count { it.type == T.HUIL })
        assertNotNull(c.een("huil-1700000000000")!!.emb)
        assertEquals(1, c.eigenVoorbeelden().samples.size)
        assertTrue(java.io.File(dir, "geschiedenis.csv.oud").exists())
    }
}
