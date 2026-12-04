package io.github.leerumax.babystrava

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt

/*
 * Slaapschema: schema 3 ("wakkertijd") uit de vijf babyslaapboeken, per leeftijdsgroep (dagen vanaf de uitgerekende datum).
 * Je telt de tijd vanaf het wakker worden, geen klok: na de maximale wakkertijd naar bed. Opstaan en bed liggen vast, alleen
 * de dutjes schuiven mee. Alles hier is rekenen met wat jullie loggen (T.SLAAP, voedingen); er is geen server en geen model.
 * Teksten en voorbeelddagen staan in SlaapTeksten.kt (gegenereerd). Het zijn voorstellen uit de regels, geen medisch advies.
 */

class Stap(val tijd: String, val soort: String, val tekst: String)

class Voorbeeld(val titel: String, val uitleg: String, val kop: String, val stappen: List<Stap>)

class GroepTekst(
    val sleutel: String, val naam: String, val lead: String,
    val chips: List<Triple<String, String, String>>,
    val regels: List<Pair<String, String>>,
    val vragen: List<Pair<String, String>>,
    val voorbeelden: List<Voorbeeld>,
    val voetnoot: String,
    val anders: List<Pair<String, String>>,
    val bron: String,
)

/** Schema 1 of 2 uit de vergelijking: uitleg, dagschema per leeftijdsstap (als [Voorbeeld]) en een tabel per leeftijd. */
class SchemaTekst(
    val type: Int, val naam: String, val uit: String,
    val werkt: List<Pair<String, String>>, val dagen: List<Voorbeeld>,
    val rijen: List<Pair<String, List<Pair<String, String>>>>, val leer: List<Pair<String, String>>, val voet: String,
)

/**
 * Rekenregels van een leeftijdsgroep, in minuten. [eerste] = hoogstens wakker na opstaan tot dutje 1, [midden] = tussen dutjes,
 * [laatste] = vóór bed, [laatsteMin] = kortste wakkertijd vóór bed. [berekenen]: 0 niets (geen boek geeft tijden), 1 alleen het
 * volgende dutje, 2 de hele dag.
 */
class SlaapGroep(
    val tekst: GroepTekst, val vanDag: Int,
    val eerste: Int, val midden: Int, val laatste: Int, val laatsteMin: Int,
    val maxDutten: Int, val dutGem: Int, val bedvoeding: Boolean, val droom: Boolean, val berekenen: Int,
) {
    val naam get() = tekst.naam
}

private fun tekstVan(sleutel: String) = SLAAP_TEKSTEN.first { it.sleutel == sleutel }

private val TOT_6_WEKEN = GroepTekst(
    "w0-6", "Tot 6 weken", "Nog geen schema: de boeken noemen voor deze leeftijd geen tijden. Kort wakker, dan weer neerleggen, voeden op aanvraag.",
    listOf(
        Triple("Wakker per keer", "1–2 u", "soms korter dan 1 u"), Triple("Dutjes", "veel", "kort en onregelmatig"),
        Triple("Voeden", "op aanvraag", "borst 8–12× per dag"), Triple("Bed", "geen vast uur", "vanaf ±6 wk eerder slaperig 's avonds"),
    ),
    listOf(
        "Wakker per keer" to "**1–2 u**, soms korter (AAP, Callahan: 90–120 min). Leg hem neer bij slaapsignalen: ogen wrijven, wegkijken, aan het oor trekken.",
        "Dutjes" to "Veel, kort en onregelmatig. Een vaste klok voor dutjes komt pas vanaf 2–3 mnd (Mindell).",
        "Bed en opstaan" to "Nog geen vast uur. Weissbluth: vanaf ±6 wk wordt hij 's avonds eerder slaperig; dan past een vroege bedtijd.",
        "Voeden" to "**Op aanvraag.** Borstvoeding 8–12× per 24 u, fles ±elke 3–4 u (AAP).",
        "Dag en nacht" to "Overdag licht en gewone drukte, 's nachts donker en stil (Callahan).",
    ),
    emptyList(), emptyList(), "", emptyList(), "Mindell, Weissbluth, AAP, Callahan, Oster.",
)

val GROEPEN: List<SlaapGroep> = listOf(
    SlaapGroep(TOT_6_WEKEN, -10_000, 75, 90, 90, 45, 6, 60, bedvoeding = false, droom = false, berekenen = 1),
    SlaapGroep(tekstVan("w6-8"), 42, 90, 120, 120, 90, 4, 90, bedvoeding = true, droom = true, berekenen = 2),
    SlaapGroep(tekstVan("w8-12"), 56, 120, 120, 120, 90, 4, 90, bedvoeding = true, droom = true, berekenen = 2),
    SlaapGroep(tekstVan("m3-4"), 84, 120, 120, 150, 120, 4, 70, bedvoeding = true, droom = true, berekenen = 2),
    SlaapGroep(tekstVan("m4-6"), 122, 120, 150, 180, 120, 3, 75, bedvoeding = true, droom = true, berekenen = 2),
    SlaapGroep(tekstVan("m6-9"), 183, 180, 150, 210, 150, 2, 90, bedvoeding = false, droom = false, berekenen = 2),
    SlaapGroep(tekstVan("m9-12"), 274, 150, 180, 210, 150, 2, 90, bedvoeding = false, droom = false, berekenen = 2),
    SlaapGroep(tekstVan("v12"), 365, 0, 0, 0, 0, 2, 90, bedvoeding = false, droom = false, berekenen = 0),
)

/** De groep bij een leeftijd in dagen vanaf de uitgerekende datum (of de geboortedatum als die ontbreekt). */
fun groepVoor(dagen: Long): SlaapGroep = GROEPEN.last { dagen >= it.vanDag }

/** Tot wanneer een dutje mag duren voor je hem wekt (Mindell). */
const val DUT_MAX = 120L
const val DUT_ECHT = 30L

// ---- instellingen: opstaan en bed, per telefoon ----

/** Bedtijdroutine (voeden, luier, pyjama, slaapliedje) begint zoveel minuten vóór de bedtijd. */
const val ROUTINE = 60

/**
 * [type]: 1 vroeg bed (Weissbluth, AAP), 2 vaste klok (Mindell, Oster), 3 wakkertijd (Mindell, Callahan).
 * [laat]: de late voeding (droomvoeding) in minuten, 24:00 = 1440; alleen schema 2 (voedingsklok), null = die van het boek.
 */
data class SlaapInst(
    val op: Int = 7 * 60, val bed: Int = 20 * 60, val type: Int = 3,
    /** Voedingen (borst en fles) meenemen uit het logboek. Per telefoon: wie ze niet bijhoudt zet dit uit. */
    val voed: Boolean = true,
    /** Droomvoeding met "borst", "fles" of "auto" (zoals de laatste nachten gelogd, anders fles). Per telefoon. */
    val via: String = "auto",
    val laat: Int? = null,
)

private fun minuten(s: String?): Int? = s?.let { runCatching { LocalTime.parse(it) }.getOrNull() }?.let { it.hour * 60 + it.minute }

/** "24:00" mag: de late voeding kan na middernacht vallen. */
private fun minutenRuim(s: String?): Int? = s?.split(":")?.takeIf { it.size == 2 }?.let { (h, m) ->
    val u = h.toIntOrNull() ?: return null
    val mm = m.toIntOrNull() ?: return null
    (u * 60 + mm).takeIf { u in 0..26 && mm in 0..59 }
}

/** "07:00|20:00|3|24:00" (opstaan|bed|schema|late voeding). Ontbrekend of kapot = de standaard; oude versies negeren het vierde deel. */
fun parseSlaapInst(tekst: String?): SlaapInst {
    val d = tekst?.split("|").orEmpty()
    return SlaapInst(
        minuten(d.getOrNull(0)) ?: (7 * 60), minuten(d.getOrNull(1)) ?: (20 * 60), d.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1..3 } ?: 3,
        laat = minutenRuim(d.getOrNull(3))?.takeIf { it in 20 * 60..26 * 60 },
    )
}

/** Gedeeld met de partner: één regel in het logboek (T.SLAAPINST), de laatste wijziging wint. */
fun slaapInst(db: Db): SlaapInst = parseSlaapInst(db.een("slaapinst")?.takeIf { !it.weg }?.tekst).let {
    it.copy(voed = db.get("slaap.voed") != "0", via = db.get("slaap.via")?.takeIf { v -> v == "borst" || v == "fles" } ?: "auto")
}

fun zetSlaapInst(db: Db, i: SlaapInst) =
    db.put(Ev("slaapinst", T.SLAAPINST, 0, tekst = "${minTekst(i.op)}|${minTekst(i.bed)}|${i.type}" + (i.laat?.let { "|${minTekst(it)}" } ?: "")))

class Methode(val type: Int, val naam: String, val boeken: String, val kort: String)

val METHODEN = listOf(
    Methode(3, "Wakkertijd", "Mindell, Callahan", "Tel de tijd vanaf het wakker worden: na max ±2 u weer naar bed. Dutjes schuiven mee, opstaan en bed liggen vast."),
    Methode(2, "Vaste klok", "Mindell, Oster", "Voeden op de klok als vangnet (tijden gerekend uit jullie dag en de leeftijd) met een seintje per voeding, late voeding (droomvoeding). Dutjes op de klok (9:30 en 14:30) vanaf ±3 mnd; eerder telt de wakkertijd."),
    Methode(1, "Vroeg bed", "Weissbluth, AAP", "Vroeg naar bed, dutjes rond 9:00 en 13:00, geen droomvoeding. Eerst tellen op wakkertijd, de klok volgt vanaf ±3–4 mnd."),
)

fun minTekst(min: Int) = "%02d:%02d".format(min / 60, min % 60)

// ---- tijd ----

private val ZONE get() = ZoneId.systemDefault()

fun minuutVanDag(ms: Long): Int = Instant.ofEpochMilli(ms).atZone(ZONE).let { it.hour * 60 + it.minute }

fun klokMs(dag: LocalDate, min: Int): Long = dag.atStartOfDay(ZONE).plusMinutes(min.toLong()).toInstant().toEpochMilli()

/** Een "dag" van de baby begint om 04:30: wat daarvóór slaapt hoort bij de nacht ervoor. */
const val DAGGRENS = 4 * 60 + 30

fun dagGrens(nu: Long): Long = klokMs(if (minuutVanDag(nu) < DAGGRENS) nu.dag().minusDays(1) else nu.dag(), DAGGRENS)

/** Een slaapje dat begint vanaf 45 min vóór bedtijd of voor 04:30 is nachtslaap, de rest is een dutje. */
fun isNacht(start: Long, inst: SlaapInst): Boolean = minuutVanDag(start).let { it >= inst.bed - ROUTINE || it < DAGGRENS }

// ---- het plan ----

/** Droomvoeding hoort bij schema 2 en 3 (Mindell); Weissbluth (schema 1) wil geen onnodige nachtvoedingen. */
fun heeftDroom(g: SlaapGroep, inst: SlaapInst) = g.droom && inst.type != 1

/**
 * Vaste dutjestijden voor schema 1 (±9:00 en ±13:00, Weissbluth) en 2 (9:30 en 14:30, Mindell), vanaf 3 maanden; de klok
 * hangt aan de opstaantijd (7:00 → 9:00/13:00 resp. 9:30/14:30). Eerder, bij schema 3 en na 12 maanden: null (dan telt de wakkertijd).
 */
fun klokSlots(inst: SlaapInst, g: SlaapGroep, datum: LocalDate): List<Long>? {
    if (inst.type == 3 || g.berekenen != 2 || g.vanDag < 84) return null
    val s1 = klokMs(datum, inst.op + if (inst.type == 2) 150 else 120)
    return listOf(s1, s1 + (if (inst.type == 2) 300 else 240) * MIN)
}

// ---- voedingsklok (schema 2): voedtijden uit jullie dag en de leeftijd ----

/**
 * Voeden op de klok als vangnet (schema 2). De tijden worden gerekend uit jullie dag: de eerste voeding bij Opstaan, de dagvoedingen
 * gelijk verdeeld tot de bedtijdvoeding aan het begin van de routine, en de late voeding (droomvoeding). Alleen de afstand tussen de
 * dagvoedingen hangt van de leeftijd af: [gapBorst] en [gapFles] in minuten, gekozen uit wat de boeken noemen (zie [boeken]).
 * Honger gaat voor de klok: een voeding eerder mag, de tijd is het uiterste. [afbouw]: de late voeding wordt afgebouwd (vanaf 4 mnd).
 */
class VoedKlok(
    val vanDag: Int, val naam: String, val gapBorst: Int, val gapFles: Int, val afbouw: Boolean,
    /** Fles per voeding en hoeveel per dag (AAP, Buskruit met muisjes). */
    val fles: String,
    /** Wat elk boek bij deze leeftijd zegt, voor het uitklapvenster. */
    val boeken: List<Pair<String, String>>,
)

const val VOED_TOT_DAG = 183

/** Standaard late voeding: Mindell 22:30–23:30, Buskruit met muisjes 23:00 (na het opschuiven vanaf 24:00). */
const val LAAT_STANDAARD = 22 * 60 + 30

val VOEDKLOK = listOf(
    VoedKlok(
        14, "2–8 weken", 150, 180, false, "90–120 ml per voeding, 6–8 per dag",
        listOf(
            "Buskruit" to "Om de 3 u op de klok: 6-9-12-15-18-21-24 (7 voedingen), later 7-10-13-16-18-21-24. Nacht alleen op teken.",
            "AAP" to "Borst op aanvraag, 8–12× per 24 u (minstens 8). Fles om de 3–4 u. Slaapt hij langer dan 4–5 u overdag: wekken.",
            "Mindell" to "Borst om de 2–3 u, ook 's nachts. Vaste voedtijden helpen het ritme. Droomvoeding 22:30–23:30 vanaf ±6 weken.",
            "Oster" to "Op aanvraag; een schema komt later (in de eerste weken 'a pipe dream').",
            "Callahan" to "Alle pasgeborenen op aanvraag, dag en nacht: vaker voeden gaf meer melk en gewicht dan een 3–4-uurschema.",
            "Weissbluth" to "Overdag: wanneer dronk hij het laatst, hoe lang is hij wakker? Nacht: pas minstens 4 u na de laatste voeding.",
        ),
    ),
    VoedKlok(
        56, "8–12 weken", 180, 240, false, "120–150 ml per voeding, 5–6 per dag",
        listOf(
            "Buskruit" to "8 wk 7-10-13-16-19-21 (klein)-24 · 10 wk 7-10:30-14-17-19:30-23 · 12 wk 7-11-15-19-22:30. Late voeding schuift van 24:00 naar 23:00.",
            "AAP" to "Borst nog 8–12× per 24 u. Fles om de 3–4 u. Rond 2–3 mnd slaan sommige baby's een nachtvoeding over.",
            "Mindell" to "Droomvoeding 22:30–23:30, daarna 3–4 u slaap. Fles elke 3 u in plaats van 3,5 u liet een nachtvoeding vallen.",
            "Oster" to "8–10 weken: nog niet door de nacht zonder eten; op aanvraag.",
            "Weissbluth" to "6–8 wk tot 4 mnd: 2–3 nachtvoedingen kunnen nodig zijn, alleen bij honger. Bed 18–20 u.",
        ),
    ),
    VoedKlok(
        84, "3–4 maanden", 180, 240, false, "120–180 ml per voeding, 5–6 per dag",
        listOf(
            "Buskruit" to "Overdag om de 4 u: 7-11-15-19, late voeding 22:30. Vanaf 4 mnd rijstebloem in de voeding van 19:00.",
            "AAP" to "Fles tot 4–6 oz (120–180 ml); overdag soms 4–5 u tussen voedingen. Meer dan 5,4 kg: vaak geen nachtvoeding meer. Borst: nog 8–12×; bij >5 u slaap niet wekken.",
            "Mindell" to "Vijf dagvoedingen (om de 3 u) in plaats van vier (3,5 u) liet een nachtvoeding vallen.",
            "Weissbluth" to "Na 4 mnd 1–2 nachtvoedingen; ze verdwijnen langzaam.",
        ),
    ),
    VoedKlok(
        120, "4–6 maanden", 210, 240, true, "180–240 ml per voeding, 4–5 per dag (op 6 mnd)",
        listOf(
            "Buskruit" to "7-11-15-19, doorslapen 19:00–7:00. Late voeding afbouwen: eerst de helft, na een week een kwart, dan water.",
            "AAP" to "Fles 6–8 oz (180–240 ml), 4–5× per 24 u op 6 mnd. Borst: op aanvraag. Vast voedsel vanaf ±6 mnd.",
            "Mindell" to "Na 6 mnd bijna geen nachtvoeding meer nodig. Droomvoeding tot ±6–8 mnd.",
            "Weissbluth" to "Nachtvoeding verdwijnt langzaam, op 9 mnd niet meer nodig.",
            "Callahan" to "Eigen voorbeeld: laatste nachtvoeding op ±8 mnd, op eigen tempo.",
        ),
    ),
)

/** De voedtijden bij deze leeftijd (dagen vanaf de uitgerekende datum); null vóór 2 weken en vanaf ±6 maanden (daarna geen schema). */
fun voedKlok(dagen: Long): VoedKlok? = VOEDKLOK.lastOrNull { dagen >= it.vanDag }?.takeIf { dagen < VOED_TOT_DAG }

/**
 * Eén voeding op de klok. [eerste] = de ochtendvoeding (valt samen met opstaan), [bed] = de bedtijdvoeding (begin van de routine),
 * [laat] = de late voeding; [afbouw] = die late voeding wordt afgebouwd. [gevoed] = het begin van de voeding die er rond hoort.
 */
class VoedStap(
    val tijd: Long, val afbouw: Boolean, val laat: Boolean, val eerste: Boolean, val bed: Boolean, val gevoed: Long? = null,
) {
    val gedaan get() = gevoed != null
}

class VoedTijd(val min: Int, val afbouw: Boolean, val laat: Boolean, val eerste: Boolean, val bed: Boolean)

/** Dagvoedingen gelijk verdeeld van [op] tot [eind] (de bedtijdvoeding), op een kwartier; de eerste valt op [op]. */
fun dagVoedingen(op: Int, eind: Int, gap: Int): List<Int> {
    val span = eind - op
    if (span <= 0) return listOf(op)
    val n = (span / gap.toDouble()).roundToInt().coerceAtLeast(1)
    return (0 until n).map { i -> if (i == 0) op else op + (span * i / n.toDouble() / 15).roundToInt() * 15 }
}

/** Alle tijden van een dag voor [k] uit Opstaan, bed en de late voeding van [inst], op volgorde. [fles]: de afstanden voor flesvoeding. */
fun voedMinuten(k: VoedKlok, inst: SlaapInst, fles: Boolean = false): List<VoedTijd> {
    val routine = inst.bed - ROUTINE
    val dag = dagVoedingen(inst.op, routine, if (fles) k.gapFles else k.gapBorst).mapIndexed { i, m -> VoedTijd(m, false, false, i == 0, false) }
    val bed = VoedTijd(routine, false, false, false, true)
    val laat = VoedTijd(inst.laat ?: LAAT_STANDAARD, k.afbouw, true, false, false)
    return (dag + bed + laat).sortedBy { it.min }
}

/** Een voeding hoort bij een tijd als hij 60 min ervoor tot 45 min erna begint (het boek: een kwartier speling per voeding). */
const val VOED_VOOR = 60L
const val VOED_NA = 45L

/** Middernacht heet in het boek 24:00 (de late voeding), niet 00:00. */
fun voedKlok24(ms: Long): String = klok(ms).let { if (it == "00:00") "24:00" else it }

/**
 * Voedingsklok van deze dag, alleen bij schema 2 en als voedingen meetellen. Null = geen klok (schema 1 en 3: voeden op aanvraag).
 * [fles]: overdag meer flessen dan borst gelogd: dan gelden de afstanden voor flesvoeding.
 */
fun voedStappen(feeds: List<Ev>, inst: SlaapInst, dagen: Long?, datum: LocalDate, fles: Boolean = false): List<VoedStap>? {
    if (dagen == null || inst.type != 2 || !inst.voed) return null
    val k = voedKlok(dagen) ?: return null
    val vrij = feeds.map { it.start }.toMutableList()
    return voedMinuten(k, inst, fles).map { v ->
        val tijd = klokMs(datum, v.min)
        val raak = vrij.firstOrNull { it in tijd - VOED_VOOR * MIN..tijd + VOED_NA * MIN }
        raak?.let { vrij.remove(it) }
        VoedStap(tijd, v.afbouw, v.laat, v.eerste, v.bed, gevoed = raak)
    }
}

/** Overdag meer flessen dan borstvoedingen in de laatste dagen: dan rekent de voedingsklok met flesvoeding. */
fun flesOverdag(evs: List<Ev>, nu: Long): Boolean = overdagVoedingen(evs, nu).let { it.flesN > it.borstN }

class DagStap(val tijd: Long, val tot: Long?, val soort: String, val tekst: String, val gedaan: Boolean, val ev: Ev? = null)

/** Wat er nu als eerste aankomt. [sinds] = vanaf wanneer de wakkertijd telt, [vanaf] = let op signalen, [tijd] = het doel, [uiterlijk] = de grens. */
class Volgende(val soort: String, val titel: String, val tijd: Long, val vanaf: Long, val uiterlijk: Long, val sinds: Long?, val tekst: String)

class SlaapPlan(
    val groep: SlaapGroep, val stand: Slaap?, val nacht: Boolean, val opstaan: Long?, val opstaanIngesteld: Boolean,
    val volgende: Volgende?, val dag: List<DagStap>, val bed: Long,
    /** De voedingsklok van vandaag (schema 2), of null: dan voed je op aanvraag. */
    val voed: List<VoedStap>? = null,
)

private class PlanUit(val dutten: List<Pair<Long, Long>>, val bed: Long, val max1: Long)

/**
 * Vanaf het wakker worden op [t] (na [n0] dutjes vandaag) tot bed op [bedMs]: hoeveel dutjes passen er nog? Het kleinste aantal
 * waarbij de dag klopt: wakkertijden hoogstens het maximum, dutten gemiddeld [SlaapGroep.dutGem] (±30 min), laatste wakkertijd
 * tussen [SlaapGroep.laatsteMin] en [SlaapGroep.laatste]. Is de dag te krap, dan worden eerst de laatste wakkertijd, dan de
 * dutten en dan de wakkertijden (hoogstens 45 min) korter. Past er geen dutje meer in en is hij dan nog te lang wakker tot bed,
 * dan is het bed eerder: op de maximale wakkertijd.
 */
private fun planVan(g: SlaapGroep, t: Long, n0: Int, bedMs: Long): PlanUit {
    val over = (g.maxDutten - n0).coerceAtLeast(0)
    fun max(i: Int) = (if (n0 + i == 0) g.eerste else g.midden) * MIN
    val gem = g.dutGem * MIN
    for (m in 0..over) {
        var need = bedMs - t - (0 until m).sumOf { max(it) } - m * gem - g.laatste * MIN
        var len = gem
        var krimp = 0L
        if (need > 0) {
            if (m == 0) continue
            val plus = minOf(need / m, 30 * MIN)
            len += plus; need -= plus * m
            if (need > MIN) continue
        } else if (need < 0 && m > 0) {
            need += minOf(-need, (g.laatste - g.laatsteMin) * MIN)
            if (need < 0) { val kort = minOf(-need / m, 30 * MIN); len -= kort; need += kort * m }
            if (need < 0) { krimp = minOf(-need / m, 45 * MIN); need += krimp * m }
            if (need < -MIN) continue
        }
        var tt = t
        val dutten = (0 until m).map { i -> val s = tt + max(i) - krimp; (s to s + len).also { tt = s + len } }
        return PlanUit(dutten, bedMs, t + if (m == 0) g.laatste * MIN else max(0))
    }
    return PlanUit(emptyList(), t + g.laatste * MIN, t + g.laatste * MIN)
}

/** Zet je voedingen niet mee te tellen, dan ziet het schema ze niet (geen voedingsregels, geen controle). */
fun zonderVoeding(evs: List<Ev>, inst: SlaapInst): List<Ev> =
    if (inst.voed) evs else evs.filter { it.type != T.BORST && it.type != T.FLES && it.type != T.deel(T.BORST) }

private fun voedingen(evs: List<Ev>, van: Long, tot: Long): List<Ev> =
    evs.filter { !it.weg && (it.type == T.BORST || it.type == T.FLES) && it.start in van..tot }.sortedBy { it.start }

private fun voedTekst(e: Ev) = if (e.type == T.FLES) "Voeding (fles${e.ml?.let { " $it ml" } ?: ""})" else "Voeding (borst)"

fun slaapPlan(alle: List<Ev>, nu: Long, inst: SlaapInst, g: SlaapGroep, dagen: Long? = null): SlaapPlan {
    val evs = zonderVoeding(alle, inst)
    val grens = dagGrens(nu)
    val datum = grens.dag()
    val bedMs = klokMs(datum, inst.bed)
    val sl = evs.filter { it.type == T.SLAAP && !it.weg && it.start <= nu }.sortedBy { it.start }
    val laatste = sl.lastOrNull()
    val stand: Slaap? = laatste?.let { if (it.eind == null) Slaap.Slaapt(it.start) else Slaap.Wakker(it.eind, it.id) }
    val vandaag = sl.filter { (it.eind ?: nu) >= grens }
    val dutten = vandaag.filter { it.start >= grens && !isNacht(it.start, inst) }
    val nachtNu = vandaag.filter { it.start >= grens && isNacht(it.start, inst) }
    val opLogged = vandaag.filter { it.start < grens && isNacht(it.start, inst) && it.eind != null }.maxOfOrNull { it.eind!! }
    val opIngesteld = klokMs(datum.plusDays(if (minuutVanDag(nu) < DAGGRENS) 1 else 0), inst.op)
    val opstaan = opLogged ?: opIngesteld.takeIf { it <= nu }
    val nachtFase = minuutVanDag(nu).let { it >= inst.bed - ROUTINE || it < DAGGRENS }
    val nachtSlaap = laatste != null && laatste.eind == null && isNacht(laatste.start, inst)
    val nachtWakker = laatste != null && laatste.eind != null && isNacht(laatste.start, inst) && nachtFase
    val nacht = nachtSlaap || nachtWakker
    // Schema 2: voeden op de klok. Dan komen de voedingen uit de tabel en vervallen de losse bedtijd- en droomvoeding.
    val voed = voedStappen(voedingen(evs, grens, nu), inst, dagen, datum, flesOverdag(evs, nu))
    val metKlok = voed != null

    // Wat er al gebeurd is.
    val gedaan = mutableListOf<DagStap>()
    opstaan?.let { gedaan += DagStap(it, null, "op", if (opLogged != null) "Opstaan" else "Opstaan (ingesteld)", true) }
    dutten.forEachIndexed { i, d ->
        gedaan += DagStap(d.start, d.eind, "dut", "Slaapje ${i + 1}" + if (d.eind == null) " · slaapt nog" else " · ${duur(d.eind - d.start)}", true, d)
    }
    voedingen(evs, grens, nu).forEach { gedaan += DagStap(it.start, null, "voed", voedTekst(it), true) }
    nachtNu.forEachIndexed { i, d ->
        gedaan += DagStap(d.start, d.eind, "bed", if (i == 0) "Naar bed" else "Nacht · weer slapen", true, d)
    }

    // Wat nog moet komen.
    val gepland = mutableListOf<DagStap>()
    var volgende: Volgende? = null
    val droomStart = klokMs(datum, 22 * 60 + 30)
    val droomEind = klokMs(datum, 23 * 60 + 30)
    val droomGedaan = voedingen(evs, klokMs(datum, 21 * 60 + 30), nu).isNotEmpty()
    val opMorgen = klokMs(datum.plusDays(1), inst.op)

    if (nacht) {
        val volgVoed = voed?.firstOrNull { !it.gedaan && !it.eerste && it.tijd >= nu - 30 * MIN }
        if (metKlok) {
            volgende = if (volgVoed != null) Volgende(
                "voed", if (volgVoed.laat) "Late voeding" else if (volgVoed.bed) "Bedtijdvoeding" else "Voeding", volgVoed.tijd, volgVoed.tijd, volgVoed.tijd + 30 * MIN, null,
                if (volgVoed.laat && volgVoed.afbouw) "Afbouwen: eerst de helft, na een week een kwart, daarna alleen water of een slokje als hij wakker wordt (Buskruit met muisjes)."
                else if (volgVoed.laat) "Wek hem en geef een volle voeding. Daarna slaapt hij ±3–4 u door (Mindell). Honger gaat voor de klok."
                else if (volgVoed.bed) "Aan het begin van de bedtijdroutine, niet erbij in slaap laten vallen."
                else "Op de klok, uiterlijk nu. Honger gaat voor de klok: voed eerder als hij dat vraagt.",
            ) else Volgende("nacht", "Nacht", nu, nu, nu, null,
                "Alleen bij echte honger voeden, in het donker en stil. Weissbluth: minstens 4 u na de laatste voeding. Buskruit: probeer eerst een speen of een slokje water.")
        } else if (heeftDroom(g, inst) && !droomGedaan && nu < droomEind + 30 * MIN) {
            gepland += DagStap(droomStart, droomEind, "droom", "Droomvoeding · wek hem en voed hem", false)
            volgende = Volgende("droom", "Droomvoeding", maxOf(droomStart, nu), droomStart, droomEind, null,
                "Wek hem tussen 22:30 en 23:30 en voed hem. Daarna slaapt hij ±3–4 u door (Mindell).")
        } else {
            val lv = voedingen(evs, grens, nu).lastOrNull()
            val tijd = lv?.let { it.start + 3 * UUR } ?: nu
            volgende = Volgende("voed", "Nachtvoeding", maxOf(tijd, nu), maxOf(tijd - 30 * MIN, nu), maxOf(tijd + UUR, nu), null,
                "Op aanvraag, bij echte honger: dim licht, snel verschonen als het nodig is, weer neerleggen. Mindell: loop, ren niet.")
        }
        if (nachtSlaap && minuutVanDag(nu) in DAGGRENS until (inst.bed - ROUTINE) && nu >= klokMs(nu.dag(), inst.op)) {
            volgende = Volgende("op", "Opstaantijd", nu, nu, nu, null,
                "Jullie opstaantijd is ${minTekst(inst.op)}. Wordt hij wakker: voeden, verse luier, dan telt de eerste wakkertijd.")
        }
        gepland += DagStap(opMorgen, null, "op", "Opstaan (ingesteld)", false)
    } else if (g.berekenen > 0) {
        val bezig = laatste != null && laatste.eind == null
        val t = when {
            bezig -> laatste!!.start + g.dutGem * MIN
            dutten.isNotEmpty() -> dutten.last().eind!!
            else -> opstaan ?: nu
        }
        val n0 = dutten.size
        val slots = klokSlots(inst, g, datum)
        val routineStart = { bed: Long -> bed - ROUTINE * MIN }
        val gem = g.dutGem * MIN
        val p = if (slots != null) PlanUit(
            slots.drop(n0).filter { it + gem + 60 * MIN <= bedMs }.map { it to it + gem }, bedMs, slots.drop(n0).firstOrNull() ?: bedMs,
        ) else planVan(g, t, n0, bedMs)
        if (g.berekenen == 1) {
            // Alleen het volgende dutje: geen bed, geen verdere dag.
            val m1 = (if (n0 == 0) g.eerste else g.midden) * MIN
            if (!bezig) gepland += DagStap(t + m1, null, "dut", "Slaapje ${n0 + 1} · uiterlijk", false)
            volgende = if (bezig) wekVolgende(laatste!!, nu, g) else Volgende(
                "dut", "Volgend slaapje", t + m1 - 15 * MIN, t + m1 - 30 * MIN, t + m1, t,
                "Hoogstens ${duur(m1)} wakker. Let op slaapsignalen: geeuwen, wegkijken, ogen wrijven.",
            )
        } else {
            p.dutten.forEachIndexed { i, (s, e) ->
                gepland += DagStap(s, e, "dut", "Slaapje ${n0 + i + 1} · " + if (slots != null) "vaste tijd" else "voorstel", false)
            }
            gepland += DagStap(
                routineStart(p.bed), null, if (g.bedvoeding && !metKlok) "voed" else "info",
                if (g.bedvoeding || metKlok) "Bedtijdroutine · voeden" else "Bedtijdroutine", false,
            )
            gepland += DagStap(p.bed, null, "bed", "Naar bed" + if (p.bed < bedMs) " (eerder dan ${minTekst(inst.bed)})" else "", false)
            if (heeftDroom(g, inst) && !droomGedaan && !metKlok) gepland += DagStap(droomStart, droomEind, "droom", "Droomvoeding", false)
            volgende = when {
                bezig -> wekVolgende(laatste!!, nu, g)
                p.dutten.isNotEmpty() && slots != null -> {
                    val (s, _) = p.dutten.first()
                    Volgende("dut", "Volgend slaapje", s, s - 15 * MIN, s + 15 * MIN, t,
                        "Vaste tijd van schema ${inst.type}: slaapje om ${klok(s)}, gerekend uit jullie opstaantijd ${minTekst(inst.op)}. Wek hem na ±2 u.")
                }
                p.dutten.isNotEmpty() -> {
                    val (s, _) = p.dutten.first()
                    Volgende("dut", "Volgend slaapje", s, p.max1 - 30 * MIN, p.max1, t,
                        "Hoogstens ${duur(p.max1 - t)} wakker op dit moment van de dag. Let op slaapsignalen: geeuwen, wegkijken, ogen wrijven.")
                }
                else -> Volgende("bed", "Naar bed", p.bed, routineStart(p.bed), minOf(p.max1, p.bed), t,
                    if (p.bed < bedMs) "Geen dutje meer: hij is dan ${duur(p.bed - t)} wakker, dus bed om ${klok(p.bed)} in plaats van ${minTekst(inst.bed)}."
                    else "Geen dutje meer. Bedtijdroutine vanaf ${klok(routineStart(p.bed))}, neerleggen om ${klok(p.bed)}.")
            }
        }
    }
    voed?.filter { !it.gedaan && !it.eerste && !it.bed }?.forEach {
        gepland += DagStap(it.tijd, null, "klok", if (it.laat) "Late voeding" else "Voeding", false)
    }
    val alles = (gedaan + gepland.filter { it.tijd > nu - 45 * MIN || it.soort == "op" }).sortedBy { it.tijd }
    return SlaapPlan(g, stand, nacht, opstaan, opLogged == null, volgende, alles, bedMs, voed)
}

private fun wekVolgende(d: Ev, nu: Long, g: SlaapGroep): Volgende {
    val wek = d.start + DUT_MAX * MIN
    return Volgende(
        "wek", "Slaapt", wek, wek - 15 * MIN, wek, null,
        if (nu - d.start < DUT_ECHT * MIN) "Korter dan ${DUT_ECHT} min telt niet als echt dutje. Wek hem uiterlijk om ${klok(wek)} (na 2 u) om op schema te blijven."
        else "Wek hem uiterlijk om ${klok(wek)} (na 2 u) om op schema te blijven, vooral het laatste dutje.",
    )
}

// ---- gaat het goed? ----

/** [niveau]: 0 = klopt met de regel, 1 = let op, 2 = bijsturen. */
class Oordeel(val niveau: Int, val tekst: String, val uitleg: String = "")

fun beoordeel(alle: List<Ev>, nu: Long, inst: SlaapInst, g: SlaapGroep, dagen: Long? = null): List<Oordeel> {
    val evs = zonderVoeding(alle, inst)
    if (g.berekenen == 0) return emptyList()
    val grens = dagGrens(nu)
    val datum = grens.dag()
    val sl = evs.filter { it.type == T.SLAAP && !it.weg && it.start <= nu && (it.eind ?: nu) >= grens }.sortedBy { it.start }
    val dutten = sl.filter { it.start >= grens && !isNacht(it.start, inst) }
    val nachten = sl.filter { it.start >= grens && isNacht(it.start, inst) }
    val op = sl.filter { it.start < grens && isNacht(it.start, inst) && it.eind != null }.maxOfOrNull { it.eind!! }
    val uit = mutableListOf<Oordeel>()
    if (dutten.isEmpty() && nachten.isEmpty() && op == null) return uit
    val voed = voedStappen(voedingen(evs, grens, nu), inst, dagen, datum, flesOverdag(evs, nu))

    // Wakkertijden.
    val goed = mutableListOf<String>()
    var vorige: Long? = op
    dutten.forEachIndexed { i, d ->
        val v = vorige
        if (v != null) {
            val w = d.start - v
            val grensMin = (if (i == 0) g.eerste else g.midden).toLong()
            val naam = "vóór slaapje ${i + 1}"
            when {
                w > (grensMin + 15) * MIN -> uit += Oordeel(2, "Wakker $naam: ${duur(w)} (max ${duur(grensMin * MIN)})", "Te lang wakker maakt overmoe. Leg hem morgen eerder neer, vanaf ${duur((grensMin - 30) * MIN)}.")
                w > grensMin * MIN -> uit += Oordeel(1, "Wakker $naam: ${duur(w)} (max ${duur(grensMin * MIN)})", "Net boven de regel. Leg hem de volgende keer iets eerder neer.")
                else -> goed += duur(w)
            }
        }
        val l = (d.eind ?: nu) - d.start
        if (d.eind != null && l < DUT_ECHT * MIN) {
            uit += Oordeel(1, "Slaapje ${i + 1}: ${duur(l)} (korter dan 30 min)", "Korter dan 30 min telt niet als echt dutje. Probeer hem rustig weer in slaap te krijgen, en maak de volgende wakkertijd korter (1–1,5 u).")
        } else if (d.eind != null && l > (DUT_MAX + 15) * MIN) {
            uit += Oordeel(1, "Slaapje ${i + 1}: ${duur(l)} (langer dan 2 u)", "Wek hem na ±2 u om op schema te blijven.")
        }
        vorige = d.eind
    }
    // Vaste tijden (schema 1 en 2): hoe ver zat elk slaapje van de klok?
    klokSlots(inst, g, datum)?.let { slots ->
        dutten.forEachIndexed { i, d ->
            val slot = slots.getOrNull(i) ?: return@forEachIndexed
            val af = (d.start - slot) / MIN
            if (kotlin.math.abs(af) > 30) uit += Oordeel(1, "Slaapje ${i + 1} om ${klok(d.start)} (vast: ${klok(slot)})", "${duur(kotlin.math.abs(af) * MIN)} ${if (af < 0) "eerder" else "later"} dan de vaste tijd. Schuift het steeds? Dan past de klok misschien niet bij hem: probeer schema 3.")
        }
    }
    // Laatste wakkertijd voor bed.
    val bed = nachten.firstOrNull()
    val vl = vorige
    if (vl != null && bed != null) {
        val w = bed.start - vl
        if (w > (g.laatste + 15) * MIN) uit += Oordeel(2, "Laatste wakkertijd: ${duur(w)} (max ${duur(g.laatste * MIN)})", "Morgen eerder naar bed of het laatste dutje eerder laten eindigen.")
        else if (w > g.laatste * MIN) uit += Oordeel(1, "Laatste wakkertijd: ${duur(w)} (max ${duur(g.laatste * MIN)})", "Net boven de regel: leg hem morgen iets eerder neer.")
        else goed += duur(w)
    }
    if (goed.isNotEmpty()) uit += Oordeel(0, "Wakkertijden binnen de regel: ${goed.joinToString(", ")}.")

    // Bedtijd en voedingen.
    if (bed != null) {
        val bedGepland = klokMs(datum, inst.bed)
        val verschil = (bed.start - bedGepland) / MIN
        if (verschil > 45) uit += Oordeel(1, "Naar bed om ${klok(bed.start)} (gepland ${minTekst(inst.bed)})", "${duur(verschil * MIN)} later dan gepland. Korte dutjes geven een latere bedtijd; wil je ${minTekst(inst.bed)}, laat dan het laatste dutje vallen.")
        else uit += Oordeel(0, "Naar bed om ${klok(bed.start)} (gepland ${minTekst(inst.bed)}).")
        if (g.bedvoeding && inst.voed && voed == null && voedingen(evs, bed.start - (ROUTINE + 30) * MIN, bed.start + 15 * MIN).isEmpty()) {
            uit += Oordeel(1, "Geen voeding rond bedtijd gelogd", "Dan wordt het lang tot de droomvoeding: voed hem in de bedtijdroutine, vanaf ${minTekst(inst.bed - ROUTINE)}.")
        }
    }
    val dagVoed = voedingen(evs, op ?: grens, minOf(nu, klokMs(datum, inst.bed)))
    val gat = dagVoed.zipWithNext { a, b -> b.start - a.start }.maxOrNull()
    if (gat != null && gat > 4 * UUR + 15 * MIN) uit += Oordeel(1, "Lang tussen voedingen: ${duur(gat)}", "Fles: elke 3–4 u (AAP), borst: 8–12× per dag. Groeit hij goed, dan is het prima.")
    voed?.let { stappen ->
        val gemist = stappen.filter { !it.gedaan && !it.eerste && it.tijd < nu - VOED_NA * MIN }
        val scheef = stappen.filter { it.gevoed != null && kotlin.math.abs(it.gevoed - it.tijd) > 20 * MIN }
        if (gemist.isNotEmpty()) uit += Oordeel(1, "Voeding niet gelogd: ${gemist.joinToString(", ") { klok(it.tijd) }}",
            "Wel gevoed maar niet gelogd? Log het alsnog. Zo niet: voed hem zo snel mogelijk en schuif de volgende niet naar voren. Het boek: een kwartier speling per voeding, meer niet.")
        if (scheef.isNotEmpty()) uit += Oordeel(1, "Voeding buiten de speling: ${scheef.joinToString(", ") { "${klok(it.tijd)} → ${klok(it.gevoed!!)}" }}",
            "Het boek: een kwartier speling per voeding. Te vroeg voeden geeft minder honger bij de volgende; probeer terug op de klok te komen.")
        if (gemist.isEmpty() && scheef.isEmpty() && stappen.any { it.gedaan }) uit += Oordeel(0, "Voedingen op de klok (±20 min).")
    }
    if (dutten.size > g.maxDutten) uit += Oordeel(0, "${dutten.size} dutjes (hoogstens ${g.maxDutten})")
    return uit.sortedByDescending { it.niveau }
}

fun oordeelKop(o: List<Oordeel>): String = when {
    o.isEmpty() -> "Nog niets gelogd vandaag"
    o.any { it.niveau == 2 } -> "Bijsturen"
    o.any { it.niveau == 1 } -> "Let op"
    else -> "Op schema"
}

// ---- week ----

class WeekDag(
    val dag: LocalDate, val dutten: Int, val dutMin: Long, val nachtMin: Long, val langsteNacht: Long?,
    val opstaan: Int?, val bed: Int?, val voedingen: Int,
)

fun weekStats(evs: List<Ev>, nu: Long, inst: SlaapInst, dagen: Int = 7): List<WeekDag> {
    val sl = evs.filter { it.type == T.SLAAP && !it.weg }.sortedBy { it.start }
    val voed = evs.filter { !it.weg && (it.type == T.BORST || it.type == T.FLES) }
    return (dagen - 1 downTo 0).map { terug ->
        val d = nu.dag().minusDays(terug.toLong())
        val van = d.ms()
        val tot = d.plusDays(1).ms()
        fun knip(s: Ev) = ((minOf(s.eind ?: nu, tot) - maxOf(s.start, van))).coerceAtLeast(0)
        val dag = sl.filter { it.start < tot && (it.eind ?: nu) > van }
        val dutten = dag.filter { it.start in van until tot && !isNacht(it.start, inst) }
        val nachtDeel = dag.filter { isNacht(it.start, inst) }
        val avond = sl.filter { isNacht(it.start, inst) && it.start in klokMs(d, inst.bed - ROUTINE) until klokMs(d.plusDays(1), DAGGRENS) }
        val ochtend = sl.filter { isNacht(it.start, inst) && it.eind != null && it.eind in klokMs(d, DAGGRENS) until klokMs(d, 12 * 60) }.maxOfOrNull { it.eind!! }
        WeekDag(
            d, dutten.size, dutten.sumOf { knip(it) } / MIN, nachtDeel.sumOf { knip(it) } / MIN,
            avond.maxOfOrNull { (it.eind ?: nu) - it.start }?.let { it / MIN },
            ochtend?.let { minuutVanDag(it) }, avond.firstOrNull()?.start?.let { minuutVanDag(it) },
            voed.count { it.start in van until tot },
        )
    }
}

// ---- borst of fles ----

/** Wat er overdag (06:00–21:30) de laatste dagen gevoed is, uit het logboek: borst (sessies) en fles. */
class VoedRef(val borstN: Int, val borstMin: Int?, val flesN: Int, val flesMl: Int?, val dagen: Int)

private fun overdag(ms: Long) = minuutVanDag(ms) in 6 * 60 until 21 * 60 + 30

fun overdagVoedingen(evs: List<Ev>, nu: Long, dagen: Int = 3): VoedRef {
    val van = nu.dag().minusDays(dagen - 1L).ms()
    val borst = sessies(evs, T.BORST).filter { it.ev.start in van..nu && overdag(it.ev.start) }
    val fles = evs.filter { !it.weg && it.type == T.FLES && it.start in van..nu && overdag(it.start) }
    val min = borst.map { (it.ms("L", nu) + it.ms("R", nu)) / MIN }.filter { it > 0 }
    val ml = fles.mapNotNull { it.ml }.filter { it > 0 }
    return VoedRef(borst.size, min.takeIf { it.isNotEmpty() }?.average()?.toInt(), fles.size, ml.takeIf { it.isNotEmpty() }?.average()?.toInt(), dagen)
}

/** Droomvoedingen van de laatste nachten: voedingen tussen 21:30 en 01:00. */
fun droomVoedingen(evs: List<Ev>, nu: Long, nachten: Int = 7): List<Ev> {
    val van = nu - nachten * DAG
    return (sessies(evs, T.BORST).map { it.ev } + evs.filter { !it.weg && it.type == T.FLES })
        .filter { it.start in van..nu && minuutVanDag(it.start).let { m -> m >= 21 * 60 + 30 || m < 60 } }
}

/** Waarmee de droomvoeding gegeven wordt: de keuze, of automatisch de meerderheid van de laatste nachten, anders fles. */
fun droomVia(evs: List<Ev>, nu: Long, inst: SlaapInst): String {
    if (inst.via != "auto") return inst.via
    val d = droomVoedingen(evs, nu)
    val borst = d.count { it.type == T.BORST }
    val fles = d.count { it.type == T.FLES }
    return if (borst > fles) "borst" else "fles"
}

/** Een zin over de droomvoeding: waarmee, en wat je daarbij overdag gewend bent (de baby bepaalt de hoeveelheid). */
fun droomTekst(evs: List<Ev>, nu: Long, inst: SlaapInst): String {
    val via = droomVia(evs, nu, inst)
    val d = droomVoedingen(evs, nu)
    val r = overdagVoedingen(evs, nu)
    val eerder = if (via == "fles") d.filter { it.type == T.FLES }.mapNotNull { it.ml }.filter { it > 0 }.takeIf { it.isNotEmpty() }?.average()?.toInt() else null
    return if (via == "fles") "Met de fles." + (eerder?.let { " De laatste droomvoedingen ±$it ml." } ?: r.flesMl?.let { " Overdag gaf je gemiddeld $it ml." }.orEmpty()) + " Er is geen vaste hoeveelheid: hij bepaalt."
    else "Aan de borst." + (r.borstMin?.let { " Overdag duurt een voeding gemiddeld $it min." }.orEmpty()) + " Er is geen vaste duur: hij bepaalt."
}
