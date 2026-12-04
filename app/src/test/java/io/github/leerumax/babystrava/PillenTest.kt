package io.github.leerumax.babystrava

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PillenTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: Db
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)

    private fun om(uur: Int, min: Int, dag: Long = 0): Long =
        LocalDate.of(2027, 1, 12).plusDays(dag).atTime(uur, min).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Before
    fun zetOp() {
        Db.naWijziging = null
        db = Db(ctx, "p-${System.nanoTime()}.db").apply { set("naam", "Sam") }
        nm.cancelAll()
    }

    private fun MutableList<Ev>.tikOp(soort: String, kant: String, t: Long) {
        tik(this, soort, kant, t, null).forEach { n -> removeAll { it.id == n.id }; add(n) }
    }

    private fun tekst(n: Notification) = n.extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    private fun pil(soort: String, t: Long, weg: Boolean = false, wie: String? = "Sam") = Ev("pil-$soort-$t", T.PIL, t, kant = soort, weg = weg, wie = wie)
    private fun creme(id: String, t: Long, wie: String? = "Sam") = Ev(id, T.CREME, t, wie = wie)

    @Test
    fun allePillenMoetenVandaagAf() {
        val nu = om(10, 0)
        assertEquals(3, Pillen.open(emptyList(), nu).size)
        val evs = listOf(pil("borst", om(9, 30)), pil("omega", om(9, 31)))
        assertEquals(listOf("zwanger"), Pillen.open(evs, nu).map { it.sleutel })
        assertFalse(Pillen.klaar(evs, nu))
        // Gisteren telt niet, en een weggehaalde regel ook niet.
        val oud = listOf(pil("borst", om(9, 30, -1)), pil("omega", om(9, 30, -1)), pil("zwanger", om(9, 30, -1)))
        assertEquals(3, Pillen.open(oud, nu).size)
        assertEquals(1, Pillen.open(evs + pil("zwanger", om(9, 40), weg = true), nu).size)
        assertTrue(Pillen.klaar(evs + pil("zwanger", om(9, 40)), nu))
    }

    @Test
    fun afvinkenEnUitvinkenInHetLogboek() {
        db.set("naam", "Sam")
        val nu = om(10, 0)
        Pillen.zet(db, db.alle(), "omega", true, nu)
        Pillen.zet(db, db.alle(), "omega", true, nu + MIN) // twee keer tikken maakt er niet twee van
        assertEquals(1, db.alle().count { it.type == T.PIL })
        assertTrue(Pillen.genomen(db.alle(), "omega", nu))
        Pillen.zet(db, db.alle(), "omega", false, nu)
        assertFalse(Pillen.genomen(db.alle(), "omega", nu))
        Pillen.alleGenomen(db, db.alle(), nu)
        assertTrue(Pillen.klaar(db.alle(), nu))
        assertEquals(3, db.alle().count { it.type == T.PIL })
        assertEquals("Sam", db.alle().first { it.type == T.PIL }.wie)
    }

    @Test
    fun cremeNaDeBorstvoedingTotGesmeerd() {
        val evs = mutableListOf<Ev>()
        evs.tikOp(T.BORST, "L", om(9, 0))
        assertNull("kant loopt nog", Pillen.cremeOpen(evs, om(9, 10)))
        evs.tikOp(T.BORST, "L", om(9, 15)) // stop
        assertEquals(om(9, 15), Pillen.cremeOpen(evs, om(9, 20)))
        assertEquals("blijft open tot gesmeerd, ook uren later", om(9, 15), Pillen.cremeOpen(evs, om(11, 0)))
        assertNull("na 3 uur laten we het los", Pillen.cremeOpen(evs, om(12, 16)))
        assertNull("gesmeerd na de voeding", Pillen.cremeOpen(evs + Ev("c1", T.CREME, om(9, 17)), om(9, 20)))
        assertEquals("gesmeerd vóór de voeding telt niet", om(9, 15), Pillen.cremeOpen(evs + Ev("c0", T.CREME, om(8, 0)), om(9, 20)))
        assertEquals("weggehaalde regel telt niet", om(9, 15), Pillen.cremeOpen(evs + Ev("c2", T.CREME, om(9, 17), weg = true), om(9, 20)))
        // Een fles is geen borstvoeding.
        assertNull(Pillen.cremeOpen(listOf(Ev("f", T.FLES, om(9, 0), ml = 90)), om(9, 20)))
    }

    @Test
    fun cremeDoelVanZesPerDag() {
        val evs = mutableListOf<Ev>()
        evs.tikOp(T.BORST, "L", om(20, 0)); evs.tikOp(T.BORST, "L", om(20, 10))
        val zes = (0 until 6).map { Ev("c$it", T.CREME, om(7, it)) }
        assertEquals(6, Pillen.cremeAantal(zes, om(20, 15)))
        assertNull("doel gehaald: geen seintje meer", Pillen.cremeOpen(evs + zes, om(20, 15)))
        assertEquals(om(20, 10), Pillen.cremeOpen(evs + zes.take(5), om(20, 15)))
        assertEquals("gisteren telt niet mee", 0, Pillen.cremeAantal(zes, om(20, 15, 1)))
    }

    @Test
    fun seintjeVoorPillenBlijftStaanTotAllesAfIs() {
        db.set("pil.aan", "1")
        // Voor 09:00 nog niets, en het volgende moment is 09:00.
        assertEquals(om(9, 0), Pillen.controleer(ctx, db, emptyList(), om(8, 0)))
        assertNull(shadowOf(nm).getNotification(Pillen.ID_PIL))
        // Om 10:00 staat het er, vast (niet weg te vegen) en met een knop; over een half uur opnieuw kijken.
        assertEquals(om(10, 30), Pillen.controleer(ctx, db, emptyList(), om(10, 0)))
        val n = shadowOf(nm).getNotification(Pillen.ID_PIL)
        assertNotNull(n)
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(1, n.actions.size)
        assertEquals("Alles genomen ✓", n.actions[0].title.toString())
        assertTrue(tekst(n).contains("Omega-3 visolie"))
        // Twee van de drie af: seintje blijft en noemt alleen de rest.
        val twee = listOf(pil("borst", om(10, 5)), pil("omega", om(10, 6)))
        Pillen.controleer(ctx, db, twee, om(10, 10))
        assertEquals("Nog te nemen: Zwangerschapspillen.", tekst(shadowOf(nm).getNotification(Pillen.ID_PIL)))
        // Alles af: weg, en morgen om 09:00 weer.
        val klaar = twee + pil("zwanger", om(10, 11))
        assertEquals(om(9, 0, 1), Pillen.controleer(ctx, db, klaar, om(10, 12)))
        assertNull(shadowOf(nm).getNotification(Pillen.ID_PIL))
    }

    @Test
    fun seintjeVoorCremeMetKnopEnTelling() {
        db.set("pil.aan", "1")
        val evs = mutableListOf<Ev>()
        evs.tikOp(T.BORST, "R", om(13, 0)); evs.tikOp(T.BORST, "R", om(13, 12))
        Pillen.controleer(ctx, db, evs, om(13, 15))
        val n = shadowOf(nm).getNotification(Pillen.ID_CREME)
        assertNotNull(n)
        assertTrue(n.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals("Gesmeerd ✓", n.actions[0].title.toString())
        assertTrue(tekst(n).contains("0 van 6"))
        Pillen.controleer(ctx, db, evs + creme("c", om(13, 16)), om(13, 17))
        assertNull(shadowOf(nm).getNotification(Pillen.ID_CREME))
    }

    @Test
    fun uitGeenSeintjesEnNietGevraagdBlijftStil() {
        assertFalse(Pillen.gevraagd(db))
        assertNull(Pillen.controleer(ctx, db, emptyList(), om(10, 0)))
        assertNull(shadowOf(nm).getNotification(Pillen.ID_PIL))
        db.set("pil.aan", "1"); Pillen.controleer(ctx, db, emptyList(), om(10, 0))
        assertNotNull(shadowOf(nm).getNotification(Pillen.ID_PIL))
        db.set("pil.aan", "0")
        assertTrue(Pillen.gevraagd(db))
        assertNull(Pillen.controleer(ctx, db, emptyList(), om(10, 1)))
        assertNull("uitzetten haalt een staand seintje weg", shadowOf(nm).getNotification(Pillen.ID_PIL))
    }

    @Test
    fun knopInHetSeintjeVinktAlleenAfWatNogOpenStaat() {
        Db.vergeet()
        val g = Db.get(ctx)
        g.set("pil.aan", "1")
        val nu = System.currentTimeMillis()
        Pillen.zet(g, g.alle(), "borst", true, nu)
        Wekker().onReceive(ctx, Intent(ctx, Wekker::class.java).setAction(Pillen.ACTIE_PILLEN))
        assertTrue(Pillen.klaar(g.alle(), System.currentTimeMillis()))
        assertEquals(3, g.alle().count { it.type == T.PIL })
        Wekker().onReceive(ctx, Intent(ctx, Wekker::class.java).setAction(Pillen.ACTIE_CREME))
        assertEquals(1, Pillen.cremeAantal(g.alle(), System.currentTimeMillis()))
        Db.vergeet()
    }

    @Test
    fun elkeGebruikerHeeftEigenVinkjes() {
        db.set("pil.aan", "1") // Sam
        val alex = listOf(pil("borst", om(9, 30), wie = "Alex"), pil("omega", om(9, 31), wie = "Alex"), pil("zwanger", om(9, 32), wie = "Alex"), creme("lc", om(9, 40), wie = "Alex"))
        assertEquals("niets van Alex telt voor Sam", 0, Pillen.mijn(db, alex).size)
        Pillen.controleer(ctx, db, alex, om(10, 0))
        assertNotNull("Sam krijgt het seintje ondanks Alex' vinkjes", shadowOf(nm).getNotification(Pillen.ID_PIL))
        // Op Alex' eigen telefoon tellen dezelfde regels wel.
        nm.cancelAll()
        val dbAlex = Db(ctx, "l-${System.nanoTime()}.db").apply { set("naam", "Alex"); set("pil.aan", "1") }
        assertTrue(Pillen.klaar(Pillen.mijn(dbAlex, alex), om(10, 0)))
        Pillen.controleer(ctx, dbAlex, alex, om(10, 0))
        assertNull(shadowOf(nm).getNotification(Pillen.ID_PIL))
        // Voeding van de partner telt wel mee voor het tepelcrème-seintje: borstvoedingen zijn gedeeld.
        val voeding = mutableListOf<Ev>().apply { tikOp(T.BORST, "L", om(9, 0)); tikOp(T.BORST, "L", om(9, 10)) }
        Pillen.controleer(ctx, db, voeding.map { it.copy(wie = "Alex") }, om(9, 20))
        assertNotNull(shadowOf(nm).getNotification(Pillen.ID_CREME))
    }

    @Test
    fun zonderNaamTeltAlleenDitToestel() {
        val zonder = Db(ctx, "z-${System.nanoTime()}.db")
        val eigen = Ev("e", T.PIL, om(9, 0), kant = "borst", dev = zonder.dev)
        val ander = Ev("a", T.PIL, om(9, 0), kant = "omega", dev = "ander-toestel")
        val genoemd = Ev("g", T.PIL, om(9, 0), kant = "zwanger", dev = zonder.dev, wie = "Alex")
        assertEquals(listOf("e"), Pillen.mijn(zonder, listOf(eigen, ander, genoemd)).map { it.id })
    }

    @Test
    fun perPilEnCremeUitTeZetten() {
        db.set("pil.aan", "1")
        db.set("pil.omega", "0")
        assertEquals(listOf("borst", "zwanger"), Pillen.welke(db).map { it.sleutel })
        val twee = listOf(pil("borst", om(10, 5)), pil("zwanger", om(10, 6)))
        Pillen.controleer(ctx, db, twee.take(1), om(10, 10))
        assertEquals("Nog te nemen: Zwangerschapspillen.", tekst(shadowOf(nm).getNotification(Pillen.ID_PIL)))
        Pillen.controleer(ctx, db, twee, om(10, 11))
        assertNull("omega hoeft niet, dus klaar na twee", shadowOf(nm).getNotification(Pillen.ID_PIL))
        assertTrue(Pillen.klaar(Pillen.mijn(db, twee), om(10, 11), Pillen.welke(db)))
        // Alles-genomen-knop vult alleen de pillen van deze gebruiker.
        Pillen.alleGenomen(db, Pillen.mijn(db, db.alle()), om(10, 12), Pillen.welke(db))
        assertEquals(setOf("borst", "zwanger"), db.alle().filter { it.type == T.PIL }.map { it.kant }.toSet())
        // Tepelcrème uit: geen seintje na een voeding.
        db.set("creme.aan", "0")
        val voeding = mutableListOf<Ev>().apply { tikOp(T.BORST, "L", om(11, 0)); tikOp(T.BORST, "L", om(11, 10)) }
        Pillen.controleer(ctx, db, voeding, om(11, 20))
        assertNull(shadowOf(nm).getNotification(Pillen.ID_CREME))
        db.set("creme.aan", null)
        Pillen.controleer(ctx, db, voeding, om(11, 20))
        assertNotNull(shadowOf(nm).getNotification(Pillen.ID_CREME))
    }

    @Test
    fun logboekregelsKrijgenEenNaam() {
        val e = pil("zwanger", om(9, 0))
        assertEquals("Zwangerschapspillen genomen", regel(e, null, "Sam", om(9, 1)).titel)
        assertEquals("van de partner met naam erbij", "Zwangerschapspillen genomen · Sam", regel(e, null, "Alex", om(9, 1)).titel)
        assertEquals("Tepelcrème gesmeerd", regel(Ev("c", T.CREME, om(9, 0)), null, null, om(9, 1)).titel)
    }
}
