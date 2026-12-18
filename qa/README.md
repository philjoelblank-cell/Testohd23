# Testo Styles · Handytests

Der Test verwendet drei temporäre Konten, eine lokale Nachrichtenvermittlung, einen stummen Audioadapter und UDP über Loopback. Er benutzt weder das Mikrofon noch die echten Kontakte.

Mit Java 21 oder neuer im Projektordner unter Bash ausführen.

```bash
mkdir -p build/phone-qa
javac -encoding UTF-8 -d build/phone-qa $(find src/main/java/de/testo/packmixer/phone -name '*.java' ! -path '*/phone/mc/*') qa/*.java
java -Djava.awt.headless=true -cp build/phone-qa de.testo.packmixer.phone.PhoneCheck
```

Ein optionales PNG mit 1920 × 1080 als Argument an PhoneCheck ergibt zusätzlich eine Galerieansicht aller drei Konten. Der Test zeichnet die Handyoberfläche mit Java2D. Die Minecraft-Bilder entstehen separat im Screenshot-Workflow auf dem Test-Branch. Im Kamera-Monitor wird zur Sichtprüfung die eigene Aufnahme als Gegenstelle angezeigt.

## Snap

Nach dem Kompilieren im selben Ordner ausführen.

```bash
java -Djava.awt.headless=true -cp build/phone-qa de.testo.packmixer.phone.snap.SnapCheck
java -Djava.awt.headless=true -cp build/phone-qa de.testo.packmixer.phone.ui.SnapEditCheck
```

Der erste Test startet zweimal einen lokalen Snap-Server und prüft drei Konten, gesperrte Zugriffe, Offline-Zustellung, Medien und künstliche PCM-Signale. Der zweite prüft die Bildbearbeitung und das Rückgängigmachen. Beide Tests brauchen weder einen produktiven Zugang noch ein Mikrofon. Der Minecraft-Test prüft zusätzlich die Übertragung an einen zweiten API-Client. Der Screenshot-Workflow fängt Abstürze zum Sichern der Diagnose ab. Deshalb immer das Log auf die beiden PASS-Meldungen und Fehler prüfen.
