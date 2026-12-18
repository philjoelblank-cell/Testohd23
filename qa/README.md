# Testo Styles · Handytests

Der Test verwendet drei temporäre Konten, eine lokale Nachrichtenvermittlung, einen stummen Audioadapter und UDP über Loopback. Er benutzt weder das Mikrofon noch die echten Kontakte.

Mit Java 21 oder neuer im Projektordner unter Bash ausführen.

```bash
mkdir -p build/phone-qa
javac -encoding UTF-8 -d build/phone-qa $(find src/main/java/de/testo/packmixer/phone -name '*.java' ! -path '*/phone/mc/*') qa/*.java
java -Djava.awt.headless=true -cp build/phone-qa de.testo.packmixer.phone.PhoneCheck
```

Ein optionales PNG mit 1920 × 1080 als Argument an PhoneCheck ergibt zusätzlich eine Galerieansicht aller drei Konten. Der Test zeichnet die Handyoberfläche mit Java2D. Die Minecraft-Bilder entstehen separat im Screenshot-Workflow auf dem Test-Branch. Im Kamera-Monitor wird zur Sichtprüfung die eigene Aufnahme als Gegenstelle angezeigt.
