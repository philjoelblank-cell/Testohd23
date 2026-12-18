# Testo Styles 1.1.1 · Snap

Testzweig für Minecraft Java mit Fabric. Kein produktiver Snap-Dienst ist voreingestellt. Für privates Ausprobieren reichen die passende Mod-JAR und Fabric API. Immer nur eine Styles-JAR im mods-Ordner lassen. Die alte JAR und config/testo-phone vor dem Test außerhalb des mods-Ordners sichern.

## Bedienung und Änderungen

- Handy mit der konfigurierten Taste öffnen und das mintfarbene Snap-Symbol wählen. Die Mod nutzt die bestehende linke Handyansicht, Kontakte, Skin-Köpfe, Eingabefelder und Benachrichtigungen. Die bisherigen Handy-Apps behalten ihren eigenen Speicher und Transport.
- Unter Kamera zwischen Foto, Video und Ton wechseln. Flip wechselt zwischen Spielwelt und eigener Figur. Der Auslöser startet sofort oder nach 3 bzw. 6 Sekunden. Ein weiterer Klick beendet die Aufnahme. Abbrechen verwirft sie. Beim Schließen der App, beim Verbindungsabbruch und bei Konflikten mit Anrufen endet der Aufnahmezugriff. Die Mod liest nur das Weltbild vor der Oberfläche. Auf 26.x wechselt die sichtbare Spielperspektive mit der Kamera und wird anschließend zurückgesetzt.
- Unter Einstellungen stehen Hochformat 9:16 und Querformat 16:9 mit 480, 720 oder 1080 Pixeln Höhe bereit. Querformat erreicht bei ausreichend großem Spielfenster 1920 × 1080. Das Bild wird nicht hochgerechnet. 15, 30 und 60 FPS sind Obergrenzen. Ist der Encoder noch beschäftigt, entfällt ein Frame. Das interne Clipformat speichert zeitgestempelte JPEG-Bilder und optional Mono-PCM mit 48 kHz. Die Kodierung läuft auf der CPU. Es gibt keinen Hardwareencoder und keinen MP4-Export. Clips enden spätestens nach 15 Sekunden, bei vollem Dateilimit früher.
- Foto oder Clip vor dem Senden prüfen. Für Text ein Wort eingeben, Schrift und Farbe wählen und die Position im Bild anklicken. Sticker durchschalten oder mit gedrückter Maustaste zeichnen. Filter, Licht und Kontrast lassen sich ändern. Im Video verschieben die zwei Zeittasten Anfang und Ende um jeweils eine halbe Sekunde. Ton kann entfernt werden. Undo nimmt den letzten Schritt zurück. Beim Speichern und Versenden wird die bearbeitete Fassung erstellt. Die Ursprungsdatei bleibt erhalten.
- Die bisherige Galerie öffnet Snap und kann ein vorhandenes Foto an den Editor übergeben. Snap sortiert eigene Medien nach Datum, bietet Favoriten und Löschen mit Bestätigung. Identische Bytes haben dieselbe SHA-256-ID, auch beim erneuten Senden. Bearbeitete Fassungen können neue Dateien ergeben. Empfangene Medien werden erst nach ausdrücklichem Speichern oder bei aktivierter Automatik lokal abgelegt. Automatik und Online-Anzeige sind anfangs aus. Lokal löschen entfernt keine Nachrichten oder bereits versandten Kopien.
- Im Bereich Freunde nach exaktem Minecraft-Namen oder UUID suchen. Anfragen annehmen oder ablehnen. Nur bestätigte Kontakte können Text, Fotos, Videos und Sprachnachrichten austauschen. Bestehende Handykontakte sind Suchvorschläge. Bestätigte Snap-Kontakte werden in das Handy übernommen. Eine Sperre gilt für Snap. Die unabhängigen alten Apps löschen dabei keine Kontakte.
- Chats bieten Antworten, Symbole, Zustell- und Lesestatus. Zum Melden eine Nachricht auswählen und im Profil den Grund eintragen. Der Betreiber muss die Meldungen bearbeiten. Blockieren stoppt gegenseitigen Zugriff und die Zustellung über Snap. Nach Entsperren ist erneut eine Bestätigung nötig. Nach erneuter Freundschaft wird die gespeicherte Historie wieder sichtbar.
- Das InvSee-Menü zeigt die Größe der Liste live von 50 bis 200 Prozent. Bei engen Platzverhältnissen verkürzt es die Darstellung wie im Inventar. Das eigene Inventar verwendet den eigenen Namen und zählt die Nebenhand mit. Die Versionshinweise zu 1.1.1 wurden aktualisiert.

## Mikrofon und Privatsphäre

Video startet stumm. Ton oder Mic an erfordert eine aktive, ungemutete Simple-Voice-Chat-Verbindung. Snap öffnet kein zweites Aufnahmegerät und schaltet das Mikrofon nie selbst ein. Bei Push-to-talk liefert Voice Chat nur bei betätigter Taste Sprachdaten. Das Plugin verarbeitet ausschließlich ausgehende ClientSoundEvent-Daten. Es ersetzt sie durch Stille und prüft das Ergebnis oder bricht die Übertragung des Pakets ab, bevor es die Kopie in den Clip übernimmt. Bei fehlenden Audiodaten oder fehlgeschlagener Trennung wird die Aufnahme verworfen. Die rote Anzeige markiert die Aufnahme. FaceTime und Snap-Aufnahme schließen sich aus. Nach Stopp oder Abbruch endet die Umleitung. Der bisherige Stummstatus bleibt unangetastet.

Die API-Version 2.6.27 ist eine optionale Compile-Abhängigkeit. Die Freigabe erfordert einen Hörtest mit zwei echten Clients für jeden eingesetzten Mod-Satz. Andere Programme, zusätzliche Mikrofon-Mods oder ein laut eingestellter Lautsprecher können die Privatsphäre beeinträchtigen. Bis zur Prüfung nur stumm testen. Dokumentation unter [ClientSoundEvent](https://voicechat.modrepo.de/de/maxhenkel/voicechat/api/events/ClientSoundEvent.html) und [VoicechatClientApi](https://voicechat.modrepo.de/de/maxhenkel/voicechat/api/VoicechatClientApi.html).

## Einen privaten Server einrichten

Snap verwendet die UUID des aktiven Minecraft-Kontos. Für die serverseitige Freigabe benötigt jede UUID ein eigenes Zugangstoken. Das bisherige Handy besitzt keine geeignete zentrale Anmeldung. Der Dienst ist für eine kleine geschlossene Gruppe mit vertrauenswürdigem Betreiber ausgelegt. Der Betreiber kann Inhalte lesen. TLS schützt den Transport, es gibt keine Ende-zu-Ende-Verschlüsselung. Der Dienst stellt keine öffentliche Medienadresse bereit.

1. Java ab Version 21 installieren. Den Server unter einem eigenen Systemkonto auf einem Datenträger mit Zugriffsschutz und Unterstützung für atomare Dateiumbenennungen starten. Das Datenverzeichnis darf niemals in einem Webverzeichnis liegen. Es darf immer nur ein Prozess darauf schreiben. Das mitgelieferte Snap-Server.jar enthält die Serverklassen und den JSON-Parser. Im Quellprojekt lässt es sich unter Linux mit einem JDK nachbauen.

```bash
umask 077
mkdir -p build/snap-server
src=src/main/java/de/testo/packmixer/phone
javac --release 21 --add-modules jdk.httpserver -d build/snap-server "$src/net/Json.java" "$src/snap/SnapHub.java"
jar --create --file Snap-Server.jar --main-class de.testo.packmixer.phone.snap.SnapHub -C build/snap-server .
```

2. Spieleridentität außerhalb von Snap verifizieren, etwa auf einem Minecraft-Server mit Online-Authentifizierung. Bei gestopptem Server pro Person einmal ausführen. UUID und Name durch die bestätigten Werte ersetzen.

```bash
umask 077
java --add-modules jdk.httpserver -jar Snap-Server.jar add daten UUID Name
```

Das Kommando zeigt das zufällige 256-Bit-Token einmal im Terminal. Nicht in Logs übernehmen oder öffentlich teilen. Privat an die betreffende Person übergeben. In keys.json wird nur der SHA-256-Prüfwert mit UUID und Name gespeichert. Für einen Austausch denselben Befehl für diese UUID erneut ausführen und neu starten. Zum Entziehen eines Zugangs den Dienst stoppen, keys.json sichern und den Eintrag dieser UUID entfernen. Die Historie bleibt im geschützten Speicher.

3. Nur auf dem Loopback-Interface starten. Für lokale Tests auf demselben Rechner genügt der folgende Aufruf.

```bash
java --add-modules jdk.httpserver -Dsnap.quotaMiB=256 -jar Snap-Server.jar daten 8765
```

4. Für andere Rechner einen eigenen Hostnamen auf den Server richten. Ausschließlich HTTPS mit gültigem Zertifikat verwenden. Den internen Port nicht freigeben. Ein Beispiel für Caddy mit automatischer Zertifikatsverwaltung folgt. Den Beispielhost ersetzen. Kein Logging von Headern oder Nachrichten aktivieren. Vor öffentlicher Erreichbarkeit Verbindungsgrenzen, Zeitlimits und Schutz gegen Anfragenfluten am Proxy konfigurieren. Der Client braucht Antworten mit Content-Length ohne Weiterleitung und ohne nachträgliche Kompression.

```caddyfile
snap.example.org {
    @snap {
        path /snap
        method POST
    }
    handle @snap {
        request_body {
            max_size 16MiB
        }
        reverse_proxy 127.0.0.1:8765
    }
    respond 404
}
```

5. Auf dem Spielrechner im Benutzerordner unter .testo-snap/UUID/ die Datei connection.json anlegen und nur dem eigenen Benutzer Lesezugriff geben. Unter Windows liegt sie in %USERPROFILE%\\.testo-snap\\UUID\\connection.json. UUID steht für die in Snap angezeigte Minecraft-UUID mit Bindestrichen. Andere Instanzen desselben Benutzers teilen diesen Speicher. Das Token ist ein Zugangsschlüssel. Nicht in ein Modpack, Repository, Support-Log oder Screenshot übernehmen.

```json
{"url":"https://snap.example.org/snap","token":"HIER_DEN_PRIVATEN_64_STELLIGEN_HEXWERT_EINTRAGEN"}
```

Für den lokalen Test ist ausschließlich http://127.0.0.1:8765/snap als unverschlüsseltes Ziel auf demselben Rechner vorgesehen. Nach Neustart des Clients mit demselben Minecraft-Konto verbindet sich Snap automatisch. Ein zweiter Rechner benötigt die eigene geschützte Zugangskonfiguration. Die Freunde und versandten Nachrichten samt abrufbaren Medien kommen vom Server. Lokale Entwürfe, Einstellungen und Favoriten werden nicht auf andere Rechner hochgeladen.

## Betrieb und Grenzen

- Der Server nutzt POST /snap mit X-Account, Bearer-Token und Base64-kodierten JSON-Metadaten in X-Snap. Der Body enthält gegebenenfalls das Medium. Jeder Abruf verlangt eine autorisierte Nachrichten-ID, eine aktuelle Freundschaft und die Beteiligung des Nutzers. Der Empfänger prüft Länge und SHA-256. Der Client fragt während der aktiven Handysitzung etwa alle 4,5 Sekunden nach neuen Daten. Für Offline-Zustellung muss der Server beim Senden erreichbar sein.
- Maximal 16 MiB pro Datei, lokal einstellbar von 4 bis 16 MiB. Das lokale Gesamtlimit ist einstellbar. Der Server bilanziert standardmäßig 256 MiB gesendete Medien pro Person, einstellbar von 16 bis 4096 MiB. Mehrfachversand zählt ins Sendelimit. Pro Konto sind 2000 gesendete und 2000 empfangene Nachrichten vorgesehen. 120 Anfragen, 45 Aktionen, 20 Suchen, 6 Freundschaftsanfragen und 4 Meldungen pro Minute bilden die jeweiligen Obergrenzen.
- Vor öffentlichem Betrieb ein Löschkonzept festlegen. Der Server löscht derzeit nichts automatisch. Nachts bei gestopptem Dienst das gesamte Verzeichnis verschlüsselt sichern und die Wiederherstellung getrennt testen. state.json enthält Kontakte, Nachrichten und reports mit Absender, Ziel, Zeit, Grund und optionaler Nachrichten-ID. Nur autorisierte Moderation darf darauf zugreifen. Meldungen regelmäßig prüfen, Zugriff bei Bedarf entziehen, Bearbeitung dokumentieren und erledigte Daten nach dem vereinbarten Zeitraum löschen. Vor dem Löschen von Medien prüfen, ob eine andere Nachricht denselben Hash verwendet.
- Für eine Rückkehr zur vorherigen Version den Client beenden, Test-JAR aus dem mods-Ordner nehmen und die gesicherte Version einsetzen. Snap-Dateien liegen separat. Alte Handydaten werden nicht migriert oder gelöscht. Hinzugefügte Kontakte bleiben im Handy gespeichert.
- Tests und Ausführung stehen in qa/README.md. Die Minecraft-Prüfung benötigt die Logmeldungen für die Full-HD-Aufnahme und SNAP PASS. Eine erfolgreiche Workflow-Anzeige allein reicht nicht aus. Noch manuell zu testen sind zwei vollständige Minecraft-Clients mit Mikrofon, der echte Serverwechsel bei laufender Aufnahme, verschiedene Launcher und das öffentliche TLS-Setup.
- Alle drei Testzweige verwenden intern 1.1.1. Kein öffentliches Update durchführen, bis jede Zielversion und der Datenschutz geprüft und die Veröffentlichung freigegeben sind. Ein bereits installiertes 1.1.1 erhält denselben Versionswert nicht erneut automatisch. Vor einer späteren Freigabe die Versionsnummer und die vom Updater erwarteten versionsspezifischen Dateinamen prüfen.
