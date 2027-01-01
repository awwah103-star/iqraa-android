# Iqraa · اقرأ — als Android-App in Android Studio

Diese Anleitung erklärt, wie das Projekt aufgebaut ist, wie du es in Android Studio öffnest und startest, wie du
eine APK baust und wie du die App aktuell hältst, wenn du die Web-Version weiterentwickelst.

---

## 1. Die Idee in drei Sätzen

Die App ist **deine Web-App, in einem Android-Rahmen**. Die HTML-Datei liegt fest im App-Paket und läuft in der
in Android eingebauten **WebView** — ohne Browser und ohne Server. Eine kleine Kotlin-Klasse (`MainActivity.kt`)
übernimmt nur, was eine Webseite nicht selbst kann: Dateien speichern, Dateien auswählen, die Zurück-Taste und die
Farben der Statusleiste.

**Vorteil:** Es gibt nur eine Codebasis. Jede Funktion, die du in der HTML-Datei änderst, steckt nach einem
Kopierschritt (Abschnitt 6) auch in der App.

---

## 2. Was liegt im Ordner

```
Iqraa-Android/
├─ ANLEITUNG.md                      ← diese Datei
├─ iqraa_ki_assistent.html           ← die Web-App (Quelle, die du weiterentwickelst)
├─ tools/sync_html.py                ← kopiert die Web-App in die Android-App (Abschnitt 6)
├─ store/icon-512.png                ← Icon 512 × 512 (z. B. für den Play Store)
├─ build.gradle.kts, settings.gradle.kts, gradle.properties, gradlew, gradle/   ← Build-System
└─ app/
   ├─ build.gradle.kts               ← App-Name/Paket, Versionsnummer, Android-Versionen
   └─ src/main/
      ├─ AndroidManifest.xml         ← Berechtigungen (Internet, Vibration), Start-Activity
      ├─ java/com/withkolan/iqraa/MainActivity.kt   ← der gesamte Android-Code
      ├─ assets/index.html           ← die Web-App, wie sie die App lädt
      ├─ assets/fonts/               ← Schriften (Amiri, Amiri Quran, Cormorant Garamond, Inter) + Lizenzen
      └─ res/                        ← Icon (Vektor), Farben, Texte, Theme
```

Es werden **keine zusätzlichen Bibliotheken** benötigt (kein AndroidX, kein Compose). Das hält den Build einfach.

---

## 3. Voraussetzungen

| Was | Hinweis |
|---|---|
| **Android Studio** | aktuelle stabile Version, Download: developer.android.com/studio |
| **JDK 17 oder neuer** | ist in Android Studio enthalten (Standard-Einstellung „Gradle JDK = jbr“ nicht ändern) |
| **Internet beim ersten Öffnen** | Gradle, das Android-Build-Plugin und das Android-SDK werden einmalig geladen |
| **Ein Gerät** | Android-Handy (8.0 oder neuer) mit USB-Kabel **oder** ein Emulator aus Android Studio |

---

## 4. Projekt öffnen und starten

1. ZIP-Datei **entpacken** (nicht aus dem ZIP heraus öffnen).
2. Android Studio starten → **File → Open** → den Ordner `Iqraa-Android` wählen → **OK**.
3. Unten rechts läuft jetzt **„Gradle Sync“**. Beim ersten Mal dauert das einige Minuten. Wenn Android Studio nach
   fehlenden SDK-Komponenten fragt (z. B. „Android SDK Platform 35“), mit **Install** bestätigen.
   Bietet es einen **Android-Gradle-Plugin-Upgrade** an, darfst du zustimmen.
4. **Gerät wählen** (Leiste oben):
   - *Handy:* Einstellungen → Über das Telefon → 7× auf „Build-Nummer“ tippen → Entwickleroptionen →
     **USB-Debugging** einschalten → per USB anschließen → Debugging erlauben.
   - *Emulator:* **Tools → Device Manager → Create Device** → z. B. „Pixel 8“ mit Android 14 oder 15.
5. Auf das grüne **▶ Run** klicken. Die App wird installiert und startet.

Beim ersten Start lädt die App Daten aus dem Internet (Quran-Texte, Verse). Danach kannst du Suren und Audio
offline speichern (Einstellungen in der App).

---

## 5. Wie die App technisch arbeitet

**Virtuelle https-Adresse.** Die App lädt `https://appassets.androidplatform.net/assets/index.html`. Diese Adresse
gibt es im Internet nicht: Jede Anfrage dorthin fängt `MainActivity` ab und beantwortet sie aus dem Ordner `assets/`.
So verhält sich die Seite wie in einem Browser mit echtem https — **IndexedDB** (dein Offline-Speicher für Suren und
Audio) funktioniert, und der Speicher bleibt bei jedem Start derselbe.

**Audio-Download ohne Proxy.** Im Browser dürfen Seiten Dateien von `everyayah.com` und `audio.qurancdn.com` nicht
einfach speichern (CORS-Sperre). In der App holt `MainActivity` diese zwei Server stellvertretend ab und ergänzt die
Freigabe. Die Datei `audio-proxy.php` der Web-Version brauchst du in der App **nicht**.

**Dateien speichern.** Der Export (Sicherung), der Fehlerbericht und „Vers als Bild“ öffnen den normalen
Android-Dialog **„Speichern unter“** (Dateimanager des Systems). Große Dateien werden in Stücken geschrieben.

**Dateien öffnen.** Der Import öffnet die Android-Dateiauswahl — auch mit mehreren Dateien gleichzeitig.

**Zurück-Taste.** Android fragt zuerst die Seite: Ist ein Fenster offen (Menü, Einstellungen, Suche, Vers des Tages …),
wird es geschlossen. Sonst erscheint „Nochmal zurück zum Beenden“.

**Statusleiste.** Die Leiste oben und unten übernimmt die Hintergrundfarbe des gewählten App-Themes.

**Kein Service Worker.** In der Web-Version sorgt `sw.js` dafür, dass die Seite offline startet. In der App ist die
Seite ohnehin fest eingebaut. Die Einstellungen zeigen dort „✓ Als App installiert“.

**Schriften.** Die Schriften liegen in der App (`assets/fonts`). Die Arabisch-Darstellung braucht deshalb kein Internet.

### Web-Version und App im Vergleich

| | Web-Version | Android-App |
|---|---|---|
| Seite offline öffnen | über `sw.js` + https nötig | immer (fest eingebaut) |
| Sure-Texte offline | IndexedDB | IndexedDB |
| Audio speichern | nur mit `audio-proxy.php`, falls der Server CORS sperrt | direkt, ohne Proxy |
| Export / Import | Download / Dateiauswahl des Browsers | „Speichern unter“ / Android-Dateiauswahl |
| Schriften | Google Fonts (online) | lokal |
| Zurück-Taste | Browser-Verlauf | schließt Fenster, dann Beenden |

---

## 6. Die HTML-Datei aktualisieren

Du entwickelst weiter in der Web-Version. Nach einer Änderung:

```bash
python3 tools/sync_html.py                      # nimmt iqraa_ki_assistent.html im Projektordner
python3 tools/sync_html.py C:/pfad/zur/neuen.html   # oder eine andere Datei
```

Das Skript kopiert die Datei nach `app/src/main/assets/index.html` und tauscht nur den Google-Fonts-Link gegen die
lokalen Schriften. Danach in Android Studio erneut **▶ Run** drücken. Ohne Python geht es auch von Hand: Datei nach
`assets/index.html` kopieren und den `<link … fonts.googleapis.com …>` durch
`<link rel="stylesheet" href="fonts/fonts.css">` ersetzen.

> **Wichtig:** Ändere `assets/index.html` nicht direkt, sondern die Quelle (`iqraa_ki_assistent.html`). Sonst
> überschreibt der nächste Sync deine Änderung.

---

## 7. Eine APK bauen und installieren

### Zum Ausprobieren (Debug-APK)
**Build → Build Bundle(s) / APK(s) → Build APK(s)**. Danach zeigt Android Studio „locate“. Die Datei liegt unter
`app/build/outputs/apk/debug/app-debug.apk`. Auf das Handy kopieren, antippen und installieren
(Android fragt nach der Erlaubnis „Aus dieser Quelle installieren“).

### Zum Weitergeben oder Veröffentlichen (Release, signiert)
1. **Build → Generate Signed App Bundle / APK**.
2. **Create new …** → eine Schlüsseldatei (Keystore) mit Passwort anlegen und **gut sichern**.
   Ohne sie kannst du später keine Updates derselben App veröffentlichen.
3. *APK* (zum direkten Installieren) oder *Android App Bundle* (für den Play Store) wählen, Variante **release**.
4. Bei jeder neuen Version in `app/build.gradle.kts` **`versionCode` um 1 erhöhen** und `versionName` anpassen.

---

## 8. Anpassen

| Was | Wo |
|---|---|
| App-Name | `app/src/main/res/values/strings.xml` |
| Paketname (`com.withkolan.iqraa`) | `app/build.gradle.kts` (`namespace`, `applicationId`) **und** den Ordner/`package` von `MainActivity.kt`. Am einfachsten: in Android Studio Rechtsklick auf das Paket → **Refactor → Rename** |
| Icon | `res/drawable/ic_launcher_foreground.xml` (Vektor) und `res/values/colors.xml` (`icon_bg`) |
| Mindest-Android | `minSdk` in `app/build.gradle.kts` (jetzt 26 = Android 8.0) |

---

## 9. Wo liegen die Daten?

Suren, Audio und alle Einstellungen liegen im **privaten Speicher der App** (WebView: IndexedDB und localStorage).
- Sie bleiben bei App-Updates erhalten.
- Sie werden gelöscht bei **Deinstallation** und bei **„Speicher löschen“** in den Android-App-Einstellungen.
- Für ein Backup nutze in der App **Einstellungen → 💾 Sicherung → Exportieren**.
  Der Export enthält Sure-Texte und (optional) Audio, aber **nicht** Lesezeichen, Notizen, Einstellungen, Khatm-Fortschritt
  und den KI-Schlüssel.

---

## 10. Fehlersuche

| Problem | Lösung |
|---|---|
| Gradle Sync schlägt fehl („JDK“, „Java version“) | **File → Settings → Build Tools → Gradle → Gradle JDK** auf das mitgelieferte JDK (jbr 17 oder 21) stellen |
| „SDK location not found“ | Android Studio legt `local.properties` normalerweise selbst an; sonst **File → Project Structure → SDK Location** prüfen |
| Sync meldet „Plugin … not found“ / Netzwerkfehler | Internetverbindung, Proxy- und Firewall-Einstellungen prüfen, dann **File → Sync Project with Gradle Files** |
| Beim Start weiße oder leere Seite | Prüfen, dass `app/src/main/assets/index.html` existiert (Abschnitt 6). Danach **Build → Clean Project** und erneut starten |
| Seite zeigt sich, aber etwas verhält sich anders als im Browser | Debug-Build starten, am Rechner Chrome öffnen → `chrome://inspect` → die App-WebView **inspect**: Dort siehst du Konsole und Netzwerk wie bei einer Webseite |
| Audio lässt sich nicht speichern | In der App **Einstellungen → Audio offline**: Die Meldung nennt die Ursache. Prüfe die Internetverbindung |
| Export/Import öffnet keinen Dialog | Auf dem Gerät muss ein Dateimanager des Systems vorhanden sein („Dateien“ / Documents UI) |
| App-Daten sind nach einem Neuinstallieren weg | Erwartetes Verhalten (Abschnitt 9). Vorher exportieren |

---

## 11. Was geprüft wurde — und was nicht

Ehrlich getrennt, damit du weißt, wo du beim ersten Start genau hinsehen solltest:

**Geprüft**
- `MainActivity.kt` wurde mit dem Kotlin-Compiler gegen die echten Android-Klassen (API 33) **kompiliert**: keine Fehler, keine Warnungen.
- Alle Ressourcen-Dateien sind wohlgeformt, alle Querverweise (`@color/…`, `@drawable/…` usw.) existieren.
- Die Web-App läuft in einer simulierten Browser-Umgebung ohne Ladefehler. Geprüft wurden:
  Speichern und Abbrechen über die App-Schnittstelle, Export in Stücken, Zurück-Taste für alle Fenstertypen,
  Statusleisten-Farbe, Sure-Download, Audio-Download, Sicherung/Import samt manipulierter und beschädigter Dateien.
- Das Icon wurde gerendert und liegt im sicheren Bereich des Adaptive-Icons.

**Nicht geprüft** (dafür fehlte hier Android selbst)
- Der **Gradle-Build** und das Starten der App auf **Emulator oder Gerät**. Die Versionen im Build
  (Android-Gradle-Plugin 8.7.3, Gradle 8.9, Kotlin 2.0.21) sind bewährt kombiniert, aber hier nicht ausgeführt.
- Das Verhalten der **echten WebView** (Chromium auf deinem Gerät): z. B. wie viel Speicher IndexedDB tatsächlich
  bekommt, ob alle Server Audio an die Stellvertreter-Abfrage liefern, und ob die Android-Dateidialoge sich so
  verhalten wie erwartet.

Wenn beim ersten Start etwas nicht stimmt, ist die Fehlermeldung aus Android Studio (**Build**- oder **Logcat**-Fenster)
der schnellste Weg, es einzugrenzen.

---

## 12. Grenzen und Hinweise

- **Audio im Hintergrund:** Läuft die Rezitation und du sperrst den Bildschirm oder wechselst die App, kann Android
  die Wiedergabe beenden. Verlässliches Hintergrund-Audio bräuchte einen zusätzlichen **Foreground-Service**
  mit Benachrichtigung — das ist nicht eingebaut.
- **Play Store:** Neue Apps müssen eine aktuelle Ziel-Android-Version (`targetSdk`) haben; die Anforderung ändert sich
  jährlich, bitte vor dem Hochladen in der Play Console prüfen. Du brauchst außerdem eine **Datenschutzerklärung**
  und die Angaben zur Datensicherheit: Die App ruft Daten von quran.com, alquran.cloud, everyayah.com,
  audio.qurancdn.com, cdn.jsdelivr.net und — wenn du den KI-Assistenten nutzt — openrouter.ai ab.
  Prüfe vor einer Veröffentlichung die Nutzungsbedingungen dieser Dienste.
- **KI-Schlüssel:** Der OpenRouter-Schlüssel liegt im App-Speicher (localStorage). Er verlässt das Gerät nur in
  Anfragen an OpenRouter.
- **Lizenzen:** Die Schriften stehen unter der SIL Open Font License (Texte in `assets/fonts/licenses/`). Sie
  dürfen mit der App weitergegeben werden.


## Audio im Hintergrund und flüssiges Streaming (ab Version 1.1)

- **Hintergrund:** Beim Abspielen startet die App einen Vordergrund-Dienst mit Benachrichtigung („Stopp“-Knopf). Dazu hält sie CPU und WLAN wach. Dadurch läuft der Ton weiter, wenn du den Bildschirm sperrst oder eine andere App öffnest. Der Dienst endet 45 Sekunden nach dem Pausieren oder beim Beenden der App.
- **Android 13+:** Beim ersten Start fragt die App nach der Benachrichtigungs-Erlaubnis. Ohne sie läuft der Ton trotzdem, nur die Benachrichtigung bleibt unsichtbar.
- **Akku-Optimierung:** Bei manchen Herstellern (Xiaomi, Huawei, Samsung) hilft es, die App unter Einstellungen → Apps → Iqraa → Akku auf „Nicht optimieren“ zu stellen.
- **Streaming:** Nur noch Downloads laufen über den App-Stellvertreter. Die Wiedergabe lädt die WebView selbst; der nächste Vers wird vorgeladen.

- **Einstellung:** Unter Mehr → Einstellungen gibt es den Schalter „Im Hintergrund abspielen“ (Standard: an). Aus = der Ton stoppt, sobald die App nicht mehr sichtbar ist.

## Neu in Version 1.3

- **Weiterlesen:** Auf dem Startbildschirm zeigt eine Karte die zuletzt gelesene Sure mit Vers. Ein Tippen öffnet genau diesen Vers.
- **Sicherung persönlicher Daten:** Mehr → Einstellungen → Sicherung sichert jetzt auch Lesezeichen, Notizen, Familien-Khatm, Leseplaner, Statistik und Einstellungen (Häkchen „Persönliche Daten“, standardmäßig an). Der KI-Key wird bewusst nicht gesichert. Nach dem Import die App neu laden.
- **Leseplan-Erinnerung:** Im Leseplaner (Reiter „Plan“, bei aktivem Plan) gibt es den Schalter „Tägliche Erinnerung“ mit Uhrzeit. Android zeigt dann jeden Tag eine Benachrichtigung, außer das Tagesziel ist schon erreicht. Nach einem Neustart des Handys wird die Erinnerung automatisch wieder gestellt. Im Energiesparmodus kann sie ein paar Minuten später kommen.

## Neu in Version 1.4: Sprachen

- **Sprachknopf oben links** (Globus mit DE/EN/FR/ع): Arabisch, Deutsch, Englisch, Französisch. Beim Wechsel lädt die App neu und öffnet wieder den zuletzt gelesenen Vers.
- **Getrennte Sprachen:** Die Oberfläche zeigt nur noch die gewählte Sprache, nicht mehr „Arabisch · Deutsch“ nebeneinander. Arabisch stellt die Oberfläche von rechts nach links dar.
- **Koran-Übersetzung je Sprache:** Deutsch = Bubenheim & Elyas, Englisch = Sahih International, Französisch = Muhammad Hamidullah. Auf Arabisch erscheint keine Übersetzung, nur der Korantext und das arabische Tafsir. Das deutsche Tafsir erscheint nur auf Deutsch.
- **Offline auf Englisch/Französisch:** „Alle Suren offline laden“ lädt zusätzlich die Übersetzung der gewählten Sprache. Bereits gespeicherte Suren werden dabei nicht erneut geladen.
- **KI-Assistent** antwortet nur in der gewählten Sprache.
- **Benachrichtigungen** (Wiedergabe, Leseplan-Erinnerung) und Hinweise der App folgen ebenfalls der gewählten Sprache.

## Version 1.5

- Rezitatoren Wadee Hammadi al-Yamani und Muhammad al-Luhaidan entfernt.
- Abdul Basit (Mujawwad) nutzt jetzt die richtige Quelle auf everyayah.com (Abdul_Basit_Mujawwad_128kbps).

## Neu in Version 1.6: Tablet und Fernseher

### Tablet
- Ab etwa 760 Pixel Breite wird der Inhalt breiter, das Mehr-Menü zeigt 4 Spalten und sitzt mittig.
- Im Querformat stehen arabischer Vers und Übersetzung/Tafsir nebeneinander; der Vers bleibt beim Scrollen stehen.
- Dieselbe APK wie fürs Handy, nichts extra zu tun.

### Android TV / Google TV
Gilt für Fernseher und Boxen mit Android TV oder Google TV (z. B. Sony, Philips, TCL, Chromecast mit Google TV, Nvidia Shield). Samsung (Tizen) und LG (webOS) können keine Android-Apps installieren.

- Die App erscheint im Startmenü des Fernsehers (Banner „Iqraa“).
- **Bedienung:** Pfeiltasten bewegen die goldene Markierung, OK löst aus, Zurück schließt Fenster. Die Play/Pause-Taste der Fernbedienung steuert die Rezitation.
- **Installieren (Sideload):**
  1. Am Fernseher: Einstellungen → Geräteeinstellungen → Info → 7× auf „Build“ tippen (Entwickleroptionen). Dann bei der App, mit der du installierst, „Unbekannte Apps installieren“ erlauben.
  2. APK auf den Fernseher bringen, z. B. mit der App „Send Files to TV“ (Handy + TV) oder per USB-Stick und einem Dateimanager, und dort öffnen.
  3. Alternativ mit ADB im selben WLAN: Entwickleroptionen → „ADB-Debugging“ an, dann am PC `adb connect <IP-des-TV>` und `adb install app-release.apk`.
- Aus Android Studio direkt: Fernseher wie oben per ADB verbinden, dann erscheint er als Gerät neben dem Handy und du kannst mit „Run ▶“ installieren.

## Version 1.7

- **Vorlesen der Übersetzung** nutzt in der App die Android-Sprachausgabe (die WebView hat keine eigene). Fehlt die Stimme für eine Sprache, erscheint ein Hinweis: Android-Einstellungen → System → Sprache → Sprachausgabe (Text-in-Sprache), dort z. B. „Sprachausgabe von Google“ und die Sprachdaten installieren.
- **Wort-Popup** schließt sich wieder, sobald das Wort vorgelesen ist.

## Version 1.8

- Layout passt genau auf den Bildschirm: die Seite lässt sich nicht mehr seitlich verschieben (kaputte CSS-Reste der alten Ladeseite entfernt).
- Neue Seite **Offline-Audio** (Mehr → Offline-Audio, oder Einstellungen → Audio offline → „Gespeicherte Suren anzeigen“): alle Suren mit gespeichertem Audio, nach Rezitator, mit Vollständigkeit und Größe; Sure direkt öffnen oder einzeln löschen.

## Version 1.9

- Neue Schaltfläche **„Nächste Sure: …“** unter „Zurück / Weiter“: öffnet direkt die folgende Sure ab Vers 1.

## Version 1.10

- Hinweis „Wiedergabe starten“ unter „Transliteration · Aussprachehilfe“ entfernt.
- Kleinerer Abstand zwischen Versnummer und Korantext.
