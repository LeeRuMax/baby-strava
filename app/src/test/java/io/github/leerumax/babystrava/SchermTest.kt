package io.github.leerumax.babystrava

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Geen echte test: rendert de schermen met voorbeeldgegevens naar build/schermen/ om ze te kunnen bekijken. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h1500dp-mdpi")
class SchermTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun voorbeeld(nacht: String): Db {
        Db.naWijziging = null
        val db = Db(rule.activity, "s-${System.nanoTime()}.db")
        val nu = System.currentTimeMillis()
        db.set("naam", "Ouder A"); db.set("meldingen.gevraagd", "1"); db.set("nacht", nacht)
        db.put(Ev(T.BABY, T.BABY, nu.dag().minusDays(17).ms(), tekst = "Baby", kant = "meisje"))
        val evs = mutableListOf<Ev>()
        fun op(rijen: List<Ev>) { rijen.forEach { n -> evs.removeAll { it.id == n.id }; evs += n } }
        op(tik(evs, T.BORST, "L", nu - 150 * MIN, "Ouder B")); op(tik(evs, T.BORST, "R", nu - 138 * MIN, "Ouder B"))
        op(klaar(sessies(evs, T.BORST).last(), nu - 129 * MIN))
        op(tik(evs, T.KOLF, "L", nu - 50 * MIN, null)); op(tik(evs, T.KOLF, "R", nu - 49 * MIN, null))
        op(tik(evs, T.KOLF, "L", nu - 35 * MIN, null)); op(tik(evs, T.KOLF, "R", nu - 33 * MIN, null))
        op(klaar(sessies(evs, T.KOLF).last(), nu - 33 * MIN).map { if (it.type == T.KOLF) it.copy(ml = 60, ml2 = 55) else it })
        evs += Ev(nieuwId(), T.VOORRAAD, nu - 33 * MIN, ml = 115, kant = "koelkast", sinds = nu - 33 * MIN)
        evs += Ev(nieuwId(), T.SLAAP, nu - 120 * MIN, eind = nu - 55 * MIN)
        evs += Ev(nieuwId(), T.LUIER, nu - 100 * MIN, kant = "nat", wie = "Ouder B")
        evs += Ev(nieuwId(), T.LUIER, nu - 90 * MIN, kant = "poep")
        evs += Ev(nieuwId(), T.VITAMINE, nu - 300 * MIN, kant = "D")
        evs += Ev(nieuwId(), T.FLES, nu - 400 * MIN, ml = 90, kant = "moedermelk")
        evs += Ev(nieuwId(), T.HUIL, nu - 20 * MIN, probs = floatArrayOf(.55f, .2f, .1f, .1f, .05f), tekst = "1 u 50 na de voeding")
        evs += Ev(nieuwId(), T.GROEI, nu.dag().minusDays(17).ms(), gram = 3400, cm = 50f)
        evs += Ev(nieuwId(), T.GROEI, nu.dag().minusDays(3).ms(), gram = 3950, cm = 53f)
        db.put(*evs.toTypedArray())
        return db
    }

    private fun foto(naam: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(bmp))
        File("build/schermen").apply { mkdirs() }.resolve("$naam.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Zoals [foto], maar met de dialogen en het blad onderin erbij: die hebben een eigen venster. */
    private fun fotoMetVensters(naam: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        for (w in android.view.inspector.WindowInspector.getGlobalWindowViews()) {
            val plek = IntArray(2).also { w.getLocationOnScreen(it) }
            c.save(); c.translate(plek[0].toFloat(), plek[1].toFloat()); w.draw(c); c.restore()
        }
        File("build/schermen").apply { mkdirs() }.resolve("$naam.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Foto's worden op een achtergronddraad ingelezen: even wachten tot ze er staan. */
    private fun wachtOpFotos() {
        repeat(3) { Thread.sleep(300); rule.waitForIdle() }
    }

    private fun plaatje(): Bitmap = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888).also { b ->
        val c = android.graphics.Canvas(b)
        c.drawColor(0xFFB7D3E8.toInt())
        val p = android.graphics.Paint().apply { color = 0xFFF2C48D.toInt() }
        c.drawCircle(600f, 450f, 280f, p)
        p.color = 0xFF3A3A3A.toInt()
        c.drawCircle(500f, 400f, 26f, p); c.drawCircle(700f, 400f, 26f, p)
    }

    /** Baby op dag 110 (lastige fase van sprong 4), met een babyfoto, vinkjes en een moment met foto. */
    private fun sprongVoorbeeld(): Db {
        val db = voorbeeld("uit")
        val nu = System.currentTimeMillis()
        val ref = nu.dag().minusDays(110).ms()
        val foto = Fotos.bewaar(Fotos.map(rule.activity), plaatje())
        db.put(db.alle().first { it.type == T.BABY }.copy(start = ref, eind = ref, sessie = foto))
        db.put(Ev("kunst.4.2", T.KUNST, nu - 2 * DAG, kant = "4", tekst = SPRONGEN[3].kunsten[2]))
        db.put(Ev("dagboek1", T.DAGBOEK, nu - DAG, tekst = "Voor het eerst hardop gelachen om de hond.", sessie = foto))
        db.put(Ev("dagboek2", T.DAGBOEK, nu - 4 * DAG, tekst = "Foto die nog bij je partner staat.", sessie = nieuwId()))
        db.put(Ev("signaal.4.2", T.KUNST, nu - 3 * DAG, kant = "4", tekst = SIGNAALPOT[2].tekst))
        db.put(Ev("spel.4.1", T.KUNST, nu - 5 * DAG, kant = "4", tekst = SPRONGEN[3].spel[1]))
        return db
    }

    @Test
    fun dag() {
        val db = voorbeeld("uit")
        rule.setContent { App(db, mutableStateOf(null)) }
        foto("1-vandaag")
        rule.onNodeWithText("Borstvoeding").performClick()
        foto("2-borst-kiezen")
        rule.onNodeWithText("Links").performClick()
        foto("2b-borst-loopt")
        rule.onNodeWithContentDescription("Logboek").performClick(); foto("3-logboek")
        rule.onNodeWithText("Overzicht").performClick(); foto("4-inzicht")
        rule.onNodeWithText("Groei").performClick(); foto("4b-groei")
        rule.onNodeWithContentDescription("Sprongen").performClick(); foto("11-deze-sprong")
        rule.onNodeWithText("Schema").performClick(); foto("12-schema")
        rule.onAllNodesWithText("Dagboek").onFirst().performClick(); foto("13-dagboek") // de tab; op het schema staat ook de teller "Dagboek"
        rule.onNodeWithContentDescription("Meer").performClick(); foto("5-meer")
        rule.onNodeWithText("Borstvoeding").performClick(); foto("8-onderdeel-borst")
        rule.onNodeWithContentDescription("Meer").performClick() // ook vanuit een pagina terug naar de lijst
        rule.onNodeWithText("Herinneringen").performClick(); foto("5c-herinneringen")
        rule.onNodeWithContentDescription("Meer").performClick()
        rule.onNodeWithText("Afspraken").performClick(); foto("5d-afspraken")
        rule.onNodeWithContentDescription("Meer").performClick()
        rule.onNodeWithText("Baby en jij").performClick(); foto("5b-baby-en-jij")
        rule.onNodeWithContentDescription("Vandaag").performClick()
        rule.onNodeWithText("Luisteren").performClick(); foto("14-luisteren")
    }

    /** Pillen en tepelcrème: eerst de vraag, na "Aanzetten" de kaart; schermen in build/schermen. */
    @Test
    fun pillenVraagEnKaart() {
        val db = voorbeeld("uit")
        rule.setContent { App(db, mutableStateOf(null)) }
        rule.onNodeWithText("Pillen en tepelcrème onthouden?").assertExists()
        foto("20-pillen-vraag")
        rule.onNodeWithText("Aanzetten").performClick()
        rule.onNodeWithText("Pillen en tepelcrème onthouden?").assertDoesNotExist()
        rule.onNodeWithText("Pillen vandaag").assertExists()
        rule.onNodeWithText("Gesmeerd ✓").assertExists()
        foto("21-pillen-kaart")
        rule.onNodeWithText("Omega-3 visolie").performClick()
        assertTrue(Pillen.genomen(db.alle(), "omega", System.currentTimeMillis()))
        rule.onNodeWithText("Gesmeerd ✓").performClick()
        assertEquals(1, Pillen.cremeAantal(db.alle(), System.currentTimeMillis()))
        rule.onNodeWithContentDescription("Meer").performClick()
        rule.onNodeWithText("Herinneringen").performClick()
        foto("23-pillen-instellingen")
    }

    /** De pop-up bij openen is geen slot: "Later" sluit hem, en hij is weg zodra alles af is. */
    @Test
    fun pillenPopupBlokkeertNiet() {
        val db = voorbeeld("uit")
        db.set("pil.aan", "1")
        Pillen.laatstGetoond = 0
        rule.setContent { App(db, mutableStateOf(null)) }
        rule.onNodeWithText("Je pillen vandaag").assertExists()
        fotoMetVensters("22-pillen-popup")
        rule.onNodeWithText("Later").performClick()
        rule.onNodeWithText("Je pillen vandaag").assertDoesNotExist()
        rule.onNodeWithText("Borstvoeding").assertExists() // gewoon verder met voeden
        assertFalse(Pillen.klaar(Pillen.mijn(db, db.alle()), System.currentTimeMillis()))
        Pillen.laatstGetoond = 0
    }

    @Test
    fun sprongen() {
        val db = sprongVoorbeeld()
        rule.setContent { App(db, mutableStateOf(null)) }
        wachtOpFotos(); foto("14b-vandaag-sprong")
        rule.onNodeWithContentDescription("Sprongen").performClick(); wachtOpFotos(); foto("15-sprong-4")
        rule.onNodeWithText("Schema").performClick(); foto("16-schema")
        rule.onNodeWithText("Toon weken").performClick(); foto("16b-schema-weken")
        rule.onAllNodesWithText("Dagboek").onFirst().performClick(); wachtOpFotos(); foto("17-dagboek")
        rule.onNodeWithContentDescription("Meer").performClick()
        rule.onNodeWithText("Baby en jij").performClick(); wachtOpFotos(); foto("18-baby-met-foto")
    }

    /** Spelletjes bij een sprong: de tegel opent de lijst, een tik vinkt af en dat staat in het logboek van de sprong. */
    @Test
    fun spelletjesAfvinken() {
        val db = sprongVoorbeeld()
        rule.setContent { App(db, mutableStateOf(null)) }
        rule.onNodeWithContentDescription("Sprongen").performClick()
        rule.onNodeWithText("1 van ${SPRONGEN[3].spel.size}", substring = true).assertExists() // spel.4.1 uit het voorbeeld
        rule.onNodeWithText("Spelletjes").performClick()
        rule.onNodeWithText(SPRONGEN[3].spel[0]).performClick()
        rule.waitForIdle()
        val rij = db.alle().single { it.id == "spel.4.0" }
        org.junit.Assert.assertEquals(T.KUNST, rij.type)
        org.junit.Assert.assertEquals("4", rij.kant)
        fotoMetVensters("15b-spelletjes")
    }

    /** 0.10.0: seintje om te kolven na een voeding rond twee tijden, met knoppen om de tijden en de wachttijd aan te passen. */
    @Test
    fun kolfSeintjeInstellen() {
        val db = voorbeeld("uit")
        db.set("kolf.aan", "1")
        rule.setContent { App(db, mutableStateOf(null)) }
        rule.onNodeWithContentDescription("Meer").performClick()
        rule.onNodeWithText("Herinneringen").performClick()
        rule.onAllNodesWithText("Voeding rond 09:00").onFirst().assertExists()
        rule.onAllNodesWithText("Voeding rond 12:00").onFirst().assertExists()
        rule.onNodeWithText("Seintje 10 min na de voeding").assertExists()
        rule.onNodeWithText("Anders").performClick() // 10 → 15 min
        rule.waitForIdle()
        org.junit.Assert.assertEquals("15", db.get("kolf.min"))
        rule.onNodeWithText("Seintje 15 min na de voeding").assertExists()
        foto("5e-kolven")
    }

    /** 0.10.0: onweer, zon en de gele/groene balkdelen zijn aantikbaar en openen de lijst van die sprong. */
    @Test
    fun onweerEnZonOpDezeSprongOpentDeLijst() {
        val db = sprongVoorbeeld()
        rule.setContent { App(db, mutableStateOf(null)) }
        rule.onNodeWithContentDescription("Sprongen").performClick()
        rule.onAllNodesWithContentDescription("Signalen van sprong 4").onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Wat je kunt merken in de lastige fase", substring = true).assertExists()
        fotoMetVensters("19-signalen-via-onweer")
    }

    /** 1.0.0: begin en einde van het onweer van een sprong aanpassen (potlood bij de sprong, blad onderin). */
    @Test
    fun dataVanEenSprongAanpassen() {
        val db = sprongVoorbeeld() // dag 110: onweer van sprong 4 (dag 102 t/m 136)
        rule.setContent { App(db, mutableStateOf(null)) }
        rule.onNodeWithContentDescription("Sprongen").performClick()
        rule.onNodeWithContentDescription("Data van sprong 4 aanpassen").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Begin van het onweer").assertExists()
        fotoMetVensters("21-sprong-data")
        rule.onNodeWithText("Voorbij vanaf vandaag").performClick()
        rule.waitForIdle()
        fotoMetVensters("22-sprong-data-voorbij")
        rule.onNodeWithText("Opslaan").performClick()
        rule.waitForIdle()
        val sp = sprongenVan(db.alle().first { it.type == T.BABY }, db.alle())
        assertEquals(110, sp[3].tot) // vandaag is de eerste dag zonder onweer
        assertTrue(db.alle().any { it.id == "sd.4" && it.type == T.SPRONGDATUM })
    }

    @Test
    fun balkEnZonInHetSchemaOpenenDeLijst() {
        val db = sprongVoorbeeld()
        rule.setContent { App(db, mutableStateOf(null)) }
        rule.onNodeWithContentDescription("Sprongen").performClick()
        rule.onNodeWithText("Schema").performClick()
        foto("20-schema-met-jaartal")
        // Het groene deel na sprong 4 ...
        rule.onAllNodesWithContentDescription("Vaardigheden na sprong 4", substring = true).onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Wat je in of na deze sprong kunt zien", substring = true).assertExists()
        fotoMetVensters("20b-vaardigheden-via-balk")
    }

    @Test
    fun schemaInWekenZonVanSprongOpentVaardigheden() {
        val db = sprongVoorbeeld()
        rule.setContent { App(db, mutableStateOf(null)) }
        rule.onNodeWithContentDescription("Sprongen").performClick()
        rule.onNodeWithText("Schema").performClick()
        rule.onNodeWithText("Toon weken").performClick()
        rule.onAllNodesWithContentDescription("Vaardigheden van sprong 3").onFirst().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Wat je in of na deze sprong kunt zien", substring = true).assertExists()
    }

    /** Een dagboekmoment kan een foto krijgen; de tegel op Deze sprong brengt je naar het dagboek. */
    @Test
    fun momentMetFoto() {
        val db = sprongVoorbeeld()
        rule.setContent { App(db, mutableStateOf(null)) }
        rule.onNodeWithContentDescription("Sprongen").performClick()
        rule.onNodeWithText("2 momenten", substring = true).performClick() // tegel Dagboek van sprong 4
        wachtOpFotos()
        // Het dialoogvenster zelf (tekstveld + "Foto toevoegen") niet openen: een tekstveld in een dialoog komt in deze
        // testomgeving nooit tot rust (ook een kale dialoog met alleen een tekstveld niet, 16-11 uitgeprobeerd).
        rule.onNodeWithText("Moment toevoegen").assertExists()
        rule.onNodeWithText("Voor het eerst hardop gelachen", substring = true).assertExists()
        fotoMetVensters("17b-dagboek-via-tegel")
    }

    /** Een gekozen foto wordt verkleind bewaard (langste zijde 1600) en voor de lijst nog kleiner ingelezen. */
    @Test
    fun gekozenFotoWordtVerkleind() {
        val bron = File(rule.activity.cacheDir, "groot.jpg")
        Bitmap.createBitmap(3200, 2400, Bitmap.Config.ARGB_8888).also { it.eraseColor(0xFF88AACC.toInt()) }
            .let { b -> bron.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        val id = Fotos.bewaar(rule.activity, android.net.Uri.fromFile(bron))
        org.junit.Assert.assertNotNull(id)
        val map = Fotos.map(rule.activity)
        val maat = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(Fotos.bestand(map, id!!)!!.path, maat)
        org.junit.Assert.assertEquals(1600 to 1200, maat.outWidth to maat.outHeight)
        val klein = Fotos.laad(map, id, 480)!!
        org.junit.Assert.assertEquals(800 to 600, klein.width to klein.height)
        // Geen plaatje = geen foto (en geen crash).
        org.junit.Assert.assertNull(Fotos.bewaar(rule.activity, android.net.Uri.fromFile(File(rule.activity.cacheDir, "bestaat-niet.jpg"))))
    }

    /** Na "Code maken" staat de partnercode er meteen (stond op de lijst: pas na terug en opnieuw openen). */
    @Test
    fun codeMakenToontDeCodeMeteen() {
        Db.naWijziging = null
        Db.vergeet()
        val db = Db.get(rule.activity) // Delen.koppel schrijft in de gewone database van de app
        db.set("meldingen.gevraagd", "1"); db.set("nacht", "uit"); db.set("welkom", "1")
        rule.setContent { App(db, mutableStateOf(null)) }
        rule.onNodeWithContentDescription("Meer").performClick()
        rule.onNodeWithText("Delen met partner").performClick()
        rule.onNodeWithText("Code maken").performClick()
        rule.waitForIdle()
        foto("9-delen-code")
        org.junit.Assert.assertNotNull("code niet opgeslagen", db.get("partner.code"))
        rule.onNodeWithText("Partnercode").assertExists()
        Delen.ontkoppel(rule.activity)
        Db.vergeet()
    }

    /** Smalle telefoon met grote letters: knoppen op Vandaag mogen niet afbreken ("Borstvoedin g"). */
    @Test
    @Config(qualifiers = "w360dp-h1500dp-mdpi")
    fun groteLetters() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        val db = voorbeeld("uit")
        rule.setContent { App(db, mutableStateOf(null)) }
        foto("1b-vandaag-grote-letters")
    }

    @Test
    fun welkom() {
        Db.naWijziging = null
        val db = Db(rule.activity, "w-${System.nanoTime()}.db")
        db.set("meldingen.gevraagd", "1"); db.set("nacht", "uit")
        rule.setContent { App(db, mutableStateOf(null)) }
        foto("0-welkom")
    }

    @Test
    fun borstEnKolvenTegelijk() {
        val db = voorbeeld("uit")
        val nu = System.currentTimeMillis()
        db.put(*tik(db.alle(), T.BORST, "L", nu - 6 * MIN, null).toTypedArray())
        db.put(*tik(db.alle(), T.KOLF, "R", nu - 4 * MIN, null).toTypedArray())
        rule.setContent { App(db, mutableStateOf(null)) }
        foto("7-samen")
    }

    @Test
    fun babyfoonKeuze() {
        val db = voorbeeld("uit")
        rule.setContent { androidx.compose.material3.MaterialTheme(colorScheme = LICHT) { androidx.compose.material3.Surface { androidx.compose.foundation.layout.Column { BabyfoonScherm(db, db.alle()); ServerKaart(db, db.alle()) } } } }
        foto("10-babyfoon")
    }

    @Test
    fun serverKaartToontOpgeslagenEnDeUitslagVanDeTest() {
        val db = voorbeeld("uit")
        rule.setContent {
            androidx.compose.material3.MaterialTheme(colorScheme = LICHT) {
                androidx.compose.material3.Surface {
                    val v by Db.versie.collectAsState()
                    androidx.compose.foundation.layout.Column(Modifier.padding(16.dp)) {
                        ServerKaart(db, remember(v) { db.alle() }) {
                            listOf(Uitslag("ntfy", true, "bereikbaar, bericht heen en terug in 140 ms"), Uitslag("TURN", false, "gebruiker of wachtwoord wordt geweigerd"))
                        }
                    }
                }
            }
        }
        foto("10b-server-voor")
        rule.onNodeWithText("Opslaan").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("ntfy:", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("✓ Opgeslagen").assertExists()
        foto("10c-server-na-opslaan")
    }

    @Test
    fun onderbalkHeeftIconenInDeVolgordeVandaagSlaapBabyfoonSprongenLogboekMeer() {
        val db = voorbeeld("uit")
        rule.setContent { App(db, mutableStateOf(null)) }
        val namen = listOf("Vandaag", "Slaap", "Babyfoon", "Sprongen", "Logboek", "Meer")
        val links = namen.map { rule.onNodeWithContentDescription(it).getBoundsInRoot().left.value }
        assertEquals("van links naar rechts", links.sorted(), links)
        assertEquals(6, links.toSet().size)
        // Elk icoon opent zijn eigen scherm.
        rule.onNodeWithContentDescription("Slaap").performClick()
        rule.onNodeWithText("Schema").assertExists()
        rule.onNodeWithContentDescription("Babyfoon").performClick()
        rule.onAllNodesWithText("Babyfoon").onFirst().assertExists()
        rule.onNodeWithContentDescription("Sprongen").performClick()
        rule.onNodeWithContentDescription("Logboek").performClick()
        rule.onNodeWithContentDescription("Vandaag").performClick()
        foto("1c-onderbalk")
    }

    @Test
    fun nacht() {
        val db = voorbeeld("aan")
        rule.setContent { App(db, mutableStateOf(null)) }
        foto("6-nacht")
    }

    /** Slaap-tab op een vaste tijd (13:40, baby van 6 weken na de uitgerekende datum): nu, schema en week. */
    private fun slaapDb(): Pair<Db, Long> {
        val db = voorbeeld("uit")
        val vandaag = java.time.LocalDate.now()
        fun t(d: java.time.LocalDate, u: Int, m: Int = 0) = klokMs(d, u * 60 + m)
        val ev = mutableListOf<Ev>()
        ev += db.alle().first { it.type == T.BABY }.copy(start = vandaag.minusDays(45).ms(), eind = vandaag.minusDays(42).ms())
        // Vier eerdere dagen en vandaag.
        for (terug in 4 downTo 1) {
            val d = vandaag.minusDays(terug.toLong())
            ev += Ev(nieuwId(), T.SLAAP, t(d.minusDays(1), 19, 0), eind = t(d, 7, 0))
            ev += Ev(nieuwId(), T.SLAAP, t(d, 8, 30), eind = t(d, 10, 0))
            ev += Ev(nieuwId(), T.SLAAP, t(d, 12, 0), eind = t(d, 13, 15))
            ev += Ev(nieuwId(), T.SLAAP, t(d, 15, 30), eind = t(d, 16, 45))
            for (u in listOf(7 to 5, 10 to 10, 13 to 20, 16 to 50, 18 to 35, 22 to 40)) ev += Ev(nieuwId(), T.FLES, t(d, u.first, u.second), ml = 100, kant = "moedermelk")
        }
        ev += Ev(nieuwId(), T.SLAAP, t(vandaag.minusDays(1), 19, 5), eind = t(vandaag, 6, 55))
        ev += Ev(nieuwId(), T.SLAAP, t(vandaag, 8, 25), eind = t(vandaag, 9, 45))
        ev += Ev(nieuwId(), T.SLAAP, t(vandaag, 11, 40), eind = t(vandaag, 12, 50))
        for (u in listOf(7 to 0, 9 to 50, 12 to 55)) ev += Ev(nieuwId(), T.FLES, t(vandaag, u.first, u.second), ml = 100, kant = "moedermelk")
        db.put(*ev.toTypedArray())
        return db to t(vandaag, 13, 40)
    }

    @Test
    fun slaap() {
        val (db, nu0) = slaapDb()
        rule.setContent {
            androidx.compose.material3.MaterialTheme(colorScheme = LICHT, typography = LETTERS) {
                androidx.compose.material3.Surface { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(horizontal = 16.dp)) { SlaapTab(db, db.alle(), nu0) {} } }
            }
        }
        foto("30-slaap-nu")
        rule.onNodeWithText("Schema").performClick(); foto("31-slaap-schema")
        rule.onNodeWithText("Week").performClick(); foto("32-slaap-week")
        rule.onNodeWithText("Nu").performClick()
        rule.onNodeWithContentDescription("Tijd aanpassen").assertExists()
    }

    /** Schema 2 (vaste klok) bij een baby van 4 maanden: nu en schema. */
    @Test
    fun slaapKlok() {
        val (db, nu0) = slaapDb()
        val vandaag = java.time.LocalDate.now()
        db.put(db.alle().first { it.type == T.BABY }.copy(start = vandaag.minusDays(130).ms(), eind = vandaag.minusDays(125).ms()))
        zetSlaapInst(db, SlaapInst(7 * 60, 19 * 60, 2))
        rule.setContent {
            androidx.compose.material3.MaterialTheme(colorScheme = LICHT, typography = LETTERS) {
                androidx.compose.material3.Surface { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(horizontal = 16.dp)) { SlaapTab(db, db.alle(), nu0) {} } }
            }
        }
        foto("34-slaap-nu-klok")
        rule.onNodeWithText("Schema").performClick(); foto("35-slaap-schema-klok")
    }

    /** Schema 2 bij een baby van 6 weken: voeden op de klok (nu, schema met voedtijden) en de ochtendvoeding om 6:00. */
    @Test
    fun slaapVoedklok() {
        val (db, nu0) = slaapDb()
        zetSlaapInst(db, SlaapInst(6 * 60, 20 * 60, 2))
        rule.setContent {
            androidx.compose.material3.MaterialTheme(colorScheme = LICHT, typography = LETTERS) {
                androidx.compose.material3.Surface { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(horizontal = 16.dp)) { SlaapTab(db, db.alle(), nu0) {} } }
            }
        }
        foto("36-slaap-nu-voedklok")
        rule.onNodeWithText("Schema").performClick(); foto("37-slaap-schema-voedklok")
        rule.onNodeWithText("Voedtijden").assertExists()
        rule.onNodeWithText("Late voeding").assertExists()
    }
}
