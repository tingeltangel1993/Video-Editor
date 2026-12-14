# Video Editor – Projektstatus

**Version:** 1.16.0 (Maske erstellen: Entwurf, Vorschau und Bestätigen)
**Stand:** 14.12.2026
**Plattform:** Android 8.0+ (minSdk 26, targetSdk 35) · Kotlin 2.1 · Jetpack Compose (Material 3) · Media3 1.6 · NDK 27 (whisper.cpp, LAME, ncnn + RIFE)

---

## Aktuelle Version 1.16.0 auf einen Blick

| | |
|---|---|
| **APK** | Vorab-Release **`build-172`** im Repository `tingeltangel1993/Video-Editor`, Datei **`VideoEditor-172.apk`** (Version 1.16.0) – <https://github.com/tingeltangel1993/Video-Editor/releases/download/build-172/VideoEditor-172.apk> |
| **Gebaut von** | CI-Lauf 172, Commit `7d33e52` |
| **Prüfsumme** | SHA-256 `8451f6f36d531e2a2b04b9d47557d75c0df6b6036d20f8e3d8f66af129863d17` (133066318 Byte) |
| **Paket** | `com.tingeltangel.videoeditor`, versionCode 28, versionName 1.16.0, minSdk 26, targetSdk 35, R8-verkleinert, ca. 133 MB (davon 56 MB KI-Modelle der Freistellung und die ONNX-Runtime-Bibliotheken für arm64 und x86_64) |
| **Signatur** | APK Signature Scheme v2, öffentlicher Vorschau-Schlüssel `keystore/preview.jks` (nicht für den Play Store); installiert sich als Update über alle 1.x-Versionen, Projekte bleiben erhalten |
| **Installationsprüfung** | In jedem CI-Lauf automatisch: `apksigner verify`, `adb install -r` → „Success“, Kaltstart der `MainActivity` ohne Absturz (`Release-Pruefung-<Nr>.txt`) |
| **Tests** | 273 Unit-Tests (JVM, davon 5 neu), 130 Screenshot-Zustände (Paparazzi), **116 von 116 Gerätetests bestanden** auf dem Emulator (Android 10, x86_64, nur CPU, Software-Grafik) – **nicht** auf dem Samsung Galaxy S23 Ultra |

**Version 1.15.0** (Automatisches Ausschneiden, KI) liegt als `VideoEditor-163.apk` im Vorab-Release `build-163`
(SHA-256 `a93218f4d84cbeb6ae8ea92a9ceeebf26c0ceae25ea2371b3ec99cedfebd6dae`).

**Version 1.14.0** (bildgenaue Vollbild-Steuerung) liegt als `VideoEditor-157.apk` im Vorab-Release `build-157`
(SHA-256 `985c755238204fa37fa4d23736d1ae142c05044717dad2920496a9274f9627b2`).
**Version 1.13.0** (Vollbild-Wiedergabe, erste Fassung) liegt als `VideoEditor-143.apk` im Vorab-Release `build-143`
(SHA-256 `1717bc4982aefea38eb29a40a05eb8d3348d5a5ea53c290504ee964656c2a09c`).
**Version 1.12.0** (bildgenaues Zeitlineal, Zoom-Schaltfläche) liegt als `VideoEditor-135.apk` im Vorab-Release `build-135`
(SHA-256 `835110b338a61792401558f904164498d91122f9c68d1298278c23abd1060c12`).
**Version 1.11.0** (Bildstabilisierung, Motion Tracking) liegt als `VideoEditor-132.apk` im Vorab-Release `build-132`
(SHA-256 `84d487b826ecbc74746ca4151591333a0bdf10e4f6bbc3d4918a81fec6cf7981`).
**Version 1.10.0** (Projekte duplizieren, Speichern-Animation) liegt als `VideoEditor-125.apk` im Vorab-Release `build-125`
(SHA-256 `168041ab6a1fbb64d92e5409a3895987ab69c90c7a05252fd314ad13afe628d8`).
**Version 1.9.0** (Tempo, KI-Frame-Interpolation) liegt als `VideoEditor-119.apk` im Vorab-Release `build-119`
(SHA-256 `45418a42b6edc69d048db9860dec8e86a8f9b68a6dd06d11cc204f724280af26`). **Bitte nicht mehr verwenden,
wenn KI-Zeitlupe genutzt wird:** In 1.9.0 konnte die App beim erneuten Öffnen eines Projekts mit
KI-Zeitlupe abstürzen (siehe „Behobener Fehler aus 1.9.0“ unten).
**Version 1.8.0** (Werkzeugleiste im Edits-Stil) liegt als `VideoEditor-112.apk` im Vorab-Release `build-112`
(SHA-256 `79e224551c7b8190ebb8f5395ea0ef91aac9f84ff9cd86d4e0768fdec4f17f14`).
**Version 1.7.0** (Masken) liegt als `VideoEditor-104.apk` im Vorab-Release `build-104`
(SHA-256 `ca015101a1b1779895703a0fb39b880a6933f20f2b8c7b70b975dac51b2a114d`).
**Version 1.6.0** (Texteditor, automatische Untertitel, Exportformate) liegt als `VideoEditor-101.apk` im Vorab-Release
`build-101` (SHA-256 `167edaf4d2e66b7c605bd97b3368ea0f09a76ce1a8058d1bdfbce475e3bede71`).
**Version 1.5.0** (Originalquelle, Speichern, Galerie-Import) liegt als `VideoEditor-94.apk` im Vorab-Release
`build-94` (SHA-256 `0d35bc8d2b10894b46b71e97b53c9943f61ce74b61b199da4c36d12dd8ddafcf`).
**Version 1.4.0** (Vorschau-Editor für Farbe und Effekte) liegt als `VideoEditor-87.apk` im Vorab-Release
`build-87` (SHA-256 `afce208cb680e2f9d8565ddd333d9a21c94804ec8d87effc5832d520492e61fd`).
**Version 1.3.0** (Startseite, Medienimport, Projekt-Vorschaubilder) liegt als `VideoEditor-84.apk` im
Vorab-Release `build-84` (SHA-256 `b68eed8da6755dd0a041b1f27decddfe5fbeda9bfc6b23e3a40cb4aee9cbf7a5`).
**Version 1.2.0** (SFX-Bibliothek) liegt als `VideoEditor-81.apk` im Vorab-Release `build-81`
(SHA-256 `b4826950bf929e2e1cb49af66b767f41c91a1a72c67af4e6101c4ee1bb3eb025`).
**Version 1.1.0** (Querformat-Schnittmodus) liegt als `VideoEditor-76.apk` im Vorab-Release `build-76`
(SHA-256 `d5cd002a60c7b20e09236ab9aac39e87845d93133a4977c0e02fd6067d23910d`).
**Version 1.0.0** liegt weiterhin als `VideoEditor-71.apk` im Vorab-Release `build-71`
(SHA-256 `60848738e113f11121d10f41588e12072f2aa64b13c4b076b75c56348ed4c3a5`). Ein endgültiges
GitHub-Release (`v1.0.0`, `v1.1.0`) konnte aus der Arbeitssitzung nicht angelegt werden (Releases und
Tags: 403). Die CI ist vorbereitet: Ein gepushter Tag `v<Version>` wiederholt alle Tests und
veröffentlicht bei Erfolg `VideoEditor-<Version>.apk` als „Latest release“.

**Wichtig:** Alle Geräte-Messungen stammen aus dem Android-Emulator (Software-Grafik SwiftShader,
nur Software-Encoder). Auf echter Hardware ist die App noch nicht gemessen worden – siehe
„Bekannte Einschränkungen“.

## Funktionsübersicht (Stand 1.16.0, tatsächlich geprüft)

✅ = funktioniert und ist durch automatische Tests auf dem Emulator belegt · ⚠️ = funktioniert mit
Einschränkung · ⛔ = nur als Platzhalter vorhanden (siehe unten)

| Bereich | Status | Was funktioniert | Belegt durch |
|---|---|---|---|
| **Maske erstellen: Entwurf, Vorschau, Bestätigen** | ✅ | Beim Bearbeiten vollständiges, unverändertes Originalbild mit Umriss und halbtransparenter Abdunklung; „Vorschau“ (Auge, An/Aus sichtbar) zeigt das echte Ergebnis mit Spuren darunter bzw. Schachbrett, beliebig oft umschaltbar; ✓ übernimmt (ein Rückgängig-Schritt), ✕ verwirft; Verlassen mit unbestätigten Änderungen fragt nach (weiter / verwerfen / übernehmen); bestätigte Maske bleibt bis dahin aktiv; Vorschau = Export (gemessen 100 %) auch für dynamische Masken | `MaskDraftTest`, `MaskDeviceTest`, `MaskUiTest`, Paparazzi |
| **Automatisches Ausschneiden (KI)** | ✅ ⚠️ | Personen, Köpfe, Tiere, Fahrzeuge, Gegenstände erkennen und einzeln anbieten oder per Tipp wählen; Maske je Bild über den ganzen Clip (YOLO11n-seg + MobileSAM auf dem Gerät, Verfolgung mit Aussehen, zeitliche Fortführung, Wiedererkennung nach Verdeckung); echte Transparenz über Spuren darunter; Kantenregler live; Pinselkorrektur mit Mitführen und Neuberechnung; Zoom; nicht destruktiv, gespeichert; Vorschau = Export. ⚠️ nur Emulator gemessen (≈ 2 s je Bild), S23 Ultra ungemessen; Kopf ohne Gesichtsmodell | `SegmentationTest`, `CutoutTest`, `CutoutDeviceTest`, `CutoutUiTest`, Paparazzi |
| **Bildstabilisierung** | ✅ | Bewegungsanalyse im Hintergrund (Shi-Tomasi-Merkmale, pyramidales Lucas-Kanade, robuste Ähnlichkeit per RANSAC), zeitliche Glättung des Kamerapfads mit Schutz gewollter Bewegungen, Erkennung von Verwacklung/Schwenk/Fahrt/plötzlicher Bewegung; Stärke 0/25/50/75/100 % und frei, Glättung, horizontal/vertikal/Rotation einzeln, automatischer gleichbleibender Bildausschnitt mit Zuschnitt-Grenze, manueller Zoom, Vorher/Nachher; Vorschau = Export | `StabilizationTest`, `MotionAnalysisTest`, `MotionDeviceTest`, `MotionUiTest`, Paparazzi |
| **Motion Tracking** | ✅ | Punkt, Objekt (Lage, Größe, Drehung) und Fläche (Planar, Homographie mit pixelgenauer Ausrichtung gegen Drift); vorwärts/rückwärts, Pause, Fortsetzen, Zurücksetzen, Bereich im Vorschaubild setzen und korrigieren, Verlust wird erkannt; mehrere Ergebnisse je Clip, im Projekt gespeichert | `MotionAnalysisTest`, `TrackingTest`, `MotionDeviceTest`, `MotionUiTest` |
| **An Tracking koppeln** | ✅ | Texte, Bilder und Videos folgen einem Tracking: nur Position, Position/Größe/Drehung oder volle Perspektive (Homographie je Bild, perspektivisch korrekt auf der GPU); Verdeckungsmasken des Clips (manuell, mit Keyframes, auch einem Tracking folgend) lassen Elemente hinter dem Vordergrund verschwinden; jederzeit lösen/ändern | `TrackingTest`, `MotionDeviceTest`, `MotionUiTest` |
| **Multitrack-Timeline** | ✅ | 4 Video- und 4 Audiospuren als Standard, beliebig erweiterbar, Spuren löschen/sperren/stumm/solo/ausblenden; Lineal, Playhead, Filmstreifen, Wellenformen, Zwei-Finger-Zoom, Scrollen, „Einpassen“ (jetzt auch für Projekte über 2 h) | `TimelineUiTest`, `MultitrackEngineDeviceTest`, `LongProjectUiTest` |
| **Vollbild-Wiedergabe** | ✅ | Vollbild-Knopf oben rechts im Vorschaufenster: das bearbeitete Video (alle Spuren, Texte, Effekte, LUTs, Übergänge, Keyframes, Tempo, Stabilisierung, Tracking – dieselbe GPU-Bildausgabe wie im Editor) randlos im Projektformat, Timeline ausgeblendet; Wiedergabe/Pause, **„‹ −“ / „+ ›“ genau ein Bild zurück/vor** (gedrückt halten wiederholt; während der Wiedergabe halten sie nur an), Schieberegler, Timecode und Bildnummer; Verlassen über ←, den Vollbild-Knopf oder die Zurück-Geste; Position bleibt synchron mit der Timeline. Jeder Bildschritt im Gerätetest am Bildschirm nachgelesen | `TimelineScaleTest`, `FrameAccurateFullscreenUiTest`, `PlayerFullscreenUiTest`, Paparazzi |
| **Bildgenaues Zeitlineal und Zoom-Schaltfläche** | ✅ | Ab etwa 140 % Zoom nummeriert das Lineal die Bilder jeder Sekunde nach der Projekt-Bildrate (bei 2500 % jedes einzelne Bild, z. B. 0–24 bei 25 fps, 0–59 bei 60 fps), Schrift und Abstand passen sich an, das Bild unter dem Abspielkopf ist hinterlegt; Zoom-Schaltfläche wechselt zwischen Gesamtansicht (Symbol: Pfeile nach innen = „maximal hineinzoomen“) und 2500 % (Symbol: Pfeile nach außen = „einpassen“), auch in der Einzelspur-Ansicht | `TimelineScaleTest`, `TimelineZoomUiTest`, `LongProjectUiTest` |
| **Mehrere Videospuren** | ✅ | Überlagerung auf beliebig vielen Spuren mit Transparenz, Transformation und Effekten; obere Spur liegt oben | `VideoEffectsDeviceTest`, `ExportDeviceTest` (3 Videospuren) |
| **Mehrere Audiospuren** | ✅ | Echte gleichzeitige Wiedergabe aller Spuren über einen Mixer, Lautstärke/Panorama/stumm/solo je Spur | `MultitrackEngineDeviceTest`, `LongProjectDeviceTest` (4 Spuren, 10 min) |
| **Schneidefunktionen** | ✅ | Auswahl/Mehrfachauswahl, Verschieben (auch spurübergreifend), Trimmen, Teilen, Löschen, Ripple-Löschen, Kopieren/Einfügen, Duplizieren, ±1 Bild, Verknüpfen/Lösen, Undo/Redo, Magnet – bildgenau | `ClipEditsTest` (24), `EditingUiTest`, `LongProjectUiTest` |
| **Querformat-Schnittmodus** | ✅ | Beim Drehen automatisch Vollbild: System-Leisten aus, Schnittfläche links, Vorschau ganz rechts. 9:16-Projekte: Vorschau über die volle Höhe; 16:9-Projekte: Vorschau oben rechts, Werkzeuge darunter. Bild immer im Projektformat. Manuell aus dem Hochformat startbar, „Vollbild beenden“ zurück. Position, Auswahl, Zoom, offene Bedienfelder und Bearbeitungen bleiben beim Drehen | `EditorLayoutTest`, `LandscapeModeUiTest` (Pixel 6, kleines Handy 640 × 360 dp, Tablet 1280 × 800 dp), Paparazzi |
| **Einzelspur-Vollbildmodus** | ✅ | Jede Spur einzeln groß, Zoom bis auf Einzelbilder, Bearbeiten wie in der Übersicht, fünf Wege zurück. Quer: Spur links, Vorschau rechts; hoch: Vorschau oben, Spur darunter (über 45 % der Höhe) | `FocusModeUiTest`, `LandscapeModeUiTest` |
| **SFX-Bibliothek** | ✅ | Projektübergreifende Soundeffekte: Import mehrerer WAV-, MP3-, AAC- und M4A-Dateien als Kopie in den App-Speicher (Original unverändert), dauerhaft gespeichert; umbenennen, Kategorien, Suche, Anhören/Pause, Wellenformen, Löschen ohne Schaden für Projekte; im Editor antippen → „Zur Timeline hinzufügen“ oder lange drücken und auf eine Audiospur ziehen; danach ein normaler Audioclip | `SoundEffectsTest`, `SfxRepositoryTest`, `SfxLibraryUiTest`, Paparazzi |
| **Audio-Engine** | ✅ | Eigener Audio-Thread, 48 kHz Float, 5-ms-Blöcke, Master-Bus, Limiter, Fades, Lautstärke-Keyframes, Audio als Master-Uhr | `AudioEngineDeviceTest`, `AudioUiTest`, `AudioMixerTest` |
| **Equalizer** | ✅ | Parametrischer 7-Band-EQ je Spur und im Master, ziehbare Kurve, Presets | `EffectsTest` (gemessener Frequenzgang = Kurve ± 0,3 dB) |
| **Audioeffekte** | ✅ | Compressor, Limiter, Noise Gate, Noise Reduction, Reverb, Delay, Distortion, Stereo Width, De-Esser; Ketten mit Reihenfolge und Bypass, Latenzausgleich | `EffectsTest`, `MixerEffectsTest`, `AudioEffectsDeviceTest` |
| **Videoeffekte** | ✅ | Gaussian/Motion Blur, Glow, Film Grain, Sharpen, Chromatic Aberration, RGB Split, Schwarz-Weiß, Sepia, Vignette; Transformation. Effekt anwenden oder seine Einstellungen öffnen → Vorschau-Editor | `VideoEffectsDeviceTest` (Pixelmessungen), `ColorUiTest`, `LookStudioUiTest` |
| **Farbkorrektur** | ✅ | Belichtung, Kontrast, Sättigung, Temperatur, Tönung, Farbton, Schatten/Lichter, Schärfe, Vignette, Farbräder, RGB-Kurven, LUT-Import (.cube); „Farbe“ öffnet den Vorschau-Editor | `ColorPipelineTest`, `VideoEffectsDeviceTest`, `ColorUiTest`, `LookStudioUiTest` |
| **Vorschau-Editor für Farbe und Effekte** | ✅ | Große Echtzeit-Vorschau des ausgewählten Clips, Aufteilung nach Projektformat (hoch: Vorschau oben; quer: Vorschau links in voller Höhe), Original / Bearbeitet / Vergleich mit verschiebbarer Linie, „Nur Clip“, Zurücksetzen je Regler, Clipwechsel, Abbrechen verwirft, Übernehmen speichert (ein Undo-Schritt), Entwurfsqualität beim Ziehen | `LookStudioTest`, `LookStudioUiTest`, `ColorUiTest`, Paparazzi |
| **Transitions** | ✅ | Cross Dissolve, Fade In/Out, Dip to Black/White, Wipe, Slide, Zoom, Blur; bildgenaue Dauer | `TransitionsTest`, `TransitionsDeviceTest`, `TransitionsUiTest` |
| **Keyframes** | ✅ | Position, Skalierung, Rotation, Transparenz, Effektintensität, Lautstärke; Linear/Ease In/Out/In-Out; setzen, verschieben, löschen, kopieren | `KeyframesTest`, `KeyframesDeviceTest`, `KeyframesUiTest` |
| **Videovorschau** | ⚠️ | GPU-Vorschau mit allen Ebenen, Effekten und Übergängen; höchstens 8 Video-Dekoder gleichzeitig. Auf dem Emulator bei mehreren Blur-Effekten in Full HD langsam (Bilder werden übersprungen, Ton läuft weiter) | `VideoEffectsDeviceTest`, `LongProjectDeviceTest` |
| **Audio-/Videosynchronisation** | ✅ | Vorschau: Bild folgt der Audio-Uhr (gemessen 0 bis −12 ms nach 5 min Wiedergabe); Export: Ton auf das Sample genau (−12 Samples bei 44,1 kHz, über 70 s ohne Drift) | `LongProjectDeviceTest`, `ExportDeviceTest` |
| **Export** | ⚠️ | Container und Audio-Export siehe oben; MP4, H.264 (H.265 wenn vorhanden), AAC, 1080p/4K/individuell, 16:9/9:16/1:1, 24–60 fps, Bitrate, Fortschritt, Restzeit, Abbruch, Mediathek, Vordergrund-Dienst; Abtastrate (44,1/48 kHz) und Mono/Stereo wählbar. **„Originalquelle“** übernimmt Auflösung, Seitenverhältnis, Bildrate, Codec, Videobitrate, Abtastrate, Kanäle und Audiobitrate aus der Datei des Hauptvideos (nächstbeste Einstellung mit Begründung) – der Export verwendet sie nachweislich. Auf dem Emulator nur H.264 bis 1080p | `ExportDeviceTest`, `ExportUiTest`, `ExportOriginalSourceUiTest`, `OriginalSourceTest`, `LongProjectDeviceTest` |
| **Werkzeugleiste (Edits-Stil)** | ✅ | **Eine** Leiste an fester Position unten (quer: senkrecht am Rand bzw. als Raster in der Werkzeugspalte), die der Auswahl der Timeline folgt und animiert wechselt – die alte blendet ganz aus, bevor die neue erscheint, nie zwei gleichzeitig. **Keine Auswahl:** Medien, Importieren, Text, Untertitel, Audio, Teilen, Löschen, (Einfügen), Vorschaubild. **Video-/Bildclip:** Schnitt, Audio, Text, Effekte, Keyframes, Farbe, Maske, Tempo. **Audioclip:** Schnitt, Lautstärke, Audioeffekte, Keyframes, Tempo (keine Farbe, keine Maske). **Textclip:** Text, Schnitt, Keyframes. Bedienfelder öffnen sich über der Leiste und schließen beim erneuten Antippen; ein nicht passendes Bedienfeld schließt sich beim Auswahlwechsel automatisch. „Text“ ohne Auswahl legt einen Text am Abspielkopf an, mit Videoclip einen Text über genau diesem Clip (ab dem Abspielkopf bzw. Clipanfang, höchstens 10 s) | `ToolbarUiTest` (Tests 1–8, hoch und quer), Paparazzi |
| **Tempo** | ✅ | Je Video- und Tonclip **10 % bis 400 %**, Standard 100 % (jeder neue Clip, bestehende Projekte unverändert). Stufen 10/20/25/33/50/75/100/125/150/200/300/400 %, 100 % hervorgehoben; stufenloser Regler (1 %) und Eingabefeld; „100 %“ setzt zurück; der Wert steht im Bedienfeld und auf dem Clip in der Timeline („50 % · Name“). Länge = Quelle ÷ Tempo (50 % → doppelt, 400 % → ein Viertel), bildgenau; spätere Clips der Spur und deren verknüpfter Ton rücken nach, nichts wird überschrieben. **Tonhöhe beibehalten** je Clip (WSOLA) oder Tonhöhe ändert sich mit (Varispeed). Wirkt in Vorschau (Bild und Ton), Timeline und Export; gespeichert im Projekt | `SpeedTest`, `TimeStretchTest`, `SpeedDeviceTest`, `InterpolationDeviceTest` (Synchronität), `SpeedUiTest` |
| **KI-Frame-Interpolation** | ⚠️ | Je Videoclip schaltbar („KI-Frame-Interpolation“ im Tempo-Bedienfeld, „KI“ auf dem Clip). Bei Zeitlupe berechnet **RIFE v4.6** (neuronales Netz für Zwischenbilder, über ncnn; GPU per Vulkan, sonst CPU) jedes fehlende Bild zur genauen Zeit zwischen zwei Quellbildern; Quellbilder bleiben unverändert, bei Szenenwechseln wird das nächste Quellbild gezeigt. Export rechnet jedes Bild in voller Qualität; die Vorschau rechnet im Hintergrund und speichert die Bilder zwischen. Auf dem Emulator gemessen: deutlich näher an der echten Bewegung als Bildwiederholung oder Überblenden; **auf dem S23 Ultra ungeprüft** (Einschränkungen siehe unten) | `InterpolationDeviceTest`, `InterpolationTimingTest`, `SpeedUiTest` |
| **Masken** | ✅ | Werkzeug **„Maske“** in der Clip-Werkzeugleiste, sobald ein Video- oder Bildclip ausgewählt ist. **Rechteck, Quadrat, Kreis, Ellipse** direkt in der Vorschau bearbeiten: verschieben, Größe (Eckgriffe, zwei Finger), Breite/Höhe getrennt (Seitengriffe → Kreis wird Ellipse), Drehung (Griff, zwei Finger), Verzerrung (Scherung), **jeden Kontrollpunkt einzeln** (Rechteck → unregelmäßiges Viereck), Punkte einfügen/löschen, Ecke/rund; duplizieren, löschen, Reihenfolge. **Freihand:** Pinsel, Radiergummi, Pinselgröße, letzten Strich zurück, alles löschen und neu zeichnen, nachträglich weiter malen oder als Ganzes verschieben/skalieren/drehen. **Kante:** weiche Kante (Übergangsbreite) und Kantenhärte stufenlos, Deckkraft, Umkehren. Bis zu 8 Masken je Clip (Hinzufügen/Abziehen/Schnittmenge). **Keyframes** für Position, Größe, Drehung, Form (Kontrollpunkte) und weiche Kante. Echte Alpha-Maske in der GPU-Pipeline – gleiche Berechnung in Vorschau und Export, gespeichert im Projekt | `MaskTest`, `MaskDeviceTest`, `MaskUiTest`, `FileProjectRepositoryTest`, Paparazzi |
| **Texteditor** | ✅ | Beliebig viele Textclips auf eigenen Textspuren (T1, T2 …) über allen Videospuren: anlegen, Text bearbeiten, verschieben, trimmen, teilen, löschen, Undo. Frei positionieren durch Ziehen im Vorschaubild oder per Regler; Größe, Schrift- und Hintergrundfarbe, Ausrichtung, fett/kursiv/unterstrichen, Deckkraft, Umrandung, Schatten, Zeilen- und Zeichenabstand, maximale Breite. Ein-/Ausblenden (Fade, Slide, Zoom, Schreibmaschine) und Keyframes für Position, Größe, Drehung und Deckkraft. Gleiche Darstellung in Vorschau und Export | `TextTest`, `TextDeviceTest`, `TextUiTest`, `FormatsExportDeviceTest`, Paparazzi |
| **Schriften** | ✅ | Arial (als metrisch gleiche Arimo), Roboto, Montserrat, Open Sans, Lato, Oswald, Bebas Neue, Poppins – mitgeliefert, Auswahl mit Live-Vorschau des eigenen Texts; eigene TTF/OTF-Dateien importierbar (Dateiprüfung) | `TextDeviceTest` |
| **Untertitel** | ✅ | Eigene, farblich abgesetzte Untertitelspur (S1, ganz oben); jeder Untertitel ein eigener Clip; Antippen öffnet das Bearbeitungsfenster: Text, Start/Ende, verschieben, teilen (an der Wortgrenze), mit dem nächsten zusammenfügen, löschen, manuell hinzufügen; globaler Untertitelstil (Schrift, Größe, Farbe, Box, Umrandung, Schatten, Position, Ausrichtung, Zeilenabstand) oder eigener Stil je Untertitel; SRT-Import und -Export; einbrennen oder nicht | `TextTest`, `TextUiTest`, `FormatsExportDeviceTest` |
| **Automatische Untertitel** | ⚠️ | „Automatische Untertitel“ erkennt Sprache **auf dem Gerät** mit whisper.cpp (Modelle tiny/base/small); Quelle: ganze Timeline, Auswahl oder eine Audiospur; Sprache automatisch (de/en geprüft) oder fest; Segmente mit Zeitstempeln landen auf der Untertitelspur. Läuft im Hintergrund mit Fortschritt und Abbrechen. Das Modell wird nur nach ausdrücklicher Zustimmung einmalig heruntergeladen (oder als Datei importiert); **Ton verlässt das Gerät nie**. Geschwindigkeit und Genauigkeit auf dem S23 ungeprüft | `SpeechDeviceTest`, `TextUiTest` |
| **Exportformate** | ⚠️ | Echte Container: **MP4** (H.264/H.265/AV1), **MOV** (H.264/H.265), **MKV** (H.264/H.265/AV1/VP9, eigener Matroska-Muxer), **WebM** (VP9 + Opus); angeboten wird nur, was der Encoder des Geräts kann. Auflösung, Bildrate, Bitrate, Seitenverhältnis und Audioeinstellungen bleiben. Auf dem Emulator nur H.264 vorhanden – WebM/VP9, H.265 und AV1 auf dem Gerät **ungeprüft** | `FormatsExportDeviceTest`, `MatroskaTest`, `ExportTest` |
| **Reiner Audio-Export** | ✅ | **MP3** (LAME, 128/192/256/320 kbit/s, Stereo/Mono, 44,1/48 kHz) und **WAV** (16 Bit, 24 Bit, 32 Bit Float; 44,1/48 kHz; Stereo/Mono) über denselben Mixer wie die Wiedergabe: alle aktiven Spuren mit Lautstärke, EQ, Effekten, Keyframes und Master; stumme Spuren fehlen; geht auch ohne Videospur | `FormatsExportDeviceTest` (WAV = Wiedergabe-Mix bitgleich) |
| **Speichern und Wiederherstellen** | ✅ | „Speichern“-Knopf mit Statuspunkt und Bestätigung; automatisch nach jeder Änderung, alle 20 s und beim Wechsel in den Hintergrund; sicheres Schreiben (Prüflesen, `fsync`, atomares Ersetzen, Sicherungskopie), beschädigte Datei → Sicherung; Abspielposition, Zoom, Auswahl und Modi werden mitgespeichert; „Weiter bearbeiten“ nach Absturz/Neustart; fehlende Mediendateien werden gemeldet und lassen sich neu zuordnen; verständliche Fehlermeldung mit erneutem Versuch | `FileProjectRepositoryTest`, `ProjectSaveUiTest` |
| **Projektverwaltung** | ✅ | Pop-up „Neues Projekt erstellen“ (leere Namen gesperrt, Abbrechen erstellt nichts); Projektkacheln mit dauerhaft gespeichertem Vorschaubild (erster Videoclip oder im Editor gewähltes Bild, sonst Platzhalter), Name, Format, letzter Bearbeitung und Dauer; öffnen, umbenennen, löschen, suchen, sortieren, Einstellungen; automatisches Speichern jeder Änderung (atomar, im Hintergrund gebündelt); alte Projektdateien bleiben lesbar | `ProjectStartTest`, `FileProjectRepositoryTest`, `HomeImportUiTest`, `LongProjectDeviceTest` |
| **Medienimport von der Startseite und aus der Galerie** | ✅ | „Videos importieren“ (Startseite) und „Importieren“ (Editor) bieten **Galerie** (`ACTION_GET_CONTENT` über die App-Auswahl: Samsung Galerie, Google Fotos …), **Fotoauswahl** (Android Photo Picker) und **Dateien** (`ACTION_OPEN_DOCUMENT`, auch Audio) – jeweils mit Mehrfachauswahl; im Editor direkt ins geöffnete Projekt und an die Timeline. „Teilen“ (`ACTION_SEND`, `ACTION_SEND_MULTIPLE`, auch `multipart/mixed`), „Bearbeiten in …“ (`ACTION_EDIT`) und „Öffnen mit“ übernehmen die Medien ohne zweite Auswahl; das gerade bearbeitete Projekt ist als Ziel vorgewählt | `ProjectStartTest`, `HomeImportUiTest`, `GalleryImportUiTest` |

### Nur als Platzhalter vorhanden (bewusst nicht entfernt, in der App mit „bald“ markiert)

| Funktion | Ort in der App | Verhalten |
|---|---|---|
| **Ersetzen** (Clip durch anderes Medium) | Kategorie „Schnitt“ | „bald“ |
| **Proxy-Medien** | Projekteinstellungen | Schalter deaktiviert, Untertitel „Noch nicht verfügbar“ |
| **Aufnahme (Voiceover)** | – | nicht vorhanden; die frühere tote Schaltfläche wurde aus dem Audio-Werkzeug entfernt, Ton kommt nur aus importierten Dateien |
| **Projekt duplizieren** | – | nicht vorhanden |

Im Qualitätscheck wurden außerdem 13 Werkzeugleisten-Einträge entfernt, die nie erreichbar waren,
weil ihre Kategorien (Audio, Effekte, Farbe, Keyframes) eigene Bedienfelder zeigen – die Funktionen
selbst (Lautstärke, EQ, Übergänge, Filter, Transformation, Farbräder, Kurven, LUTs, Weißabgleich,
Anpassungen) sind dort vollständig vorhanden. „Stabilisieren“ gab es nie als Funktion und steht
deshalb in den Einschränkungen.

## Qualitätscheck 1.0.0

### Gefundene und behobene Fehler

| # | Bereich | Fehler | Behebung |
|---|---|---|---|
| 1 | Videovorschau | Beim Springen durch lange Projekte wurde für jedes neue Video ein weiterer Hardware-Dekoder geöffnet, ohne Obergrenze – auf echten Geräten führt das nach wenigen Dutzend Sprüngen zu „Codec-Ressourcen erschöpft“ | höchstens 8 gleichzeitige Dekoder, der am längsten unbenutzte wird geschlossen (gemessen: nie mehr als 8 bei 60 Zufallssprüngen) |
| 2 | Projektverwaltung | Jede Reglerbewegung schrieb sofort das ganze Projekt im Haupt-Coroutine-Kontext, eingerückt und mit allen Standardwerten | Speichern im Hintergrund zusammengefasst (nur der neueste Stand wird geschrieben), kompaktes JSON ohne Standardwerte: 930 Clips = 194 KB, 16 ms |
| 3 | Export | Abtastrate (44,1/48 kHz) und Mono/Stereo aus den Projekteinstellungen wurden ignoriert, immer 48 kHz Stereo | Export mit Projekt-Abtastrate (Resampler) und Mono-Mix; AAC-Vorlauf in der neuen Rate ausgeglichen |
| 4 | Speicher | Der Audio-Cache (aufbereitetes PCM, 192 KB/s) wuchs unbegrenzt | Obergrenze 1 GiB, Kürzen auf 75 %, älteste unbenutzte Dateien zuerst, benutzte nie |
| 5 | Speicher | Abgebrochene/abgestürzte Exporte hinterließen Zwischendateien im Cache | werden beim Start der Export-Engine gelöscht |
| 6 | Timeline | „Einpassen“ konnte Projekte über ca. 6 min nicht ganz zeigen (Zoom-Untergrenze 1 dp/s) | Untergrenze 0,04 dp/s, Lineal-Teilung bis 2 h |
| 7 | Rendering | Die Übergänge einer Spur wurden in jedem Bild neu berechnet, quadratisch in der Clipanzahl: **10 ms je Bild** bei 240 Clips auf V1 – Vorschau, Export und Timeline-Zeichnung bremsten sich dadurch in langen Projekten selbst aus | Berechnung linear und je (unveränderlicher) Spur zwischengespeichert: 7,9 µs je Bild, über 1000× schneller |
| 8 | Touch-Bedienung | Bei kleinem Zoom wurden die Übergangsmarken auf Mindestbreite (22 dp) vergrößert und bedeckten in langen Projekten die ganze Videospur – Clips ließen sich nicht mehr antippen, ein Tipp wählte stattdessen einen Übergang | Marken erscheinen nur, wenn die beteiligten Clips mindestens doppelt so breit sind; Zoomanzeige „<1 %“ statt „0 %“ |
| 9 | Bedienung | Tote Schaltflächen in der Werkzeugleiste (siehe oben), irreführende Texte bei fehlender GPU-Vorschau und Proxy-Medien, Startseite zeigte fest „PREVIEW 0.1“ | entfernt bzw. klar beschriftet; die Startseite zeigt die installierte Version |

### Messungen mit langen Projekten (Emulator, Android 10)

Testprojekt: **10 Minuten, 8 Spuren, 930 Clips** – V1 abwechselnd Video (3 s) und Foto (2 s) mit
Überblendungen und Farbkorrektur, V2 Logos mit Keyframes und Glow, V3 Bild mit Wipe, V4 Video jede
Minute, A1–A4 Töne in 4-s-Clips (A1 mit Lautstärke-Keyframes, A2 mit EQ und Compressor, A3 Panorama).

| Messung | Ergebnis |
|---|---|
| Speichern / Laden | 16 ms (194 KB) / 67 ms, verlustfrei |
| Ebenenplanung je Bild | 7,9 µs (vor der Korrektur 10 119 µs) |
| Mischplan für 600 Tonclips | 0,1 ms |
| Echtzeit-Wiedergabe ab 4:59 über Clipgrenzen | Uhr-Verhältnis 1,001, Bild – Ton 0 ms, alle vier Spuren hörbar, 0 Aussetzer, stoppt genau bei 10:00 |
| 60 Zufallssprünge in der Vorschau | Median 177 ms, 90 % 289 ms, max. 866 ms; höchstens 8 Dekoder; Speicher (PSS) 230 → 232 MB, Java-Heap 13 → 14 MB |
| Export 70 s mit 92 Clips (320 × 180, 25 fps) | 1 750 Bilder in 12 s; Schnitte bei 5/35/65 s bildgenau; Ton 44,1 kHz Mono, Einsatz konstant −12 Samples (0,27 ms), keine Drift |
| Oberfläche mit 900 Clips | Editor offen nach 348 ms (PSS 234 MB), 3 s Wiedergabe = 2,83 s Fortschritt, „Einpassen“ 582 ms, 6× Wischen 1 098 ms, Sprung per Lineal genau auf 5:00, Wiedergabe, Clip wählen, Teilen und Rückgängig fehlerfrei (V1: 240 → 241 → 240 Clips) |

---

## 1. Ausbaustufen

| Version | Inhalt |
|---|---|
| 0.1.0 | Grundgerüst: modulare Architektur, Dark-Mode-Oberfläche, Projekte, Schnittoberfläche (Hoch/Quer), Timeline, Werkzeugleiste, Einstellungen |
| 0.2.0 | Medienmanagement: Import über den Dateimanager, Medienpool mit Vorschaubildern und Dateiinformationen, Player mit Ton und Vollbild, Medien zur Timeline hinzufügen, Gerätetests auf dem Emulator |
| 0.3.0 | Multitrack-Timeline: 4 Video- und 4 Audiospuren, beliebig erweiterbar; Clips überlagern sich auf verschiedenen Spuren; echte gleichzeitige Mehrspur-Audiowiedergabe; Touch-Timeline mit Scrollen, Zoom, Lineal, Playhead, Filmstreifen und Wellenformen |
| 0.4.0 | Schnittfunktionen: Auswahl und Mehrfachauswahl, Verschieben (auch auf andere Spuren, ganze Gruppen), Trimmen an Griffen, Teilen, Löschen, Ripple-Löschen, Kopieren/Einfügen, Duplizieren, Undo/Redo, magnetisches Einrasten, bildgenaues Verschieben, Bild und Ton getrennt oder verknüpft bearbeiten – alles framegenau |
| 0.5.0 | Einzelspur-Ansicht: jede Video- und Audiospur einzeln vergrößert über die volle Breite – große Filmstreifen/Wellenformen, Zoom bis auf Einzelbilder, Positionsanzeige als Timecode, Auswahl, Verschieben (auch ±1/±10 Bilder), Trimmen, Schneiden; fünf Wege zurück zur Übersicht ohne Datenverlust |
| 0.6.0 | Professionelle Audio-Engine: Echtzeit-Mixer (eigener Audio-Thread, 5-ms-Blöcke, ein Low-Latency-Ausgang) mit Master-Bus und Limiter; Clip-Lautstärke, Lautstärke-Keyframes, Fade In/Out, Spur-Lautstärke, Panorama, stumm, solo; Audio als Master-Uhr für das Bild; Mixer mit Pegelanzeigen; samplegenaue Verarbeitung |
| 0.7.0 | Professionelle Audiobearbeitung: grafischer parametrischer Equalizer je Audiospur (Low/High Cut, Low/High Shelf, drei parametrische Mitten, Frequenz/Gain/Q, ziehbare EQ-Kurve, Presets); Compressor, Limiter, Noise Gate, Noise Reduction, Reverb, Delay, Distortion, Stereo Width, De-Esser; beliebig viele Effekte je Spur in änderbarer Reihenfolge; Master-Kette mit EQ, Compressor und Limiter; alles in Echtzeit im Mixer, mit Latenzausgleich |
| 0.8.0 | Videoeffekt- und Farbkorrektur-Engine (GPU): je Clip Belichtung, Helligkeit, Kontrast, Sättigung, Farbtemperatur, Tönung, Farbton, Schatten, Lichter, Schärfe, Vignette, Transparenz, Rotation, Skalierung, Position; Effekte Gaussian Blur, Motion Blur, Glow, Film Grain, Sharpen, Chromatic Aberration, RGB Split, Schwarz-Weiß, Sepia; Farbräder, RGB-Kurven, LUT-Import (.cube) mit Intensität; erweiterbare Farb-Pipeline; OpenGL-ES-3-Vorschau mit Video-Dekodierung direkt in GPU-Texturen und echter Ebenen-Komposition |
| 0.9.0 | Übergangssystem: Cross Dissolve, Fade In, Fade Out, Dip to Black, Dip to White, Wipe, Slide, Zoom, Blur; Dauer je Übergang bildgenau; Schnittübergänge mit Handles und Randübergänge über die Spuren darunter; Marken in der Timeline; Übergangsbibliothek; GPU-Darstellung in der Vorschau, Bildplanung für den Export |
| 0.10.0 | Keyframe-System: Position, Skalierung, Rotation, Transparenz, Effektintensität (je Videoeffekt) und Lautstärke animierbar; Keyframes setzen, verschieben (bildgenau, auch mehrere), löschen, kopieren/einfügen (auch in andere Clips); Linear, Ease In, Ease Out, Ease In/Out; Keyframe-Editor mit Spuren und Kurvenansicht, Werte-Regler mit Auto-Keyframe, Rauten in der Timeline; eine Auswertung für Vorschau, Offline-Rendering und Audiomix |
| 0.11.0 | Export-Engine: MP4 mit H.264 oder H.265 (sofern das Gerät es kann) und AAC mit einstellbarer Bitrate; 1080p, 4K und individuelle Auflösungen; 16:9, 9:16, 1:1; 24/25/30/50/60 fps; alle Video- und Audiospuren mit Überlagerungen, Übergängen, Farbe, Effekten, Keyframes, Audioeffekten und Lautstärkeverläufen – über dieselbe GPU-Bildberechnung und denselben Mixer wie die Vorschau; Fortschritt mit Restzeit, Abbrechen, Speicherung in der Mediathek, Fehlerbehandlung, Hardware-Encoder bevorzugt, Vordergrund-Dienst mit Benachrichtigung |
| 1.0.0 | Qualitätscheck und erste Release-Version: Prüfung aller Bereiche, 9 behobene Fehler (Dekoder-Obergrenze, Speichern im Hintergrund, Projekt-Audio im Export, Cache-Pflege, „Einpassen“ für lange Projekte, Übergangsberechnung über 1000× schneller, antippbare Clips bei kleinem Zoom, tote Schaltflächen, Versionsanzeige), Stresstests mit 10-Minuten-Projekten auf 8 Spuren, automatische Prüfung von Signatur, Installation und Start der Release-APK |
| 1.1.0 | Querformat-Schnittmodus: automatisches Vollbild beim Drehen, Schnittfläche links und Vorschau rechts (Hochkant-Projekte über die volle Höhe, Querformat-Projekte kompakt oben mit Werkzeugen darunter), Einzelspur quer (Spur links, Vorschau rechts) und hoch (Vorschau oben, Spur groß), manuelles Vollbild auch bei gesperrter Drehung, Zustand bleibt beim Drehen erhalten; Vorschau ohne schwarze Zwischenbilder beim Öffnen neuer Clips; Screenshot-Tests laufen wieder |
| 1.2.0 | SFX-Bibliothek: projektübergreifende Soundeffekte – Import mehrerer WAV/MP3/AAC/M4A-Dateien als Kopie in den App-Speicher, dauerhaft gespeichert; umbenennen, Kategorien, Suche, Anhören/Pause, Wellenformen; im Editor antippen („Zur Timeline hinzufügen“) oder auf eine Audiospur ziehen; Löschen bewahrt die Dateien, die Projekte noch verwenden; Aufräumen beim App-Start |
| 1.3.0 | Startseite und Projektverwaltung: „Videos importieren“ (Dateiauswahl mit Mehrfachauswahl für Videos, Bilder, Audio), Teilen aus der Galerie (ein und mehrere Medien) mit Ziel neues oder vorhandenes Projekt, Kopie bei nur vorübergehender Freigabe, Pop-up „Neues Projekt erstellen“ ohne leere Namen, dauerhaft gespeicherte Projekt-Vorschaubilder (erster Videoclip oder gewähltes Bild), Umbenennen und Löschen über das Kachelmenü |
| 1.4.0 | Vorschau-Editor für Farbe und Effekte: Farbe öffnen, Effekt anwenden oder seine Einstellungen öffnen zeigt automatisch eine große Vorschau des ausgewählten Clips mit den Reglern darunter (hoch) bzw. daneben (quer), Aufteilung nach Projektformat; jede Reglerbewegung sofort sichtbar, dabei Entwurfsqualität (halbe Auflösung) nur in der Bildschirmvorschau; Original, Bearbeitet, Vorher/Nachher-Vergleich; Zurücksetzen je Einstellung; Clipwechsel; Abbrechen und Übernehmen (ein Undo-Schritt) |
| 1.5.0 | Export „Originalquelle“ (Parameter der Quelldatei des Hauptvideos übernehmen, nächstbeste Einstellung transparent, im Export wirksam), **zuverlässiges Speichern** (Knopf, Intervall und Hintergrund, sicheres Schreiben mit Sicherung, gespeicherte Ansicht, „Weiter bearbeiten“ nach Absturz, fehlende Medien neu zuordnen), **Import über die Galerie** (Galerie-App, Fotoauswahl, Dateien, Import im Editor, „Bearbeiten in …“, Ziel beim Teilen vorgewählt) |
| 1.6.0 | **Texteditor** (Textspuren, Formatierung, acht Schriften plus eigene, Animationen, Keyframes, Ziehen im Bild), **Untertitel** (eigene Spur, Bearbeitungsfenster, globaler Stil, SRT, Einbrennen), **automatische Untertitel** (whisper.cpp auf dem Gerät, Download nur nach Zustimmung), **Exportformate** MP4/MOV/MKV/WebM mit H.264/H.265/AV1/VP9 und **reiner Audio-Export** MP3/WAV |
| 1.7.0 | **Masken**: Rechteck, Quadrat, Kreis, Ellipse und Freihand (Pinsel/Radierer) je Clip, direkt in der Vorschau bearbeitbar (Lage, Größe, Breite/Höhe, Drehung, Verzerrung, einzelne Kontrollpunkte), weiche Kante und Kantenhärte, Deckkraft, Umkehren, mehrere Masken (Hinzufügen/Abziehen/Schnittmenge), Keyframes für Position, Größe, Drehung, Form und weiche Kante; echte Alpha-Maske auf der GPU in Vorschau und Export |
| **1.8.0** | **Kontextabhängige Werkzeugleiste** im Stil von Instagram „Edits“: eine Leiste statt zwei Menüreihen, die je nach Auswahl (keine, Video, Audio, Text) animiert an derselben Stelle wechselt; „Text“ in beiden Varianten; Schnittwerkzeuge als flache Reihe. **Tempo** je Clip (0,25×–4×) mit Tonhöhenerhalt (WSOLA) oder Varispeed, in Vorschau und Export |
| **1.9.0** | **Tempo** überarbeitet (10–400 %, zwölf Stufen, Eingabefeld, Zurücksetzen, genaue Werte, verknüpfte Partner rücken mit) und **KI-Frame-Interpolation** für Zeitlupe (RIFE v4.6 über ncnn, Vulkan-GPU oder CPU, Szenenwechsel-Erkennung, Vorschau-Zwischenspeicher, voller Exportqualität) |
| **1.10.0** | Projekte duplizieren, Speichern-Animation |
| **1.11.0** | **Bildstabilisierung** und **Motion Tracking** (Punkt, Objekt, Fläche/Perspektive), Kopplung von Texten und Grafiken, Verdeckungsmasken |
| **1.12.0** | **Bildgenaues Zeitlineal** (Nummerierung der Bilder nach Projekt-Bildrate, Schritte und Schrift passen sich dem Zoom an, Bild unter dem Abspielkopf hinterlegt) und **Zoom-Schaltfläche** Gesamtansicht ↔ 2500 % mit wechselndem Symbol |
| **1.13.0** | **Vollbild-Wiedergabe** aus dem Vorschaufenster: randlos im Projektformat, „−“/„+“ für Bild-für-Bild (auch gedrückt halten), Wiedergabe, Schieberegler, Timecode und Bildnummer |
| **1.14.0** | **Bildgenaue Vollbild-Steuerung**: Schritte in ganzzahligen Bildindizes zwischen Bild 0 und letztem Bild, Anhalten genau auf einem Bild, „‹ −“/„+ ›“, Verlassen über den Vollbild-Knopf; jeder Schritt im Gerätetest am Bildschirm nachgelesen (Testvideo mit Bildnummer als Blockcode) |

## 2. Was funktioniert

### Maske erstellen: Entwurf, Vorschau und Bestätigen (neu in 1.16.0)

**Bedienung.** Clip wählen → „Maske“. Oben im Bedienfeld liegen drei feste Knöpfe:
**Vorschau** (Auge, Umschalter mit sichtbarem An/Aus-Zustand: hervorgehoben + offenes Auge bzw.
durchgestrichenes Auge), **✕** (Abbrechen) und **✓** (Übernehmen, gefüllter Akzentknopf). Unten
links im Vorschaubild zeigt ein Kennzeichen den Modus („Bearbeiten“ / „Vorschau“, überblendet beim
Wechsel). Die Knöpfe liegen im Bedienfeld, das Vorschaubild wird dadurch nicht kleiner.

- **Bearbeiten (Modus A):** Die Vorschau zeigt den Clip **vollständig und unverändert** – das
  Originalbild im eigenen Seitenverhältnis eingepasst, ohne Lage/Größe/Drehung, Farbe, Effekte,
  Freistellung und ohne andere Bild-/Textspuren darüber oder darunter (`MaskDrafts.editView`). Die
  Masken liegen als Umriss mit Griffen und als halbtransparente Abdunklung (50 %) der Bereiche darüber,
  die sie ausblenden würden; verrechnet wie in der Bildberechnung (Reihenfolge, Hinzufügen/Abziehen/
  Schnittmenge, Umkehren, Deckkraft, Pinsel/Radierer). Umriss und Gesten beziehen sich auf genau diese
  eingepasste Darstellung, daher bei jeder Bildschirmgröße und jedem Zoom richtig platziert.
- **Vorschau (Modus B):** Die Vorschau zeigt das Projekt mit dem Entwurf
  (`MaskDrafts.apply`) – über **dieselbe Masken-Pipeline wie Wiedergabe und Export** (GPU, weiche
  Kante, Keyframes je Bild). Außerhalb der Maske ist der Clip durchsichtig: Spuren darunter scheinen
  durch, wo keine liegen, erscheint ein Schachbrett (nur in dieser Vorschau). Beliebig oft
  umschaltbar; der Entwurf bleibt dabei unverändert.
- **Übernehmen (✓):** Erst jetzt kommen Masken und Masken-Keyframes des Entwurfs in den Clip – als
  ein Rückgängig-Schritt; danach wirken sie in der normalen Vorschau, beim Speichern und im Export.
  Nicht destruktiv: das Originalmaterial bleibt unverändert, die Maske jederzeit wieder bearbeitbar.
- **Abbrechen (✕) und Verlassen:** ✕ verwirft den Entwurf. Wer die Maskenbearbeitung mit
  unbestätigten Änderungen verlässt (anderes Werkzeug, anderer Clip, Auswahl aufheben, Zurück),
  bekommt die Rückfrage „Maske nicht übernommen“ mit **Weiter bearbeiten / Verwerfen / Übernehmen**.
  Eine bereits bestätigte Maske bleibt aktiv, bis eine neue Bearbeitung übernommen wird; Abbrechen
  löscht sie nie. Weder das Öffnen der Vorschau noch das Zeichnen aktiviert eine Maske.
- Rückgängig/Wiederholen wirkt während der Bearbeitung auf den Entwurf.

**Technik.** `MaskDraft` (core:model) hält Masken und Masken-Keyframes eines Clips getrennt vom
Projekt; `MaskEditState` (Editor) den bestätigten Ausgangsstand, den Entwurf, den Modus und die
Rückfrage. Alle Maskenwerkzeuge ändern nur den Entwurf; das Projekt (und damit Speichern, Export,
normale Vorschau) behält die bestätigte Maske. Vorschau und Übernehmen benutzen dieselbe Abbildung
`MaskDrafts.applyTo` – die Vorschau zeigt genau den Clip, der nach dem Häkchen im Projekt steht, daher
können Vorschau und Export nicht voneinander abweichen. Dynamische Masken (Keyframes für Lage, Größe,
Drehung, Form, Kante …) werden in der Vorschau wie im Export je Bild ausgewertet.

**Tests.** `MaskDraftTest` (5, JVM): Entwurf ↔ Clip ohne Nebenwirkungen auf Look und übrige Keyframes,
Entwurfsänderungen berühren das Projekt nie vor dem Übernehmen, vorhandene Maske bleibt aktiv während
eine neue entworfen wird, Vorschau und bestätigter Clip bei animierten Masken in jedem Bild gleich,
Originalansicht zeigt den ganzen unveränderten Clip allein. `MaskDeviceTest.draftPreviewEqualsConfirmedProjectAndExport`:
Vorschau des Entwurfs = bestätigtes, gespeichertes und neu geladenes Projekt = Export, auch mit
dynamischer Maske. `MaskUiTest` (2 Tests, per Touch, mit echten Bildschirmfotos ausgewertet): alle 11
Prüfpunkte der Vorgabe – Öffnen und Zeichnen mit vollständigem Original (gemessen ohne Umriss/Griffe:
mindestens 97 % des Ausgangsbilds als Original zu sehen, Spur darunter verborgen), Vorschau zeigt nur
den maskierten Bereich mit der Spur darunter bzw. Schachbrett, mehrfaches Umschalten ohne Verlust,
Häkchen übernimmt, Verlassen ohne Bestätigung (Rückfrage: weiter, verwerfen, übernehmen), vorhandene
Maske bleibt bis zur Bestätigung aktiv, dynamische Maske wandert über 1 s / 2,5 s / 4 s mit,
Speichern und erneutes Öffnen. Paparazzi: Entwurf und Vorschau.

**Gemessen (Emulator, Lauf 172).** Bearbeiten: sichtbares Original (ohne Umriss/Griffe gerechnet)
0,970 ohne Maske und 0,948–0,953 mit gezeichneter Maske gegenüber 0,981 im Ausgangsbild – der Rest sind
Kantenglättung von Umriss/Griffen und Bildbeschriftungen; außerhalb der Maske ist das Original auf 50 %
abgedunkelt zu sehen, die Spur darunter nicht. Vorschau: Rechteck 0,37 der Fläche rot, außen Blau der
Spur darunter (Farbton 0,56) bzw. Schachbrett (0,48). Dynamische Maske: Schwerpunkt x 0,51 → 0,42 → 0,32
bei 1 s / 2,5 s / 4 s. Export des bestätigten Projekts = Maskenvorschau zu **100,00 %** (3 Zeitpunkte).

*Hinweis zur Prüfung:* Die ersten Fassungen des UI-Tests zählten den gewollten Umriss und die
Bildbeschriftungen als „verdecktes Originalbild“ und maßen teils, während noch eine Meldung über der
Vorschau lag (Läufe 164–171). Die Prüfungen messen jetzt das Originalbild ohne Umriss/Griffe, warten
Meldungen ab und haben aus den Bildschirmfotos nachgemessene Toleranzen. In Lauf 171 schlug einmalig
der Bildgenauigkeits-Test von 1.14.0 fehl, während der Emulator-Host stockte (jeder Bildschritt
4,6–5,2 s statt höchstens 0,47 s); vorher und danach bestanden.

### Automatisches Ausschneiden – KI-Freistellung (neu in 1.15.0)

**Bedienung.** Videoclip wählen → Werkzeugleiste **„KI-Ausschneiden“** (eigenes Symbol: Person mit
gestricheltem Umriss und KI-Funken, im Bedienfeld zusätzlich das Kennzeichen „KI“). Beim Öffnen wird
das Bild am Abspielkopf durchsucht; jedes erkannte Objekt wird einzeln angeboten, nach Art gruppiert
(Personen, Köpfe, Tiere, Fahrzeuge, Gegenstände) und im Vorschaubild gestrichelt umrahmt – drei
Personen ergeben drei Einträge. Alternativ auf ein beliebiges Objekt im Vorschaubild tippen. Danach
werden die Masken für den ganzen Clip berechnet (Fortschritt, Zeit je Bild, Restzeit, Live-Vorschau
der zuletzt berechneten Maske auf Schachbrett, „Anhalten“, später „Fortsetzen“). Weiteres: Freistellung
ein/aus, „Neu wählen“, „Entfernen“, sechs Kantenregler, Pinsel +/− mit Größe und Reichweite,
„Korrekturen verwerfen“, Zoom 1×/2×/4× und mit zwei Fingern. Solange das Bedienfeld offen ist, zeigt
die Vorschau durchsichtige Bereiche als Schachbrett (nur Vorschau; der Export rendert die Spuren
darunter bzw. Schwarz, wo keine Spur liegt).

**Modelle (auf dem Gerät, offline, keine Cloud).**
- **YOLO11n-seg** (Ultralytics, AGPL-3.0), 80 COCO-Klassen, Eingang 640×640: Kandidaten und je Bild
  die Rahmen für die Verfolgung. Klassen → Kategorien: Person; Tiere (Vogel … Giraffe); Fahrzeuge
  (Fahrrad … Boot); alle übrigen Klassen als Gegenstände; per Tipp gewählte Objekte ohne passende
  Klasse als „Auswahl“.
- **MobileSAM** (Apache-2.0; TinyViT-Encoder + Decoder von Segment Anything), Eingang 1024×1024:
  die eigentliche Maske, aus Rahmen, Punkten und der Maske des vorigen Bilds.
- Alle drei Modelle in **voller Genauigkeit (fp32)**, zusammen 56 MB. Eine int8-Fassung wurde geprüft
  und verworfen: IoU gegenüber fp32 teils nur 0,54 (sichtbar ausgefranste Masken) und auf x86 sogar
  langsamer. Die ONNX-Dateien erzeugt `.github/workflows/ai-models.yml` aus den offiziellen Gewichten
  (Release `ai-models-1`); die CI lädt sie vor jedem Build mit fest eingetragenen SHA-256-Prüfsummen
  (`tools/fetch_ai_models.sh`) in die App.
- **Laufzeit:** ONNX Runtime Mobile 1.27 (`onnxruntime-android`), CPU mit dem XNNPACK-Ausführungs-
  anbieter (ARM-NEON bzw. x86-SIMD, bis 4 Threads), Rückfall auf die Standard-CPU-Ausführung.
- **Untersucht und nicht gewählt:** TFLite/LiteRT mit GPU-Delegate und MediaPipe (dort gibt es nur
  Personen-/Selfie-Segmentierung bzw. den „Interactive Segmenter“ für Einzelbilder – keine
  Video-Objektsegmentierung mit Verfolgung; die SAM-Encoder-Operationen laufen im GPU-Delegate nur
  teilweise); NNAPI (ab Android 15 abgekündigt); Qualcomm QNN/NPU (bräuchte quantisierte int8-Modelle – genau die sichtbar
  schlechtere Qualität). Schwächere Leichtmodelle (z. B. reine Personen-Segmentierer) wurden wegen
  der Qualitätsvorgabe nicht verwendet.

**Verfahren je Quellbild** (`CutoutAnalyzer`, eigener Thread mit eigenem GL-Kontext und Hardware-
Dekoder, Rechenkern in `core:motion/Segmentation.kt`, reines Kotlin mit Unit-Tests):
1. Bild dekodieren, auf der GPU auf ≤ 640 px verkleinern, Objekterkennung.
2. **Verfolgung** (`CutoutTracker`): Vorhersage aus der Bewegung, Zuordnung zu den Erkennungen
   derselben Klasse nach Überlappung, Abstand, Größe und **Aussehen** (HSV-Farbverteilung des
   Objekts, Bhattacharyya-Abstand) – so springt die Auswahl bei mehreren Personen nicht auf eine
   andere. Ist das Objekt verdeckt, wird die Vorhersage bis 15 Bilder fortgeschrieben; danach wird es
   nur wieder aufgenommen, wenn eine Erkennung ähnlich aussieht (**Wiedererkennung nach Verdeckung**).
3. **Segmentierung im Ausschnitt:** Rahmen + 35 % Rand werden aus dem Originalbild in **voller
   Quellauflösung** auf der GPU ausgelesen (längste Seite 1024 px ins Modell) – das Objekt wird groß
   gesehen, Kanten bleiben fein. Als Hinweise gehen Rahmen, beim Auswahlbild der angetippte Punkt,
   und die **Maske des vorigen Bilds** (auf den neuen Ausschnitt umgerechnet) in den
   Decoder: zeitliche Fortführung statt Einzelbild-Segmentierung – stabil bei schneller Bewegung,
   Drehung, Größen- und Perspektivwechsel.
4. Nachbearbeitung: nur zusammenhängende Flächen, die zum Objekt gehören (versprengte Flecken fallen
   weg), Pinselkorrekturen, Prüfung (Fläche gegenüber dem Verlauf, Aussehen) → sichtbar/verdeckt.
5. Speichern als **weiche 8-Bit-Maske** (Ausschnitt, längste Seite ≤ 512 px) mit Ausschnitt und
   Objektrahmen.
Reihenfolge: vom Auswahlbild vorwärts bis zum Clipende, dann rückwärts bis zum Anfang. Köpfe:
Rahmen aus dem oberen Fünftel des Personenrahmens, verfolgt wird die Person (kein eigenes
Gesichtsmodell, siehe Einschränkungen).

**Masken-Speicher (nicht destruktiv).** Eigene Datei je Berechnung (`files/cutout-masks/*.vecm`:
je Quellbild ein deflate-komprimierter Datensatz, Inhaltsverzeichnis am Ende, `MaskFile`), das
Originalvideo bleibt unverändert. Dateien werden nach dem Schreiben nie geändert – eine
Neuberechnung schreibt eine neue Datei, unveränderte Bilder werden roh übernommen. Dadurch teilen sich
Projektkopien und Rückgängig-Schritte die Dateien gefahrlos; nicht mehr benutzte Dateien räumt die
App beim Start auf. Im Projekt (`Clip.cutout`) stehen Objekt (Kategorie, Name, Klasse, Auswahlbild,
Rahmen, Tipp-Punkt), Verweis auf die Maskendatei mit Zeitbereich, Bildzahl und Vollständigkeit,
Korrekturen und Einstellungen – alles kommt nach Speichern und erneutem Öffnen wieder.

**Darstellung (Vorschau = Export).** Neue Stufe im `VideoCompositor` direkt nach Farbe/Schärfe und vor
den Effekten: Maske des Bilds wählen, das der Dekoder **tatsächlich** zeigt (Quellzeit des Bilds,
bildgenau auch bei Tempo, Trimmen, Teilen), über die Stabilisierungs-Abtastung korrekt auf die Ebene
legen, dann auf der GPU: Weichzeichnung + Schwelle (Glätten, Erweitern/Verkleinern um bis zu 2,5 % der
Bildhöhe), **Kantenverfeinerung am Originalbild** (gemeinsamer bilateraler Filter: die Kante folgt
Bildkanten wie Haaren, Fingern, Umrissen – nur im Kantenbereich), Übergangsbreite (Kontrast), weiche
Kante, Deckkraft; danach mit den übrigen Masken verrechnet. Alle Radien relativ zur Bildhöhe
(`CutoutShading`) – die Vorschau in kleiner Auflösung und der Export in 4K sehen gleich aus, und die
gespeicherte Maske wird für den Export am vollaufgelösten Bild verfeinert statt nur hochskaliert.
Ergebnis: echte Transparenz (Alpha), darunterliegende Spuren scheinen durch; Ton, Dauer, Lage, Tempo,
Effekte, Transformation, Keyframes und Übergänge des Clips bleiben unverändert und wirken weiter.

**Korrekturen.** Pinsel „+“/„−“ im Vorschaubild (Größe 0,4–10 % der Bildhöhe), gespeichert als Strich
an der Quellzeit des Bilds. Am Korrekturbild wird genau gemalt; auf den Nachbarbildern (Reichweite
0–60, Standard ±10) wird der Strich **mit dem Objekt mitgeführt** (relativ zum Objektrahmen) und
ebenfalls gemalt. Als Hinweispunkte für das Modell werden Striche bewusst nicht verwendet: In der
Prüfung ließen negative Punkte zusammen mit der Vormaske die Maske auf Nachbarbildern zusammenfallen
(IoU 0,95 → 0,28). Danach werden genau
diese Bilder neu berechnet, ausgehend vom unveränderten Bild davor; „Korrekturen verwerfen“ stellt so
den Ausgangsstand wieder her. Rückgängig macht Striche samt Ergebnis rückgängig (alter Maskenstand).

**Leistung und Speicher.** Analyse im Hintergrund, Fortschritt, Abbruch jederzeit; abgebrochene
Berechnungen bleiben gespeichert und werden fortgesetzt (nur fehlende Bilder). Gelesen werden nur
Analysebild (≤ 640 px) und Ausschnitt (≤ 1024 px) – unabhängig von 4K/8K-Quellen; Puffer werden
wiederverwendet, die Modelle beim Schließen des Editors freigegeben. Vorschau und Export lesen die
Masken aus der Datei (zuletzt benutzte zwischengespeichert), es wird nichts erneut gerechnet.

**Gemessen (Emulator, Android 10, x86_64, 2 CPU-Kerne, Software-Grafik – nicht auf dem S23 Ultra).**

| Prüfung | Ergebnis |
|---|---|
| Rechenzeit je Bild (Erkennung + Ausschnitt + Encoder + Decoder) | 1,7–2,1 s (Encoder 1,64–1,77 s, Erkennung 110–150 ms, Decoder 120–130 ms) |
| Modelle laden / Erkennung / Auswahl per Tipp | 0,35–0,63 s / 0,14–0,21 s / 2,1 s |
| Person mit bekannter Bewegung, IoU zur exakten Grundwahrheit (45 Bilder) | gesamt **0,930**; ruhig 0,955; schnell mit Drehung 0,947; Größe und Perspektive 0,903 |
| Verdeckung durch einen Mast | 0,865 im Abschnitt; im einen Bild, in dem der Mast die Person in zwei Hälften teilt, nur 0,29 (eine Hälfte fehlt), im nächsten 0,81, danach wieder ≥ 0,91 |
| Zweite, umgefärbte Person im Bild | kein Wechsel in 45 von 45 Bildern |
| Echte Fußgänger (vtest, Verdeckung durch Schild, ähnlich gekleidete Personen) | 3 Personen einzeln erkannt; 43/48 Bilder mit Maske (5 bei Verdeckung bewusst leer), Rahmen passend 42/43, am richtigen Ziel 43/43 |
| Mehrspur V1 Hintergrund / V2 freigestellte Person / V3 Text | Hintergrund sichtbar 100 %, Person sichtbar 99,2–100 %, kein Schwarz/Grün |
| Regler wirken | Erweitern 8 658 → 14 488 px, Verkleinern → 3 639 px, Deckkraft 0 und Aus = ganzer Clip, weiche Kante mit Mischpixeln |
| Export 1080p (Quelle 640×360) gleich Vorschau | 99,94–99,95 % der Pixel, kein Schwarz statt Hintergrund |
| Speichern und erneut öffnen | 0 abweichende Pixel |
| Abbruch und Fortsetzen | 9 + 39 = 48 Bilder, nichts doppelt gerechnet |
| Pinsel „−“ über den Kopf (Reichweite ±4) | Kopf an Bild 20 entfernt (0,28 → 0,00), an Bild 21/22 mitgeführt (→ 0,00/0,02), Rest der Person IoU 0,93, Nachbarbilder 0,86–0,89 (Kopf fehlt gewollt), Bild 30 bytegleich; „Korrekturen verwerfen“ → IoU 1,0 zum Ausgangsstand |

### Bildgenaue Vollbild-Wiedergabe (überarbeitet in 1.14.0)

**Ausgangslage (1.13.0, geprüft):** Vollbild aus dem Vorschaufenster mit „−“/„+“ war vorhanden und nutzt
die bestehende Engine. Nachgeschärft wurden: Verhalten am Projektende (vorwärts lief der Abspielkopf
auf das Ende hinter dem letzten Bild), „−“/„+“ während der Wiedergabe (hielt an *und* sprang ein
Bild), Pause (blieb mitten in einem Bild stehen), Symbole, Verlassen über den Vollbild-Knopf und vor
allem der Nachweis, dass nach jedem Schritt wirklich das richtige gerenderte Bild zu sehen ist.

**Technische Umsetzung der Bildsteuerung.**
- **Ein Player, eine Uhr:** Vollbild und Editor teilen dieselbe Wiedergabe-Engine
  (`TimelinePlaybackEngine`) und dieselbe GPU-Bildausgabe (`GlVideoPreview`). Die Bildfläche wird
  beim Öffnen nur verschoben (`movableContentOf`), es gibt keinen zweiten Player, keinen zweiten
  Dekoder und keine eigene Zeitsteuerung – daher sind Timeline und Vollbild immer synchron und das Bild
  ist identisch mit dem im Schnittfenster.
- **Ganzzahlige Bildindizes:** `FrameStep.target` (core:model) rechnet Position → Bildindex
  (`Timecode.frameIndex`, Bruch-Bildrate numerator/denominator), ± Schritte, begrenzt auf
  0 … letztes Bild mit Inhalt (`FrameStep.lastFrame`), und zurück auf den Bildanfang
  (`Timecode.frameStartUs`). Ein Schritt ist damit exakt 1/25 s, 1/30 s, 1/60 s bzw. 1001/30000 s
  (29,97 fps), ohne Gleitkomma-Drift. Steht der Abspielkopf nach der Wiedergabe genau am Ende (hinter dem
  letzten Bild), führen „−“ und „+“ auf das letzte Bild. Dieselbe Funktion nutzen die Bildschritte der
  Transportleiste im Editor.
- **Anhalten auf einem Bild:** Pause im Vollbild und „−“/„+“ während der Wiedergabe halten an und setzen
  den Abspielkopf auf den Anfang des gerade gezeigten Bildes; „−“/„+“ springen dabei nicht zusätzlich
  (sie sind während der Wiedergabe abgeblendet und dienen dann nur zum Anhalten). Play setzt danach
  normal fort.
- **Clips mit eigener Bildrate oder Tempo:** Schritte zählen immer in Projekt-Bildern; welches
  Quellbild dazu gehört, bestimmt wie bisher die Engine (Quell-In + Versatz × Tempo, nächstes
  Quellbild). Bei 60 fps auf 30-fps-Material erscheint deshalb jedes Quellbild zweimal, bei 25 fps auf
  30-fps-Material wird gelegentlich eines übersprungen – das ist die richtige Abbildung, keine Ungenauigkeit.
- **Rückmeldung der Bildausgabe:** Die Vorschau meldet jetzt Position und Vollständigkeit des zuletzt
  ausgegebenen Bilds (`VideoPreviewStats.positionUs/settled`). Ein Standbild wird erst als fertig
  gemeldet, wenn alle Ebenen genau an dieser Position dekodiert sind (die Engine dekodiert bei
  Bildschritten bis zum exakten Bild weiter).

**Durch den Bildschirm-Test gefundene und behobene Fehler in der Wiedergabe-Engine** (betreffen auch
Editor und Export):
- *Wiedergabe-Takt nach Pause:* Ein Takt-Durchlauf, der seine nächste Position schon gerechnet hatte,
  konnte sie nach Pause und Einrasten noch schreiben – der Abspielkopf stand dann einige ms hinter dem
  Bildanfang oder ein Bild weiter. Jetzt schreibt ein Durchlauf nur in seiner eigenen, laufenden Wiedergabe.
- *Verlorene Dekoderbilder unter Last:* Kam die Ankunftsmeldung eines ausgegebenen Bildes später als
  200 ms (ausgelastetes Gerät, schwere Effekte), galt es als verloren; der Dekoder lief am Ziel vorbei und
  musste ab dem Schlüsselbild neu beginnen – ein Standbild wurde dann teils nie genau. Jetzt wird auf ein
  ausgegebenes Bild gewartet (bis 3 s) statt weiterzudekodieren, und es zählt erst als da, wenn der
  Zeitstempel der Textur seine pts trägt.
- *Standbild-Suche:* war auf 20 Durchgänge begrenzt und gab jedem Durchgang nur 0,4 s Dekodierzeit,
  obwohl ein Durchgang mit Glow in 1080p auf dem Emulator über 2 s zeichnet. Jetzt bis zu 10 s Suche,
  Folgedurchgänge mit 1,5 s Dekodierzeit.
- *Pause-Taste im Vollbild:* entschied nach dem zuletzt gezeichneten Zustand und hielt teils mitten im
  Bild an; jetzt entscheidet der Zustand der Engine beim Tippen.

**Bedienoberfläche.** Oben: ← (verlassen), Projektname, Format/Bildrate, Vollbild-Verlassen-Knopf
(gleiche Stelle wie beim Öffnen). Unten: Timecode, Bildnummer, Gesamtlänge, Schieberegler und in der
Mitte „‹ −“ · Wiedergabe/Pause · „+ ›“ (Bedienflächen 92 × 60 dp bzw. 68 dp). Bei Wiedergabe blenden
sich die Bedienelemente nach 3 s aus (Tipp ins Bild zeigt sie), in der Pause bleiben sie stehen. Die
Android-Zurück-Geste beendet nur das Vollbild.

**Nachweis am Bildschirm (Gerätetest).** Neues Testvideo `frame_code.mp4` (1920 × 1080, 30 fps,
Schlüsselbild jede Sekunde wie Handyaufnahmen): jedes Bild trägt seine Nummer als 10-Bit-Blockcode
(zweite Reihe invertiert, dadurch auch durch Farbkorrektur, LUT und Glow lesbar). Nach **jedem** Schritt
wartet der Test, bis die Engine genau diesen Bildanfang vollständig ausgegeben hat, liest dann das
Bildschirmfoto und vergleicht mit dem Quellbild, das sich aus Clip, Quell-In und Tempo ergibt.
- Projekt 25 fps mit zwei Video- und zwei Tonspuren, Kontrast, LUT „Teal & Orange“, Glow, Text,
  Logo mit Keyframe-Animation, Überblendung und einem Clip mit 200 % Tempo: Position aus dem Editor
  übernommen, 12× vor, 17× zurück, 5 schnelle Tipps = 5 Bilder, im 200-%-Clip vor/zurück (z. B.
  Timeline-Bild 113 → Quellbild 61), Ende (Bild 149 = 00:00:05:24, weiter vor bleibt dort, zurück 148),
  Anfang (nie unter 0), Wiedergabe → „+“ hält auf einem Bild an → Schritt → Wiedergabe setzt fort,
  Verlassen über den Vollbild-Knopf (Timeline und Editor-Vorschau auf demselben Bild), Querformat-Editor
  → Vollbild → zurück.
- Projekte mit 24, 29,97, 30, 50 und 60 fps: jeweils 8× vor, 5× zurück, jedes Bild am Bildschirm geprüft.

**Leistung (Emulator, Software-Grafik, 1080p-Quelle):** Antippen bis fertiges Bild im Median 0,2–0,25 s, höchstens 0,43 s
(Projekt ohne Effekte); mit Glow, LUT, Text und Logo in voller Auflösung im Median 1,4–2,1 s, höchstens 4,6 s (je nach Auslastung des CI-Rechners) – auf dem Emulator
rechnet die GPU-Bildausgabe in Software. **Auf dem S23 Ultra nicht gemessen.**

### Vollbild-Wiedergabe mit Bildschritt (neu in 1.13.0)

**Vorher vorhanden:** der „Vollbild-Schnittmodus“ (Querformat-Bearbeitung mit Timeline) – eine reine
Ansicht des fertigen Videos über den ganzen Bildschirm gab es nicht. Bildschritte gab es nur als kleine
Pfeile in der Transportleiste.

**Umsetzung.**
- **Öffnen:** runde Schaltfläche „Vorschau im Vollbild“ oben rechts im Vorschaufenster (Hoch- und
  Querformat, nicht im Vorschau-Editor für Farbe/Effekte). Sie liegt über den Bearbeitungs-Ebenen
  (Text ziehen, Masken, Tracking), damit der Tipp nicht von ihnen geschluckt wird.
- **Bild:** dieselbe GPU-Bildfläche wie im Vorschaufenster – sie wird verschoben, nicht neu angelegt
  (`movableContentOf`), daher kein schwarzes Bild und dasselbe Ergebnis: alle Spuren, Farbe, Effekte,
  Masken, Texte, Übergänge, Stabilisierung und gekoppelte Elemente. Ein Vorher/Nachher-Vergleich der
  Stabilisierung gilt im Vollbild nicht (immer das fertige Ergebnis). Randlos auf Schwarz im
  Seitenverhältnis des Projekts.
- **System:** Leisten ausgeblendet (Wischen vom Rand zeigt sie kurz), Bildschirm bleibt an, Ausrichtung
  nach dem Projektformat (Querformat-Projekte quer, Hochformat-Projekte hoch, quadratische frei); beim
  Schließen wird alles zurückgesetzt. Der Editor darunter ruht (nicht gezeichnet).
- **Bedienung:**
  - **„−“ und „+“** (große runde Schaltflächen links und rechts von Wiedergabe/Pause): ein Bild zurück
    bzw. vor, exakt nach Projekt-Bildrate (ganzzahliger Bildindex). Gedrückt halten wiederholt nach
    0,4 s mit etwa 11 Bildern je Sekunde. Während der Wiedergabe hält ein Tipp zuerst an und geht dann
    ein Bild weiter. Am Anfang geht „−“ nicht unter Bild 0.
  - Wiedergabe/Pause, Schieberegler über die ganze Länge (springt bildgenau), Timecode
    (HH:MM:SS:FF), Bildnummer und Gesamtlänge; oben Projektname, Format und Bildrate.
  - Bedienelemente blenden sich während der Wiedergabe nach 3 s ohne Berührung aus; Tipp ins Bild
    zeigt/verbirgt sie; in der Pause bleiben sie stehen. Umgeschaltet wird nur bei einem echten Tipp,
    den kein Bedienelement verarbeitet hat – Ziehen am Schieberegler oder über das Bild schaltet nicht
    um (im Gerätetest gefunden: zuerst bekam auch die Bildfläche das Ziehen am Regler als Tipp).
  - Der Schieberegler ist von der System-Zurück-Geste ausgenommen (er reicht im Querformat bis nah an
    den Rand).
  - Schließen über das X oder die Zurück-Geste; der Abspielkopf bleibt, wo er im Vollbild war, das
    Projekt wird nicht verändert.

**Gemessen (Emulator, Android 10):** 16:9-Projekt dreht auf 2400 × 1080, Bild 1920 × 1080 (volle Höhe,
16:9); 9:16-Projekt bleibt hoch (1080 × 2400), Bild 1080 × 1920; Position aus dem Editor übernommen
(Bild 30 = 00:00:01:00); + + + − → Bild 32 (00:00:01:02); „+“ 1,4 s gehalten → 13 Bilder weiter;
25 × „+“ bei 25 fps = 00:00:01:00; Schieberegler Mitte ≈ 3 s (Bild 88);
Tipp auf 3/4 ≈ 4,5 s (Bild 136); Wiedergabe und Pause; Schließen → wieder hoch, Leisten sichtbar, Position
gleich, Projekt unverändert. Das automatische Ausblenden während der Wiedergabe ist umgesetzt, aber nicht
durch den Gerätetest abgedeckt (Test-Uhr und laufende Wiedergabe lassen sich nicht zuverlässig koppeln).

### Bildgenaues Zeitlineal und Zoom-Schaltfläche (neu in 1.12.0)

**Untersuchung vorher.** Zoom und Bildlauf liegen in `TimelineViewport` (Pixel pro Sekunde, Bildlauf in
Pixeln, Compose-State); 100 % = 60 dp/s, größte Stufe 1500 dp/s = **2500 %** (unverändert, die gewünschte
Stufe wird also ohne Architekturänderung erreicht). Das Lineal (`TimeRuler`) wird von Übersicht und
Einzelspur-Ansicht gemeinsam genutzt und zeichnet nur im Draw-Schritt; der Abspielkopf wird beim Setzen
schon immer auf Bildanfänge gerastet (`Timecode.snapToFrame`). Die bisherige Teilung kannte unter einer
Sekunde nur Vielfache von Bildern mit Unterteilung in Fünftel – bei hohem Zoom lagen die Teilstriche
zwischen den Bildern, Bilder waren nicht nummeriert.

**Bildnummern im Lineal.**
- Gerechnet wird mit **ganzzahligen Bildindizes**: sichtbare Bilder = `frameIndex(Anfang) … frameIndex(Ende)`,
  Lage jedes Bildes = `frameStartUs(k)` (exakt, auch für 23,976/29,97 fps, ohne Gleitkomma-Drift);
  die Abbildung Zeit → x rechnet jetzt in doppelter Genauigkeit (bei Stunden-Projekten und 2500 % blieb
  Float nicht pixelgenau).
- Nummeriert wird wie im Timecode der Positionsanzeige (HH:MM:SS:FF): Bild k trägt die Nummer
  k mod n (n = 24, 25, 30, 50, 60; 23,976 → 24, 29,97 → 30). Zwischen Sekunde 1 und 2 stehen also bei
  25 fps die Bilder 1 … 24 (Bild 0 ist die Sekunde „00:01“), bei 60 fps 1 … 59.
- **Stufen nach Zoom:** unter etwa 140 % (eine Sekunde schmaler als 84 dp) bleibt die bisherige
  Sekunden-/Minuten-Teilung unverändert. Darüber oben die Sekunden („00:01“), darunter Bildnummern
  in Schritten, die die Sekunde glatt teilen (z. B. 25 fps: alle 5 Bilder = 0,2 s; 30 fps: 15/10/6/5/3/2
  Bilder), bis bei genügend Platz **jedes Bild** nummeriert ist (bei 2500 %: 25 fps = 60 dp je Bild,
  60 fps = 25 dp je Bild). Zehntel- oder Hundertstelsekunden werden nicht angezeigt: Bei 30 oder 60 fps
  liegen sie nicht auf Bildgrenzen, die Bildschritte (z. B. 0,2 s bei 25 fps) sind die sinnvolle Zwischenstufe.
- **Keine Überlappung:** Die Breite einer zweistelligen Nummer wird gemessen; passt sie mit 6 dp Abstand
  nicht in 10 sp, wird 9 bzw. 8 sp versucht, sonst ein größerer Schritt gewählt. Bei jedem Bild beschriftet
  steht die Nummer mittig im Bild, rechts neben dem Kopf des Abspielkopfs.
- **Abspielkopf:** Das Bild unter dem Abspielkopf ist im Lineal hinterlegt, seine Nummer in Abspielkopf-Rot.
  Tippen/Ziehen im Lineal und „Ein Bild vor/zurück“ setzen genau auf ein Bild; die Positionsanzeige zeigt
  dasselbe Bild. In der Spurfläche erscheinen ab 10 dp je Bild feine Linien an jeder Bildgrenze.
- Aktualisierung beim Zoomen und Scrollen unmittelbar (Zeichnen im Draw-Schritt, keine Neuberechnung
  der Timeline; es werden nur die sichtbaren Bilder durchlaufen, auch bei 10-Minuten-Projekten).

**Zoom-Schaltfläche (gleiche Stelle wie bisher, keine zusätzliche Schaltfläche).**
- **Gesamtansicht → 2500 %:** Ist die ganze Timeline eingepasst (Zoom = Einpass-Zoom ± 0,5 %, Anfang am
  linken Rand), zeigt die Schaltfläche **vier Pfeile nach innen** („Maximal hineinzoomen“). Ein Tipp setzt
  2500 % und stellt den Abspielkopf in die Mitte.
- **2500 % → Gesamtansicht:** Bei größter Stufe – und ebenso nach manuellem Zoomen (Pinch, +/−) oder
  Scrollen – zeigt sie das **bisherige Symbol** (vier Pfeile nach außen, „Timeline einpassen“ bzw.
  „Spur einpassen“); ein Tipp passt ein.
- Es gibt genau zwei feste Zustände; wiederholtes Tippen wechselt beliebig oft zwischen denselben Werten
  (geprüft: 10 Wechsel, Zoom und Bildlauf bitgleich), es zoomt nie schrittweise weiter. Der Zustand wird
  aus Zoom, Bildlauf, Breite und Länge der Timeline abgeleitet (`TimelineZoom`, abgeleiteter Compose-State:
  die Schaltfläche wird nur beim Wechsel neu gezeichnet), daher keine widersprüchlichen Zustände.
- Das neue Symbol ist kein Ersatzbild: Es entsteht aus genau dem Pfad des bisherigen Symbols, jeder Pfeil
  in seinem Viertel um 180° gedreht – gleiche Strichstärke, Rundung und Größe.
- Während der Wiedergabe wird in der Gesamtansicht nicht mehr nachgeführt, solange der Rest der Timeline
  ohnehin zu sehen ist (vorher sprang die eingepasste Ansicht ab 85 % der Breite weiter).
- Gilt in Übersicht und Einzelspur-Ansicht, im Hoch- und Querformat.

**Gemessen (Emulator):** 25 fps: Gesamtansicht 40 %, 2500 % = 3 937,5 px/s, Abspielkopf bei 418 von 835 px
(mittig); 10 Wechsel ohne Abweichung; Tipp in die Mitte von Bild 126 → `00:00:05:01`; 25 × „Ein Bild vor“
von 00:00:01:00 → jede Nummer 1 … 24 genau einmal, an ihrem Bildanfang (± 0,75 px); Bildraten 24, 29,97,
30, 50, 60 fps: um Sekunde 2 z. B. „54 55 56 57 58 59 00:02 1 2 3 …“ (60 fps); 10-Minuten-Projekt (900 Clips):
Gesamtansicht → 2500 % in 116 ms, zurück in 139 ms.

### Bildstabilisierung und Motion Tracking (neu in 1.11.0)

**Untersuchung der Architektur.** Vorschau und Export laufen durch denselben GPU-Weg
(`TimelineRenderer` → `VideoCompositor`): Quelle in eine Ebene, Farbe, Effekte, Masken, dann
Komposition mit Lage/Größe/Drehung; Texte als Texturen darüber. Für die Analyse gibt es seit der
KI-Zeitlupe einen Hintergrund-Thread mit eigenem GL-Kontext und Hardware-Dekoder. OpenCV o. Ä. ist nicht
eingebunden (Größe, NDK-Build); die Bildanalyse ist deshalb eigener Code im neuen Modul
`core:motion` (reines Kotlin, ohne Android – auf dem Entwicklungsrechner gegen Testbilder geprüft),
die Anwendung im Bild geschieht in den Shadern. Kein Verfahren wird nur vorgetäuscht: Jede
Stabilisierung und jede Tracking-Bewegung entsteht aus der Messung der Bilder.

**Bewegungsanalyse (`core:motion`).** Graubild-Pyramide (4 Stufen, Binomialfilter, Scharr-Gradienten),
Shi-Tomasi-Merkmale (gleichmäßig über ein Raster verteilt), pyramidaler Lucas-Kanade-Fluss mit
Vorwärts-Rückwärts-Prüfung, robuste Schätzung per RANSAC (Verschiebung, Ähnlichkeit, Homographie
nach normierter DLT) mit Kleinste-Quadrate-Nachrechnung, direkte Flächenausrichtung (inverses
kompositionelles Lucas-Kanade mit 8 Parametern, Helligkeits-/Kontrastausgleich, Tukey-Gewichte gegen
Verdeckung). Analysiert wird in reduzierter Größe (Stabilisierung 480, Tracking 640 Pixel lange Kante;
Dekodieren und Verkleinern auf der GPU), die Ergebnisse gelten in normierten Koordinaten für jede
Auflösung. Die Analyse läuft im Hintergrund (eigener Thread, niedrige Priorität), unabhängig von der
Wiedergabe; die App bleibt bedienbar.

**Stabilisierung.** Je Bild wird die Kamerabewegung zum Vorbild als Ähnlichkeit gemessen (Verschiebung,
Drehung, Zoom); bewegte Objekte fallen als Ausreißer heraus. Daraus entsteht der Kamerapfad, der
zeitlich geglättet wird (Gauß, Fensterlänge über „Glättung“ 0,15–2,75 s). Gewollte Bewegungen werden
geschützt: Der geglättete Pfad darf sich von der „Absicht“ (Glättung über 0,25 s, entfernt Zittern ab
etwa 2 Hz) nur um das örtliche Zittern-Maß entfernen – ein Schwenk, eine Rollbewegung oder ein Anflug
wird so nicht abgebremst. Bei plötzlichen Bewegungen (einzelner Ruck weit über dem Üblichen) wird das
Fenster dort verkürzt. Die Bewegungsarten (Verwacklung, Schwenk, gleichmäßige Fahrt, plötzliche
Bewegung, ruhig) werden erkannt und im Bedienfeld angezeigt. Szenenwechsel/nicht messbare Bilder
teilen den Pfad.
- **Einstellungen je Clip** (`Clip.stabilization`, im Projekt gespeichert): Stärke (Stufen 0/25/50/75/100 %
  und Regler), Bewegungs-Glättung, horizontal, vertikal, Rotation einzeln, automatischer Bildausschnitt,
  Zuschnitt-Grenze (0–50 %), manueller Zoom (100–200 %), Vorher/Nachher/Geteilt in der Vorschau.
- **Bildausschnitt:** ein Zoom für den ganzen Clip (keine Zoomsprünge), gerade so groß, dass in keinem
  Bild Ränder sichtbar werden. Reicht die Zuschnitt-Grenze nicht, wird die Korrektur nur dort, zeitlich
  weich, abgeschwächt (keine Sprünge) – die Anzeige nennt dann den eigentlich nötigen Zoom.
- **Vorschau und Export:** Die Korrektur wird beim Einlesen der Quelle im Shader angewendet (vor Farbe,
  Effekten, Masken und Transformation – andere Effekte bleiben unverändert und wirken auf das
  stabilisierte Bild). Vorschau und Export rechnen dieselbe Funktion (`StabilizationSolver.sourceMatrix`)
  in voller Auflösung; die Vorschau-Qualität beeinflusst den Export nicht.
- **Zwischenspeicher:** Die Messung (4 Werte je Bild, kompakt gepackt) steht im Projekt; geteilte Clips
  und weitere Clips desselben Videos übernehmen sie ohne neue Analyse. Wird ein Clip über den
  gemessenen Bereich hinaus verlängert, meldet das Bedienfeld „bitte neu analysieren“.

**Motion Tracking.** Bedienfeld „Tracking“ (Werkzeugleiste eines Videoclips): Punkt, Objekt oder Fläche
anlegen, Bereich im Vorschaubild auf das Ziel ziehen (Ecken bzw. ganze Fläche), dann vorwärts oder
rückwärts verfolgen; Pause, Fortsetzen (ab dem Abspielkopf), Zurücksetzen, Kopie, Löschen, Suchbereich
(Punkt). Die Vorschau läuft während der Analyse mit und zeigt den verfolgten Bereich (grün = verfolgt,
orange = von Hand gesetzt, rot = verloren; Fläche mit Perspektivraster). Mehrere Ergebnisse je Clip.
- **Punkt:** Merkmale im Suchbereich, robuste Verschiebung; das Aussehen der Stelle wird geprüft.
- **Objekt:** Merkmale im Rechteck, robuste Ähnlichkeit (Lage, Größe, Drehung), pixelgenaue Ausrichtung
  am gespeicherten Aussehen (regelmäßig erneuert), Verlust bei zu geringer Übereinstimmung.
- **Fläche (Planar):** Merkmale in der Fläche, Homographie per RANSAC von Bild zu Bild, danach direkte
  Ausrichtung gegen die Referenzansicht der Fläche (gegen Drift) – erkennt perspektivische Veränderung,
  Größe, Drehung; teilweise Verdeckung wird überbrückt, vollständige als Verlust gemeldet.
- **Korrektur:** Geht das Ziel verloren (oder sitzt der Bereich schief), Bereich an dem Bild verschieben –
  das wird als manueller Schlüssel gespeichert – und „Fortsetzen“. Rückwärts wird abschnittsweise
  vorwärts dekodiert und dann rückwärts verfolgt.
- **Daten:** je verfolgtem Bild das Viereck in normierten Quellkoordinaten (`MotionTrack`, gepackt,
  binäre Suche), Bezug Quellzeit – Trimmen, Teilen und Tempo verschieben nichts. Ein Lauf ist ein
  Rückgängig-Schritt.

**An Tracking koppeln.** Bei Texten, Bildern und Videos: Bedienfeld „Tracking“ → „An Tracking koppeln“ →
Ergebnis wählen. Das Element behält seine Lage im aktuellen Bild (Anker) und folgt ab dort der Bewegung:
„Nur Position“, „Position, Größe, Drehung“ oder „Perspektive (Fläche)“. Bei Perspektive wird je Bild die
Homographie zwischen den Vierecken der Fläche (Ankerbild → aktuelles Bild) berechnet und mit der Lage
des getrackten Clips (Transformation, Keyframes, Stabilisierung) verkettet; die GPU zeichnet das
Element als Viereck mit homogenen Koordinaten, also perspektivisch korrekt (keine bloße Skalierung oder
Drehung). Die eigenen Keyframes des Elements wirken weiter (in der Ebene der Fläche). Kopplung lösen,
Art wechseln, Anker neu setzen jederzeit; verschiedene Elemente können verschiedene Ergebnisse nutzen.

**Vordergrund und Verdeckung.** Masken eines Clips können als **Verdeckungsmaske** markiert werden
(Bedienfeld „Maske“ → „Kante“): Sie schneiden den Clip selbst nicht aus, sondern verdecken die daran
gekoppelten Elemente (Schalter „Hinter Vordergrund verschwinden“). Alle Maskenwerkzeuge gelten:
Formen, Freihand, weiche Kante, Deckkraft, Keyframes; zusätzlich kann jede Maske **einem Tracking
folgen** (perspektivisch mitgeführt). Eine automatische Vordergrund-Hintergrund-Trennung (Segmentierung)
gibt es nicht (siehe Einschränkungen).

**Gemessene Qualität (Emulator, Testvideos mit bekannter Bewegung, `tools/testmedia/make_motion_media.py`):**

| Prüfung | Ergebnis |
|---|---|
| Messung der Kamerabewegung (leichtes/starkes Zittern) | Fehler höchstens 0,10 px bzw. 0,08 px (bei 360 Zeilen), 0,013° |
| Starkes Zittern, Stärke 0/25/50/75/100 % | Zittern 12,4 → 9,7 → 6,7 → 3,5 → 0,1 px; Zoom 100 → 118 %; keine schwarzen Ränder |
| Leichtes Zittern, Stärke 100 % | 2,8 → 0,03 px, Zoom 104 % |
| Gewollte Bewegungen bei 100 % | seitliche Fahrt 97 % erhalten, Rollbewegung 80 % erhalten |
| Export = Vorschau (Stabilisierung) | mittlere Abweichung 2,4–2,8 von 255 (nur Kodierung) |
| Planar Tracking Fassade (Drohnenflug, Gieren −20° → +20°, Annäherung, Turm verdeckt zeitweise) | 119 Bilder, Eckenfehler Median 0,5 px, höchstens 3,1 px (640 × 360); rückwärts höchstens 0,7 px |
| Punkt-Tracking | höchstens 1,2 px; bei Verdeckung durch den Turm „verloren“ gemeldet |
| Objekt-Tracking (Auto wird größer und dreht sich) | bis zur Verdeckung höchstens 4,4 px, Größe ×1,25 (wahr ×1,29), dann „verloren“; nach Korrektur fortgesetzt bis zum Ende (0,3 px) |
| Logo perspektivisch an der Fassade | Übereinstimmung mit der wahren Lage 99,6–100 % (IoU) |
| Verdeckung durch den Turm | 0 Logo-Pixel im Turm (ohne Verdeckung 3 326) |
| Zwei Trackings in einem Clip | beide Elemente auf 1–3 px genau |
| Export = Vorschau (Tracking) | Logo zu 98 % deckungsgleich |
| Speichern und Laden | 0 abweichende Pixel |
| Per Touch: Fläche im Vorschaubild auf die Fassade gezogen und verfolgt | Ecken exakt gesetzt, 90 Bilder verfolgt, Abweichung höchstens 0,45 px |

**Leistung (Emulator, 2 CPU-Kerne, keine GPU-Beschleunigung):** Stabilisierungsanalyse 29–33 ms je
Bild (480 Pixel), Planar Tracking 86–99 ms je Bild, Punkt/Objekt 31–35 ms je Bild (640 Pixel) –
Dekodieren, GPU-Verkleinern, Auslesen und Analyse zusammen. Auf dem Entwicklungsrechner (JVM) rechnet
die reine Analyse ~10 ms je Bild. **Auf dem Samsung Galaxy S23 Ultra ist nichts gemessen** (siehe
Einschränkungen).

### Projekte duplizieren und Speichern-Animation (neu in 1.10.0)

**Projekt duplizieren.** Im Drei-Punkte-Menü jeder Projektkachel (Startseite) und jeder Zeile im
Projektbrowser steht nach „Umbenennen“ der Eintrag **„Projekt duplizieren“** (Kopier-Symbol, gleicher
Stil wie die übrigen Einträge). `ProjectDuplicator` (core/data):

- **Vollständig:** Ein Projekt steht komplett in seiner Projektdatei – Spuren samt Reihenfolge, Clips
  mit Position, Überlappung, Schnitt- und Trimmpunkten, Tempo und KI-Zwischenbildern, Lautstärke,
  Audioeffekten und EQ, Übergängen, Videoeffekten, Farbe und LUT-Zuweisungen, Masken, Texten,
  Keyframes, Medienpool, Projekteinstellungen und gespeicherter Ansicht. Die Kopie entsteht über
  einen vollständigen Schreib-/Lesedurchlauf dieses Formats (`encodeDefaults`), also aus neuen
  Objekten.
- **Unabhängig:** eigene Projekt-ID, eigene Datei `files/projects/<neue ID>.vep.json` (mit eigener
  Sicherung), Revision 0, Erstell- und Änderungszeit „jetzt“. IDs von Clips, Spuren und Medien
  gelten nur innerhalb ihrer Projektdatei und bleiben gleich, damit Verknüpfungen, Keyframe- und
  Maskenverweise gültig bleiben. Ein im Editor gewähltes Vorschaubild wird als eigene Datei kopiert
  (`ProjectThumbnails.copyCustom`); das automatische entsteht für die Kopie neu. **Gemeinsam genutzt**
  werden nur die unveränderten Mediendateien (auch die beim Import in den App-Speicher kopierten –
  sie werden beim Löschen eines Projekts nicht gelöscht) und abgeleitete, schreibgeschützte
  Zwischenspeicher (Filmstreifen, Wellenformen, Tonfassungen, KI-Zwischenbilder je Medium).
- **Name:** „Name (Kopie)“, weiter „(Kopie 2)“, „(Kopie 3)“ …; die Kopie einer Kopie zählt weiter
  statt „(Kopie) (Kopie)“ zu bilden; höchstens 60 Zeichen.
- **Ablauf:** Die Kopie erscheint sofort ganz oben (zuletzt geändert), ohne Neustart; eine kurze
  Meldung „Projekt erfolgreich dupliziert“ mit „Öffnen“ öffnet sie direkt. Das Original bleibt
  unverändert (auch Änderungszeit und Reihenfolge).
- **Fehlerfälle:** nicht lesbares oder unvollständiges Projekt → „Duplizieren fehlgeschlagen: …“,
  keine Datei; zu wenig freier Speicher (Projektgröße × 3 + 1 MB) → Abbruch vorher; Schreibfehler →
  Meldung; der gespeicherte Stand wird nach dem Schreiben zurückgelesen und verglichen, bei
  Abweichung wird die halbe Kopie gelöscht. Fehlen schon im Original Mediendateien, wird trotzdem
  kopiert und der Hinweis „… Mediendateien fehlen (wie im Original)“ angehängt (in der Kopie wie
  gewohnt neu zuordnen); Clips ohne eingetragenes Medium werden unverändert übernommen und gezählt.
  Doppeltes Antippen legt keine zwei Kopien an.

**Speichern-Animation.** „Speichern“ im Editor (Kopfzeile, im Querformat Kopfzeile oder Menü)
zeigt über der Projektvorschau eine Aufnahme-Rückmeldung wie bei einer Kamera: ein dünner heller
Rahmen (1,5 dp) blitzt um das Bild auf und bleibt schwach stehen, oben rechts leuchtet ein kräftiger
roter Aufnahmepunkt (#FF3B30) mit pulsierendem Schein. Ist der Stand auf dem Datenträger, blitzt der
Rahmen ein zweites Mal und beides blendet aus (insgesamt etwa 1 s, auch bei sehr schnellem Speichern
mindestens 0,6 s bis zur Bestätigung). Kein Abdunkeln, kein Text, keine Pop-ups.

- **Folgt dem echten Speichern:** Die Animation startet erst, wenn tatsächlich gespeichert wird
  (nicht, solange der Vorschau-Editor offen ist), und bestätigt erst, wenn genau der beim Drücken
  aktuelle Stand (oder ein neuerer) geschrieben ist (`SaveFeedback` im `EditorUiState`; eigener
  Platz für den Stand „von Hand“, den automatisches Speichern nicht verdrängen kann). Dauert das
  Speichern länger, pulsiert der Punkt so lange weiter.
- **Fehler:** Die Animation blendet ohne Bestätigung schnell aus; der Speichern-Knopf wird rot, der
  Hinweis „Speichern fehlgeschlagen: …“ erscheint wie bisher. Es wird kein Erfolg vorgetäuscht.
- **Ohne Einfluss auf die Bedienung:** reine Zeichenebene über dem Bild (keine Berührungen
  abgefangen, keine Neuzusammensetzung je Bild, Timeline, Wiedergabe und Rendering unberührt);
  Speichern läuft wie bisher im Hintergrund und wird nicht verzögert.
- Der bisherige Hinweis „Projekt gespeichert“ entfällt, weil er oben über der Vorschau lag und den
  Aufnahmepunkt verdeckte. Für Bildschirmleser meldet die Animation „Speichern läuft“/„Gespeichert“
  als Live-Region; der Speichern-Knopf behält seinen Status („Gespeichert …“, „Nicht gespeichert: …“).

**Behobener Fehler aus 1.9.0 (KI-Interpolation).** Beim Testen fiel ein Absturz auf: Endete der
Thread, auf dem RIFE zuerst gerechnet hatte (der Hintergrund-Thread eines geschlossenen Editors),
beendete sich die statisch eingebundene OpenMP-Laufzeit; beim nächsten Projekt mit KI-Zeitlupe brach
die Neuinitialisierung die App ab (SIGABRT in `__kmp_create_affinity_none_places`). In 1.9.0 fiel das
in den Tests nicht auf, weil der Testlauf-Thread zuerst rechnete und nie endete. Jetzt initialisiert
ein eigener, dauerhaft wartender Thread OpenMP einmal und hält es am Leben (`keepOpenMpAlive` in
`vfi_core.cpp`); neuer Gerätetest mit vier nacheinander endenden Hintergrund-Threads.

### Tempo und KI-Frame-Interpolation (neu in 1.9.0)

**Geschwindigkeit.** `Clip.speed` speichert genau den gewählten Wert (0,1–4; 1 = Standard).
Die Länge auf der Timeline ist Quelle ÷ Tempo, auf die nächste Bildgrenze gerundet; den genauen
Quellabschnitt merkt sich der Clip (`Clip.sourceSpanUs`), damit Umstellen nichts wandern lässt
(100 % → 33 % → 100 % ergibt genau die Ausgangslänge, auch bei krummen Importlängen). Bild, Ton,
Keyframes, Übergänge, Teilen, Trimmen, Filmstreifen und Wellenform rechnen ausschließlich über
`Clip.sourceOffset`/`timelineOffset` – für späteres **Speed Ramping** (Tempo-Keyframes) müssen nur
diese beiden Abbildungen durch das Integral der Tempokurve ersetzt werden. **Schnittlogik:**
spätere Clips der Spur rücken um die Längenänderung nach (Ripple), ebenso deren verknüpfte Partner
auf anderen Spuren (Bild + Ton bleiben synchron; ein Paar zählt nur einmal); andere Spuren und
Überlagerungen bleiben stehen; würde etwas überlappen oder liegt eine betroffene Spur gesperrt, ändert
sich nichts (Hinweis in der App). Vorschau-Dekoder springen bei hohem Tempo zum nächsten
Schlüsselbild, wenn sie zurückfallen, statt alle Bilder dazwischen zu dekodieren.

**Ton.** Unverändert aus 1.8.0, jetzt 10–400 %: „Tonhöhe beibehalten“ (WSOLA-Zeitdehnung) oder
Varispeed; die KI-Interpolation hat keinen Einfluss auf den Ton.

**Verwendete Technologie für Zwischenbilder.**

| | |
|---|---|
| **Verfahren** | **RIFE v4.6** (Real-Time Intermediate Flow Estimation, Huang et al.) – ein neuronales Netz, das den Bewegungsfluss zwischen zwei Bildern *lernt* (inkl. Verdeckungen) und das Zwischenbild für beliebige Zeitpunkte t synthetisiert. Das ist **echte KI-Interpolation**: Bewegungsrichtung und -geschwindigkeit, Form bewegter Objekte, Kamerabewegung und Übergänge schätzt das trainierte Netz, nicht eine handgeschriebene Blockvergleichs- oder Optical-Flow-Formel |
| **Klassischer optischer Fluss** | Geprüft, **nicht eingebaut**: Verfahren wie Farnebäck/DIS (z. B. über OpenCV) schätzen Bewegung je Pixel aus Helligkeitsverläufen und verzerren die Bilder; sie scheitern an Verdeckungen, sich kreuzenden Bewegungen und feinen Strukturen sichtbarer als RIFE und hätten eine zweite große Bibliothek erfordert. Auch einfaches Überblenden wird **nicht** verwendet (Doppelkonturen, siehe Messung) |
| **Laufzeit** | ncnn 20240820 (Tencent, BSD-3, fertig gebaute Android-Bibliothek mit fester Prüfsumme) und der RIFE-Code aus rife-ncnn-vulkan (nihui, MIT), eingebunden als `libvevfi.so` (arm64-v8a und x86_64); Modell `flownet` (10,6 MB) liegt in der App und wird einmalig in den App-Speicher entpackt – **komplett auf dem Gerät, ohne Internet** |
| **Hardwarebeschleunigung** | **GPU über Vulkan**, wenn vorhanden (auf dem S23 Ultra: Adreno 740) – die Rechenkerne werden zur Laufzeit übersetzt; Software-Vulkan (SwiftShader, llvmpipe) zählt nicht und führt zur CPU. Sonst **CPU** auf den großen Kernen (OpenMP). Die **NPU wird nicht genutzt**: ncnn hat keinen Zugang zur Hexagon-NPU; das wäre nur mit ONNX Runtime + QNN/NNAPI oder TFLite möglich (andere Modellformate, deutlich größer, in diesem Projekt nicht umgesetzt). Der GPU-Rechenweg wurde auf dem Entwicklungsrechner mit lavapipe (Software-Vulkan) gegen den CPU-Weg geprüft (max. Abweichung 3/255, Mittel 0,08 – fp16-Rundung) |
| **Rechengröße** | Export: längste Kante bis 1920 px (GPU) bzw. 1280 px (CPU; Speicher ~1,3 GB bei 1080p auf der CPU gemessen); Vorschau 960 px (GPU) bzw. 640 px (CPU) |

**Ablauf.** Für jedes Ausgabebild bestimmt das Tempo die Quellzeit; aus den echten Zeitstempeln der
Datei (auch bei variabler Bildrate) folgt, ob sie auf einem Quellbild liegt (± 2 % → Quellbild
unverändert) oder zwischen zwei (Anteil t → Zwischenbild). Die Zahl der Zwischenbilder ergibt sich
so automatisch aus Tempo und Projekt-Bildrate (30-fps-Quelle in 30-fps-Projekt: 50 % → jedes zweite
Bild neu, 25 % → drei von vier, 10 % → neun von zehn; 120-fps-Quelle bei 25 %: keine). Die beiden
Quellbilder kommen über denselben GPU-Dekoderweg wie die Vorschau (gleiche Farben) und werden beim
fortlaufenden Rechnen nur einmal dekodiert. **Szenenwechsel** (Helligkeitshistogramm > 0,3 und mittlere
Differenz > 30): kein Mischbild zweier Szenen, sondern das zeitlich nächste Quellbild.
**Export:** jedes Bild zur genauen Quellzeit neu in voller Rechengröße, unabhängig von der Vorschau.
**Vorschau:** Standbild sofort berechnet; Wiedergabe zeigt zwischengespeicherte Zwischenbilder
(JPEG, `cache/interpolation`, je Datei/Tempo/Bildrate/Größe, höchstens 1,5 GB, älteste zuerst
gelöscht), fehlende rechnet ein Hintergrund-Thread (eigener GL-Kontext, niedrige Priorität)
abschnittsweise ab der Abspielposition – bis dahin herkömmliche Zeitlupe; der Fortschritt steht im
Tempo-Bedienfeld.

**Messung auf dem Emulator** (Testvideo 640 × 360, 30 fps: Kameraschwenk, schnelle gemusterte
Scheibe, drehender Arm, zwei sich kreuzende Quadrate; Referenz = dieselbe Szene mit 120 fps
gerendert; 25 % → jedes Ausgabebild hat eine echte Referenz; PSNR, höher = näher an der Wahrheit):

| Verfahren | ganzes Bild | bewegte Objekte |
|---|---|---|
| **KI (RIFE v4.6)** | **34,1 dB** | **31,0 dB** |
| Überblenden der Nachbarbilder | 33,0 dB | 29,0 dB |
| Wiederholung (herkömmlich, ohne KI) | 31,1 dB | 26,9 dB |

Quellbilder in der KI-Ausgabe gleich der herkömmlichen Ausgabe (PSNR 40,8 / 55,6 / 42,8 dB – nur Kodierrauschen). Bildvergleich:
`vfi_vergleich_25prozent.png` (Referenz / KI / Wiederholung / Überblenden) in den
Geräte-Screenshots – KI ohne Doppelkonturen am Arm und an den Quadraten.

### Werkzeugleiste und Tempo (neu in 1.8.0)

**Bedienkonzept.** Die beiden früheren Menüreihen (allgemeine Funktionen und Clip-Kategorien) sind
zu **einer** Leiste zusammengelegt (`EditorToolbar` in `ToolPanel.kt`). Welche Einträge sie zeigt,
hängt nur vom Auswahlzustand der Timeline ab: `EditorUiState.selectionKind` wird im ViewModel aus
den Medientypen der ausgewählten Clips abgeleitet (`SelectionKind.NONE/VIDEO/AUDIO/TEXT`; gemischte
Auswahl mit Video zählt als Video, Ton mit verknüpftem Bild ebenfalls). Jede Art hat eine feste
Liste erlaubter Bedienfelder; ist das offene Bedienfeld für die neue Auswahl nicht erlaubt (z. B.
„Farbe“ und dann ein Audioclip antippen), schließt es das ViewModel – die Oberfläche zeigt also nie
ein Feld, das nicht zur Auswahl passt. Der Wechsel ist ein `AnimatedContent` mit Ausblenden
(100 ms) und verzögertem Einblenden (ab 110 ms), daher sind nie zwei Leisten gleichzeitig zu sehen.
Höhe 60 dp; die Breite wird nach Beschriftungslänge verteilt, passt es nicht (z. B. mit „Einfügen“
auf schmalen Geräten), lässt sich die Leiste schieben.

- **Keine Auswahl:** Medien (Medienpool), Importieren (Galerie/Fotoauswahl/Dateien), Text (neuer
  Text am Abspielkopf in der Bildmitte), Untertitel, Audio (Mixer, EQ, Effekte, SFX), Teilen (am
  Abspielkopf), Löschen (oberster Videoclip unter dem Abspielkopf samt verknüpftem Ton, sonst
  Tonclip), Einfügen (nur mit Zwischenablage), Vorschaubild.
- **Video-/Bildclip:** Schnitt (Teilen, Löschen, Ripple-Löschen, Trimmen, Kopieren/Einfügen,
  Duplizieren, ±1 Bild, Verknüpfen, Vorschaubild, Ersetzen – als flache Reihe über der Leiste),
  Audio, Text (Text über diesem Clip: ab dem Abspielkopf, wenn er im Clip steht, sonst ab
  Clipanfang, bis Clipende, höchstens 10 s), Effekte, Keyframes, Farbe, Maske, Tempo.
- **Audioclip:** Schnitt, Lautstärke, Audioeffekte, Keyframes, Tempo.
- **Textclip:** Text (Bearbeiten), Schnitt, Keyframes.
- **Querformat:** dieselbe Logik als senkrechte Leiste am Rand (Hochkant-Projekte) bzw. als
  4-spaltiges Raster über dem Bedienfeld (Querformat-Projekte). Die frühere Werkzeugreihe unter der
  Timeline entfällt – Vorschau und Timeline bekommen den Platz.

**Tempo.** (1.8.0; seit 1.9.0 10–400 %, siehe oben) `Clip.speed` und `Clip.preservePitch` im Projektmodell; alte Projekte laden
mit 1×. Die Quellzeit eines Zeitpunkts ist `sourceIn + (t − start) · speed`; `SpeedEdits.setSpeed`
lässt den Quellausschnitt gleich, setzt das Clipende bildgenau neu und schiebt spätere Clips
derselben Spur um die Längenänderung (gesperrte Spuren: keine Änderung). Teilen, Trimmen,
Keyframes, Übergänge, Filmstreifen und Wellenform rechnen über `sourceOffset`/`timelineOffset`.
Bild: Der Dekoder liest die umgerechnete Quellzeit. Ton: Für jedes Paar aus Medium, Tempo und Modus
rechnet `TimeStretch` einmal eine eigene PCM-Fassung (WSOLA, Fenster 2048, Schritt 1024, Suche
±480 Samples – Tonhöhe bleibt; oder Varispeed über den Resampler – Tonhöhe ändert sich) und legt
sie im Cache ab; Wiedergabe-Mixer und Export lesen diese Fassung wie jedes andere Medium. Beim
Ziehen am Regler wird erst gerechnet, wenn das Tempo 350 ms steht.

### 2.0000000 Masken (neu in 1.7.0)

**Bedienung:** Videoclip auswählen → **„Maske“** in der Clip-Werkzeugleiste.
Oben stehen die Formen zum Anlegen, darunter die Masken des Clips (Duplizieren, Löschen) und die
Reiter **Form**, **Kante** und – bei Freihand – **Pinsel**. In der Vorschau liegen Umriss und
Griffe über dem Bild: Fläche ziehen verschiebt, ein Kontrollpunkt formt, die Seitengriffe ändern
Breite oder Höhe, die Eckgriffe die Größe, der runde Griff dreht, zwei Finger skalieren und drehen.
Seiten- und Eckgriffe sitzen etwas außerhalb des Maskenfelds, damit sie die Kontrollpunkte nicht
verdecken. Antippen eines Punkts wählt ihn (Punkt einfügen/löschen, Ecke/rund), Antippen einer
anderen Maske wählt diese. Freihand: mit „Pinsel“ malen, mit „Radierer“ wegnehmen, „Bewegen“
verschiebt die gemalte Maske.

| Thema | Umsetzung |
|---|---|
| **Modell** | `ClipMask` in `ClipLook.masks` (Teil des Clips, des Undo-Verlaufs und der Projektdatei; alte Projekte laden unverändert). Koordinaten relativ zum **Clipbild** (Einheit = Bildhöhe des Clips): die Maske macht Lage, Größe und Drehung des Clips mit. Form = Kontrollpunkte (Rechteck/Quadrat 4 Ecken, Kreis/Ellipse 8 runde Punkte, Bézier-Kurve mit automatischen Anfassern – exakter Kreis bis auf < 0,1 %) bzw. Pinselstriche (Radius, Radieren) in einem lokalen Feld, darauf Scherung, Breite/Höhe, Drehung, Mittelpunkt. `MaskEdits` ändert alles rein funktional; Änderungen an animierten Eigenschaften setzen den Keyframe am Abspielkopf (Auto-Keyframe). |
| **Keyframes** | Im bestehenden Keyframe-System als eigene Eigenschaften je Maske (`mask:<id>:pos/size/rot/feather/shape`): erscheinen als Spuren im Keyframe-Editor (verschieben, löschen, Verläufe, kopieren/einfügen), Rauten an den Reglern. Form-Keyframes tragen die Lage aller Kontrollpunkte und werden Punkt für Punkt interpoliert; Punkt einfügen/löschen ändert alle Form-Keyframes mit. |
| **Kante** | Weiche Kante = Übergangsbreite (0–100 % = 0–½ Bildhöhe), umgesetzt als Gauß-Weichzeichnung der Deckung (σ = Breite/4). Kantenhärte = Kontrast um die Formkante (0 % fließend über die volle Breite, 100 % scharf an der Kante); die Formkante bleibt an derselben Stelle. Ohne weiche Kante bleibt die Kantenglättung der Rasterung (keine Treppen). |
| **GPU** | Je maskierter Ebene: Form mit Kantenglättung gerastert (Android-`Path`, 8 Bit, je Form und Größe zwischengespeichert – nur Form-Änderungen rastern neu), als Textur hochgeladen, auf der GPU weichgezeichnet, Härte/Umkehren/Deckkraft/Modus im Kombinations-Shader verrechnet; der Composite-Shader multipliziert das Alpha der Ebene. Untere Spuren scheinen durch – keine Markierung über dem Bild, sondern echte Transparenz. Funktioniert auch in Übergängen, im Vorschau-Editor und mit allen Effekten. |
| **Vorschau = Export** | Vorschau, Standbild und Export laufen durch denselben `TimelineRenderer`; Originaldateien werden nie verändert. |

### 2.000000 Text, Untertitel, automatische Untertitel und Exportformate (seit 1.6.0)

**Bedienung:** Werkzeugkategorie **„Text“** (hoch und quer) mit den Reitern Text, Stil, Animation,
Position und Untertitel; oben die Knöpfe „Text hinzufügen“, „Untertitel hinzufügen“ und
**„Automatische Untertitel“**. Textspuren sind violett, die Untertitelspur gelb mit eigenem Symbol.

| Thema | Umsetzung |
|---|---|
| **Modell** | `MediaType.TEXT`, Spurtypen `TEXT` und `SUBTITLE`; `Clip.text` (Text, Stil, globaler Stil ja/nein, Ein-/Ausblendung); `Timeline.subtitleStyle` – alles in der Projektdatei und im Undo-Verlauf. Alte Projekte laden unverändert. |
| **Darstellung** | `TextRendering` berechnet je Bild Lage, Größe, Drehung, Deckkraft und Animation (eine Rechnung für Vorschau und Export); `TextBitmapRenderer` zeichnet mit `StaticLayout` (Box, Umrandung, Schatten, Abstände) in eine Textur, die der GPU-Compositor über alle Videoebenen legt – erst Textspuren, dann Untertitel. Größe in Punkt bezogen auf 1080 px kurze Kante, daher gleiches Bild in jeder Exportauflösung. |
| **Schriften** | Acht Familien als OFL-Dateien in `engine/android/src/main/assets/fonts` (je Familie regular/bold/italic/bolditalic, Lizenz beiliegend). Fehlende Schnitte (Oswald kursiv, Bebas Neue fett/kursiv) bildet Android nach. Eigene Schriften werden nach Prüfung der Dateikennung nach `files/fonts` kopiert und stehen in allen Projekten bereit. |
| **Untertitel bearbeiten** | Antippen eines Untertitelclips öffnet das Fenster: Text (mehrzeilig), Start/Ende auf das Bild genau, ±-Verschieben, „Teilen“ (am Abspielkopf bzw. an der nächsten Wortgrenze), „Mit nächstem zusammenfügen“, „Löschen“, „Eigener Stil“. „Globaler Stil“ wirkt auf alle Untertitel ohne eigenen Stil. |
| **Automatische Untertitel** | Ablauf: Quelle (Mix aller hörbaren Spuren oder eine Spur), Bereich (alles oder Auswahl), Sprache (automatisch, Deutsch, Englisch, weitere), Modell → Ton wird über den Mixer gemischt, auf 16 kHz mono gebracht und in Stücke von höchstens 120 s an leisen Stellen geteilt → whisper.cpp (v1.9.6, eingebaut über JNI) mit Wort-Zeitstempeln, höchstens 42 Zeichen je Untertitel, Zeiten auf den hörbaren Teil begrenzt → Untertitelspur (vorhandene im Bereich wahlweise ersetzt, ein Undo-Schritt). Läuft in einem Hintergrund-Thread, Fortschrittsbalken mit Phase und Abbrechen; die App bleibt bedienbar. |
| **Datenschutz** | Keine Cloud. Vor dem Download eines Modells (tiny ca. 30 MB, base ca. 56 MB, small ca. 181 MB von `huggingface.co/ggerganov/whisper.cpp`) erscheint eine Rückfrage; ohne Zustimmung wird nichts geladen. Alternativ „Modelldatei importieren“. Die Berechtigung INTERNET dient nur diesem Download. |
| **Exportfenster** | Umschalter **Video / Nur Audio**. Video: „Dateiformat“ (MP4, MOV, MKV, WebM), „Videocodec“ – nur Kombinationen, die Container und Encoder können; nicht mögliche werden mit Grund ausgegraut. „Untertitel“: nicht einbrennen / einbrennen, zusätzlich SRT-Datei. Nur Audio: MP3 oder WAV mit Bitrate bzw. Bittiefe, Abtastrate, Kanäle, geschätzter Größe. |
| **Container** | MP4 und WebM über `MediaMuxer`; MOV = gleiche ISO-Boxen mit QuickTime-Kennung (`ftyp qt  `); MKV über den eigenen `MatroskaWriter` (H.264/H.265/AV1/VP9, AAC/Opus, Cues). WebM verlangt Opus-Ton bei 48 kHz. AV1 in MP4 erst ab Android 14. |
| **Ablage** | Videos in `Movies/VideoEditor`, Audio in `Music/VideoEditor`, SRT in `Download/VideoEditor`. |

### 2.00000 Originalquelle, Speichern und Galerie-Import (seit 1.5.0)

**Export-Einstellung „Originalquelle“** (ganz oben im Export-Fenster)

| Schritt | Umsetzung |
|---|---|
| **Referenz** | Das Hauptvideo ist das Video mit dem größten Anteil an den Videospuren (bei Gleichstand das früher beginnende); ohne Video auf der Timeline das einzige Video im Medienpool. Sonst erscheint eine Meldung („kein Video“ bzw. „nicht eindeutig: mehrere Videos im Medienpool, aber keins auf der Timeline“) und die Einstellungen bleiben. |
| **Auslesen** | Direkt aus der Datei (`MediaProbe.inspect`): MediaExtractor (Codec, Bitrate je Spur, Bildrate, Farbübertragung HLG/PQ und HEVC-Profil für HDR/10 Bit, Abtastrate, Kanäle, Audiobitrate) und MediaMetadataRetriever (Drehung, Gesamtbitrate, Bildanzahl). Fehlt die Spurbitrate: Gesamtbitrate minus Ton, sonst Dateigröße/Dauer. Ist die Datei nicht lesbar, werden die beim Import gespeicherten Angaben verwendet (und das angezeigt). Kein Wert führt zum Absturz; unbekannte Werte werden als „nicht auslesbar“ angezeigt. |
| **Übernehmen** | Auflösung (1080p/4K, wenn genau passend, sonst individuell), Seitenverhältnis, Bildrate, Video-Codec, **feste Videobitrate** (`ExportSettings.videoBitrateKbps`), **Abtastrate** und **Kanäle** des Tons (`audioSampleRate`, `audioChannels` – vorher nur aus dem Projekt) und Audiobitrate. Die Export-Engine verwendet genau diese Felder (MediaFormat `KEY_BIT_RATE`, AAC-Format, Resampling). Dateiname bleibt. |
| **Nächstbeste Wahl** | Ungerade Kanten → gerade; über 4096 px → proportional verkleinert; > 60 fps → 60; 23,976/29,97 fps → 24/30 („nur ganzzahlige Bildraten“); AV1/VP9 → H.265 bzw. H.264; H.265 ohne Encoder → H.264 mit für vergleichbare Qualität umgerechneter Bitrate (÷ 0,6); Bitrate über der Encoder-Grenze → Grenze; 32 kHz → 44,1 kHz; 5.1 → Stereo; Audiobitrate → nächste Stufe; HDR/10 Bit → SDR 8 Bit (Hinweis). Schafft der Encoder die Kombination nicht, werden stufenweise Codec, Bildrate und Bildgröße gesenkt (Zeile „Gerät“). Jede Zeile zeigt ✓ (exakt) oder ≈ (angepasst) mit Begründung. |
| **Danach** | Alle Einstellungen bleiben von Hand änderbar; eine Qualitätsstufe ersetzt die feste Bitrate („Wie Quelle“), die Anzeige vermerkt „danach von Hand geändert“. |

**Speichern**

| Bereich | Umsetzung |
|---|---|
| **Was gespeichert wird** | Das ganze `Project` als JSON: Name, Einstellungen, Medienpool (nur **Verweise** auf die Dateien – nichts wird kopiert), alle Spuren mit Stumm/Solo/Sperre/Sichtbarkeit/Lautstärke/Panorama/Effektketten, alle Clips mit Lage, Länge, Quell-In, Verknüpfung, Lautstärke, Fades, Look (Farbe, Räder, Kurven, LUT-Zuordnung, Effekte, Transformation), Übergänge und Keyframes; neu die **Ansicht** (`ProjectView`: Abspielposition, Zoom und Bildlauf der Timeline, Magnet, verknüpfte Auswahl, Auswahl). Die Ansicht ist kein Bearbeitungsschritt (kein Undo, keine Revision). |
| **Wann** | Nach jeder Bearbeitung (gebündelt, immer der neueste Stand), zusätzlich alle 20 s, wenn sich etwas geändert hat oder ein Versuch fehlgeschlagen ist, beim Wechsel in den Hintergrund und beim Schließen des Editors; „Speichern“ schreibt sofort. Ausnahme: offener Vorschau-Editor (dort gilt Abbrechen/Übernehmen). |
| **Anzeige** | Speichern-Knopf in der Kopfzeile (auch im Vollbild-Schnittmodus) mit Punkt: grün gespeichert, gelb ungespeichert/läuft, rot Fehler; Bedienungshilfe-Text „Gespeichert 14:03:12“. Bei Hand: Meldung „Projekt gespeichert“. Fehler: „Speichern fehlgeschlagen: <Grund>. Deine Änderungen sind noch im Editor …“ und automatische Wiederholung. |
| **Sicheres Schreiben** | Neuer Stand → Probe-Einlesen → temporäre Datei mit `fsync` → Größenprüfung → bisheriger Stand als `.bak` → atomares Umbenennen. Beim Laden: beschädigte oder fehlende Projektdatei → Sicherung (Hinweis auf der Startseite). Löschen entfernt auch die Sicherung. |
| **Absturz/Neustart** | Das offene Projekt wird synchron in den SharedPreferences vermerkt und erst beim regulären Schließen des Editors gelöscht. Steht der Vermerk beim nächsten Start noch da (Absturz, vom System beendet), zeigt die Startseite „Weiter bearbeiten: <Projekt> · gespeichert <Zeit>“; das Projekt öffnet an der gespeicherten Abspielposition mit Zoom. |
| **Fehlende Medien** | Beim Öffnen und bei jeder Rückkehr in die App werden alle Mediendateien geprüft. Fehlt eine: Hinweis „N Mediendateien fehlen · Neu zuordnen“ → Liste mit „Datei wählen“ je Eintrag (Dateiauswahl mit dauerhafter Freigabe, passender Medientyp). Die Datei bekommt dieselbe Medien-ID – alle Clips bleiben mit Lage, Länge und Einstellungen verbunden; ist die neue Datei kürzer, wird das gemeldet. |

**Import über die Galerie**

| Weg | Umsetzung |
|---|---|
| **Galerie** | `ACTION_GET_CONTENT` (`*/*` mit `EXTRA_MIME_TYPES` video/image, `EXTRA_ALLOW_MULTIPLE`) über die App-Auswahl des Systems – so ist die Samsung Galerie (oder Google Fotos, Dateien) direkt wählbar. |
| **Fotoauswahl** | `PickMultipleVisualMedia` (Android Photo Picker; auf Geräten ohne ihn fällt AndroidX auf `ACTION_OPEN_DOCUMENT` zurück). Keine Berechtigung nötig, dauerhafte Freigabe. |
| **Dateien** | `ACTION_OPEN_DOCUMENT` (`OpenMultipleDocuments`) für Videos, Bilder und Audio, dauerhafte Freigabe. |
| **Im Editor** | Werkzeug **„Importieren“** (Schnitt): gleiche drei Wege, Medien kommen ins geöffnete Projekt, an das Ende der Timeline (Video mit Ton, Bilder, Audio) – ein Undo-Schritt, Fortschritt oben im Editor. |
| **Von außen** | `ACTION_SEND`, `ACTION_SEND_MULTIPLE` (video/image/audio, `multipart/mixed`), `ACTION_EDIT` („Bearbeiten in …“ der Galerie) und `ACTION_VIEW` – die Medien landen ohne zweite Auswahl im Fenster „N Medien übernehmen“; wird gerade ein Projekt bearbeitet, ist es dort vorgewählt. |
| **Zugriff** | Wie seit 1.3.0: dauerhafte URI-Freigabe, wo möglich; Mediathek-URIs (Galerie) mit `READ_MEDIA_VIDEO/IMAGES/AUDIO` (wird beim Import erfragt) bzw. `READ_EXTERNAL_STORAGE` bis Android 12; sonst Kopie in den App-Speicher. Formate werden vor dem Import erkannt; nicht unterstützte oder unlesbare Dateien werden mit Namen gemeldet. |


### 2.0000 Vorschau-Editor für Farbe und Effekte (neu in 1.4.0)

| Bereich | Umsetzung |
|---|---|
| **Automatisch öffnen** | Die Großansicht erscheint, sobald Farb- oder Effekteinstellungen geöffnet werden: Kategorie **Farbe** (Korrektur mit Belichtung, Helligkeit, Kontrast, Sättigung, Weißabgleich (Farbtemperatur, Tönung), Farbton, Schatten, Lichter, Schärfe, Vignette; Farbräder; Kurven; LUT-Auswahl), in der Kategorie **Effekte** „+ Effekt“ (z. B. Blur, Glow) oder „<Effekt> bearbeiten“. Bearbeitet werden die ausgewählten Bildclips; ist keiner ausgewählt, der sichtbare Clip am Abspielkopf (sonst der erste). Liegt der Abspielkopf außerhalb des Clips, springt die Vorschau hinein (höchstens 1 s hinter den Anfang). Übergänge und Transform bleiben im normalen Effekte-Bedienfeld. |
| **Aufteilung** | Berechnet aus Bildschirm und Projektformat (`StudioLayout`): Die Vorschau bekommt so viel Fläche, wie das Bild nutzen kann, die Regler eine bedienbare Mindestgröße. **Hochformat:** Kopfzeile, Vorschau über die volle Breite, Positionsleiste, darunter Ansicht-Umschalter, Bereiche und Regler; die Regler behalten mindestens 236 dp Höhe (gut sechs Regler ohne Blättern), ein 16:9-Bild braucht nur seine Höhe, den Rest bekommen die Regler; auf sehr kleinen Bildschirmen bleibt mindestens ein Drittel Vorschau. **Querformat:** Vorschau links über die volle Höhe, Reglerspalte rechts 300–440 dp breit (bei 16:9 etwa zwei Drittel der Breite für das Bild, bei 9:16 wird die Reglerspalte breiter, aber nicht über 440 dp). Keine Werkzeugleiste, keine Timeline, keine Projekt-Kopfzeile – nur Abbrechen, Clip, Übernehmen. |
| **Echtzeit** | Jede Änderung geht sofort an die GPU-Vorschau (dieselbe Bildberechnung wie Export). Während ein Regler gezogen wird, rechnet die Bildschirmvorschau in **halber Kantenlänge** (ein Viertel der Pixel) und skaliert hoch; 200 ms nach dem Loslassen (bzw. 450 ms nach der letzten Bewegung bei Farbrädern und Kurven) folgt das Bild in voller Auflösung. Anzeige oben rechts: „GPU · … ms“, im Entwurf „· ½“. Radien und Versätze sind auflösungsunabhängig, das Entwurfsbild sieht daher gleich aus. **Export und Standbilder rechnen immer in voller Auflösung** (eigener Renderer, der Entwurfsmodus gehört nur zur Bildschirmvorschau). |
| **Ansichten** | **Original** (Clip ohne Farbkorrektur und Effekte; Lage, Größe, Drehung und Deckkraft bleiben, damit nichts springt), **Bearbeitet**, **Vergleich** (links Original, rechts bearbeitet; Trennlinie mit Griff ziehen oder antippen). Der Vergleich rechnet beide Bilder auf der GPU und setzt sie per Framebuffer-Kopie zusammen – auch während der Wiedergabe. **„Nur Clip“** blendet andere Spuren und Übergänge aus; automatisch an, wenn der Clip an der Stelle von einer höheren Spur verdeckt ist oder seine Spur ausgeblendet ist. |
| **Bedienung** | Bereiche Korrektur (gruppiert: Licht, Farbe, Details), Farbräder, Kurven, LUT, Effekte (Liste mit aufklappbaren Reglern, Reihenfolge, an/aus, entfernen). Jede Einstellung hat ein eigenes **Zurücksetzen** (↺ am Zeilenende, je Farbrad, „Kanal zurücksetzen“ bei Kurven, „Keine LUT“), dazu „<Bereich> zurücksetzen“. Positionsleiste mit Wiedergabe und Schieberegler innerhalb des Clips. **◀ ▶** wechselt zum vorherigen/nächsten Bild- oder Videoclip; die Vorschau springt mit. |
| **Abbrechen / Übernehmen** | Alles zwischen Öffnen und Schließen ist ein Bearbeitungsvorgang. Während er läuft, wird nichts gespeichert („● Geändert“ in der Kopfzeile). **Abbrechen** setzt Look und Keyframes aller dabei gezeigten Clips auf den Stand beim Öffnen zurück und stellt den Undo-Verlauf wieder her. **Übernehmen** speichert dauerhaft im Projekt und legt **einen** Undo-Schritt für den ganzen Vorgang an. Zurück-Taste: ohne Änderungen schließen, sonst Rückfrage „Änderungen übernehmen?“ (Übernehmen / Verwerfen). Beim Drehen bleibt alles offen. |

### 2.000 Startseite, Medienimport und Projektverwaltung (neu in 1.3.0)

| Bereich | Umsetzung |
|---|---|
| **Startseite** | Kopfzeile mit Version, zwei große Kacheln **„Neues Projekt“** und **„Videos importieren“**, darunter die SFX-Bibliothek und „Zuletzt bearbeitet“ (bis 8 Projekte, „Alle Projekte“ öffnet den Projektbrowser mit Suche und Sortierung). |
| **Neues Projekt** | Pop-up **„Neues Projekt erstellen“** mit dem Eingabefeld „Projektname eingeben“ (Tastatur öffnet sich sofort) und den Schaltflächen **OK** und **Abbrechen**. OK ist gesperrt, solange der Name leer ist oder nur aus Leerzeichen besteht („Der Projektname darf nicht leer sein“); Namen werden bereinigt (doppelte Leerzeichen, höchstens 60 Zeichen). Abbrechen legt nichts an. OK legt das Projekt an (16:9, 1920 × 1080, 30 fps – änderbar in den Projekteinstellungen) und öffnet den Editor. Dasselbe Pop-up im Projektbrowser. Die frühere eigene Seite „Neues Projekt“ mit Format-, Auflösungs- und Bildratenwahl ist damit ersetzt (Format: Projekteinstellungen oder automatisch beim Import). |
| **Videos importieren** | Öffnet die Android-Dateiauswahl (Storage Access Framework – zeigt Galerie/Fotos, Downloads, Cloud-Speicher) mit **Mehrfachauswahl** für Videos, Bilder und Audio. Danach fragt das Fenster „N Medien übernehmen“: **neues Projekt** (Name vorbelegt mit „Import <Datum>“, änderbar; Format und Bildrate vom ersten Video, hochkant → 9:16, quadratisch → 1:1, sonst 16:9) oder eines der **5 zuletzt bearbeiteten Projekte** (also auch das gerade geöffnete). „Übernehmen“ zeigt den Fortschritt, legt die Medien in den Medienpool, hängt sie in der gewählten Reihenfolge an die Timeline (Video mit Ton auf V1 + A1, Bilder auf V1, Audio auf A2) und öffnet das Projekt. Nicht unterstützte oder unlesbare Dateien werden mit Namen gemeldet. |
| **Teilen aus der Galerie** | Die App ist Ziel für `ACTION_SEND` und `ACTION_SEND_MULTIPLE` (Videos, Bilder, Audio) sowie „Öffnen mit“ (`ACTION_VIEW`) für Videos – Eintrag „Im Video Editor schneiden“. Alle geteilten Dateien landen im selben Fenster „N Medien übernehmen“; läuft die App schon (auch im Editor), wechselt sie dafür zur Startseite. |
| **Dateiberechtigung** | Damit ein Projekt dauerhaft funktioniert, braucht jede Datei einen bleibenden Lesezugriff: Dateien aus der Dateiauswahl erhalten eine dauerhafte URI-Berechtigung. Für geteilte Mediathek-Dateien fragt die App nach `READ_MEDIA_VIDEO`/`READ_MEDIA_IMAGES`/`READ_MEDIA_AUDIO` (Android 13+) bzw. `READ_EXTERNAL_STORAGE` (bis Android 12); mit Berechtigung genügt der Mediathek-Verweis. Ohne Berechtigung oder bei Dateien mit nur vorübergehender Freigabe (z. B. aus Cloud- oder Messenger-Apps) wird die Datei in den App-Speicher kopiert (`files/media/imported`, erst `.part`, dann umbenannt). Originale werden nie verändert. |
| **Projekt-Vorschaubild** | Automatisch aus dem **ersten geeigneten Videoclip** der Timeline (frühester Start, bei Gleichstand die obere sichtbare Spur; Bild etwas hinter dem Clipanfang, höchstens 1 s), sonst aus dem ersten Bildclip, sonst aus dem ersten Video bzw. Bild im Medienpool. Im Editor macht das Werkzeug **„Vorschaubild“** (Kategorie Schnitt) das aktuelle Bild am Abspielkopf – mit allen Ebenen, Farbe und Effekten – zum Vorschaubild; „Automatisches Vorschaubild“ im Kachelmenü nimmt das zurück. Ohne Medien ein neutraler Platzhalter (Seitenverhältnis des Projekts). Gespeichert als JPEG (längste Seite 640 px) in `files/thumbnails/projects/<id>.jpg` mit einer Quellangabe daneben; ein neues Bild entsteht nur, wenn sich der erste Clip (Datei oder Ausschnitt) ändert. Vorschaubilder gelöschter Projekte werden entfernt. |
| **Projektkachel** | Vorschaubild (16:10, zugeschnitten) mit Seitenverhältnis oben links und Dauer unten rechts, darunter Projektname, Format (z. B. „9:16 · 1080p · 30 fps“) und „Bearbeitet vor 5 Min.“. Menü ⋮: **Öffnen, Umbenennen** (gleiches Pop-up, leere Namen gesperrt), Projekteinstellungen, ggf. „Automatisches Vorschaubild“, **Löschen** (mit Rückfrage). Antippen öffnet das Projekt. Im Projektbrowser dieselben Angaben als Listenzeile. |

### 2.00 SFX-Bibliothek (seit 1.2.0)

| Bereich | Umsetzung |
|---|---|
| **Zugang** | Startseite: Kachel **„SFX-Bibliothek“**. Im Editor: Kategorie **Audio → Reiter „SFX“** (Suche, Kategorien, Liste) und dort „Verwalten“ für die volle Bibliothek. |
| **Import** | Schaltfläche „Soundeffekte importieren“ öffnet den Android-Dateimanager mit **Mehrfachauswahl**. Unterstützt: **WAV, MP3, AAC, M4A** (nach Endung, sonst MIME-Typ). Andere Dateien (z. B. OGG, FLAC, Videos) werden mit Namen als „nicht unterstützt“ gemeldet, beschädigte als „nicht lesbar“, schon vorhandene (gleicher Name und Größe) als „bereits vorhanden“. Fortschritt „Importiere 2 von 5 …“, danach eine Zusammenfassung. |
| **Dauerhafte Speicherung** | Jede Datei wird **kopiert** nach `files/sfx/<id>.<endung>` im privaten App-Speicher (erst als `.part`, dann umbenannt). Das Original wird nur gelesen – nicht verändert, nicht verschoben, nicht gelöscht. Das Inhaltsverzeichnis `files/sfx/library.json` (Name, Kategorie, Dauer, Format, Abtastrate, Kanäle, Größe, Originalname) wird atomar geschrieben. Die Bibliothek ist unabhängig von Projekten und übersteht App-Neustarts und Updates. |
| **Verwaltung** | **Umbenennen** (Menü ⋮), **Kategorien** erstellen („+ Kategorie“ oder beim Zuweisen „Neue Kategorie …“), zuweisen, nach Kategorie filtern („Alle“, jede Kategorie, „Ohne Kategorie“), Kategorie löschen (Soundeffekte bleiben). **Suche** über Name, Originaldateiname, Kategorie und Format – alle Wörter müssen passen, Groß-/Kleinschreibung und Umlaute egal („tur“ findet „Tür“). |
| **Anhören** | Abspielen/Pause je Soundeffekt mit eigenem Player (Media3); ein anderer Soundeffekt ersetzt den laufenden, nach dem Ende spielt erneutes Antippen von vorn. Im Editor hält das Anhören die Timeline-Wiedergabe an und umgekehrt. |
| **Wellenformen** | Aus dem Ton berechnet (derselbe Wellenform-Cache wie in der Timeline), als Vorschaubild in jeder Zeile; beim Anhören zeigt sie die Abspielposition. |
| **In die Timeline** | **Antippen** → Dialog **„Zur Timeline hinzufügen“**: Audiospur wählen (vorgeschlagen: erste freie, nicht gesperrte Spur am Abspielkopf; gesperrte Spuren nicht wählbar), Anhören, Einfügen am Abspielkopf. **Lange drücken und ziehen**: Eine Karte mit Name, Wellenform, Zielspur und Zeitcode folgt dem Finger; auf der Zielspur erscheint ein grüner Rahmen in der Länge des Soundeffekts; Loslassen fügt ihn genau dort ein (auf ein Bild gerundet). Funktioniert in der Übersicht und in der Einzelspur-Ansicht, hoch und quer. Ist die Stelle belegt, weicht der Clip auf die nächste freie Audiospur aus, notfalls auf eine neue. |
| **Normaler Audioclip** | Der Soundeffekt kommt einmal in den Medienpool des Projekts (`sfx-<id>`, mehrfaches Einfügen nutzt denselben Eintrag) und ist ein gewöhnlicher Audioclip: verschieben, trimmen, teilen, löschen, Lautstärke, Fades, Keyframes, Spureffekte, Export – mit Rückgängig. |
| **Löschen ohne Schaden** | Vor dem Löschen prüft die App alle Projekte und nennt die, die den Soundeffekt verwenden. Gelöscht wird nur der Bibliothekseintrag; die Audiodatei bleibt liegen, solange ein Projekt auf sie verweist. Beim App-Start räumt die App den SFX-Ordner auf: entfernt werden nur Dateien, die weder in der Bibliothek stehen noch von irgendeinem Projekt verwendet werden (und keine, die jünger als 10 Minuten sind). Dass der Rückgängig-Verlauf eines offenen Editors noch auf eine Datei zeigt, ist dabei ausgeschlossen – beim Start gibt es noch keinen. |

### 2.0 Querformat-Schnittmodus (seit 1.1.0)

| Bereich | Umsetzung |
|---|---|
| **Automatik** | Die Schnittoberfläche entscheidet anhand der tatsächlich verfügbaren Fläche (breiter als hoch = Querformat). Beim Drehen erscheint sofort der Vollbild-Schnittmodus: Status- und Navigationsleiste werden ausgeblendet (Wischen vom Rand zeigt sie kurz), die normale Kopfzeile wird durch eine schmale Steuerzeile ersetzt. Die Startseite ist im Editor ohnehin nicht zu sehen. |
| **Hochkant-Projekte (9:16, 4:5 …)** | Vorschau **ganz rechts über die volle Bildschirmhöhe** (Pixel 6: Bild 222 × 395 dp), Schnittfläche links mit dem gesamten übrigen Platz (73 %). Am linken Rand eine Leiste mit den sechs Kategorien; Schnittwerkzeuge liegen unter der Timeline, Bedienfelder (Audio, Farbe, Effekte, Keyframes) öffnen sich zwischen Leiste und Timeline und schließen sich durch erneutes Antippen der Kategorie. |
| **Querformat-Projekte (16:9, 21:9, 1:1 …)** | Vorschau **oben rechts**, nur so breit wie nötig (36 % der Breite, mindestens 264 dp, höchstens 45 %; Pixel 6: Bild 312 × 176 dp), darunter in derselben Spalte die Werkzeuge bzw. das Bedienfeld. Die Timeline bekommt die volle Höhe links (Pixel 6: 584 dp breit). |
| **Aufteilung** | Berechnet in `core/model/EditorLayout.kt` (reine Funktion, Unit-Test für fünf Bildschirmgrößen und fünf Seitenverhältnisse): Passt die Vorschau mit voller Höhe in höchstens 42 % der Breite, wird sie hochkant über die volle Höhe gezeigt, sonst gestapelt. Das Bild behält immer exakt das Projekt-Seitenverhältnis; die Drehung ändert nur die Anordnung, nie das Video. |
| **Steuerzeile** | Zeitcode, Zum Anfang/Ende, ±1 Bild, Wiedergabe, Pegel, Rückgängig/Wiederholen, Hilfslinien, Projekteinstellungen, „Vollbild beenden“, Export. Auf schmalen Schnittflächen wandern seltene Aktionen in „Weitere Aktionen“ (⋮); Wiedergabe, Bildschritt, Rückgängig, Vollbild beenden und Export bleiben immer direkt erreichbar. |
| **Einzelspur** | Querformat: vergrößerte Spur links, Vorschau rechts (Anordnung wie oben). Hochformat: Vorschau oben, darunter die Spur mit mehr als 45 % der Bildschirmhöhe. Zurück zur Gesamtübersicht wie bisher über „Übersicht“ (oben und unten rechts), System-Zurück, Wischen nach unten oder Doppeltippen. |
| **Manuell** | Hochformat-Kopfzeile: „Vollbild-Schnittmodus“ – dreht ins Querformat (auch bei gesperrter Bildschirmdrehung) und blendet die Leisten aus. „Vollbild beenden“ hebt das auf; im Querformat erscheint dann die bisherige Querformat-Ansicht (Vorschau links oben, Werkzeuge rechts, Timeline unten), die ihrerseits über „Vollbild-Schnittmodus“ wieder in den Vollbildmodus wechselt. Nach dem nächsten Drehen ins Hochformat ist die Automatik wieder aktiv. |
| **Nichts geht verloren** | Die Aktivität wird beim Drehen nicht neu erzeugt; Projekt, Abspielposition, Wiedergabe, Auswahl, Zwischenablage, Undo-Verlauf, aktive Kategorie und offene Bedienfelder liegen im ViewModel. Bildlauf und Zoom beider Timeline-Ansichten werden oberhalb der Anordnung gehalten; nach einer Größenänderung bleibt der Abspielkopf sichtbar. Die GPU-Bildfläche wird bei der Umordnung neu an die laufende Engine angebunden (kein Neustart, Dekoder bleiben offen); ein Standbild bleibt dabei stehen, bis das neue Bild vollständig ist. Ein Finger, der beim Drehen gerade einen Clip zieht, wird vom System abgebrochen – der Zug wird dann nicht übernommen. |
| **Bildschirmgrößen** | Geprüft auf dem Emulator mit Pixel-6-Profil (914 × 411 dp quer), als kleines Handy (`wm size 720x1280`, 640 × 360 dp) und als Tablet (`wm size 1600x2560`, 1280 × 800 dp), jeweils mit 9:16- und 16:9-Projekt, Übersicht und Einzelspur; dazu Paparazzi-Bildschirmfotos für Nexus 5, Pixel 6 und Pixel C in beiden Ausrichtungen. |

### 2.1 Export (seit 0.11.0)

| Option | Auswahl |
|---|---|
| **Auflösung** | 1080p, 4K (2160p) oder individuell (Breite × Höhe, 128 … 4096, gerade Kantenlängen) |
| **Seitenverhältnis** | 16:9 (1920 × 1080 / 3840 × 2160), 9:16 (1080 × 1920 / 2160 × 3840), 1:1 (1080 × 1080 / 2160 × 2160) |
| **Bildrate** | 24, 25, 30, 50, 60 fps |
| **Video** | H.264 (AVC) oder H.265 (HEVC, nur wenn das Gerät einen Encoder hat – sonst ausgegraut mit Hinweis); Qualität Niedrig/Mittel/Hoch = 0,06/0,10/0,16 bit je Pixel und Bild (H.265: 60 % davon), z. B. 1080p30 Mittel = 6,2 Mbit/s |
| **Audio** | AAC-LC Stereo 48 kHz, 96/128/160/192/256/320 kbit/s |
| **Datei** | MP4, Name frei wählbar (sonst Projektname + Zeit), gespeichert in der Mediathek unter **Filme/VideoEditor** |

| Bereich | Umsetzung |
|---|---|
| **Gleiche Berechnung wie die Vorschau** | Der `TimelineRenderer` (neu herausgelöst aus der Vorschau) zeichnet jedes Bild: alle sichtbaren Videospuren von unten nach oben mit Überlagerung, Übergängen (`TransitionLayout`), Farbkorrektur, Kurven, LUT, Effekten, Transformation und Keyframes (`Clip.lookAt`). Vorschau und Export benutzen genau diese Klasse; der Export zeichnet direkt in die Eingabefläche des Video-Encoders (EGL, ohne Umweg über die CPU) und wartet bei jedem Bild, bis jede Quelle ihr exaktes Bild hat. Bildzeitpunkte = die Bildanfänge, auf die auch der Abspielkopf einrastet. Andere Seitenverhältnisse als das Projekt werden wie in der Vorschau eingepasst. |
| **Ton** | Derselbe `AudioMixer` wie bei der Wiedergabe (alle hörbaren Audiospuren, stumm/solo, Lautstärke, Panorama, Fades, Keyframe-Hüllkurven, Spur- und Master-Effektketten, Limiter) rechnet blockweise mit und läuft dem Bild 200 ms voraus; 16-Bit-PCM → AAC. |
| **Encoder** | Auswahl aus den Encodern des Geräts: Hardware zuerst, geprüft auf Größe und Bildrate; scheitert ein Encoder beim Start, wird der nächste versucht. Ein Schlüsselbild je Sekunde. Kann ein Encoder ein Hochkantformat nur quer, wird quer kodiert und als 90° gedreht markiert – Player zeigen es hochkant. |
| **Fortschritt** | Phase (Vorbereiten, Rendern, Abschließen, In Mediathek speichern), Prozent, Bild x von y, vergangene Zeit, **geschätzte Restzeit** (aus dem bisherigen Tempo), Encoder (Hardware/Software) und GPU. |
| **Abbrechen** | Jederzeit (Dialog oder Benachrichtigung): Encoder und GPU werden sauber freigegeben, die halbfertige Datei gelöscht, in der Mediathek entsteht nichts. |
| **Im Hintergrund** | Der Export gehört der App, nicht dem Editor: Dialog schließen, Editor verlassen – er läuft weiter (Leiste mit Fortschritt im Editor). Ein Vordergrund-Dienst hält die App am Leben und zeigt Fortschritt, Restzeit und „Abbrechen“ in der Benachrichtigung; der Bildschirm bleibt während des Exports an. |
| **Mediathek** | Android 10+: MediaStore-Eintrag (zunächst „ausstehend“, erst nach vollständiger Kopie sichtbar) in Filme/VideoEditor. Android 8/9: Filme-Ordner mit Speicherberechtigung (wird beim Start erfragt) und Medienscanner. Nach dem Export: Ansehen und Teilen. |
| **Fehler** | Verständliche Meldungen statt Absturz: leere Timeline, fehlendes oder nicht mehr lesbares Medium (mit Name), Ton nicht lesbar, ungültige Auflösung/Bildrate/Bitrate, Codec oder Größe vom Gerät nicht unterstützt (mit dem Höchstmaß des Encoders, z. B. 4K auf Geräten ohne 4K-Encoder), zu wenig Speicher, Encoder-/GPU-/Schreibfehler (mit Details), zweiter Export während eines laufenden. |

### 2.2 Keyframes (seit 0.10.0)

| Eigenschaft | Wert | Wirkt auf |
|---|---|---|
| **Position** | X und Y in % der Bildbreite/-höhe (ein Keyframe enthält beide) | Bild |
| **Skalierung** | 10 … 400 % | Bild |
| **Rotation** | −360 … 360° (volle Drehungen möglich) | Bild |
| **Transparenz** | 0 … 100 % Deckkraft | Bild |
| **Effektintensität** | 0 … 100 % je Videoeffekt (skaliert die Stärke: Blur-Radius, Glow-Stärke, Korn, Versatz …; 0 % = aus) | Bild |
| **Lautstärke** | −60 … +12 dB, zur Clip-Lautstärke addiert | Ton |

| Verlauf | Kurve (vom Keyframe bis zum nächsten) |
|---|---|
| **Linear** | gleichmäßig |
| **Ease In** | langsamer Start, dann schneller (kubisch) |
| **Ease Out** | schneller Start, sanftes Ende |
| **Ease In/Out** | sanfter Start und sanftes Ende |

| Bereich | Umsetzung |
|---|---|
| **Modell** | `Clip.keyframes`: je Eigenschaft eine nach Zeit sortierte Liste `Keyframe(Quellzeit, Wert, Wert Y, Verlauf)` (`core/model/Keyframes.kt`). Keyframes hängen an der **Quellzeit**: Trimmen, Teilen und Verschieben des Clips lassen die Animation am Bildinhalt bzw. Ton. Vor dem ersten und nach dem letzten Keyframe wird der Wert gehalten. Nicht animierte Eigenschaften behalten ihren festen Wert aus der Transformation. Die bisherigen Lautstärke-Keyframes werden beim Laden übernommen. |
| **Setzen** | Raute im Keyframe-Editor oder neben jedem Regler im Effekte → Transform-Reiter: setzt am Abspielkopf einen Keyframe mit dem aktuellen Wert (das Bild ändert sich dabei nicht) bzw. entfernt ihn. Ist eine Eigenschaft animiert, setzt jeder Regler am Abspielkopf automatisch einen Keyframe (oder ändert den vorhandenen). Ein neuer Keyframe übernimmt den Verlauf des Abschnitts, in den er fällt. |
| **Verschieben** | Raute in der Spur waagerecht ziehen: rastet auf Bildanfänge ein; sind mehrere ausgewählt, wandern alle gemeinsam (auch über Eigenschaften und Clips hinweg), begrenzt auf den Clip; landet ein Keyframe auf einem anderen, ersetzt er ihn. In der aktiven Spur (Kurvenansicht) ändert senkrechtes Ziehen den Wert. |
| **Löschen, Kopieren, Einfügen** | Ausgewählte Keyframes (sonst der am Abspielkopf) löschen. Kopieren nimmt die Auswahl, ohne Auswahl alle Keyframes der aktiven Eigenschaft. Einfügen ab dem Abspielkopf in die ausgewählten Clips, mit gleichen Abständen und Verläufen: Bild-Eigenschaften in den Bildclip, Lautstärke in den Tonclip, Effektintensität in denselben Effekt oder den ersten Effekt gleicher Art. Alles mit Rückgängig. |
| **Keyframe-Editor** | Neue Kategorie **Keyframes**: für den gewählten Bildclip und seinen Ton je Eigenschaft eine Spur über die Cliplänge mit Rauten, Abspielkopf und Werteverlauf (Linear/Ease sichtbar). Die aktive Spur ist größer und zeigt die Kurve maßstäblich. Antippen einer Raute wählt sie und springt hin (bei „Mehrfach“ zur Auswahl hinzufügen), Antippen einer freien Stelle springt dorthin, Ziehen auf freier Fläche scrubbt. Kopfzeile: vorheriger/nächster Keyframe, Keyframe setzen/entfernen, Kopieren, Einfügen, Löschen; darunter die vier Verläufe; unten die Werte am Abspielkopf. |
| **Timeline** | Rauten oben im Videoclip (alle animierten Bild-Eigenschaften) mit einer Linie über den animierten Bereich; im Tonclip zeigt die Lautstärkelinie die Hüllkurve samt Verlauf. |
| **Vorschau = Export** | Ausgewertet wird an einer Stelle: `Clip.lookAt(Quellzeit)` liefert für jedes Bild Transformation und Effektstärken, `Clip.envelopeDbAt` die Lautstärke. Die GPU-Vorschau rechnet jedes Bild damit (auch beide Seiten eines Übergangs), ebenso der Offline-Weg (`snapshot`), auf dem der Export aufsetzen wird. Im Mixer wird die Clip-Verstärkung auf einem festen Raster der Timeline (alle 64 Samples) exakt berechnet und dazwischen linear verbunden – unabhängig von der Blockgröße: Echtzeit-Wiedergabe (256er-Blöcke) und Offline-Mix (2048er-Blöcke) liefern **bitgleiche** Samples. Die Farbstufen der GPU werden nur bei Farbänderungen neu aufgebaut, nicht bei jedem animierten Bild. |

### 2.3 Übergänge (seit 0.9.0)

| Übergang | Wirkung | Einstellungen |
|---|---|---|
| **Cross Dissolve** | lineare Überblendung | Dauer |
| **Fade In** / **Fade Out** | aus Schwarz ein- bzw. nach Schwarz ausblenden (nur Clipanfang bzw. -ende) | Dauer |
| **Dip to Black** / **Dip to White** | erste Hälfte nach Schwarz/Weiß, zweite Hälfte ins neue Bild | Dauer |
| **Wipe** | eine Kante läuft über das Bild | Dauer, Richtung (8 Richtungen), Weichheit |
| **Slide** | das neue Bild gleitet herein, wahlweise schiebt es das alte hinaus | Dauer, Richtung, Schieben |
| **Zoom** | das alte Bild wächst, das neue kommt aus der Tiefe, weiche Mischung | Dauer, Stärke |
| **Blur** | unscharf ausblenden, unscharf einblenden | Dauer, Unschärfe |

| Bereich | Umsetzung |
|---|---|
| **Schnittübergang** | Zwischen zwei direkt aneinanderliegenden Clips einer Spur, **mittig auf dem Schnitt** (wie in Resolve/Premiere). Das alte Bild läuft dabei über sein Ende hinaus, das neue beginnt vor seinem Anfang (**Handles** aus der Quelldatei; am Dateianfang/-ende wird das erste/letzte Bild gehalten). Die Clips behalten ihre Lage und Länge. |
| **Randübergang / über Spuren hinweg** | Am Anfang oder Ende eines Clips ohne direkten Nachbarn: Der Clip blendet aus den **Ebenen darunter** ein bzw. in sie aus. Ein Clip auf V2 blendet so mit Dissolve, Wipe, Slide, Zoom, Dip oder Blur über das Bild auf V1 – Überblendungen über mehrere Videospuren. Auf der untersten Spur ist „darunter“ Schwarz. |
| **Dauer** | je Übergang einzeln, auf ganze Bilder gerundet (mindestens ein Bild, höchstens 10 s). Automatisch begrenzt: ein Schnittübergang höchstens so lang wie der kürzere Clip (je Hälfte), zwei Übergänge eines Clips überschneiden sich nie. Trimmen oder Verschieben passt die wirksame Länge an; werden Clips auseinandergeschoben, wird aus dem Schnittübergang ein Randübergang. |
| **Timeline** | Marken auf den Videospuren: Schnittübergang als Feld mit Überblendsymbol mittig auf dem Schnitt, Randübergang am Clipanfang/-ende, mit Name und Dauer, wenn Platz ist; der gewählte Übergang ist hervorgehoben. Antippen der Marke öffnet die Bearbeitung. Auch in der Einzelspur-Ansicht. |
| **Bibliothek** | Effekte → **Übergänge**: Ziel „Anfang“ oder „Ende“ des gewählten Clips (mit Hinweis „Schnitt mit …“), Bearbeitung des gewählten Übergangs (Dauer in Sekunden und Bildern, Richtung, Weichheit, Schieben, Stärke, Unschärfe, „Auf alle Schnitte der Spur“, Entfernen) und alle Übergänge in drei Gruppen (Blenden, Bewegung, Stilisiert) mit Vorschaubild. Antippen wendet an bzw. wechselt die Art (Dauer bleibt). |
| **Vorschau und Export** | `TransitionLayout.layersAt(timeline, t)` (core/model, reines Kotlin) legt für jeden Zeitpunkt fest, was auf jeder Spur zu sehen ist: ein Clip oder ein Übergang mit beiden Seiten, deren Quellzeiten und Fortschritt. Die GPU-Engine rechnet beide Seiten vollständig (Farbe, Effekte, Transformation) in je eine Fläche und mischt sie mit einem Übergangs-Shader über die Ebenen darunter. Dieselbe Planung und derselbe Offline-Weg (`VideoPreview.snapshot`, bildgenau, wiederholbar) sind die Grundlage des Exports. |
| **Speicherung** | `Clip.transitionIn` / `transitionOut` (Art, Dauer, Einstellungen); Schnittübergänge liegen am Anfang des folgenden Clips. Teilen behält die Übergänge außen. Alte Projekte laden ohne Übergänge. |

### 2.4 Videoeffekte und Farbkorrektur (seit 0.8.0)

Bildweg je Ebene (alles auf der GPU, OpenGL ES 3.0, eigener Render-Thread):

```
Video: MediaCodec → SurfaceTexture (OES-Textur)   |   Bild: Bitmap → Textur
  → Fläche in Ausgabegröße
  → Farbkorrektur (EIN Shader aus den aktiven Stufen):
      Weißabgleich + Belichtung (linear) → Kontrast → Helligkeit → Schatten/Lichter
      → Farbräder (Lift/Gamma/Gain) → RGB-Kurven → Farbton → Sättigung → LUT (Intensität)
  → Schärfe → Effekte in Listenreihenfolge (je 1–3 Pässe)
  → Komposition: Position · Drehung · Skalierung, Vignette, Transparenz (vormultipliziert)
Ebenen: V1 unten … oberste Spur vorne – Überlagerungen werden jetzt wirklich zusammengesetzt.
```

| Einstellung | Umsetzung |
|---|---|
| **Belichtung** | ±4 Blenden, im linearen Licht (×2 je Blende, sRGB exakt umgerechnet) |
| **Helligkeit / Kontrast** | Versatz ±0,3; Kontrast um Mittelgrau, 0 … 3-fach |
| **Sättigung** | 0 (Graustufen) … doppelt, Luma nach Rec. 709 |
| **Farbtemperatur / Tönung** | Weißabgleich im linearen Licht (blau ↔ gelb, grün ↔ magenta), Helligkeit bleibt gleich |
| **Farbton** | Drehung um die Grauachse, ±180° |
| **Schatten / Lichter** | getrennt gewichtet nach Helligkeit (weiche Übergänge) |
| **Schärfe** | Unscharf-Maskierung (3×3, auf die Auflösung skaliert) |
| **Vignette** | weich, positiv abdunkeln, negativ aufhellen |
| **Transparenz, Rotation, Skalierung, Position** | in den Eckpunkten der Ebene (Drehung im Uhrzeigersinn, 10–400 %, ±100 % der Bildbreite/-höhe), Deckkraft beim Zusammensetzen |
| **Farbräder** | Lift (Schatten), Gamma (Mitten), Gain (Lichter): Richtung = Farbton, Abstand = Stärke, dazu je ein Helligkeitsregler; ohne Helligkeitsverschiebung durch die Farbe |
| **RGB-Kurven** | Master (Y) + Rot/Grün/Blau, bis 16 Punkte, monotone kubische Interpolation (keine Überschwinger), als 1024er-Tabelle auf der GPU |
| **LUT** | `.cube` 3D (bis 65³) und 1D (wird in 3D umgerechnet), DOMAIN_MIN/MAX, Fehler mit Zeilenangabe; trilinear als 3D-Textur; Intensität 0–100 %; Import über den Dateimanager, projektübergreifende Bibliothek, vier Werks-LUTs (Teal & Orange, Warmer Film, Bleach Bypass, Kühle Nacht) |

| Effekt | Umsetzung |
|---|---|
| **Gaussian Blur** | getrennt waagerecht/senkrecht, bis 64 Abtastpunkte je Richtung (große Radien mit Schrittweite) |
| **Motion Blur** | bis 64 Abtastpunkte entlang Richtung und Länge |
| **Glow** | Lichter oberhalb der Schwelle → Gauß-Unschärfe → addiert |
| **Film Grain** | Rauschen je Kornzelle, mit jedem Bild neu, in den Mitten am stärksten |
| **Sharpen** | Unscharf-Maskierung mit Radius und Stärke bis 300 % |
| **Chromatic Aberration** | Rot und Blau radial gegeneinander verschoben |
| **RGB Split** | Rot/Blau in entgegengesetzte Richtung, Versatz und Winkel |
| **Schwarz-Weiß / Sepia** | mit Stärke (Mischung) |

| Bereich | Umsetzung |
|---|---|
| **Je Clip unabhängig** | Alles liegt im `ClipLook` des Clips (Video und Standbild); Teilen/Duplizieren übernimmt ihn, der Ton bleibt unberührt. Mehrfachauswahl ändert alle gewählten Clips; „Look kopieren/einfügen“ überträgt alles auf andere Clips. |
| **Effektliste** | beliebig viele Effekte, auch mehrfach, in änderbarer Reihenfolge, einzeln an/aus |
| **Auflösungsunabhängig** | Radien/Versätze sind in Pixeln bei 1080 Zeilen angegeben und werden umgerechnet – die kleine Vorschau sieht aus wie das große Bild. |
| **Erweiterbare Farb-Pipeline** | `ColorStage` (engine/api): Uniform-Deklaration, GLSL-Funktion, CPU-Referenz und Aktivitätsprüfung je Stufe. Der Fragment-Shader wird aus den **aktiven** Stufen erzeugt und je Kombination zwischengespeichert – neutrale Regler kosten nichts. Eine neue Korrektur = eine Stufe + ein `ColorParam`. Dieselben Formeln laufen als CPU-Referenz, gegen die die GPU auf dem Gerät Pixel für Pixel geprüft wird. |
| **Vorschau** | Die Vorschau zeigt das fertig berechnete Bild aller Ebenen an der Abspielposition, mit allen Einstellungen, auch während der Wiedergabe. Videos werden mit MediaCodec direkt in GPU-Texturen dekodiert (fortlaufend während der Wiedergabe, bildgenau im Stand; Ersatzweg über Einzelbilder, wenn ein Dekoder nicht auf eine Fläche ausgeben kann). Ohne OpenGL ES 3 zeigt der Viewer wie bisher Filmstreifen-Bilder. |
| **Bedienung** | Seit 1.4.0 im Vorschau-Editor (siehe 2.0000): Kategorie **Farbe** öffnet ihn direkt; Kategorie **Effekte** zeigt die Effektliste (Bearbeiten und „+ Effekt“ öffnen den Vorschau-Editor), Übergänge und Transform. Look kopieren/einfügen im Effekte-Bedienfeld. Transform: jeder Reglerzug ein Undo-Schritt. |

### 2.5 Audiobearbeitung: Equalizer und Effekte (seit 0.7.0)

Signalweg (alle Effekte rechnen im Echtzeit-Mixer, also genau im Signal, das man hört):

```
Clips der Spur (Lautstärke · Keyframes · Fades)
  → Effektkette der Spur (vor dem Fader, oben zuerst: z. B. EQ → Gate → Compressor → De-Esser → Reverb)
  → Spur: Lautstärke · stumm/solo · Panorama
  → Σ Master-Fader → Master-Kette (Standard: EQ → Compressor (aus) → Limiter −1 dBFS)
  → Ausgangsschutz −0,3 dBFS → Ausgabe
```

| Effekt | Umsetzung (`engine/api/audio/fx`) | Regler |
|---|---|---|
| **Equalizer** | Kaskade von Biquad-Filtern (RBJ-Entwurf, Transposed Direct Form II in `double`). 7 Bänder: **Low Cut** und **High Cut** (12/24/48 dB/Oktave, Butterworth-Kaskaden), **Low Shelf**, **High Shelf**, **drei parametrische Mitten**. Bänder mit 0 dB kosten keine Rechenzeit. | je Band: an/aus, Frequenz 20 Hz–20 kHz (log), Gain ±18 dB, Q 0,1–18, Flanke |
| **Compressor** | Feed-forward, Stereo verkoppelt, Spitzenwert-Detektor, weiches Knie, Attack/Release in dB, Make-up | Schwelle, Ratio, Attack, Release, Knie, Make-up |
| **Limiter** | Brickwall mit 1,5 ms Vorausschau (Absenkung beginnt vor der Spitze), harte Grenze als Sicherung – kein Sample über der Obergrenze | Eingang, Obergrenze, Release |
| **Noise Gate** | Spitzenwert-Hüllkurve, Hold, Öffnen/Schließen als Rampe in dB, einstellbare Dämpfung statt hartem Abschalten | Schwelle, Dämpfung, Attack, Hold, Release |
| **Noise Reduction** | Spektrale Subtraktion: STFT (512 Punkte, 75 % Überlappung, Hann), Rauschboden je Frequenzband per Minimum-Statistik (≈ 1 s), Glättung gegen „Musical Noise“; beide Kanäle in einer komplexen FFT | Reduktion, Empfindlichkeit, Glättung |
| **Reverb** | Freeverb-Prinzip (8 Kammfilter + 4 Allpässe je Kanal, auf 48 kHz skaliert) mit Pre-Delay | Raumgröße, Dämpfung, Pre-Delay, Breite, Mix |
| **Delay** | Stereo-Verzögerung bis 2 s, Feedback mit Höhendämpfung, Ping-Pong | Zeit, Feedback, Höhen, Ping-Pong, Mix |
| **Distortion** | Drive → weiche Sättigungskennlinie (tanh-Näherung) → Tonfilter → Ausgang, mit Mischung | Drive, Ton, Ausgang, Mix |
| **Stereo Width** | Mitte/Seite: 0 % = mono, 100 % = unverändert, 200 % = doppelte Breite | Breite |
| **De-Esser** | Bandpass-Detektor um die Zischfrequenz steuert eine Absenkung nur des hohen Bandes (komplementäre Bandteilung – ohne Zischen exakt das Original) | Frequenz, Schwelle, max. Reduktion |

| Bereich | Umsetzung |
|---|---|
| **Effektketten** | Jede Audiospur hat eine eigene Kette (neue Spur: ein neutraler EQ), beliebig viele Effekte, auch mehrfach desselben Typs. Effekte hinzufügen, entfernen, **nach oben/unten verschieben**, an/aus (Bypass). |
| **Master-Kette** | Master-EQ, Master-Compressor (Standard aus, „Glue“) und Master-Limiter (−1 dBFS), danach weiterhin der Ausgangsschutz. Die Master-Kette lässt sich genauso erweitern und umsortieren. |
| **Echtzeit** | Effekt-Prozessoren leben im Audio-Thread und behalten ihren Zustand, wenn Regler bewegt werden (kein Knacken, Hall klingt weiter). Neue Einstellungen gelten ab dem nächsten 5-ms-Block. Kein Speicherbedarf beim Rechnen, Prozessoren werden über Projektstände hinweg wiederverwendet. |
| **Latenzausgleich** | Limiter (72 Samples) und Noise Reduction (512 Samples) verzögern das Signal. Jede Spur liest ihre Quellen um die Latenz ihrer Kette plus der Master-Kette früher – der Ton bleibt **samplegenau synchron zum Bild**. |
| **Ausklingen** | Hall und Echo werden nach dem letzten Clip einer Spur bis zu 10 s weitergerechnet; beim Sprung werden sie gelöscht (kein alter Hall an der neuen Position). Wieder eingeschaltete Effekte starten leer. |
| **Grafischer EQ** | Frequenzgang aus **denselben Filterkoeffizienten**, die das Audiosignal bearbeiten (logarithmische Achse 20 Hz–20 kHz, ±20 dB), gefüllte Gesamtkurve plus gestrichelte Kurve des gewählten Bands. Bandpunkte ziehen: waagrecht = Frequenz, senkrecht = Gain; Doppeltippen = 0 dB (Cuts: an/aus); Ziehen schaltet ein ausgeschaltetes Band ein. Darunter Bandwahl und Regler. |
| **Presets** | Werkspresets – EQ: Neutral, Stimme klar, Bass-Boost, Telefon, Präsenz, Rumpeln entfernen, Mumpf weg; Compressor: Sprache, Glue (Master); Reverb: Kleiner Raum, Halle; Delay: Slapback, Ping-Pong 1/4. **Eigene Presets** für jeden Effekttyp speichern (gleicher Name ersetzt), laden, löschen – projektübergreifend in `files/presets/effects.json`. |
| **Pegelreduktion** | Compressor, Limiter, Gate, Noise Reduction und De-Esser melden ihre Absenkung (~30 Hz): in der Kette („GR −4,6“) und im Effekt-Editor als Balken. |
| **Bedienung** | Audio → Reiter **„Effekte“**: Ziel wählen (A1 … / Master), Kette in Signalreihenfolge, „+ Effekt“. Antippen öffnet den **Effekt-Editor**, der die Timeline ersetzt – Bild, Transport und Werkzeugleiste bleiben, die Wiedergabe läuft weiter und jede Änderung ist sofort hörbar. Im Mixer führt der **FX-Knopf** jedes Kanalzugs (leuchtet, wenn Effekte klanglich wirken) direkt zur Kette. Zurück per Pfeil oder System-Zurück. Ein Reglerzug ist ein Undo-Schritt; alles wird mit dem Projekt gespeichert. |

### 2.6 Audio-Engine (seit 0.6.0)

Signalweg je Abtastwert (48 kHz, 32-Bit-Float, Stereo):

```
Quelle (aufbereitet) → Clip: Lautstärke · Keyframe-Hüllkurve · Fade In/Out
                     → Spur: Lautstärke · stumm/solo · Panorama   (alle Spuren gleichzeitig)
                     → Σ Master-Bus: Master-Lautstärke · stumm → Limiter (−0,3 dBFS) → Ausgabe
```

| Bereich | Umsetzung |
|---|---|
| **Gleichzeitige Wiedergabe** | Ein Echtzeit-Mixer rechnet alle Audiospuren selbst zusammen (nicht mehr ein Player je Spur). Beliebig viele Spuren, alle samplegenau gleichzeitig. Im Gerätetest sind vier Töne (300/700/1100/1900 Hz aus WAV 44,1 kHz mono, MP3, AAC, WAV 48 kHz) einzeln im Ausgangssignal nachweisbar. |
| **Echtzeit, geringe Latenz** | Eigener Audio-Thread mit höchster Audio-Priorität, Blöcke von 5 ms (240 Frames), ein einziger `AudioTrack` mit Float-PCM im Low-Latency-Modus. Der Ausgabepuffer startet bei 2 Geräte-Bursts (mind. 20 ms) und wächst nur, wenn das Gerät Aussetzer meldet. Im Echtzeitpfad gibt es keine Decoder, keine Sperren und keine Speicheranforderungen. |
| **Aufbereitung („Conform“)** | Jede Quelle wird beim Laden im Hintergrund einmal dekodiert, auf Stereo gebracht (Mono doppelt, 5.1 heruntergemischt) und mit gefensterter Sinc-Interpolation (32 Taps, Anti-Aliasing) auf 48 kHz umgerechnet. Ergebnis: 16-Bit-PCM-Cache, per Memory-Mapping gelesen. Decoder-Blöcke werden an ihren Zeitstempeln ausgerichtet (Encoder-Vorlauf entfernt, Lücken als Stille) – der Ton bleibt synchron zum Bild derselben Datei. |
| **Synchronisation mit dem Video** | Die Audio-Engine ist die **Master-Uhr**: Abspielkopf und Bild folgen der tatsächlich hörbaren Position (Zeitstempel des Ausgabegeräts, über eine Tabelle „geschriebener Frame → Timeline-Frame“ auch über Sprünge hinweg). Nach einem Sprung steht die Uhr auf dem Ziel, bis der neue Ton hörbar ist. |
| **Lautstärke pro Clip** | −60 … +12 dB (Audio-Bereich → Clip). |
| **Lautstärke-Keyframes** | Punkte an der Quellzeit des Tons (Trimmen/Teilen verschiebt sie nicht gegenüber dem Ton); dazwischen linear in dB, davor/danach gehalten. Setzen am Abspielkopf, Pegel ändern, löschen, vor/zurück springen. |
| **Fade In / Fade Out** | Kurve mit gleicher Leistung (Sinus). Per Regler oder durch Ziehen der **Fade-Griffe** oben am Clip in der Timeline; bildgenau. Beim Teilen bleiben Fades außen, beim Trimmen werden sie begrenzt. |
| **Lautstärke pro Spur** | Fader −∞ … +6 dB (0 dB bei 75 %), Doppeltippen = 0 dB. |
| **Panorama** | Je Spur −1 … +1, Balance mit konstanter Leistung (Mitte unverändert, ganz links/rechts verstummt die Gegenseite). |
| **Stumm / Solo** | Je Spur; Solo hat Vorrang, stumm gewinnt. |
| **Master-Spur** | Master-Fader (−∞ … +6 dB), stumm, Limiter (an/aus) mit Anzeige der Pegelreduktion und Übersteuerungs-LED. |
| **Sauberer Klang** | Reglerbewegungen werden über einen Block geglättet (kein „Zipper“-Rauschen), Start/Sprung mit 5 ms Einblendung, Stopp mit 5 ms Ausblendung (kein Knacken); Limiter verhindert Übersteuerung. |
| **Pegelanzeigen** | Stereo-Spitzenpegel je Spur und Master (~30 Hz) im Mixer, Master-Pegel in der Transportleiste; Ausgabestatus (Abtastrate, gemessene Latenz, Aussetzer, Aufbereitung). |
| **Wellenformen** | Echte Wellenformen, jetzt **so gezeichnet, wie sie zu hören sind** (Clip-Lautstärke, Keyframes, Fades). Dazu Fade-Kurven, Lautstärkelinie und Keyframe-Punkte im Clip. |
| **Bedienung** | Kategorie **Audio** in der Werkzeugleiste: Reiter „Clip“ (ausgewählte Audioclips, auch der Ton eines ausgewählten Videos) und „Mixer“ (Kanalzüge aller Audiospuren + Master). Die Timeline holt dabei die betroffene Audiospur in den sichtbaren Bereich. Ein Reglerzug ist ein einziger Undo-Schritt. |

### 2.7 Einzelspur-Ansicht (seit 0.5.0)

Jede Spur – Video wie Audio – lässt sich einzeln vergrößern. Die Spur nutzt dann die **volle
Bildschirmbreite** (keine Spurköpfe) und die ganze verfügbare Höhe; der Viewer wird kleiner.

| Bereich | Umsetzung |
|---|---|
| **Öffnen** | Symbol „⤢ vergrößern“ im Spurkopf, Spurmenü „Einzelspur-Ansicht“ oder **Doppeltippen** auf die Spur. |
| **Zurück zur Übersicht** | 1) Schaltfläche **„← Übersicht“** oben links, 2) schwebende Schaltfläche **„Übersicht“** unten rechts im Daumenbereich, 3) **System-Zurück** (Taste oder Randwischen), 4) **Wischen nach unten** auf der Spur, 5) **Doppeltippen** auf die Spur. |
| **Nichts geht verloren** | Die Ansicht ist nur eine andere Darstellung desselben Projekts. Clips, Auswahl, Zwischenablage, Modi (Mehrfach/Magnet/Verknüpft) und Undo-Verlauf liegen im ViewModel und bleiben beim Wechsel unverändert; Bildlauf und Zoom beider Ansichten werden getrennt gemerkt. Bearbeitungen an verknüpften Partnern auf anderen Spuren (z. B. der Ton beim Trimmen eines Videos) werden normal mit ausgeführt. Wird die Spur gelöscht (z. B. durch Rückgängig), kehrt die Ansicht automatisch zur Übersicht zurück. |
| **Vergrößerte Darstellung** | Eine einzige, hohe Spur: Filmstreifen-Kacheln bzw. Wellenform in voller Höhe; Spurname, Typ und Clipanzahl in der Kopfzeile, dazu die Spurschalter (Sichtbar bzw. Stumm/Solo, Sperren). „∧/∨“ wechselt direkt zur Spur darüber/darunter, ohne die Ansicht zu verlassen. |
| **Zoom** | Beim Öffnen 2,5-mal stärker als die Übersicht und auf den ausgewählten Clip bzw. den Abspielkopf zentriert. „−/+“ (Faktor 1,5), Zwei-Finger-Geste und „Einpassen“. Bis 1 500 dp/s – bei 30 fps 50 dp pro Bild. |
| **Horizontal scrollen** | Wischen mit Schwung; der Abspielkopf bleibt bei Wiedergabe sichtbar. |
| **Präzise Positionsanzeige** | Abspielkopf und sichtbarer Bereich als Timecode HH:MM:SS:FF; für den ausgewählten Clip Start und Dauer (im Querformat zusätzlich Ende und Quell-In). Lineal mit Bildmarken bei starkem Zoom. |
| **Clip-Auswahl** | Wie in der Übersicht (Tippen, Mehrfachauswahl, verknüpfte Auswahl). |
| **Präzises Verschieben** | Ziehen (langes Drücken) mit Magnet oder bildgenau, dazu die Schaltflächen **−10, −1, +1, +10 Bilder**. |
| **Schneiden und Trimmen** | Trim-Griffe an ausgewählten Clips, „Teilen“, „Anfang/Ende hier“ und alle übrigen Werkzeuge der Werkzeugleiste wirken unverändert. |
| **Audio-Wellenformen** | Echte Wellenformen in voller Spurhöhe. |
| **Hoch- und Querformat** | Hochformat: Kopfzeile, Zoom/Nudge-Zeile, Schnittleiste, Positionsanzeige, Lineal, Spur. Querformat (seit 1.1.0 im Querformat-Schnittmodus): Spur links, Vorschau rechts; Zoom und Nudge in der Kopfzeile, Positionsanzeige einzeilig, damit die Spur hoch bleibt. |

### 2.8 Schnittfunktionen (seit 0.4.0)

Alle Funktionen sind echte Operationen auf dem Projektmodell (`core/model/ClipEdits.kt`). Jede
Bearbeitung wird sofort gespeichert, ist ein Schritt im Undo-Verlauf und wirkt sofort auf die
Wiedergabe. Gesperrte Spuren werden nie verändert.

| Funktion | Bedienung (Touch) | Verhalten |
|---|---|---|
| **Auswählen** | Tippen auf einen Clip; Tippen ins Leere oder „✕“ hebt die Auswahl auf | Ausgewählte Clips haben einen weißen Rahmen und **Trim-Griffe** an beiden Kanten. Die Schnittleiste zeigt „2 Clips“. |
| **Mehrfachauswahl** | Schalter „Mehrfach“ in der Schnittleiste, dann Clips antippen; „Alle auswählen“ | Tippen fügt Clips hinzu bzw. entfernt sie. Alle Werkzeuge arbeiten auf der ganzen Auswahl. |
| **Verschieben** | Langes Drücken auf einen Clip und ziehen | Liegt der Clip in der Auswahl, bewegt sich die ganze Auswahl. Die Timeline zeigt das Ergebnis live, die Info-Anzeige den Versatz als Timecode („+00:00:01:05 → V3“). Ungültige Ziele (Überlappung, gesperrt) erscheinen rot und werden nicht übernommen. Am Rand scrollt die Timeline mit. |
| **Auf andere Spuren** | Beim Ziehen nach oben/unten | Alle Clips des gezogenen Typs wechseln um gleich viele Spuren; verknüpfter Ton bleibt auf seiner Spur und weicht nur bei Belegung auf die nächste freie Audiospur aus. |
| **Bildgenau verschieben** | Werkzeuge „−1 Bild“ / „+1 Bild“ | Verschiebt die Auswahl um genau ein Bild der Projekt-Bildrate. |
| **Trimmen** | Ziehen am **Griff** eines ausgewählten Clips (ohne langes Drücken) | Anfang oder Ende; der Quell-In-Punkt wandert beim Anfang mit. Begrenzt durch Nachbarclips, die Länge der Quelldatei (Standbilder unbegrenzt) und eine Mindestlänge von einem Bild. Info-Anzeige: „Ende −00:00:00:12 · Dauer 00:00:02:01“. |
| **Trimmen zum Abspielkopf** | Werkzeuge „Anfang hier“ / „Ende hier“ | Setzt Anfang bzw. Ende aller ausgewählten Clips (ohne Auswahl: aller Clips) unter dem Abspielkopf auf dessen Position – zusammen mit den Bild-Tasten im Transport bildgenau. |
| **Teilen (Split)** | Werkzeug „Teilen“ | Teilt die ausgewählten Clips am Abspielkopf; ohne Auswahl alle Clips unter dem Abspielkopf. Bild und Ton bleiben je Hälfte verknüpft. |
| **Löschen** | Werkzeug „Löschen“ | Entfernt die Auswahl, die Lücke bleibt. |
| **Ripple-Löschen** | Werkzeug „Ripple-Löschen“ | Entfernt die Auswahl und schließt die Lücke: Nachfolgende Clips **der betroffenen Spuren** rücken auf. Werden Bild und Ton gemeinsam gelöscht, bleiben sie synchron; andere Spuren bleiben unverändert. |
| **Kopieren / Einfügen** | Werkzeuge „Kopieren“, „Einfügen“ | Kopiert die Auswahl samt Spur und relativer Lage. Einfügen am Abspielkopf (auf die nächste Bildgrenze aufgerundet); jeder Clip kommt auf seine Spur oder, wenn belegt, auf die nächste freie gleichen Typs. Verknüpfungen bleiben innerhalb der Kopie erhalten (neue Verknüpfungs-ID). Die eingefügten Clips sind danach ausgewählt. |
| **Duplizieren** | Werkzeug „Duplizieren“ | Kopie direkt hinter das Ende der Auswahl (auf Bildgrenze), bei Belegung auf freie Spuren. |
| **Undo / Redo** | Pfeile in der Kopfzeile | 100 Schritte; ein Zug oder Trim ist genau ein Schritt. |
| **Magnetisches Einrasten** | Schalter „Magnet“ (Standard: an) | Beim Verschieben und Trimmen rasten Kanten innerhalb von 12 dp an Clipkanten, Abspielkopf und 00:00 ein – gelbe Linie und kurzes haptisches Signal. Aus: Positionen werden nur auf Bildgrenzen gerundet. |
| **Bild und Ton unabhängig** | Schalter „Verknüpft“ (Standard: an); Werkzeug „Verknüpfen/Lösen“, im Audio-Bereich „Ton lösen“ | An: Auswahl, Verschieben, Trimmen, Teilen und Löschen nehmen den verknüpften Partner mit. Aus: Bild und Ton werden einzeln ausgewählt und bearbeitet. „Lösen“ trennt die Verknüpfung dauerhaft, „Verknüpfen“ verbindet mehrere ausgewählte Clips. |

**Framegenauigkeit:** Neue Kanten liegen immer auf Bildgrenzen der Projekt-Bildrate (auch 23,976
und 29,97 fps, gerechnet als Bruch). Das Lineal setzt den Abspielkopf auf den Anfang des getroffenen
Bildes, Teilen erfolgt dort. Einzige Ausnahme ist das natürliche Ende einer Quelldatei, das selten auf
einer Bildgrenze liegt: Ein Clip lässt sich trotzdem bis zum letzten Stück seiner Quelle verlängern,
und Duplikate beginnen dann auf der nächsten Bildgrenze.

**Meldungen** (z. B. „Dort ist kein Platz“, „1 Clip kopiert“) erscheinen jetzt oben unter der
Kopfzeile, damit Werkzeuge und Timeline im Daumenbereich frei bleiben.

### 2.9 Multitrack-Timeline (seit 0.3.0)

| Bereich | Stand |
|---|---|
| **Spuren** | Standard: **V4, V3, V2, V1** (oben) und **A1, A2, A3, A4** (unten). Weitere Spuren über „+ Spur“ (Videospuren kommen oben hinzu, Audiospuren unten; IDs werden nie doppelt vergeben). Spuren lassen sich löschen; je Typ bleibt mindestens eine erhalten. |
| **Technische Unabhängigkeit** | Jede Spur ist ein eigenes Objekt im Projekt mit eigener Clipliste und eigenen Zuständen: sichtbar (Video), stumm, solo, Lautstärke (Audio), gesperrt. Alle Zustände werden gespeichert, sind rückgängig machbar und wirken auf Bearbeitung und Wiedergabe. |
| **Überlagerung** | Clips auf verschiedenen Videospuren dürfen sich zeitlich überlappen; die oberste sichtbare Spur liegt im Bild vorne. Der Viewer zeigt die Anzahl der Ebenen („2 Ebenen“). Innerhalb einer Spur verhindert eine Kollisionsprüfung Überlappungen. |
| **Clips verschieben** | Siehe 2.3: zeitlich und auf jede andere Spur gleichen Typs, einzeln oder als Gruppe. Verknüpfter Originalton weicht auf die nächste freie Audiospur aus, wenn seine Spur belegt ist (wie in Resolve). Gesperrte Spuren lehnen Änderungen ab. |
| **Mehrspur-Audio** | Seit 0.6.0 über den Echtzeit-Mixer (siehe 2.1). |
| **Horizontal scrollen** | Wischen, mit Schwung (Spline-Ausrollen wie bei Android-Listen). Der Playhead wird bei Wiedergabe und Sprüngen sichtbar gehalten, außer während der Nutzer die Timeline berührt. |
| **Vertikal scrollen** | Wischen in der Spurfläche oder auf den Spurköpfen; die Spurköpfe laufen exakt mit. |
| **Zoom** | Zwei-Finger-Geste um den Fingermittelpunkt, von Übersicht bis Einzelbild. Schaltfläche „Einpassen“ zeigt die ganze Timeline. Zoomstufe in Prozent. |
| **Zeitlineal** | Marken passen sich dem Zoom an (bis zu Einzelbildern mit Bildnummer). Tippen springt, Ziehen scrubbt. Feine Rasterlinien laufen durch alle Spuren. |
| **Abspielkopf** | Roter Kopf im Lineal, Linie über alle Spuren. |
| **Visuelle Unterscheidung** | Video- und Audiospuren mit eigenen Hintergrund- und Kopffarben, Farbleiste und Symbol je Spur, kräftige Trennlinie zwischen Bild und Ton, abwechselnde Bahnen. Gesperrte Spuren sind schraffiert, ausgeblendete oder stumme abgedunkelt. |
| **Clips mit Vorschaubildern** | Filmstreifen: 12 über das Medium verteilte Einzelbilder pro Video, als ein Sprite gecacht. Jede Kachel zeigt das Bild zu ihrer Quellzeit, also passend zu Zoom und Beschnitt. Bilder als Kacheln. |
| **Audio-Clips mit Wellenform** | **Echte Wellenformen:** Die Tonspur wird dekodiert (MediaCodec, WAV direkt gelesen), 50 Spitzenwerte pro Sekunde, gecacht und logarithmisch (dB) dargestellt. Bis zur Berechnung erscheint ein deutlich blasser Platzhalter mit dem Hinweis „Wellenform wird berechnet …“. |
| **Viewer** | Zeigt beim Scrubben und Abspielen das Filmstreifen-Bild der obersten Ebene an der aktuellen Quellzeit, bis die Video-Engine echte Bilder liefert. |

### 2.10 Medienmanagement (seit 0.2.0)

| Bereich | Stand |
|---|---|
| **Import** | Android-Dateimanager (Storage Access Framework), Mehrfachauswahl. Formate: **MP4, MOV, WAV, MP3, AAC (.aac/.m4a), JPG, PNG**. Die Erkennung prüft zuerst die Dateiendung, dann den MIME-Typ. Nicht unterstützte Dateien (z. B. MKV, GIF) werden mit Namen gemeldet, Duplikate übersprungen, beschädigte Dateien als „nicht lesbar“ gemeldet. Fortschrittsanzeige „Importiere 2 von 5 …“. |
| **Dateizugriff** | Dateien werden **nicht kopiert**. Gespeichert wird ein dauerhafter Lesezugriff auf den URI (`takePersistableUriPermission`). Fehlt eine Datei später, zeigt der Pool „Offline“. |
| **Metadaten** | Format, MIME-Typ, Dateigröße, Dauer, Auflösung (rotationskorrigiert, auch Exif bei JPG), Bildrate, Video-Codec, Audio-Codec, Abtastrate, Kanäle, Bitrate, Importzeitpunkt. |
| **Medienpool** | Raster mit Vorschaubildern, Format-, Dauer- und Offline-Etiketten. Filter Alle/Video/Audio/Bilder mit Anzahl. Langes Drücken startet die Mehrfachauswahl („Zur Timeline“, „Entfernen“). Kontextmenü je Medium. Anzeige, wie oft ein Medium in der Timeline verwendet wird. Entfernen fragt nach, wenn Clips betroffen sind. |
| **Vorschaubilder** | Video: Einzelbild bei 10 % (max. 1 s), direkt verkleinert dekodiert. Bild: Dekodierung mit `inSampleSize`, Exif-Drehung, Transparenz auf dunklem Grund. Audio: eingebettetes Cover, sonst Symbol. |
| **Player** | Media3 ExoPlayer mit Hardware-Dekodierung. Play/Pause (auch Tippen aufs Bild), Abspielposition (m:ss.z) und Gesamtdauer, Fortschrittsregler (beim Ziehen schnelles Springen zum Keyframe, beim Loslassen exakt), ±5 s, Stummschalten, Wiederholen am Ende. **Ton** über AudioTrack mit Audiofokus; Pause beim Abziehen von Kopfhörern. |
| **Vollbild** | System-Leisten ausgeblendet. Querformat-Videos drehen automatisch ins Querformat. Steuerelemente blenden sich während der Wiedergabe nach 3 s aus und kommen per Tippen zurück. Zurück-Taste verlässt das Vollbild. Bildschirm bleibt während der Wiedergabe an. |
| **Bild- und Audioansicht** | Bilder eingepasst, bis 2048 px. Audio mit Cover/Symbol und vollständiger Transportleiste. |
| **Dateiinformationen** | Detailbereich im Player: Datei, Video/Bild, Audio, Status und Verwendung in der Timeline. Im Hochformat unter dem Bild, im Querformat als Seitenleiste. |
| **Zur Timeline** | Aus dem Pool (einzeln oder Mehrfachauswahl, in Import-Reihenfolge) oder direkt aus dem Player. Video → V1 und Originalton verknüpft auf A1; Audio → A2; Bilder → V1 mit 5 s. Der Editor übernimmt die Änderung sofort und kann sie rückgängig machen. |

### 2.11 Grundgerüst (seit 0.1.0)

| Bereich | Stand |
|---|---|
| **Startbildschirm** | Letzte Projekte, Schnellaktionen „Neues Projekt“ / „Projekt öffnen“, Kontextmenü |
| **Neues Projekt** | Seitenverhältnis (16:9, 9:16, 1:1, 4:5, 21:9), Auflösung (720p bis 4K), Bildrate (23,976 bis 60 fps) |
| **Projekte öffnen** | Suche, Sortierung, Löschen |
| **Schnittoberfläche** | Layout im Stil von Resolve, Hoch- und Querformat. Werkzeug **„Medien“** öffnet den Medienpool. |
| **Bearbeitung** | Siehe 2.3 |
| **Projekteinstellungen** | Video- und Audioformat, Infos, Löschen |
| **Speicherung** | Jede Änderung sofort und atomar als JSON (`files/projects/*.vep.json`). Ältere Projektdateien bleiben lesbar. |

## 3. Architektur

### 3.1 Module

```
app                     Einstieg, Navigation, manuelle DI (AppContainer), Gerätetests (androidTest)
│
├── feature/projects    Startbildschirm + Projektbrowser
├── feature/newproject  Neues Projekt anlegen
├── feature/editor      Schnittoberfläche: Viewer, Transport, Timeline, Werkzeuge
├── feature/settings    Projekteinstellungen
├── feature/media       Medienpool + Player
├── feature/sfx         SFX-Bibliothek (Bildschirm, Zeilen, Wellenform, Anhören); vom Editor für den SFX-Reiter genutzt
│
├── core/designsystem   Theme, Komponenten, AsyncFileImage + Speicher-Cache für Bilder
├── core/data           ProjectRepository + FileProjectRepository (JSON), PresetRepository (Effekt-Presets), LutRepository (.cube), SfxRepository (SFX-Bibliothek)
├── core/model          Reines Kotlin: Projekt, Timeline, MediaAsset, MediaFileFormat, MediaInfo, TimelineOps, AudioEffects, VideoLook, CubeLut
│
├── engine/api          Reines Kotlin: Engine-Schnittstellen inkl. MediaServices, Audio-DSP, Farb-Pipeline (GLSL + CPU-Referenz)
├── engine/android      Android-Implementierung (Bordmittel + Media3, OpenGL ES 3, MediaCodec)
│
└── tools/screenshots   Screenshot-Tests aller Bildschirme (Paparazzi, ohne Gerät)
```

**Abhängigkeitsregeln**

- `core/model`, `core/data` und `engine/api` sind **reine JVM-Module ohne Android**.
- Feature-Module kennen nur `core/*` und `engine/api`, nie eine konkrete Implementierung. Auch
  `feature/media` kennt weder ExoPlayer noch `MediaMetadataRetriever`.
- Nur `app` verdrahtet konkrete Klassen (`AppContainer`); dort liegen auch `AndroidProjectMediaImporter`
  und `AndroidProjectThumbnails` (Import mit Berechtigung oder Kopie, Vorschaubilder), `SharedMedia`
  (liest Teilen-Intents in `MainActivity`) und `AndroidSfxImporter`
  (liest gewählte Dateien über den ContentResolver und kopiert sie in die SFX-Bibliothek).
- Jeder Bildschirm besteht aus einem Wrapper (ViewModel, Dialoge, Effekte) und einem
  **zustandslosen** Inhalt (`MediaPoolContent`, `MediaPlayerContent` usw.). Plattformabhängiges wie
  Vorschaubild oder Videofläche wird als Composable-Slot hineingereicht. So lassen sich die Inhalte
  ohne Gerät rendern.

### 3.2 Datenfluss

```
UI (Compose) ──Aktion──▶ ViewModel ──ClipEdits/TimelineOps──▶ neuer Project-Stand (revision + 1)
     ▲                       │
     │ StateFlow             ├──▶ Engine.load(project)
     └───────────────────────┴──▶ Repository.saveProject(...) ──▶ observeProject() aller Bildschirme
```

- Das Modell ist unveränderlich. Undo/Redo ist ein Stapel von Timeline-Ständen.
- **Übergänge im Modell:** `Clip.transitionIn/transitionOut`; `TransitionLayout.resolve` ergibt
  Lage, Länge und Art (Schnitt, Anfang, Ende) jeder Übergangsmarke, `layersAt` die Bildplanung
  je Zeitpunkt (Clip oder Übergang mit beiden Seiten). Timeline-Zeichnung, Vorschau und Export
  benutzen dieselben Funktionen.
- **Bild im Modell:** `Clip.look: ClipLook` – `ColorAdjustments` (Schlüssel/Wert je `ColorParam`),
  `ColorWheels`, `RgbCurves`, `LutSelection` (Kennung + Intensität), `List<VideoEffect>`,
  `ClipTransform`. `LookEdits` bearbeitet als reine Funktionen (nur Video-/Bildclips, gesperrte
  Spuren abgelehnt, Werte begrenzt). LUT-Daten liegen nicht im Projekt, sondern in der
  LUT-Bibliothek (`files/luts/<id>.cube`); die Engine liest sie über `LutLibrary`.
- **Effekte im Modell:** `Track.effects` und `MasterBus.effects` sind Listen von `AudioEffect`
  (ID, Typ, an/aus, Parameter, beim EQ die Bänder). `AudioEffectEdits` bearbeitet sie als reine
  Funktionen (hinzufügen, entfernen, verschieben, an/aus, Parameter mit Begrenzung, Band, Preset).
  Alte Projektdateien ohne Effekte laden mit der Standardkette. Der Mixer übernimmt eine neue Kette
  über den unveränderlichen `MixPlan`; die Prozessoren mit ihrem Zustand bleiben im Audio-Thread.
- **Schnittoperationen** (`ClipEdits`) sind reine Funktionen `Timeline → Timeline?`: `moveClips`,
  `nudge`, `trim`, `trimToPosition`, `rippleDelete`, `delete`, `copy`/`paste`, `duplicate`,
  `link`/`unlink`. `null` bedeutet „nicht möglich“; die Oberfläche nutzt dieselben Funktionen für die
  Live-Vorschau während eines Zugs oder Trims, das ViewModel für die endgültige Änderung. So kann
  die Vorschau nie etwas anderes zeigen als das, was gespeichert wird.
- Auswahl, Modi (Mehrfach, Magnet, Verknüpft) und Zwischenablage liegen im `EditorViewModel`
  (`EditorUiState.selectedClipIds` usw.), nicht im Projekt.
- **Projekt-Revision (neu):** Jede Speicherung erhöht `Project.revision`. Medienpool, Player und
  Editor arbeiten auf demselben Projekt. Der Editor übernimmt nur Stände mit **höherer** Revision.
  Eigene, verzögert zurückkommende Speicherungen überschreiben so nie eine neuere Bearbeitung,
  und fremde Änderungen, etwa „Zur Timeline“ aus dem Pool, kommen zuverlässig an.
- Alle Zeiten sind Mikrosekunden, Bildraten sind Brüche.

### 3.3 Engine-Schnittstellen (`engine/api`)

| Schnittstelle | Aufgabe | Implementierung (`engine/android`) |
|---|---|---|
| `MediaServices` | Bündelt die Mediendienste für Pool und Player | `AndroidMediaServices` |
| `MediaProbe` | Format erkennen, Metadaten lesen (`ProbeResult`: Success/Unsupported/Unreadable), Zugriff sichern, Verfügbarkeit prüfen, `inspect` (technische Daten für „Originalquelle“: Bitraten, HDR, Ton) | `AndroidMediaProbe`: MediaExtractor + MediaMetadataRetriever + BitmapFactory/Exif |
| `ThumbnailProvider` | Vorschaubild als Pfad zu einer gecachten JPEG-Datei | `AndroidThumbnailProvider` |
| `PreviewPlayer` | Wiedergabe eines Mediums: Status, Position, Dauer, Puffer, Videogröße, Spuren, Ton aus, Fehler | `Media3PreviewPlayer` (ExoPlayer) |
| `RenderTarget` | Plattformneutrale Bildausgabe (`handle` = `android.view.Surface`) | TextureView-Surface aus `feature/media` |
| `ThumbnailProvider.filmstrip` | Filmstreifen-Sprite (n Einzelbilder) | MediaMetadataRetriever, kurze Clips bildgenau |
| `WaveformProvider` | Wellenform (Spitzenwerte) | `AndroidWaveformProvider`: MediaExtractor + MediaCodec, Festplatten- und Speicher-Cache |
| `PlaybackEngine` | Timeline-Uhr; folgt während der Wiedergabe der Audio-Master-Uhr | `TimelinePlaybackEngine` (über `AudioTransport`: start/stop/seek/clockUs) |
| `AudioEngine` | Echtzeit-Mischung, Pegel (`mixerMeters`), Zustand je Spur, Ausgabestatus | `MixerAudioEngine` (Audio-Thread + `AudioTrack`), `AudioConformer` (Aufbereitung, Memory-Mapping) |
| `engine/api/audio` (reines Kotlin, JVM-getestet) | `MixPlan` (unveränderlicher Mischplan aus dem Projekt, inkl. Effektketten), `AudioMixer` (Signalkette, Effektketten, Latenzausgleich, Glättung, Limiter, Pegel), `StereoResampler` (Sinc), `ChannelMapping` | – |
| `VideoPreview` | Bildausgabe: Fläche anbinden, Projekt laden, folgt der Wiedergabeposition, `snapshot` (Standbild ohne Fläche), `setComparison` (Vorher/Nachher: zweites Projekt links von der Trennlinie), `setDraft` (Entwurfsqualität nur für die Bildschirmvorschau), Statistik (GPU, Renderer, ms/Bild, fps, Entwurf) | `GlVideoPreview` (Render-Thread mit EGL/OpenGL ES 3), `VideoCompositor` (Pässe, Shader, Flächen-Pool), `DecoderFrameSource` (MediaCodec → SurfaceTexture), `BitmapFrameSource`, `RetrieverFrameSource` (Ersatz) |
| `engine/api/video` (reines Kotlin, JVM-getestet) | `ColorStage`/`ColorPipeline` (Stufen, Shader-Erzeugung, CPU-Referenz), `GradeSetup` (vorberechnete Werte je Look), `QuantizedLut`, `LutLibrary`, `EffectScale` | – |
| `engine/api/audio/fx` (reines Kotlin, JVM-getestet) | `Biquad`/`EqDesign` (Filterentwurf, Frequenzgang für die Kurve), `Fft`, `AudioProcessor` und die zehn Prozessoren, `EffectChain` (Prozessoren je Effekt-ID mit Zustand, Latenz, Ausklingen, Pegelreduktion) | – |
| `ExportEngine` | Export | Platzhalter |

### 3.4 Timeline-Oberfläche

- `TimelineViewport`: Bildlauf X/Y und Pixel pro Sekunde als Compose-State. Beim Scrollen wird
  nur gezeichnet, nicht neu aufgebaut.
- Ein **eigener Gesten-Erkenner** unterscheidet Tippen, Wischen (2D mit Schwung), Zwei-Finger-Zoom
  und langes Drücken (Zeitgeber plus Ereigniszeit). So stören sich die Gesten nicht gegenseitig.
- Zeichnen per Canvas, nur sichtbare Spuren und Kacheln. Filmstreifen und Wellenformen werden
  asynchron geladen und erscheinen, sobald sie fertig sind.
- `TrackLayout`: unterschiedliche Höhen für Video- (56 dp) und Audiospuren (44 dp), im Querformat
  kompakter.
- **Schnittgesten:** Berührt der Finger den Griff eines ausgewählten Clips (±20 dp um die Kante),
  wird jede Bewegung zum Trim – ohne langes Drücken. Sonst gilt: Tippen wählt, Wischen scrollt,
  langes Drücken zieht. Während eines Zugs/Trims zeichnet die Spurfläche die Vorschau-Timeline.
- **Schnittleiste** (`TimelineEditBar`) über dem Lineal: Mehrfach, Magnet, Verknüpft, Auswahlanzahl.
- **Einzelspur-Ansicht** (`FocusTrackPane`): verwendet dieselbe Spurfläche (`TrackArea`) und dasselbe
  Lineal wie die Übersicht, nur mit einem `TrackLayout`, das genau eine Spur in voller Höhe enthält.
  Die Spurfläche sucht Spuren über ihre ID statt über den Index, deshalb funktionieren Auswahl,
  Trim-Griffe, Ziehen und Magnet unverändert. `EditorUiState.focusedTrackId` schaltet die Ansicht um;
  `TimelineViewports` (oberhalb des Umschaltens gehalten) bewahrt Bildlauf und Zoom beider Ansichten.
  Wischen nach unten und Doppeltippen erkennt der Gesten-Erkenner der Spurfläche, System-Zurück ein
  `BackHandler`.

### 3.5 Stabilität und Speichermanagement

- **Player-Lebenszyklus:** Ein Player pro Player-Bildschirm, im ViewModel gehalten. Er übersteht so
  Drehungen ohne Unterbrechung und wird in `onCleared()` vollständig freigegeben. Der ExoPlayer
  entsteht erst beim ersten `open()`. Pause bei `ON_PAUSE`, Positionsabfrage nur während der
  Wiedergabe (alle 50 ms).
- **Puffer:** Für lokale Dateien bewusst klein, 2,5 bis 15 s statt der Standardwerte bis 50 s.
- **Springen in MP3/ADTS-AAC** ohne Sprungtabelle über Constant-Bitrate-Seeking.
- **Bildfläche:** `TextureView`, damit Überblendungen, Vollbildwechsel und darüberliegende
  Steuerelemente korrekt dargestellt werden. Beim Wechsel der Fläche wird nur die alte Ausgabe gelöst
  (`detachRenderTarget`), nie versehentlich die neue.
- **Vorschaubilder:**
  - nie in voller Auflösung dekodiert (`getScaledFrameAtTime`, `inSampleSize`)
  - höchstens 2 Dekodierungen gleichzeitig, pro Medium nur eine (Mutex)
  - Bitmaps nach dem Schreiben sofort freigegeben
  - JPEG-Festplatten-Cache bis 64 MB, älteste Dateien zuerst gelöscht
  - im UI ein LRU-Speicher-Cache mit 1/16 des Heaps, nach echten Pixelbytes bemessen
  - große Einzelbilder (Bildansicht) umgehen den Cache
  - „kein Bild vorhanden“ wird gemerkt, damit z. B. Audio ohne Cover nicht ständig neu geprüft wird
- **Fehlerfälle:** Fehlende Datei, entzogene Berechtigung, nicht dekodierbares Format und beschädigter
  Container führen zu verständlichen Meldungen statt Abstürzen.
- **Video-Dekoder (seit 1.0.0):** höchstens 8 gleichzeitig geöffnet; vor dem Öffnen eines neuen wird
  der am längsten unbenutzte geschlossen. Nicht mehr benötigte Bildquellen werden laufend freigegeben.
- **Speichern (seit 1.0.0):** Änderungen werden im Hintergrund (IO) geschrieben und zusammengefasst –
  bei schnellen Reglerbewegungen wird nur der jeweils neueste Stand gespeichert. Kompaktes JSON ohne
  Standardwerte (10-Minuten-Projekt mit 930 Clips: 194 KB, 16 ms).
- **Audio-Cache (seit 1.0.0):** höchstens 1 GiB aufbereitetes PCM; darüber werden die ältesten nicht
  benutzten Dateien gelöscht, bis 75 % erreicht sind. Benutzte Dateien werden beim Öffnen „berührt“.
- **Export-Zwischendateien (seit 1.0.0):** werden beim Start der Export-Engine entfernt, falls ein
  Export abgebrochen wurde oder die App beendet wurde.
- **Übergänge (seit 1.0.0):** linear berechnet und je unveränderlicher Spur zwischengespeichert;
  Vorschau, Export und Timeline-Zeichnung teilen sich das Ergebnis.

### 3.6 Technische Eckdaten

| | |
|---|---|
| Build | Gradle 8.14.3, AGP 8.10.1, Version-Catalog |
| UI | Compose BOM 2025.05.00, Material 3, Navigation Compose 2.9 (typsichere Routen) |
| Medien | Media3 ExoPlayer 1.6.1 (Medienpool-Player); Android MediaExtractor/MediaCodec/MediaMetadataRetriever |
| Grafik | OpenGL ES 3.0 (EGL14), GLSL ES 3.00, OES-Texturen aus MediaCodec, RGBA8-Zwischenflächen, 3D-Textur für LUTs |
| Audio | 48 kHz, 32-Bit-Float intern, 5-ms-Blöcke, `AudioTrack` Low-Latency, Cache 16-Bit-PCM (192 KB/s); Filter in `double` |
| Persistenz | kotlinx.serialization (JSON), atomar, abwärtskompatibel |
| Native | NDK 27.2, CMake 3.22; whisper.cpp v1.9.6 (MIT) und LAME 3.100 (LGPL) als Quelltext in `engine/android/src/main/cpp/third_party`; ABIs arm64-v8a (ARMv8.2 + Dotprod/FP16) und x86_64 |
| Release-Build | R8 + Ressourcen-Shrinking |
| KI-Freistellung | ONNX Runtime Android 1.27 (CPU, XNNPACK); YOLO11n-seg (AGPL-3.0) und MobileSAM Encoder/Decoder (Apache-2.0), fp32, 56 MB, in `assets/cutout` (von der CI aus Release `ai-models-1` mit SHA-256-Prüfung geladen) |

## 4. Tests

| Ebene | Inhalt |
|---|---|
| **Neu in 1.16.0 (JVM)** | `MaskDraftTest` (5 Tests: Entwurf ↔ Clip ohne Nebenwirkungen, Projekt bleibt bis zum Übernehmen unverändert, vorhandene Maske bleibt aktiv, Vorschau = bestätigter Clip bei animierten Masken in jedem Bild, Originalansicht allein und unverändert) |
| **Neu in 1.15.0 (JVM)** | `SegmentationTest` (11 Tests: YOLO-Auswertung mit Rückrechnung aus der Letterbox und NMS je Klasse, Farbverteilung unterscheidet Aussehen, Verfolger bleibt beim Ziel trotz näherem anders aussehendem Objekt, Vorhersage durch die Verdeckung und Wiederaufnahme nur bei passendem Aussehen, keine Phantom-Maske nach langer Verdeckung, geschrumpfte Maske = verloren, Ausschnitt mit Rand, Vormaske folgt verschobenem Ausschnitt, Logits → weiche Maske, versprengte Flecken entfernt, Pinsel, Mitführen von Korrekturen), `MaskFileTest` (Datei in beliebiger Reihenfolge, Ersetzen, Sichtbarkeit ohne Entpacken, Übernehmen roher Datensätze), `CutoutTest` (6 Tests: Auswahl/Analyse/Korrektur/Ein-Aus nicht destruktiv, nur Videoclips, COCO-Kategorien, Kopfrahmen, Korrekturbereich, Kantenparameter auflösungsunabhängig und monoton), `CutoutSerializationTest` (Speichern/Laden, alte Projekte ohne Freistellung) |
| **Neu in 1.14.0 (JVM)** | `TimelineScaleTest.frameStepsAreExactAndBounded`: für alle sieben Bildraten 1 000 Schritte vor und zurück – jeder Schritt genau ein Bild auf einen Bildanfang, Ende am letzten Bild mit Inhalt bzw. bei Bild 0, Schrittweite exakt 1/Bildrate (auch 1001/30000 s), Schritt aus einer Position mitten im Bild, Verhalten genau am Projektende |
| **Neu in 1.12.0 (JVM)** | `TimelineScaleTest` (4 Tests: je Bildrate 24/25/30/50/60 fps genau n Bilder je Sekunde, nummeriert 0 … n−1, Bildanfänge exakt (25 fps: 0; 0,04; 0,08; 1,00 s), Rückweg Bildanfang → Bildindex über eine Stunde ohne Abweichung; 23,976/29,97 fps wie Timecode; Beschriftungsschritte teilen die Sekunde, nie enger als das Minimum, bei 100 % Sekunden-Anzeige wie bisher; Zoom-Schaltfläche: zehnmal Umschalten = genau zwei Zustände im Wechsel, manueller Zoom/Bildlauf → einpassen, sehr kurze und sehr lange Timelines) |
| **Neu in 1.11.0 (JVM)** | `MotionAnalysisTest` (8 Tests, synthetische Szene mit bekannter Homographie: Lucas-Kanade Subpixel- und große Verschiebung, Homographie trotz 33 % Ausreißern, Kamerabewegung als Ähnlichkeit, bewegtes Objekt ignoriert, Planar Tracking eines Fassadenflugs ohne Drift (< 0,1 px), teilweise/vollständige Verdeckung, Objekt mit Größe und Drehung, Punkt), `StabilizationTest` (5 Tests: Zittern weg, Schwenk bleibt, Stärke/Achsen/Rotation, Zuschnitt-Grenze ohne Sprünge, Szenenwechsel und Bewegungsarten, Abtastmatrix), `TrackingTest` (5 Tests: gepackte Daten, Interpolation, verlorene Bilder, Korrektur; gekoppeltes Element folgt der Perspektive, auch bei vergrößertem/verschobenem/getrimmtem Clip; Maske folgt Tracking; Homographie-Hilfen) |
| **Neu in 1.10.0 (JVM)** | `ProjectDuplicatorTest` (3 Tests: Projekt mit zwei Video-/Tonpaaren, 50 % mit KI, LUT, Glow, Übergang, Keyframes, Spur-Lautstärke/-Panorama/-Effekten und Ansicht → Kopie mit neuer ID und eigenem Namen, Timeline/Medien/Einstellungen/Ansicht gleich, eigene Datei, nach dem Neueinlesen vollständig, Änderungen in beide Richtungen unabhängig, Löschen des Originals lässt die Kopie stehen; mehrere Kopien „(Kopie)“, „(Kopie 2)“, „(Kopie 3)“, Kopie der Kopie „(Kopie 4)“, alle nach dem Neueinlesen da; Fehlerfälle unbekanntes Projekt, zu wenig Speicher (keine Datei), fehlende Mediendatei, Clips ohne Medium, schreibgeschützter Ordner), `ProjectStartTest.copyNamesCountUpAndStayWithinTheLimit` |
| **Neu in 1.9.0 (JVM)** | `SpeedTest` (9 Tests: u. a. 50/200/400/10/25/150/33 % → richtige Länge, Stufen und Prozent-Anzeige, 100 % → 33 % → 1,37 → 10 % → … → 100 % ergibt genau die Ausgangslänge, getrimmter Clip behält seine gekürzte Quelle, verknüpfte Paare rücken genau einmal nach, verknüpfter Ton späterer Clips rückt mit, blockierender Clip → keine Änderung, KI je Videoclip), `InterpolationTimingTest` (4 Tests: Zwischenbild-Zeitpunkte bei 25 %, Anteil neuer Bilder bei 50/33/25/10 % und keine bei 60/120-fps-Quellen, variable Bildrate, Szenenwechsel-Schwellen), `TimeStretchTest` zusätzlich 400 %, 33 % und 10 % |
| **Neu in 1.8.0 (JVM)** | `SpeedTest` (5 Tests: 2× halbiert die Länge, langsamer schiebt spätere Clips, Bildraster und Grenzen 0,25–4×, Teilen/Trimmen/Keyframes folgen dem Tempo, Beschriftung und gesperrte Spuren), `TimeStretchTest` (4 Tests: Tonhöhe bleibt bei 2×, 0,5×, 1,5× und 0,75× – gemessene Grundfrequenz unverändert, Pegel ±1 dB, Anfang nicht ausgeblendet; Varispeed verdoppelt die Tonhöhe; Zeitlage ±45 ms ohne Drift; Quellschlüssel und Planpositionen) |
| **Neu in 1.7.0 (JVM)** | `MaskTest` (12 Tests: Rechteck → Viereck über einzelne Ecken, Scherung und Umkehrabbildung, Kreis rund (< 0,1 %) und Kreis → Ellipse, Standardformen, Punkte einfügen/löschen/rund, Pinsel/Radierer/Strich zurück/löschen/neu, Striche folgen der Maske, Kantenkurve und Grenzen, Animation aller Masken-Eigenschaften inkl. Form-Keyframes und Punkt einfügen, Duplizieren mit Keyframes und Löschen mit Aufräumen, Kopieren/Einfügen von Form-Keyframes, gesperrte Spur/Ton/Look-Einfügen), `FileProjectRepositoryTest.masksStrokesAndMaskKeyframesRoundTrip` |
| **Neu in 1.6.0 (JVM)** | `TextTest` (12 Tests: Textclips anlegen/ändern, Stilgrenzen, Fade/Slide/Zoom/Schreibmaschine, Lage und Keyframes, Untertitel aus Segmenten mit Zeilenumbrüchen und Ersetzen im Bereich, Teilen an der Wortgrenze, Zusammenfügen, Verschieben, Zeiten setzen, globaler/eigener Stil, SRT schreiben und lesen inkl. Umlaute und mehrzeilig, Spurreihenfolge S1/T/V/A), `ExportTest`/`OriginalSourceTest` (Container–Codec-Tabelle, Audio-Export-Einstellungen, Größenschätzung, Dateiendungen), `MatroskaTest` (3 Tests: EBML-Struktur, NAL-Umwandlung und avcC/hvcC/av1C, WAV-Köpfe 16/24/32f), `FileProjectRepositoryTest.textsSubtitlesAndTheirStylesRoundTrip` |
| **Unit-Tests (JVM)** | **Originalquelle** (`OriginalSourceTest`, 7 Tests: Hauptvideo nach Anteil, eindeutig/nicht eindeutig, exakte Übernahme, nächstbeste Werte mit Begründung (8K/120 fps/AV1/HDR/32 kHz/5.1/Opus), ganzzahlige Bildraten, Codecwechsel mit umgerechneter Bitrate, unbekannte Werte ohne Absturz, stufenweiser Rückfall bei Encoder-Grenzen), **Sicheres Speichern** (`FileProjectRepositoryTest`: Sicherungskopie, beschädigte und fehlende Projektdatei → Sicherung, vollständiger Projektstand mit Look, LUT, Übergang, Keyframes, Spuren und Ansicht), **Vorschau-Editor** (`LookStudioTest`, 5 Tests: Original ohne Farbe/Effekte mit gleicher Transformation, „Nur Clip“ auch bei verdecktem Clip und ausgeblendeter Spur, Abbrechen stellt Look und Keyframes wieder her, Vorschauposition und Clipreihenfolge, Aufteilung für 16:9/9:16 hoch und quer, kleines Handy, Tablet), **Export** (`ExportTest`, 6 Tests: Bildgrößen für 1080p/4K × 16:9/9:16/1:1 und individuell (gerade Kanten), Prüfung von Bildrate, Bitrate, Größe und Seitenverhältnis, Videobitrate nach Qualität und Codec, Dateigröße, Bildanzahl und Bildzeitpunkte für alle Bildraten (gleich den Bildanfängen der Vorschau, auch 29,97 fps), Restzeit, Dateinamen, Vorgaben aus dem Projekt), **Keyframes** (`KeyframesTest`, 11 Tests: alle vier Verläufe (Endpunkte, Mittelwerte, monoton), Interpolation mit Halten vor/nach den Keyframes und Verlauf je Abschnitt, „Video wächst von 40 % auf 100 %“ linear und mit Ease In/Out, „Musik beginnt laut und wird leiser“, alle Eigenschaften samt Begrenzung, Effektintensität skaliert den Blur-Radius, nicht animiert = fester Wert, nur passende Clips, gesperrte Spur; Setzen ersetzt innerhalb eines halben Bildes, Setzen mit aktuellem Wert verändert das Bild nicht; Verschieben einzeln/gemeinsam/begrenzt/auf einen anderen Keyframe; Löschen, Verlauf, Wert; Kopieren und Einfügen mit Abständen, in Bild und Ton und in einen anderen Clip mit gleichem Effekttyp; Keyframes bleiben beim Trimmen am Inhalt, Teilen ohne Sprung, Effekt entfernen entfernt seine Keyframes; Übernahme alter Lautstärke-Keyframes), **Mixer** (`AudioMixerTest.easedVolumeKeyframesAreSampleExactAndIndependentOfBlockSize`: Ease-In/Out-Lautstärke in 256er-, 2048er- und 333er-Blöcken **bitgleich**, Pegel folgt der Kurve auf 0,05 dB), **Übergänge** (`TransitionsTest`, 5 Tests: Schnittübergang mittig auf dem Schnitt und am folgenden Clip gespeichert, Quellzeiten mit Handles, Begrenzung und Einstellen der Dauer, Art wechseln behält die Dauer, Fades nur am passenden Rand, Randübergänge überschneiden sich nie, Übergang über die Spur darunter, Teilen behält Übergänge außen, auseinandergeschobene Clips → Randübergang, Entfernen, „auf alle Schnitte“), **Farb-Pipeline** (`ColorPipelineTest`, 9 Tests: neutral = unverändert und ohne Shader-Stufen, Belichtung verdoppelt lineares Licht, Temperatur/Tönung, Kontrast/Helligkeit/Schatten/Lichter, Sättigung −100 = grau, Farbton 120° = Rot → Grün, Farbräder (Lift hebt Schwarz, Weiß bleibt), Kurven inkl. Invertieren, LUT mit Intensität und fehlender LUT, Rundung wie eine RGBA8-Fläche), **Bild-Modell** (`VideoLookTest`, 6 Tests: Begrenzung, nur Videoclips, Effektliste/Reihenfolge, Transformation übersteht Teilen, monotone Kurven und Punktbearbeitung, .cube 3D/1D/Rundreise/Fehlerfälle, Werks-LUTs), **Effekte** (`EffectsTest`, 13 Tests, Messsignale mit Goertzel/RMS: gemessener EQ-Frequenzgang = gezeichnete Kurve (± 0,3 dB), Low Cut/High Shelf, flacher EQ bitgenau neutral; Compressor-Kennlinie und Make-up; Limiter überschreitet nie die Obergrenze und klirrt kaum (< −30 dB); Gate schließt/öffnet; Noise Reduction senkt Rauschen > 12 dB und erhält einen Ton (± 1,5 dB); Hall mit Pre-Delay und Abklingen; Delay-Zeit, Feedback und Ping-Pong; Distortion erzeugt Oberwellen; Stereobreite 0 % = mono, 200 % = vierfache Seitenenergie; De-Esser senkt 7 kHz > 6 dB, 200 Hz unverändert; Reihenfolge und Bypass in der Kette, Zustand bleibt bei Parameteränderung, Latenzsumme), **Mixer mit Effekten** (`MixerEffectsTest`, 6 Tests: Spur-EQ wirkt nur auf seine Spur, Master-Compressor und Pegelreduktions-Meldung, Master-Limiter hält −1 dBFS, Latenzausgleich (Clipstart trotz 584 Samples Effektlatenz), Reihenfolge Distortion/Gate, Hall klingt nach dem Clipende aus und wird beim Sprung gelöscht), **Effekt-Modell** (`AudioEffectsTest`, 5 Tests) und **Presets** (`PresetRepositoryTest`: eigene Presets überstehen den Neustart, gleicher Name ersetzt, Effektketten werden mit dem Projekt gespeichert), **Audio-DSP** (`AudioMixerTest`, `ResamplerTest`, 15 Tests: Summe der Spuren, Clip-/Spur-/Master-Verstärkung, stumm/solo/Master stumm, Panorama, samplegenauer Clipstart, Quell-In, Fades, Keyframes, Limiter und Übersteuerung, Glättung von Reglersprüngen, Ein-/Ausblendung ohne Knacken, Pegelanzeige; Resampling 44,1 → 48 kHz mit < 0,3 % Abweichung, Anti-Aliasing > 40 dB, stückweise = am Stück, Kanalabbildung), **Audio-Modell** (`AudioMixTest`, 8 Tests: dB, Panorama-Gesetz, Fade-Kurve, Keyframe-Interpolation und -Verankerung beim Trimmen, Teilen, Fade-Begrenzung, alle Audio-Bearbeitungen), **Schnittfunktionen** (`ClipEditsTest`, 24 Tests: Gruppenverschiebung, Spurwechsel mit Ausweichen, Kollision, Nudge, Trim an Bildgrenzen, Quell- und Nachbargrenzen, Quellende, Mindestlänge, Standbilder, Trim zum Abspielkopf, Teilen mit Quellkontinuität, Ripple-Löschen, Kopieren/Einfügen mit Verknüpfung und Ausweichen, Duplizieren, Verknüpfen, Sperren), Timeline-Operationen, **Multitrack** (Standardspuren, Spuren hinzufügen/löschen, eindeutige IDs, Überlagerung auf verschiedenen Spuren, Kollision auf derselben Spur, Typ- und Sperrprüfung, verknüpfter Ton weicht aus, stumm/solo), Timecode, Formaterkennung, Medienbeschreibungen, alte Projektdateien, Repository |
| **Screenshots (Paparazzi)** | 124 Bildschirmzustände, darunter (neu in 1.13.0) die Vollbild-Wiedergabe; (1.11.0) die Bedienfelder „Stabilisierung“ und „Tracking“ (hoch und quer, mit Flächen-Tracking und Perspektivraster in der Vorschau); (1.10.0) die Speichern-Animation im Editor (hoch, während des Speicherns; quer, bestätigt); (1.8.0) die Werkzeugleiste ohne Auswahl, mit Video-, Audio- und Textclip, die Schnitt-Reihe, das Tempo-Bedienfeld (hoch und quer) sowie die senkrechte Leiste im Querformat (9:16 mit Audioclip, 16:9 ohne Auswahl); (1.7.0) Masken-Bedienfeld mit verzerrtem Rechteck und abgezogener Ellipse (Form, Kante), Freihand mit Pinsel, Maske im Querformat und ohne Maske; (1.6.0) Text-Bedienfeld mit Stil, Animation und quer, ausgewählter Untertitel, Untertitel-Fenster, globaler Untertitelstil, Dialog „Automatische Untertitel“, Export mit Dateiformaten und „Nur Audio“ (hoch und quer); ferner das Export-Fenster mit übernommener Originalquelle (exakt und mit Anpassungen), Hinweis und Liste fehlender Medien, Speicherfehler im Vollbild-Schnittmodus, „Weiter bearbeiten“ auf der Startseite und die Medienquellen-Auswahl; ferner der Vorschau-Editor (Korrektur, Vergleich, LUT mit 9:16-Projekt, Effekte, Rückfrage; Pixel 6 hoch und quer, kleines Handy, Tablet quer, 9:16 quer); ferner die Startseite mit Vorschaubildern und Platzhaltern (hoch und quer), die Pop-ups „Neues Projekt erstellen“, „Projekt umbenennen“ und „Medien übernehmen“, der Import-Fortschritt und der Projektbrowser mit Vorschaubildern; ferner darunter die SFX-Bibliothek (Liste mit Wellenformen und laufender Wiedergabe, Suche mit Kategorie, Löschen mit Projekthinweis, leer, quer), der SFX-Reiter im Editor (hoch und im Querformat-Schnittmodus) und die Startseite mit SFX-Kachel; ferner darunter der Querformat-Schnittmodus mit 9:16- und 16:9-Projekt auf kleinem Handy (Nexus 5), Pixel 6 und Tablet (Pixel C), mit Audio-Bedienfeld, Einzelspur quer (9:16, 16:9) und hoch (kleines Handy), die bisherige Querformat-Ansicht und der Editor auf dem Tablet hochkant; außerdem darunter Export (Einstellungen, individuell mit H.265, Fortschritt, fertig, Fehler), darunter Keyframe-Editor (Skalierung aktiv mit Kurve, Lautstärke aktiv, quer), darunter Übergangsbibliothek und -bearbeitung (hoch und quer) mit Marken in der Timeline, darunter Farbe (Korrektur, Farbräder, Kurven, LUT, quer) und Effekte (Liste, Transform), darunter Effektkette, EQ-Editor (hoch und quer), Compressor-Editor und Master-Kette, darunter Audio-Bereich Clip und Mixer (hoch und quer), darunter Einzelspur-Ansicht Video (hoch) und Audio (quer), darunter Mehrfachauswahl mit Trim-Griffen, darunter Multitrack-Editor hoch/quer mit Filmstreifen, Wellenformen und Überlagerung sowie Platzhalter-Zustand |
| **Hinweis Screenshots** | Beim Qualitätscheck 1.1.0 fiel auf, dass die Paparazzi-Screenshots seit etwa Build 31 nicht mehr gerendert wurden: Ein Kompilierfehler im Testcode wurde durch `continue-on-error` in der CI verschluckt, die „51 Screenshot-Zustände“ in 1.0.0 waren also nicht aktuell geprüft. Behoben in Build 73; der Schritt bricht den CI-Lauf jetzt bei Fehlern ab. |
| **Hinweis Stabilität (1.5.0)** | Beim Qualitätscheck fielen zwei Ursachen sporadischer Fehler auf und wurden behoben: (1) Der CI-Emulator lief ohne Angabe teils mit nur 16 MB Java-Heap („growth limit 16777216“) – der 1080p-Exporttest brach dann zufällig mit OutOfMemoryError ab; der Emulator bekommt jetzt `vm.heapSize=512` (wie echte Handys). (2) Speicherstand, Meldungen, Importfortschritt und Exportstand wurden aus Hintergrund-Threads in den Oberflächenzustand geschrieben – in der App unkritisch, unter dem Compose-Testframework aber Ursache von „CalledFromWrongThreadException“; sie gehen jetzt über den Hauptthread. Danach Build 94 mit 60 von 60 Gerätetests. **1.6.0:** In Lauf 100 kam der 16-MB-Heap trotz `vm.heapSize` wieder vor (2 Export-Tests mit OutOfMemoryError). Die CI liest jetzt nach dem Start `dalvik.vm.heapgrowthlimit`/`heapsize` aus und setzt sie bei zu kleinem Wert per root neu (Lauf 101: 74 von 74). |
| **Gerätetests (Emulator, Android 10)** | Mit echten, per ffmpeg erzeugten Dateien in allen 7 Formaten (`app/src/androidTest/assets/media`). Siehe unten. |

**Gerätetests im Detail**

- **Neu in 1.16.0**: `MaskUiTest.previewToggleConfirmAndLeavingWithoutConfirmation` (alle 11 Prüfpunkte
  der Vorgabe per Touch, ausgewertet an echten Bildschirmfotos), `MaskUiTest.masksByTouchInPreviewPanelAndAfterReopening`
  auf den Entwurf umgestellt, `MaskDeviceTest.draftPreviewEqualsConfirmedProjectAndExport`; siehe Abschnitt
  „Maske erstellen: Entwurf, Vorschau und Bestätigen“.

- **Neu in 1.15.0** (`CutoutDeviceTest`, 2 Tests mit echten Modellen; `CutoutUiTest`): siehe Tabelle
  „Gemessen“ im Abschnitt „Automatisches Ausschneiden“. Testmedien: `cutout_person.mp4` (echte Person
  aus dem Ultralytics-Beispielbild mit exakter Alpha-Maske über bewegtem Hintergrund, bekannte
  Homographie je Bild, Mast, Lichtverlauf, zweite Person) und `cutout_people.mp4` (OpenCV `vtest.avi`,
  Bilder 0–47) mit Referenzrahmen aus dem Python-Prototyp, erzeugt mit `tools/testmedia/make_cutout_media.py`.
  UI-Test per Touch: Bedienfeld öffnen → Kandidaten → Person wählen → Masken berechnet → Ein/Aus →
  Zoom 2× → Pinsel „−“ über den Kopf → Neuberechnung, jeweils am gespeicherten Projekt geprüft.

- **Neu in 1.14.0** (`FrameAccurateFullscreenUiTest`, 2 Tests mit Bildschirm-Auslesung, siehe
  „Bildgenaue Vollbild-Wiedergabe“). `PlayerFullscreenUiTest` läuft weiter (Format, Halten, Regler,
  Zurück-Geste, Hochformat).

- **Neu in 1.13.0** (`PlayerFullscreenUiTest`, 2 Tests): Vollbild aus dem Vorschaufenster öffnen,
  Ausrichtung und Bildgröße je Format (16:9, 9:16), System-Leisten aus, Position übernommen; „−“/„+“
  einzeln und gedrückt gehalten mit Abgleich von Bildnummer und Timecode, Untergrenze Bild 0;
  Schieberegler (Ziehen am Griff, Tipp auf 3/4); Wiedergabe und Pause; Ziehen über das Bild schaltet
  nicht um, Tipp ins Bild aus/ein; Schließen über X und über die Zurück-Geste (nur das Vollbild
  schließt), danach Hochformat, Leisten sichtbar, Position gleich, Projekt unverändert.

- **Neu in 1.12.0** (`TimelineZoomUiTest`, `LongProjectUiTest`): Zoom-Schaltfläche per Touch –
  100 % → Gesamtansicht (Symbol „maximal hineinzoomen“) → 2500 % (Abspielkopf mittig) → zurück, zehnmal
  ohne Abweichung; Sprung in der Gesamtansicht lässt sie bestehen; Pinch hinein/heraus → Symbol „einpassen“;
  Scrollen bei 2500 % → Nummern bleiben richtig; Tipp in ein Bild im Lineal wählt genau dieses Bild;
  Bild für Bild über eine Sekunde (25 fps) mit Abgleich von Positionsanzeige und Lineal; Bildraten 24,
  29,97, 30, 50, 60 fps über die Sekundengrenze vor und zurück; Einzelspur-Ansicht; Querformat und zurück;
  10-Minuten-Projekt. Jede Beschriftung wird gegen die tatsächliche Abbildung Zeit → x der Timeline geprüft
  (Lage ± 0,75 px, Text, lückenlos, Abstand ≥ 14 dp). Bestehende Tests tippen „einpassen“ jetzt nur, wenn
  die Ansicht nicht schon eingepasst ist (`fitTimeline()`).
  `MaskDeviceTest.maskedPreviewIsFastEnough` misst jetzt den Bestwert aus zwei Durchgängen (derselbe Test
  schwankte auf dem CI-Rechner zwischen 278 und 416 ms je Bild; Grenze unverändert 400 ms).

- **Neu in 1.11.0** (`MotionDeviceTest`, `MotionUiTest`, Testvideos mit Grundwahrheit):
  - Messung gegen die bekannte Kamerabewegung, stabilisiertes Bild Bild für Bild nachgemessen (Stärken
    0–100 %), Ecken auf schwarze Ränder geprüft, gewollte Fahrt/Rollbewegung erhalten, Export = Vorschau.
  - Fassade vorwärts und rückwärts gegen die wahre Homographie, Punkt und Auto bis zur Verdeckung,
    Verlust gemeldet, manuelle Korrektur und Fortsetzen; magentafarbenes Logo perspektivisch an der
    Fassade (IoU je Bild), Verdeckung durch Verdeckungsmaske mit Keyframes, Export = Vorschau,
    Speichern/Laden pixelgleich; zwei Trackings für zwei Elemente.
  - Per Touch: Stabilisierung 50 % (Analyse im Hintergrund), Vorher/Nachher, Fläche anlegen, vier Ecken
    im Vorschaubild auf die Fassade ziehen, vorwärts verfolgen (Genauigkeit gegen die Grundwahrheit),
    Logo koppeln, Art wechseln, lösen, erneut koppeln; danach alles im gespeicherten Projekt.

- **Neu in 1.10.0** (`DuplicateAndSaveFeedbackUiTest`, per Touch, Build 125):
  - Duplizieren (Tests 1–8 der Anforderung): Projekt mit zwei Videoclips samt Ton, Trim, 50 % mit KI,
    LUT/Glow, Übergang, Logo mit Keyframes und Musik (6 Clips, 3 Medien) über das Kachelmenü
    dupliziert → Meldung „Projekt erfolgreich dupliziert“, Kachel „E2E Dup (Kopie)“ sofort sichtbar,
    eigene ID und Datei, Timeline/Medien/Einstellungen gleich; Kopie über „Öffnen“ geöffnet, dort
    geteilt und gespeichert; Original danach unverändert (Timeline und Revision), auch nach dem
    Öffnen; zwei weitere Kopien „(Kopie 2)“, „(Kopie 3)“ mit dem Originalinhalt; danach alle vier
    Projekte mit einem neuen Repository direkt von der Festplatte gelesen und die App neu gestartet:
    alle da, Original und Kopien richtig, die bearbeitete Kopie mit ihrer Änderung; Kopie der
    bearbeiteten Kopie heißt „(Kopie 4)“ und enthält deren Stand.
  - Speichern-Animation: Rahmen und Punkt erscheinen beim Drücken (Bildschirmfoto mitten in der
    Animation), die Animation meldet „Gespeichert“ und verschwindet, kein Hinweistext über der
    Vorschau, Datei wirklich geschrieben; während der Animation weiter geschnitten (Teilen wirkt);
    Speicherfehler über schreibgeschützten Projektordner → Animation ohne Bestätigung beendet,
    Knopf „Nicht gespeichert: … EACCES“, Fehlerhinweis; danach erfolgreich erneut gespeichert;
    Querformat: Animation liegt genau auf der Vorschau rechts (821 × 462 px).
  - `InterpolationDeviceTest.interpolationWorksFromThreadsThatComeAndGo`: vier Zwischenbilder auf vier
    nacheinander endenden Hintergrund-Threads (Absturzfix aus 1.9.0).
  - `ProjectSaveUiTest` wartet jetzt auf den Status des Speichern-Knopfs statt auf den entfallenen Hinweis.

- **Neu in 1.9.0:**
  - `InterpolationDeviceTest` (Exporte gegen die 120-fps-Referenz, Testmedien aus
    `tools/testmedia/make_interpolation_media.py`):
    - 25 % mit/ohne KI (Tests 12, 14, 15): Werte siehe Tabelle oben; Export 4,8 s (144 Bilder) mit KI 18,8 s (108 Zwischenbilder, Ø 128 ms je Bild, höchstens 689 MB Prozessspeicher), ohne KI 2,1 s; ohne KI je Quellbild viermal dasselbe Bild, mit KI jedes Bild neu.
    - Szenenwechsel: die Bilder zwischen alter und neuer Szene sind Quellbilder (PSNR 42,5 / 57,5 / 67,4 dB zum nächsten Quellbild), kein Mischbild.
    - 50 %, 20 %, 10 % (Test 13): richtige Länge und Bildzahl, keine wiederholten Bilder (50 %: 24 Bilder/811 ms, 20 %: 30 Bilder/1003 ms, 10 %: 60 Bilder/2005 ms; am bewegten Objekt ändert sich jedes Bild, die ersten Bilder zusätzlich direkt aus dem Renderer geprüft, weil der Software-Encoder des Emulators die ersten P-Bilder glättet).
    - Synchronität (Test 11): Blitz und 1-kHz-Ton im Testvideo bei 50 %, 200 %, 50 % mit KI und 10 % im Export: Blitz/Ton bei 966/1000 ms (50 %, erwartet 1000), 266/272 ms (200 %, erwartet 250), 966/1000 ms (50 % mit KI), 4833/4810 ms (10 %, erwartet 5000; ein Quellbild = 333 ms) – Bild und Ton jeweils innerhalb eines Ausgabe- bzw. Quellbilds.
    - Längerer Clip (Test 16): 3-s-Clip bei 25 % (12,1 s, 363 Bilder, 640 × 360) mit KI 55,1 s, ohne 3,8 s; Prozessspeicher 648 → höchstens 708 MB, kein Absturz.
    - Vorschau: Hintergrund füllt den Zwischenspeicher (25 Bilder in 3,5 s; Standbild an der Scheibe 35,4 dB mit KI gegen 23,7 dB ohne).
  - `SpeedUiTest` (per Touch, Tests 1–10, 12, 15): neu importierte Clips stehen auf 100 % (Anzeige „Standard“),
    Stufen 50/200/400/10 % mit Länge und nachrückendem Folgeclip im gespeicherten Projekt, eigener Wert 137 % im
    Eingabefeld, Tonhöhe beibehalten aus/an, KI an bei 50 % (Status „RIFE …“), zweiter Clip auf 200 % direkt dahinter
    ohne Überlappung, App neu gestartet → Werte unverändert, KI aus, „100 %“ setzt zurück. Bildschirmfotos `105_…`–`109_…`.
  - Weiterhin grün: `SpeedDeviceTest` (2× Bild und Ton), `ToolbarUiTest` (Tempo über die Leiste).

- **Neu in 1.8.0:**
  - `ToolbarUiTest` (per Touch, Tests 1–8 der Anforderung): (1) Projekt ohne Auswahl → nur die
    allgemeine Leiste, eine Zeile ≤ 64 dp; (2) Video antippen → genau die 8 Clipwerkzeuge, keine
    allgemeinen; (3) Audio antippen → Schnitt, Lautstärke, Audioeffekte, Keyframes, Tempo, **keine**
    Farbe/Maske/Effekte; (4) Auswahl aufheben → wieder allgemein; (5) zwischen Video-, Audio- und
    Textclips wechseln, ein offenes „Farbe“-Feld schließt sich beim Wechsel auf Audio; (6) „Text“ ohne
    Auswahl legt einen Text am Abspielkopf an, „Text“ mit Videoclip einen Text über genau diesem
    Clip; vorhandene Texte bleiben bearbeitbar; (7) nach jedem Schritt ist genau **eine**
    Leiste im Semantikbaum (keine halb ausgeblendete zweite); Tempo 2× über das Bedienfeld, Länge
    halbiert, „Tonhöhe erhalten“ aus; (8) Querformat: dieselbe Leiste senkrecht, Wechsel
    Video → Audio → keine Auswahl. Bildschirmfotos `98_…` bis `104_…`.
  - `SpeedDeviceTest`: WAV-Export eines 700-Hz-Tons mit 2× → mit Tonhöhenerhalt 700 Hz, ohne
    1400 Hz, jeweils halbe Länge; Videobild bei 2× gleich dem Quellbild zur doppelten Zeit;
    MP4-Export hat die halbe Länge.
  - Alle bisherigen UI-Tests bedienen die Werkzeuge jetzt über die neue Leiste (so wie ein Nutzer:
    Werkzeug in der Leiste, sonst im Feld „Schnitt“, sonst Auswahl aufheben).

- **Neu in 1.7.0:**
  - `MaskDeviceTest` (8 Tests, Rot maskiert über Weiß): jedes GPU-Bild Pixel für Pixel mit der
    Modell-Geometrie verglichen (Kanten ±2 px ausgenommen) – Rechteck, verzerrtes Viereck mit
    Scherung und Drehung, Kreis, Ellipse, Freihand mit Radieren und „Strich zurück“, Ring
    (Abziehen), Schnittmenge, Umkehren, Clip verschoben: jeweils **0 falsche Pixel**; Deckkraft
    50 % → 0,498; weiche Kante 10→90 % = 46,0 px bei erwarteten 46,1 px, Härte 50 % 19,2 px,
    Härte 100 % 0,8 px, Kante bleibt bei 212 px; Animation von Position, Drehung, weicher Kante und
    Form zu drei Zeiten; **Export** (MP4, animierte Maske, zusätzlich maskiertes Video) Bild für Bild
    gleich der Vorschau; Projekt speichern/laden → **bitgleiches** Bild; Zeit je Bild mit animierter
    Freihand- und Kreismaske (Emulator, Software-Grafik: 220–310 ms inkl. Auslesen).
  - `MaskUiTest` (per Touch in der App): Clip wählen, „Maske“, Rechteck anlegen (Rotanteil der
    Vorschau 0,95 → 0,35), Ecke unten rechts ziehen → Viereck (Rotanteil steigt), Kreis am
    Seitengriff zur Ellipse ziehen, Freihand malen/zweiter Bereich/radieren/zurück/alles löschen/neu
    malen, weiche Kante und Härte, Positions-Keyframe bei 1 s und Verschieben bei 4 s (Mitte bei
    2,5 s genau dazwischen), duplizieren und löschen, im Querformat weiter ziehen, App schließen und
    Projekt neu öffnen → alle Masken unverändert. Bildschirmfotos `92_…` bis `97_…`.

- **Neu in 1.6.0:**
  - `TextDeviceTest`: alle acht Schriften laden mit eigener Form (unterschiedliche Breiten, fett und
    kursiv als eigene Datei oder nachgebildet), eigene TTF importieren und verwenden, Bild als
    „Schrift“ abgewiesen; Box, Umrandung, Schatten, Ausrichtung, Zeilen- und Zeichenabstand im
    gezeichneten Bild nachgemessen.
  - `FormatsExportDeviceTest`: jede angebotene Container/Codec-Kombination echt exportiert und mit
    `MediaExtractor` wieder gelesen (Emulator: MP4, MOV mit `qt  `-Kennung, MKV – jeweils H.264 +
    AAC), WebM + H.264 abgewiesen; WAV 16/24/32f und MP3 128/192/320 kbit/s bei 44,1/48 kHz mono
    und stereo ohne Videospur (Pegel ±0,5 dB, MP3-Bitrate ±2 %); **WAV 32 Bit Float = Wiedergabe-Mix
    bitgleich** (größte Abweichung 0,0) mit Lautstärke-Keyframes, Effekten und einer stummen Spur
    (−171 dB, also nicht enthalten); eingebrannter Text (1 389 Pixel) und Untertitel (1 295 gelbe
    Pixel) im Exportbild, ohne Einbrennen 0 gelbe Pixel; SRT-Datei mit richtigem Inhalt.
  - `SpeechDeviceTest` (Modell „base“ wird in der CI vorab aufs Gerät kopiert): englische Sprachprobe
    → Sprache „en“, Text vollständig richtig, erster Untertitel bei 3,26 s (Sprachbeginn), Zeiten
    aufsteigend; deutsche Sprachsynthese → automatisch „de“; Abbrechen während der Erkennung,
    kaputte Modelldatei und Projekt ohne Ton ergeben verständliche Meldungen.
  - `TextUiTest` (echte Oberfläche per Touch): Text anlegen, eintippen, Farbe, fett, Größe, Ausrichtung,
    Schrift, Box, Schatten, Animation, Positions-Keyframe, Ziehen im Vorschaubild, dann quer
    weiterbearbeiten; Untertitel anlegen → Fenster, Start/Ende ±1 Bild, verschieben, teilen,
    zusammenfügen, globaler Stil, SRT-Export; „Automatische Untertitel“: Download-Rückfrage erscheint
    (abgelehnt → nichts geladen), Lauf mit Fortschritt, Ergebnis auf der Untertitelspur; Exportfenster
    trennt Video und Audio, Optionen passen sich an. Bildschirmfotos `80_…` bis `91_…`.

- `HomeImportUiTest` (neu in 1.3.0):
  - `newProjectDialogRenameDeleteAndPosters`: Vorschaubild für ein Projekt mit Video (Datei
    gespeichert, Bildinhalt aus dem Video, beim zweiten Mal unverändert wiederverwendet), Platzhalter
    für ein leeres Projekt; Pop-up „Neues Projekt erstellen“: OK gesperrt bei leerem und nur aus
    Leerzeichen bestehendem Namen, Fehlertext, Abbrechen legt nichts an, OK legt an und öffnet den
    Editor; im Editor „Vorschaubild“ → gewähltes Bild gespeichert; Umbenennen (leer gesperrt);
    „Automatisches Vorschaubild“; Löschen; „Videos importieren“ öffnet die Android-Dateiauswahl
    (Bildschirmfoto `57_dateiauswahl`)
  - `sharedMediaGoIntoNewAndExistingProjects`: vier Dateien gleichzeitig teilen (`ACTION_SEND_MULTIPLE`,
    Video hochkant, Video, Foto, Musik, nur vorübergehende Freigabe) → neues Projekt „E2E Geteilt“ im
    Format 1080 × 1920, alle vier im Medienpool und in der Timeline, als Kopie im App-Speicher
    byte-gleich, Originale unverändert; ein Video teilen (`ACTION_SEND`) → in ein vorhandenes Projekt;
    ein Video aus der Mediathek mit Leseberechtigung → der Mediathek-URI bleibt (keine Kopie)

- `SfxLibraryUiTest` (neu in 1.2.0) – SFX-Bibliothek in der echten App: Import von sechs Dateien auf
  einmal (WAV, MP3, AAC, M4A importiert; OGG „nicht unterstützt“, kaputte WAV „nicht lesbar“), Kopien
  im SFX-Ordner byte-gleich, Originale per SHA-256 und Änderungszeit unverändert, neue
  Repository-Instanz liest dieselbe Bibliothek, Doppelimport erkannt; Bibliothek über die Startseite,
  alle Wellenformen geladen, Suche, Kategorie erstellen/zuweisen/filtern, Umbenennen, Anhören und
  Pause, unbenutzten Soundeffekt löschen; im Editor „Zur Timeline hinzufügen“ auf A2 (Projekt
  verweist auf die Kopie), langes Drücken und Ziehen auf eine Audiospur bei 3,5 s (landet auf genau
  dieser Spur bei 3,5 s), danach Löschen und Rückgängig wie bei jedem Clip; verwendeten Soundeffekt
  löschen → Dialog nennt das Projekt, Datei bleibt und ist lesbar, übersteht das Aufräumen, die
  unbenutzte gelöschte Datei verschwindet; ein zweites Projekt sieht dieselbe Bibliothek

- `LandscapeModeUiTest` (neu in 1.1.0) – Querformat-Schnittmodus in der echten App:
  - `rotationSwitchesLayoutsAndKeepsEverything`: 9:16-Projekt im Hochformat auf 2 s, Clip gewählt,
    Audio-Bedienfeld offen → Drehen: Vorschau ganz rechts über ≥ 85 % der Höhe, Bild genau 9:16,
    Schnittfläche ≥ 55 %, System-Leisten aus; Position, Zoom, Auswahl und Bedienfeld unverändert;
    Bedienfeld per Kategorie schließen, Teilen im Querformat; Einzelspur quer (Spur links, Vorschau
    rechts); zurück ins Hochformat mit offener Einzelspur (Vorschau oberhalb, Spur ≥ 38 % der Höhe,
    Leisten wieder sichtbar); Teilen übersteht beide Drehungen und lässt sich rückgängig machen; an
    jeder Station wird per Bildschirmfoto geprüft, dass die Vorschau ein Bild zeigt
  - `landscapeProjectAndManualFullscreen`: 16:9-Projekt, „Vollbild-Schnittmodus“ im Hochformat
    erzwingt das Querformat: Vorschau oben rechts (≤ 46 % der Breite), Werkzeuge darunter, Teilen,
    Wiedergabe in der Steuerzeile; „Vollbild beenden“ → wieder Hochformat mit allen Änderungen
  - `layoutsOnSmallPhoneAndTablet`: dieselben Prüfungen per `wm size`/`wm density` als kleines Handy
    (640 × 360 dp) und Tablet (1280 × 800 dp), je 9:16 und 16:9, Übersicht und Einzelspur, dazu die
    Hochformat-Anordnung
- `FocusModeUiTest` prüft im Querformat jetzt: Spur füllt die Schnittfläche (≥ 55 % der Breite),
  Vorschau rechts daneben

- `LongProjectDeviceTest` (neu in 1.0.0) – 10-Minuten-Projekt mit 4 Video- und 4 Audiospuren und
  930 Clips (Fotos, Videos, Logos mit Keyframes und Glow, Überblendungen, Wipe, Farbkorrektur;
  Töne mit Lautstärke-Keyframes, EQ, Compressor, Panorama):
  - `longProjectSavesLoadsAndPlansFast`: verlustfrei speichern und laden (< 1,5 s), Ebenenplanung
    < 1 ms je Bild, Mischplan
  - `previewJumpsAcrossLongProjectWithBoundedDecodersAndMemory`: 60 Zufallssprünge, nie mehr als
    8 Video-Dekoder, Speicherverbrauch wird protokolliert
  - `realtimePlaybackAcrossClipBoundariesAndToTheEnd`: 5 min Echtzeit-Wiedergabe ab 4:59 über
    Hunderte Clipgrenzen: Uhr-Verhältnis 0,95–1,05, Bild folgt dem Ton < 40 ms, alle vier
    Tonspuren hörbar, Ende genau bei 10:00
  - `oneMinuteExportStaysInSyncToTheEnd`: 70-s-Export (1 750 Bilder) mit Schwarz/Weiß-Wechsel und
    Piepton alle 5 s, Projekt-Audio 44,1 kHz Mono: Schnitte bildgenau, AAC 44,1 kHz/1 Kanal, jeder
    Piepton innerhalb ± 2 ms und ohne Drift
- `LongProjectUiTest` (neu in 1.0.0) – dasselbe in der echten App mit 900 Clips: Öffnen < 5 s,
  Einpassen, Wischen, Sprung per Lineal auf 5:00, 3 s Wiedergabe, Clip antippen, Teilen,
  Rückgängig; Bildschirmfoto `42_langes_projekt`
- Release-APK (neu in 1.0.0, Schritt „Release-APK prüfen“): Signatur (`apksigner verify`),
  Installation per `adb install -r`, Kaltstart der `MainActivity` ohne Absturz, Bildschirmfoto
  `99_release_start`

- `ExportDeviceTest.multitrackExportMatchesPreviewFrameByFrameAndSound` – Projekt mit **drei
  Video- und vier Audiospuren** (V1 echtes Video mit Farbkorrektur und LUT → Cross Dissolve → Foto;
  V2 Logo mit Positions-/Transparenz-Keyframes und Glow; V3 Muster mit Wipe-Einblendung, Rotation
  und Blur-Intensität per Keyframes; A1 300 Hz mit Lautstärkeverlauf 0 → −12 dB, A2 700 Hz −6 dB
  mit EQ und Compressor, A3 1100 Hz ganz links mit Fade In, A4 stumm) als 640 × 360 / 30 fps
  exportiert und die fertige Datei wieder dekodiert:
  - Datei: H.264 640 × 360, **150 Bilder**, Zeitstempel 0 … 4,967 s, 5 Schlüsselbilder, AAC
    48 kHz Stereo; Eintrag in der Mediathek (Filme/VideoEditor, nicht mehr ausstehend, Größe stimmt).
  - **Bild = Vorschau**: mittlere Abweichung je Kanal an 10 Stellen 0,3 / 0,4 / 1,1 / 1,4 / 2,3 /
    3,4 / 12,0 / 7,3 / 2,4 / 2,0 (von 255; Rest ist H.264-Kompression, am größten mitten in der
    Überblendung auf einem Schlüsselbild); an jeder Stelle passt das gleichzeitige Vorschaubild
    besser als das vorige oder nächste (z. B. 3,4 gegen 7,5 / 13,6); Gegenprobe mit falschem Bild 98.
  - **Ton = Mix der Wiedergabe**: Pegel jeder Spur in vier Zeitfenstern, beide Kanäle, Export
    gegen Mix ±0,1 dB (z. B. A1 −16,5 → −16,5 dB, Hüllkurve −22,3 / −25,1 / −26,0 dB); A3 rechts
    stumm, A4 stumm. **Ton und Bild synchron**: Versatz −14 Samples (−0,3 ms) – der gemessene
    AAC-Vorlauf (2062 Samples) wird ausgeglichen.
  - Fortschritt steigt bis 100 %, Phasen in Reihenfolge, Restzeit bei 51 % 6,7 s nach 7,0 s
    (tatsächlich ≈ 6 s). Tempo auf dem Emulator: 12,6 Bilder/s bei 640 × 360.
- `…everyFrameRateAspectAndCodec` – 24/25/30/50/60 fps: jeweils genau 24/25/30/50/60 Bilder je
  Sekunde mit richtigem Abstand; 1080p 16:9 (1920 × 1080), **9:16** (1080 × 1920 – der
  Emulator-Encoder kann nur quer, also quer kodiert mit Drehmarke 90°, Player zeigen 1080 × 1920;
  Abweichung zur Hochkant-Vorschau 3,7), 1:1 (1080 × 1080). **H.265 und 4K**: der Emulator hat
  dafür keinen Encoder → klare Meldung („H.265 wird von diesem Gerät nicht unterstützt“,
  „3840 × 2160 … nicht unterstützt (höchstens 1920 × 1088)“).
- `…cancelErrorsAndBusyState` – Abbrechen nach 10 Bildern: Ergebnis „abgebrochen“, keine Datei
  im Cache, kein Eintrag in der Mediathek; Abbruch durch die aufrufende Coroutine ebenso; ein
  zweiter Export während des ersten wird abgelehnt; Meldungen für leere Timeline, fehlendes Medium
  („„Verschwunden.mp4“ ist nicht mehr verfügbar …“), 64 × 64 („mindestens 128 × 128“) und
  4096 × 4096 bei 60 fps („nicht unterstützt (höchstens 1920 × 1088)“); danach wieder exportbereit.
- `ExportUiTest` (per Touch): Export-Dialog öffnen, 1:1, 25 fps, Qualität Niedrig, AAC
  128 kbit/s, Dateiname; Exportieren – Fortschritt 0 → 10 → 28 → … → 100 %, Restzeit „ca. …“;
  „In der Mediathek gespeichert“, Datei 1080 × 1080, 2,005 s, mit Ton; zweiter Export, Dialog
  schließen → Leiste im Editor, darüber zurück, abbrechen → „Export abgebrochen“. Bildschirmfotos
  38–41.

**Durch die Export-Tests gefundene und behobene Fehler:** (1) Lag eine Zeit genau auf der Grenze
zwischen zwei Quellbildern eines Videos, zeigte das Standbild (Sprung) ein anderes Bild als
fortlaufende Wiedergabe und Export – jetzt gilt überall dieselbe Regel. (2) Der AAC-Encoder schiebt
gut 40 ms Stille vor den Ton; ohne Ausgleich wäre der Ton in der Datei um diesen Betrag zu spät.
(3) Der Software-Encoder hält das Schlüsselbild-Intervall nicht ein; Schlüsselbilder werden jetzt
jede Sekunde angefordert.

- `KeyframesDeviceTest.videoStartsSmallAndGrowsDuringPlayback` – echtes Video (H.264) wächst von
  30 % auf 100 % (Ease In/Out bis 2,5 s), alle 0,25 s offline auf der GPU gerechnet und die
  Bildfläche gemessen: Breite **96 96 104 120 154 208 262 296 312 320 320 320 px** bei Sollwerten aus
  dem Modell 96 97 103 120 153 208 263 296 313 319 320 320 (± 1 px), Höhe ebenso, immer mittig;
  sanfter Start, schnellste Änderung in der Mitte; die Bildfolge zweimal gerechnet ist identisch.
- `…positionRotationOpacityAndEffectIntensityAnimate` – Position von −30 % nach +30 % (X) und
  +10 % nach −10 % (Y): Mitte bei (64, 72) / (160, 90) / (256, 108) = genau Soll; Rotation 0° → 90°:
  Begrenzung 160×90 → 176×176 (45°) → 90×160; Transparenz 0 → 100 % mit Ease In: Rot 0 / 32 / 108 /
  255 (Soll 0 / 32 / 108 / 255); Effektintensität eines Gaussian Blur 0 / 25 / 50 / 100 %: Kontrast
  eines Schachbretts 127 / 100 / 70 / 21.
- `…musicStartsLoudAndFadesSlowly` – Musik (MP3) im Offline-Mix der Audio-Engine von 0 dB auf
  −30 dB in 3 s, alle 0,2 s gemessen (Goertzel): linear −2,0 −4,0 … −28,0 dB, Ease Out −5,6 −10,4
  −14,6 … −30,0 dB – jeweils auf ± 0,6 dB am Modell; zweimal gerechnet bitgleich.
- `KeyframesUiTest` (per Touch in der echten App): Clip wählen, Kategorie Keyframes, Skalierung;
  40 % per Regler, Raute setzt den Keyframe bei 0 s, bei 2 s setzt der Regler selbst einen Keyframe
  (100 %); **Vorschau per Bildschirmfoto gemessen**: bei 1 s 70 % der Breite (gemessen 0,701);
  ersten Keyframe antippen → Ease In/Out: bei 0,5 s 43,8 % (gemessen 0,438); Keyframe von 2 s auf
  3 s ziehen; beide kopieren und in einen zweiten Clip ab 4,5 s einfügen (gleiche Abstände und
  Verläufe); einen löschen, Rückgängig; Musik: Keyframe 0 dB bei 0 s, −30 dB bei 3 s per Regler,
  Ease Out. Jeder Schritt am gespeicherten Projekt geprüft. Bildschirmfotos 35–37.

- `TransitionsDeviceTest.everyTransitionTypeRendersAsSpecified` – jede Übergangsart auf der GPU
  gerechnet und an Farben gemessen (Rot → Blau, Schnitt bei 2 s, 1 s): Cross Dissolve bei 10/50/90 %
  = (229,0,26) / (127,0,127) / (26,0,229); Dip to Black/White in der Mitte schwarz/weiß; Wipe →/↑
  teilt das Bild genau in der Mitte; Slide bei 75 % bis 75 % der Breite; Zoom: Mitte halb/halb,
  Ecke nur das alte Bild; Blur: Kontrast eines Schachbretts 127 → 90 → 16; Fade In/Out halb bei 50 %.
- `…transitionsBlendAcrossVideoTracks` – Clip auf V2 blendet über Grün auf V1 ein (127,128,0) und
  wischt sich wieder aus (links schon Grün, rechts noch Rot).
- `…offlineRenderingIsFrameExactAndRepeatable` – alle 31 Bilder eines Übergangs (30 fps) zweimal
  offline gerechnet: **identisch**, gleichmäßig 255 → 0; echtes Video mit Handles (A über sein Ende,
  B vor seinem Anfang): Abweichung zur Mischung der einzeln dekodierten Quellbilder **0,06**.
- `TransitionsUiTest` (per Touch): Clip wählen, Effekte → Übergänge, am Ende (Schnitt mit Blau)
  Cross Dissolve, Dauer 1,5 s (= 45 Bilder), Art zu Wipe wechseln (Dauer bleibt), Richtung nach
  oben, harte Kante; **Vorschau per Bildschirmfoto gemessen**: oben (255,0,0), unten (0,0,248);
  Übergangsmarke in der Timeline antippen öffnet die Bearbeitung; Rot blendet über Grün auf V1 ein
  (Vorschau (127,128,0)); Fade Out am Ende, Entfernen, Rückgängig. Bildschirmfotos 32–34.

- `VideoEffectsDeviceTest.gpuColorCorrectionMatchesCpuReference` – Testbild durch die echte
  GPU-Vorschau (OpenGL ES 3) gerechnet und Pixel für Pixel mit der CPU-Referenz verglichen, für 18
  Einstellungen (jede Grundkorrektur einzeln, Farbräder, Kurven, LUT 100 %/70 %, alles zusammen mit 9
  Stufen): **mittlere Abweichung 0,00–0,10, größte Abweichung 1 von 255**.
- `…spatialEffectsChangeTheImageAsExpected` – gemessen an Kanten und Flächen: Gaussian Blur
  (Kantenübergang 0 → 28 px), Motion Blur (waagerecht 36 px, senkrecht 0 px), Glow (Schwarz neben
  Weiß → 91), Chromatic Aberration (Farbsäume), RGB Split (Rot/Blau genau ±4 px bei 360 Zeilen =
  12 px bei 1080), Sharpen und Schärfe (Überschwinger 80 → 40, 160 → 200), Film Grain (Streuung 17,
  wechselt je Bild), Schwarz-Weiß (R = G = B), Sepia, Vignette, Reihenfolge der Effekte.
- `…transformOpacityAndLayersComposite` – Transparenz 50 % (255 → 127), Skalierung 50 %,
  Position X +25 %, Rotation 180°, zwei Ebenen: Blau 50 % über Weiß = (128, 128, 255).
- `…videoIsDecodedFrameAccuratelyOnTheGpu` – MP4 (H.264) direkt in die GPU dekodiert, an 1,0 s,
  2,2 s, 0,4 s (zurückgesprungen) und 1,04 s (ein Bild weiter) mit dem Referenzbild verglichen,
  gemessen an den sich bewegenden Pixeln: Abweichung **1,3–1,4** zum richtigen Bild gegenüber
  **99–117** zum Nachbarbild – bildgenau auch nach Sprüngen.
- `…previewRendersEffectsLiveDuringPlayback` – Wiedergabe in eine 640×360-Fläche: nur
  Farbkorrektur + Kurven + LUT **42 fps** (23 ms/Bild); dazu Glow, Blur, Korn und Transformation
  **11 fps** (111 ms/Bild). Achtung: Der Emulator rechnet mit SwiftShader auf der CPU (keine echte
  GPU), ein Full-HD-Bild mit allen Effekten braucht dort 3,0 s. Auf echten Grafikchips ist ein
  Vielfaches zu erwarten, gemessen wurde das noch nicht.
- `ColorUiTest` (per Touch in der echten App, seit 1.4.0 im Vorschau-Editor): Videoclip antippen,
  „Farbe“ öffnet die Großansicht für diesen Clip; die **Vorschau per Bildschirmfoto gemessen** – nach
  „Sättigung −100“ grau, **vor dem Übernehmen nichts gespeichert**, Zurücksetzen (↺) → wieder farbig;
  Belichtung, Kontrast, Temperatur; Gain-Farbrad gezogen (→ 30°, Richtung des Fingers),
  Lift-Helligkeit; Kurve in der Mitte angehoben, Punkt auf der Blau-Kurve; importierte LUT wählen,
  Intensität 50 %, Werks-LUT; Glow und Sepia hinzufügen, Stärke, Reihenfolge, an/aus; „Übernehmen“
  speichert alles auf einmal; **ein** Rückgängig nimmt den ganzen Vorgang zurück, Wiederholen stellt
  ihn her; Transparenz, Rotation, Skalierung, Position und Rückgängig; Look auf ein Foto übertragen,
  der Ton bleibt unberührt. Bildschirmfotos 26–31.
- `LookStudioUiTest.previewStudioCompareSwitchCancelAndApply` (neu in 1.4.0): ohne Auswahl öffnet
  „Farbe“ den Clip am Abspielkopf; Hochformat-Aufteilung (Vorschau oben über die volle Breite, Bild
  genau 16:9, Regler ≥ 236 dp darunter); Sättigung −100 sofort grau im Bildschirmfoto, nichts
  gespeichert; Regler ziehen → Bilder in Entwurfsqualität gezählt, danach wieder volle Auflösung
  (Pixelbreite = Fläche); Original farbig, Bearbeitet grau, Vergleich links farbig/rechts grau,
  Linie per Bedienungshilfe auf 20 % verschoben; „Nächster Clip“ → Foto in der Vorschau, eigene
  Werte; „Vorheriger Clip“ → Video mit seinen Werten; Abbrechen → beide Clips unverändert, Vorschau
  wieder farbig; Zurück-Taste mit Änderungen → Rückfrage → Übernehmen speichert; in „Effekte“
  Gaussian Blur hinzufügen → Großansicht mit dem Effekt, Radius 30 → Bilddetails messbar weicher;
  Drehen ins Querformat: Vorschau links über die volle Höhe und > 55 % der Breite, Zustand bleibt;
  Abbrechen verwirft den Blur, der vorher übernommene Kontrast bleibt. Bildschirmfotos 60–63.
  Messwerte (Build 87): Sättigung der Vorschau 245 → 0 nach „Sättigung −100“; Vergleich links 253,
  rechts 0; Bilddetail 2,86 → 1,11 bei Blur-Radius 30; Querformat: Vorschaufläche 1613 von 2400 px
  Breite (67 %), volle Höhe.
- `ExportOriginalSourceUiTest` (neu in 1.5.0): Projekt mit kurzem 640×360-Clip und dem Hauptvideo
  (H.264 1280 × 720, 50 fps, 4,6 Mbit/s, AAC 48 kHz Mono): „Originalquelle“ wählt das Hauptvideo
  und zeigt ✓ für Auflösung, Bildrate, Codec, Videobitrate, Abtastrate, Kanäle sowie ≈ für die
  Audiobitrate (122 → 128 kbit/s). Die exportierte Datei wurde gemessen: **1280 × 720, 50,00 fps,
  H.264, 48 kHz, 1 Kanal, 128 kbit/s**. Danach von Hand 25 fps und Stereo → Export gemessen
  25,00 fps, 2 Kanäle. Zweites Projekt mit Hochkant-HEVC (1080 × 1920, 44,1 kHz Stereo): der
  Emulator hat keinen H.265-Encoder → „≈ H.265 → H.264“, Bitrate 3,1 → 5,1 Mbit/s für vergleichbare
  Qualität; Export gemessen 1080 × 1920, 30 fps, H.264, 44,1 kHz Stereo. Bildschirmfotos 66, 67.
- `ProjectSaveUiTest` (neu in 1.5.0):
  - `saveButtonRestartRestoreAndResume`: Projekt mit Video, Foto, Logo mit Keyframes, Musik mit
    Lautstärke/Panorama, Look mit LUT und Glow, Fade In; offenes Projekt wird vermerkt; an 1,5 s
    teilen, „Speichern“ → „Projekt gespeichert“, Knopf „Gespeichert hh:mm:ss“; Editor verlassen →
    Vermerk gelöscht; die Projektdatei, mit einer **neuen Repository-Instanz von der Festplatte**
    gelesen, ist gleich dem Stand der App (Clips, Look, LUT, Übergang, Keyframes, Lautstärken,
    Medienverweise ohne Kopie, Abspielposition 1,5 s, Zoom); neu geöffnet steht der Abspielkopf auf
    1,5 s; unterbrochene Sitzung nachgestellt → „Weiter bearbeiten“ → Projekt an derselben Stelle.
    Bildschirmfotos 68, 69.
  - `missingMediaIsReportedAndCanBeRelinked`: Mediendatei gelöscht → „1 Mediendatei fehlt“ →
    „Datei wählen“ (Dateiauswahl im Test beantwortet) → neue Datei unter derselben Medien-ID, alle
    Clips verbunden, Hinweis verschwindet. Bildschirmfoto 70.
- `GalleryImportUiTest.galleryPhotoPickerFilesEditAndShareIntoOpenProject` (neu in 1.5.0): Die
  Systemauswahl gehört anderen Apps; der Test beantwortet die von der App gestarteten Intents mit
  festen Dateien (Espresso-Intents) und prüft die gestarteten Intents: Startseite → Galerie
  (geprüft: `ACTION_CHOOSER` mit `ACTION_GET_CONTENT` und Mehrfachauswahl) mit zwei Videos und
  einem Foto → neues Projekt mit allen dreien auf V1; im Editor „Importieren“ → Fotoauswahl
  (auf dem Emulator ohne Photo Picker: Rückfall auf `ACTION_OPEN_DOCUMENT`) → Hochkant-Video;
  „Importieren“ → Dateien (`ACTION_OPEN_DOCUMENT` mit Audio) → Musik auf einer Audiospur; die
  importierten Clips an 1,5 s geteilt; Teilen, während das Projekt offen ist → Projekt im
  Zielfenster vorgewählt; „Bearbeiten in …“ (`ACTION_EDIT`) → übernommen. Am Ende 7 Medien,
  15 Clips. Bildschirmfotos 64, 65.

- `AudioEffectsDeviceTest.everyEffectChangesTheRealSignal` – Effekte am echten, aufbereiteten
  Signal (WAV/MP3/AAC über die Engine), Messwerte aus dem Emulator-Lauf:
  - EQ-Glocke −12 dB bei 1100 Hz → **−12,0 dB**; Low Cut 1 kHz/48 dB auf 300 Hz → **−84 dB**;
    andere Spuren unverändert (± 0,5 dB).
  - Compressor 4:1 ab −30 dB: −17,3 → **−26,8 dB** (rechnerisch −26,8).
  - Distortion: 3. Harmonische −15 dB (ohne Effekt −91 dB).
  - Stereo Width 0 % im Master: links = rechts (−20,0/−20,0 dB).
  - Reverb: Hallfahne nach dem Clipende −24 dB (ohne Hall Stille); Delay 500 ms: Echo exakt so laut
    wie das Direktsignal bei 50 % Mix, danach Stille.
  - Noise Reduction an verrauschter Sprache: Rauschen in den Pausen −38,8 → **−52,6 dB**, Silben
    unverändert (−10,5 → −10,5 dB); Noise Gate: Rauschen **−40 dB**, Silben unverändert.
  - De-Esser: Zischlaut −16,5 → **−30,2 dB**, Stimme unverändert (−14,0 → −14,0 dB); Master-Kette
    bleibt unter −6 dBFS;
    Reihenfolge Distortion→Gate vs. Gate→Distortion > 40 dB Unterschied; Latenzausgleich: Clipstart
    trotz Noise Reduction + Limiter bei Frame 24001 (Soll 24000, erstes Sample des Sinus ist 0).
- `…heavyEffectChainsRunInRealTime`: 4 Spuren × 9 Effekte (voller EQ, Gate, Noise Reduction,
  Compressor, De-Esser, Distortion, Delay, Reverb, Stereo Width) + Master-Kette: **10 s Audio in
  864 ms gerechnet (8,6 % eines Emulator-Kerns)**. Echtzeit-Wiedergabe damit, während 40-mal am EQ
  gedreht wird: Uhr-Verhältnis 1,001, **0 Aussetzer**, Pegelreduktion aller Compressoren gemeldet.
- `EffectsUiTest` (per Touch in der echten App): Audio → Effekte; Compressor hinzufügen (Editor
  öffnet sich), Schwelle −30 dB und Make-up per Regler, als Preset „Mein Sprecher“ speichern
  (Dialog), verstellen und Preset wieder laden; Reverb hinzufügen, nach oben schieben, ausschalten;
  EQ öffnen, Band „Mitten 2“ auf +6 dB/2 kHz per Regler, Bandpunkt „Mitten 1“ im Diagramm nach oben
  ziehen (→ +9,4 dB, Frequenz bleibt 400 Hz); Werkspreset „Telefon“; Master-Kette: Compressor an,
  Limiter-Obergrenze −3 dB und Rückgängig; FX-Knopf im Mixer öffnet die Kette von A2; Wiedergabe
  mit allen Effekten. Jede Bedienung wird am gespeicherten Projekt geprüft. Bildschirmfotos 23–25.

- `AudioEngineDeviceTest` – mit vier Testtönen (300 Hz WAV 44,1 kHz mono, 700 Hz MP3, 1100 Hz AAC,
  1900 Hz WAV 48 kHz), jede Frequenz im Ausgangssignal einzeln gemessen (Goertzel):
  - Aufbereitung aller Formate (auch Ton aus MP4) auf 48 kHz, Länge stimmt (± 60 ms).
  - Vier Spuren gleichzeitig: jede Frequenz in voller Höhe im Mix (± 0,5 dB). A2 stumm: nur 700 Hz
    verschwindet (> 60 dB), die anderen unverändert. Solo A3: nur 1100 Hz. Spur 50 % = −6,0 dB,
    Clip −12 dB = −12 dB, Panorama ganz links: rechts > 60 dB leiser, Master −6 dB auf alle,
    Master stumm = Stille, Fade-In/-Out, Keyframe-Rampe auf −20 dB, Clipstart bei 0,5 s auf ± 2
    Samples genau.
  - Echtzeit: Uhr läuft exakt in Echtzeit (Verhältnis 1,000), alle vier Spuren mit Pegel, Bild
    folgt der Audio-Uhr (< 40 ms), Stummschalten während der Wiedergabe wirkt nur auf die Spur,
    Sprung während der Wiedergabe (500 → 508 ms), Pause hält die Uhr an, 0 Aussetzer.
- `AudioUiTest`: Musik-Clip antippen, Fade-Out am Griff ziehen (→ 1,00 s), Audio-Bereich:
  Clip-Lautstärke −3/−6/−9 dB in einem Zug → **ein** Rückgängig setzt auf 0 dB zurück,
  Fade In/Out per Regler, Keyframes bei 2 s und 3 s setzen, Pegel −20 dB, zurückspringen, löschen;
  Mixer: A1-Fader −12 dB, A2 Panorama L 50, A2 stumm, A3 solo an/aus, Master −3 dB, Limiter aus/an;
  Wiedergabe mit Pegelanzeige und Status „48 kHz · Latenz …“. Bildschirmfotos 21–22.

- `FocusModeUiTest` (Smartphone-Emulator, Pixel-6-Profil, hoch und quer): V2 über das
  Vergrößern-Symbol öffnen → Übersicht ausgeblendet, Spur nutzt die volle Breite, Zoom 250 %; Clip
  antippen → Positionsanzeige „Hochkant · Start 00:00:01:00 · Dauer 00:00:03:00“; ±1/±10 Bilder
  (Ton wandert mit); Zoom per Schaltfläche und Zwei-Finger-Geste; Einpassen und horizontales
  Scrollen; Ziehen um 0,5 s auf Bildgrenze; Trimmen am Griff (−0,7 s, Ton mit); Teilen am
  Lineal-Abspielkopf („Position 00:00:02:00“). Zurück über „Übersicht“: **gespeichertes Projekt
  unverändert, Auswahl und Undo bleiben**. Audiospur A3 über „Spur darunter“, Musik-Clip
  auswählen, Anfang trimmen (Quell-In wandert mit), teilen. Zurück per Wischen nach unten,
  Öffnen per Doppeltippen, Zurück per System-Zurück-Taste, Querformat (volle nutzbare Breite),
  Zurück per Doppeltippen. Am Ende sind alle Clips vorhanden. Bildschirmfotos 17–20.

- `EditingViewModelDeviceTest` (8 Tests, echtes ViewModel mit echter Engine, echtem Speicher und
  echten Dateien, 30 fps): Auswahl einzeln/mehrfach/verknüpft/alle; Gruppe verschieben und auf V3
  (Ton bleibt auf A1), Kollision abgelehnt, Audio allein auf A3; Trim an Bildgrenzen, Bild und Ton
  gleich lang, Quell-In wandert mit, Verlängern genau bis zum Quellende, nicht in den Nachbarn,
  Ton allein trimmen; Teilen auf Bildgrenze mit Quellkontinuität, ohne Auswahl alles unter dem
  Abspielkopf; Löschen mit Lücke, Ripple-Löschen synchron; Kopieren/Einfügen mit neuer Verknüpfung,
  Ausweichen auf V2/A3, Duplizieren hinter die Auswahl; ±1 Bild, Anfang/Ende bis zum Abspielkopf,
  Lösen und Verknüpfen; 5 Bearbeitungen rückgängig und wiederholen. Jeder Stand wird mit dem
  gespeicherten Projekt verglichen.
- `EditingUiTest`: dieselben Funktionen per **Touch** in der echten App. Musik per langem Drücken
  ziehen → rastet mit Magnet **exakt** am Strand-Ende (3,023 s) ein; ohne Magnet landet sie auf
  einer Bildgrenze (3,3 s). Tippen wählt Bild+Ton („2 Clips“), Ziehen am Trim-Griff kürzt beide um
  29 Bilder, Teilen am Lineal-Abspielkopf, Ripple-Löschen, Rückgängig/Wiederholen über die
  Kopfzeile, Mehrfachauswahl („3 Clips“), Duplizieren, Kopieren, Einfügen, Löschen, verknüpfte
  Auswahl aus → nur das Bild wird um ein Bild verschoben. Bildschirmfotos 12–16.

- `MultitrackEngineDeviceTest.fourAudioTracksPlaySimultaneouslyAndIndependently`: WAV, MP3, AAC und
  der Ton eines MP4 auf A1–A4 spielen **gleichzeitig**, jede Spur weniger als 250 ms von der
  Timeline-Uhr entfernt. Stummschalten von A2 lässt die anderen Spuren unverändert. Solo auf A3
  macht nur A3 hörbar, Lautstärke je Spur, Pause stoppt alle, Sprung und Neustart synchron.
- `…waveformsAreComputedFromRealAudio`: Wellenformen aus WAV, MP3, AAC und MP4 mit richtiger
  Länge und richtigem Pegel, Speicher- und Datei-Cache
- `…filmstripsShowDifferentFramesOverTime`: 8 Einzelbilder im richtigen Format, sichtbar
  unterschiedlich
- `TimelineUiTest`: bedient die echte App per Touch. Geprüft werden alle 8 Spurköpfe, Clip per
  langem Drücken von V2 nach V4 ziehen (Startzeit bleibt, Überlagerung entsteht), Playhead per
  Lineal und Viewer „2 Ebenen“, Zwei-Finger-Zoom, horizontales und vertikales Scrollen, Spur
  hinzufügen, Wiedergabe (Timecode läuft von 2 s bis zum Ende, 7 s) und Querformat. Dabei
  entstehen Bildschirmfotos.

Stand Build 94 (Version 1.5.0): **60 Gerätetests bestanden** auf dem Emulator (Android 10, Pixel-6-Profil). Auf einem echten Android-Gerät – auch dem vorgesehenen Samsung Galaxy S23 Ultra – wurde nicht getestet (in der Arbeitsumgebung steht keins zur Verfügung).

- `MediaEngineDeviceTest.probeReadsAllSupportedFormats`: Format, Typ, Dauer (±150 ms),
  Auflösung, Bildrate, Abtastrate, Kanäle und Codecs aller 7 Formate
- `…probeRejectsUnsupportedAndBrokenFiles`: MKV wird abgelehnt, eine beschädigte MP4 als unlesbar
  gemeldet, eine gelöschte Datei als nicht verfügbar erkannt
- `…thumbnailsAreSmallAndCached`: höchstens 320 px, Ausrichtung korrekt, unter 60 KB,
  zweiter Aufruf aus dem Cache, Audio ohne Cover ohne Fehler
- `…playerPlaysVideoAndAudioFormatsWithSound`: MP4, MOV, WAV, MP3 und AAC werden abgespielt, mit
  ausgewählter Tonspur und laufender Audio-Uhr. Geprüft werden außerdem Pause, exaktes Springen,
  Stummschalten und das Ende der Wiedergabe.
- `…brokenFileReportsPlaybackError`: Fehlerstatus mit Meldung statt Absturz
- `MediaWorkflowUiTest`: bedient die echte App. Projekt öffnen → Medien → alle 7 Medien im Pool →
  Video abspielen (Position läuft) → Vollbild → Pause (Position steht) → zur Timeline (Clip auf V1 und
  A1) → Nutzung im Pool sichtbar → Audio abspielen → Bild ansehen → Clip im Editor. Dabei entstehen
  Bildschirmfotos vom Gerät.

Nicht automatisiert ist die Auswahl im System-Dateimanager selbst (fremde System-UI). Die Tests
nutzen dieselbe Import-Logik mit Dateien aus dem App-Cache.

**Durch die Gerätetests gefundener und behobener Fehler:** JPG und PNG wurden beim Import als
„nicht lesbar“ gemeldet, weil das Auslesen der Bildgröße (`inJustDecodeBounds`) absichtlich `null`
liefert. Außerdem überdeckte die zunächst verwendete `SurfaceView` die Kopfzeile des Players.

## 5. Build & Installation

Jeder Push auf `main` startet `.github/workflows/android.yml`:

1. Unit-Tests (`core:model`, `core:motion`, `core:data`, `engine:api`), `assembleDebug`, `assembleRelease`, Test-APK
2. Paparazzi-Screenshots (`Screenshots-<Nr>.zip`)
3. Android-Emulator (API 29, Pixel 6) starten, Gerätetests ausführen
4. Release-APK prüfen: Signatur, Installation und Start auf dem Emulator
   (`Release-Pruefung-<Nr>.txt`)
5. Vorab-Release `build-<Nr>` mit APKs, `Geraetetests-<Nr>.txt` (Ergebnisliste),
   `Geraete-Screenshots-<Nr>.zip` und `Geraete-Logcat-<Nr>.txt`
6. Der Lauf schlägt fehl, wenn ein Gerätetest oder die Release-Prüfung fehlschlägt.
7. Bei einem Versions-Tag (`v*`, z. B. `v1.0.0`) wird zusätzlich – nur wenn alles bestanden hat –
   das endgültige Release mit `VideoEditor-<Version>.apk`, Testliste und Installationsprüfung
   veröffentlicht. Das Release wird trotzdem
   veröffentlicht, die Ergebnisliste zeigt dann, was nicht bestanden hat.

**Version 1.0.0:** `VideoEditor-71.apk` im Vorab-Release `build-71`
(<https://github.com/tingeltangel1993/Video-Editor/releases/tag/build-71>). Ein Release `v1.0.0` entsteht
automatisch, sobald der Tag `v1.0.0` gepusht wird (siehe oben).

**Installieren:** `VideoEditor-71.apk` (oder `VideoEditor-<Nr>.apk` aus einem späteren Release) auf dem Gerät öffnen (Installation aus
unbekannten Quellen erlauben). Release-Builds sind mit dem öffentlichen Vorschau-Schlüssel
`keystore/preview.jks` signiert und lassen sich übereinander installieren. Vor einer
Store-Veröffentlichung ist er durch einen geheimen Schlüssel zu ersetzen.

**Lokal:** `./gradlew assembleRelease`; Gerätetests mit `./gradlew connectedDebugAndroidTest`.

## 6. Bekannte Einschränkungen

- **Automatisches Ausschneiden (1.15.0):** Nur auf dem Emulator gemessen (1,7–2,1 s je Bild auf
  2 x86-Kernen). Auf dem **S23 Ultra nicht gemessen** – geschätzt (XNNPACK, 4 Threads auf
  Snapdragon 8 Gen 2) etwa 0,4–0,8 s je Bild, d. h. eine Minute 30-fps-Video (1 800 Bilder) rund
  12–25 Minuten im Hintergrund; das ist eine Schätzung, keine Messung. GPU und NPU werden nicht
  genutzt (CPU über XNNPACK, Begründung oben). Teilt ein schmaler Gegenstand das Objekt in zwei
  Hälften, fehlt dort für ein Bild eine Hälfte (Pinsel „+“ behebt es). Köpfe werden aus dem
  Personenrahmen abgeleitet (oberes Fünftel, aufrechte Haltung) – es gibt kein eigenes Gesichtsmodell;
  bei liegenden oder stark geneigten Personen passt der Kopfrahmen nicht. Haare und Halbtransparenz
  (Glas, Rauch) werden von MobileSAM nur in der Auflösung seiner Maske erfasst; die Kantenverfeinerung
  am Bild hilft, ersetzt aber kein echtes Matting (keine echten Teil-Transparenzen innerhalb des
  Objekts). Bewegungsunschärfe wird als harte Kante mit weicher Verfeinerung dargestellt. Die Modelle
  vergrößern die APK um etwa 56 MB Modelle plus die ONNX-Runtime-Bibliotheken. YOLO11 steht unter
  AGPL-3.0 – für eine Veröffentlichung im Play Store wäre eine Lizenzklärung (oder ein anderes
  Erkennungsmodell) nötig; MobileSAM ist Apache-2.0. Freigestellte Bereiche sind im Export schwarz,
  wo keine Spur darunter liegt (MP4/H.264 kennt keine Transparenz).

- **Bildgenaue Vollbild-Steuerung (1.14.0):** Ein Rückwärtsschritt muss ab dem vorherigen Schlüsselbild
  neu dekodieren; bei Material mit langen Schlüsselbild-Abständen dauert er länger als ein Vorwärtsschritt.
  Auf dem Emulator (Software-Grafik) braucht ein Schritt mit Glow/LUT in 1080p über eine Sekunde; das
  S23 Ultra rechnet mit Hardware-GPU und -Dekoder, ist aber nicht gemessen. Bildstabilisierung und
  Motion Tracking werden im Vollbild über dieselbe Bildausgabe gezeigt, der Bildschirm-Test deckt sie
  nicht eigens ab (sie haben eigene Gerätetests). Gedrückt halten wiederholt mit etwa 11 Bildern/s,
  unabhängig davon, wie schnell die Bildausgabe folgt (bei schwerem Material kann sie hinterherlaufen).

- **Vollbild-Wiedergabe (1.13.0):** Die Ausrichtung folgt dem Projektformat; wer ein Querformat-Projekt
  hochkant ansehen möchte, kann das nicht umschalten. Nur auf dem Emulator geprüft (dort mit
  Drei-Tasten-Navigation; die Ausnahme des Schiebereglers von der Zurück-Geste bei Gestennavigation ist
  nicht auf einem Gerät mit Gestennavigation geprüft).

- **Zeitlineal/Zoom (1.12.0):** Bei 23,976 und 29,97 fps folgt die Nummerierung dem Non-Drop-Frame-Timecode
  der Positionsanzeige; die Sekunden-Beschriftung „00:02“ liegt dann bei 2,002 s statt genau 2,000 s
  (Drop-Frame-Timecode gibt es nicht). Die Gesamtansicht gilt als verlassen, sobald gescrollt oder gezoomt
  wurde oder sich die Breite ändert (z. B. Drehen) – die Schaltfläche passt dann zuerst wieder ein. Nur auf
  dem Emulator geprüft (nicht auf dem S23 Ultra).

- **Stabilisierung und Motion Tracking nur auf dem Emulator geprüft**, nicht auf dem Samsung Galaxy S23
  Ultra: weder Geschwindigkeit noch Wärme noch echte Handy-/Drohnenaufnahmen (getestet wurde mit
  synthetischen Videos bekannter Bewegung). Die Analyse rechnet auf der CPU (Kotlin, ein Thread);
  dekodiert und verkleinert wird per Hardware-Dekoder und GPU. Eine GPU-/NPU-Beschleunigung der
  Analyse selbst gibt es nicht. Erwartung (nicht gemessen): deutlich schneller als der Emulator.
- **Stabilisierung:** 2D-Korrektur (Verschiebung, Drehung, Zoom) – keine Entzerrung von Rolling-Shutter
  („Wackelpudding“) und keine 3D-Stabilisierung/Parallaxe; starke Bewegungsunschärfe im Bild bleibt
  sichtbar. Die Zuschnitt-Grenze kann die Korrektur bei sehr starkem Wackeln abschwächen. Sehr lange
  Clips werden vollständig analysiert (Dauer etwa Bildzahl × Zeit je Bild).
- **Tracking:** Bei vollständiger Verdeckung, sehr schneller Bewegung (mehr als etwa ein Viertel des
  Bereichs je Bild), starker Unschärfe oder sich wiederholenden Mustern wird „verloren“ gemeldet – dann
  von Hand korrigieren und fortsetzen; eine automatische Wiederaufnahme gibt es nicht. Objekte, die sich
  stark verformen (Person dreht sich ganz um), verliert das Objekt-Tracking eher. Das Planar Tracking
  setzt eine ebene Fläche voraus; bei sehr großen Blickwinkeländerungen (über ~40°) steigt der Fehler
  (gemessen bis 3,1 px bei 640 Pixeln Breite). Tracking-Zeiten bis ~35 min Quellzeit (int32-µs).
- **Kopplung:** Wird ein getrackter Clip geteilt, bleibt die Kopplung beim ersten Teil (das Element steht
  danach still). Das Verschieben eines gekoppelten Texts im Vorschaubild verschiebt seine Lage im
  Ankerbild. Eine mitgeführte Maske wird am Ankerbild bearbeitet.
- **Verdeckung:** Vorder- und Hintergrund werden über Masken getrennt (manuell, mit Keyframes, einem
  Tracking folgend). Eine **automatische Vordergrund-Hintergrund-Trennung** (Segmentierung,
  Tiefenschätzung) ist nicht umgesetzt – dafür wäre ein eigenes KI-Modell nötig.

- **Duplizieren und Speichern-Animation nur auf dem Emulator geprüft**, nicht auf dem Samsung Galaxy
  S23 Ultra (Bildschirmgröße 6,8″, 120 Hz – die Animation ist zeitbasiert und sollte dort flüssiger
  laufen, gemessen ist das nicht). Der „Neustart“ im Test ist ein Neueinlesen aller Projektdateien
  mit einem frischen Repository plus Neustart der Activity – der App-Prozess selbst wird im
  Instrumentierungstest nicht beendet. „Zu wenig Speicher“ ist nur im Unit-Test (künstlich kleiner
  freier Speicher) geprüft, nicht mit einem tatsächlich vollen Gerätespeicher.
- **Duplizieren teilt die Mediendateien:** Löscht oder verschiebt man eine Quelldatei außerhalb der
  App (Galerie), fehlt sie in Original und Kopie gleichermaßen (wie bisher: Hinweis und neu zuordnen).
  Eine eigene Kopie der Medien je Projekt wird bewusst nicht angelegt (Speicherplatz).

- **KI-Frame-Interpolation nicht auf dem Samsung Galaxy S23 Ultra geprüft (Test 17 offen):** Alle
  Messungen stammen vom Emulator **ohne GPU** – RIFE lief dort auf 2 CPU-Kernen (im Mittel 120–130 ms je Zwischenbild, überwiegend bei 640 × 360).
  Auf dem S23 Ultra soll die Adreno-740-GPU über Vulkan rechnen; dieser Weg ist nur auf dem
  Entwicklungsrechner mit Software-Vulkan auf Gleichheit geprüft, **Geschwindigkeit, Speicher und
  Wärme auf dem Gerät sind nicht gemessen**. Schlägt Vulkan dort fehl, rechnet die App auf der CPU
  (langsam, aber gleiches Ergebnis).
- **KI-Interpolation – Grenzen:** RIFE ist kein Zaubermittel: sehr schnelle Bewegung (deutlich mehr als
  etwa ein Zehntel der Bildbreite zwischen zwei Quellbildern), starke Bewegungsunschärfe, dünne
  Strukturen (Haare, Gitter), sich kreuzende oder verdeckende Bewegungen können Verzerrungen und
  „schwimmende“ Kanten zeigen – das Testvideo deckt Schwenk, schnelle Scheibe, Arm und kreuzende
  Quadrate ab, nicht echte Personen oder Haare. Die Szenenwechsel-Erkennung ist eine Schwelle
  (Histogramm/Differenz): sehr harte Blenden gelten als Schnitt (dann Quellbild statt Zwischenbild),
  ein Schnitt zwischen sehr ähnlichen Motiven kann unerkannt bleiben. Keine NPU; kein TTA-/UHD-Modus
  von RIFE (doppelte Rechenzeit). Quellen über der Rechengröße (z. B. 4K) werden bei aktiver
  KI-Interpolation für den ganzen Clip in der Rechengröße (1920 bzw. 1280 px) ausgegeben und
  hochskaliert. Export mit KI dauert ein Vielfaches (Emulator, 640 × 360: 4,8 s Video 18,8 s statt 2,1 s; 12 s Video 55 s statt 4 s).
- **Vorschau mit KI:** Während der Wiedergabe zeigt die Vorschau Zwischenbilder erst, wenn der
  Hintergrund sie berechnet hat (Fortschritt im Bedienfeld); davor die herkömmliche Zeitlupe. Der
  Zwischenspeicher belegt bis zu 1,5 GB im Cache.
- **APK-Größe:** ca. 32 MB statt 14 MB (Modell und ncnn).
- **Werkzeugleiste und Tempo (1.8.0) nicht auf dem Samsung Galaxy S23 Ultra geprüft:** Bedienung,
  Animation und Platzverhältnisse wurden auf dem Emulator (1080 × 2400, 411 dp breit – so breit wie
  das S23 Ultra) und in Paparazzi-Screenshots (hoch und quer) geprüft, nicht auf dem Gerät selbst.
- **Tempo – Grenzen:** 10 % bis 400 %, konstant je Clip (keine Tempo-Rampen/Keyframes; die Architektur ist vorbereitet). Die
  Zeitdehnung (WSOLA) verschmiert kurze Anschläge um bis zu etwa 43 ms, bei Musik mit harten
  Transienten hörbar; es gibt keine Drift. Die Tonfassung für ein neues Tempo wird einmal berechnet
  (Fortschritt in der Statusanzeige) – bis sie fertig ist, ist der Clip in der Vorschau stumm; der
  Export wartet darauf. Bei 10 % mit „Tonhöhe beibehalten“ klingt Ton deutlich verwaschen
  (zehnfache Dehnung). Nachrücken: eigene Spur und Spuren verknüpfter Partner; andere Spuren bleiben
  stehen. Standbilder und Texte haben kein Tempo. Die Länge ist auf Bilder gerundet; bei sehr kurzen
  Clips weicht die wirkliche Dauer daher um bis zu ein halbes Bild vom rechnerischen Wert ab.
- **Sporadische Testfehler (Emulator):** In den Zwischenläufen 105–111 schlugen vereinzelt ältere,
  zeitkritische Tests fehl, die im nächsten Lauf ohne Änderung wieder bestanden (`SfxLibraryUiTest`
  beim zweiten Anhören, `ColorUiTest` GPU-Vorschau sofort, `HomeImportUiTest` Vorschaubild nach
  15 s, `LookStudioUiTest` einmal ein Compose-Threadfehler beim Drehen). Der abschließende Lauf 112
  bestand alle 87 Gerätetests. `SfxPreview` protokolliert seine Zustände jetzt (Tag `SfxPreview`),
  um einen erneuten Fehler eingrenzen zu können.
- **Neuer Text öffnet die Tastatur:** Wie bisher bekommt ein neuer Text sofort den Fokus. Im
  Hochformat bleiben dann neben Textfeld und Tastatur kaum Vorschau und Timeline sichtbar; „Text“ in
  der Leiste erneut antippen schließt das Feld.
- **Werkzeugleiste – Abweichungen vom alten Aufbau:** „Löschen“ ohne Auswahl löscht den Clip unter
  dem Abspielkopf (oberste Videospur, sonst Ton); „Untertitel“ ist als allgemeiner Eintrag
  dazugekommen; „Farbe“, „Effekte“ und „Maske“ sind nur noch mit ausgewähltem Videoclip erreichbar
  (vorher auch ohne Auswahl mit Hinweistext).

- **Masken (1.7.0) nicht auf dem Samsung Galaxy S23 Ultra geprüft:** Alles lief auf dem
  Android-10-Emulator mit Software-Grafik. Dort kostet ein Bild mit animierter Freihand- und
  Kreismaske samt weicher Kante 220–310 ms – gemessen je Standbild-Aufruf einschließlich Neuladen des Projekts und Auslesen des Bilds, also kein direktes Maß für die Wiedergabe; auf der Adreno-GPU des S23
  ist es deutlich schneller zu erwarten, aber **nicht gemessen** – ruckelt die Wiedergabe mit vielen
  animierten Masken, ist das die erste Stelle zum Optimieren (Rasterung auf der GPU statt CPU).
- **Masken – Grenzen:** höchstens 8 Masken je Clip, 64 Kontrollpunkte je Form, 500 Pinselstriche je
  Freihandmaske. Pinselstriche selbst sind nicht animierbar (die Freihandmaske als Ganzes schon:
  Position, Größe, Drehung, weiche Kante). Die Pinselspitze ist hart; weich wird die Kante über
  „Weiche Kante“ der ganzen Maske. Verzerrung (Scherung) wird nicht animiert – über Form-Keyframes
  (Punkte ziehen) lässt sich jede Verzerrung animieren. Masken gibt es für Video- und Bildclips,
  nicht für Texte. Keine Bewegungsverfolgung (Tracking) und keine Bézier-Anfasser zum Ziehen –
  Kurven entstehen über runde Punkte.
- **Griffe großer Masken** (z. B. eine Freihandmaske über das ganze Bild) werden über den Rand der
  Vorschau hinaus gezeichnet; anfassen lassen sie sich nur innerhalb der Vorschau – dann über
  „Form“ (Regler) oder zwei Finger verkleinern.
- **Meldungen über der Vorschau:** Hinweise (z. B. „… gelöscht“) erscheinen oben über dem
  Vorschaubild und fangen dort für einige Sekunden Berührungen ab; beim Neuzeichnen einer
  Freihandmaske wird deshalb keine Meldung gezeigt.
- **Version 1.6.0 (Text, Untertitel, Formate) nicht auf dem Samsung Galaxy S23 Ultra geprüft:** Alle Prüfungen liefen auf dem
  Android-10-Emulator (x86_64, Software-Grafik, nur Software-Encoder). Auf dem S23 zu prüfen:
  Geschwindigkeit der Spracherkennung, Bedienung des Texteditors mit echtem Finger und Tastatur,
  H.265-/AV1-/VP9-Export mit den Hardware-Encodern, WebM mit Opus.
- **Exportformate:** Der Emulator hat nur einen H.264-Encoder und keinen Opus-Encoder. Geprüft
  sind deshalb nur MP4, MOV und MKV mit H.264 (geschrieben, wieder gelesen, richtige Spuren);
  MKV mit H.265 nur am Rechner mit ffmpeg. **WebM/VP9, H.265 in MP4/MOV und AV1 sind auf keinem
  Gerät getestet.** Die App bietet sie nur an, wenn das Gerät einen passenden Encoder meldet.
  MOV ist technisch eine MP4-Struktur mit QuickTime-Kennung (keine `.mov`-Atome wie `wide`) – Player
  und Schnittprogramme lesen das, ein streng prüfender QuickTime-Validator könnte es bemängeln.
  Die Drehungs-Markierung (für Encoder, die Hochkant nur quer kodieren können) gibt es nur in
  MP4/MOV; kann ein Encoder ein Hochkant-Format nicht direkt, lehnt der Export in MKV/WebM mit
  Hinweis ab.
- **Automatische Untertitel:**
  - Genauigkeit hängt vom Modell ab. Mit „base“ wurde englische Sprache fehlerfrei erkannt; eine
    deutsche *Sprachsynthese*-Probe ergab Fehler („scheiden“ statt „schneiden“, „untertitelmärden“
    statt „Untertitel werden“). Mit echter Sprache und „small“ ist es besser, aber langsamer.
  - Geschwindigkeit auf dem Emulator (2 Kerne): ca. 15–30 s für 9–14 s Ton mit „base“. Auf dem S23
    (8 Kerne, ARM-Dotprod) ist es deutlich schneller zu erwarten, aber **nicht gemessen**.
  - Der Fortschrittsbalken springt in 30-s-Fenstern; bei kurzen Clips steht er bis zum Ende auf 5 %
    (die verstrichene Zeit läuft mit).
  - Nur 64-Bit-Geräte (arm64-v8a, x86_64); auf arm64 wird ARMv8.2 mit Dotprod/FP16 vorausgesetzt
    (S23: ja). Fehlt das, ist der Knopf mit Begründung gesperrt.
  - Sprechererkennung, Übersetzung und Wort-für-Wort-Hervorhebung gibt es nicht.
- **Text:** Texte liegen immer über allen Videospuren (keine Text-Ebene zwischen zwei Videos).
  Schrift-Keyframes gibt es für Lage, Größe, Drehung und Deckkraft, nicht für Farbe oder Schriftgröße
  selbst. Untertitel mit globalem Stil haben keine eigenen Keyframes. „Arial“ ist die metrisch
  gleiche, freie Schrift Arimo (Arial selbst darf nicht mitgeliefert werden). Rechts-nach-links-Schrift
  und Emoji-Farbschriften sind nicht geprüft.
- **Audio-Export:** MP3 nur mit konstanter Bitrate (CBR), ohne ID3-Tags. LAME steht unter LGPL
  (Quelltext im Repository, dynamisch gelinkt als `libvemp3.so`).
- **APK-Größe:** ca. 14 MB statt 2,5 MB (installiert ca. 35 MB, weil die nativen Bibliotheken
  beim Installieren entpackt werden), da whisper.cpp und LAME für arm64 und x86_64 mitgeliefert
  werden. Reine 32-Bit-Geräte können die App weiter installieren, bekommen aber keine
  Spracherkennung und kein MP3 (die Optionen sind dort mit Begründung gesperrt bzw. ausgeblendet);
  das S23 Ultra ist ein 64-Bit-Gerät.
- **Samsung Galaxy S23 Ultra nicht geprüft (1.5.0):** Alle Prüfungen der Version 1.5.0 liefen auf dem
  Android-10-Emulator. Die Bedienung der Samsung Galerie (Mehrfachauswahl, „Teilen“, „Bearbeiten
  in …“), der Android-Fotoauswahl und des Berechtigungsdialogs wurde nicht von Hand durchgespielt;
  die Tests beantworten die gestarteten System-Intents mit festen Dateien. Was auf dem S23 zu prüfen
  bleibt: Erscheint die Samsung Galerie in der App-Auswahl von „Galerie“? Welchen MIME-Typ setzt
  sie beim Teilen gemischter Auswahl? Liefert sie Mediathek-URIs (dann mit Berechtigung ohne Kopie)?
  H.265- und 4K/60-Export mit dem Hardware-Encoder, HDR10+-Quellen (werden als SDR exportiert).
- **Originalquelle:** 23,976 und 29,97 fps werden nicht exportiert: In einem Testlauf lagen die
  Bildzeitstempel bei 23,976 fps um ~3 µs je Bild neben dem Soll (Ursache nicht geklärt, Gefahr
  einer Ton/Bild-Drift bei langen Videos) – die Originalquelle wählt 24 bzw. 30 fps und zeigt das an.
  HDR und 10 Bit werden nicht exportiert. Das Hauptvideo wird nach Anteil an der Timeline gewählt,
  nicht nach Spur oder Auswahl. Audio-Codecs außer AAC und mehr als zwei Kanäle sind nicht möglich.
- **Speichern:** Ein echter Prozessabbruch (Absturz) lässt sich im Instrumentationstest nicht
  auslösen; geprüft werden das Lesen von der Festplatte mit einer neuen Repository-Instanz, der
  Neustart der Oberfläche und der Absturz-Vermerk. Änderungen im offenen Vorschau-Editor werden bis
  „Übernehmen“ nicht gespeichert. Zoom und Bildlauf der Einzelspur-Ansicht werden nicht gespeichert.
  Neu zuordnen geht nur über die Dateiauswahl (nicht über die Galerie).
- **Import im Editor:** Medien werden an das Ende der Timeline gehängt, nicht an der Abspielposition
  eingefügt. Ohne Leseberechtigung werden Galerie-Dateien in den App-Speicher kopiert (Speicherbedarf).
- **Vorschau-Editor:** Nur auf dem Emulator getestet (Software-Grafik), nicht auf einem echten
  Gerät – Tempo und Bildqualität der Entwurfsvorschau auf echter Hardware sind nicht gemessen. Der
  Entwurfsfaktor ist fest (halbe Kantenlänge), nicht an die Geräteleistung angepasst. Der Vergleich
  rechnet zwei Bilder und kostet daher etwa doppelte GPU-Zeit. „Original“ heißt ohne Farbkorrektur
  und Effekte des Clips (die Transformation bleibt); ein Vergleich mit dem Stand vor dem
  Bearbeitungsvorgang gibt es nicht. Nicht übernommene Änderungen gehen verloren, wenn Android die
  App im Hintergrund beendet. Transform und Übergänge werden weiter im normalen Bedienfeld
  bearbeitet; Keyframes von Effektintensitäten sind im Vorschau-Editor nicht bearbeitbar (sie
  wirken aber in der Vorschau).
- **Import und Teilen:** Die Bedienung der fremden Android-Oberflächen (Dateiauswahl, Galerie-„Teilen“,
  Berechtigungsdialog) ist nicht automatisiert getestet; die Tests rufen die App mit denselben
  Intents und URIs auf, wie es die Galerie tut. Kopierte Dateien (bei nur vorübergehender Freigabe)
  belegen Speicher in der App und werden noch nicht aufgeräumt, wenn ihr Projekt gelöscht wird. Die
  Auswahl ist auf das Storage Access Framework gestützt (nicht den neueren Photo Picker), damit auch
  Audio gewählt werden kann. Beim Teilen in ein vorhandenes Projekt stehen die 5 zuletzt bearbeiteten
  zur Wahl.
- **Vorschaubilder:** Das automatische Bild ist ein einzelnes Videobild ohne Farbkorrektur und
  Effekte (das gewählte Bild aus dem Editor enthält sie). Ohne GPU-Vorschau kann kein Bild aus dem
  Editor gewählt werden. Ein neues Projekt hat immer 16:9 / 1080p / 30 fps, solange es nicht aus
  importierten Medien entsteht.
- **SFX-Bibliothek:** Der Import über den System-Dateimanager selbst ist nicht automatisiert getestet
  (fremde System-Oberfläche); die Tests nutzen dieselbe Import-Logik mit Dateien aus dem App-Cache.
  Gelöschte Soundeffekte belegen Speicher bis zum nächsten App-Start (bzw. solange ein Projekt sie
  verwendet). Kein Export/Teilen der Bibliothek, keine Ordnerstruktur, keine Mehrfachauswahl zum
  Löschen; Duplikate werden nur an Name und Größe erkannt. Beim Ziehen scrollt die Timeline nicht
  automatisch mit – das Ziel muss sichtbar sein. Umbenennen in der Bibliothek ändert die Namen bereits
  eingefügter Clips nicht. Projekte verweisen auf die Kopie im App-Speicher; wird die App
  deinstalliert, sind auch diese Dateien weg.
- **Querformat-Schnittmodus:** Bei 9:16-Projekten teilt sich die Schnittfläche ein geöffnetes
  Bedienfeld (Audio, Farbe, Effekte, Keyframes; bis 280 dp) mit der Timeline – auf dem Pixel 6 bleiben
  dann 260 dp für die Spuren; zum präzisen Schneiden das Bedienfeld über die Kategorie schließen. Auf
  kleinen Handys (640 × 360 dp) nimmt die Werkzeugleiste unter der Timeline knapp 90 dp ein; sichtbar
  sind dann vier Spuren, die übrigen per Scrollen. Fast quadratische Bildschirme (z. B. aufgeklappte
  Foldables) zeigen auch 9:16-Projekte gestapelt (Vorschau oben rechts). Ein laufender Finger-Zug
  wird beim Drehen vom System abgebrochen und nicht übernommen. Geteilte Bildschirme (Multi-Window)
  folgen der Fläche, die Leisten bleiben dort sichtbar.
- **Nur auf dem Emulator geprüft.** Alle Messungen stammen aus dem Android-10-Emulator mit
  Software-Grafik (SwiftShader) und Software-Encodern. Echte Geräte (Hardware-Dekoder/-Encoder,
  GPU-Treiber verschiedener Hersteller, Android 8/9 und 11–15) sind nicht getestet.
- **Nicht vorhanden** (Platzhalter siehe oben): Clip ersetzen,
  Proxy-Medien, Aufnahme/Voiceover, Bildstabilisierung, Projekt duplizieren.
- **Oberfläche bei langen Projekten:** Während der Wiedergabe wird der Editor in jedem Bild neu
  zusammengesetzt (Positionsanzeige). Mit 900 Clips bleibt das auf dem Emulator flüssig genug
  (3 s Wiedergabe = 2,83 s Fortschritt), ist aber nicht auf schwachen Geräten gemessen.
- **Einmal beobachteter Absturz:** In einem von vier CI-Läufen des Qualitätschecks brach die App
  während `TimelineUiTest` mit „Recording currently in progress“ (Android-Zeichensystem) ab. Die
  auslösende Ursache wurde nicht protokolliert; in den folgenden Läufen mit vollständigem
  Fehlerprotokoll trat er nicht wieder auf. Er ist daher nicht behoben, sondern nur dokumentiert.
- **Springen in der Vorschau** dauert auf dem Emulator im Median ca. 0,2 s, im ungünstigsten Fall
  knapp 1 s (neuer Dekoder bis zum nächsten Keyframe der Quelle).
- **Vorschau-Leistung:** gemessen nur auf dem Emulator (Software-Grafik SwiftShader): mit
  Farbkorrektur flüssig, mit mehreren Unschärfe-Effekten in Full HD langsam. Auf echten Geräten
  noch nicht gemessen. Es gibt noch keine reduzierte Vorschauqualität für schwache Geräte.
- Die Video-Wiedergabe in der Timeline zeigt bei langsamer Bildberechnung weniger Bilder pro
  Sekunde (die Audio-Uhr läuft weiter, Bilder werden übersprungen). Bildrate des Projekts und der
  Quelle werden noch nicht ineinander umgerechnet (nächstliegendes Quellbild).
- Keyframes: animierbar sind Position, Skalierung, Rotation, Transparenz, Effektintensität und
  Lautstärke – noch nicht die Farbkorrektur, einzelne Effektparameter (z. B. Winkel), Panorama oder
  Audioeffekte. Verläufe nur als die vier festen Kurven (keine Bézier-Griffe, kein „Halten“).
  Position wird im Editor per Regler eingestellt, noch nicht durch Ziehen im Vorschaubild. Keine
  Masken, kein Tracking.
- Übergänge: nur für Bild; der Ton wird an Schnitten nicht automatisch übergeblendet (dafür gibt es
  die Audio-Fades). Keine eigenen Übergänge/Vorlagen, keine Beschleunigungskurven. Ohne genug
  Quellmaterial hinter dem Schnitt wird das erste/letzte Bild gehalten (keine Warnung).
- **Export:** nur auf dem Emulator getestet – dort gibt es nur Software-Encoder (H.264 bis
  1920 × 1088, kein H.265, kein 4K). Hardware-Encoder, H.265 und 4K sind eingebaut und werden
  gewählt, wenn das Gerät sie meldet, sind aber auf echter Hardware noch nicht gemessen. Container
  nur MP4; kein HDR/10 Bit, keine konstante Bitrate wählbar, keine Untertitel- oder Kapitelspur.
  Die ersten ~40 ms des Tons (Länge des gemessenen AAC-Vorlaufs) gehen für die genaue Synchronität
  verloren. Exporte laufen nacheinander, keine Warteschlange. Farbräder ohne Offset-Rad, Kurven ohne Farbton-/Sättigungskurven,
  kein Histogramm/Waveform-Monitor. Farbverarbeitung im sRGB-Bereich (8 Bit je Zwischenschritt), noch
  nicht in einem großen Arbeitsfarbraum oder HDR.
- Bilder mit Transparenz (PNG) werden vormultipliziert behandelt; die Farbkorrektur rechnet bei
  halbtransparenten Pixeln nicht exakt.
- Audio: Die Latenz hängt vom Gerät ab. Auf dem Emulator liegt sie bei etwa 100–130 ms, weil er keinen
  Low-Latency-Ausgang bietet; auf echten Geräten mit Low-Latency-Pfad sind 20–40 ms zu erwarten
  (auf einem echten Gerät noch nicht gemessen). Kein Audiofokus während der Timeline-Wiedergabe.
- Neue Medien sind stumm, bis ihr Ton aufbereitet ist (meist unter einer Sekunde; der Status zeigt
  es an). Der Audio-Cache ist auf 1 GiB begrenzt; wird er überschritten, muss älteres Material beim
  nächsten Öffnen erneut aufbereitet werden.
- Panorama und Effekte gibt es je Spur und im Master, nicht je Clip. Keine Automation von
  Audioeffekten, kein Sidechain, kein Spektrum-Analyzer.
- Effekte wurden mit Messsignalen und auf dem Emulator geprüft, noch nicht auf einem echten Gerät
  angehört. Noise Reduction lernt den Rauschboden laufend (≈ 1 s); ein „Rauschprofil lernen“ per
  Knopf gibt es noch nicht. Ein neu eingefügter Effekt mit großem Puffer (Delay) wird im Audio-Thread
  angelegt – auf sehr langsamen Geräten kann das einmal kurz knacken.
- Zwei Limiter: der Master-Limiter (Effektkette, −1 dBFS, einstellbar) und der Ausgangsschutz
  (−0,3 dBFS, Schalter „L“ im Master-Kanalzug).
- Hinzufügen aus dem Medienpool hängt hinten an V1 an (noch kein Drag & Drop an eine Position).
- Ripple wirkt beim Löschen; Ripple-Trimmen, Rollen, Slip und Slide fehlen noch. Einfügen
  überschreibt nie, sondern weicht auf freie Spuren aus.
- Der Viewer folgt Trims und Zügen erst nach dem Loslassen.
- Einzelspur-Ansicht: Partner-Clips auf anderen Spuren (z. B. der verknüpfte Ton) werden mit
  bearbeitet, aber nicht angezeigt; „Verknüpft“ ausschalten, um nur die sichtbare Spur zu ändern.
  Im Querformat-Schnittmodus liegt der Viewer rechts neben der Spur.
- Im Hochformat ist die Timeline-Fläche knapp: Bei 8 Spuren sind die unteren Audiospuren erst nach
  vertikalem Scrollen sichtbar (im Querformat-Schnittmodus deutlich mehr Platz).
- Persistente URI-Berechtigungen sind von Android begrenzt (128 bzw. 512 je App). Beim Entfernen
  eines Mediums wird die Berechtigung noch nicht zurückgegeben.
- Texte stehen noch direkt im Code, nicht in `strings.xml`.

## 7. Nächste Schritte (Vorschlag)

0. **KI-Freistellung auf dem S23 Ultra messen** (Zeit je Bild, Wärme, Speicher); prüfen, ob ein
   stärkeres Modell mit Videogedächtnis (SAM 2 / EfficientTAM) auf dem Gerät tragbar ist, ob die NPU
   (QNN) ohne sichtbaren Qualitätsverlust nutzbar ist, ein Gesichts-/Kopfmodell und echtes Matting
   für Haare/Halbtransparenz; Erkennungsmodell mit freizügigerer Lizenz für eine Store-Veröffentlichung.
1. **Auf echten Geräten prüfen** (verschiedene Hersteller und Android-Versionen), dabei den einmal
   beobachteten Zeichen-Absturz beobachten; Spracherkennung auf dem S23 messen (base vs. small); Wiedergabe mit mehreren animierten Masken auf dem S23 messen.
2. **Export auf echten Geräten messen** (Hardware-Encoder, H.265, 4K, Tempo), Entwurfsqualität
   der Vorschau automatisch an die Geräteleistung anpassen, Export-Vorlagen (YouTube, Instagram …), Warteschlange,
   10-Bit/HDR, Einzelbild-Export, VP9/AV1/H.265 auf echten Encodern prüfen.
3. **Bild:** Position durch Ziehen im Vorschaubild, Keyframes für Farbe und weitere
   Effektparameter, Bézier-Verläufe, Masken-Tracking und Bézier-Anfasser, Histogramm/Waveform-Monitor, Farbton-/Sättigungskurven,
   16-Bit-Zwischenflächen.
4. **Erweiterter Schnitt:** Ripple-/Roll-Trim, Slip und Slide, Einfügen/Überschreiben-Modus,
   Drag & Drop aus dem Medienpool an eine Position, Marker, Spuren umbenennen und umsortieren.
5. **Audio:** Effekt-Automation, Spektrum-Analyzer im EQ, Sidechain/Ducking (Musik unter Sprache),
   Rauschprofil lernen, Lautheitsmessung (LUFS), Aufnahme (Voiceover).
6. **Medienpool:** Ordner/Bins, Sortierung, Suche, Proxy-Erzeugung für 4K, URI-Berechtigungen
   beim Entfernen freigeben.
7. **Text:** Textebenen zwischen Videospuren, Text-Vorlagen, Wort-für-Wort-Hervorhebung bei Untertiteln, Übersetzung.
8. Texte in `strings.xml`, Barrierefreiheit prüfen.

## 8. Verzeichnisübersicht

```
.github/workflows/android.yml       CI: Tests, APKs, Screenshots, Emulator-Gerätetests, Release
app/src/androidTest/                Gerätetests + Testmedien (MP4, MOV, WAV, MP3, AAC, JPG, PNG)
core/model/                         Projekt, Timeline, TimelineOps, ClipEdits (Schnitt), AudioMix (Audio-Mathematik, AudioEdits),
                                    AudioEffects (Effekte, EQ, Presets, AudioEffectEdits),
                                    VideoLook (Farbe, Effekte, Transform, LookEdits), CubeLut (.cube, Werks-LUTs),
                                    Transitions (Übergänge, TransitionLayout, TransitionEdits),
                                    Keyframes (Animation, Verläufe, KeyframeEdits, ProjectMigrations),
                                    Export (ExportSettings, ExportPlan), EditorLayout (Aufteilung im Querformat),
                                    SoundEffects (SoundEffect, SfxLibraryOps, SfxPlacement, SfxUsage),
                                    ProjectStart (ProjectNames, ProjectPoster, ImportedProjectSettings), MediaAsset, ProjectView,
                                    OriginalSource (SourceDetails, Hauptvideo, Übernahme), LookStudio (+ Tests)
core/data/                          ProjectRepository, FileProjectRepository, PresetRepository, LutRepository,
                                    ProjectStartServices (ProjectThumbnails, ProjectMediaImporter, IncomingMedia, EditorSessions),
                                    SfxRepository (SFX-Bibliothek, Import, Aufräumen) (+ Tests)
core/designsystem/                  Theme, Komponenten, AsyncFileImage/ImageMemoryCache, MediaPickers (Galerie, Fotoauswahl, Dateien)
engine/api/                         Schnittstellen: MediaServices, AudioEngine, MediaProbe …; audio/: MixPlan, AudioMixer, StereoResampler;
                                    audio/fx/: Filters (Biquad, EqDesign, FFT), Processors (10 Effekte, EffectChain);
                                    video/: ColorPipeline (Farbstufen, Shader, CPU-Referenz), VideoPreview (+ Tests)
engine/android/                     AndroidMediaProbe, AndroidThumbnailProvider, AndroidWaveformProvider, Media3PreviewPlayer,
                                    MixerAudioEngine, AudioConformer, TimelinePlaybackEngine, PreviewEditorEngine,
                                    video/: GlCore (EGL, Programme, Flächen), GlShaders, VideoCompositor, FrameSources,
                                    TimelineRenderer (Bild für Vorschau und Export), GlVideoPreview;
                                    export/: AndroidExportEngine (Encoder-Auswahl, Rendern, Muxer, Mediathek)
feature/media/                      MediaPoolScreen, MediaPlayerScreen (+ ViewModels)
feature/sfx/                        SfxLibraryScreen (+ ViewModel), SfxComponents (Zeile, Wellenform, Dialoge), SfxPreview (Anhören)
feature/editor/                     EditorScreen, TimelinePane (Lineal, Spurköpfe, Spurfläche, Gesten, Trim-Griffe),
                                    FocusTrackPane (Einzelspur-Ansicht), AudioPanel (Clip/Mixer), EffectsUi (Kette, EQ-Editor,
                                    Effekt-Editor, Presets), VideoLookUi (Farbe, Farbräder, Kurven,
                                    LUT, Videoeffekte, Transform), LookStudio + LookStudioState (Vorschau-Editor), EditorSaveUi (Speichern, fehlende Medien), TransitionsUi (Übergangsbibliothek),
                                    KeyframesUi (Keyframe-Editor), ExportUi (Export-Dialog), LandscapeEditMode (Querformat-Schnittmodus), SfxEditorPanel (SFX-Reiter, Ziehen in die Timeline),
                                    TimelineEditBar, timeline/TimelineState
feature/projects/ … feature/settings/ Übrige Bildschirme
tools/screenshots/                  Paparazzi-Screenshot-Tests
keystore/preview.jks                Öffentlicher Vorschau-Signaturschlüssel
```
