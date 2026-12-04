# Baby Knowledge

Local-first, open-source Android app for tracking the first months with a newborn. Includes a baby logbook, sleep schedules, developmental leaps, on-device Dunstan pre-cry sound hints (YAMNet + linear model), end-to-end encrypted partner sync over Wi-Fi and ntfy, and a built-in WebRTC baby monitor.

No accounts, no vendor cloud, no ads, no analytics. Everything stays on your phone.

> **Geen medisch hulpmiddel / Not a medical device.**
> De geluidsherkenning en slaapschema's zijn hulpmiddelen, geen medische diagnose of medisch advies. De "Dunstan Baby Language" is wetenschappelijk niet bewezen. Twijfel je over je baby, bel de huisarts of het consultatiebureau. Bij direct gevaar: bel 112.

*Language note: the app UI is currently in Dutch (Nederlands). Documentation below is mostly in Dutch with English headings where helpful.*

## Screenshots

| Vandaag | Slaapschema | Sprongen | Groei & Logboek |
|---|---|---|---|
| ![Vandaag](docs/screenshots/01-vandaag.png) | ![Slaap](docs/screenshots/02-slaap.png) | ![Sprongen](docs/screenshots/03-sprongen.png) | ![Groei](docs/screenshots/04-groei.png) |

## Wat Baby Knowledge kan

- **Vandaag (logboek & timers)**:
  - **Borstvoeding** met aparte timer per kant (links/rechts) en "volgende keer beginnen met".
  - **Kolven** met aparte timers per kant (beide tegelijk mogelijk, ook naast borstvoeding) en opbrengst in ml.
  - **Fles, luiers (nat/poep), slaap/wakker, vitamine D/K** met één tik; alles is achteraf aan te passen.
  - **Voorraad moedermelk** met bewaartermijnen (Voedingscentrum) en meldingen voordat iets op moet.
  - **Dagelijkse herinneringen** voor vitamines, persoonlijke pillen/crème (per gebruiker apart bijgehouden) en afspraken (consultatiebureau, vaccinaties, huisarts).
  - **Widget** voor het beginscherm en automatische **nachtstand** (zwart en amber tussen 21:00 en 07:00).
- **Luisteren (on-device herkenning)**:
  - Luistert lokaal op de telefoon naar het geluidje vlak voor het huilen (Neh = honger, Owh = moe, Heh = ongemak, Eairh = krampjes, Eh = boertje).
  - Combineert het lokale model met de klok (tijd sinds laatste voeding en wakkertijd) en leert bij van wat je zelf bevestigt.
  - Opnames blijven op je telefoon en kun je later terugluisteren in het logboek.
- **Slaap**:
  - Keuze uit drie slaapschema's (Vroeg bed, Vaste klok, Wakkertijd), samengevat uit vijf babyslaapboeken (Mindell, Callahan, Weissbluth, AAP, Oster) en berekend vanaf de uitgerekende datum.
  - Rekent live uit wanneer het volgende dutje, bedtijd en droomvoeding komen op basis van je eigen logboek, inclusief seintjes en optionele voedingsklok.
- **Babyfoon (WebRTC)**:
  - Gebruik een gekoppelde telefoon als camera en kijk en luister mee op een of meer andere telefoons, met terugpraatknop (push-to-talk) en alleen-geluid-stand.
  - Op de camera draait dezelfde lokale geluidsherkenning mee; kijkers krijgen een melding bij geluid of een herkend huiltje, ook met het scherm uit.
  - Camerabediening op afstand: zoom, zaklamp, nachthelderheid, voor-/achtercamera, resolutie en dempen.
- **Sprongen & dagboek**:
  - Overzicht van de tien sprongen met aanpasbare begin- en einddatums per baby, uitleg, signalen, vaardigheden en spelletjes om af te vinken.
  - Fotodagboek per sprong en een profielfoto van je baby.
- **Logboek & inzicht**:
  - Tijdlijn, weekoverzicht, patronen (zoals huiltjes per uur) en groeicurve voor gewicht en lengte met WHO-percentiellijnen.
- **Delen met je partner**:
  - Koppelen met een 12-tekens partnercode, zonder account.
  - Thuis praten beide telefoons rechtstreeks met elkaar op de wifi (inclusief foto's). Buiten wifi loopt het logboek versleuteld via een ntfy-server.
- **Lokale backup**:
  - Exporteer het volledige logboek, opnames en foto's naar een zip-bestand. Terugzetten voegt gegevens samen zonder iets te overschrijven. Partnercode en serverwachtwoorden zitten bewust niet in de backup.

## Installeren

- **GitHub Releases**: download `baby-knowledge-v1.0.1.apk` bij [Releases](https://github.com/LeeRuMax/baby-strava/releases) en open het bestand op je telefoon (Android 8+, arm64).
- **Obtainium** (automatische updates): voeg `https://github.com/LeeRuMax/baby-strava` toe in [Obtainium](https://github.com/ImranR98/Obtainium).

> **Updaten vanaf een eerdere versie**: het interne app-ID (`io.github.leerumax.babystrava`) en de release-handtekening zijn ongewijzigd gebleven, dus bestaande installaties updaten rechtstreeks met behoud van alle gegevens.

## Privacy

Zie [PRIVACY.md](PRIVACY.md) voor het volledige privacybeleid. In het kort:

- Geen accounts, geen reclame, geen analytics of crash-trackers.
- Alle gegevens (SQLite-database, geluidsopnames en verkleinde foto's) staan lokaal op je telefoon. Android cloud-backup staat uit (`android:allowBackup="false"`).
- **Partner-sync op wifi (`Sync.kt`)**: telefoons verbinden rechtstreeks over het lokale netwerk (alleen privé-IP-adressen) met AES-256-GCM versleuteling afgeleid van jullie partnercode (PBKDF2, 150.000 rondes).
- **Sync buiten wifi en babyfoon (`Relay.kt`, `Babyfoon.kt`)**: gebruikt een [ntfy](https://ntfy.sh)-server voor signalering en versleutelde logberichten. Elk bericht is end-to-end versleuteld met AES-256-GCM; de ntfy-server ziet alleen onleesbare blokken. Beeld en geluid lopen via WebRTC (DTLS-SRTP), rechtstreeks op wifi of via een zelf in te vullen TURN-server buiten de deur.
- Standaard staat `https://ntfy.sh` ingesteld; je kunt in **Meer → Babyfoon-server** je eigen ntfy- en TURN-server invullen (die instelling synchroniseert automatisch naar je gekoppelde partner en gaat niet mee in onversleutelde backups).

## Eigen ntfy- en TURN-server gebruiken

Voor de babyfoon buiten je eigen wifi (4G/5G of een ander netwerk) heb je meestal een TURN-server nodig (bijvoorbeeld `coturn` met `lt-cred-mech`). Zonder TURN werkt de babyfoon doorgaans alleen op hetzelfde wifi-netwerk.

1. Open **Meer → Babyfoon-server**.
2. Vul je ntfy-URL (optioneel met access token) en je TURN-adres (`turn:turn.voorbeeld.nl:3478`), gebruiker en wachtwoord in.
3. Tik op **Opslaan** en **Test** om ntfy en TURN direct te controleren.

## Hoe de geluidsherkenning werkt

1. Opname op 16 kHz mono (tot 8 seconden).
2. **YAMNet** (Google, AudioSet, on-device TFLite) controleert per venster van 0,975 s of er een baby huilt (*Crying*, *Baby cry*, *Whimper*) en berekent een embedding van 1024 getallen.
3. De gemiddelde embedding gaat door een compact lineair model (`dunstan_head.json`) voor de kansen op de vijf geluiden.
4. De klok (tijd sinds voeding en wakkertijd) en eigen bevestigde opnames (nearest-neighbor) wegen mee. Vanaf 15 bevestigde voorbeelden weegt je eigen baby even zwaar als het basismodel.

### Modelmeting (`training/results.json`)

Het meegeleverde model is getraind op de 1214 verzamelde clips van InfantCry-DBL v2 (CC BY 4.0). De 337 clips uit Dunstans eigen video's zijn niet gebruikt voor training en dienen alleen als testset. Gebalanceerde nauwkeurigheid (kansniveau = 20%):

| Test | Score |
|---|---|
| Getraind op verzamelde clips, getest op Dunstan-clips (andere bron en baby's) | **75%** |
| 5-voudige kruisvalidatie binnen de verzamelde clips | 62% |
| Andersom: getraind op Dunstan-clips, getest op verzamelde clips | 58% |

Reken op een hint die er regelmatig naast zit; eigen bevestigingen maken het model persoonlijker.

### Model opnieuw trainen

Op Linux met Docker. Download [InfantCry-DBL v2](https://data.mendeley.com/datasets/x493z8nmwc/2) en het YAMNet SavedModel (`https://tfhub.dev/google/yamnet/1?tf-hub-format=compressed`, uitpakken in `<models>/yamnet`):

```sh
cd training
export DATA=/pad/naar/InfantCry-DBL
export MODELS=/pad/naar/models
./run.sh convert && ./run.sh features && ./run.sh train
```

Kopieer daarna `out/yamnet_emb.tflite` en `out/dunstan_head.json` naar `app/src/main/assets/`, en `out/golden.json` naar `app/src/test/resources/`.

## Zelf bouwen en testen

Benodigd: JDK 17 en de Android SDK (platform 36), of Android Studio.

```sh
git clone https://github.com/LeeRuMax/baby-strava.git
cd baby-strava
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Voor een eigen gesigneerde release-APK of Play Store AAB:

```sh
./gradlew assembleRelease \
  -PhuiltjeKeystore=/pad/naar/release.keystore \
  -PhuiltjeWachtwoordBestand=/pad/naar/wachtwoord

./gradlew bundleRelease \
  -PhuiltjeKeystore=/pad/naar/release.keystore \
  -PhuiltjeWachtwoordBestand=/pad/naar/wachtwoord
```

De JVM-tests draaien met Robolectric (inclusief echte SQLite, partner-sync over sockets, backup-import/export en `SchermTest`, die schermen rendert naar `app/build/schermen/*.png`).

## Bouwstijl & meedoen

Deze app is oorspronkelijk gebouwd voor eigen gezinsgebruik en doorontwikkeld met AI-coding-tools (vibecoded), met een uitgebreide geautomatiseerde testset. Bugs, ideeën en pull requests zijn welkom:

- Meld bugs of ideeën via [Issues](https://github.com/LeeRuMax/baby-strava/issues). **Deel nooit opnames, foto's of gegevens van kinderen in issues of PR's.**
- Beveiligingsproblemen meld je privé via [SECURITY.md](SECURITY.md).
- Lees [CONTRIBUTING.md](CONTRIBUTING.md) als je wilt meebouwen (zoals vertalingen naar Engels of andere talen).

## Licentie en bronnen

- App-code: [MIT License](LICENSE).
- Modellen, datasets en bibliotheken van derden: zie [NOTICE.md](NOTICE.md) (YAMNet Apache 2.0, InfantCry-DBL v2 CC BY 4.0, WHO Child Growth Standards, WebRTC BSD).
- "Dunstan Baby Language" is een merk van Dunstan Baby Pty Ltd; Baby Knowledge staat daar los van.
- Praktische richtlijnen in de app verwijzen naar Voedingscentrum, RIVM en JGZ. Vraag bij twijfel altijd het consultatiebureau of de huisarts.
