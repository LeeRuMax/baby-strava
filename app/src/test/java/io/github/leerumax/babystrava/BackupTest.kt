package io.github.leerumax.babystrava

import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Export/import: een zip uit oudere versies (Huiltje) moet in Baby Knowledge terug kunnen, en andersom (zelfde formaat). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun nieuweDb() = Db(ctx, "b-${System.nanoTime()}.db")

    @Test
    fun rondjeMetAlleSoortenRegels() {
        Db.naWijziging = null
        val a = nieuweDb()
        val foto = nieuwId()
        a.put(
            Ev(T.BABY, T.BABY, 1_000L, eind = 2_000L, tekst = "Baby"),
            Ev("b1", T.BORST, 5_000L, eind = 6_000L),
            Ev("signaal.4.2", T.KUNST, 7_000L, kant = "4", tekst = "Slaapt slechter"),
            Ev("d1", T.DAGBOEK, 8_000L, tekst = "Eerste lach", sessie = foto),
            Ev("s1", T.SERVER, 9_000L, tekst = "geheim"),
        )
        File(opnamesMap(ctx), "1700000000000.wav").writeBytes(byteArrayOf(1, 2, 3))
        File(Fotos.map(ctx), "$foto.jpg").writeBytes(byteArrayOf(4, 5, 6, 7))
        File(Fotos.map(ctx), "stiekem.txt").writeBytes(byteArrayOf(1))
        val zip = ByteArrayOutputStream().also { Backup.maak(ctx, a, it) }.toByteArray()
        File(opnamesMap(ctx), "1700000000000.wav").delete()
        Fotos.map(ctx).listFiles()!!.forEach { it.delete() }

        val b = nieuweDb()
        Backup.terug(ctx, b, ByteArrayInputStream(zip))
        val ids = b.alle().map { it.id }.toSet()
        assertEquals(setOf(T.BABY, "b1", "signaal.4.2", "d1"), ids) // serverwachtwoorden gaan bewust niet mee
        assertEquals("Eerste lach", b.alle().first { it.id == "d1" }.tekst)
        assertTrue(File(opnamesMap(ctx), "1700000000000.wav").exists())
        // De foto bij het moment komt mee terug; andere bestanden uit de fotomap niet.
        assertEquals(foto, b.alle().first { it.id == "d1" }.foto)
        assertEquals(listOf("$foto.jpg"), Fotos.map(ctx).list()!!.toList())
        assertEquals(4L, File(Fotos.map(ctx), "$foto.jpg").length())
        assertTrue(Fotos.ontbrekend(b, Fotos.map(ctx)).isEmpty())
    }

    /** Zoals Huiltje 0.2–0.6 een backup schreef: huiltje.json met versie 1 en alleen de velden van toen. */
    @Test
    fun oudeHuiltjeBackup() {
        Db.naWijziging = null
        val rij = JSONObject().put("id", "f1").put("type", T.FLES).put("start", 3_000L).put("ml", 90).put("kant", "moedermelk")
            .put("rev", 1L).put("dev", "oude-telefoon")
        val zip = ByteArrayOutputStream().also { o ->
            ZipOutputStream(o).use { z ->
                z.putNextEntry(ZipEntry("huiltje.json"))
                z.write(JSONObject().put("versie", 1).put("rijen", JSONArray().put(rij)).toString().toByteArray())
                z.closeEntry()
                z.putNextEntry(ZipEntry("../stiekem.txt")) // wordt genegeerd
                z.write("x".toByteArray())
                z.closeEntry()
            }
        }.toByteArray()
        val db = nieuweDb()
        assertEquals(1, Backup.terug(ctx, db, ByteArrayInputStream(zip)))
        val f = db.alle().single()
        assertEquals(90, f.ml)
        assertEquals("moedermelk", f.kant)
        assertNull(f.tekst)
    }
}
