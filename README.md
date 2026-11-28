# Poker Karten

Kleine Android-App: ein zufällig gemischter Poker-Kartenstapel (52 Karten + 2 Joker).
Zieh die oberste Karte mit dem Finger vom Stapel (oder tippe darauf) – sie fliegt auf den
Ablagestapel und wird aufgedeckt.

- **Mischen** mischt die Karten, die noch auf dem Stapel liegen.
- **Reset** legt alle 54 Karten zurück und mischt neu.

## Bauen

**Android Studio / Gradle:** Projekt öffnen bzw. `./gradlew assembleDebug`.

**Ohne Android SDK (Debian/Ubuntu):**

```sh
sudo apt-get install android-sdk-platform-23 aapt dalvik-exchange zipalign apksigner
./build-apk.sh   # -> build/poker-cards-debug.apk
```

Das Launcher-Icon wird mit `python3 tools/make_icons.py app/src/main/res` erzeugt (Pillow).
