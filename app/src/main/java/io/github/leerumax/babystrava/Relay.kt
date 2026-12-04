package io.github.leerumax.babystrava

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.net.URL
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/*
 * Delen buiten de wifi: de logregels gaan versleuteld via dezelfde ntfy-server als de babyfoon (eigen topic, afgeleid van de
 * partnercode). De server ziet alleen ruis en kan niets vervalsen. De wifi-route (Sync.kt) blijft bestaan en blijft de enige
 * voor foto's en geluidsvoorbeelden; wat de ene route bezorgt, slaat de andere vanzelf over (de laatste wijziging wint).
 *
 * Twee soorten bericht (JSON → gzip → AES-GCM → base64url, in stukken van hooguit 3500 tekens, zie Bericht.knip):
 *  - "rijen": {dev, na, max, rijen, meer?, naar?}: de regels van [dev] met volgnummer in (na, max]. Zonder "naar" is het een duw
 *    (iedereen leest mee en ntfy bewaart het 12 uur voor wie even weg was), met "naar" het antwoord op een vraag.
 *  - "vraag": {dev, na:{dev: n}}: "ik heb van elke telefoon alles tot n, stuur wat ik mis". Zo haalt een telefoon die lang weg was
 *    alles in, ook als ntfy het bericht niet meer heeft.
 * Elke telefoon onthoudt per partner tot waar hij álles heeft: het grootste van rwm.<dev> (deze route) en wm.<dev> (de wifi-route).
 * Een duw sluit daarop aan als zijn "na" niet groter is; anders is er een bericht gemist en vraagt hij het na.
 */

/** Alles wat de relay doet, zonder Android: testbaar met twee databases en een nagebootste server. Niet thread-safe: één draad tegelijk. */
class RelayKern(
    private val db: Db,
    private val sleutel: ByteArray,
    private val bus: Brievenbus,
    private val limiet: Int = 100,
    private val klok: () -> Long = System::currentTimeMillis,
    private val bijContact: (dev: String) -> Unit = {},
) {
    private val stukken = mutableMapOf<String, Array<String?>>()
    private var laatsteVraag = 0L

    private class Pakket(val stukken: List<String>, val max: Long, val meer: Boolean)

    private fun basis(dev: String): Long = maxOf(db.get("rwm.$dev")?.toLongOrNull() ?: 0L, db.get("wm.$dev")?.toLongOrNull() ?: 0L)

    private fun bekend(): Set<String> =
        (db.keys("rwm.").map { it.removePrefix("rwm.") } + db.keys("wm.").map { it.removePrefix("wm.") }).toSet()

    private fun maak(o: JSONObject): List<String> {
        o.put("dev", db.dev).put("naam", db.mijnNaam ?: "").put("ts", klok())
        return Bericht.knip(Base64.getUrlEncoder().withoutPadding().encodeToString(Kanaal.dicht(sleutel, o)))
    }

    /**
     * Het eerstvolgende bericht met regels na [na0], of null als er niets te sturen valt. Met [altijd] komt er ook dan een leeg
     * bericht, zodat de vrager weet tot waar hij is bijgewerkt en niet blijft vragen.
     */
    private fun pakket(na0: Long, naar: String?, altijd: Boolean): Pakket? {
        var na = na0
        while (true) {
            var n = limiet
            while (true) {
                val b = db.sindsBatch(na, n)
                if (b.rijen.isEmpty() && b.meer) { na = b.max; break } // alleen regels met een geluidsvoorbeeld: verder kijken
                if (b.rijen.isEmpty() && !altijd) return null
                val o = JSONObject().put("t", "rijen").put("na", na0).put("max", b.max).put("rijen", rijenJson(b.rijen)).put("meer", b.meer)
                naar?.let { o.put("naar", it) }
                val st = maak(o)
                // shortcut: één regel die alleen al te groot is gaat toch mee; zo groot wordt een regel nooit.
                if (st.sumOf { it.length } <= MAX_TEKENS || n == 1) return Pakket(st, b.max, b.meer)
                n = maxOf(1, n / 2)
            }
        }
    }

    /**
     * Eigen nieuwe regels naar de server. Gooit bij een fout (geen verbinding, 429): dan blijft staan waar we waren en
     * probeert de aanroeper het later opnieuw. De eerste keer begint het bij wat er een minuut geleden stond, niet bij de hele
     * geschiedenis: wat er al was, haalt de partner met een vraag.
     */
    fun duw() {
        var na = db.get("relay.max")?.toLongOrNull() ?: db.beginStand(klok() - 60_000).also { db.set("relay.max", it.toString()) }
        repeat(MAX_RONDES) {
            val p = pakket(na, null, altijd = false) ?: return
            p.stukken.forEach { bus.stuur(it, bewaar = true) }
            db.set("relay.max", p.max.toString())
            na = p.max
            if (!p.meer) return
        }
    }

    /** Vraagt de partners wat ik mis. Zonder [forceer] hooguit eens per 30 s, zodat een reeks berichten met een gat niet een storm geeft. */
    fun vraag(forceer: Boolean = false) {
        val nu = klok()
        if (!forceer && nu - laatsteVraag < 30_000) return
        laatsteVraag = nu
        val na = JSONObject().also { m -> bekend().forEach { m.put(it, basis(it)) } }
        maak(JSONObject().put("t", "vraag").put("na", na)).forEach { bus.stuur(it, bewaar = false) }
    }

    /** Eén ntfy-bericht (een stuk of een heel bericht). Alles wat niet van een partner komt of niet klopt, wordt genegeerd. */
    fun ontvang(deel: String) {
        val heel = Bericht.plak(deel, stukken) ?: return
        val o = runCatching { Kanaal.open(sleutel, Base64.getUrlDecoder().decode(heel.trim())) }.getOrNull() ?: return
        val dev = o.optString("dev")
        if (dev.isEmpty() || dev == db.dev) return
        noteer(dev, o)
        when (o.optString("t")) {
            "rijen" -> rijen(dev, o)
            "vraag" -> beantwoord(dev, o)
        }
    }

    private fun noteer(dev: String, o: JSONObject) {
        val naam = o.optString("naam")
        if (db.get("peer.$dev.naam") == null || (naam.isNotBlank() && db.get("peer.$dev.naam") != naam)) db.set("peer.$dev.naam", naam)
        // Een bewaard bericht van uren geleden is geen contact van nu: de tijd van de afzender, nooit later dan nu.
        val ts = minOf(o.optLong("ts", klok()), klok())
        if (ts > (db.get("peer.$dev.laatst")?.toLongOrNull() ?: 0L)) db.set("peer.$dev.laatst", ts.toString())
        bijContact(dev)
    }

    private fun rijen(dev: String, o: JSONObject) {
        val naar = o.optString("naar")
        if (naar.isNotEmpty() && naar != db.dev) return // het antwoord is voor een andere telefoon
        db.merge(rijenVan(o.getJSONArray("rijen")))
        val na = o.getLong("na")
        val max = o.getLong("max")
        val b = basis(dev)
        if (na > b) return vraag() // er is een bericht gemist
        if (max > b) db.set("rwm.$dev", max.toString())
        if (naar == db.dev && o.optBoolean("meer")) vraag(forceer = true)
    }

    private fun beantwoord(dev: String, o: JSONObject) {
        val na0 = o.optJSONObject("na")?.optLong(db.dev, 0L) ?: 0L
        pakket(na0, dev, altijd = true)?.stukken?.forEach { bus.stuur(it, bewaar = false) }
    }

    companion object {
        /** Bij meer tekens dan dit (alle stukken samen) gaat een bericht in kleinere porties; Bericht.plak neemt hooguit 20 stukken. */
        const val MAX_TEKENS = 60_000
        private const val MAX_RONDES = 50
    }
}

/** De ntfy-kant: een luisterlus in de achtergrond, doorsturen na een wijziging, opnieuw verbinden bij een ander netwerk. */
object Relay {
    /** Voor het scherm: "Verbonden met ntfy.sh", of waarom niet. Leeg als er geen partner gekoppeld is. */
    val status = MutableStateFlow("")

    private val werk = Executors.newSingleThreadScheduledExecutor { Thread(it, "huiltje-relay") }
    @Volatile private var ronde = 0
    @Volatile private var actief = false
    @Volatile private var kern: RelayKern? = null
    @Volatile private var ntfy: Ntfy? = null
    @Volatile private var laatsteActief = 0L
    @Volatile private var laatsteTijd = 0L
    private var opgeslagenTijd = 0L
    private var app: Context? = null
    private var netCb: ConnectivityManager.NetworkCallback? = null
    private val herhaalt = AtomicBoolean(false)

    private fun serverVan(db: Db): Server = Server.van(listOfNotNull(db.een(T.SERVER)))

    private fun host(url: String) = runCatching { URL(url).host }.getOrDefault(url)

    /** Begint te luisteren zodra er een partnercode is. Veilig om vaak aan te roepen. */
    @Synchronized
    fun start(ctx: Context) {
        val context = ctx.applicationContext
        val db = Db.get(context)
        if (actief || Delen.sleutel(db) == null) return
        actief = true
        app = context
        val mijn = ++ronde
        laatsteTijd = db.get("relay.tijd")?.toLongOrNull() ?: 0L
        opgeslagenTijd = laatsteTijd
        meldNetwerk(context)
        Thread({ lus(context, db, mijn) }, "huiltje-relay-lees").start()
    }

    @Synchronized
    fun stop() {
        actief = false
        ronde++
        ntfy?.verbreek()
        kern = null
        ntfy = null
        netCb?.let { cb -> app?.let { runCatching { it.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(cb) } } }
        netCb = null
        status.value = ""
    }

    /** Na een eigen wijziging (en bij het openen van de app): nieuwe regels naar de server. */
    fun duw(ctx: Context) {
        if (Delen.sleutel(Db.get(ctx)) == null) return
        start(ctx)
        werk.execute { duwNu() }
    }

    /** "Nu bijwerken": ook meteen vragen wat ik mis. */
    fun vraagNu() {
        werk.execute { runCatching { kern?.vraag(forceer = true) }.onFailure { status.value = "Vragen lukt niet: ${it.message}" } }
    }

    private fun duwNu() {
        val k = kern ?: return
        runCatching { k.duw() }.onFailure { status.value = "Versturen lukt niet: ${it.message}"; herhaal() }
    }

    private fun herhaal() {
        if (herhaalt.compareAndSet(false, true)) werk.schedule({ herhaalt.set(false); duwNu() }, 30, TimeUnit.SECONDS)
    }

    /** Een ander netwerk (wifi naar mobiel of terug): de oude verbinding is dood, meteen een nieuwe. */
    private fun meldNetwerk(ctx: Context) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        netCb?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { ntfy?.verbreek(); werk.execute { duwNu() } }
        }
        netCb = cb
        runCatching { cm.registerDefaultNetworkCallback(cb) }
    }

    /** Vanaf wanneer de server moet terugspelen: het laatst verwerkte bericht (met wat marge), en nooit verder terug dan de 12 uur die hij bewaart. */
    private fun sindsNu(db: Db): Long {
        val grens = System.currentTimeMillis() / 1000 - 12 * 3600
        return maxOf(maxOf(laatsteTijd, db.get("relay.tijd")?.toLongOrNull() ?: 0L) - 30, grens)
    }

    private fun bewaarTijd(db: Db, tijd: Long) {
        if (tijd > laatsteTijd) laatsteTijd = tijd
        if (laatsteTijd - opgeslagenTijd >= 20) { db.set("relay.tijd", laatsteTijd.toString()); opgeslagenTijd = laatsteTijd }
    }

    private fun lus(ctx: Context, db: Db, mijn: Int) {
        while (actief && ronde == mijn) {
            val sleutel = Delen.sleutel(db) ?: break
            val server = serverVan(db)
            val bus = Ntfy(server, Bericht.topic(sleutel, "log"))
            val k = RelayKern(db, sleutel, bus, bijContact = { DelenService.melding(ctx) })
            kern = k
            ntfy = bus
            status.value = "Verbinden met ${host(server.ntfy)}…"
            bus.luisterMet(
                stop = { !actief || ronde != mijn || serverVan(db) != server || !sleutel.contentEquals(Delen.sleutel(db)) },
                sinds = { sindsNu(db) },
                verbonden = {
                    status.value = "Verbonden met ${host(server.ntfy)}"
                    val lang = System.currentTimeMillis() - laatsteActief > 10 * 60_000
                    werk.execute {
                        runCatching { k.duw() }.onFailure { herhaal() }
                        if (lang) runCatching { k.vraag(forceer = true) }
                    }
                },
                levend = { laatsteActief = System.currentTimeMillis() },
                fout = { status.value = "Geen verbinding met ${host(server.ntfy)}: ${it.message}" },
            ) { tekst, tijd ->
                werk.execute {
                    runCatching { k.ontvang(tekst) }
                    bewaarTijd(db, tijd)
                }
            }
        }
    }
}
