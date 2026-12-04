@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.leerumax.babystrava

import android.app.TimePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Locale

private val STUUR = Color(0xFFD98C5F)

/** Tekst met **vet** zoals in de gegenereerde schema-teksten. */
fun vet(s: String): AnnotatedString = buildAnnotatedString {
    s.split("**").forEachIndexed { i, d -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(d) } else append(d) }
}

@Composable
private fun nuTik(start: Long?, evs: List<Ev>): Long {
    var n by remember { mutableLongStateOf(start ?: System.currentTimeMillis()) }
    if (start != null) return start
    // Opnieuw meten bij elke wijziging: een net gelogde tik ligt anders "in de toekomst" en blijft tot 30 s onzichtbaar.
    LaunchedEffect(evs) { n = System.currentTimeMillis(); while (true) { delay(30_000); n = System.currentTimeMillis() } }
    return n
}

private fun kiesMinuut(ctx: android.content.Context, min: Int, klaar: (Int) -> Unit) =
    TimePickerDialog(ctx, { _, h, m -> klaar(h * 60 + m) }, min / 60, min % 60, true).show()

/** De late voeding valt rond middernacht: 00:00–05:59 telt als na 24:00. [min] mag boven 1440 liggen. */
private fun kiesLaat(ctx: android.content.Context, min: Int, klaar: (Int) -> Unit) =
    TimePickerDialog(ctx, { _, h, m -> klaar((h * 60 + m).let { if (it < 6 * 60) it + 24 * 60 else it }) }, (min / 60) % 24, min % 60, true).show()

// ---- bouwstenen: korte schermen, uitleg achter een i'tje ----

/** Het i'tje: uitleg in een venstertje, zodat het gewone scherm kort blijft. Alinea's scheid je met een lege regel. */
@Composable
private fun InfoKnop(titel: String, tekst: String) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp)) {
        Icon(painterResource(R.drawable.ic_info), "Uitleg: $titel", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(titel) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { tekst.split("\n\n").forEach { Text(vet(it), Modifier.padding(bottom = 10.dp)) } } },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Sluiten") } },
    )
}

/** Kop van een kaart met rechts eventueel iets en het i'tje. */
@Composable
private fun KaartKop(titel: String, info: String? = null, rechts: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(titel, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        rechts()
        if (info != null) InfoKnop(titel, info)
    }

@Composable
private fun SlaapKop(t: String, info: String? = null) = Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(t, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
    if (info != null) InfoKnop(t, info)
}

/** Een regel die opengaat: titel altijd, tekst pas na een tik. */
@Composable
private fun Uitklap(titel: String, inhoud: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(titel, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Icoon(R.drawable.ic_chevron_right, Modifier.rotate(if (open) 90f else 0f), MaterialTheme.colorScheme.outline)
        }
        if (open) Box(Modifier.padding(top = 6.dp)) { inhoud() }
    }
    HorizontalDivider()
}

/** Tab Slaap: nu (wat komt er aan), het schema per leeftijd en de week. */
@Composable
fun SlaapTab(db: Db, evs: List<Ev>, nu0: Long? = null, babyInstellen: () -> Unit) {
    var deel by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Segmenten(listOf("Nu", "Schema", "Week"), deel) { deel = it }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when (deel) {
                0 -> SlaapNu(db, evs, nu0, babyInstellen) { deel = 1 }
                1 -> SlaapSchema(db, evs, nu0)
                else -> SlaapWeek(db, evs, nu0)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ---- Nu ----

@Composable
fun SlaapNu(db: Db, evs: List<Ev>, nu0: Long?, babyInstellen: () -> Unit, naarSchema: () -> Unit = {}) {
    val nu = nuTik(nu0, evs)
    val ctx = LocalContext.current
    val dagen = sprongDag(evs.find { it.type == T.BABY }, nu)
    if (dagen == null) {
        Kaart {
            Text("Vul de uitgerekende datum (of de geboortedatum) in, dan rekent de app de slaaptijden uit.")
            TextButton(onClick = babyInstellen) { Text("Baby en jij") }
        }
        return
    }
    val g = groepVoor(dagen)
    val inst = slaapInst(db)
    val methode = METHODEN.first { it.type == inst.type }
    val plan = slaapPlan(evs, nu, inst, g, dagen)
    var invoer by remember { mutableStateOf(false) }
    var bewerk by remember { mutableStateOf(false) }
    val stand = plan.stand
    val slaapt = stand is Slaap.Slaapt
    val sinds = when (stand) { is Slaap.Slaapt -> stand.sinds; is Slaap.Wakker -> stand.sinds; null -> null }
    val laatsteSlaap = evs.filter { it.type == T.SLAAP && !it.weg }.maxByOrNull { it.start }

    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${leeftijd(dagen.coerceAtLeast(0))} · ${g.naam}", Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        )
        InfoKnop(
            "Hoe werkt dit?",
            "De app rekent met wat jullie loggen (slapen en voeden) en met schema ${inst.type} (${methode.naam}): ${methode.kort}\n\n" +
                "Leeftijd telt vanaf de uitgerekende datum. De tijden zijn voorstellen uit de regels van vijf babyslaapboeken (Mindell, Callahan, Weissbluth, AAP, Oster), geen medisch advies. Elke baby is anders; twijfel je over slapen of groei, bel het consultatiebureau.",
        )
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(onClick = { kiesMinuut(ctx, inst.op) { zetSlaapInst(db, inst.copy(op = it)) } }, label = { Text("Opstaan ${minTekst(inst.op)}") })
        AssistChip(onClick = { kiesMinuut(ctx, inst.bed) { zetSlaapInst(db, inst.copy(bed = it)) } }, label = { Text("Bed ${minTekst(inst.bed)}") })
        plan.voed?.firstOrNull { it.laat }?.let { l ->
            AssistChip(onClick = { kiesLaat(ctx, minuutVanDag(l.tijd).let { m -> if (m < 6 * 60) m + 24 * 60 else m }) { zetSlaapInst(db, inst.copy(laat = it)) } }, label = { Text("Late voeding ${voedKlok24(l.tijd)}") })
        }
        AssistChip(onClick = naarSchema, label = { Text("Schema ${inst.type}") })
    }

    Kaart {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icoon(if (slaapt) R.drawable.ic_bedtime else R.drawable.ic_sunny, Modifier.size(36.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        sinds == null -> "Nog niets gelogd"
                        slaapt -> "Slaapt · ${duur(nu - sinds)}"
                        else -> "Wakker · ${duur(nu - sinds)}"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                )
                Klein(if (sinds == null) "Tik op Slaapt of Wakker" else "sinds ${klok(sinds)}")
            }
            if (laatsteSlaap != null) IconButton(onClick = { bewerk = true }) { Icon(painterResource(R.drawable.ic_edit), "Tijd aanpassen", Modifier.size(22.dp)) }
            IconButton(onClick = { invoer = true }) { Icon(painterResource(R.drawable.ic_add), "Slaapje achteraf invoeren", Modifier.size(22.dp)) }
        }
        Button(
            onClick = { db.put(slaapTik(evs, System.currentTimeMillis())) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(52.dp),
            colors = if (slaapt) zacht() else ButtonDefaults.buttonColors(),
        ) {
            Icoon(if (slaapt) R.drawable.ic_sunny else R.drawable.ic_bedtime); Spacer(Modifier.width(8.dp))
            Text(if (slaapt) "Wakker" else "Slaapt")
        }
    }
    if (invoer) BewerkDialoog(db, Ev(nieuwId(), T.SLAAP, nu - UUR, eind = nu), nieuw = true) { invoer = false }
    if (bewerk && laatsteSlaap != null) BewerkDialoog(db, laatsteSlaap, nieuw = false) { bewerk = false }

    if (g.berekenen == 0) {
        Kaart {
            KaartKop("Vanaf 12 maanden", "Geen boek geeft wakkertijden na 12 maanden. De dag volgt de klok: 2 dutjes, later 1 dutje na de lunch. Zie Schema.")
            Klein("Geen wakkertijden meer")
        }
    }
    plan.volgende?.let { VolgendeKaart(it, nu) }
    VoedenKaart(evs, plan, nu, inst)
    DagKaart(db, plan)
    OordeelKaart(evs, nu, inst, g, dagen)
}

@Composable
private fun VolgendeKaart(v: Volgende, nu: Long) {
    Kaart(if (v.soort == "dut") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer) {
        KaartKop(v.titel, v.tekst)
        Text(
            when (v.soort) {
                "dut" -> "Rond ${klok(v.tijd)}"
                "bed" -> "Om ${klok(v.tijd)}"
                "wek" -> "Wek om ${klok(v.uiterlijk)}"
                "droom" -> "${klok(v.vanaf)}–${klok(v.uiterlijk)}"
                "nacht" -> "Doorslapen"
                "voed" -> if (v.tijd - nu > 5 * MIN || nu - v.tijd > 5 * MIN) "Om ${voedKlok24(v.tijd)}" else "Nu"
                else -> "Rond ${klok(v.tijd)}"
            },
            style = MaterialTheme.typography.headlineLarge,
        )
        val diff = v.tijd - nu
        if (v.soort != "nacht") Klein(if (kotlin.math.abs(diff) < 5 * MIN) "nu" else if (diff > 0) "over ${duur(diff)}" else "${duur(-diff)} geleden")
        if (v.sinds != null && (v.soort == "dut" || v.soort == "bed")) {
            WakkerBalk(v.sinds, nu, v.vanaf, v.uiterlijk)
            Text(
                when {
                    v.soort == "bed" && nu < v.vanaf -> "Nog ${duur(v.vanaf - nu)} tot de bedtijdroutine"
                    v.soort == "bed" && nu <= v.uiterlijk -> "Bedtijdroutine · neerleggen om ${klok(v.tijd)}"
                    nu < v.vanaf -> "Nog ${duur(v.vanaf - nu)} tot slaapsignalen"
                    nu <= v.uiterlijk -> "Let op slaapsignalen · neerleggen vóór ${klok(v.uiterlijk)}"
                    else -> "${duur(nu - v.uiterlijk)} over de regel · nu neerleggen"
                },
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun WakkerBalk(sinds: Long, nu: Long, vanaf: Long, uiterlijk: Long) {
    val kleur = when { nu > uiterlijk -> STUUR; nu >= vanaf -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.secondary }
    val spoor = MaterialTheme.colorScheme.surface
    val streep = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
    val totaal = (uiterlijk - sinds).coerceAtLeast(1)
    val pct = ((nu - sinds).toFloat() / totaal).coerceIn(0f, 1f)
    val merk = ((vanaf - sinds).toFloat() / totaal).coerceIn(0f, 1f)
    Column(Modifier.padding(top = 8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val r = CornerRadius(7.dp.toPx())
            drawRoundRect(spoor, size = size, cornerRadius = r)
            drawRoundRect(kleur, size = Size(size.width * pct, size.height), cornerRadius = r)
            drawLine(streep, Offset(size.width * merk, 0f), Offset(size.width * merk, size.height), strokeWidth = 2.dp.toPx())
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(klok(sinds), style = MaterialTheme.typography.labelMedium)
            Text(klok(uiterlijk), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun VoedenKaart(evs: List<Ev>, plan: SlaapPlan, nu: Long, inst: SlaapInst) {
    val lv = if (inst.voed) laatsteVoeding(evs.filter { it.start <= nu }) else null
    val bedVoed = plan.dag.firstOrNull { it.soort == "voed" && !it.gedaan }
    val droom = plan.dag.firstOrNull { it.soort == "droom" && !it.gedaan }
    val r = overdagVoedingen(evs, nu)
    val klokVoed = plan.voed
    val info = buildString {
        append(
            if (klokVoed != null) "Op de klok als vangnet (schema 2): de tijden zijn gerekend uit jullie dag en de leeftijd, en het uiterste moment. Honger gaat voor de klok: voed eerder als hij dat vraagt. " +
                "Je krijgt een seintje op elke tijd. De eerste voeding is bij Opstaan, de bedtijdvoeding aan het begin van de routine, de late voeding stel je in met de chip bovenaan. Wat de boeken zeggen staat bij Schema."
            else "Op aanvraag: bij het wakker worden als hij honger heeft, en vóór het neerleggen, niet erbij in slaap. Ongeveer elke 3 u; fles 3–4 u, borst 8–12× per dag (AAP).",
        )
        bedVoed?.let {
            append("\n\nBedtijdvoeding aan het begin van de routine (${klok(it.tijd)}).")
            droom?.let { d -> append(" Dan is het ${duur(d.tijd - it.tijd)} tot de droomvoeding van ${klok(d.tijd)}. Zonder voeding vlak voor bed wordt dat te lang.") }
        }
        droom?.let { append("\n\nDroomvoeding: wek hem en voed hem; daarna ±3–4 u door. " + (if (inst.voed) droomTekst(evs, nu, inst) + " " else "") + "Wordt hij eerder wakker van honger: voed hem, dat is dan de droomvoeding.") }
        if (plan.nacht && droom == null) append("\n\nNacht: alleen bij echte honger voeden, dim licht, een natte of vieze luier snel verschonen en hem weer neerleggen.")
        if (!inst.voed) append("\n\nVoedingen tellen hier niet mee (uit bij Schema). Alleen de tijden uit het schema staan erin.")
    }
    Kaart {
        KaartKop("Voeden", info)
        if (lv != null) {
            Text("Laatste voeding ${duur(nu - lv.start)} geleden", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Klein("${klok(lv.start)} · " + if (lv.type == T.FLES) "fles${lv.ml?.let { " $it ml" } ?: ""}" else "borst")
        } else if (inst.voed) Klein("Nog geen voeding gelogd")
        if (inst.voed && r.borstN + r.flesN > 0) Klein(
            "Overdag, ${r.dagen} dagen: " + listOfNotNull(
                if (r.borstN > 0) "${r.borstN}× borst${r.borstMin?.let { " ($it min)" } ?: ""}" else null,
                if (r.flesN > 0) "${r.flesN}× fles${r.flesMl?.let { " ($it ml)" } ?: ""}" else null,
            ).joinToString(" · "),
        )
        klokVoed?.let { k ->
            k.firstOrNull { !it.gedaan && it.tijd >= nu - 30 * MIN }?.let { v ->
                val diff = v.tijd - nu
                Text(
                    "Volgende voeding ${voedKlok24(v.tijd)}" + if (v.laat) " · laat" else if (v.bed) " · bedtijd" else "",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp),
                )
                Klein(if (kotlin.math.abs(diff) < 5 * MIN) "nu" else if (diff > 0) "over ${duur(diff)}" else "${duur(-diff)} geleden")
            }
            Text(k.joinToString("  ·  ") { voedKlok24(it.tijd) + if (it.gedaan) " ✓" else "" }, Modifier.padding(top = 6.dp))
        }
        bedVoed?.let { IcoonRegel(R.drawable.ic_local_drink, "Bedtijdvoeding ${klok(it.tijd)}") }
        droom?.let { IcoonRegel(R.drawable.ic_local_drink, "Droomvoeding ${klok(it.tijd)}–${klok(it.tot ?: it.tijd)} · ${if (droomVia(evs, nu, inst) == "borst") "borst" else "fles"}") }
    }
}

private fun stapIcoon(soort: String) = when (soort) {
    "op" -> R.drawable.ic_sunny
    "dut" -> R.drawable.ic_bedtime
    "bed" -> R.drawable.ic_crib
    "voed", "droom", "klok" -> R.drawable.ic_local_drink
    else -> R.drawable.ic_info
}

@Composable
private fun DagKaart(db: Db, plan: SlaapPlan) {
    var bewerkt by remember { mutableStateOf<Ev?>(null) }
    bewerkt?.let { BewerkDialoog(db, it, nieuw = false) { bewerkt = null } }
    Kaart {
        KaartKop("Zo loopt de dag", "✓ = gelogd. Grijs = voorstel; het schuift mee met wat jullie loggen. Tik op een gelogd slaapje om de tijd aan te passen of het te verwijderen. Opstaan en bed stel je in bovenaan.")
        if (plan.dag.isEmpty()) Klein("Nog niets gelogd")
        plan.dag.forEach { s ->
            Row(Modifier.fillMaxWidth().clickable(enabled = s.ev != null) { bewerkt = s.ev }.padding(vertical = 3.dp).alpha(if (s.gedaan) 1f else 0.55f), verticalAlignment = Alignment.CenterVertically) {
                Text((if (s.soort == "klok") voedKlok24(s.tijd) else klok(s.tijd)) + (s.tot?.let { "–${klok(it)}" } ?: ""), Modifier.width(104.dp), fontWeight = FontWeight.Bold)
                Icoon(stapIcoon(s.soort), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(s.tekst + if (s.gedaan) " ✓" else "", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun OordeelKaart(evs: List<Ev>, nu: Long, inst: SlaapInst, g: SlaapGroep, dagen: Long) {
    val o = beoordeel(evs, nu, inst, g, dagen)
    var open by remember { mutableStateOf<Oordeel?>(null) }
    val kop = oordeelKop(o)
    Kaart {
        KaartKop("Gaat het goed?") {
            Text(kop, fontWeight = FontWeight.Bold, color = when { o.any { it.niveau == 2 } -> STUUR; o.any { it.niveau == 1 } -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.onSurfaceVariant })
        }
        if (o.isEmpty()) Klein("Zodra je slapen logt, zie je hier of het klopt")
        o.forEach { x ->
            Row(Modifier.fillMaxWidth().clickable(enabled = x.uitleg.isNotBlank()) { open = x }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icoon(
                    if (x.niveau == 0) R.drawable.ic_check_circle else R.drawable.ic_info,
                    tint = when (x.niveau) { 0 -> MaterialTheme.colorScheme.secondary; 1 -> MaterialTheme.colorScheme.primary; else -> STUUR },
                )
                Spacer(Modifier.width(10.dp))
                Text(x.tekst, Modifier.weight(1f))
                if (x.uitleg.isNotBlank()) Icoon(R.drawable.ic_chevron_right, tint = MaterialTheme.colorScheme.outline)
            }
        }
    }
    open?.let { x ->
        AlertDialog(
            onDismissRequest = { open = null }, title = { Text("Wat kun je doen?") },
            text = { Text(x.tekst + "\n\n" + x.uitleg) },
            confirmButton = { TextButton(onClick = { open = null }) { Text("Sluiten") } },
        )
    }
}

// ---- Schema ----

@Composable
fun SlaapSchema(db: Db, evs: List<Ev>, nu0: Long? = null) {
    val ctx = LocalContext.current
    val nu = nuTik(nu0, evs)
    val dagen = sprongDag(evs.find { it.type == T.BABY }, nu)
    val huidig = dagen?.let { GROEPEN.indexOf(groepVoor(it)) } ?: 1
    var gekozen by remember(huidig) { mutableIntStateOf(huidig) }
    val inst = slaapInst(db)

    Kaart {
        KaartKop("Jullie dag", "Opstaan en bed zijn jullie keuze en mogen veranderen. Ze gelden voor beide telefoons. De bedtijdroutine (voeden, luier, pyjama, slaapliedje) begint ${ROUTINE / 60} uur voor bed.")
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TijdVak("Opstaan", minTekst(inst.op), Modifier.weight(1f)) { kiesMinuut(ctx, inst.op) { zetSlaapInst(db, inst.copy(op = it)) } }
            TijdVak("In bed", minTekst(inst.bed), Modifier.weight(1f)) { kiesMinuut(ctx, inst.bed) { zetSlaapInst(db, inst.copy(bed = it)) } }
            val laatMin = dagen?.takeIf { inst.type == 2 && inst.voed }?.let { inst.laat ?: LAAT_STANDAARD }
            if (laatMin != null) TijdVak("Late voeding", tijd24(laatMin), Modifier.weight(1f)) {
                kiesLaat(ctx, laatMin) { zetSlaapInst(db, inst.copy(laat = it)) }
            }
        }
        Klein("Routine vanaf ${minTekst(inst.bed - ROUTINE)}")
    }
    Kaart {
        KaartKop("Schema", "Je mag wisselen als het niet werkt. Wat jullie loggen blijft staan, alleen de voorstellen veranderen.\n\nTot ±3 maanden telt elk schema de wakkertijd voor de dutjes; de vaste dutjestijden van schema 1 en 2 gaan pas daarna in. De voedtijden op de klok (schema 2) gelden al vanaf 2 weken.")
        METHODEN.sortedBy { it.type }.forEach { m ->
            val uitleg = m.kort + "\n\n" + (if (m.type == 3) SLAAP_REGELS.joinToString("\n\n") { (k, v) -> "**$k** $v" } else SCHEMA_TEKSTEN.first { it.type == m.type }.uit)
            Row(Modifier.fillMaxWidth().clickable { zetSlaapInst(db, inst.copy(type = m.type)) }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(inst.type == m.type, { zetSlaapInst(db, inst.copy(type = m.type)) })
                Column(Modifier.weight(1f)) {
                    Text("${m.type} · ${m.naam}", fontWeight = FontWeight.Bold)
                    Klein(m.boeken)
                }
                InfoKnop("Schema ${m.type} · ${m.naam}", uitleg)
            }
        }
    }
    Kaart {
        KaartKop("Voeden", "De app herkent borst en fles uit wat je logt: overdag, bij de bedtijdvoeding en bij de droomvoeding. Wil je of je partner voedingen niet bijhouden, zet dit dan uit: dan staan er geen voedingsregels, geen voedseintjes en geen controle op voedingen.\n\nGeldt alleen op deze telefoon.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Voedingen meenemen", Modifier.weight(1f))
            Switch(inst.voed, { db.set("slaap.voed", if (it) null else "0"); Herinneringen.controleer(ctx) })
        }
        if (inst.voed) {
            Text("Droomvoeding met", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to "Automatisch", "fles" to "Fles", "borst" to "Borst").forEach { (k, t) ->
                    FilterChip(inst.via == k, { db.set("slaap.via", if (k == "auto") null else k); Herinneringen.controleer(ctx) }, { Text(t) })
                }
            }
            if (inst.via == "auto") Klein("Nu: ${if (droomVia(evs, nu, inst) == "borst") "borst" else "fles"}")
        }
        if (inst.type != 2) Klein("Voeden op de klok, met een seintje op elke voedtijd: kies schema 2.")
    }
    if (inst.type != 3) {
        if (inst.type == 2) VoedKlokKaart(inst, dagen, evs, nu)
        SchemaTekstInhoud(SCHEMA_TEKSTEN.first { it.type == inst.type })
        GoedOmTeWeten()
        return
    }
    SlaapKop("Per leeftijd")
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GROEPEN.forEachIndexed { i, gr ->
            FilterChip(gekozen == i, { gekozen = i }, { Text(gr.naam + if (i == huidig && dagen != null) " · nu" else "") })
        }
    }
    GroepInhoud(GROEPEN[gekozen], inst)
    GoedOmTeWeten()
}

/** "07:00 · 10:00 · … · 22:30": de tijden van [k] bij jullie Opstaan, bed en late voeding. */
private fun voedLijst(k: VoedKlok, inst: SlaapInst, fles: Boolean) =
    voedMinuten(k, inst, fles).joinToString(" · ") { tijd24(it.min) + if (it.laat && it.afbouw) " (afbouwen)" else "" }

/** 24:00 blijft 24:00; daarna (24:30) wordt 00:30. */
private fun tijd24(min: Int) = if (min > 1440) minTekst(min - 1440) else minTekst(min)

@Composable
private fun VoedKlokKaart(inst: SlaapInst, dagen: Long?, evs: List<Ev>, nu: Long) {
    val nuK = dagen?.let { voedKlok(it) }
    val fles = flesOverdag(evs, nu)
    Kaart {
        KaartKop(
            "Voedtijden",
            "Gerekend uit jullie dag en de leeftijd, niet uit één boek: de eerste voeding bij Opstaan, de dagvoedingen gelijk verdeeld tot de bedtijdvoeding aan het begin van de routine, en de late voeding (droomvoeding). " +
                "Alleen de afstand tussen de dagvoedingen hangt van de leeftijd af (borst korter dan fles). Het is het uiterste moment: honger gaat voor de klok.\n\n" +
                "Per leeftijd staat bij elk boek wat het zegt. Buskruit met muisjes is het enige boek met klokuren en kiest voor voeden op de klok; AAP, Oster en Callahan voor op aanvraag. De tijden uit Buskruit zijn dus een voorbeeld.\n\n" +
                "Voor fles geldt: volg de verpakking en het consultatiebureau. Rekenregel AAP: ±75 ml per 450 g lichaamsgewicht per dag, hoogstens ±960 ml.",
        )
        if (!inst.voed) Klein("Voedingen meenemen staat uit op deze telefoon: dan geen voedtijden en geen seintjes.")
        else if (nuK == null) Klein("Voor deze leeftijd geven de boeken geen voedtijden.")
        else {
            Text("Nu · ${nuK.naam} · ${if (fles) "fles" else "borst"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(voedLijst(nuK, inst, fles), style = MaterialTheme.typography.titleMedium)
        }
        VOEDKLOK.forEach { k ->
            Uitklap(k.naam + if (k === nuK) " · nu" else "") {
                Column {
                    Text("Borst  ${voedLijst(k, inst, false)}", fontWeight = FontWeight.Bold)
                    Text("Fles  ${voedLijst(k, inst, true)}", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
                    Klein("Fles per voeding: ${k.fles} (AAP, gerekend)")
                    k.boeken.forEach { (boek, tekst) ->
                        Text(boek, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                        Text(tekst)
                    }
                }
            }
        }
    }
}

@Composable
private fun TijdVak(label: String, tijd: String, modifier: Modifier, klik: () -> Unit) {
    Surface(modifier.clickable(onClick = klik), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(tijd, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun GoedOmTeWeten() = Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Text("Goed om te weten", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
    InfoKnop("Goed om te weten", SLAAP_LETOP.joinToString("\n\n"))
}

@Composable
private fun SchemaTekstInhoud(t: SchemaTekst) {
    SlaapKop("Schema ${t.type} · ${t.naam}", t.uit + "\n\n" + t.voet)
    SlaapKop("Zo werkt het")
    t.werkt.forEach { (k, v) -> Uitklap(k) { Text(vet(v)) } }
    SlaapKop("Dagschema")
    t.dagen.forEach { VoorbeeldKaart(it) }
    SlaapKop("Per leeftijd")
    t.rijen.forEach { (leeftijd, kv) ->
        Uitklap(leeftijd) {
            Column {
                kv.forEach { (k, v) ->
                    Text(k, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                    Text(vet(v))
                }
            }
        }
    }
    SlaapKop("Slapen leren")
    t.leer.forEach { (k, v) -> Uitklap(k) { Text(vet(v)) } }
}

@Composable
private fun GroepInhoud(gr: SlaapGroep, inst: SlaapInst) {
    val t = gr.tekst
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(t.naam, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
        InfoKnop(t.naam, listOf(t.lead, t.voetnoot, "Bronnen: ${t.bron}").filter { it.isNotBlank() }.joinToString("\n\n"))
    }
    // Bed en laatste dutje volgen jullie eigen bedtijd, niet het voorbeeld uit de tekst.
    val chips = t.chips.map { c ->
        when {
            c.first == "Bed" && gr.berekenen == 2 -> Triple("Bed", minTekst(inst.bed), "jullie keuze")
            c.first == "Laatste dutje" && gr.berekenen == 2 -> Triple("Laatste dutje", "klaar ${minTekst(inst.bed - gr.laatste)}", "bij bed om ${minTekst(inst.bed)}")
            else -> c
        }
    }
    chips.chunked(2).forEach { rij ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            rij.forEach { (l, v, s) ->
                Surface(Modifier.weight(1f), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.padding(12.dp)) {
                        Text(l, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(v, style = MaterialTheme.typography.titleMedium)
                        Text(s, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (rij.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    SlaapKop("Regels")
    t.regels.forEach { (k, v) -> Uitklap(k) { Text(vet(v)) } }
    if (t.voorbeelden.isNotEmpty()) {
        SlaapKop("Voorbeelddagen")
        t.voorbeelden.forEach { VoorbeeldKaart(it) }
    }
    if (t.vragen.isNotEmpty()) {
        SlaapKop("Vragen")
        t.vragen.forEach { (v, a) -> Uitklap(v) { Text(vet(a)) } }
    }
    if (t.anders.isNotEmpty()) {
        SlaapKop("Als het anders loopt")
        t.anders.forEach { (v, a) -> Uitklap(v) { Text(vet(a)) } }
    }
}

private fun voorbeeldIcoon(soort: String) = when (soort) {
    "wake" -> R.drawable.ic_sunny
    "nap" -> R.drawable.ic_bedtime
    "feed" -> R.drawable.ic_local_drink
    "bed" -> R.drawable.ic_crib
    else -> R.drawable.ic_info
}

/** Voorbeelddag: eerst alleen de titel, na een tik de tijden. */
@Composable
private fun VoorbeeldKaart(v: Voorbeeld) {
    var open by remember { mutableStateOf(false) }
    Kaart {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(v.titel, style = MaterialTheme.typography.titleMedium)
                if (v.kop.isNotBlank()) Klein(v.kop)
            }
            Icoon(R.drawable.ic_chevron_right, Modifier.rotate(if (open) 90f else 0f), MaterialTheme.colorScheme.outline)
        }
        if (open) {
            if (v.uitleg.isNotBlank()) Klein(v.uitleg)
            v.stappen.forEach { s ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                    Text(s.tijd, Modifier.width(104.dp), fontWeight = FontWeight.Bold)
                    Icoon(voorbeeldIcoon(s.soort), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    Text(s.tekst, Modifier.weight(1f))
                }
            }
        }
    }
}

// ---- Week ----

@Composable
fun SlaapWeek(db: Db, evs: List<Ev>, nu0: Long? = null) {
    val nu = nuTik(nu0, evs)
    val inst = slaapInst(db)
    val w = weekStats(evs, nu, inst)
    val met = w.filter { it.dutten > 0 || it.nachtMin > 0 }
    if (met.isEmpty()) {
        Kaart { Text("Nog geen slaap gelogd. Na een paar dagen zie je hier de week.") }
        return
    }
    fun gem(x: List<Double>) = if (x.isEmpty()) null else x.average()
    fun u(min: Double) = duur((min * MIN).toLong())
    val dagen = met.filter { it.dutten > 0 }
    Kaart {
        KaartKop("Gemiddeld per dag", "Over ${met.size} ${if (met.size == 1) "dag" else "dagen"} met gelogde slaap. Een nachtstuk loopt van bed tot de volgende keer wakker. Voedingen staan alleen erbij als ze gelogd zijn.")
        gem(dagen.map { it.dutten.toDouble() })?.let { Text("Dutjes: ${String.format(Locale("nl", "NL"), "%.1f", it)} per dag, samen ${u(gem(dagen.map { d -> d.dutMin.toDouble() })!!)}") }
        gem(met.mapNotNull { it.langsteNacht?.toDouble() })?.let { Text("Langste nachtstuk: ${u(it)}") }
        gem(met.mapNotNull { it.opstaan?.toDouble() })?.let { Text("Opstaan: ${minTekst(it.toInt())}") }
        gem(met.mapNotNull { it.bed?.toDouble() })?.let { Text("Naar bed: ${minTekst(it.toInt())}") }
        gem(met.map { it.voedingen.toDouble() })?.takeIf { inst.voed }?.let { Text("Voedingen: ${String.format(Locale("nl", "NL"), "%.1f", it)} per dag") }
    }
    Kaart {
        KaartKop("Laatste 7 dagen")
        Row(Modifier.fillMaxWidth().padding(start = 60.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0", "6", "12", "18", "24").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        val dut = MaterialTheme.colorScheme.primary
        val nacht = MaterialTheme.colorScheme.secondary
        val spoor = MaterialTheme.colorScheme.surfaceContainerHigh
        val punt = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        val slaap = evs.filter { it.type == T.SLAAP && !it.weg }
        val voed = if (inst.voed) evs.filter { !it.weg && (it.type == T.BORST || it.type == T.FLES) } else emptyList()
        w.forEach { d ->
            val van = d.dag.ms()
            val tot = d.dag.plusDays(1).ms()
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(datum(van).split(" ").take(2).joinToString(" "), Modifier.width(60.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                Canvas(Modifier.weight(1f).height(18.dp)) {
                    drawRoundRect(spoor, size = size, cornerRadius = CornerRadius(4.dp.toPx()))
                    slaap.filter { it.start < tot && (it.eind ?: nu) > van }.forEach { s ->
                        val a = (maxOf(s.start, van) - van).toFloat() / DAG * size.width
                        val b = (minOf(s.eind ?: nu, tot) - van).toFloat() / DAG * size.width
                        drawRect(if (isNacht(s.start, inst)) nacht else dut, Offset(a, 0f), Size((b - a).coerceAtLeast(2f), size.height))
                    }
                    voed.filter { it.start in van until tot }.forEach { f ->
                        drawCircle(punt, 2.5.dp.toPx(), Offset((f.start - van).toFloat() / DAG * size.width, size.height / 2))
                    }
                }
            }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Legenda(dut, "Dutje"); Legenda(nacht, "Nacht"); if (inst.voed) Legenda(punt, "Voeding")
        }
    }
    Kaart {
        KaartKop("Per dag")
        w.filter { it.dutten > 0 || it.nachtMin > 0 || it.voedingen > 0 }.forEach { d ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(datum(d.dag.ms()), fontWeight = FontWeight.Bold)
                Klein(
                    listOfNotNull(
                        d.opstaan?.let { "op ${minTekst(it)}" },
                        if (d.dutten > 0) "${d.dutten} dutjes · ${duur(d.dutMin * MIN)}" else null,
                        d.bed?.let { "bed ${minTekst(it)}" },
                        d.langsteNacht?.let { "nacht ${duur(it * MIN)}" },
                        if (d.voedingen > 0 && inst.voed) "${d.voedingen}× voeding" else null,
                    ).joinToString(" · "),
                )
            }
        }
    }
}

@Composable
private fun Legenda(kleur: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Canvas(Modifier.size(12.dp)) { drawCircle(kleur) }
    Spacer(Modifier.width(6.dp))
    Text(t, style = MaterialTheme.typography.labelMedium)
}
