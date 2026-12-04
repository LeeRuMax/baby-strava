package io.github.leerumax.babystrava

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Begin en einde van het onweer per sprong zelf aanpassen (1.0.0). Dagen tellen vanaf de uitgerekende datum. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SprongDatumTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val uitgerekend = LocalDate.of(2026, 10, 20)
    private val baby = Ev(T.BABY, T.BABY, uitgerekend.minusDays(3).ms(), eind = uitgerekend.ms(), tekst = "Finley")
    private fun dag(n: Int) = uitgerekend.plusDays(n.toLong()).ms()
    private fun aanpassing(nr: Int, begin: Int? = null, einde: Int? = null) =
        Ev(sprongDatumId(nr), T.SPRONGDATUM, begin?.let { dag(it) } ?: 0, eind = einde?.let { dag(it) }, kant = nr.toString())

    @Test
    fun zonderAanpassingBlijftHetBoekschema() {
        assertSame(SPRONGEN, sprongenVan(baby, emptyList()))
        assertSame(SPRONGEN, sprongenVan(null, listOf(aanpassing(1, 35)))) // zonder baby geen uitgerekende datum om van te tellen
        assertSame(SPRONGEN, sprongenVan(baby, listOf(aanpassing(1, 35).copy(weg = true)))) // weggehaald = zoals het boek
        assertEquals(53, SPRONGEN[0].eind) // het einde van de vaardigheden van sprong 1 = het begin van sprong 2
    }

    @Test
    fun eenAnderBeginSchuiftHetEindeMeeMaarDeVolgendeSprongBlijftStaan() {
        val sp = sprongenVan(baby, listOf(aanpassing(3, begin = 85))) // boek: 81 t/m 87
        assertEquals(85, sp[2].van)
        assertEquals(92, sp[2].tot) // de lengte van het onweer uit het boek (7 dagen) gaat mee
        assertEquals(102, sp[2].eind) // sprong 4 begint nog op dag 102
        assertEquals(85, sp[1].eind) // de vaardigheden van sprong 2 lopen nu door tot sprong 3 begint
        assertEquals(SPRONGEN[3].van, sp[3].van)
        assertEquals("Lastige fase | nog 4 dagen", faseTekst(sp[2], 88))
        assertEquals(3, sprongIn(86, sp)!!.nr)
        assertEquals(3, sprongIn(83)!!.nr) // volgens het boek is dag 83 al onweer van sprong 3
        assertNull(sprongIn(83, sp)) // maar bij jullie begon het later
    }

    @Test
    fun eenEindeVanHetOnweerZetDeVaardighedenVast() {
        val sp = sprongenVan(baby, listOf(aanpassing(1, einde = 36))) // boek: onweer t/m dag 38
        assertEquals(32, sp[0].van)
        assertEquals(36, sp[0].tot)
        assertEquals(53, sp[0].eind)
        assertEquals("Vaardigheden | nog 17 dagen", faseTekst(sp[0], 36))
        assertTrue(sp[0].vaardig(36))
        assertFalse(sp[0].lastig(36))
        assertEquals(1, sprongIn(35, sp)!!.nr)
        assertNull(sprongIn(36, sp))
        assertEquals(1, dezeSprong(40, sp).nr)
    }

    @Test
    fun beginEnEindeSamen() {
        val sp = sprongenVan(baby, listOf(aanpassing(4, begin = 98, einde = 120)))
        assertEquals(98, sp[3].van)
        assertEquals(120, sp[3].tot)
        assertEquals(158, sp[3].eind)
        assertEquals(98, sp[2].eind)
    }

    @Test
    fun eenBeginInDeVorigeSprongWordtOpgeschoven() {
        val sp = sprongenVan(baby, listOf(aanpassing(2, begin = 30))) // sprong 1 loopt in het boek tot dag 39
        assertEquals(40, sp[1].van) // minstens een dag na het einde van sprong 1
        assertTrue(sp.zipWithNext().all { (a, b) -> a.tot < b.van })
        // een einde vóór het begin geeft toch nog een dag onweer
        val kort = sprongenVan(baby, listOf(aanpassing(1, begin = 40, einde = 35)))
        assertEquals(41, kort[0].tot)
    }

    @Test
    fun deTijdlijnBlijftDoorlopendMetAanpassingen() {
        val sp = sprongenVan(baby, listOf(aanpassing(1, 30, 50), aanpassing(5, einde = 170)))
        val f = fasenVan(sp)
        assertTrue(f.zipWithNext().all { (a, b) -> a.tot == b.van })
        assertEquals(3, f.first { it.van == DRIE_H_VAN }.soort) // de drie H's blijven op hun weken
        assertEquals(1 to 0, f.first { it.soort == 1 && it.van == 30 }.doel(sp))
        assertEquals(1 to 1, f.first { it.soort == 2 && it.van == 50 }.doel(sp))
        assertEquals(5 to 1, f.first { it.soort == 2 && it.van == 170 }.doel(sp))
    }

    @Test
    fun onweerEnZonSchuivenMeeEnBlijvenInHunFase() {
        assertSame(WEER, weerVan(SPRONGEN))
        val sp = sprongenVan(baby, listOf(aanpassing(3, begin = 85))) // onweer 85 t/m 91
        val w = weerVan(sp)
        assertEquals(20, w.size)
        val onweer = w.first { it.sprong == 3 && it.lijst == 0 }
        val zon = w.first { it.sprong == 3 && it.lijst == 1 }
        assertTrue("onweer ${onweer.dag}", onweer.dag in 85 until 92)
        assertTrue("zon ${zon.dag}", zon.dag in 92 until 102)
        // een sprong die niet is aangepast houdt zijn plek
        assertEquals(WEER.first { it.sprong == 5 && it.lijst == 0 }.dag, w.first { it.sprong == 5 && it.lijst == 0 }.dag)
    }

    @Test
    fun opslaanEnTerugNaarHetBoek() {
        Db.naWijziging = null
        val db = Db(ctx, "sd-${System.nanoTime()}.db")
        zetSprongDatum(db, db.alle(), 3, dag(85), null)
        val e = db.een("sd.3")!!
        assertEquals(T.SPRONGDATUM, e.type)
        assertEquals(dag(85), e.start)
        assertNull(e.eind)
        assertEquals(85, sprongenVan(baby, db.alle())[2].van)

        zetSprongDatum(db, db.alle(), 3, dag(85), dag(95))
        assertEquals(95, sprongenVan(baby, db.alle())[2].tot)

        zetSprongDatum(db, db.alle(), 3, null, null) // terug naar het boek
        assertSame(SPRONGEN, sprongenVan(baby, db.alle()))
        assertTrue(db.een("sd.3")!!.weg)

        zetSprongDatum(db, db.alle(), 3, dag(84), null) // daarna opnieuw instellen werkt weer
        assertEquals(84, sprongenVan(baby, db.alle())[2].van)
        assertFalse(db.een("sd.3")!!.weg)
    }

    @Test
    fun sprongDatumFoutLegtUitWaaromNiet() {
        val sp = SPRONGEN
        assertNull(sprongDatumFout(3, 85, null, sp))
        assertNull(sprongDatumFout(3, null, 101, sp))
        assertTrue(sprongDatumFout(3, 85, 85, sp)!!.contains("na het begin"))
        assertTrue(sprongDatumFout(3, 60, null, sp)!!.contains("sprong 2")) // sprong 2 loopt in het boek tot dag 66
        assertTrue(sprongDatumFout(3, null, 102, sp)!!.contains("sprong 4")) // sprong 4 begint op dag 102
        assertNotNull(sprongDatumFout(1, 0, null, sp))
    }

    @Test
    fun eenAangepasteDatumKomtAanBijDePartner() {
        Db.naWijziging = null
        val a = Db(ctx, "sda-${System.nanoTime()}.db")
        val b = Db(ctx, "sdb-${System.nanoTime()}.db")
        zetSprongDatum(a, a.alle(), 3, dag(85), dag(95))
        b.merge(a.sinds(0).first)
        val sp = sprongenVan(baby, b.alle())
        assertEquals(85, sp[2].van)
        assertEquals(95, sp[2].tot)
        // en weggehaald bij A verdwijnt het ook bij B
        zetSprongDatum(a, a.alle(), 3, null, null)
        b.merge(a.sinds(0).first)
        assertSame(SPRONGEN, sprongenVan(baby, b.alle()))
    }
}
