package io.github.leerumax.babystrava

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.mutableLongStateOf
import java.time.LocalTime

/** Een pil of supplement dat elke dag genomen moet worden. [sleutel] staat in het logboek (kant van een [T.PIL]-regel). */
class Pil(val sleutel: String, val naam: String)

val PILLEN = listOf(
    Pil("borst", "Borstvoedingspillen"),
    Pil("omega", "Omega-3 visolie"),
    Pil("zwanger", "Zwangerschapspillen"),
)

/** Zo vaak per dag tepelcrème smeren, elke keer na een borstvoeding. */
const val CREME_DOEL = 6

/**
 * Dagelijkse pillen en tepelcrème voor degene die borstvoeding geeft. Alles is per gebruiker: de schakelaars ("pil.aan",
 * "pil.<pil>", "creme.aan", "pil.tijd") staan alleen op deze telefoon, en wat afgevinkt is telt alleen voor de gebruiker die het
 * afvinkte ([mijn]). De regels gaan wel mee naar de partner (het logboek is gedeeld), maar een vinkje van je partner haalt jouw
 * seintje niet weg. Borstvoedingen zijn wél gedeeld: ook als je partner de voeding vastlegde komt het tepelcrème-seintje.
 *
 * - Pillen: elke dag alle drie afvinken. Na de ingestelde tijd (standaard 09:00) staat er een seintje dat niet wegveegt
 *   tot alles af is, en bij het openen van de app komt een pop-up die je wegtikt als je eerst wilt voeden.
 * - Tepelcrème: [CREME_DOEL] keer per dag. Na elke borstvoeding staat er een seintje tot het gesmeerd is (of 3 uur voorbij).
 */
object Pillen {
    const val KANAAL = "pillen"
    const val ID_PIL = 7001
    const val ID_CREME = 7002
    const val ACTIE_PILLEN = "pillen_af"
    const val ACTIE_CREME = "creme_af"

    /** Een seintje dat je weggeveegd hebt komt na zoveel minuten terug zolang het niet afgevinkt is. */
    const val HERHAAL = 30 * MIN

    /** Tepelcrème-seintje na een voeding blijft zo lang staan, daarna laten we het los. */
    const val CREME_GELDIG = 3 * UUR

    /** Verandert bij elk openen van de app; Vandaag toont daarop de pop-up. */
    val opstart = mutableLongStateOf(0L)

    /** Wanneer de pop-up voor het laatst getoond werd (per proces): niet bij elke tik opnieuw. */
    @Volatile var laatstGetoond = 0L
    const val POPUP_PAUZE = 20 * MIN

    fun aan(db: Db) = db.get("pil.aan") == "1"
    fun gevraagd(db: Db) = db.get("pil.aan") != null

    /** Welke pillen deze gebruiker neemt (standaard alle drie; per pil uit te zetten) en of tepelcrème erbij hoort. */
    fun welke(db: Db): List<Pil> = PILLEN.filter { db.get("pil.${it.sleutel}") != "0" }
    fun cremeAan(db: Db) = db.get("creme.aan") != "0"

    /**
     * Is dit regel van deze gebruiker? Op naam (Meer → Baby en jij); zonder naam op dit toestel. Zo ziet elke telefoon alleen de
     * eigen vinkjes, ook als twee mensen de app delen.
     */
    fun eigen(db: Db): (Ev) -> Boolean {
        val naam = db.mijnNaam
        return { e -> if (naam != null) e.wie == naam else e.wie == null && e.dev == db.dev }
    }

    /** Het logboek zoals deze gebruiker het voor pillen en tepelcrème ziet: alleen eigen vinkjes, de rest ongemoeid. */
    fun mijn(db: Db, evs: List<Ev>): List<Ev> {
        val van = eigen(db)
        return evs.filter { (it.type != T.PIL && it.type != T.CREME) || van(it) }
    }

    fun tijd(db: Db): LocalTime =
        runCatching { LocalTime.parse(db.get("pil.tijd") ?: "09:00") }.getOrDefault(LocalTime.of(9, 0))

    fun genomen(evs: List<Ev>, soort: String, nu: Long) =
        evs.any { it.type == T.PIL && !it.weg && it.kant == soort && it.start.dag() == nu.dag() }

    fun open(evs: List<Ev>, nu: Long, welke: List<Pil> = PILLEN): List<Pil> = welke.filter { !genomen(evs, it.sleutel, nu) }

    fun klaar(evs: List<Ev>, nu: Long, welke: List<Pil> = PILLEN) = open(evs, nu, welke).isEmpty()

    /** Een pil afvinken (nieuw) of weer uitvinken (de regel van vandaag gaat weg). */
    fun zet(db: Db, evs: List<Ev>, soort: String, aan: Boolean, nu: Long = System.currentTimeMillis()) {
        if (aan) {
            if (!genomen(evs, soort, nu)) db.put(Ev(nieuwId(), T.PIL, nu, kant = soort))
        } else {
            val vandaag = evs.filter { it.type == T.PIL && !it.weg && it.kant == soort && it.start.dag() == nu.dag() }
            if (vandaag.isNotEmpty()) db.put(*vandaag.map { it.copy(weg = true) }.toTypedArray())
        }
    }

    fun alleGenomen(db: Db, evs: List<Ev>, nu: Long = System.currentTimeMillis(), welke: List<Pil> = PILLEN) {
        val nieuw = open(evs, nu, welke).map { Ev(nieuwId(), T.PIL, nu, kant = it.sleutel) }
        if (nieuw.isNotEmpty()) db.put(*nieuw.toTypedArray())
    }

    fun cremeAantal(evs: List<Ev>, nu: Long) = evs.count { it.type == T.CREME && !it.weg && it.start.dag() == nu.dag() }

    fun cremeGedaan(db: Db, nu: Long = System.currentTimeMillis()) = db.put(Ev(nieuwId(), T.CREME, nu))

    /**
     * Het einde van de laatste borstvoeding waarna nog niet gesmeerd is, of null. Een voeding is klaar als er geen kant meer
     * loopt. Niet meer melden als het doel van vandaag gehaald is, als er na de voeding al gesmeerd is (of net ervoor), of als de
     * voeding langer dan [CREME_GELDIG] geleden klaar was.
     */
    fun cremeOpen(evs: List<Ev>, nu: Long, doel: Int = CREME_DOEL): Long? {
        if (cremeAantal(evs, nu) >= doel) return null
        val einde = sessies(evs, T.BORST).mapNotNull { s -> s.ev.eind ?: if (s.lopend.isEmpty()) s.einde else null }.maxOrNull() ?: return null
        if (einde > nu || nu - einde > CREME_GELDIG) return null
        if (evs.any { it.type == T.CREME && !it.weg && it.start >= einde - 5 * MIN }) return null
        return einde
    }

    /**
     * Zet de seintjes goed voor dit moment (plaatsen of weghalen) en geeft het moment waarop opnieuw gekeken moet worden.
     * Wordt aangeroepen door [Herinneringen.controleer], dus bij elke wijziging, bij het afgaan van de wekker en bij het openen.
     */
    fun controleer(ctx: Context, db: Db, evs: List<Ev>, nu: Long): Long? {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!aan(db)) {
            nm.cancel(ID_PIL); nm.cancel(ID_CREME)
            return null
        }
        nm.createNotificationChannel(NotificationChannel(KANAAL, "Pillen en tepelcrème", NotificationManager.IMPORTANCE_DEFAULT))
        var volgende: Long? = null
        fun dichtbij(t: Long) { volgende = listOfNotNull(volgende, t).min() }

        val mijn = mijn(db, evs)
        val begin = nu.dag().ms() + tijd(db).toSecondOfDay() * 1000L
        val open = open(mijn, nu, welke(db))
        if (open.isNotEmpty() && nu >= begin) {
            nm.notify(
                ID_PIL, vast(
                    ctx, ID_PIL, "Pillen nog niet afgevinkt", "Nog te nemen: ${open.joinToString(", ") { it.naam }}.",
                    ACTIE_PILLEN, "Alles genomen ✓",
                ),
            )
            dichtbij(nu + HERHAAL)
        } else {
            nm.cancel(ID_PIL)
            // Nog niet zo laat, of al klaar: kijk weer op het volgende begintijdstip.
            dichtbij(if (nu < begin && open.isNotEmpty()) begin else nu.dag().plusDays(1).ms() + tijd(db).toSecondOfDay() * 1000L)
        }

        val creme = if (cremeAan(db)) cremeOpen(mijn, nu) else null
        if (creme != null) {
            val aantal = cremeAantal(mijn, nu)
            nm.notify(
                ID_CREME, vast(
                    ctx, ID_CREME, "Tepelcrème smeren", "Na de voeding van ${klok(creme)}. Vandaag $aantal van $CREME_DOEL gesmeerd.",
                    ACTIE_CREME, "Gesmeerd ✓",
                ),
            )
            dichtbij(minOf(nu + HERHAAL, creme + CREME_GELDIG + MIN))
        } else {
            nm.cancel(ID_CREME)
        }
        return volgende
    }

    /** Een seintje dat blijft staan (ook na wegvegen komt het bij de volgende controle terug) met een knop om het af te vinken. */
    private fun vast(ctx: Context, id: Int, titel: String, tekst: String, actie: String, knop: String): Notification {
        val open = PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val af = PendingIntent.getBroadcast(
            ctx, id, Intent(ctx, Wekker::class.java).setAction(actie), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(ctx, KANAAL).setSmallIcon(R.drawable.ic_voor).setContentTitle(titel).setContentText(tekst)
            .setContentIntent(open).setOngoing(true).setAutoCancel(false).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_REMINDER)
            .addAction(Notification.Action.Builder(null, knop, af).build()).build()
    }
}
