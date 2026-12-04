@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.leerumax.babystrava

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

@Composable
fun Icoon(id: Int, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, beschrijving: String? = null) =
    Icon(painterResource(id), beschrijving, modifier.size(22.dp), tint = tint)

fun icoonVan(e: Ev): Int = when (e.type) {
    T.BORST -> R.drawable.ic_breastfeeding
    T.KOLF -> R.drawable.ic_water_full
    T.FLES -> R.drawable.ic_local_drink
    T.LUIER -> if (e.kant == "poep") R.drawable.ic_baby_changing_station else R.drawable.ic_water_drop
    T.SLAAP -> R.drawable.ic_bedtime
    T.HUIL -> R.drawable.ic_hearing
    T.VITAMINE -> R.drawable.ic_medication
    T.PIL, T.CREME -> R.drawable.ic_medication
    T.GROEI -> R.drawable.ic_monitor_weight
    T.VOORRAAD -> R.drawable.ic_kitchen
    T.AFSPRAAK -> R.drawable.ic_event
    else -> R.drawable.ic_info
}

/** Een regel met een icoon ervoor, voor statusregels op kaarten. */
@Composable
fun IcoonRegel(id: Int, tekst: String, kleur: Color = MaterialTheme.colorScheme.onSurface, modifier: Modifier = Modifier) {
    Row(modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icoon(id, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Text(tekst, style = MaterialTheme.typography.bodyLarge, color = kleur)
    }
}

/** Kop van een tabblad. */
@Composable
fun SchermKop(titel: String, sub: String? = null) {
    Column(Modifier.padding(top = 16.dp, bottom = 8.dp)) {
        Text(titel, style = MaterialTheme.typography.headlineMedium)
        sub?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Balk boven een subpagina: terugpijl en titel. */
@Composable
fun Balk(titel: String, terug: () -> Unit) = TopAppBar(
    title = { Text(titel) },
    navigationIcon = { IconButton(onClick = terug) { Icoon(R.drawable.ic_arrow_back) } },
    windowInsets = WindowInsets(0),
    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
)

/** Tabbladen bovenin een scherm, met een okergele streep onder het gekozen blad. */
@Composable
fun Segmenten(keuzes: List<String>, gekozen: Int, kies: (Int) -> Unit) {
    PrimaryTabRow(
        gekozen, Modifier.fillMaxWidth().padding(bottom = 8.dp), containerColor = Color.Transparent,
        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) },
    ) {
        keuzes.forEachIndexed { i, t ->
            Tab(
                gekozen == i, { kies(i) }, selectedContentColor = MaterialTheme.colorScheme.onSurface,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) { Text(t, style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.padding(vertical = 14.dp)) }
        }
    }
}

/** Tab Logboek: de lijst, het overzicht (grafieken en patronen), of groei (gewicht, lengte, week voor week). */
@Composable
fun LogboekTab(db: Db, evs: List<Ev>) {
    var deel by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        SchermKop("Logboek")
        Segmenten(listOf("Lijst", "Overzicht", "Groei"), deel) { deel = it }
        Box(Modifier.weight(1f)) {
            when (deel) {
                0 -> Logboek(db, evs)
                1 -> Inzicht(db, evs)
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    GroeiMetingen(db, evs)
                    WekenKaart(dagenOud(evs.find { it.type == T.BABY }, System.currentTimeMillis()), altijdOpen = true)
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

/** Tab Sprongen: deze sprong, het schema en het dagboek. */
@Composable
fun SprongenTab(db: Db, evs: List<Ev>, babyInstellen: () -> Unit) {
    var deel by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Segmenten(listOf("Deze sprong", "Schema", "Dagboek"), deel) { deel = it }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when (deel) {
                0 -> DezeSprong(db, evs, babyInstellen) { deel = 2 }
                1 -> SprongSchema(db, evs)
                else -> Dagboek(db, evs)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Tab Meer: alles wat geen eigen tab heeft, als lijst. */
@Composable
fun MeerScherm(open: (Pagina) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SchermKop("Meer")
        MEER.forEach { (kop, paginas) ->
            Text(kop, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            paginas.forEach { p ->
                ListItem(
                    headlineContent = { Text(p.titel) },
                    leadingContent = { Icoon(p.icoon, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    trailingContent = { Icoon(R.drawable.ic_chevron_right, tint = MaterialTheme.colorScheme.outline) },
                    modifier = Modifier.clickable { open(p) },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Eerste start: de gegevens die de rest van de app nodig heeft, één keer. */
@Composable
fun Welkom(db: Db, klaar: () -> Unit) {
    val ctx = LocalContext.current
    var naam by remember { mutableStateOf("") }
    var mijn by remember { mutableStateOf("") }
    var geboren by remember { mutableStateOf<Long?>(null) }
    var uitgerekend by remember { mutableStateOf<Long?>(null) }
    var kant by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Welkom bij Baby Knowledge", style = MaterialTheme.typography.headlineMedium)
        Text("Een paar gegevens over je baby. Alles blijft op deze telefoon.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(naam, { naam = it }, label = { Text("Naam van je baby") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        DatumRij("Geboortedatum", geboren) { kiesDatum(ctx, geboren ?: System.currentTimeMillis()) { geboren = it.dag().ms() } }
        DatumRij("Uitgerekende datum", uitgerekend, "Voor de sprongen") {
            kiesDatum(ctx, uitgerekend ?: geboren ?: System.currentTimeMillis()) { uitgerekend = it.dag().ms() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("meisje", "jongen").forEach { k -> FilterChip(kant == k, { kant = k }, { Text(k.replaceFirstChar { it.uppercase() }) }) }
        }
        HorizontalDivider()
        OutlinedTextField(mijn, { mijn = it }, label = { Text("Jouw naam") }, supportingText = { Text("Zo zie je in het logboek wie wat deed") },
            singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
        Button(onClick = {
            db.put(Ev(T.BABY, T.BABY, geboren ?: 0, eind = uitgerekend, tekst = naam.trim().ifBlank { null }, kant = kant))
            if (mijn.isNotBlank()) db.set("naam", mijn.trim())
            db.set("welkom", "1")
            klaar()
        }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Beginnen") }
        TextButton(onClick = { db.set("welkom", "1"); klaar() }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Later invullen") }
    }
}

@Composable
fun DatumRij(label: String, ms: Long?, uitleg: String? = null, kies: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(ms?.let { datum(it) } ?: uitleg ?: "Niet ingevuld") },
        trailingContent = { TextButton(onClick = kies) { Text(if (ms == null) "Kiezen" else "Wijzigen") } },
        modifier = Modifier.clickable(onClick = kies),
    )
}
