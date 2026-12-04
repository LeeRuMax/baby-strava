# Privacy Policy — Baby Knowledge

*Last updated: December 4, 2026*

Baby Knowledge (`io.github.leerumax.babystrava`) is a local-first, open-source Android app. The developer does not collect, receive, sell, or share any personal data.

## 1. Data stored on your device

All information you enter or record in Baby Knowledge stays locally on your phone:

- Baby profile details (name, birth date, due date, gender, optional profile photo)
- Logbook entries (feedings, pumping, bottles, diapers, sleep, vitamins, growth measurements, appointments, notes, and milestone checklists)
- Pre-cry audio recordings (`WAV`) and resized diary photos (`JPG`), stored in app-private storage
- Optional partner pairing code and custom ntfy/TURN server settings

Android cloud auto-backup is disabled (`android:allowBackup="false"`). Uninstalling the app removes its local database and files.

## 2. Optional partner sync and baby monitor

Baby Knowledge does not require an account and does not connect to any developer-operated server.

- **Home Wi-Fi sync**: when you pair with a partner using a 12-character pairing code, both phones sync directly over your local Wi-Fi network (private IP addresses only). All traffic is encrypted with AES-256-GCM using a key derived from your pairing code (PBKDF2, 150,000 iterations).
- **Off-Wi-Fi log sync and baby monitor**: when enabled, signaling and incremental log updates are sent through the configured [ntfy](https://ntfy.sh) server (default `https://ntfy.sh`, or your own self-hosted ntfy server configured in Settings). Every payload is end-to-end encrypted with AES-256-GCM before leaving your phone, so the relay server cannot read or forge messages.
- **Baby monitor audio and video**: streamed via WebRTC (DTLS-SRTP), directly on your local network or through a TURN relay server that you configure yourself. DTLS fingerprints are exchanged inside the encrypted signaling channel.

## 3. Permissions used

- **Microphone (`RECORD_AUDIO`)**: used only when you tap Listen for local on-device sound hints or when you actively run the baby monitor camera or push-to-talk. Audio is processed locally with TensorFlow Lite (YAMNet); recordings are never sent to external servers or third-party AI services.
- **Camera (`CAMERA`)**: used only when you actively run the baby monitor in camera mode.
- **Notifications (`POST_NOTIFICATIONS`) & Exact alarms (`SCHEDULE_EXACT_ALARM`)**: used for feeding, sleep schedule, vitamin, appointment, and baby monitor alerts, as well as the foreground service notifications required by Android while syncing or streaming.
- **Network / Wi-Fi (`INTERNET`, `ACCESS_WIFI_STATE`, `ACCESS_NETWORK_STATE`, `CHANGE_WIFI_MULTICAST_STATE`)**: used exclusively for local peer-to-peer partner discovery/sync, configured ntfy signaling/sync, and WebRTC baby monitor connections.
- **Wake lock & Battery optimization (`WAKE_LOCK`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)**: optional, requested only if you want reliable background baby monitor alerts and scheduled reminders on phones with aggressive background restrictions.

## 4. Third-party services and telemetry

- **No analytics, no ads, no crash-reporting SDKs, no tracking.**
- If you tap an optional YouTube video link on a developmental leap page or choose to open another installed app, Android opens that external app directly.
- Local backup ZIP files exported by you are unencrypted so you can inspect or restore them yourself; store them safely.

## 5. Medical disclaimer

Baby Knowledge is a personal logbook and informational tool. It is **not a medical device** and does not provide medical advice, diagnosis, or treatment. Always consult a doctor or child health clinic (consultatiebureau) with health questions, and call emergency services (112) in urgent situations.

## 6. Contact

Source code and issue tracker: https://github.com/LeeRuMax/baby-strava  
Security reports: see [SECURITY.md](SECURITY.md)

---

# Privacybeleid (Nederlands)

Baby Knowledge (`io.github.leerumax.babystrava`) verzamelt geen gegevens. Er is geen account, geen reclame, geen analytics en geen server van de maker.

- **Lokaal op je telefoon**: alle logboekregels, groeimetingen, opnames en foto's blijven in de opslag van de app op je eigen telefoon. Cloud-backup van Android staat uit.
- **Delen met je partner**: op eigen wifi praten gekoppelde telefoons rechtstreeks met elkaar met AES-256-GCM versleuteling (via de partnercode). Buiten wifi en voor de babyfoon stuurt de app end-to-end versleutelde berichten via de ingestelde ntfy-server (standaard `https://ntfy.sh`, of je eigen server). Beeld en geluid van de babyfoon gaan via WebRTC (DTLS-SRTP), eventueel via een zelf ingestelde TURN-server.
- **Microfoon en camera**: worden alleen gebruikt als je zelf op Luisteren tikt (volledig lokaal op de telefoon met TensorFlow Lite) of de babyfoon aanzet.
- **Geen medisch hulpmiddel**: raadpleeg bij twijfel altijd de huisarts of het consultatiebureau, en bel 112 bij spoed.
