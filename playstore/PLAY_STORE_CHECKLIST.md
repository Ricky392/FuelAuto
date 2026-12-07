# Checklist Pubblicazione Google Play Store — FuelAuto

Questa checklist riassume tutti i passaggi operativi e le dichiarazioni richieste su **Google Play Console** per pubblicare `it.fuelauto.app`.

---

## 1. Azioni tecniche già completate nel progetto
- [x] Rimosso permesso non necessario `androidx.car.app.ACCESS_SURFACE` da `AndroidManifest.xml` (per app Android Auto categoria `POI` è richiesto solo `androidx.car.app.MAP_TEMPLATES`, evitare `ACCESS_SURFACE` previene rifiuti in review).
- [x] Aggiunto `<uses-feature android:name="android.hardware.location.gps" android:required="false" />` per non escludere dispositivi privi di chip GPS dedicato.
- [x] Abilitato R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) e regole ProGuard in `app/build.gradle.kts` e `app/proguard-rules.pro`.
- [x] Configurata firma release tramite `keystore.properties` (escluso da Git via `.gitignore`).
- [x] Aggiunta sezione *Informazioni & Privacy* in Impostazioni con attribuzione MIMIT e disclaimer di indipendenza.
- [x] Preparati testi scheda store (`playstore/STORE_LISTING_IT.md`), privacy policy (`playstore/privacy_policy.html`), icona `512x512` e feature graphic `1024x500` in `playstore/assets/`.

---

## 2. Azioni da completare prima dell'upload su Play Console

### A. `targetSdk` aggiornato ad Android 16 (API 36)
- [x] Installati `platforms/android-35`, `build-tools/35.0.1`, `platforms/android-36`, `build-tools/36.0.0`.
- [x] `compileSdk = 36` e `targetSdk = 36` configurati in `app/build.gradle.kts`.

### B. Chiave di firma (Upload Keystore) e AAB firmato
- [x] Keystore generato in `upload-keystore.jks` (alias `fuelauto_upload`) e configurato in `keystore.properties`.
- [x] Bundle firmato generato in `app/build/outputs/bundle/release/app-release.aab` e verificato con `jarsigner -verify` (`jar verified.`).
- [x] Verificato allineamento ELF 16 KB (`PT_LOAD p_align: 0x4000`) su tutte le librerie native `arm64-v8a` e `x86_64` incluse nel bundle (`libandroidx.graphics.path.so`, `libdatastore_shared_counter.so`).
- **IMPORTANTE:** conserva una copia di backup sicura di `upload-keystore.jks` e `keystore.properties` (se li perdi non potrai aggiornare l'app senza richiedere il reset della upload key a Google).

### C. Pubblicare la Privacy Policy online
Play Console richiede un **URL pubblico HTTPS**.
- [x] Email di contatto (`r.pagano392@gmail.com`) già inserita in `playstore/privacy_policy.html`, `playstore/PRIVACY_POLICY.md` e `docs/index.html`.
- [ ] Carica `docs/index.html` su GitHub Pages (imposta *Settings → Pages → Deploy from a branch → `/docs`*) oppure carica `playstore/privacy_policy.html` su Netlify/Cloudflare Pages/tuo sito web, poi incolla l'URL HTTPS in **Contenuti dell'app → Norme sulla privacy**.

### D. Asset grafici & Screenshot
In `playstore/assets/` sono già pronti:
- [x] Icona Play Store `512x512`: `playstore/assets/app_icon_512x512.png`
- [x] Immagine in primo piano `1024x500`: `playstore/assets/feature_graphic_1024x500.png`
- [x] 4 screenshot smartphone (`screenshot_1_home_light.png`, `screenshot_2_settings_light.png`, `screenshot_3_settings_dark.png`, `screenshot_4_home_dark.png`).
  - *Consiglio:* sull'emulatore il download MIMIT è lento/bloccato dalla rete emulata; se vuoi mostrare distributori e prezzi reali popolati, sostituisci gli screenshot Home con 2 scatti dal Flip 6 (`adb exec-out screencap` o screenshot dal telefono) dopo l'aggiornamento listini.
- [ ] **Screenshot Android Auto** (obbligatori se attivi il fattore di forma Android Auto):
  - Sull'emulatore `FuelAuto_Demo`, `com.google.android.projection.gearhead` è attualmente solo lo stub preinstallato (`StubSettingsActivity`). Per usare il Desktop Head Unit (`.\start_demo.ps1`) occorre prima accedere al Play Store sull'emulatore e aggiornare **Android Auto** (oppure collegare il Flip 6 via ADB + DHU), avviare il *Server unità principale* dalle impostazioni sviluppatore di Android Auto e catturare la mappa POI + la scheda dettaglio distributore.

---

## 3. Compilazione moduli su Google Play Console

### Contenuti dell'app → Sicurezza dei dati (Data Safety)
- **L'app raccoglie o condivide dati dell'utente?**
  Secondo la definizione ufficiale di Google Play, la "raccolta" indica la trasmissione di dati **al di fuori del dispositivo** dell'utente verso lo sviluppatore o terze parti.
  - FuelAuto elabora la posizione **solo localmente sul dispositivo** (con `FusedLocationProviderClient` di Google Play Services / `LocationManager`) e non invia dati a server propri.
  - *Nota prudenziale:* se vuoi dichiarare comunque l'uso della posizione approssimativa/precisa per trasparenza oppure se Play Console segnala `play-services-location`, indica:
    - Tipo di dato: **Posizione approssimativa** e **Posizione precisa**
    - Finalità: **Funzionalità dell'app**
    - Elaborazione effimera / locale, **non condiviso con terze parti**, raccolta facoltativa (l'app funziona anche senza permesso).

### Contenuti dell'app → App governative (Government Apps)
- **La tua app è sviluppata da o per conto di un ente governativo?** → **NO**
- Poiché l'app mostra dati ufficiali MIMIT:
  - Verifica che la descrizione dello store (già pronta in `STORE_LISTING_IT.md`) e la schermata Impostazioni includano chiaramente:
    1. L'URL della fonte ufficiale (`https://www.mimit.gov.it/it/open-data/elenco-dataset/carburanti-archivio-prezzi`)
    2. Il disclaimer che l'app **non è affiliata** ad alcun ente governativo.

### Impostazioni avanzate → Fattori di forma → Android Auto
1. Vai in **Versione → Configurazione → Impostazioni avanzate → Fattori di forma**.
2. Aggiungi **Android Auto** e accetta i termini per le app per auto.
3. Carica gli screenshot Android Auto dedicati.
4. Nelle **Istruzioni per l'accesso / note per i revisori**:
   > "App categoria POI per Android Auto che mostra i distributori di carburante italiani tramite PlaceListMapTemplate usando gli Open Data MIMIT. Non richiede login. Su smartphone è possibile selezionare carburante, filtro Self-Service, raggio di ricerca (2–10 km) e tema."

### Classificazione dei contenuti (IARC) & Pubblico di destinazione
- Pubblico: **18+ / Generale (tutti)** — nessun contenuto sensibile, nessuna chat, nessuna pubblicità, nessun acquisto in-app.
- Nota: gli account sviluppatore **personali** creati dopo novembre 2023 richiedono un **test chiuso con almeno 12 tester attivi per 14 giorni consecutivi** prima di poter richiedere l'accesso alla produzione.
