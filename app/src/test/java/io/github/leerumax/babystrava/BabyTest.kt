package io.github.leerumax.babystrava

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class BabyTest {
    private val t0 = 1_800_000_000_000L

    /** Past tik() toe zoals de app: oude versie van een regel vervangen door de nieuwe. */
    private fun MutableList<Ev>.tikOp(soort: String, kant: String, t: Long) {
        tik(this, soort, kant, t, "Ouder A").forEach { n -> removeAll { it.id == n.id }; add(n) }
    }

    @Test
    fun borstEenKantTegelijkEnBegonEindigde() {
        val evs = mutableListOf<Ev>()
        evs.tikOp(T.BORST, "L", t0)
        evs.tikOp(T.BORST, "R", t0 + 10 * MIN) // wissel: L stopt
        val s = sessies(evs, T.BORST).single()
        assertEquals(1, s.lopend.size)
        assertEquals("R", s.loopt!!.kant)
        assertEquals(10 * MIN, s.ms("L", t0 + 15 * MIN))
        assertEquals(5 * MIN, s.ms("R", t0 + 15 * MIN))
        evs.tikOp(T.BORST, "R", t0 + 18 * MIN) // pauze
        val s2 = sessies(evs, T.BORST).single()
        assertNull(s2.loopt)
        assertEquals("L", s2.begon)
        assertEquals("R", s2.eindigde)
        assertEquals("R", volgendeKant(evs)) // beide kanten: begin waar je eindigde
    }

    @Test
    fun kolvenBeideTegelijkElkeKantLos() {
        val evs = mutableListOf<Ev>()
        evs.tikOp(T.KOLF, "L", t0)
        evs.tikOp(T.KOLF, "R", t0 + 1 * MIN) // L blijft lopen
        assertEquals(2, sessies(evs, T.KOLF).single().lopend.size)
        evs.tikOp(T.KOLF, "L", t0 + 12 * MIN) // L stopt eerst
        evs.tikOp(T.KOLF, "R", t0 + 14 * MIN) // R stopt als laatste
        val s = sessies(evs, T.KOLF).single()
        assertEquals("L", s.begon)
        assertEquals("R", s.eindigde)
        assertEquals(12 * MIN, s.ms("L", t0 + 20 * MIN))
        assertEquals(13 * MIN, s.ms("R", t0 + 20 * MIN))
        val dicht = klaar(s, t0 + 20 * MIN).single { it.id == s.ev.id }
        assertEquals(t0 + 14 * MIN, dicht.eind) // niets liep meer: einde = laatste stop
    }

    @Test
    fun vergetenKlaarWordtNieuweSessie() {
        val evs = mutableListOf<Ev>()
        evs.tikOp(T.BORST, "L", t0)
        evs.tikOp(T.BORST, "L", t0 + 15 * MIN) // pauze, daarna vergeten op Klaar te drukken
        evs.tikOp(T.BORST, "R", t0 + 3 * UUR)
        val ss = sessies(evs, T.BORST)
        assertEquals(2, ss.size)
        assertEquals(t0 + 15 * MIN, ss[0].ev.eind)
        assertEquals("L", volgendeKant(evs)) // alleen rechts gegeven: volgende keer links
    }

    @Test
    fun achterafInvullenEnAanpassen() {
        val evs = sessieUitInvoer(T.BORST, null, t0, 12, 8, "R", 0, 0).toMutableList()
        var s = sessies(evs, T.BORST).single()
        assertEquals("R", s.begon)
        assertEquals("L", s.eindigde)
        assertEquals(t0 + 20 * MIN, s.ev.eind)
        assertEquals(12 * MIN, s.ms("L", t0))
        // Aanpassen: alleen links, 15 min. Zelfde sessie, oude kanten weg.
        sessieUitInvoer(T.BORST, s, t0, 15, 0, "R", 0, 0).forEach { n -> evs.removeAll { it.id == n.id }; evs += n }
        s = sessies(evs, T.BORST).single()
        assertEquals(1, s.delen.size)
        assertEquals("L", s.begon)
        assertEquals("R", volgendeKant(evs))
        val k = sessieUitInvoer(T.KOLF, null, t0, 10, 10, "L", 60, 50).first()
        assertEquals(60, k.ml)
        assertEquals(50, k.ml2)
    }

    @Test
    fun klokMaaktHongerWaarschijnlijkerNaLangeTijd() {
        val p = floatArrayOf(0.3f, 0.3f, 0.2f, 0.1f, 0.1f)
        val kort = metKlok(p, klokFactor(10, 10))
        val lang = metKlok(p, klokFactor(200, 10))
        assertTrue(lang[0] > p[0] && kort[0] < p[0])
        assertTrue(kort[4] > p[4]) // vlak na de voeding: boertje
        assertEquals(1f, lang.sum(), 1e-5f)
        assertTrue(metKlok(p, klokFactor(60, 150))[1] > p[1]) // lang wakker: moe
    }

    @Test
    fun bewaartermijnen() {
        val v = Ev("v", T.VOORRAAD, t0, kant = "koelkast", sinds = t0)
        assertEquals(t0 + 3 * DAG, opTot(v))
        assertEquals(t0 + 5 * UUR + DAG, opTot(v.copy(kant = "ontdooid", sinds = t0 + 5 * UUR)))
        assertEquals(t0 + 14 * DAG, opTot(v.copy(kant = "vriesvak")))
    }

    @Test
    fun whoMediaanBijGeboorte() {
        assertEquals(3.3464f, lmsLijn(WFA_JONGEN, 0f)[0], 1e-3f)
        assertEquals(49.1477f, lmsLijn(LFA_MEISJE, 0f)[0], 1e-3f)
        val p97 = lmsLijn(WFA_MEISJE, 1.881f)
        assertTrue(p97[52] > lmsLijn(WFA_MEISJE, 0f)[52])
        assertEquals(53, p97.size)
    }

    @Test
    fun codeEnVersleuteling() {
        val c = Code.nieuw()
        assertNotNull(Code.schoon(c))
        assertEquals(Code.schoon(c), Code.schoon(c.lowercase().replace("-", " ")))
        assertNull(Code.schoon("ABC"))
        val k = Code.sleutel(c)
        val buf = ByteArrayOutputStream()
        Kanaal.stuur(DataOutputStream(buf), k, org.json.JSONObject().put("hoi", "daar"))
        assertEquals("daar", Kanaal.lees(DataInputStream(ByteArrayInputStream(buf.toByteArray())), k).getString("hoi"))
        val fout = runCatching { Kanaal.lees(DataInputStream(ByteArrayInputStream(buf.toByteArray())), Code.sleutel(Code.nieuw())) }
        assertTrue("verkeerde code mag niets lezen", fout.isFailure)
    }

    @Test
    fun inzichtNaVijfKeer() {
        val evs = (0 until 6).map { i -> Ev("h$i", T.HUIL, t0 - i * DAG, label = 3) } // elke dag zelfde uur
        assertTrue(inzichten(evs, t0 + MIN).any { it.contains("Krampjes") })
    }

    @Test
    fun sprongTeltVanafUitgerekendeDatum() {
        val geboren = t0
        val uitgerekend = t0 + 14 * DAG // twee weken te vroeg
        val baby = Ev(T.BABY, T.BABY, geboren, eind = uitgerekend)
        assertEquals(uitgerekend, sprongRef(baby))
        assertNull(sprongIn(sprongDag(baby, geboren + 35 * DAG))) // dag 21 na uitgerekend: rustig
        assertEquals(1, sprongIn(sprongDag(baby, uitgerekend + 35 * DAG))!!.nr)
        assertEquals(2, volgendeSprong(40)!!.nr)
        assertNull(volgendeSprong(600))
        assertEquals(geboren, sprongRef(baby.copy(eind = null)))
        assertTrue(SPRONGEN.zipWithNext().all { (a, b) -> a.tot < b.van })
        // Lastige fase sprong 1 = dag 32 t/m 38 (7 dagen, zoals het schema van Oei, ik groei!), daarna vaardigheden tot sprong 2.
        assertEquals(1, sprongIn(38)!!.nr)
        assertNull(sprongIn(39))
        assertTrue(SPRONGEN[0].vaardig(52))
        assertEquals(2, dezeSprong(53).nr)
        assertEquals("Lastige fase | nog 9 dagen", faseTekst(SPRONGEN[1], 58))
        assertTrue(FASEN.zipWithNext().all { (a, b) -> a.tot == b.van }) // doorlopend, zonder gaten
        assertEquals(3, FASEN.first { it.van == DRIE_H_VAN }.soort)
        assertEquals(35, ICONEN.first().first) // onweer sprong 1 op week 5
        // Signalen stapelen op: sprong 1 alleen huilen/dichtbij/slapen, nachtmerries pas vanaf sprong 6.
        assertEquals(3, signalenVan(SPRONGEN[0]).size)
        assertTrue(signalenVan(SPRONGEN[0]).none { it.second.contains("nachtmerries") })
        assertTrue(signalenVan(SPRONGEN[5]).any { it.second.contains("nachtmerries") })
        assertTrue(SPRONGEN.all { it.kunsten.size >= 8 })
    }

    @Test
    fun spelletjesPerSprong() {
        assertTrue(SPRONGEN.all { it.spel.size >= 5 && it.spel.toSet().size == it.spel.size })
        // Elk vinkje (signaal, vaardigheid, spelletje) heeft een eigen id: ze staan samen in één tabel.
        val ids = SPRONGEN.flatMap { s ->
            s.spel.indices.map { spelId(s, it) } + s.kunsten.indices.map { kunstId(s, it) } + signalenVan(s).map { signaalId(s, it.first) }
        }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals("spel.4.2", spelId(SPRONGEN[3], 2))
        // De eerste twee spelletjes per sprong stonden al in 0.8: hun nummer (en dus hun id) mag niet verschuiven.
        assertEquals("Kiekeboe met een doekje.", SPRONGEN[3].spel[1])
    }

    @Test
    fun leeftijdInWekenEnMaanden() {
        assertEquals("1 dag", leeftijd(1))
        assertEquals("4 weken en 1 dag", leeftijd(29))
        assertEquals("12 weken en 6 dagen", leeftijd(90))
        assertEquals("3 maanden", leeftijd(91)) // was "2 maanden" tot en met 0.8.2
        assertEquals("3 maanden en 1 week", leeftijd(100))
        assertEquals("3 maanden en 3 weken", leeftijd(121))
        assertEquals("4 maanden", leeftijd(122))
        assertEquals("6 maanden", leeftijd(183))
    }

    @Test
    fun vitamineAlGegevenVandaag() {
        val evs = listOf(Ev("v1", T.VITAMINE, t0, kant = "D"), Ev("v2", T.VITAMINE, t0 - DAG, kant = "K"))
        assertTrue(vitamineVandaag(evs, "D", t0 + MIN))
        assertTrue(!vitamineVandaag(evs, "K", t0 + MIN)) // gisteren telt niet
        assertTrue(!vitamineVandaag(evs.map { it.copy(weg = true) }, "D", t0 + MIN))
    }

    @Test
    fun fotoWordtVerkleindTotDeLangsteZijdePast() {
        assertEquals(1600 to 1200, Fotos.maat(4000, 3000, 1600))
        assertEquals(900 to 1600, Fotos.maat(2250, 4000, 1600))
        assertEquals(800 to 600, Fotos.maat(800, 600, 1600)) // kleiner blijft zoals het is
    }

    private fun om(uur: Int, min: Int): Long = java.time.LocalDate.of(2027, 1, 12).atTime(uur, min).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val kolfTijden = listOf(java.time.LocalTime.of(9, 0), java.time.LocalTime.of(12, 0))

    @Test
    fun kolfSeintjeNaVoeding() {
        val fles = Ev("f1", T.FLES, om(9, 5), ml = 90)
        // Fles om 9:05 → seintje om 9:15 (10 min later), met de tijd van de voeding in de tekst.
        val m = Herinneringen.kolfMomenten(listOf(fles), om(9, 6), kolfTijden, 10).single()
        assertEquals("kolf.f1", m.sleutel)
        assertEquals(om(9, 15), m.tijd)
        assertTrue(m.tekst.contains("9:05") || m.tekst.contains("09:05"))
        // Een voeding om 12:40 hoort bij 12:00 (binnen 90 min), een om 15:00 bij geen van beide.
        assertEquals(1, Herinneringen.kolfMomenten(listOf(Ev("f2", T.FLES, om(12, 40))), om(12, 41), kolfTijden, 10).size)
        assertTrue(Herinneringen.kolfMomenten(listOf(Ev("f3", T.FLES, om(15, 0))), om(15, 1), kolfTijden, 10).isEmpty())
        // Al gekolfd na (of vlak voor) de voeding: geen seintje; een oude kolfsessie van gisteren telt niet.
        assertTrue(Herinneringen.kolfMomenten(listOf(fles, Ev("k1", T.KOLF, om(9, 12))), om(9, 13), kolfTijden, 10).isEmpty())
        assertEquals(1, Herinneringen.kolfMomenten(listOf(fles, Ev("k0", T.KOLF, om(9, 12) - DAG)), om(9, 13), kolfTijden, 10).size)
        assertTrue(Herinneringen.kolfMomenten(listOf(fles.copy(weg = true)), om(9, 6), kolfTijden, 10).isEmpty())
        // Meer dan 2 uur te laat: niet meer melden (telefoon lang uit).
        assertTrue(Herinneringen.kolfMomenten(listOf(fles), om(11, 30), kolfTijden, 10).isEmpty())
    }

    @Test
    fun kolfSeintjeWachtOpBorstvoedingDieNogLoopt() {
        val evs = mutableListOf<Ev>()
        evs.tikOp(T.BORST, "L", om(9, 0))
        assertTrue(Herinneringen.kolfMomenten(evs, om(9, 10), kolfTijden, 10).isEmpty()) // links loopt nog
        evs.tikOp(T.BORST, "L", om(9, 20)) // stop links
        val m = Herinneringen.kolfMomenten(evs, om(9, 21), kolfTijden, 10).single()
        assertEquals(om(9, 30), m.tijd) // 10 min na het stoppen, ook zonder op Klaar te drukken
    }

    @Test
    fun tijdlijnStukkenLeidenNaarDeLijstVanDieSprong() {
        assertEquals(10, ONWEER.size); assertEquals(SPRONGEN.size, ONWEER.size); assertEquals(SPRONGEN.size, ZON.size)
        assertEquals(20, WEER.size)
        // Elk onweer ligt in de lastige fase van zijn sprong, elke zon in de vaardighedenfase ervan.
        WEER.forEach { w ->
            val s = SPRONGEN[w.sprong - 1]
            if (w.lijst == 0) assertTrue("onweer ${s.nr}", s.lastig(w.dag.toLong()) || w.dag >= s.van - 7 && w.dag < s.eind)
            else assertTrue("zon ${s.nr}", s.vaardig(w.dag.toLong()) || w.dag >= s.tot && w.dag < s.eind + 14)
        }
        // Elke gele periode opent de signalen van zijn sprong, elke groene de vaardigheden, rust en de drie H's niets.
        SPRONGEN.forEach { s ->
            assertEquals(s.nr to 0, FASEN.first { it.soort == 1 && it.van == s.van }.doel())
            assertEquals(s.nr to 1, FASEN.first { it.soort == 2 && it.van == s.tot }.doel())
        }
        assertNull(FASEN.first { it.soort == 0 }.doel())
        assertNull(FASEN.first { it.soort == 3 }.doel())
        // Een groen stuk na de drie H's hoort nog bij dezelfde sprong als het stuk ervoor.
        val h = FASEN.first { it.soort == 3 }; val na = FASEN.first { it.van == h.tot }
        assertEquals(FASEN.first { it.tot == h.van }.doel(), na.doel())
    }
}
