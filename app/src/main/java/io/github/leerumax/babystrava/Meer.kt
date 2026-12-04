@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.leerumax.babystrava

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Een pagina onder Meer: een log-onderdeel, of een instelling/info met eigen inhoud. */
class Pagina(val titel: String, val icoon: Int, val onderdeel: Onderdeel? = null, val inhoud: @Composable (Db, List<Ev>, Melder) -> Unit = { _, _, _ -> })

val LUISTEREN = Pagina("Luisteren", R.drawable.ic_hearing, inhoud = { db, evs, _ -> Luisteren(db, evs) })

val BABY_PAGINA = Pagina("Baby en jij", R.drawable.ic_person, inhoud = { db, evs, _ -> BabyKaart(db, evs) })

/** Meer, in groepen. */
val MEER: List<Pair<String, List<Pagina>>> = listOf(
    "Bijhouden" to ONDERDELEN.map { Pagina(it.titel, it.icoon, onderdeel = it) } + listOf(
        Pagina("Afspraken", R.drawable.ic_event, inhoud = { db, evs, _ -> AfsprakenKaart(db, evs, System.currentTimeMillis()) }),
        Pagina("Voorraad moedermelk", R.drawable.ic_kitchen, inhoud = { db, evs, _ -> VoorraadKaart(db, evs, System.currentTimeMillis()) }),
    ),
    "Instellingen" to listOf(
        BABY_PAGINA,
        Pagina("Herinneringen", R.drawable.ic_notifications, inhoud = { db, evs, _ -> HerinneringKaart(db, evs) }),
        Pagina("Delen met partner", R.drawable.ic_share, inhoud = { db, evs, _ -> DelenKaart(db, evs) }),
        Pagina("Nachtstand", R.drawable.ic_dark_mode, inhoud = { db, _, _ -> NachtKaart(db) }),
        Pagina("Backup", R.drawable.ic_backup, inhoud = { db, _, m -> BackupKaart(db, m) }),
    ),
    "Info" to listOf(
        Pagina("De geluidjes", R.drawable.ic_hearing, inhoud = { _, _, _ -> GeluidjesInfo() }),
        Pagina("Over Baby Knowledge", R.drawable.ic_info, inhoud = { _, _, _ -> OverKaart() }),
    ),
    "Geavanceerd" to listOf(
        Pagina("Babyfoon-server", R.drawable.ic_sensors, inhoud = { db, evs, _ -> ServerKaart(db, evs) }),
    ),
)

@Composable
fun PaginaScherm(db: Db, evs: List<Ev>, melder: Melder, p: Pagina, terug: () -> Unit) {
    p.onderdeel?.let {
        OnderdeelPagina(db, evs, it, terug)
        return
    }
    BackHandler(onBack = terug)
    Column(Modifier.fillMaxSize()) {
        Balk(p.titel, terug)
        // Luisteren scrolt zelf.
        if (p == LUISTEREN) { p.inhoud(db, evs, melder); return@Column }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            p.inhoud(db, evs, melder)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun NachtKaart(db: Db) {
    Db.versie.collectAsState().value // instelling hieronder: opnieuw tekenen bij elke wijziging
    Kaart {
        Kop("Nachtstand")
        Klein("Zwart en amber, scherm gedimd, grote knoppen. Automatisch tussen 21 en 7 uur.")
        val stand = db.get("nacht") ?: "auto"
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("auto" to "Automatisch", "aan" to "Altijd", "uit" to "Nooit").forEach { (k, t) ->
                FilterChip(stand == k, { db.set("nacht", if (k == "auto") null else k) }, { Text(t) })
            }
        }
    }
}

@Composable
fun GeluidjesInfo() {
    Kaart {
        Kop("De vijf geluidjes")
        Text(
            "Volgens Priscilla Dunstan maken baby's van 0 tot ongeveer 3 maanden vlak vóór het huilen een reflexgeluid " +
                "dat vertelt wat er is. Wetenschappelijk is het niet bewezen; zie het als hint. De app leert van wat jullie bevestigen, " +
                "en de klok (tijd sinds voeding, wakkertijd) telt mee.",
        )
    }
    SOUNDS.forEach { s ->
        Kaart(s.tint()) {
            Text("${s.emoji} ${s.name}: ${s.meaning}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(s.hoorJe, Modifier.padding(vertical = 4.dp))
            s.doen.forEach { Text("• $it") }
        }
    }
    Kaart {
        Kop("Wanneer bel je de huisarts?")
        BEL_DE_HUISARTS.forEach { Text("• $it") }
    }
}

@Composable
fun OverKaart() {
    val ctx = LocalContext.current
    Kaart {
        Kop("Over Baby Knowledge")
        Klein(
            "Versie ${ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName}. Alles staat op deze telefoon. " +
                "Delen gaat rechtstreeks naar de telefoon van je partner op dezelfde wifi, of versleuteld via een ntfy-server " +
                "met jullie partnercode. Ook de babyfoon (ntfy + WebRTC/TURN) is end-to-end versleuteld.",
        )
        Spacer(Modifier.height(8.dp))
        Text("Geen medisch hulpmiddel. De herkenning is een hint, geen diagnose. Twijfel je over je baby, bel de huisarts; bij direct gevaar 112.")
        Spacer(Modifier.height(8.dp))
        Klein("Open-source babylogboek (MIT).")
    }
}

@Composable
fun BabyKaart(db: Db, evs: List<Ev>) {
    val ctx = LocalContext.current
    val baby = evs.find { it.type == T.BABY } ?: Ev(T.BABY, T.BABY, 0)
    var naam by remember(baby.tekst) { mutableStateOf(baby.tekst.orEmpty()) }
    var mijn by remember { mutableStateOf(db.mijnNaam.orEmpty()) }
    // De regel opnieuw lezen: tijdens het kiezen kan je partner de naam of datum hebben aangepast.
    val kiesFoto = fotoKiezer { id -> db.put((db.een(T.BABY) ?: baby).copy(sessie = id)) }
    Kaart {
        Kop("Jullie baby")
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            BabyFoto(baby, 72.dp)
            Spacer(Modifier.width(12.dp))
            TextButton(onClick = kiesFoto) { Text(if (baby.foto == null) "Foto kiezen" else "Andere foto") }
            if (baby.foto != null) TextButton(onClick = { db.put(baby.copy(sessie = null)) }) { Text("Foto weg") }
        }
        OutlinedTextField(naam, { naam = it }, label = { Text("Naam") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        if (naam != baby.tekst.orEmpty()) TextButton(onClick = { db.put(baby.copy(tekst = naam.trim())) }) { Text("Naam opslaan") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (baby.start > 0) "Geboren ${datum(baby.start)}" else "Geboortedatum nog niet ingevuld", Modifier.weight(1f))
            TextButton(onClick = { kiesDatum(ctx, if (baby.start > 0) baby.start else System.currentTimeMillis()) { db.put(baby.copy(start = it.dag().ms())) } }) { Text("Kies") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(baby.eind?.takeIf { it > 0 }?.let { "Uitgerekend ${datum(it)}" } ?: "Uitgerekende datum nog niet ingevuld", Modifier.weight(1f))
            TextButton(onClick = { kiesDatum(ctx, baby.eind?.takeIf { it > 0 } ?: baby.start.takeIf { it > 0 } ?: System.currentTimeMillis()) { db.put(baby.copy(eind = it.dag().ms())) } }) { Text("Kies") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("meisje", "jongen").forEach { k -> FilterChip(baby.kant == k, { db.put(baby.copy(kant = k)) }, { Text(k) }) }
        }
        Klein("Geboortedatum en jongen/meisje zijn voor week voor week en de groeicurve; de uitgerekende datum voor de sprongen.")
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        OutlinedTextField(mijn, { mijn = it }, label = { Text("Jouw naam (op deze telefoon)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        if (mijn != db.mijnNaam.orEmpty()) TextButton(onClick = { db.set("naam", mijn.trim()) }) { Text("Opslaan") }
        Klein("Zo zie je in het logboek wie wat deed.")
    }
}

@Composable
fun HerinneringKaart(db: Db, evs: List<Ev>) {
    val ctx = LocalContext.current
    Db.versie.collectAsState().value // schakelaars lezen instellingen: opnieuw tekenen bij elke wijziging
    val dagen = dagenOud(evs.find { it.type == T.BABY }, System.currentTimeMillis())
    fun schakel(k: String, aan: Boolean) {
        db.set(k, if (aan) "1" else null)
        Herinneringen.controleer(ctx)
    }
    Kaart {
        Kop("Herinneringen")
        MeldingenHint()
        val am = ctx.getSystemService(android.app.AlarmManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            Klein("Zonder 'wekkers en herinneringen' komen de seintjes soms een paar minuten te laat (de telefoon bundelt ze).")
            TextButton(onClick = {
                ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:${ctx.packageName}")))
            }) { Text("Wekker op de minuut toestaan") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Vitamine D (elke dag)", Modifier.weight(1f))
            Switch(db.get("vit.D") == "1", { schakel("vit.D", it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Vitamine K (borstvoeding, dag 8 t/m week 12)", Modifier.weight(1f))
            Switch(db.get("vit.K") == "1", { schakel("vit.K", it) })
        }
        if (dagen != null && !vitamineKNodig(dagen)) Klein("Vitamine K is voorbij week 12; de herinnering staat stil.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Herinneren om ${db.get("vit.tijd") ?: "09:00"}", Modifier.weight(1f))
            TextButton(onClick = {
                val t = (db.get("vit.tijd") ?: "09:00").split(":").map { it.toInt() }
                android.app.TimePickerDialog(ctx, { _, h, m -> db.set("vit.tijd", "%02d:%02d".format(h, m)); Herinneringen.controleer(ctx) }, t[0], t[1], true).show()
            }) { Text("Tijd") }
        }
        Klein("Alleen als het die dag nog niet gegeven is, ook niet door je partner.")
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Seintjes van het slaapschema", Modifier.weight(1f))
            Switch(db.get("wakker.uit") != "1", { db.set("wakker.uit", if (it) null else "1"); Herinneringen.controleer(ctx) })
        }
        Klein("Opstaantijd, bijna slaaptijd, dutje bijna 2 u, bedtijdroutine, naar bed en droomvoeding, volgens het tabblad Slaap (met geluid en trillen)" +
            (dagen?.let { d -> sprongDag(evs.find { it.type == T.BABY }, System.currentTimeMillis())?.let { groepVoor(it) }?.takeIf { it.berekenen > 0 }?.let { " (nu: schema ${it.naam})" } } ?: "") + ".")
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Seintje 2 dagen voor een sprong", Modifier.weight(1f))
            Switch(db.get("sprong.uit") != "1", { db.set("sprong.uit", if (it) null else "1"); Herinneringen.controleer(ctx) })
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Pillen en tepelcrème onthouden", Modifier.weight(1f))
            Switch(Pillen.aan(db), { db.set("pil.aan", if (it) "1" else "0"); Herinneringen.controleer(ctx) })
        }
        if (Pillen.aan(db)) {
            PILLEN.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.naam, Modifier.weight(1f))
                    Switch(db.get("pil.${p.sleutel}") != "0", { db.set("pil.${p.sleutel}", if (it) null else "0"); Herinneringen.controleer(ctx) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tepelcrème na elke borstvoeding (${CREME_DOEL}× per dag)", Modifier.weight(1f))
                Switch(Pillen.cremeAan(db), { db.set("creme.aan", if (it) null else "0"); Herinneringen.controleer(ctx) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pillen: seintje vanaf ${Pillen.tijd(db)}", Modifier.weight(1f))
                TextButton(onClick = {
                    val t = Pillen.tijd(db)
                    android.app.TimePickerDialog(ctx, { _, h, m -> db.set("pil.tijd", "%02d:%02d".format(h, m)); Herinneringen.controleer(ctx) }, t.hour, t.minute, true).show()
                }) { Text("Tijd") }
            }
            Klein("Het seintje blijft staan tot het afgevinkt is. Alles hier geldt alleen voor deze telefoon en voor jou: je partner stelt zijn of haar eigen telefoon apart in en heeft een eigen afvinklijst (zet je naam bij Baby en jij, dan blijft dat ook zo na een nieuwe telefoon).")
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Seintje om te kolven na een voeding", Modifier.weight(1f))
            Switch(db.get("kolf.aan") == "1", { schakel("kolf.aan", it) })
        }
        if (db.get("kolf.aan") == "1") {
            for (n in 1..2) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Voeding rond ${Herinneringen.kolfTijd(db, n)}", Modifier.weight(1f))
                TextButton(onClick = {
                    val t = Herinneringen.kolfTijd(db, n)
                    android.app.TimePickerDialog(ctx, { _, h, m -> db.set("kolf.t$n", "%02d:%02d".format(h, m)); Herinneringen.controleer(ctx) }, t.hour, t.minute, true).show()
                }) { Text("Tijd") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Seintje ${Herinneringen.kolfWacht(db)} min na de voeding", Modifier.weight(1f))
                TextButton(onClick = {
                    val opties = listOf(5, 10, 15, 20, 30, 45)
                    db.set("kolf.min", opties[(opties.indexOf(Herinneringen.kolfWacht(db)) + 1) % opties.size].toString()); Herinneringen.controleer(ctx)
                }) { Text("Anders") }
            }
            Klein("Voor een voeding die tot 1,5 uur voor of na die tijden begon, ook als je partner hem vastlegde. Geen seintje als je al gekolfd hebt. Zet dit aan op de telefoon van wie moet kolven.")
        }
    }
}

@Composable
fun AfsprakenKaart(db: Db, evs: List<Ev>, nu: Long) {
    var nieuw by remember { mutableStateOf(false) }
    var wijzig by remember { mutableStateOf<Ev?>(null) }
    Kaart {
        Kop("Afspraken")
        val komend = evs.filter { it.type == T.AFSPRAAK && it.start > nu - UUR }.sortedBy { it.start }
        if (komend.isEmpty()) Klein("Consultatiebureau, vaccinaties of huisarts: je krijgt de avond ervoor en een uur van tevoren een seintje.")
        komend.forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { wijzig = a }) {
                    Text(a.tekst ?: "Afspraak", fontWeight = FontWeight.Bold)
                    Klein("${datum(a.start)} ${klok(a.start)} · tik om aan te passen")
                }
                TextButton(onClick = { db.put(a.copy(weg = true)) }) { Text("Weg") }
            }
        }
        TextButton(onClick = { nieuw = true }) { Text("＋ Afspraak") }
    }
    if (nieuw) AfspraakDialoog(null, { nieuw = false }) { db.put(it) }
    wijzig?.let { a -> AfspraakDialoog(a, { wijzig = null }) { db.put(it) } }
}

@Composable
fun AfspraakDialoog(oud: Ev?, sluit: () -> Unit, opslaan: (Ev) -> Unit) {
    val ctx = LocalContext.current
    var wat by remember { mutableStateOf(oud?.tekst ?: "Consultatiebureau") }
    var tijd by remember { mutableLongStateOf(oud?.start ?: (System.currentTimeMillis().dag().plusDays(1).ms() + 10 * UUR)) }
    AlertDialog(
        onDismissRequest = sluit,
        title = { Text("Afspraak") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Consultatiebureau", "Vaccinatie", "Huisarts").forEach { k -> FilterChip(wat == k, { wat = k }, { Text(k, fontSize = 12.sp) }) }
                }
                OutlinedTextField(wat, { wat = it }, label = { Text("Wat") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${datum(tijd)} ${klok(tijd)}", Modifier.weight(1f))
                    TextButton(onClick = { kiesDatum(ctx, tijd) { tijd = it } }) { Text("Dag") }
                    TextButton(onClick = { kiesTijd(ctx, tijd) { tijd = it } }) { Text("Tijd") }
                }
            }
        },
        confirmButton = {
            Button(enabled = wat.isNotBlank(), onClick = {
                opslaan(oud?.copy(start = tijd, tekst = wat.trim()) ?: Ev(nieuwId(), T.AFSPRAAK, tijd, tekst = wat.trim()))
                sluit()
            }) { Text("Opslaan") }
        },
        dismissButton = { TextButton(onClick = sluit) { Text("Annuleer") } },
    )
}

@Composable
fun VoorraadKaart(db: Db, evs: List<Ev>, nu: Long) {
    var nieuw by remember { mutableStateOf(false) }
    Kaart {
        Kop("Voorraad moedermelk")
        val v = evs.filter { it.type == T.VOORRAAD && it.eind == null }.sortedBy { opTot(it) }
        if (v.isEmpty()) Klein("Leeg. Na het kolven kies je waar de melk heen gaat; hij verschijnt dan hier.")
        v.forEach { e ->
            val over = opTot(e) - nu
            Column(Modifier.padding(vertical = 4.dp)) {
                Text("${e.ml ?: "?"} ml · ${e.kant} · gekolfd ${datum(e.start)}", fontWeight = FontWeight.Bold)
                Text(
                    if (over < 0) "over de datum" else "op tot ${datum(opTot(e))} ${klok(opTot(e))} (nog ${duur(over)})",
                    fontSize = 13.sp, color = if (over < 12 * UUR) Color(0xFFB8622A) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(onClick = {
                        val t = System.currentTimeMillis()
                        db.put(e.copy(eind = t), Ev(nieuwId(), T.FLES, t, ml = e.ml, kant = "moedermelk"))
                    }) { Text("Gegeven") }
                    if (e.kant == "vriezer" || e.kant == "vriesvak") FilledTonalButton(onClick = { db.put(e.copy(kant = "ontdooid", sinds = System.currentTimeMillis())) }) { Text("Ontdooien") }
                    TextButton(onClick = { db.put(e.copy(eind = System.currentTimeMillis(), tekst = "weggegooid")) }) { Text("Weg") }
                }
            }
        }
        TextButton(onClick = { nieuw = true }) { Text("＋ Zelf toevoegen") }
        HorizontalDivider(Modifier.padding(vertical = 6.dp))
        Klein("Bewaren (Voedingscentrum):")
        BEWAREN.forEach { Klein("• $it") }
    }
    if (nieuw) {
        var ml by remember { mutableIntStateOf(100) }
        var plek by remember { mutableStateOf("koelkast") }
        AlertDialog(
            onDismissRequest = { nieuw = false },
            title = { Text("Voorraad") },
            text = {
                Column {
                    Stepper("Hoeveel", ml, 10) { ml = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("koelkast", "vriezer", "vriesvak").forEach { k -> FilterChip(plek == k, { plek = k }, { Text(k) }) }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val t = System.currentTimeMillis()
                    db.put(Ev(nieuwId(), T.VOORRAAD, t, ml = ml, kant = plek, sinds = t))
                    nieuw = false
                }) { Text("Opslaan") }
            },
            dismissButton = { TextButton(onClick = { nieuw = false }) { Text("Annuleer") } },
        )
    }
}

/**
 * Waarschuwing als meldingen uit staan of de telefoon de app in slaap mag zetten: dan komen herinneringen,
 * babyfoonmeldingen en het delen op de achtergrond niet of te laat. Niets aan de hand = niets te zien.
 */
@SuppressLint("BatteryLife")
@Composable
fun MeldingenHint(gevolg: String = "herinneringen komen dan te laat of niet") {
    val ctx = LocalContext.current
    val kleur = Color(0xFFB8622A)
    if (!ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
        Text("Meldingen staan uit voor Baby Knowledge: herinneringen en de babyfoon kunnen je niets laten weten.", color = kleur)
        TextButton(onClick = {
            ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
        }) { Text("Meldingen aanzetten") }
    }
    if (!ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)) {
        Klein("Samsung zet apps graag in slaap; $gevolg.")
        TextButton(onClick = {
            ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
        }) { Text("Batterijbeperking uitzetten") }
        HorizontalDivider(Modifier.padding(vertical = 6.dp))
    }
}

@Composable
fun DelenKaart(db: Db, evs: List<Ev>) {
    val ctx = LocalContext.current
    var invullen by remember { mutableStateOf(false) }
    var ontkoppel by remember { mutableStateOf(false) }
    // Zelf naar wijzigingen luisteren: na "Code maken" bleef de pagina anders de oude stand tonen (melding 11-11).
    Db.versie.collectAsState().value
    val code = db.get("partner.code")
    Kaart {
        Kop("Delen met je partner")
        if (code == null) {
            Text("Zie allebei hetzelfde logboek. Thuis praten de telefoons rechtstreeks met elkaar op de wifi, buiten de wifi gaat het versleuteld via je eigen ntfy-server. Beide met een partnercode, geen account.")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { Delen.koppel(ctx, Code.nieuw()) }) { Text("Code maken") }
                FilledTonalButton(onClick = { invullen = true }) { Text("Code invullen") }
            }
            Klein("De één maakt een code, de ander vult die in.")
        } else {
            Text("Partnercode", fontWeight = FontWeight.Bold)
            Text(code, fontFamily = FontFamily.Monospace, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Klein("Laat je partner deze code invullen bij 'Code invullen'. Deel hem met niemand anders.")
            Spacer(Modifier.height(8.dp))
            val peers = Delen.peers(db)
            if (peers.isEmpty()) Text("Nog geen contact gehad. Beide telefoons op dezelfde wifi, of allebei met internet, en de app open.")
            peers.forEach { (_, naam, laatst) ->
                Text("$naam: " + (laatst?.let { "bijgewerkt ${duur(System.currentTimeMillis() - it)} geleden" } ?: "nog niet"))
            }
            val internet = Relay.status.collectAsState().value
            if (internet.isNotBlank()) Klein("Via internet: $internet")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { Delen.nu(ctx); Relay.duw(ctx); Relay.vraagNu() }) { Text("Nu bijwerken") }
                TextButton(onClick = { ontkoppel = true }) { Text("Ontkoppelen") }
            }
            MeldingenHint("het delen wacht dan tot je de app opent")
        }
    }
    if (invullen) {
        var tekst by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { invullen = false },
            title = { Text("Partnercode invullen") },
            text = {
                OutlinedTextField(tekst, { tekst = it.uppercase() }, label = { Text("XXXX-XXXX-XXXX") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
            },
            confirmButton = { Button(enabled = Code.schoon(tekst) != null, onClick = { Delen.koppel(ctx, tekst); invullen = false }) { Text("Koppelen") } },
            dismissButton = { TextButton(onClick = { invullen = false }) { Text("Annuleer") } },
        )
    }
    if (ontkoppel) {
        AlertDialog(
            onDismissRequest = { ontkoppel = false },
            title = { Text("Ontkoppelen?") },
            text = { Text("Deze telefoon deelt dan niets meer. Wat er al staat blijft staan, ook bij je partner.") },
            confirmButton = { Button(onClick = { Delen.ontkoppel(ctx); ontkoppel = false }) { Text("Ontkoppelen") } },
            dismissButton = { TextButton(onClick = { ontkoppel = false }) { Text("Annuleer") } },
        )
    }
}

@Composable
fun BackupKaart(db: Db, melder: Melder) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val maak = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val n = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { Backup.maak(ctx, db, it) } } }
            melder(n.fold({ "Backup gemaakt: $it regels" }, { "Backup mislukt: ${it.message}" }), null)
        }
    }
    val terug = terugzetten(db, melder)
    Kaart {
        Kop("Backup")
        Klein("Eén zip met het hele logboek, de opnames en de foto's. Bewaar hem waar je wilt (bijvoorbeeld Nextcloud). Terugzetten voegt samen: er gaat niets verloren. De partnercode zit er bewust niet in.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { maak.launch("baby-knowledge-backup-${System.currentTimeMillis().dag()}.zip") }) { Text("Backup maken") }
            FilledTonalButton(onClick = terug) { Text("Terugzetten") }
        }
    }
}

/** Een backup-zip kiezen en samenvoegen met het logboek (ook een backup uit Huiltje). */
@Composable
fun terugzetten(db: Db, melder: Melder): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val kies = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val n = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.use { Backup.terug(ctx, db, it) } } }
            melder(n.fold({ "Teruggezet: $it regels nieuw of bijgewerkt" }, { "Terugzetten mislukt: ${it.message}" }), null)
        }
    }
    return { kies.launch(arrayOf("application/zip", "application/octet-stream")) }
}

/** De voorganger (Baby Knowledge is een voortzetting van Huiltje, met een eigen app-ID). */
const val HUILTJE = "io.github.leerumax.huiltje"

/**
 * Staat Huiltje nog op deze telefoon: zo zet je de gegevens over. Het backupformaat is hetzelfde, dus een zip uit Huiltje
 * kan hier terug (en andersom). Huiltje daarna verwijderen: beide apps delen met de partner op dezelfde poorten.
 */
@Composable
fun OverzettenKaart(db: Db, melder: Melder, huiltje: android.content.Intent) {
    val ctx = LocalContext.current
    val terug = terugzetten(db, melder)
    Kaart(MaterialTheme.colorScheme.primaryContainer) {
        Kop("Overzetten uit Huiltje")
        Text("1. Open Huiltje → Meer → Backup → Backup maken.\n2. Tik hier op Terugzetten en kies die zip.\n" +
            "3. Koppel opnieuw met je partner (Meer → Delen met partner) en verwijder Huiltje: samen botsen ze bij het delen.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            FilledTonalButton(onClick = { ctx.startActivity(huiltje) }) { Text("Open Huiltje") }
            Button(onClick = terug) { Text("Terugzetten") }
        }
    }
}

object Backup {
    private val WAV = Regex("[0-9]{10,16}\\.wav")

    fun maak(ctx: Context, db: Db, os: OutputStream): Int {
        // Serverwachtwoorden (babyfoon) niet in een onversleutelde zip.
        val rijen = db.sinds(0).first.filter { it.type != T.SERVER }
        run {
            ZipOutputStream(os).use { z ->
                // Bewust nog "huiltje.json": zo blijft de backup uitwisselbaar met oudere versies.
                z.putNextEntry(ZipEntry("huiltje.json"))
                z.write(JSONObject().put("versie", 1).put("rijen", rijenJson(rijen)).toString().toByteArray())
                z.closeEntry()
                opnamesMap(ctx).listFiles()?.filter { WAV.matches(it.name) }?.forEach { f ->
                    z.putNextEntry(ZipEntry("opnames/${f.name}"))
                    f.inputStream().use { it.copyTo(z) }
                    z.closeEntry()
                }
                Fotos.map(ctx).listFiles()?.filter { Fotos.BESTAND.matches(it.name) }?.forEach { f ->
                    z.putNextEntry(ZipEntry("fotos/${f.name}"))
                    f.inputStream().use { it.copyTo(z) }
                    z.closeEntry()
                }
            }
        }
        return rijen.size
    }

    /** Alleen huiltje.json, opnames/<getal>.wav en fotos/<id>.jpg worden gelezen; andere namen (ook ../) worden genegeerd. */
    fun terug(ctx: Context, db: Db, ins: InputStream): Int {
        var n = 0
        run {
            ZipInputStream(ins).use { z ->
                generateSequence { z.nextEntry }.forEach { e ->
                    val naam = e.name.substringAfterLast('/')
                    when {
                        e.name == "huiltje.json" -> n += db.merge(rijenVan(JSONObject(z.readBytes().decodeToString()).getJSONArray("rijen")))
                        e.name == "opnames/$naam" && WAV.matches(naam) -> File(opnamesMap(ctx), naam).let { f ->
                            if (!f.exists()) f.outputStream().use { z.copyTo(it) }
                        }
                        e.name == "fotos/$naam" && Fotos.BESTAND.matches(naam) -> Fotos.schrijf(Fotos.map(ctx), naam.removeSuffix(".jpg"), z.readBytes())
                    }
                }
            }
        }
        return n
    }
}

@Composable
fun WekenKaart(dagen: Long?, altijdOpen: Boolean = false) {
    var open by remember { mutableStateOf(altijdOpen) }
    val huidig = weekVan(dagen)
    Kaart {
        Kop("Week voor week")
        if (!open) {
            huidig?.let { Text("Nu: ${it.titel}") }
            TextButton(onClick = { open = true }) { Text("Alle weken tonen") }
        } else {
            WEKEN.forEach { w ->
                Text(w.titel + if (w == huidig) "  ← nu" else "", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp),
                    color = if (w == huidig) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                Text(w.tekst, fontSize = 14.sp)
            }
            TextButton(onClick = { open = false }) { Text("Inklappen") }
        }
    }
}
