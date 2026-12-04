package io.github.leerumax.babystrava

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SlaapTest {
    private val dag = LocalDate.of(2026, 11, 25)
    private val inst = SlaapInst(7 * 60, 19 * 60)
    private val g6 = groepVoor(42)

    private fun t(u: Int, m: Int = 0, d: LocalDate = dag) = klokMs(d, u * 60 + m)
    private var n = 0
    private fun slaap(van: Long, tot: Long?) = Ev("s${n++}", T.SLAAP, van, eind = tot)
    private fun voeding(tijd: Long) = Ev("v${n++}", T.FLES, tijd, ml = 90, kant = "moedermelk")
    private fun nachtEnOchtend(op: Pair<Int, Int> = 7 to 0) = slaap(t(19, 0, dag.minusDays(1)), t(op.first, op.second))

    @Test
    fun groepenOpLeeftijd() {
        val naam = listOf(0L, 41L, 42L, 55L, 56L, 83L, 84L, 121L, 122L, 182L, 183L, 273L, 274L, 364L, 365L, 800L).map { groepVoor(it).naam }
        assertEquals(
            listOf("Tot 6 weken", "Tot 6 weken", "6–8 weken", "6–8 weken", "8–12 weken", "8–12 weken", "3–4 maanden", "3–4 maanden",
                "4–6 maanden", "4–6 maanden", "6–9 maanden", "6–9 maanden", "9–12 maanden", "9–12 maanden", "Vanaf 12 maanden", "Vanaf 12 maanden"),
            naam,
        )
        assertEquals("Tot 6 weken", groepVoor(-5).naam)
    }

    @Test
    fun nachtEnDutjeUitelkaar() {
        assertTrue(isNacht(t(19, 0), inst))
        assertTrue(isNacht(t(18, 20), inst))
        assertTrue(isNacht(t(2, 10), inst))
        assertTrue(!isNacht(t(9, 30), inst))
        assertTrue(!isNacht(t(17, 0), inst))
        assertTrue(!isNacht(t(4, 45), inst))
    }

    /** Dezelfde dag als voorbeeld A van 6–8 weken: opstaan 7:00, dutjes van 1,5 u, bed 19:00. */
    @Test
    fun planOpMorgenLooptAlsVoorbeeldA() {
        val evs = listOf(nachtEnOchtend())
        val p = slaapPlan(evs, t(7, 5), inst, g6)
        val v = p.volgende!!
        assertEquals("dut", v.soort)
        assertEquals("08:30", klok(v.tijd))
        assertEquals("08:00", klok(v.vanaf))
        assertEquals("08:30", klok(v.uiterlijk))
        val duts = p.dag.filter { it.soort == "dut" && !it.gedaan }
        assertEquals(listOf("08:30", "12:00", "15:30"), duts.map { klok(it.tijd) })
        assertEquals("17:00", klok(duts.last().tot!!))
        assertEquals("19:00", klok(p.dag.first { it.soort == "bed" }.tijd))
        assertEquals("18:00", klok(p.dag.first { it.soort == "voed" && !it.gedaan }.tijd))
        assertEquals("22:30", klok(p.dag.first { it.soort == "droom" }.tijd))
    }

    @Test
    fun naEenDutjeSchuiftHetMee() {
        // Dutje 1 van 08:30 tot 09:30 (1 u): wakker om 09:30, dutje 2 na 2 u = 11:30.
        val evs = listOf(nachtEnOchtend(), slaap(t(8, 30), t(9, 30)))
        val p = slaapPlan(evs, t(9, 40), inst, g6)
        assertEquals("11:30", klok(p.volgende!!.tijd))
        assertEquals("11:30", klok(p.volgende!!.uiterlijk))
        // En de wakkertijd telt vanaf het wakker worden.
        assertEquals("09:30", klok(p.volgende!!.sinds!!))
    }

    @Test
    fun wakkerOm1630GeeftBed1830() {
        val evs = listOf(nachtEnOchtend(), slaap(t(8, 30), t(10, 0)), slaap(t(12, 0), t(13, 30)), slaap(t(14, 30), t(16, 30)))
        val p = slaapPlan(evs, t(16, 40), inst, g6)
        val v = p.volgende!!
        assertEquals("bed", v.soort)
        assertEquals("18:30", klok(v.tijd))
        assertTrue(v.tekst.contains("18:30"))
        assertTrue(p.dag.any { it.soort == "bed" && !it.gedaan && klok(it.tijd) == "18:30" })
    }

    @Test
    fun wakkerOm1700GaatNaarBed1900() {
        val evs = listOf(nachtEnOchtend(), slaap(t(8, 30), t(10, 0)), slaap(t(12, 0), t(13, 30)), slaap(t(15, 30), t(17, 0)))
        val v = slaapPlan(evs, t(17, 10), inst, g6).volgende!!
        assertEquals("bed", v.soort)
        assertEquals("19:00", klok(v.tijd))
        assertEquals("19:00", klok(v.uiterlijk))
        assertEquals("18:00", klok(v.vanaf))
    }

    @Test
    fun slaapjeMoetNa2UurWorden() {
        val evs = listOf(nachtEnOchtend(), slaap(t(8, 30), null))
        val v = slaapPlan(evs, t(8, 45), inst, g6).volgende!!
        assertEquals("wek", v.soort)
        assertEquals("10:30", klok(v.uiterlijk))
        assertTrue(v.tekst.contains("Korter dan 30 min"))
    }

    @Test
    fun droomvoedingAlsHijSlaapt() {
        val bed = slaap(t(19, 5), null)
        val p = slaapPlan(listOf(nachtEnOchtend(), bed, voeding(t(18, 40))), t(21, 0), inst, g6)
        assertTrue(p.nacht)
        assertEquals("droom", p.volgende!!.soort)
        assertEquals("22:30", klok(p.volgende!!.vanaf))
        assertEquals("23:30", klok(p.volgende!!.uiterlijk))
    }

    @Test
    fun naDeDroomvoedingOpAanvraag() {
        val bed = slaap(t(19, 5), t(22, 35))
        val evs = listOf(nachtEnOchtend(), bed, voeding(t(22, 40)))
        val p = slaapPlan(evs, t(23, 0), inst, g6)
        assertTrue(p.nacht)
        assertEquals("voed", p.volgende!!.soort)
        assertEquals("01:40", klok(p.volgende!!.tijd))
    }

    @Test
    fun zonderDroomvoedingBoven6Maanden() {
        val g = groepVoor(200)
        val p = slaapPlan(listOf(nachtEnOchtend(), slaap(t(19, 5), null)), t(21, 0), inst, g)
        assertTrue(p.nacht)
        assertEquals("voed", p.volgende!!.soort)
    }

    @Test
    fun voorEenDagMetHetEersteWakker() {
        // Nog niets gelogd, 's ochtends na de ingestelde opstaantijd: telt vanaf 7:00.
        val p = slaapPlan(emptyList(), t(7, 30), inst, g6)
        assertTrue(p.opstaanIngesteld)
        assertEquals("08:30", klok(p.volgende!!.tijd))
    }

    @Test
    fun tot6WeekenAlleenHetVolgendeDutje() {
        val g = groepVoor(20)
        val p = slaapPlan(listOf(nachtEnOchtend()), t(7, 10), inst, g)
        assertEquals("dut", p.volgende!!.soort)
        assertEquals("08:15", klok(p.volgende!!.uiterlijk))
        assertTrue(p.dag.none { it.soort == "bed" && !it.gedaan })
    }

    @Test
    fun vanaf12MaandenGeenBerekening() {
        val p = slaapPlan(listOf(nachtEnOchtend()), t(8, 0), inst, groepVoor(400))
        assertNull(p.volgende)
    }

    @Test
    fun beoordelingTeLangWakker() {
        // 150 min wakker voor dutje 1 (grens 90) en een dutje van 20 min.
        val evs = listOf(nachtEnOchtend(), slaap(t(9, 30), t(9, 50)))
        val o = beoordeel(evs, t(10, 0), inst, g6)
        assertTrue(o.any { it.niveau == 2 && it.tekst.contains("max 1 u 30") })
        assertTrue(o.any { it.niveau == 1 && it.tekst.contains("korter dan 30 min") })
        assertEquals("Bijsturen", oordeelKop(o))
    }

    @Test
    fun beoordelingOpSchema() {
        val evs = listOf(
            nachtEnOchtend(), slaap(t(8, 30), t(10, 0)), slaap(t(12, 0), t(13, 30)), slaap(t(15, 30), t(17, 0)),
            voeding(t(18, 40)), slaap(t(19, 0), null),
        )
        val o = beoordeel(evs, t(19, 30), inst, g6)
        assertEquals("Op schema", oordeelKop(o))
        assertTrue(o.any { it.tekst.startsWith("Wakkertijden binnen de regel") })
        assertTrue(o.any { it.tekst.startsWith("Naar bed om 19:00") })
    }

    @Test
    fun geenBedtijdvoedingWordtGemeld() {
        val evs = listOf(nachtEnOchtend(), slaap(t(8, 30), t(10, 0)), slaap(t(19, 0), null))
        val o = beoordeel(evs, t(19, 30), inst, g6)
        assertTrue(o.any { it.tekst.contains("Geen voeding rond bedtijd") })
    }

    @Test
    fun weekTelt() {
        val evs = listOf(
            slaap(t(19, 0, dag.minusDays(1)), t(7, 0)), slaap(t(8, 30), t(10, 0)), slaap(t(12, 0), t(13, 0)), voeding(t(8, 0)), voeding(t(11, 0)),
        )
        val w = weekStats(evs, t(14, 0), inst)
        val vandaag = w.last()
        assertEquals(dag, vandaag.dag)
        assertEquals(2, vandaag.dutten)
        assertEquals(150L, vandaag.dutMin)
        assertEquals(2, vandaag.voedingen)
        assertEquals(7 * 60, vandaag.opstaan)
        val gisteren = w[w.size - 2]
        assertEquals(19 * 60, gisteren.bed)
        assertEquals(12 * 60L, gisteren.langsteNacht)
    }

    @Test
    fun standaardTijdenEnKapotteInstelling() {
        val i = parseSlaapInst(null)
        assertEquals(7 * 60, i.op); assertEquals(20 * 60, i.bed); assertEquals(3, i.type)
        val j = parseSlaapInst("06:30|19:00|2")
        assertEquals(6 * 60 + 30, j.op); assertEquals(19 * 60, j.bed); assertEquals(2, j.type)
        assertEquals(3, parseSlaapInst("07:00|20:00|9").type)
        assertEquals(20 * 60, parseSlaapInst("kapot").bed)
    }

    @Test
    fun bed2000PastErgensIn() {
        val i = SlaapInst(7 * 60, 20 * 60)
        val p = slaapPlan(listOf(nachtEnOchtend()), t(7, 5), i, g6)
        val duts = p.dag.filter { it.soort == "dut" && !it.gedaan }
        assertEquals(listOf("08:30", "12:20", "16:10"), duts.map { klok(it.tijd) })
        assertEquals("18:00", klok(duts.last().tot!!))
        assertEquals("20:00", klok(p.dag.first { it.soort == "bed" }.tijd))
        assertEquals("19:00", klok(p.dag.first { it.soort == "voed" && !it.gedaan }.tijd))
    }

    @Test
    fun vasteKlokSchema2() {
        val i = SlaapInst(7 * 60, 19 * 60, 2)
        val g = groepVoor(100)
        val p = slaapPlan(listOf(nachtEnOchtend()), t(7, 10), i, g)
        assertEquals("09:30", klok(p.volgende!!.tijd))
        assertEquals("09:15", klok(p.volgende!!.vanaf))
        assertEquals("09:45", klok(p.volgende!!.uiterlijk))
        assertEquals(listOf("09:30", "14:30"), p.dag.filter { it.soort == "dut" && !it.gedaan }.map { klok(it.tijd) })
        assertTrue(p.dag.any { it.soort == "droom" })
    }

    @Test
    fun vroegBedSchema1() {
        val i = SlaapInst(7 * 60, 18 * 60, 1)
        val p = slaapPlan(listOf(nachtEnOchtend()), t(7, 10), i, groepVoor(100))
        assertEquals(listOf("09:00", "13:00"), p.dag.filter { it.soort == "dut" && !it.gedaan }.map { klok(it.tijd) })
        assertTrue(p.dag.none { it.soort == "droom" })
        val nacht = slaapPlan(listOf(nachtEnOchtend(), slaap(t(18, 5), null)), t(21, 0), i, groepVoor(100))
        assertEquals("voed", nacht.volgende!!.soort)
    }

    @Test
    fun klokSchemaWachtOpWakkertijdBinnen3Maanden() {
        val i = SlaapInst(7 * 60, 19 * 60, 2)
        val p = slaapPlan(listOf(nachtEnOchtend()), t(7, 5), i, g6)
        assertEquals("08:30", klok(p.volgende!!.tijd))
        assertNull(klokSlots(i, g6, dag))
    }

    @Test
    fun klokAfwijkingWordtGemeld() {
        val i = SlaapInst(7 * 60, 19 * 60, 2)
        val o = beoordeel(listOf(nachtEnOchtend(), slaap(t(10, 30), t(11, 30))), t(11, 40), i, groepVoor(100))
        assertTrue(o.any { it.niveau == 1 && it.tekst.contains("vast: 09:30") })
    }

    @Test
    fun schemaTeksten1En2() {
        assertEquals(listOf(1, 2), SCHEMA_TEKSTEN.map { it.type })
        assertTrue(SCHEMA_TEKSTEN.all { it.werkt.isNotEmpty() && it.dagen.isNotEmpty() && it.rijen.isNotEmpty() })
        assertEquals(listOf(3, 2, 1), METHODEN.map { it.type })
    }

    private fun seintjes(evs: List<Ev>, nu: Long, inst: SlaapInst, dagen: Long = 42): List<Herinneringen.Moment> {
        // Alleen de rekenkant (zonder Db): zelfde regels als Slaapseintjes.momenten.
        return Slaapseintjes.momentenVan(evs, nu, inst, groepVoor(dagen))
    }

    @Test
    fun seintjesDeHeleDag() {
        val i = SlaapInst(7 * 60, 20 * 60)
        val s = seintjes(emptyList(), t(6, 0), i)
        assertTrue(s.any { it.sleutel.startsWith("op.") && klok(it.tijd) == "07:00" })
        assertTrue(s.any { it.sleutel.startsWith("routine.") && klok(it.tijd) == "19:00" })
        assertTrue(s.any { it.sleutel.startsWith("bed.") && klok(it.tijd) == "20:00" })
        assertTrue(s.any { it.sleutel.startsWith("droom.") && klok(it.tijd) == "22:30" })
        assertTrue(s.all { it.kanaal == Slaapseintjes.KANAAL })
    }

    @Test
    fun seintjeVoorHetVolgendeSlaapje() {
        val i = SlaapInst(7 * 60, 19 * 60)
        val s = seintjes(listOf(nachtEnOchtend(), slaap(t(8, 30), t(9, 30))), t(9, 40), i)
        val w = s.first { it.sleutel.startsWith("wakker.") }
        assertEquals("11:00", klok(w.tijd))
        assertEquals("Bijna slaaptijd", w.titel)
    }

    @Test
    fun oudeSeintjesVallenWeg() {
        val s = seintjes(listOf(nachtEnOchtend()), t(15, 0), SlaapInst(7 * 60, 19 * 60))
        assertTrue(s.none { it.sleutel.startsWith("op.") })
    }

    @Test
    fun vasteKlokGeeftEenSeintjePerSlaapje() {
        val i = SlaapInst(7 * 60, 19 * 60, 2)
        val s = seintjes(listOf(nachtEnOchtend()), t(7, 10), i, dagen = 100)
        assertEquals(listOf("09:15", "14:15"), s.filter { it.sleutel.startsWith("slot.") }.map { klok(it.tijd) })
    }

    @Test
    fun geenDroomseintjeAlsHijAlGevoedIs() {
        val i = SlaapInst(7 * 60, 20 * 60)
        val s = seintjes(listOf(nachtEnOchtend(), slaap(t(20, 0), null), voeding(t(22, 0))), t(22, 10), i)
        assertTrue(s.none { it.sleutel.startsWith("droom.") })
        val s2 = seintjes(listOf(nachtEnOchtend(), slaap(t(20, 0), null)), t(22, 10), SlaapInst(7 * 60, 20 * 60, 1))
        assertTrue(s2.none { it.sleutel.startsWith("droom.") })
    }

    private fun borst(start: Long, min: Int): List<Ev> {
        val id = "b${n++}"
        return listOf(Ev(id, T.BORST, start, eind = start + min * MIN), Ev("d${n++}", T.deel(T.BORST), start, eind = start + min * MIN, kant = "L", sessie = id))
    }

    private fun fles(tijd: Long, ml: Int) = Ev("f${n++}", T.FLES, tijd, ml = ml, kant = "moedermelk")

    @Test
    fun borstEnFlesOvergedagUitHetLogboek() {
        val evs = borst(t(8, 0), 12) + fles(t(10, 0), 90) + fles(t(14, 0), 110) + fles(t(22, 45, dag.minusDays(1)), 70)
        val r = overdagVoedingen(evs, t(15, 0))
        assertEquals(1, r.borstN); assertEquals(12, r.borstMin)
        assertEquals(2, r.flesN); assertEquals(100, r.flesMl)
    }

    @Test
    fun droomvoedingViaFlesBorstOfAuto() {
        val auto = SlaapInst(7 * 60, 20 * 60)
        val nu = t(12, 0)
        assertEquals("fles", droomVia(emptyList(), nu, auto))
        assertEquals("fles", droomVia(listOf(fles(t(22, 45, dag.minusDays(1)), 80)), nu, auto))
        val borstNachten = borst(t(22, 50, dag.minusDays(1)), 10) + borst(t(23, 0, dag.minusDays(2)), 10)
        assertEquals("borst", droomVia(borstNachten, nu, auto))
        assertEquals("fles", droomVia(borstNachten, nu, SlaapInst(7 * 60, 20 * 60, 3, true, "fles")))
        // Overdag telt niet mee voor de droomvoeding.
        assertEquals("fles", droomVia(borst(t(10, 0), 10), nu, auto))
        val tekst = droomTekst(listOf(fles(t(22, 45, dag.minusDays(1)), 80), fles(t(22, 40, dag.minusDays(2)), 100)), nu, auto)
        assertTrue(tekst.startsWith("Met de fles.") && tekst.contains("±90 ml"))
    }

    @Test
    fun voedingenUitZetten() {
        val uit = SlaapInst(7 * 60, 19 * 60, 3, false)
        val evs = listOf(nachtEnOchtend(), slaap(t(8, 30), t(10, 0)), voeding(t(8, 0)), slaap(t(19, 0), null))
        val p = slaapPlan(evs, t(19, 30), uit, g6)
        assertTrue(p.dag.none { it.soort == "voed" && it.gedaan })
        assertTrue(beoordeel(evs, t(19, 30), uit, g6).none { it.tekst.contains("voeding") })
        // De droomvoeding wordt dan altijd herinnerd, ook als er een voeding gelogd is.
        val s = seintjes(listOf(nachtEnOchtend(), slaap(t(19, 5), null), voeding(t(22, 0))), t(22, 10), uit)
        assertTrue(s.any { it.sleutel.startsWith("droom.") })
        val aan = seintjes(listOf(nachtEnOchtend(), slaap(t(19, 5), null), voeding(t(22, 0))), t(22, 10), SlaapInst(7 * 60, 19 * 60))
        assertTrue(aan.none { it.sleutel.startsWith("droom.") })
    }

    @Test
    fun droomseintjeNoemtFlesOfBorst() {
        val i = SlaapInst(7 * 60, 20 * 60)
        assertTrue(seintjes(emptyList(), t(21, 0), i).first { it.sleutel.startsWith("droom.") }.tekst.contains("de fles"))
        val b = borst(t(22, 50, dag.minusDays(1)), 10)
        assertTrue(seintjes(b, t(21, 0), i).first { it.sleutel.startsWith("droom.") }.tekst.contains("de borst"))
    }

    @Test
    fun tekstenZijnGoedAangekomen() {
        assertEquals(8, GROEPEN.size)
        assertNotNull(SLAAP_TEKSTEN.firstOrNull { it.sleutel == "w6-8" }?.voorbeelden?.firstOrNull { it.kop.startsWith("3 dutjes, samen 4,5 u · bed 19:00") })
        assertTrue(SLAAP_TEKSTEN.all { it.regels.isNotEmpty() })
        assertEquals("08:30–10:00", SLAAP_TEKSTEN[0].voorbeelden[0].stappen[1].tijd)
    }

    @Test
    fun vetParser() {
        val s = vet("Max **±2 u** wakker")
        assertEquals("Max ±2 u wakker", s.text)
        assertEquals(1, s.spanStyles.size)
    }

    @Test
    fun slaapTikSluitAlleenDeLaatsteSlaap() {
        val oudOpen = slaap(t(2), null)
        val dicht = slaap(t(3), t(6, 27))
        val nieuw = slaapTik(listOf(oudOpen, dicht), t(6, 28))
        assertNull(nieuw.eind) // nieuwe slaap, de oude open regel blijft met rust
        assertTrue(nieuw.id != oudOpen.id && nieuw.id != dicht.id)
        val dicht2 = slaapTik(listOf(dicht, nieuw), t(7, 0))
        assertEquals(nieuw.id, dicht2.id)
        assertEquals(t(7, 0), dicht2.eind)
    }

    // ---- voedingsklok (schema 2): gerekend uit jullie dag en de leeftijd ----

    private val i2 = SlaapInst(7 * 60, 20 * 60, 2)
    private fun klokTijden(i: SlaapInst, dagen: Long?, fles: Boolean = false) = voedStappen(emptyList(), i, dagen, dag, fles)?.map { klok(it.tijd) }

    @Test
    fun voedklokUitJullieDagEnDeLeeftijd() {
        // 2–8 weken, borst: elke ±2,5 u, gelijk verdeeld tot de bedtijdvoeding (routine 19:00), dan de late voeding.
        assertEquals(listOf("07:00", "09:30", "11:45", "14:15", "16:30", "19:00", "22:30"), klokTijden(i2, 43))
        assertEquals(listOf("07:00", "10:00", "13:00", "16:00", "19:00", "22:30"), klokTijden(i2, 43, fles = true))
        // 8–12 weken en 3–4 maanden: borst om de 3 u, fles om de 4 u.
        assertEquals(listOf("07:00", "10:00", "13:00", "16:00", "19:00", "22:30"), klokTijden(i2, 60))
        assertEquals(listOf("07:00", "11:00", "15:00", "19:00", "22:30"), klokTijden(i2, 60, fles = true))
        assertEquals(listOf("07:00", "10:00", "13:00", "16:00", "19:00", "22:30"), klokTijden(i2, 90))
        // 4–6 maanden: om de 4 u.
        assertEquals(listOf("07:00", "11:00", "15:00", "19:00", "22:30"), klokTijden(i2, 150))
    }

    @Test
    fun voedklokVolgtOpstaanEnBed() {
        // Ochtendvoeding om 6:00 (jullie nu): de dagvoedingen schuiven mee, de bedtijdvoeding blijft bij de routine.
        assertEquals(listOf("06:00", "08:30", "11:15", "13:45", "16:30", "19:00", "22:30"), klokTijden(i2.copy(op = 6 * 60), 43))
        assertEquals(listOf("06:00", "09:15", "12:30", "15:45", "19:00", "22:30"), klokTijden(i2.copy(op = 6 * 60), 60))
        // Bed 19:00: routine en bedtijdvoeding 18:00.
        assertEquals(listOf("07:00", "09:45", "12:30", "15:15", "18:00", "22:30"), klokTijden(i2.copy(bed = 19 * 60), 60))
        // Late voeding is in te stellen (boek: schuiven in kwartieren).
        assertEquals(listOf("07:00", "10:00", "13:00", "16:00", "19:00", "23:00"), klokTijden(i2.copy(laat = 23 * 60), 60))
        assertEquals(listOf("07:00", "10:00", "13:00", "16:00", "19:00", "00:00"), klokTijden(i2.copy(laat = 24 * 60), 60))
    }

    @Test
    fun voedstappenKennenHunRol() {
        val s = voedStappen(emptyList(), i2, 150, dag)!!
        assertTrue(s.first().eerste)
        assertEquals("19:00", klok(s.first { it.bed }.tijd))
        assertTrue(s.last().laat)
        assertTrue(s.last().afbouw) // vanaf 4 mnd wordt de late voeding afgebouwd
        assertTrue(voedStappen(emptyList(), i2, 60, dag)!!.last().afbouw.not())
        assertEquals(1, s.count { it.eerste })
        assertEquals(1, s.count { it.bed })
    }

    @Test
    fun geenVoedklokBuitenSchema2OfZonderVoedingen() {
        assertNull(klokTijden(SlaapInst(7 * 60, 20 * 60, 3), 43)) // schema 3: op aanvraag, geen seintjes
        assertNull(klokTijden(SlaapInst(7 * 60, 20 * 60, 1), 43))
        assertNull(klokTijden(i2.copy(voed = false), 43)) // wie voedingen niet bijhoudt
        assertNull(klokTijden(i2, 10)) // vóór 2 weken
        assertNull(klokTijden(i2, 200)) // na ±6 maanden geven de boeken geen schema
        assertNull(klokTijden(i2, null))
    }

    @Test
    fun voedingKoppeltAanDeDichtstbijzijndeTijd() {
        val feeds = listOf(voeding(t(7, 5)), voeding(t(10, 20)), voeding(t(8, 30)), voeding(t(16, 0)))
        val s = voedStappen(feeds, i2, 60, dag)!!
        assertEquals(listOf(true, true, false, true, false, false), s.map { it.gedaan })
        // Elke voeding telt maar voor één tijd; 8:30 hoort bij niets.
        assertEquals(t(10, 20), s[1].gevoed)
    }

    @Test
    fun flesOverdagAlsDeMeesteVoedingenFlesZijn() {
        val nu = t(11, 30)
        assertTrue(flesOverdag(listOf(voeding(t(7, 5))), nu)) // voeding() is een fles
        assertTrue(flesOverdag(listOf(fles(t(7, 5), 90), fles(t(10, 0), 90)), nu))
        assertFalse(flesOverdag(borst(t(7, 5), 15) + fles(t(10, 0), 90), nu))
        // Het plan neemt de afstanden van de fles.
        val p = slaapPlan(listOf(nachtEnOchtend(), fles(t(7, 5), 90), fles(t(10, 0), 90)), nu, i2, groepVoor(60), dagen = 60)
        assertEquals(listOf("07:00", "11:00", "15:00", "19:00", "22:30"), p.voed!!.map { klok(it.tijd) })
    }

    @Test
    fun planBijVoedklokHeeftGeenLosseDroomvoeding() {
        val p = slaapPlan(listOf(nachtEnOchtend()) + borst(t(7, 5), 15), t(9, 30), i2, groepVoor(60), dagen = 60)
        assertTrue(p.voed!!.first().gedaan)
        assertTrue(p.dag.any { it.soort == "klok" && klok(it.tijd) == "10:00" })
        assertTrue(p.dag.any { it.soort == "klok" && it.tekst == "Late voeding" })
        assertTrue(p.dag.none { it.soort == "droom" })
        // De bedtijdvoeding is het begin van de routine, geen aparte regel.
        assertEquals("Bedtijdroutine · voeden", p.dag.first { it.tekst.startsWith("Bedtijdroutine") }.tekst)
        assertTrue(p.dag.none { it.soort == "klok" && klok(it.tijd) == "19:00" })
        // Zonder leeftijd (of schema 3) blijft alles zoals het was: droomvoeding en bedtijdvoeding.
        val oud = slaapPlan(listOf(nachtEnOchtend()) + borst(t(7, 5), 15), t(9, 30), i2, groepVoor(60))
        assertNull(oud.voed)
        assertTrue(oud.dag.any { it.soort == "droom" })
        assertNull(slaapPlan(listOf(nachtEnOchtend()), t(9, 30), SlaapInst(7 * 60, 20 * 60, 3), groepVoor(60), dagen = 60).voed)
    }

    @Test
    fun inDeNachtIsDeVolgendeDeLateVoeding() {
        val evs = listOf(nachtEnOchtend(), voeding(t(19, 5)), slaap(t(20, 10), null))
        val v = slaapPlan(evs, t(21, 0), i2, groepVoor(60), dagen = 60).volgende!!
        assertEquals("Late voeding", v.titel)
        assertEquals("22:30", klok(v.tijd))
        // Na de late voeding: geen klok meer tot de ochtend.
        val klaar = slaapPlan(evs + voeding(t(22, 35)), t(23, 30), i2, groepVoor(60), dagen = 60).volgende!!
        assertEquals("nacht", klaar.soort)
    }

    private fun voedSeintjes(evs: List<Ev>, nu: Long, inst: SlaapInst, dagen: Long = 60) =
        Slaapseintjes.momentenVan(evs, nu, inst, groepVoor(dagen), dagen).filter { it.sleutel.startsWith("voed.") }

    @Test
    fun seintjePerVoedtijdBijSchema2() {
        val s = voedSeintjes(listOf(nachtEnOchtend()), t(6, 0), i2)
        // De ochtendvoeding is het Goedemorgen-seintje en de bedtijdvoeding het begin van de routine.
        assertEquals(listOf("10:00", "13:00", "16:00", "22:30"), s.map { klok(it.tijd) })
        assertEquals("Late voeding 22:30", s.last().titel)
        assertTrue(s.first().tekst.contains("Honger gaat voor de klok"))
        val alle = Slaapseintjes.momentenVan(listOf(nachtEnOchtend()), t(6, 0), i2, groepVoor(60), 60)
        assertTrue(alle.none { it.sleutel.startsWith("droom.") }) // geen losse droomvoeding naast de late voeding
        assertTrue(alle.first { it.sleutel.startsWith("routine.") }.tekst.startsWith("Eerst voeden"))
    }

    @Test
    fun geenVoedseintjeBijSchema3OfVoedingenUit() {
        assertTrue(voedSeintjes(listOf(nachtEnOchtend()), t(6, 0), SlaapInst(7 * 60, 20 * 60, 3)).isEmpty())
        assertTrue(voedSeintjes(listOf(nachtEnOchtend()), t(6, 0), i2.copy(voed = false)).isEmpty())
        // Schema 3 houdt zijn droomvoeding en bedtijdvoeding.
        assertTrue(Slaapseintjes.momentenVan(listOf(nachtEnOchtend()), t(6, 0), SlaapInst(7 * 60, 20 * 60, 3), groepVoor(60), 60).any { it.sleutel.startsWith("droom.") })
    }

    @Test
    fun geenVoedseintjeAlsHijAlGevoedIs() {
        val s = voedSeintjes(listOf(nachtEnOchtend()) + borst(t(10, 5), 15), t(10, 10), i2)
        assertTrue(s.none { klok(it.tijd) == "10:00" })
        assertTrue(s.any { klok(it.tijd) == "13:00" })
    }

    @Test
    fun oordeelBijVoedklokZegtWatMist() {
        val evs = listOf(nachtEnOchtend(), slaap(t(8, 30), t(9, 30))) + borst(t(7, 5), 15)
        val mist = beoordeel(evs, t(11, 30), i2, groepVoor(60), 60)
        assertTrue(mist.any { it.tekst.startsWith("Voeding niet gelogd: 10:00") })
        val goed = beoordeel(evs + borst(t(10, 10), 15), t(11, 30), i2, groepVoor(60), 60)
        assertTrue(goed.none { it.tekst.startsWith("Voeding niet gelogd") })
        assertTrue(goed.any { it.tekst.startsWith("Voedingen op de klok") })
        // Geen valse waarschuwing over een ontbrekende bedtijdvoeding: die zit in de klok.
        val bed = beoordeel(evs + borst(t(10, 10), 15) + slaap(t(20, 0), null), t(20, 30), i2, groepVoor(60), 60)
        assertTrue(bed.none { it.tekst.startsWith("Geen voeding rond bedtijd") })
    }

    @Test
    fun elkeLeeftijdHeeftBoekenOpgesomd() {
        assertEquals(listOf("2–8 weken", "8–12 weken", "3–4 maanden", "4–6 maanden"), VOEDKLOK.map { it.naam })
        assertTrue(VOEDKLOK.all { k -> k.boeken.any { it.first == "Buskruit" } && k.boeken.any { it.first == "AAP" } && k.fles.contains("ml") })
    }

    @Test
    fun lateVoedingBlijftInDeInstellingen() {
        assertEquals(1440, parseSlaapInst("07:00|20:00|2|24:00").laat)
        assertEquals(23 * 60 + 15, parseSlaapInst("07:00|20:00|2|23:15").laat)
        assertEquals(24 * 60 + 30, parseSlaapInst("07:00|20:00|2|24:30").laat)
        assertNull(parseSlaapInst("07:00|20:00|2").laat)
        assertNull(parseSlaapInst("07:00|20:00|2|08:00").laat) // onzin: overdag
        assertNull(parseSlaapInst("07:00|20:00|2|kapot").laat)
        assertEquals(2, parseSlaapInst("07:00|20:00|2|24:00").type)
    }
}
