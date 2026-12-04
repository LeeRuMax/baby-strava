@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.leerumax.babystrava

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Sprongen in de eerste 20 maanden, in dagen na de uitgerekende datum: lastige fase van [van] tot [tot] (exclusief),
 * daarna vaardigheden tot de volgende sprong. Dagen en namen zoals in "Oei, ik groei!" (nagemeten op hun schema);
 * de teksten zijn eigen, op basis van algemene ontwikkeling (JGZ).
 */
class Sprong(
    val nr: Int, val van: Int, val tot: Int, val titel: String, val wat: String,
    val tips: List<String>, val spel: List<String>, val kunsten: List<String>,
    /** Einde van de vaardighedenfase (exclusief) = begin van de volgende sprong; na de laatste nog 4 weken. */
    val eind: Int = tot + 28,
) {
    /** Dezelfde sprong met andere dagen: het schema van déze baby, zie [sprongenVan]. */
    fun met(van: Int = this.van, tot: Int = this.tot, eind: Int = this.eind) = Sprong(nr, van, tot, titel, wat, tips, spel, kunsten, eind)
}

private val BOEK = listOf(
    Sprong(
        1, 32, 39, "Sensaties",
        "Je baby's zintuigen worden scherper en ook vanbinnen verandert veel, zoals de spijsvertering. Alles voelt, " +
            "klinkt en ruikt ineens anders. Dat is veel tegelijk: vaker drinken, meer huilen en vooral bij jou willen zijn " +
            "hoort erbij. Daarna kijkt je baby alerter en bewuster rond.",
        listOf("Houd prikkels laag: gedimd licht, rustige stem.", "Huid-op-huid of de draagzak kalmeert.",
            "Een warm badje of een zachte massage helpt bij het inslapen.", "Troost om de beurt, zodat jullie allebei rust pakken."),
        listOf("Je gezicht op 20 à 30 cm en langzaam praten.", "Een zwart-wit plaatje naast de commode.",
            "Zacht zingen of neuriën terwijl je wiegt.", "Huid-op-huid liggen en rustig over het ruggetje strijken.", "Langzaam door de kamer lopen en vertellen wat jullie zien."),
        listOf("Kijkt je langer aan", "Eerste echte lachje", "Wordt stil van je stem", "Kijkt naar licht en ramen",
            "Maakt kleine keelgeluidjes", "Is langer wakker en alerter", "Schrikt en trilt minder", "Huilt voor het eerst echte tranen"),
    ),
    Sprong(
        2, 53, 67, "Patronen",
        "Je baby gaat patronen zien: vormen, licht en schaduw, de eigen handjes en voetjes. Ook in het eigen lijfje: " +
            "een houding even vasthouden, een klankje maken en ernaar luisteren. Bewegingen zijn nog schokkerig. Even " +
            "klieriger en slechter slapen is normaal.",
        listOf("Korte wakkere momentjes zijn genoeg; stop als je baby wegkijkt.", "Laat je baby de eigen handjes rustig bekijken."),
        listOf("Een handje vasthouden en er een liedje bij zingen.", "Een lichte rammelaar in het handje leggen.",
            "Samen naar bewegende blaadjes of een mobiel kijken.", "Klankjes nadoen: je baby zegt 'aa', jij zegt het terug en wacht.", "Fietsen met de beentjes op het aankleedkussen."),
        listOf("Bekijkt de eigen handjes", "Ontdekt de eigen voetjes", "Maakt klinkers (aa, oe)", "Tilt op de buik het hoofdje even op",
            "Houdt het hoofdje even rechtop", "Slaat naar iets wat hangt", "Draait het hoofdje naar geluid of iets interessants",
            "Kijkt graag naar bewegende dingen, zoals een gordijn of bladeren"),
    ),
    Sprong(
        3, 81, 88, "Vloeiende overgangen",
        "Bewegingen worden minder schokkerig, de ogen volgen soepel en de stem gaat op en neer. Je baby merkt " +
            "verschil tussen langzaam en snel, zacht en hard.",
        listOf("Geef tijd op de buik op een speelkleed.", "Praat terug als je baby brabbelt: wacht, antwoord, wacht."),
        listOf("Een speeltje langzaam van links naar rechts bewegen.", "Een 'gesprekje' met hoge en lage geluidjes.",
            "Vliegtuigje: je baby stevig vasthouden en rustig door de lucht laten zweven.", "Zacht op en neer wippen op je knieën met een versje.", "Met een doekje of veertje langzaam over armpjes en beentjes strijken."),
        listOf("Volgt een speeltje van links naar rechts", "Draait het hoofdje soepel mee", "Houdt het hoofdje bijna zonder steun",
            "Brabbelt hoog en laag", "Gilt van plezier", "Houdt een rammelaar vast als je die aanreikt", "Stopt alles in de mond",
            "Pakt de voetjes of stopt de teentjes in de mond", "Blaast spuugbelletjes"),
    ),
    Sprong(
        4, 102, 137, "Gebeurtenissen",
        "Je baby ziet korte gebeurtenissen als één geheel: een bal die stuitert, een hand die pakt en naar zich toe " +
            "trekt, klanken die herhaald worden (ba-ba). De langste lastige periode: slapen en drinken gaan vaak moeizamer, " +
            "ook doordat alles zo afleidt.",
        listOf("Voeden in een rustige, donkere kamer helpt bij afleiding.", "Houd het ritme aan, ook als het even niet lukt.", "Het gaat over; dit is geen terugval."),
        listOf("Een rammelaar die geluid maakt als je baby schudt.", "Kiekeboe met een doekje.",
            "Een bal laten rollen of stuiteren en hem samen nakijken.", "Samen in de spiegel kijken en gekke gezichten trekken.", "Een speeltje net buiten bereik leggen, zodat je baby ernaartoe wil.", "Een liedje met gebaren, steeds op dezelfde manier."),
        listOf("Rolt van buik naar rug of andersom", "Steunt op de onderarmen", "Duwt zich op gestrekte armen op", "Schuift of kruipt achteruit",
            "Pakt een speeltje en brengt het naar de mond", "Geeft een speeltje over van hand naar hand", "Schudt een rammelaar om het geluid",
            "Brabbelt ba-ba, da-da of ma-ma", "Reageert op de eigen naam", "Lacht of schrikt van zichzelf in de spiegel"),
    ),
    Sprong(
        5, 158, 186, "Relaties",
        "Je baby snapt dat dingen afstand tot elkaar hebben: in, op, onder, naast. En dat jij weg kunt lopen. " +
            "Eenkennigheid en huilen als je de kamer uitloopt horen hierbij. Dingen laten vallen om te zien hoe ze vallen " +
            "is nu een spel.",
        listOf("Zeg dag en kom terug: zo leert je baby dat weg niet voor altijd is.", "Laat vreemden rustig wennen, op jouw arm."),
        listOf("Een speeltje onder een doek verstoppen.", "Ballen over de grond rollen.",
            "Blokken in een bak doen en de bak weer leeggooien.", "Kiekeboe achter de deur of de bank: weg en weer terug.", "Samen over een berg kussens kruipen.", "Een toren van bekers bouwen die je baby mag omgooien."),
        listOf("Huilt als je de kamer uitloopt", "Kruipt je achterna", "Kijkt in, onder en achter dingen", "Laat dingen expres vallen",
            "Doet dingen in een bak en haalt ze er weer uit", "Pakt kleine dingen tussen duim en wijsvinger", "Gaat zelf zitten",
            "Trekt zich op aan de bank", "Loopt langs de meubels", "Zwaait dag of klapt in de handjes", "Begrijpt een korte vraag (waar is de bal?)"),
    ),
    Sprong(
        6, 235, 263, "Categorieën",
        "Je baby gaat dingen in groepjes indelen: dieren, eten, mensen. Ook gevoelens worden herkend, en je baby " +
            "ontdekt dat hij kan doen wat jij doet: de rollen omdraaien.",
        listOf("Benoem wat je baby bekijkt of aanwijst.", "Maak het huis veilig: je baby komt overal bij."),
        listOf("Plaatjesboek met dieren en hun geluiden.", "Blokjes op kleur in twee bakjes.",
            "Buiten voelen: gras, zand, blaadjes en water.", "Lichaamsdelen aanwijzen: waar is je neus?", "Sorteren bij het opruimen: alle auto's bij elkaar, alle blokken bij elkaar."),
        listOf("Herkent dieren in een boekje", "Legt speelgoed bij elkaar dat hetzelfde is", "Speelt zelf kiekeboe",
            "Kent de namen van dingen als tandenborstel of sok", "Doet anderen na", "Doet extra lief om iets gedaan te krijgen",
            "Wordt voor het eerst jaloers", "Geeft jou de fles of een hapje"),
    ),
    Sprong(
        7, 291, 326, "Opeenvolgingen",
        "Je baby ontdekt dat dingen in een volgorde gaan: eerst dit, dan dat. Puzzelen, iets aanwijzen en laten " +
            "benoemen, blokken in elkaar zetten. Zelf willen doen, en boos als het niet lukt.",
        listOf("Laat het proberen voor je helpt.", "Doe het langzaam voor, stap voor stap."),
        listOf("Samen een vormenstoof of eenvoudige puzzel doen.", "Samen een deksel op een pan leggen.",
            "Bekers in elkaar zetten en op elkaar stapelen.", "Laten helpen bij het uitkleden: eerst de sokken, dan de broek.", "Een bal door een koker laten rollen en kijken waar hij uitkomt."),
        listOf("Wijst iets aan en wil dat je het benoemt", "Wijst lichaamsdelen aan", "Zegt nee-nee", "Probeert blokken op of in elkaar te zetten",
            "Probeert een eenvoudige puzzel of vormenstoof", "Krast met een krijtje", "Rijdt met een autootje en zegt vroem",
            "Klimt achteruit van de bank af", "Doet iets in een doos, de deksel erop en weer eraf"),
    ),
    Sprong(
        8, 354, 382, "Programma's",
        "Je kind ziet dagelijkse dingen als een geheel met een doel: aankleden, eten, opruimen, boodschappen doen. " +
            "Het wil meedoen en begint er zelf aan, ook met de pop of knuffel.",
        listOf("Geef twee keuzes in plaats van een open vraag.", "Laat meehelpen, ook als het langer duurt."),
        listOf("Samen opruimen met een liedje.", "Een tasje inpakken en uitpakken.",
            "Meehelpen met de was: de sokken in de mand.", "De knuffel eten geven en naar bed brengen.", "Samen de planten water geven.", "Een hindernisbaan van kussens en een tunnel van een doos."),
        listOf("Steekt een arm in de mouw bij het aankleden", "Ruimt iets op als je het vraagt", "Doet mee met vegen of afstoffen",
            "Roert met een lepel in een kopje", "Haalt jas of tas als jullie weggaan", "Probeert zelf te eten met een lepel",
            "Bouwt een torentje van drie blokken", "Geeft de pop eten of doet de pop in bad", "Begrijpt wat er gebeurt op plaatjes of in een filmpje"),
    ),
    Sprong(
        9, 417, 452, "Principes",
        "Je kind bedenkt manieren om iets voor elkaar te krijgen: kiezen, onderhandelen, extra lief doen of juist " +
            "doordrammen. Het probeert uit wat ja en nee betekenen en doet anderen veel na. Driftbuien horen erbij.",
        listOf("Blijf rustig en voorspelbaar; zeg kort wat wel mag.", "Na een driftbui: troosten, niet uitleggen."),
        listOf("Rollenspel: koken, telefoneren, poppen verzorgen.", "Een torentje bouwen en omgooien.",
            "Een knuffel verstoppen en samen zoeken.", "Laten kiezen: welke beker, welk boekje?", "Gekke bekken: jij doet voor, je kind doet na, en andersom.", "Tekenen met dikke krijtjes op een groot vel."),
        listOf("Kiest bewust: dit wel, dat niet", "Wil meebeslissen als een ander iets doet", "Is bezitterig met speelgoed",
            "Doet grote mensen en andere kinderen na", "Verstopt iets en haalt het later weer tevoorschijn", "Zoekt grenzen op en kijkt dan naar jou",
            "Probeert met lief doen of doordrammen zijn zin te krijgen", "Laat een ander doen wat hij zelf nog niet kan"),
    ),
    Sprong(
        10, 494, 529, "Systemen",
        "Je kind ziet zichzelf als iemand apart, met een eigen wil en een eigen gezin. Er komt een geweten: wat mag " +
            "wel en wat niet. Fantasiespel en weten wat van wie is groeien snel.",
        listOf("Geef het een eigen plekje en eigen spulletjes.", "Speel mee in de fantasie."),
        listOf("Samen in de spiegel kijken en benoemen.", "Een knuffel eten geven en in bed leggen.",
            "Foto's van de familie bekijken en iedereen benoemen.", "Samen 'koken' met pannetjes en lepels.", "Een eigen taakje geven: de schoenen bij de deur zetten.", "Buiten op ontdekking: steentjes en takjes verzamelen."),
        listOf("Herkent zichzelf in de spiegel", "Zegt ik of de eigen naam", "Wil zelf kiezen, bijvoorbeeld kleren", "Troost een ander",
            "Speelt dat de pop eet of slaapt", "Weet precies wat van wie is", "Wijst de weg naar de supermarkt of het park",
            "Verstopt zich en wil gevonden worden", "Weet wanneer iets niet mag en zegt zelf nee"),
    ),
)

/** Video's van de uitgever op YouTube (Engels), afgespeeld met de YouTube-speler in de app. */
val SPRONG_VIDEO = mapOf(1 to "IH7eR3m8Lmk", 2 to "1qZ7AnFfcDI", 3 to "3cRt3p1dlKM", 4 to "9EEiJGbEs0c")
const val SPRONGEN_UITLEG_VIDEO = "ZfzYLF-9ufI"

/** De sprongen zoals het boek ze plaatst. Voor een baby met eigen data: [sprongenVan]. */
val SPRONGEN: List<Sprong> = BOEK.mapIndexed { i, s -> s.met(eind = BOEK.getOrNull(i + 1)?.van ?: (s.tot + 28)) }

fun Sprong.lastig(d: Long) = d >= van && d < tot
fun Sprong.vaardig(d: Long) = d >= tot && d < eind

/** Een stuk van de tijdlijn: rust vóór sprong 1 (soort 0), lastig (1), vaardigheden (2) of de drie H's (3). [tot] exclusief. */
class Periode(val van: Int, val tot: Int, val soort: Int)

/** Week 28,5–30,5: huileriger, hangeriger, humeuriger (de drie H's), maar geen sprong. */
const val DRIE_H_VAN = 200
const val DRIE_H_TOT = 214

/** De tijdlijn voor dit schema, doorlopend zonder gaten. */
fun fasenVan(sp: List<Sprong>): List<Periode> =
    (listOf(Periode(0, sp.first().van, 0)) + sp.flatMap { listOf(Periode(it.van, it.tot, 1), Periode(it.tot, it.eind, 2)) })
        .flatMap { f ->
            if (f.soort == 2 && DRIE_H_VAN > f.van && DRIE_H_TOT < f.tot) listOf(Periode(f.van, DRIE_H_VAN, 2), Periode(DRIE_H_VAN, DRIE_H_TOT, 3), Periode(DRIE_H_TOT, f.tot, 2))
            else listOf(f)
        }

val FASEN: List<Periode> = fasenVan(SPRONGEN)

/** Weken waarin de kans op hangerig het grootst is (onweer) en waarin je baby meestal het zonnetje in huis is (zon), per sprong. */
val ONWEER = listOf(5.0, 8.0, 12.0, 17.0, 26.0, 36.0, 44.0, 53.0, 61.5, 72.5)
val ZON = listOf(6.0, 10.0, 13.0, 21.0, 31.0, 39.0, 49.0, 58.0, 66.0, 79.0)
val ICONEN: List<Pair<Int, Int>> =
    ONWEER.map { (it * 7).roundToInt() to R.drawable.ic_thunderstorm } + ZON.map { (it * 7).roundToInt() to R.drawable.ic_partly_cloudy_day }

/** Een onweer- of zonicoon op de tijdlijn: dag, tekening, bij welke sprong hij hoort en welke lijst hij opent (0 = signalen, 1 = vaardigheden). */
class Weer(val dag: Int, val icoon: Int, val sprong: Int, val lijst: Int)

val WEER: List<Weer> =
    ONWEER.mapIndexed { i, w -> Weer((w * 7).roundToInt(), R.drawable.ic_thunderstorm, i + 1, 0) } +
        ZON.mapIndexed { i, w -> Weer((w * 7).roundToInt(), R.drawable.ic_partly_cloudy_day, i + 1, 1) }

/**
 * Onweer en zon voor dit schema. Bij een aangepaste sprong schuiven ze mee (het onweer met het begin, de zon met het einde van het
 * onweer) en blijven in hun fase; de rest staat op de week van het boek.
 */
fun weerVan(sp: List<Sprong>): List<Weer> {
    if (sp === SPRONGEN) return WEER
    fun plek(s: Sprong, onweer: Boolean): Int {
        val b = SPRONGEN[s.nr - 1]
        val basis = ((if (onweer) ONWEER else ZON)[s.nr - 1] * 7).roundToInt()
        if (s.van == b.van && s.tot == b.tot && s.eind == b.eind) return basis
        return if (onweer) (basis + s.van - b.van).coerceIn(s.van, s.tot - 1) else (basis + s.tot - b.tot).coerceIn(s.tot, s.eind - 1)
    }
    return sp.map { Weer(plek(it, true), R.drawable.ic_thunderstorm, it.nr, 0) } + sp.map { Weer(plek(it, false), R.drawable.ic_partly_cloudy_day, it.nr, 1) }
}

/** Waar een stuk van de tijdlijn naartoe leidt: (sprong, lijst). Lastig = signalen, vaardigheden = vaardigheden; rust en de drie H's nergens. */
fun Periode.doel(sp: List<Sprong> = SPRONGEN): Pair<Int, Int>? {
    val lijst = when (soort) { 1 -> 0; 2 -> 1; else -> return null }
    return sp.lastOrNull { it.van <= van }?.let { it.nr to lijst }
}

/**
 * Signalen van de lastige fase, in eigen woorden. Ze stapelen zich op: bij sprong 1 alleen huilen, dicht bij je willen zijn
 * en slecht slapen; later komen er meer bij (zoals in het boek per sprong). [van]..[tot] = de sprongen waarbij het hoort.
 */
class Signaal(val tekst: String, val van: Int, val tot: Int = 10)

val SIGNAALPOT = listOf(
    Signaal("Huilt vaker en is sneller van slag", 1),
    Signaal("Wil dicht bij je zijn: vasthouden, dragen of aanleggen", 1),
    Signaal("Slaapt slechter", 1),
    Signaal("Wil steeds beziggehouden worden", 2),
    Signaal("Heeft minder trek", 2),
    Signaal("Is eenkennig bij vreemden", 2),
    Signaal("Zuigt vaker op duim of vingers", 2, 9),
    Signaal("Is stiller, brabbelt minder of is minder levendig", 3, 7),
    Signaal("Heeft meer steun nodig voor het hoofdje", 4, 4),
    Signaal("Stemming slaat snel om: vrolijk en dan ineens huilen", 4),
    Signaal("Wil niet verschoond of aangekleed worden", 5, 9),
    Signaal("Zoekt vaker een knuffel", 5),
    Signaal("Doet extra lief of juist babyachtig", 6),
    Signaal("Heeft driftbuien", 6),
    Signaal("Lijkt nachtmerries te hebben", 6),
    Signaal("Zit soms stil voor zich uit te staren", 6),
    Signaal("Is jaloers of ondeugend", 7),
)

/** De signalen van sprong [s], met hun vaste nummer in [SIGNAALPOT] (voor het id). */
fun signalenVan(s: Sprong): List<Pair<Int, String>> = SIGNAALPOT.withIndex().filter { s.nr in it.value.van..it.value.tot }.map { it.index to it.value.tekst }

fun signaalId(s: Sprong, i: Int) = "signaal.${s.nr}.$i"

fun kunstId(s: Sprong, i: Int) = "kunst.${s.nr}.$i"

/** Spelletje [i] van sprong [s] gedaan (zelfde soort regel als een vaardigheid, eigen id). */
fun spelId(s: Sprong, i: Int) = "spel.${s.nr}.$i"

/** Sprongen tellen vanaf de uitgerekende datum (baby.eind); niet ingevuld = de geboortedatum. */
fun sprongRef(baby: Ev?): Long? = baby?.takeIf { !it.weg }?.let { b -> b.eind?.takeIf { it > 0 } ?: b.start.takeIf { it > 0 } }

fun sprongDag(baby: Ev?, nu: Long): Long? = sprongRef(baby)?.let { ChronoUnit.DAYS.between(it.dag(), nu.dag()) }

/** De sprong waarvan dag [dag] in de lastige fase valt. */
fun sprongIn(dag: Long?, sp: List<Sprong> = SPRONGEN): Sprong? = dag?.let { d -> sp.find { it.lastig(d) } }

fun volgendeSprong(dag: Long?, sp: List<Sprong> = SPRONGEN): Sprong? = dag?.let { d -> sp.firstOrNull { it.van > d } }

/** De sprong van nu: de lopende (lastig of vaardigheden), anders de eerstvolgende; na de laatste blijft het de laatste. */
fun dezeSprong(d: Long, sp: List<Sprong> = SPRONGEN): Sprong = sp.firstOrNull { d < it.eind } ?: sp.last()

/** De sprong waar een datum in het dagboek bij hoort; null = vóór sprong 1. */
fun sprongVan(d: Long, sp: List<Sprong> = SPRONGEN): Sprong? = sp.lastOrNull { it.van <= d }

fun sprongMs(ref: Long, dag: Int): Long = ref.dag().plusDays(dag.toLong()).ms()

/** Id van de regel met de aangepaste data van sprong [nr]. */
fun sprongDatumId(nr: Int) = "sd.$nr"

/**
 * De sprongen van déze baby: het boekschema met de data die jullie zelf invulden (regel "sd.<nr>": [Ev.start] = begin van het onweer,
 * [Ev.eind] = eerste dag zonder onweer; leeg = zoals het boek). Past alleen het begin aan, dan schuift het einde mee met de lengte van
 * het boek. De vaardigheden lopen door tot de volgende sprong begint. De sprongen blijven op volgorde: een begin ligt minstens een dag
 * na het einde van de vorige sprong.
 */
fun sprongenVan(baby: Ev?, evs: List<Ev>): List<Sprong> {
    val ref = sprongRef(baby) ?: return SPRONGEN
    val aangepast = evs.filter { it.type == T.SPRONGDATUM && !it.weg }.associateBy { it.id }
    if (aangepast.isEmpty()) return SPRONGEN
    fun dag(ms: Long) = ChronoUnit.DAYS.between(ref.dag(), ms.dag()).toInt()
    var vorigeTot = 0
    val s = SPRONGEN.map { b ->
        val a = aangepast[sprongDatumId(b.nr)]
        val van = maxOf(a?.start?.takeIf { it > 0 }?.let(::dag) ?: b.van, vorigeTot + 1)
        val tot = maxOf(a?.eind?.takeIf { it > 0 }?.let(::dag) ?: (van + (b.tot - b.van)), van + 1)
        vorigeTot = tot
        b.met(van = van, tot = tot)
    }
    return s.mapIndexed { i, x -> x.met(eind = s.getOrNull(i + 1)?.van ?: (x.tot + 28)) }
}

/** Slaat de data van sprong [nr] op ([begin] en [einde] in ms, null = zoals het boek). Beide leeg = terug naar het boek. */
fun zetSprongDatum(db: Db, evs: List<Ev>, nr: Int, begin: Long?, einde: Long?) {
    val oud = evs.find { it.id == sprongDatumId(nr) }
    if (begin == null && einde == null) { oud?.takeIf { !it.weg }?.let { db.put(it.copy(weg = true)) }; return }
    db.put((oud ?: Ev(sprongDatumId(nr), T.SPRONGDATUM, 0, kant = nr.toString())).copy(start = begin?.dag()?.ms() ?: 0, eind = einde?.dag()?.ms(), weg = false))
}

/**
 * Waarom [begin] en [einde] (dagen na de uitgerekende datum, null = zoals het boek) niet kunnen voor sprong [nr], of null als het kan.
 * [sp] zijn de sprongen zoals ze nu staan: de buren bepalen wat mag.
 */
fun sprongDatumFout(nr: Int, begin: Int?, einde: Int?, sp: List<Sprong>): String? {
    val b = SPRONGEN[nr - 1]
    val van = begin ?: b.van
    val tot = einde ?: (van + (b.tot - b.van))
    val vorige = sp.getOrNull(nr - 2)
    val volgende = sp.getOrNull(nr)
    return when {
        van < 1 -> "Het begin ligt te vroeg."
        vorige != null && van <= vorige.tot -> "Het begin moet na het einde van het onweer van sprong ${vorige.nr} liggen."
        tot <= van -> "Het einde van het onweer moet na het begin liggen."
        volgende != null && tot >= volgende.van -> "Het onweer moet voorbij zijn voordat sprong ${volgende.nr} begint."
        else -> null
    }
}

fun dagTekst(n: Long) = "$n ${if (n == 1L) "dag" else "dagen"}"

fun faseTekst(s: Sprong, d: Long): String = when {
    d < s.van -> "begint over ${dagTekst(s.van - d)}"
    d >= DRIE_H_VAN && d < DRIE_H_TOT && s.vaardig(d) -> "De drie H's | nog ${dagTekst(DRIE_H_TOT - d)}"
    s.lastig(d) -> "Lastige fase | nog ${dagTekst(s.tot - d)}"
    s.vaardig(d) -> "Vaardigheden | nog ${dagTekst(s.eind - d)}"
    else -> "voorbij"
}

const val SPRONGEN_UITLEG = "Rond bepaalde weken worden veel baby's een tijdje onrustiger: meer huilen, hangen en slechter slapen. " +
    "Daarna laat je baby vaak iets nieuws zien. Dat heet een sprong: eerst de lastige fase (geel, onweer), daarna de " +
    "vaardigheden (groen, zon). De weken tellen vanaf de uitgerekende datum, omdat de hersenen vanaf de conceptie groeien. " +
    "Een indeling, geen wet: niet elk kind volgt het schema precies."

private val kortFormaat = SimpleDateFormat("d MMM yyyy", Locale("nl", "NL")) // met jaartal: het schema loopt over twee jaar

private fun kort(ms: Long) = kortFormaat.format(Date(ms))

/** Het gekochte "Oei, ik groei!" openen, als het op deze telefoon staat (gezocht op naam in de launcher). */
fun oeiIkGroei(ctx: Context): Intent? {
    val pm = ctx.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(launcher, 0)
        .firstOrNull { it.loadLabel(pm).toString().contains("groei", ignoreCase = true) && it.activityInfo.packageName != ctx.packageName }
        ?.let { pm.getLaunchIntentForPackage(it.activityInfo.packageName) }
}

// ---- de balk ----

/**
 * Tijdlijn van dag [a] tot [b] (exclusief): geel = lastig, groen = vaardigheden, roze = de drie H's, grijs = rust.
 * Onweer en zon staan op hun week. De fase van nu krijgt een oranje rand; vandaag is een stippellijn met "Vandaag"
 * eronder, of in de weekweergave ([weken]: dunne balk, weeknummers, groen per week) een stip.
 */
@Composable
fun SprongBalk(
    ref: Long, a: Int, b: Int, d: Long?, weken: Boolean, metEind: Boolean, hoog: Dp = 44.dp,
    sp: List<Sprong> = SPRONGEN, klik: ((sprong: Int, lijst: Int) -> Unit)? = null,
) {
    val fasen = remember(sp) { fasenVan(sp) }
    val n = b - a
    val laatste = minOf(b, fasen.last().tot)
    val stukken = fasen.flatMap { f ->
        val x = maxOf(f.van, a)
        val y = minOf(f.tot, b)
        when {
            y <= x -> emptyList()
            weken && (f.soort == 0 || f.soort == 2) -> (x until y).filter { it == x || it % 7 == 0 }.let { s -> s.zip(s.drop(1) + y) }.map { (p, q) -> Triple(f, p, q) }
            else -> listOf(Triple(f, x, y))
        }
    }
    val leeg = n - stukken.sumOf { it.third - it.second }
    val rand = MaterialTheme.colorScheme.primary
    val inkt = MaterialTheme.colorScheme.onSurface
    val vandaag = d?.takeIf { it >= a && it < laatste }?.let { (it - a + 0.5f) / n }
    val weer = remember(sp) { weerVan(sp) }.filter { it.dag in a until laatste }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (weken && weer.isNotEmpty()) OpPlek(weer.map { (it.dag - a).toFloat() / n }, midden = true) { weer.forEach { WeerIcoon(it, inkt, klik) } }
        Box(Modifier.fillMaxWidth().height(if (weken) 14.dp else hoog)) {
            Row(Modifier.fillMaxSize()) {
                stukken.forEach { (f, x, y) ->
                    val hoek = if (weken) 4.dp else 12.dp
                    val vorm = RoundedCornerShape(
                        topStart = if (x == f.van) hoek else 0.dp, bottomStart = if (x == f.van) hoek else 0.dp,
                        topEnd = if (y == f.tot) hoek else 0.dp, bottomEnd = if (y == f.tot) hoek else 0.dp,
                    )
                    val nu = f.soort != 0 && d != null && d >= f.van && d < f.tot
                    Box(
                        Modifier.weight((y - x).toFloat()).fillMaxHeight().padding(horizontal = 1.5.dp).clip(vorm)
                            .background(
                                when (f.soort) {
                                    1 -> MaterialTheme.colorScheme.primaryContainer
                                    2 -> MaterialTheme.colorScheme.secondaryContainer
                                    3 -> MaterialTheme.colorScheme.errorContainer
                                    else -> MaterialTheme.colorScheme.outline
                                },
                            )
                            .then(if (nu && !weken) Modifier.border(3.dp, rand, vorm) else Modifier)
                            .then(
                                f.doel(sp)?.takeIf { klik != null }?.let { (nr, lijst) ->
                                    Modifier.clickable { klik!!(nr, lijst) }.semantics {
                                        contentDescription = (if (lijst == 0) "Lastige fase van sprong $nr" else "Vaardigheden na sprong $nr") + ", tik voor de lijst"
                                    }
                                } ?: Modifier,
                            ),
                    )
                }
                if (leeg > 0) Spacer(Modifier.weight(leeg.toFloat()))
            }
            if (!weken && weer.isNotEmpty()) OpPlek(weer.map { (it.dag - a).toFloat() / n }, midden = true, Modifier.matchParentSize()) {
                weer.forEach { WeerIcoon(it, inkt, klik) }
            }
            if (vandaag != null) Canvas(Modifier.matchParentSize()) {
                val x = size.width * vandaag
                if (weken) drawCircle(inkt, 4.dp.toPx(), Offset(x, size.height / 2))
                else drawLine(inkt.copy(alpha = .6f), Offset(x, 4f), Offset(x, size.height - 4f), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            }
        }
        val stap = if (weken) 7 else 7 * ceil(n / 28.0).toInt()
        val ticks = (if (weken) (a + 6) / 7 * 7 else a).let { s -> (s..laatste step stap).filter { it < laatste || metEind } }
        Etiketten(ticks.map { (it - a).toFloat() / n to if (weken) "${it / 7}" else kort(sprongMs(ref, it)) }, vandaag.takeIf { !weken })
    }
}

/** Onweer of zon op de tijdlijn; met [klik] een tikbaar rondje (36 dp) dat de lijst van die sprong opent. */
@Composable
private fun WeerIcoon(w: Weer, kleur: Color, klik: ((Int, Int) -> Unit)?) {
    if (klik == null) { Icoon(w.icoon, tint = kleur); return }
    Box(
        Modifier.size(36.dp).clip(CircleShape).clickable { klik(w.sprong, w.lijst) }
            .semantics { contentDescription = (if (w.lijst == 0) "Signalen van sprong " else "Vaardigheden van sprong ") + w.sprong },
        contentAlignment = Alignment.Center,
    ) { Icoon(w.icoon, tint = kleur) }
}

/** Zet elk kind op zijn plek (fractie van de breedte): gecentreerd of links uitgelijnd, verticaal in het midden, nooit buiten de rand. */
@Composable
private fun OpPlek(plekken: List<Float>, midden: Boolean, modifier: Modifier = Modifier, inhoud: @Composable () -> Unit) {
    Layout(inhoud, modifier.fillMaxWidth()) { m, c ->
        val p = m.map { it.measure(c.copy(minWidth = 0, minHeight = 0)) }
        val w = c.maxWidth
        val h = if (c.hasBoundedHeight) c.maxHeight else p.maxOfOrNull { it.height } ?: 0
        layout(w, h) {
            p.forEachIndexed { i, pl ->
                pl.place((plekken[i] * w - if (midden) pl.width / 2f else 0f).toInt().coerceIn(0, maxOf(0, w - pl.width)), (h - pl.height) / 2)
            }
        }
    }
}

/**
 * Labels onder de balk op hun plek. "Vandaag" gaat voor, daarna het eerste en het laatste label, dan de rest;
 * een label dat een geplaatst label zou raken (ook met jaartal erbij) valt weg.
 */
@Composable
private fun Etiketten(labels: List<Pair<Float, String>>, vandaag: Float?) {
    val grijs = MaterialTheme.colorScheme.onSurfaceVariant
    Layout(
        content = {
            labels.forEach { Text(it.second, style = MaterialTheme.typography.labelMedium, color = grijs, maxLines = 1, softWrap = false) }
            if (vandaag != null) Text("Vandaag", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
        },
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    ) { metingen, c ->
        val p = metingen.map { it.measure(c.copy(minWidth = 0)) }
        val w = c.maxWidth
        layout(w, p.maxOfOrNull { it.height } ?: 0) {
            fun x(f: Float, breed: Int) = (f * w - breed / 2f).toInt().coerceIn(0, maxOf(0, w - breed))
            val v = if (vandaag != null) p.last() else null
            val bezet = mutableListOf<IntRange>()
            if (v != null) { val vx = x(vandaag!!, v.width); bezet += vx until vx + v.width; v.place(vx, 0) }
            val volgorde = (listOf(0, labels.lastIndex) + (1 until labels.lastIndex)).filter { it in labels.indices }.distinct()
            for (i in volgorde) {
                val px = x(labels[i].first, p[i].width)
                val r = px until px + p[i].width
                if (bezet.none { r.first <= it.last + 8 && it.first <= r.last + 8 }) { p[i].place(px, 0); bezet += r }
            }
        }
    }
}

/** Op Vandaag: de sprong van nu (of de volgende) met balk; tik = naar Sprongen. */
@Composable
fun SprongKaart(baby: Ev?, evs: List<Ev>, nu: Long, open: () -> Unit) {
    val ref = sprongRef(baby) ?: return
    val d = sprongDag(baby, nu) ?: return
    val sp = remember(baby, evs) { sprongenVan(baby, evs) }
    val s = dezeSprong(d, sp)
    if (d >= s.eind) return
    Kaart(modifier = Modifier.clickable(onClick = open)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SprongSymbool(s.nr, 32.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Sprong ${s.nr} · ${s.titel}", style = MaterialTheme.typography.titleMedium)
                Klein(faseTekst(s, d))
            }
        }
        SprongBalk(ref, if (s.nr == 1) s.van - 7 else s.van, s.eind, d, weken = false, metEind = true, hoog = 36.dp, sp = sp)
        if (s.lastig(d)) Text(s.tips.first(), style = MaterialTheme.typography.bodyMedium)
    }
}

// ---- symbolen: eigen tekeningen per sprong ----

/** Eenvoudig zwart symbool per sprong (spiraal, ruitjes, golf …), zelf getekend. */
@Composable
fun SprongSymbool(nr: Int, groot: Dp = 64.dp, kleur: Color = MaterialTheme.colorScheme.onSurface) = Canvas(Modifier.size(groot)) {
    val w = size.width
    fun o(x: Float, y: Float) = Offset(x * w, y * w)
    val lijn = Stroke(width = w * 0.07f, cap = StrokeCap.Round)
    fun pad(vararg p: Pair<Float, Float>) = Path().apply { p.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * w, y * w) else lineTo(x * w, y * w) } }
    fun lijnen(vararg p: Pair<Float, Float>) = drawPath(pad(*p), kleur, style = lijn)
    fun stip(x: Float, y: Float, r: Float) = drawCircle(kleur, r * w, o(x, y))
    fun blok(x: Float, y: Float, z: Float) = drawRect(kleur, o(x, y), Size(z * w, z * w))
    when (nr) {
        1 -> drawPath(Path().apply { // spiraal
            var t = 0.0
            moveTo(w / 2, w / 2)
            while (t < 6 * PI) { val r = 0.42 * t / (6 * PI); lineTo((0.5 + r * cos(t)).toFloat() * w, (0.5 + r * sin(t)).toFloat() * w); t += 0.08 }
        }, kleur, style = lijn)
        2 -> for (i in 0 until 4) for (j in 0 until 4) if ((i + j) % 2 == 0) blok(0.1f + i * 0.2f, 0.1f + j * 0.2f, 0.2f) // ruitjes
        3 -> drawPath(Path().apply { // golf
            for (k in 0..60) { val x = 0.08f + 0.84f * k / 60; val y = 0.5f - 0.2f * sin(3 * PI * k / 60).toFloat(); if (k == 0) moveTo(x * w, y * w) else lineTo(x * w, y * w) }
        }, kleur, style = lijn)
        4 -> { stip(0.15f, 0.5f, 0.09f); lijnen(0.25f to 0.5f, 0.85f to 0.5f); lijnen(0.68f to 0.33f, 0.87f to 0.5f, 0.68f to 0.67f) } // begin → einde
        5 -> { drawRect(kleur, o(0.2f, 0.35f), Size(0.5f * w, 0.5f * w), style = lijn); stip(0.45f, 0.65f, 0.09f); stip(0.82f, 0.18f, 0.08f) } // in, op, naast
        6 -> { for (x in listOf(0.2f, 0.5f, 0.8f)) { stip(x, 0.3f, 0.1f); blok(x - 0.1f, 0.6f, 0.2f) } } // groepjes
        7 -> lijnen(0.1f to 0.85f, 0.1f to 0.67f, 0.35f to 0.67f, 0.35f to 0.47f, 0.6f to 0.47f, 0.6f to 0.27f, 0.88f to 0.27f) // trapje
        8 -> { blok(0.38f, 0.08f, 0.24f); lijnen(0.5f to 0.32f, 0.5f to 0.5f); lijnen(0.22f to 0.66f, 0.22f to 0.5f, 0.78f to 0.5f, 0.78f to 0.66f); blok(0.1f, 0.66f, 0.24f); blok(0.66f, 0.66f, 0.24f) } // stroomschema
        9 -> { lijnen(0.5f to 0.15f, 0.5f to 0.85f); lijnen(0.3f to 0.85f, 0.7f to 0.85f); lijnen(0.12f to 0.3f, 0.88f to 0.3f)
            lijnen(0.04f to 0.55f, 0.12f to 0.3f, 0.2f to 0.55f, 0.04f to 0.55f); lijnen(0.8f to 0.55f, 0.88f to 0.3f, 0.96f to 0.55f, 0.8f to 0.55f) } // weegschaal
        else -> { // netwerk
            drawCircle(kleur, 0.33f * w, o(0.5f, 0.5f), style = Stroke(w * 0.05f))
            for (k in 0 until 6) { val x = 0.5f + 0.33f * cos(k * PI / 3).toFloat(); val y = 0.5f + 0.33f * sin(k * PI / 3).toFloat(); lijnen(0.5f to 0.5f, x to y); stip(x, y, 0.07f) }
            stip(0.5f, 0.5f, 0.1f)
        }
    }
}

// ---- Sprongen → Deze sprong ----

/**
 * Eén sprong tegelijk, zoals in "Oei, ik groei!": symbool en naam, de balken (swipe naar andere sprongen),
 * aftellen, signalen, vaardigheden en spelletjes om af te vinken, het dagboek, en uitleg met video, tips en een notitie.
 */
@Composable
fun DezeSprong(db: Db, evs: List<Ev>, babyInstellen: () -> Unit, naarDagboek: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val baby = evs.find { it.type == T.BABY }
    val ref = sprongRef(baby)
    val d = sprongDag(baby, System.currentTimeMillis())
    if (ref == null || d == null) {
        Kaart {
            Text("Vul de uitgerekende datum (of de geboortedatum) in, dan zie je hier de sprongen.")
            TextButton(onClick = babyInstellen) { Text("Baby en jij") }
        }
        return
    }
    val sp = remember(baby, evs) { sprongenVan(baby, evs) }
    val pager = rememberPagerState(dezeSprong(d, sp).nr - 1) { sp.size }
    val s = sp[pager.currentPage]
    var uitleg by remember { mutableStateOf(false) }
    var aanpassen by remember { mutableStateOf<Int?>(null) } // sprong waarvan de data worden aangepast
    var lijst by remember { mutableStateOf<Pair<Int, Int>?>(null) } // (sprong, 0 = signalen, 1 = vaardigheden, 2 = spelletjes)
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SprongSymbool(s.nr)
            Text(s.titel, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
            Text("Sprong ${s.nr}", style = MaterialTheme.typography.titleMedium)
            Text("Wat zijn sprongen?", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.clickable { uitleg = !uitleg }.padding(6.dp))
        }
        BabyFoto(baby, 48.dp, Modifier.align(Alignment.TopEnd).clip(CircleShape).clickable(onClick = babyInstellen))
    }
    if (uitleg) Kaart {
        Text(SPRONGEN_UITLEG)
        VideoKaart(SPRONGEN_UITLEG_VIDEO, null)
    }
    HorizontalPager(pager, contentPadding = PaddingValues(end = 40.dp), pageSpacing = 12.dp, modifier = Modifier.padding(top = 12.dp)) { i ->
        val p = sp[i]
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sprong ${p.nr}", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(8.dp))
                Text(faseTekst(p, d), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f))
                IconButton(onClick = { aanpassen = p.nr }, modifier = Modifier.size(36.dp)) { Icoon(R.drawable.ic_edit, beschrijving = "Data van sprong ${p.nr} aanpassen") }
            }
            SprongBalk(ref, if (p.nr == 1) p.van - 7 else p.van, p.eind, d, weken = false, metEind = true, sp = sp) { nr, l -> lijst = nr to l }
        }
    }
    val volgende = sp.getOrNull(s.nr)
    when {
        d < s.van -> Aftellen(s.van - d, s)
        s.vaardig(d) && volgende != null -> {
            Aftellen(volgende.van - d, volgende)
            Text("Bekijk alvast sprong ${volgende.nr} ›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.clickable { scope.launch { pager.animateScrollToPage(volgende.nr - 1) } }.padding(vertical = 4.dp))
        }
    }
    val sig = signalenVan(s)
    val ids = remember(evs) { evs.mapTo(HashSet()) { it.id } }
    val signalen = sig.count { (i, _) -> signaalId(s, i) in ids }
    val gezien = s.kunsten.indices.count { kunstId(s, it) in ids }
    val gespeeld = s.spel.indices.count { spelId(s, it) in ids }
    val momenten = evs.count { it.type == T.DAGBOEK && sprongVan(ChronoUnit.DAYS.between(ref.dag(), it.start.dag()), sp)?.nr == s.nr }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
        LijstKnop(Modifier.weight(1f), "Signalen", "$signalen van ${sig.size}", R.drawable.ic_thunderstorm,
            MaterialTheme.colorScheme.primaryContainer, s.lastig(d)) { lijst = s.nr to 0 }
        LijstKnop(Modifier.weight(1f), "Vaardigheden", "$gezien van ${s.kunsten.size}", R.drawable.ic_partly_cloudy_day,
            MaterialTheme.colorScheme.secondaryContainer, s.vaardig(d)) { lijst = s.nr to 1 }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 12.dp)) {
        LijstKnop(Modifier.weight(1f), "Spelletjes", "$gespeeld van ${s.spel.size}", R.drawable.ic_extension,
            MaterialTheme.colorScheme.surfaceContainerHigh, false) { lijst = s.nr to 2 }
        LijstKnop(Modifier.weight(1f), "Dagboek", if (momenten == 1) "1 moment" else "$momenten momenten", R.drawable.ic_menu_book,
            MaterialTheme.colorScheme.surfaceContainerHigh, false, naarDagboek)
    }
    Text("Swipe voor de andere sprongen ←", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge,
        textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 16.dp)) {
        Icoon(R.drawable.ic_trending_up); Spacer(Modifier.width(10.dp))
        Text("Over sprong ${s.nr}", style = MaterialTheme.typography.titleLarge)
    }
    SPRONG_VIDEO[s.nr]?.let { VideoKaart(it, s.nr) }
    Text(s.wat, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
    Tussenkop("Wat helpt")
    s.tips.forEach { Text("• $it") }
    Tussenkop("Samen spelen")
    s.spel.take(2).forEach { Text("• $it") }
    Text("Alle ${s.spel.size} spelletjes ›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.clickable { lijst = s.nr to 2 }.padding(vertical = 4.dp))
    Notitie(db, evs, s)
    Klein(
        if (baby?.eind?.let { it > 0 } == true) "Geteld vanaf de uitgerekende datum (${kort(ref)})."
        else "Geteld vanaf de geboortedatum. Vul de uitgerekende datum in als je baby te vroeg of te laat kwam.",
    )
    oeiIkGroei(ctx)?.let { i -> TextButton(onClick = { ctx.startActivity(i) }) { Text("Open Oei, ik groei!") } }
    lijst?.let { (n, l) -> SprongLijst(db, evs, n, l) { lijst = null } }
    aanpassen?.let { n -> SprongDatums(db, evs, baby, n) { aanpassen = null } }
}

@Composable
private fun Tussenkop(t: String) = Text(t, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))

/** "08 dagen tot sprong 4", in gele tegeltjes. */
@Composable
private fun Aftellen(n: Long, s: Sprong) = Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)) {
    "%02d".format(n).forEach { c ->
        Box(
            Modifier.padding(end = 4.dp).size(44.dp, 60.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Text("$c", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer) }
    }
    Spacer(Modifier.width(10.dp))
    Text("${if (n == 1L) "dag" else "dagen"} tot sprong ${s.nr}", style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun LijstKnop(m: Modifier, titel: String, sub: String, icoon: Int, kleur: Color, nu: Boolean, klik: () -> Unit) = Surface(
    onClick = klik, modifier = m, shape = RoundedCornerShape(12.dp), color = kleur, contentColor = MaterialTheme.colorScheme.onSurface,
    border = if (nu) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icoon(icoon); Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(titel, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodyMedium)
        }
        Icoon(R.drawable.ic_chevron_right)
    }
}

/**
 * Videokaart: tik = de video in de YouTube-app (of de browser). Een ingebedde speler (WebView) gaf op sommige Android-toestellen wel geluid
 * maar zwart beeld; de YouTube-app speelt altijd af, ook schermvullend en gedraaid.
 */
@Composable
private fun VideoKaart(id: String, nr: Int?) {
    val uri = LocalUriHandler.current
    Surface(
        onClick = { uri.openUri("https://www.youtube.com/watch?v=$id") }, shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).aspectRatio(16f / 9f),
    ) {
        Box {
            nr?.let { Box(Modifier.align(Alignment.CenterStart).padding(start = 28.dp)) { SprongSymbool(it, 88.dp) } }
            Icoon(R.drawable.ic_play_circle, Modifier.align(Alignment.Center).size(64.dp), tint = Color.White)
            Text("Engels · YouTube", style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp))
        }
    }
}

@Composable
private fun Notitie(db: Db, evs: List<Ev>, s: Sprong) {
    val notitie = evs.find { it.id == "sn.${s.nr}" }
    var tekst by remember(s.nr, notitie?.tekst) { mutableStateOf(notitie?.tekst.orEmpty()) }
    OutlinedTextField(tekst, { tekst = it }, label = { Text("Notitie bij sprong ${s.nr}") }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
    if (tekst != notitie?.tekst.orEmpty()) TextButton(onClick = {
        db.put(notitie?.copy(tekst = tekst.trim()) ?: Ev("sn.${s.nr}", T.SPRONGNOTITIE, System.currentTimeMillis(), kant = s.nr.toString(), tekst = tekst.trim()))
    }) { Text("Notitie opslaan") }
}

@Composable
private fun Pijl(links: Boolean, aan: Boolean, klik: () -> Unit) = IconButton(onClick = klik, enabled = aan) {
    Icoon(R.drawable.ic_chevron_right, if (links) Modifier.rotate(180f) else Modifier)
}

private val LIJST_TITEL = listOf("Signalen", "Vaardigheden", "Spelletjes")
private val LIJST_ICOON = listOf(R.drawable.ic_thunderstorm, R.drawable.ic_partly_cloudy_day, R.drawable.ic_extension)
private val LIJST_UITLEG = listOf(
    "Wat je kunt merken in de lastige fase. Vink aan wat je ziet; je partner ziet het ook.",
    "Wat je in of na deze sprong kunt zien, soms veel later. Vink aan wat je ziet; het komt ook in het dagboek.",
    "Spelletjes die bij deze sprong passen. Vink aan wat jullie gedaan hebben; het komt ook in het dagboek.",
)

/**
 * Afvinklijst onderin, met pijlen naar andere sprongen. [soort]: 0 = signalen, 1 = vaardigheden, 2 = spelletjes.
 * Vinkjes delen mee met je partner.
 */
@Composable
fun SprongLijst(db: Db, evs: List<Ev>, start: Int, soort: Int, sluit: () -> Unit) {
    var nr by remember { mutableIntStateOf(start) }
    val s = SPRONGEN[nr - 1]
    val items = when (soort) {
        0 -> signalenVan(s)
        1 -> s.kunsten.withIndex().map { it.index to it.value }
        else -> s.spel.withIndex().map { it.index to it.value }
    }
    ModalBottomSheet(onDismissRequest = sluit, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Icoon(LIJST_ICOON[soort], Modifier.size(36.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(LIJST_TITEL[soort], style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                Pijl(true, nr > 1) { nr-- }
                Text("Sprong $nr", style = MaterialTheme.typography.titleSmall)
                Pijl(false, nr < SPRONGEN.size) { nr++ }
            }
            Klein(LIJST_UITLEG[soort])
            Spacer(Modifier.height(8.dp))
            items.forEach { (i, t) ->
                val id = when (soort) { 0 -> signaalId(s, i); 1 -> kunstId(s, i); else -> spelId(s, i) }
                val e = evs.find { it.id == id }
                val zet = { aan: Boolean -> db.put(e?.copy(weg = !aan) ?: Ev(id, T.KUNST, System.currentTimeMillis(), kant = s.nr.toString(), tekst = t)) }
                Row(Modifier.fillMaxWidth().clickable { zet(e == null) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(e != null, { zet(it) })
                    Text(t + (e?.let { " · ${kort(it.start)}" } ?: ""), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

// ---- Sprongen → data aanpassen ----

/**
 * Begin en einde van het onweer van één sprong aanpassen, zoals jullie het zien: begon het eerder of later dan het boek zegt, of is het
 * onweer al voorbij? De vaardigheden lopen daarna door tot de volgende sprong. Onderin als blad, zoals de lijsten; deelt mee met je partner.
 */
@Composable
fun SprongDatums(db: Db, evs: List<Ev>, baby: Ev?, nr: Int, sluit: () -> Unit) {
    val ctx = LocalContext.current
    val ref = sprongRef(baby)
    if (ref == null) { sluit(); return }
    val sp = remember(baby, evs) { sprongenVan(baby, evs) }
    val boek = SPRONGEN[nr - 1]
    val bewaard = evs.find { it.id == sprongDatumId(nr) && !it.weg }
    var begin by remember(bewaard?.start, bewaard?.eind) { mutableStateOf(bewaard?.start?.takeIf { it > 0 }) }
    var einde by remember(bewaard?.start, bewaard?.eind) { mutableStateOf(bewaard?.eind) }
    fun dagVan(ms: Long) = ChronoUnit.DAYS.between(ref.dag(), ms.dag()).toInt()
    val van = begin?.let(::dagVan) ?: boek.van
    val tot = einde?.let(::dagVan) ?: (van + (boek.tot - boek.van))
    val fout = sprongDatumFout(nr, begin?.let(::dagVan), einde?.let(::dagVan), sp)
    val gewijzigd = (begin?.dag()?.ms() ?: 0L) != (bewaard?.start ?: 0L) || einde?.dag()?.ms() != bewaard?.eind
    val vandaag = System.currentTimeMillis().dag().ms()
    ModalBottomSheet(onDismissRequest = sluit, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Icoon(R.drawable.ic_thunderstorm, Modifier.size(36.dp))
            Text("Sprong $nr · ${boek.titel}", style = MaterialTheme.typography.headlineSmall)
            Klein("Begon het onweer eerder of later dan het boek zegt? Pas het begin aan. Merk je dat het voorbij is? Zet het einde. Daarna lopen de vaardigheden door tot de volgende sprong.")
            Spacer(Modifier.height(8.dp))
            DatumRij("Begin van het onweer", sprongMs(ref, van), if (begin != null) "Boek: ${datum(sprongMs(ref, boek.van))}" else "Zoals het boek") {
                kiesDatum(ctx, sprongMs(ref, van)) { begin = it.dag().ms() }
            }
            DatumRij("Onweer voorbij vanaf", sprongMs(ref, tot), if (einde != null) "Boek: ${datum(sprongMs(ref, boek.tot))}" else "Zoals het boek") {
                kiesDatum(ctx, sprongMs(ref, tot)) { einde = it.dag().ms() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                FilledTonalButton(onClick = { begin = vandaag }) { Text("Begon vandaag") }
                FilledTonalButton(onClick = { einde = vandaag }) { Text("Voorbij vanaf vandaag") }
            }
            fout?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(enabled = fout == null && gewijzigd, onClick = { zetSprongDatum(db, evs, nr, begin, einde); sluit() }) { Text("Opslaan") }
                if (bewaard != null || begin != null || einde != null) TextButton(onClick = { zetSprongDatum(db, evs, nr, null, null); sluit() }) { Text("Terug naar het boek") }
            }
        }
    }
}

@Composable
private fun DatumRij(titel: String, ms: Long, sub: String, klik: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = klik).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(titel, style = MaterialTheme.typography.titleSmall)
            Klein(sub)
        }
        Text(datum(ms), style = MaterialTheme.typography.titleMedium)
        Icoon(R.drawable.ic_edit, Modifier.padding(start = 8.dp))
    }

// ---- Sprongen → Schema ----

/**
 * Sprongenschema: doorlopende kalender in rijen van 3 weken vanaf sprong 1, of in weken (rijen van 7 weken vanaf de
 * uitgerekende datum). "Sprong N" staat boven de plek waar hij begint.
 */
@Composable
fun SprongSchema(db: Db, evs: List<Ev>) {
    val baby = evs.find { it.type == T.BABY }
    val ref = sprongRef(baby)
    val d = sprongDag(baby, System.currentTimeMillis())
    if (ref == null || d == null) {
        Kaart { Text("Vul bij Meer → Baby en jij de uitgerekende datum (of de geboortedatum) in.") }
        return
    }
    val sp = remember(baby, evs) { sprongenVan(baby, evs) }
    val fasen = remember(sp) { fasenVan(sp) }
    var weken by remember { mutableStateOf(false) }
    var legenda by remember { mutableStateOf(false) }
    var lijst by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Sprongenschema", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        TextButton(onClick = { weken = !weken }) { Text(if (weken) "Toon datums" else "Toon weken") }
    }
    Text(if (legenda) "Legenda verbergen" else "Bekijk legenda", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.clickable { legenda = !legenda }.padding(vertical = 6.dp))
    Klein("Tik op het onweer, de zon of een gele of groene balk voor de lijst van die sprong.")
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Teller(Modifier.weight(1f), evs.count { it.id.startsWith("signaal.") }, "Signalen", R.drawable.ic_thunderstorm)
        Teller(Modifier.weight(1f), evs.count { it.id.startsWith("kunst.") }, "Vaardigheden", R.drawable.ic_partly_cloudy_day)
        Teller(Modifier.weight(1f), evs.count { it.id.startsWith("spel.") }, "Spelletjes", R.drawable.ic_extension)
        Teller(Modifier.weight(1f), evs.count { it.type == T.DAGBOEK }, "Dagboek", R.drawable.ic_menu_book)
    }
    if (legenda) Kaart {
        LegendaRegel(MaterialTheme.colorScheme.primaryContainer, R.drawable.ic_thunderstorm, "Lastige fase: je baby kan hangeriger zijn dan je gewend bent. Het onweer staat op de week waarin de kans daarop het grootst is.")
        LegendaRegel(MaterialTheme.colorScheme.secondaryContainer, R.drawable.ic_partly_cloudy_day, "Vaardigheden: een makkelijkere periode. De zon staat op de week waarin je baby meestal het zonnetje in huis is.")
        LegendaRegel(MaterialTheme.colorScheme.errorContainer, null, "De drie H's rond week 29 en 30: huileriger, hangeriger en humeuriger, maar geen sprong. Je baby merkt dat jij weg kunt gaan.")
        Klein("De oranje rand is de fase waarin je baby nu zit; vandaag is de stippellijn (in weken: de stip). Alles telt vanaf de uitgerekende datum.")
    }
    val lengte = if (weken) 49 else 21
    val rijen = ((if (weken) 0 else sp.first().van) until fasen.last().tot step lengte).toList()
    rijen.forEach { r ->
        val hier = sp.filter { it.van >= r && it.van < r + lengte }
        OpPlek(hier.map { (it.van - r).toFloat() / lengte }, midden = false, Modifier.padding(top = 14.dp)) {
            hier.forEach { Text("Sprong ${it.nr}", style = if (weken) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium) }
        }
        if (hier.isEmpty()) Spacer(Modifier.height(14.dp))
        SprongBalk(ref, r, r + lengte, d, weken, metEind = false, sp = sp) { nr, l -> lijst = nr to l }
    }
    lijst?.let { (n, l) -> SprongLijst(db, evs, n, l) { lijst = null } }
}

/** Hoeveel er over alle sprongen is afgevinkt of opgeschreven. */
@Composable
private fun Teller(m: Modifier, n: Int, naam: String, icoon: Int) = Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$n", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(6.dp))
        Icoon(icoon, Modifier.size(18.dp))
    }
    PasTekst(naam, MaterialTheme.typography.labelMedium)
}

@Composable
private fun LegendaRegel(kleur: Color, icoon: Int?, t: String) = Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
    Box(Modifier.size(40.dp, 28.dp).clip(RoundedCornerShape(8.dp)).background(kleur), contentAlignment = Alignment.Center) { icoon?.let { Icoon(it, Modifier.size(18.dp)) } }
    Spacer(Modifier.width(12.dp))
    Text(t, style = MaterialTheme.typography.bodyMedium)
}

// ---- Sprongen → Dagboek ----

/**
 * Dagboek per sprong, zoals in het boek: de signalen, vaardigheden en spelletjes die je afvinkte, de notitie bij de sprong
 * en je eigen momenten met foto (die horen bij de sprong waarin hun datum valt). Nieuwste eerst; deelt mee met je partner.
 */
@Composable
fun Dagboek(db: Db, evs: List<Ev>) {
    val baby = evs.find { it.type == T.BABY }
    val ref = sprongRef(baby)
    val sp = remember(baby, evs) { sprongenVan(baby, evs) }
    var moment by remember { mutableStateOf<Ev?>(null) }
    var groot by remember { mutableStateOf<String?>(null) }
    Button(onClick = { moment = Ev(nieuwId(), T.DAGBOEK, System.currentTimeMillis()) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(52.dp)) {
        Icoon(R.drawable.ic_add); Spacer(Modifier.width(8.dp)); Text("Moment toevoegen", style = MaterialTheme.typography.titleSmall)
    }
    val items = evs.filter { it.type == T.DAGBOEK || it.type == T.KUNST || it.type == T.SPRONGNOTITIE && !it.tekst.isNullOrBlank() }.sortedByDescending { it.start }
    if (items.isEmpty()) Klein("Schrijf hier op wat je baby doet en meemaakt, met een foto erbij als je wilt. Signalen, vaardigheden en spelletjes die je bij een sprong afvinkt, en je notitie per sprong, komen hier vanzelf bij.")
    items.groupBy { e ->
        if (e.type == T.DAGBOEK) ref?.let { sprongVan(ChronoUnit.DAYS.between(it.dag(), e.start.dag()), sp) }
        else e.kant?.toIntOrNull()?.let { SPRONGEN.getOrNull(it - 1) }
    }.forEach { (s, rij) ->
        Text(s?.let { "Sprong ${it.nr} · ${it.titel}" } ?: "De eerste weken", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        Kaart {
            rij.forEach { e ->
                val eigen = e.type == T.DAGBOEK
                val icoon = when {
                    eigen -> R.drawable.ic_edit
                    e.type == T.SPRONGNOTITIE -> R.drawable.ic_menu_book
                    e.id.startsWith("signaal.") -> R.drawable.ic_thunderstorm
                    e.id.startsWith("spel.") -> R.drawable.ic_extension
                    else -> R.drawable.ic_check_circle
                }
                Row(Modifier.fillMaxWidth().then(if (eigen) Modifier.clickable { moment = e } else Modifier).padding(vertical = 6.dp)) {
                    Text(kort(e.start), Modifier.width(92.dp), style = MaterialTheme.typography.titleSmall)
                    Icoon(icoon, Modifier.padding(end = 10.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
                        if (!e.tekst.isNullOrBlank()) Text(e.tekst)
                        e.foto?.let { f ->
                            Foto(f, Modifier.padding(top = 6.dp).fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(12.dp)).clickable { groot = f }) {
                                Klein("De foto komt nog van de telefoon van je partner.")
                            }
                        }
                    }
                }
            }
        }
    }
    moment?.let { m ->
        MomentDialoog(m, nieuw = evs.none { it.id == m.id }, sluit = { moment = null }) { db.put(it); moment = null }
    }
    groot?.let { FotoGroot(it) { groot = null } }
}

@Composable
private fun MomentDialoog(e: Ev, nieuw: Boolean, sluit: () -> Unit, opslaan: (Ev) -> Unit) {
    val ctx = LocalContext.current
    var tekst by remember { mutableStateOf(e.tekst.orEmpty()) }
    var wanneer by remember { mutableLongStateOf(e.start) }
    var foto by remember { mutableStateOf(e.foto) }
    val kies = fotoKiezer { foto = it }
    AlertDialog(
        onDismissRequest = sluit,
        title = { Text(if (nieuw) "Nieuw moment" else "Moment") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(tekst, { tekst = it }, label = { Text("Wat gebeurde er?") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                foto?.let { Foto(it, Modifier.padding(top = 8.dp).fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(12.dp))) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = kies) {
                        Icoon(R.drawable.ic_add_a_photo); Spacer(Modifier.width(8.dp)); Text(if (foto == null) "Foto toevoegen" else "Andere foto")
                    }
                    if (foto != null) TextButton(onClick = { foto = null }) { Text("Foto weg") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(datum(wanneer), Modifier.weight(1f))
                    TextButton(onClick = { kiesDatum(ctx, wanneer) { wanneer = it } }) { Text("Andere dag") }
                }
                if (!nieuw) TextButton(onClick = { opslaan(e.copy(weg = true)) }) { Text("Verwijderen", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = tekst.isNotBlank() || foto != null, onClick = { opslaan(e.copy(start = wanneer, tekst = tekst.trim(), sessie = foto)) }) { Text("Opslaan") }
        },
        dismissButton = { TextButton(onClick = sluit) { Text("Annuleer") } },
    )
}
