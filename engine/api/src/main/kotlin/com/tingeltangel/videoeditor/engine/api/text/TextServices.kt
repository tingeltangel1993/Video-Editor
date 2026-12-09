package com.tingeltangel.videoeditor.engine.api.text

import com.tingeltangel.videoeditor.core.model.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Schriften für Texte und Untertitel: die mitgelieferten ([com.tingeltangel.videoeditor.core.model.Fonts.BUILTIN])
 * und eigene, importierte TTF/OTF-Dateien. [FontInfo.assetPath] bzw. [FontInfo.filePath] zeigen
 * auf die normale Schnittart – die Oberfläche zeigt damit eine Live-Vorschau.
 */
interface FontCatalog {
    val fonts: StateFlow<List<FontInfo>>

    /** Importiert eine Schriftdatei (TTF/OTF, wird geprüft und in die App kopiert). */
    suspend fun importFont(uri: String): FontImportResult

    /** Entfernt eine importierte Schrift; Texte mit ihr fallen auf Roboto zurück. */
    suspend fun deleteFont(id: String): Boolean
}

data class FontInfo(
    val id: String,
    val label: String,
    val note: String = "",
    val isUser: Boolean = false,
    /** Pfad in den App-Assets (mitgelieferte Schrift). */
    val assetPath: String? = null,
    /** Absoluter Dateipfad (importierte Schrift). */
    val filePath: String? = null,
    val hasBold: Boolean = true,
    val hasItalic: Boolean = true,
)

sealed interface FontImportResult {
    data class Success(val font: FontInfo) : FontImportResult
    data class Failure(val reason: String) : FontImportResult
}

/** Ohne Gerät (Tests, Vorschau): nur die Namen der mitgelieferten Schriften. */
class StaticFontCatalog(list: List<FontInfo> = com.tingeltangel.videoeditor.core.model.Fonts.BUILTIN.map { FontInfo(it.id, it.label, it.note, hasBold = it.hasBold) }) : FontCatalog {
    private val state = MutableStateFlow(list)
    override val fonts: StateFlow<List<FontInfo>> = state.asStateFlow()
    override suspend fun importFont(uri: String): FontImportResult = FontImportResult.Failure("Schriftimport ist hier nicht verfügbar")
    override suspend fun deleteFont(id: String) = false
}

/** Textdateien für Untertitel: SRT speichern (Downloads) und lesen (Import). */
interface SubtitleFiles {
    /** Speichert [content] als „[name].srt“ im Ordner Download/VideoEditor; liefert Ort und Adresse. */
    suspend fun saveSrt(name: String, content: String): SavedTextFile

    /** Liest eine Textdatei (UTF-8, sonst Latin-1). */
    suspend fun readText(uri: String): String
}

data class SavedTextFile(val uri: String, val displayName: String, val location: String)

// region Spracherkennung

/**
 * Spracherkennung auf dem Gerät (Whisper). Es werden keine Tondaten übertragen; aus dem Netz
 * geladen wird nur – nach Zustimmung – ein Sprachmodell. Läuft im Hintergrund mit Fortschritt
 * und Abbruch; höchstens eine Erkennung gleichzeitig.
 */
interface SpeechRecognizer {
    /** false, wenn die native Bibliothek auf diesem Gerät fehlt (dann ist nichts nutzbar). */
    val isAvailable: Boolean

    /** Bekannte Modelle mit Zustand (installiert, Größe). */
    val models: StateFlow<List<SpeechModel>>

    /** Laufender Modell-Download (null = keiner). */
    val download: StateFlow<ModelDownload?>

    val state: StateFlow<TranscriptionState>

    /** Lädt ein Modell herunter (nur nach Zustimmung des Nutzers aufrufen). */
    suspend fun downloadModel(id: String): ModelResult

    fun cancelDownload()

    /** Übernimmt eine Modelldatei (ggml-*.bin) vom Gerät – ganz ohne Internet. */
    suspend fun importModel(uri: String): ModelResult

    suspend fun deleteModel(id: String)

    /** Startet die Erkennung; [language] null = automatisch erkennen. */
    fun start(project: Project, request: TranscriptionRequest): Boolean

    fun cancel()

    /** Ergebnis wurde übernommen/angezeigt: zurück zu [TranscriptionState.Idle]. */
    fun acknowledge()
}

data class SpeechModel(
    val id: String,
    val label: String,
    val description: String,
    val sizeBytes: Long,
    val installed: Boolean,
    /** Aus einer importierten Datei (nicht herunterladbar). */
    val imported: Boolean = false,
)

data class ModelDownload(val modelId: String, val bytes: Long, val total: Long) {
    val fraction: Float get() = if (total <= 0) 0f else (bytes.toFloat() / total).coerceIn(0f, 1f)
}

sealed interface ModelResult {
    data class Success(val model: SpeechModel) : ModelResult
    data class Failure(val reason: String) : ModelResult
    data object Cancelled : ModelResult
}

/** Was erkannt wird: Mix aller hörbaren Spuren oder eine Spur, optional nur ein Bereich. */
data class TranscriptionRequest(
    val modelId: String,
    /** null = Mix aller hörbaren Audiospuren. */
    val trackId: String? = null,
    /** Timeline-Bereich (null = ganze Timeline). */
    val rangeUs: LongRange? = null,
    /** ISO-639-1 (z. B. „de“) oder null = automatisch. */
    val language: String? = null,
    /** Höchstens so viele Zeichen je Untertitel (Whisper teilt an Wortgrenzen). */
    val maxChars: Int = 42,
)

data class TranscriptSegment(val startUs: Long, val endUs: Long, val text: String)

data class TranscriptResult(
    val language: String,
    val segments: List<TranscriptSegment>,
    val audioUs: Long,
    val elapsedMs: Long,
    val modelId: String,
    val range: LongRange,
)

enum class TranscriptionPhase(val label: String) {
    PREPARING_AUDIO("Ton vorbereiten"),
    LOADING_MODEL("Modell laden"),
    RECOGNIZING("Sprache erkennen"),
}

sealed interface TranscriptionState {
    data object Idle : TranscriptionState

    data class Running(
        val phase: TranscriptionPhase,
        /** 0…1 über die ganze Erkennung. */
        val progress: Float,
        val language: String? = null,
        val segments: Int = 0,
        val elapsedMs: Long = 0,
    ) : TranscriptionState

    data class Done(val result: TranscriptResult) : TranscriptionState
    data class Failed(val reason: String) : TranscriptionState
    data object Cancelled : TranscriptionState
}

/** Sprachen, die Whisper erkennt (Auswahl in der Oberfläche); erweiterbar. */
object SpeechLanguages {
    val COMMON = listOf(
        "de" to "Deutsch",
        "en" to "Englisch",
        "fr" to "Französisch",
        "es" to "Spanisch",
        "it" to "Italienisch",
        "nl" to "Niederländisch",
        "pl" to "Polnisch",
        "tr" to "Türkisch",
        "pt" to "Portugiesisch",
        "ru" to "Russisch",
    )

    fun label(code: String?): String = when (code) {
        null -> "Automatisch"
        else -> COMMON.firstOrNull { it.first == code }?.second ?: code.uppercase()
    }
}

/** Platzhalter ohne Gerät: meldet, dass die Erkennung nicht verfügbar ist. */
object NoSpeechRecognizer : SpeechRecognizer {
    override val isAvailable = false
    override val models: StateFlow<List<SpeechModel>> = MutableStateFlow(emptyList())
    override val download: StateFlow<ModelDownload?> = MutableStateFlow(null)
    override val state: StateFlow<TranscriptionState> = MutableStateFlow(TranscriptionState.Idle)
    override suspend fun downloadModel(id: String): ModelResult = ModelResult.Failure("Nicht verfügbar")
    override fun cancelDownload() = Unit
    override suspend fun importModel(uri: String): ModelResult = ModelResult.Failure("Nicht verfügbar")
    override suspend fun deleteModel(id: String) = Unit
    override fun start(project: Project, request: TranscriptionRequest) = false
    override fun cancel() = Unit
    override fun acknowledge() = Unit
}

// endregion
