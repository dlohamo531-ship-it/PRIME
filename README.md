# PRIME CLIENT 1.1.0 (Fabric, Minecraft 1.21.11)

## Jar bauen
Voraussetzung: JDK 21.

**Variante A – IntelliJ IDEA:** Ordner öffnen, Gradle-Import abwarten, dann Gradle-Task `build`.
**Variante B – Kommandozeile:** `gradle wrapper --gradle-version 9.2.1` (einmalig), dann `./gradlew build`.
**Variante C – GitHub:** Ordner in ein Repo pushen, der Workflow `.github/workflows/build.yml` baut die Jar
(Actions -> build -> Artifacts -> primeclient-jar).

Ergebnis: `build/libs/primeclient-1.1.0.jar` (die `-sources.jar` wird nicht benötigt).

## Installieren
Fabric Loader >= 0.18.1 + Fabric API für 1.21.11 installieren, Jar nach `.minecraft/mods/`.

## Benutzen
- **RightShift** öffnet das Menü (Kategorien, Module, Einstellungen). Tasten belegen: Taste im Menü anklicken, dann Taste drücken (Esc löscht).
- **Master-Schalter** (oben im Menü, Standardtaste END): schaltet ALLE Module aus bzw. wieder an. Die einzelnen Zustände bleiben erhalten. Die Taste ist im Menü änderbar.
- Module: AutoCrystal, MaceSwap, ElytraMaceSwap, StunSlam, AutoTotem, Sprint, Fullbright, PRIME Amethyst
- `/prime gui` öffnet das Menü auch per Befehl.
- `/prime configs`   Config-Verwaltung (Karten, Suche, Rechtsklick-Menü)
- `/prime overview`  gemeinsame Analyse-Übersicht im Chat
- Configs liegen in `.minecraft/config/primeclient/`
- HUD-Element: `hud.elements.amethyst` (PRIME AMETHYST)

## Falls der Build Fehler meldet
Versionen stehen in `gradle.properties`. Namen aus den Yarn-Mappings (z.B. `Click`, `KeyInput`,
`Matrix3x2fStack`-Aufrufe in `AmethystHudElement`) können sich je nach Yarn-Build unterscheiden.
