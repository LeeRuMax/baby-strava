package io.github.leerumax.babystrava

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Eén regel met een vinkje; tikken op de tekst vinkt ook af. */
@Composable
private fun VinkRij(tekst: String, aan: Boolean, bij: (Boolean) -> Unit) {
    // De hele regel is tikbaar (met één hand en een baby op schoot is het vakje alleen te klein).
    Row(
        Modifier.fillMaxWidth().toggleable(value = aan, role = Role.Checkbox, onValueChange = bij),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(aan, null)
        Text(tekst, Modifier.weight(1f).padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp))
    }
}

/** Eenmalige vraag zolang het niet is ingesteld: aanzetten per telefoon, want een partner hoeft dit niet te krijgen. */
@Composable
fun PillenVraagKaart(db: Db) {
    val ctx = LocalContext.current
    Kaart(MaterialTheme.colorScheme.secondaryContainer) {
        Kop("Pillen en tepelcrème onthouden?")
        Text("Elke dag je pillen afvinken en na elke borstvoeding tepelcrème, met een seintje dat blijft staan tot het af is. Alleen op deze telefoon; wat je precies wilt kun je later aanpassen bij Meer.")
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { db.set("pil.aan", "1"); Herinneringen.controleer(ctx) }) { Text("Aanzetten") }
            OutlinedButton(onClick = { db.set("pil.aan", "0"); Herinneringen.controleer(ctx) }) { Text("Niet voor mij") }
        }
    }
}

/** De kaart op Vandaag: pillen van vandaag en de tepelcrème-teller, direct af te vinken. */
@Composable
fun PillenKaart(db: Db, alle: List<Ev>, nu: Long, melder: Melder) {
    val evs = Pillen.mijn(db, alle)
    val welke = Pillen.welke(db)
    val creme = Pillen.cremeAan(db)
    if (welke.isEmpty() && !creme) return
    val klaar = Pillen.klaar(evs, nu, welke)
    val n = Pillen.cremeAantal(evs, nu)
    Kaart(if (klaar && (!creme || n >= CREME_DOEL)) null else MaterialTheme.colorScheme.secondaryContainer) {
        if (welke.isNotEmpty()) {
            Kop(if (klaar) "Pillen vandaag ✓" else "Pillen vandaag")
            welke.forEach { p -> VinkRij(p.naam, Pillen.genomen(evs, p.sleutel, nu)) { Pillen.zet(db, evs, p.sleutel, it, nu) } }
        }
        if (welke.isNotEmpty() && creme) HorizontalDivider(Modifier.padding(vertical = 8.dp))
        if (creme) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Tepelcrème", fontWeight = FontWeight.Bold)
                Klein("$n van $CREME_DOEL vandaag, na elke borstvoeding" + if (n >= CREME_DOEL) " ✓" else "")
            }
            Button(onClick = { Pillen.cremeGedaan(db); melder("Tepelcrème genoteerd", null) }) { Text("Gesmeerd ✓") }
        }
    }
}

/**
 * De pop-up bij het openen van de app zolang de pillen van vandaag niet af zijn. Geen slot: "Later" of buiten tikken sluit hem
 * gewoon, zodat je eerst kunt voeden. Bij het volgende openen komt hij terug.
 */
@Composable
fun PillenDialoog(db: Db, alle: List<Ev>, nu: Long, sluit: () -> Unit) {
    val evs = Pillen.mijn(db, alle)
    val welke = Pillen.welke(db)
    val klaar = Pillen.klaar(evs, nu, welke)
    AlertDialog(
        onDismissRequest = sluit,
        title = { Text(if (klaar) "Pillen vandaag ✓" else "Je pillen vandaag") },
        text = {
            Column {
                welke.forEach { p -> VinkRij(p.naam, Pillen.genomen(evs, p.sleutel, nu)) { Pillen.zet(db, evs, p.sleutel, it, nu) } }
                if (!klaar) Klein("Vink af wat je genomen hebt. Tik op Later om eerst te voeden; dit komt terug tot alles af is.")
            }
        },
        confirmButton = {
            if (klaar) Button(onClick = sluit) { Text("Klaar") }
            else Button(onClick = { Pillen.alleGenomen(db, evs, nu, welke); sluit() }) { Text("Alles genomen") }
        },
        dismissButton = { if (!klaar) TextButton(onClick = sluit) { Text("Later") } },
    )
}

/** Direct na een borstvoeding: tepelcrème gesmeerd? Straks laat het seintje staan. */
@Composable
fun CremeDialoog(db: Db, alle: List<Ev>, nu: Long, sluit: () -> Unit) {
    val evs = Pillen.mijn(db, alle)
    AlertDialog(
        onDismissRequest = sluit,
        title = { Text("Tepelcrème smeren?") },
        text = { Text("Vandaag ${Pillen.cremeAantal(evs, nu)} van $CREME_DOEL gesmeerd. Tik op Straks als je het later doet; het seintje blijft staan tot je het afvinkt.") },
        confirmButton = { Button(onClick = { Pillen.cremeGedaan(db); sluit() }) { Text("Gesmeerd ✓") } },
        dismissButton = { TextButton(onClick = sluit) { Text("Straks") } },
    )
}
