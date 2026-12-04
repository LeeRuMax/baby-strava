package io.github.leerumax.babystrava

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Eén wekker voor alles: bij afgaan kijkt [controleer] wat er nu te melden is en zet de wekker op het volgende moment.
 * Of iets al gemeld is staat als "gemeld.<sleutel>" in de instellingen, dus een herstart meldt niets dubbel.
 */
object Slaapseintjes {
    const val KANAAL = "slaap"
    const val ACTIE_SLAAPT = "slaaptik"
    const val ACTIE_WAKKER = "wakkertik"

    /**
     * Seintjes uit het slaapschema, de hele dag: 's ochtends de opstaantijd, voor elk slaapje (op wakkertijd of op de vaste klok),
     * wekken na 2 u, de bedtijdroutine, naar bed en de droomvoeding. Bij schema 2 komt daar elke voeding op de klok bij (en vervalt
     * de losse droomvoeding: die is dan de late voeding); schema 1 en 3 melden geen voedingen. Verouderde seintjes (>30 min geleden) komen er niet in:
     * die zijn dan al voorbij. Wat nog moet komen wordt bij elke wijziging opnieuw uitgerekend, dus het schuift mee met wat
     * jullie loggen. Alleen als de leeftijd bekend is.
     */
    fun momenten(db: Db, evs: List<Ev>, nu: Long): List<Herinneringen.Moment> {
        val dagen = sprongDag(evs.find { it.type == T.BABY }, nu) ?: return emptyList()
        return momentenVan(evs, nu, slaapInst(db), groepVoor(dagen), dagen)
    }

    fun momentenVan(alle: List<Ev>, nu: Long, inst: SlaapInst, g: SlaapGroep, dagen: Long? = null): List<Herinneringen.Moment> {
        if (g.berekenen == 0) return emptyList()
        val evs = zonderVoeding(alle, inst)
        val plan = slaapPlan(evs, nu, inst, g, dagen)
        val voed = plan.voed
        val datum = dagGrens(nu).dag()
        val vandaag = nu.dag()
        val out = mutableListOf<Herinneringen.Moment>()
        fun m(sleutel: String, tijd: Long, titel: String, tekst: String, actie: Pair<String, String>? = null) {
            if (tijd >= nu - 30 * MIN) out += Herinneringen.Moment(sleutel, tijd, titel, tekst, kanaal = KANAAL, actie = actie)
        }
        val slaapt = knop(ACTIE_SLAAPT, "Slaapt nu ✓")
        val wakker = knop(ACTIE_WAKKER, "Wakker ✓")

        // Ochtend.
        val op = klokMs(vandaag, inst.op)
        val slots = klokSlots(inst, g, vandaag)
        val eerste = slots?.firstOrNull() ?: (op + g.eerste * MIN)
        m("op.$vandaag", op, "Goedemorgen: opstaantijd",
            "Voed hem en geef een verse luier. Eerste slaapje rond ${klok(eerste)}. Tik Wakker als hij wakker is, dan telt de wakkertijd vanaf dan.", wakker)

        // Overdag: het volgende slaapje (wakkertijd) of de vaste tijden (klok).
        val v = plan.volgende
        val stand = plan.stand
        when {
            slots != null && !plan.nacht -> {
                val gedaan = plan.dag.count { it.soort == "dut" && it.gedaan }
                slots.drop(gedaan).forEachIndexed { i, s ->
                    m("slot.$datum.${gedaan + i}", s - 15 * MIN, "Bijna slaapje (vaste tijd ${klok(s)})", "Slaapje ${gedaan + i + 1} om ${klok(s)}. Leg hem neer als hij slaperig is.", slaapt)
                }
            }
            v != null && (v.soort == "dut" || v.soort == "bed") && !plan.nacht -> {
                val sleutel = if (stand is Slaap.Wakker) "wakker.${stand.slaapId}" else "wakker.op.$datum"
                m(sleutel, v.vanaf, if (v.soort == "bed") "Bijna bedtijd" else "Bijna slaaptijd",
                    if (v.soort == "bed") "Bedtijdroutine: voeden, luier, pyjama, slaapliedje. Neerleggen om ${klok(v.tijd)}."
                    else "Leg hem neer vóór ${klok(v.uiterlijk)}. Let op slaapsignaaltjes: geeuwen, wegkijken, in de oogjes wrijven.", slaapt)
            }
        }
        if (v != null && v.soort == "wek" && stand is Slaap.Slaapt) {
            m("wek.${stand.sinds}", v.vanaf, "Dutje bijna 2 u", "Wek hem om ${klok(v.uiterlijk)} om op schema te blijven.", wakker)
        }

        // Avond en nacht.
        val bed = plan.dag.firstOrNull { it.soort == "bed" && !it.gedaan }?.tijd ?: klokMs(datum, inst.bed)
        if (!plan.nacht) {
            m("routine.$datum", bed - ROUTINE * MIN, "Bedtijdroutine begint",
                (if (g.bedvoeding || voed != null) "Eerst voeden, dan luier, pyjama, slaapliedje." else "Luier, pyjama, slaapliedje.") + " Neerleggen om ${klok(bed)}.")
            m("bed.$datum", bed, "Tijd om hem neer te leggen", "Slaperig-wakker neerleggen. Tik Slaapt als hij ligt.", slaapt)
        }
        // De ochtendvoeding is het Goedemorgen-seintje en de bedtijdvoeding het begin van de routine: die krijgen geen eigen seintje.
        voed?.filter { !it.gedaan && !it.eerste && !it.bed }?.forEach { f ->
            val jong = (dagen ?: 0) < 84
            val (titel, tekst) = when {
                f.laat && f.afbouw -> "Late voeding" to "Afbouwen: eerst de helft, na een week een kwart. Wek hem alleen als hij zelf niet wakker wordt."
                f.laat -> "Late voeding" to "Wek hem en geef een volle voeding (${if (droomVia(alle, nu, inst) == "borst") "de borst" else "de fles"}). Daarna slaapt hij ±3–4 u door."
                else -> "Tijd om te voeden" to "Op de klok, uiterlijk nu. Honger gaat voor de klok: voed eerder als hij dat vraagt." +
                    if (jong) " Slaapt hij? Wek hem." else " Slaapt hij nog? Voed zodra hij wakker is."
            }
            m("voed.$datum.${klok(f.tijd).replace(":", "")}", f.tijd, "$titel ${voedKlok24(f.tijd)}", tekst)
        }
        if (heeftDroom(g, inst) && voed == null) {
            val droom = klokMs(datum, 22 * 60 + 30)
            val gedaan = evs.any { !it.weg && (it.type == T.BORST || it.type == T.FLES) && it.start in klokMs(datum, 21 * 60 + 30)..nu }
            if (!gedaan) m("droom.$datum", droom, "Droomvoeding", "Wek hem en geef ${if (droomVia(alle, nu, inst) == "borst") "de borst" else "de fles"} tussen 22:30 en 23:30; daarna slaapt hij ±3–4 u door.")
        }
        return out
    }

    private fun knop(actie: String, label: String) = actie to label
}

object Herinneringen {
    private const val KANAAL = "herinneringen"

    class Moment(
        val sleutel: String, val tijd: Long, val titel: String, val tekst: String, val vitamine: String? = null,
        val kanaal: String = KANAAL, val actie: Pair<String, String>? = null,
    )

    /** Alles wat ooit gemeld moet worden, met het moment. Wat al niet meer hoeft (gegeven, al op) valt hier af. */
    fun momenten(db: Db, evs: List<Ev>, nu: Long): List<Moment> {
        val out = mutableListOf<Moment>()
        val dagen = dagenOud(evs.find { it.type == T.BABY }, nu)
        val vandaag = nu.dag()
        val tijd = runCatching { LocalTime.parse(db.get("vit.tijd") ?: "09:00") }.getOrDefault(LocalTime.of(9, 0))
        for (soort in listOf("D", "K")) {
            if (db.get("vit.$soort") != "1" || (soort == "K" && !vitamineKNodig(dagen))) continue
            val gegeven = evs.any { it.type == T.VITAMINE && it.kant == soort && it.start.dag() == vandaag }
            if (!gegeven) out += Moment(
                "vit$soort.$vandaag", vandaag.ms() + tijd.toSecondOfDay() * 1000L,
                "Vitamine $soort", "Vandaag nog niet gegeven.", vitamine = soort,
            )
        }
        if (db.get("wakker.uit") != "1") out += Slaapseintjes.momenten(db, evs, nu)
        val baby = evs.find { it.type == T.BABY }
        sprongRef(baby)?.takeIf { db.get("sprong.uit") != "1" }?.let { ref ->
            sprongenVan(baby, evs).forEach { s ->
                out += Moment("sprong.${s.nr}", sprongMs(ref, s.van - 2) + 10 * UUR, "Sprong ${s.nr} komt eraan",
                    "${s.titel}: de komende weken kan ${baby?.tekst?.takeIf { it.isNotBlank() } ?: "je baby"} onrustiger zijn.")
            }
        }
        if (db.get("kolf.aan") == "1") out += kolfMomenten(evs, nu, listOf(kolfTijd(db, 1), kolfTijd(db, 2)), kolfWacht(db).toLong())
        evs.filter { it.type == T.AFSPRAAK && it.start > nu }.forEach { a ->
            val avond = a.start.dag().minusDays(1).ms() + 19 * UUR
            val wat = a.tekst ?: "Afspraak"
            out += Moment("afs.${a.id}.avond", avond, "Morgen: $wat", "Om ${tijdTekst(a.start)}.")
            out += Moment("afs.${a.id}.uur", a.start - UUR, "Over een uur: $wat", "Om ${tijdTekst(a.start)}.")
        }
        evs.filter { it.type == T.VOORRAAD && it.eind == null }.forEach { v ->
            out += Moment("vr.${v.id}.${v.kant}", opTot(v) - 12 * UUR, "${v.ml ?: "?"} ml moet op", "Uit de ${v.kant}: uiterlijk ${tijdTekst(opTot(v))}.")
        }
        return out.filter { db.get("gemeld.${it.sleutel}") == null }
    }

    fun controleer(ctx: Context) {
        val db = Db.get(ctx)
        val nu = System.currentTimeMillis()
        val evs = db.alle()
        val ms = momenten(db, evs, nu)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(KANAAL, "Herinneringen", NotificationManager.IMPORTANCE_DEFAULT))
        // Het slaapschema mag opvallen: geluid, trillen en bovenin beeld.
        nm.createNotificationChannel(NotificationChannel(Slaapseintjes.KANAAL, "Slaapschema", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
        ms.filter { it.tijd <= nu }.forEach { m ->
            // Ouder dan een dag (telefoon lang uit): niet meer melden.
            if (nu - m.tijd < DAG) {
                val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                val b = Notification.Builder(ctx, m.kanaal).setSmallIcon(R.drawable.ic_voor).setContentTitle(m.titel)
                    .setContentText(m.tekst).setStyle(Notification.BigTextStyle().bigText(m.tekst)).setCategory(Notification.CATEGORY_REMINDER)
                    .setContentIntent(open).setAutoCancel(true)
                m.vitamine?.let { v ->
                    val gegeven = PendingIntent.getBroadcast(
                        ctx, v.hashCode(), Intent(ctx, Wekker::class.java).setAction("gegeven").putExtra("v", v).putExtra("id", m.sleutel.hashCode()),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    b.addAction(Notification.Action.Builder(null, "Gegeven ✓", gegeven).build())
                }
                m.actie?.let { (a, label) ->
                    val tik = PendingIntent.getBroadcast(
                        ctx, a.hashCode(), Intent(ctx, Wekker::class.java).setAction(a).putExtra("id", m.sleutel.hashCode()),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    b.addAction(Notification.Action.Builder(null, label, tik).build())
                }
                runCatching { nm.notify(m.sleutel.hashCode(), b.build()) }
            }
            db.set("gemeld.${m.sleutel}", "1")
        }
        // Pillen en tepelcrème: seintjes die blijven staan tot ze afgevinkt zijn; geeft het moment om opnieuw te kijken.
        val pillen = Pillen.controleer(ctx, db, evs, nu)
        plan(ctx, listOfNotNull(ms.filter { it.tijd > nu }.minOfOrNull { it.tijd }, pillen).minOrNull())
    }

    private fun plan(ctx: Context, tijd: Long?) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, Wekker::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // Morgen opnieuw kijken, ook als er nu niets gepland staat (vitamine van morgen).
        val volgende = tijd ?: (System.currentTimeMillis().dag().plusDays(1).ms() + 5 * MIN)
        // Op de minuut als de telefoon dat toestaat (Android 12+: schakelaar bij Meer → Herinneringen), anders binnen een paar minuten.
        val exact = android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, volgende, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, volgende, pi)
    }

    /** Standaardtijden van de voedingen waarna gekolfd wordt (instelling "kolf.t1" en "kolf.t2"). */
    private val KOLF_TIJDEN = listOf("09:00", "12:00")

    fun kolfTijd(db: Db, n: Int): LocalTime =
        runCatching { LocalTime.parse(db.get("kolf.t$n") ?: KOLF_TIJDEN[n - 1]) }.getOrDefault(LocalTime.parse(KOLF_TIJDEN[n - 1]))

    /** Minuten tussen het einde van de voeding en het seintje (instelling "kolf.min", standaard 10). */
    fun kolfWacht(db: Db): Int = db.get("kolf.min")?.toIntOrNull() ?: 10

    /**
     * Seintje "tijd om te kolven" na een voeding (borst of fles) die rond een van de [tijden] begon ([ruimte] minuten ervoor of erna),
     * [wacht] minuten nadat de voeding klaar was. Geen seintje als er sindsdien al gekolfd is, als de voeding nog loopt, of als het
     * seintje meer dan 2 uur te laat zou komen. Het maakt niet uit wie de voeding vastlegde: de logboeken van de partners zijn gedeeld.
     */
    fun kolfMomenten(evs: List<Ev>, nu: Long, tijden: List<LocalTime>, wacht: Long, ruimte: Long = 90): List<Moment> {
        val voedingen = sessies(evs, T.BORST).mapNotNull { s ->
            val einde = s.ev.eind ?: if (s.lopend.isEmpty()) s.einde else null // een kant die nog loopt = nog bezig
            einde?.let { Triple(s.ev.id, s.ev.start, it) }
        } + evs.filter { it.type == T.FLES && !it.weg }.map { Triple(it.id, it.start, it.eind ?: it.start) }
        fun rond(ms: Long, t: LocalTime): Boolean {
            val v = Duration.between(t, Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime()).abs().toMinutes()
            return minOf(v, 24 * 60 - v) <= ruimte
        }
        return voedingen
            .filter { (_, start, einde) -> einde + wacht * MIN > nu - 2 * UUR && tijden.any { rond(start, it) } }
            .filter { (_, start, _) -> evs.none { it.type == T.KOLF && !it.weg && it.start >= start - 30 * MIN } }
            .map { (id, start, einde) ->
                Moment("kolf.$id", einde + wacht * MIN, "Tijd om te kolven", "Na de voeding van ${klok(start)}. Al gekolfd? Dan hoef je niets te doen.")
            }
    }

    fun tijdTekst(ms: Long): String = java.text.SimpleDateFormat("EEE d MMM HH:mm", java.util.Locale("nl", "NL")).format(java.util.Date(ms))
}

class Wekker : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val db = Db.get(ctx)
        when (intent.action) {
            Pillen.ACTIE_PILLEN -> Pillen.alleGenomen(db, Pillen.mijn(db, db.alle()), welke = Pillen.welke(db))
            Pillen.ACTIE_CREME -> Pillen.cremeGedaan(db)
        }
        if (intent.action == Slaapseintjes.ACTIE_SLAAPT || intent.action == Slaapseintjes.ACTIE_WAKKER) {
            // Alleen als de stand nog klopt: een tik op een oud seintje mag geen slaapje omdraaien.
            val evs = db.alle()
            val slaapt = slaapStatus(evs) is Slaap.Slaapt
            if (slaapt == (intent.action == Slaapseintjes.ACTIE_WAKKER)) db.put(slaapTik(evs, System.currentTimeMillis()))
            ctx.getSystemService(NotificationManager::class.java).cancel(intent.getIntExtra("id", 0))
        }
        if (intent.action == "gegeven") {
            val v = intent.getStringExtra("v") ?: return
            Db.get(ctx).put(Ev(nieuwId(), T.VITAMINE, System.currentTimeMillis(), kant = v))
            ctx.getSystemService(NotificationManager::class.java).cancel(intent.getIntExtra("id", 0))
        }
        Herinneringen.controleer(ctx)
    }
}

class NaOpstarten : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Herinneringen.controleer(ctx)
        DelenService.start(ctx)
    }
}
