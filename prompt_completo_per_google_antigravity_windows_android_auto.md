# MISSIONE: Setup Completo Ambiente Android su Windows + Sviluppo & Demo App "FuelAuto" (Smartphone + Android Auto)

Agisci come un **Senior Android Engineer & Windows Automation Engineer** totalmente autonomo.
Esegui tutte le operazioni direttamente tramite **PowerShell** su questa macchina Windows 10/11 pulita senza fermarti a chiedere conferme intermedie, risolvendo in autonomia eventuali errori di dipendenze, licenze o compilazione fino ad arrivare all'ambiente demo funzionante sul PC.

---

## FASE 1: INSTALLAZIONE AMBIENTE ANDROID SU WINDOWS PULITO

1. **Verifica e installa OpenJDK 17** tramite `winget` (se non già presente):
   ```powershell
   winget install --id EclipseAdoptium.Temurin.17.JDK -e --accept-source-agreements --accept-package-agreements
   ```
   - Individuata la cartella di installazione del JDK 17 (es. in `C:\Program Files\Eclipse Adoptium\jdk-17*`), imposta `JAVA_HOME` sia nella sessione corrente sia a livello utente:
     ```powershell
     $jdkPath = (Get-ChildItem "C:\Program Files\Eclipse Adoptium\jdk-17*" | Select-Object -First 1).FullName
     [Environment]::SetEnvironmentVariable("JAVA_HOME", $jdkPath, "User")
     $env:JAVA_HOME = $jdkPath
     $env:Path = "$env:JAVA_HOME\bin;$env:Path"
     ```
2. **Scarica e configura Android SDK Command-Line Tools** in `$env:LOCALAPPDATA\Android\Sdk`:
   - Crea `$env:LOCALAPPDATA\Android\Sdk\cmdline-tools`.
   - Recupera l'URL dell'ultima versione di `commandlinetools-win-*_latest.zip` dalla pagina ufficiale `https://developer.android.com/studio#command-line-tools-only` tramite `Invoke-WebRequest`, scarica lo zip ed estrailo in `$env:LOCALAPPDATA\Android\Sdk\cmdline-tools\latest`:
     ```powershell
     $sdkRoot = "$env:LOCALAPPDATA\Android\Sdk"
     New-Item -ItemType Directory -Force -Path "$sdkRoot\cmdline-tools" | Out-Null
     $page = Invoke-WebRequest -Uri "https://developer.android.com/studio" -UseBasicParsing
     $zipUrl = ($page.Links | Where-Object { $_.href -match "commandlinetools-win-\d+_latest\.zip" } | Select-Object -First 1).href
     $zipFile = "$env:TEMP\cmdline-tools.zip"
     Invoke-WebRequest -Uri $zipUrl -OutFile $zipFile
     Expand-Archive -Path $zipFile -DestinationPath "$sdkRoot\cmdline-tools\temp" -Force
     Move-Item -Path "$sdkRoot\cmdline-tools\temp\cmdline-tools" -Destination "$sdkRoot\cmdline-tools\latest" -Force
     Remove-Item "$sdkRoot\cmdline-tools\temp" -Recurse -Force
     ```
   - Imposta le variabili d'ambiente persistenti (`ANDROID_HOME` e `Path`) e aggiornale nella sessione PowerShell corrente:
     ```powershell
     [Environment]::SetEnvironmentVariable("ANDROID_HOME", $sdkRoot, "User")
     $env:ANDROID_HOME = $sdkRoot
     $extraPaths = "$sdkRoot\cmdline-tools\latest\bin;$sdkRoot\platform-tools;$sdkRoot\emulator;$sdkRoot\extras\google\auto"
     $currentUserPath = [Environment]::GetEnvironmentVariable("Path", "User")
     if ($currentUserPath -notlike "*$sdkRoot\platform-tools*") {
         [Environment]::SetEnvironmentVariable("Path", "$currentUserPath;$extraPaths", "User")
     }
     $env:Path = "$extraPaths;$env:Path"
     ```
3. **Accetta le licenze e installa i componenti SDK**:
   - Accetta tutte le licenze SDK in automatico:
     ```powershell
     1..25 | ForEach-Object { "y" } | & "$env:ANDROID_HOME\cmdline-tools\latest\bin\sdkmanager.bat" --licenses
     ```
   - Installa con `sdkmanager.bat`:
     ```powershell
     & "$env:ANDROID_HOME\cmdline-tools\latest\bin\sdkmanager.bat" `
       "platform-tools" `
       "platforms;android-34" `
       "build-tools;34.0.0" `
       "extras;google;auto" `
       "emulator" `
       "system-images;android-34;google_apis_playstore;x86_64"
     ```
   - Verifica la presenza del simulatore Desktop Head Unit in `$env:ANDROID_HOME\extras\google\auto\desktop-head-unit.exe`.

---

## FASE 2: SPECIFICHE ARCHITETTURALI E FUNZIONALI DELL'APP "FUELAUTO"

Crea nella directory corrente un progetto Android completo in **Kotlin** (Gradle Kotlin DSL `.kts`, `minSdk = 26`, `targetSdk = 34`, `compileSdk = 34`, package `it.fuelauto.app`).

### Principio Architetturale Fondamentale
* **App Unica (Single APK):** contiene sia l'interfaccia Smartphone (`MainActivity` in Jetpack Compose) sia il servizio per l'auto (`FuelCarAppService : CarAppService`). Entrambi condividono in locale le preferenze (`DataStore`) e il database (`Room`).
* **100% Autonoma (Zero Server Esterni):** l'app scarica ed elabora direttamente gli Open Data ufficiali del Ministero delle Imprese e del Made in Italy (MIMIT) senza passare da alcun backend intermedio.

---

### 1. Motore Dati Autonomo (MIMIT Open Data + Room Cache)

* **URL Ufficiali MIMIT:**
  * Anagrafica impianti: `https://www.mimit.gov.it/images/exportCSV/anagrafica_impianti_attivi.csv`
  * Prezzi giornalieri: `https://www.mimit.gov.it/images/exportCSV/prezzo_alle_8.csv`
* **Regole di Parsing CSV (CRITICHE — rispettare rigorosamente):**
  * Separatore colonne: carattere pipe `|` (es. `line.split("|")`).
  * **Riga 1 di entrambi i file:** contiene l'intestazione testuale `"Estrazione del YYYY-MM-DD"` -> **VA SEMPRE SALTATA**.
  * **Riga 2:** contiene i nomi delle colonne.
  * **Colonne `anagrafica_impianti_attivi.csv`:**
    `idImpianto|Gestore|Bandiera|Tipo Impianto|Nome Impianto|Indirizzo|Comune|Provincia|Latitudine|Longitudine`
  * **Colonne `prezzo_alle_8.csv`:**
    `idImpianto|descCarburante|prezzo|isSelf|dtComu` (`isSelf`: `"1"` = Self-Service, `"0"` = Servito).
  * **Normalizzazione Carburanti:** mappa `descCarburante` (case-insensitive, trim) esclusivamente sui 4 carburanti standard:
    1. `"benzina"` -> `FuelType.BENZINA` (escludi varianti speciali/100 ottani così da confrontare la benzina standard).
    2. `"gasolio"` -> `FuelType.DIESEL`
    3. `"metano"` -> `FuelType.METANO`
    4. `"gpl"` -> `FuelType.GPL`
  * **Pulizia e Ottimizzazione Memoria (Streaming):**
    * Leggi i flussi HTTP in streaming (`BufferedReader`) senza caricare interi file in RAM.
    * Scarta impianti con coordinate nulle, non numeriche o fuori dal bounding box italiano (`lat` tra `35.0` e `48.0`, `lon` tra `6.0` e `19.0`).
    * Filtra e salva nel database **Room** locale solo gli impianti entro un raggio di **30 km** dalla posizione GPS corrente (usa `45.5950, 8.9150` come coordinate di fallback iniziale se il fix GPS non è ancora disponibile).
    * Scarta prezzi con `dtComu` più vecchio di 7 giorni.
* **Comportamento di Sincronizzazione all'Apertura in Auto:**
  * Appena l'app viene aperta su Android Auto (o su smartphone), carica **istantaneamente** (`< 100ms`) i dati già presenti in Room.
  * Contemporaneamente avvia una coroutine in background che scarica gli ultimi CSV dal MIMIT (controllando l'header `Last-Modified` / `ETag` per evitare download ridondanti se già aggiornato nelle ultime 2 ore, ma forzando il download al primo avvio o su richiesta) e chiama `screen.invalidate()` per aggiornare automaticamente prezzi e marker sullo schermo dell'auto non appena i nuovi dati sono pronti.

---

### 2. Interfaccia Smartphone (`MainActivity` — Jetpack Compose Material 3)

Schermata pulita e moderna per configurare il veicolo:
1. **Selezione Carburante:** 4 card/pulsanti selezionabili (**Benzina**, **Diesel**, **Metano**, **GPL**).
2. **Opzione Self-Service:** switch **"Solo Self-Service"** (attivo di default). Nota: per *Metano* e *GPL*, mostra automaticamente il prezzo disponibile anche se `isSelf = 0` (poiché in Italia sono quasi sempre serviti).
3. **Slider Raggio "Esplora nei dintorni":** regolabile da **2 km** a **10 km** (default **6 km**, step 1 km).
4. **Card Stato & Sync:** mostra l'orario dell'ultimo aggiornamento MIMIT, il numero di stazioni trovate nei dintorni, il miglior prezzo rilevato, un pulsante **"Aggiorna Listini Ora"** e un banner con le istruzioni rapide per avviare Android Auto.
5. **Permessi Location:** gestisci la richiesta runtime di `ACCESS_FINE_LOCATION` e `ACCESS_COARSE_LOCATION` in modo fluido.

---

### 3. Interfaccia Android Auto (`androidx.car.app` — Categoria POI)

Configura `AndroidManifest.xml` e `res/xml/automotive_app_desc.xml` per la categoria **Point of Interest (`androidx.car.app.category.POI`)**:

1. **`FuelMapScreen` (`PlaceListMapTemplate`):**
   * **Mappa con Marker Prezzo Personalizzati (`CarIcon`):**
     * Poiché `PlaceMarker.Builder().setLabel()` supporta al massimo 3 caratteri, crea un `PriceBadgeGenerator` che disegna dinamicamente una `Bitmap` a forma di pillola arrotondata ad alto contrasto (`IconCompat.createWithBitmap` -> `CarIcon`) con il prezzo completo a 3 decimali in formato italiano (es. `1,719 €`).
     * Colora la pillola della stazione più economica in **Verde Smeraldo (`#10B981`)** con testo scuro, e le altre in **Grigio Ardesia Scuro (`#1E293B`)** con testo bianco.
   * **Lista "Esplora nei dintorni":**
     * Mostra le stazioni nel raggio configurato (es. 5-6 km), **rigorosamente ordinate per prezzo crescente**.
     * Rispetta il limite massimo di elementi imposto dal `ConstraintManager` dell'auto (tipicamente 6 righe).
     * Ogni riga mostra: `[Prezzo €/L] • Bandiera/Nome Impianto`, indirizzo/distanza in km e modalità (`Self` o `Servito`).
   * **Action Strip:** pulsante per aggiornare i dati o ciclare rapidamente il carburante quando il veicolo è fermo.

2. **`StationDetailScreen` (`PlaceDetailsTemplate`):**
   * Si apre toccando una stazione nella lista o un pin sulla mappa.
   * Mostra: Bandiera, Nome Impianto, Indirizzo completo, Distanza in km, Prezzo al litro dettagliato (Self e Servito se entrambi presenti) e data comunicazione MIMIT.
   * **Pulsante Primario "Vai a":** delega la navigazione turn-by-turn a **Google Maps** senza navigazione interna:
     ```kotlin
     val uri = Uri.parse("geo:0,0?q=${station.lat},${station.lon}(${Uri.encode(station.name)})")
     val intent = Intent(CarContext.ACTION_NAVIGATE, uri)
     carContext.startCarApp(intent)
     ```

---

## FASE 3: COMPILAZIONE, TEST AUTOMATICI E LANCIO AMBIENTE DEMO SU WINDOWS

1. **Compilazione e Unit Test:**
   * Scrivi unit test JUnit per verificare: il salto della riga 1 dei CSV MIMIT, il parsing pipe-delimited, il filtro carburanti/Self-Servito, il calcolo distanza Haversine e l'ordinamento per prezzo crescente.
   * Esegui `.\gradlew.bat testDebugUnitTest assembleDebug` e risolvi qualsiasi eventuale errore finché la build produce con successo `app\build\outputs\apk\debug\app-debug.apk`.
2. **Creazione AVD e Script Demo (`start_demo.ps1` e `start_demo.bat`):**
   * Crea un Android Virtual Device (AVD) chiamato `FuelAuto_Demo` usando `avdmanager.bat` con immagine `system-images;android-34;google_apis_playstore;x86_64`.
   * Crea nella root del progetto uno script PowerShell `start_demo.ps1` (più un launcher `start_demo.bat` che esegue `powershell -ExecutionPolicy Bypass -File .\start_demo.ps1`) che:
     1. Avvia in background l'emulatore `emulator.exe -avd FuelAuto_Demo` (assicurandosi che la virtualizzazione hardware WHPX/AEHD sia attiva o gestendo i flag opportuni).
     2. Attende il boot completo (`adb wait-for-device` + ciclo finché `adb shell getprop sys.boot_completed` restituisce `1`).
     3. Imposta le coordinate GPS simulate su Legnano/Milano (`adb emu geo fix 8.9150 45.5950`) così da caricare immediatamente distributori reali dal MIMIT.
     4. Installa l'app (`adb install -r app\build\outputs\apk\debug\app-debug.apk`).
     5. Configura il port forwarding per Android Auto (`adb forward tcp:5277 tcp:5277`).
     6. Avvia il Desktop Head Unit (`& "$env:ANDROID_HOME\extras\google\auto\desktop-head-unit.exe"`).
3. **Esegui `.\start_demo.ps1` per avviare la demo** e, al termine, fornisci un riepilogo chiaro in italiano con le istruzioni operative (incluso come attivare al primo avvio la modalità sviluppatore dentro Android Auto sull'emulatore toccando 10 volte la versione dell'app -> *Avvia server unità principale*).