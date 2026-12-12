package com.tingeltangel.videoeditor.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingeltangel.videoeditor.core.data.InMemoryPresetRepository
import com.tingeltangel.videoeditor.core.data.LutInfo
import com.tingeltangel.videoeditor.core.data.LutRepository
import com.tingeltangel.videoeditor.core.model.ClipLook
import com.tingeltangel.videoeditor.core.model.ClipMask
import com.tingeltangel.videoeditor.core.model.MaskDraft
import com.tingeltangel.videoeditor.core.model.MaskDrafts
import com.tingeltangel.videoeditor.core.model.MaskEdits
import com.tingeltangel.videoeditor.core.model.SpeedEdits
import com.tingeltangel.videoeditor.core.model.MaskShape
import com.tingeltangel.videoeditor.core.model.AnimProperty
import com.tingeltangel.videoeditor.core.model.withValue
import com.tingeltangel.videoeditor.core.model.AnimTarget
import com.tingeltangel.videoeditor.core.model.Easing
import com.tingeltangel.videoeditor.core.model.KeyframeClipboard
import com.tingeltangel.videoeditor.core.model.KeyframeEdits
import com.tingeltangel.videoeditor.core.model.KeyframeRef
import com.tingeltangel.videoeditor.core.model.isAnimated
import com.tingeltangel.videoeditor.core.model.keys
import com.tingeltangel.videoeditor.core.model.sourceAt
import com.tingeltangel.videoeditor.core.model.timelineAt
import com.tingeltangel.videoeditor.core.model.valueAt
import com.tingeltangel.videoeditor.core.model.ColorParam
import com.tingeltangel.videoeditor.core.model.CurveChannel
import com.tingeltangel.videoeditor.core.model.CurvePoint
import com.tingeltangel.videoeditor.core.model.LookEdits
import com.tingeltangel.videoeditor.core.model.LookSection
import com.tingeltangel.videoeditor.core.model.LookStudioOps
import com.tingeltangel.videoeditor.core.model.LutSelection
import com.tingeltangel.videoeditor.core.model.TransformParam
import com.tingeltangel.videoeditor.core.model.TransitionEdge
import com.tingeltangel.videoeditor.core.model.TransitionEdits
import com.tingeltangel.videoeditor.core.model.TransitionKind
import com.tingeltangel.videoeditor.core.model.TransitionLayout
import com.tingeltangel.videoeditor.core.model.TransitionRef
import com.tingeltangel.videoeditor.core.model.TransitionType
import com.tingeltangel.videoeditor.core.model.VideoEffectType
import com.tingeltangel.videoeditor.core.model.Wheel
import com.tingeltangel.videoeditor.core.model.WheelValue
import com.tingeltangel.videoeditor.engine.api.RenderTarget
import com.tingeltangel.videoeditor.engine.api.video.VideoPreviewStats
import com.tingeltangel.videoeditor.engine.api.video.CutoutCandidate
import com.tingeltangel.videoeditor.engine.api.video.CutoutState
import com.tingeltangel.videoeditor.core.model.CutoutAnalysis
import com.tingeltangel.videoeditor.core.model.CutoutEdits
import com.tingeltangel.videoeditor.core.model.CutoutSettings
import com.tingeltangel.videoeditor.core.model.CutoutStroke
import com.tingeltangel.videoeditor.core.model.CutoutTarget
import com.tingeltangel.videoeditor.core.data.PresetRepository
import com.tingeltangel.videoeditor.core.data.SfxRepository
import com.tingeltangel.videoeditor.core.data.ProjectThumbnails
import com.tingeltangel.videoeditor.core.data.ProjectMediaImporter
import com.tingeltangel.videoeditor.core.model.OriginalSource
import com.tingeltangel.videoeditor.core.model.OriginalSourceResult
import com.tingeltangel.videoeditor.core.model.ProjectView
import com.tingeltangel.videoeditor.core.model.SourceDetails
import com.tingeltangel.videoeditor.core.model.SfxLibrary
import com.tingeltangel.videoeditor.core.model.SfxPlacement
import com.tingeltangel.videoeditor.feature.sfx.SfxPreview
import com.tingeltangel.videoeditor.feature.sfx.SfxPreviewState
import com.tingeltangel.videoeditor.feature.sfx.SfxWaveforms
import com.tingeltangel.videoeditor.core.data.ProjectRepository
import com.tingeltangel.videoeditor.core.model.AudioEdits
import com.tingeltangel.videoeditor.core.model.AudioEffect
import com.tingeltangel.videoeditor.core.model.AudioEffectEdits
import com.tingeltangel.videoeditor.core.model.EffectPreset
import com.tingeltangel.videoeditor.core.model.EffectTargets
import com.tingeltangel.videoeditor.core.model.EffectType
import com.tingeltangel.videoeditor.core.model.EqBand
import com.tingeltangel.videoeditor.core.model.Clip
import com.tingeltangel.videoeditor.core.model.MotionAnalysis
import com.tingeltangel.videoeditor.core.model.MotionEdits
import com.tingeltangel.videoeditor.core.model.MotionTrack
import com.tingeltangel.videoeditor.core.model.Stabilization
import com.tingeltangel.videoeditor.core.model.TrackEdits
import com.tingeltangel.videoeditor.core.model.TrackFollow
import com.tingeltangel.videoeditor.core.model.TrackLink
import com.tingeltangel.videoeditor.core.model.TrackingMode
import com.tingeltangel.videoeditor.engine.api.video.MotionOutcome
import com.tingeltangel.videoeditor.engine.api.video.MotionState
import com.tingeltangel.videoeditor.engine.api.video.MotionTask
import com.tingeltangel.videoeditor.engine.api.video.TrackRequest
import com.tingeltangel.videoeditor.core.model.ClipEdits
import com.tingeltangel.videoeditor.core.model.MediaType
import com.tingeltangel.videoeditor.engine.api.AudioStatus
import com.tingeltangel.videoeditor.engine.api.audio.MixerMeters
import com.tingeltangel.videoeditor.core.model.ClipboardContent
import com.tingeltangel.videoeditor.core.model.MediaAsset
import com.tingeltangel.videoeditor.core.model.Timecode
import com.tingeltangel.videoeditor.core.model.TrimEdge
import com.tingeltangel.videoeditor.core.model.Project
import com.tingeltangel.videoeditor.core.model.Timeline
import com.tingeltangel.videoeditor.core.model.TimelineOps
import com.tingeltangel.videoeditor.core.model.Track
import com.tingeltangel.videoeditor.core.model.TrackType
import com.tingeltangel.videoeditor.engine.api.EditorEngine
import com.tingeltangel.videoeditor.engine.api.ExportCapabilities
import com.tingeltangel.videoeditor.engine.api.ExportState
import com.tingeltangel.videoeditor.core.model.ExportSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.tingeltangel.videoeditor.engine.api.Filmstrip
import com.tingeltangel.videoeditor.engine.api.MediaServices
import com.tingeltangel.videoeditor.engine.api.Waveform
import com.tingeltangel.videoeditor.engine.api.PlaybackState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import com.tingeltangel.videoeditor.core.model.ExportPlan
import com.tingeltangel.videoeditor.core.model.Srt
import com.tingeltangel.videoeditor.core.model.SubtitleEdits
import com.tingeltangel.videoeditor.core.model.SubtitleStyle
import com.tingeltangel.videoeditor.core.model.TextAnimation
import com.tingeltangel.videoeditor.core.model.TextEdits
import com.tingeltangel.videoeditor.core.model.TextRendering
import com.tingeltangel.videoeditor.core.model.TextStyle
import com.tingeltangel.videoeditor.core.model.lookAtTimeline
import com.tingeltangel.videoeditor.engine.api.text.FontCatalog
import com.tingeltangel.videoeditor.engine.api.text.FontImportResult
import com.tingeltangel.videoeditor.engine.api.text.FontInfo
import com.tingeltangel.videoeditor.engine.api.text.ModelDownload
import com.tingeltangel.videoeditor.engine.api.text.ModelResult
import com.tingeltangel.videoeditor.engine.api.text.NoSpeechRecognizer
import com.tingeltangel.videoeditor.engine.api.text.SpeechLanguages
import com.tingeltangel.videoeditor.engine.api.text.SpeechModel
import com.tingeltangel.videoeditor.engine.api.text.SpeechRecognizer
import com.tingeltangel.videoeditor.engine.api.text.SubtitleFiles
import com.tingeltangel.videoeditor.engine.api.text.TranscriptResult
import com.tingeltangel.videoeditor.engine.api.text.TranscriptionRequest
import com.tingeltangel.videoeditor.engine.api.text.TranscriptionState

data class EditorUiState(
    val isLoading: Boolean = true,
    val project: Project? = null,
    /** Ausgewählte Clips (bei verknüpfter Auswahl inklusive der Partner). */
    val selectedClipIds: Set<String> = emptySet(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val activeCategory: ToolCategory = ToolCategory.EDIT,
    val showSafeAreas: Boolean = false,
    /**
     * Querformat-Schnittmodus: Im Querformat Vollbild (System-Leisten aus, Schnittfläche links,
     * Vorschau rechts). Abschaltbar; beim nächsten Wechsel ins Hochformat wieder eingeschaltet.
     */
    val landscapeFullscreen: Boolean = true,
    /** Vollbild-Schnittmodus von Hand aus dem Hochformat gestartet: Querformat wird erzwungen. */
    val forceLandscape: Boolean = false,
    /** Vollbild-Wiedergabe des bearbeiteten Videos (nur Ansicht, kein Teil des Projekts). */
    val playerFullscreen: Boolean = false,
    val engineName: String = "",
    /** Tippen fügt Clips zur Auswahl hinzu bzw. entfernt sie, statt die Auswahl zu ersetzen. */
    val multiSelect: Boolean = false,
    /** Bild und Originalton werden gemeinsam ausgewählt und bearbeitet (wie „Linked Selection“ in Resolve). */
    val linkedSelection: Boolean = true,
    /** Magnetisches Einrasten an Clipkanten, Abspielkopf und Nullpunkt. */
    val snapping: Boolean = true,
    val hasClipboard: Boolean = false,
    /** Einzelspur-Ansicht: ID der vergrößerten Spur, null = Gesamtübersicht. */
    val focusedTrackId: String? = null,
    /** Audio-Bereich: Clip, Mixer, Effekte oder SFX-Bibliothek. */
    val audioTab: AudioTab = AudioTab.CLIP,
    /** Suche und Kategorie-Filter der SFX-Bibliothek im Editor. */
    val sfxQuery: String = "",
    val sfxCategory: String? = null,
    /** Spur-ID oder [EffectTargets.MASTER], deren Effektkette im Effekte-Reiter gezeigt wird. */
    val effectTarget: String? = null,
    /** Geöffneter Effekt (Editor statt Timeline), null = keiner. */
    val openEffectId: String? = null,
    /** Eigene, gespeicherte Presets (alle Effekttypen). */
    val userPresets: List<EffectPreset> = emptyList(),
    /** Reiter der Kategorie „Farbe“ bzw. „Effekte“. */
    val colorTab: ColorTab = ColorTab.ADJUST,
    val fxTab: FxTab = FxTab.EFFECTS,
    /** Eingebaute und importierte LUTs. */
    val lutLibrary: List<LutInfo> = emptyList(),
    val hasLookClipboard: Boolean = false,
    /** Ausgewählter Übergang (Bearbeitung in Effekte → Übergänge). */
    val selectedTransition: TransitionRef? = null,
    /** Ausgewählte Keyframes (Keyframe-Editor). */
    val selectedKeyframes: Set<KeyframeRef> = emptySet(),
    /** Aktive Eigenschaft im Keyframe-Editor (Werte-Regler, Kurvenansicht). */
    val activeLane: LaneKey? = null,
    val hasKeyframeClipboard: Boolean = false,
    /** Export-Dialog: geöffnet, Einstellungen, Encoder des Geräts, Prüfergebnis. */
    val exportOpen: Boolean = false,
    val exportSettings: ExportSettings = ExportSettings(),
    val exportCapabilities: ExportCapabilities = ExportCapabilities(),
    val exportProblem: String? = null,
    /** Vorschau-Editor für Farbe und Effekte (Großansicht), null = geschlossen. */
    val studio: LookStudioState? = null,
    /** Speicherstand: zuletzt gespeichert, läuft gerade, Fehler, ungespeicherte Änderungen. */
    val saveStatus: SaveStatus = SaveStatus(),
    /** Rückmeldung für „Speichern“ von Hand (Aufnahme-Animation über der Vorschau); null = keine. */
    val saveFeedback: SaveFeedback? = null,
    /** Stabilisierung: Vorher/Nachher in der Vorschau. */
    val stabCompare: StabCompare = StabCompare.AFTER,
    /** Gewähltes Tracking-Ergebnis im Bedienfeld „Tracking“. */
    val selectedTrackId: String? = null,
    /** Automatisches Ausschneiden: erkannte Objekte im Bild [cutoutCandidatesUs] des Clips [cutoutCandidatesClip]. */
    val cutoutCandidates: List<CutoutCandidate> = emptyList(),
    val cutoutCandidatesUs: Long = Long.MIN_VALUE,
    val cutoutCandidatesClip: String? = null,
    /** Werkzeug im Vorschaubild: Objekt wählen oder Pinsel (hinzufügen/entfernen). */
    val cutoutTool: CutoutTool = CutoutTool.SELECT,
    /** Pinselgröße (Radius relativ zur Bildhöhe) und Reichweite einer Korrektur (Bilder davor/danach). */
    val cutoutBrushRadius: Float = 0.025f,
    val cutoutSpread: Int = 10,
    /** Vergrößerte Vorschau beim Freistellen. */
    val previewZoom: PreviewZoom = PreviewZoom(),
    /** Mediendateien des Projekts, die nicht mehr lesbar sind (gelöscht, verschoben, Zugriff entzogen). */
    val missingMedia: List<MediaAsset> = emptyList(),
    val missingMediaDialog: Boolean = false,
    /** Beim Öffnen gespeicherte Ansicht (Zoom/Bildlauf der Timeline wiederherstellen). */
    val initialView: ProjectView? = null,
    /** Export: von der Originalquelle übernommene Werte (Anzeige), null = nicht benutzt. */
    val exportOriginal: OriginalSourceResult? = null,
    val exportOriginalBusy: Boolean = false,
    /** Import ins geöffnete Projekt: „2 von 5“ usw., null = kein Import. */
    val importStatus: String? = null,
    /** Text-Bereich: Reiter (Text, Stil, Animation, Position). */
    val textTab: TextTab = TextTab.TEXT,
    /** Erhöht sich, wenn das Textfeld den Fokus bekommen soll (neuer Text). */
    val textFocusRequest: Int = 0,
    val fonts: List<FontInfo> = emptyList(),
    /** Bearbeitungsfenster eines Untertitels (Text und Zeiten), null = geschlossen. */
    val subtitleDialogClipId: String? = null,
    /** Dialog „Alle Untertitel formatieren“. */
    val globalStyleOpen: Boolean = false,
    /** Dialog „Automatische Untertitel“. */
    val autoSubtitlesOpen: Boolean = false,
    val speechAvailable: Boolean = false,
    val speechProblem: String? = null,
    val speechModels: List<SpeechModel> = emptyList(),
    val modelDownload: ModelDownload? = null,
    val transcription: TranscriptionState = TranscriptionState.Idle,
    /** Masken: gewählte Maske des Clips, Werkzeug in der Vorschau, Pinselradius (Bildhöhen), Reiter, Punkt. */
    val selectedMaskId: String? = null,
    val maskTool: MaskTool = MaskTool.MOVE,
    val brushRadius: Float = 0.04f,
    val maskTab: MaskTab = MaskTab.SHAPE,
    val selectedMaskPoint: Int? = null,
    /** Offene Maskenbearbeitung: Entwurf, Vorschau an/aus, Rückfrage beim Verlassen (null = keine). */
    val maskEdit: MaskEditState? = null,
) {
    /**
     * Clip, dessen Masken bearbeitet werden: der erste ausgewählte Video-/Bildclip – während der
     * Maskenbearbeitung mit den Masken des Entwurfs (das Projekt behält die bestätigten).
     */
    val maskClip: Clip?
        get() {
            val clip = selectedVisualClips.firstOrNull() ?: return null
            val edit = maskEdit ?: return clip
            return if (edit.clipId == clip.id) MaskDrafts.applyTo(clip, edit.draft) else clip
        }

    /** Gewählte Maske (ohne Wahl die zuletzt angelegte). */
    val selectedMask: ClipMask?
        get() {
            val masks = maskClip?.look?.masks ?: return null
            return masks.firstOrNull { it.id == selectedMaskId } ?: masks.lastOrNull()
        }

    /** Ausgewählter Text- oder Untertitelclip (der erste). */
    val selectedTextClip: Clip?
        get() {
            val timeline = project?.timeline ?: return null
            return selectedClipIds.mapNotNull { timeline.findClip(it) }.filter { it.type == MediaType.TEXT }.minByOrNull { it.startUs }
        }

    /** true, wenn [selectedTextClip] auf der Untertitelspur liegt. */
    val selectedIsSubtitle: Boolean
        get() = selectedTextClip?.let { project?.timeline?.trackOf(it.id)?.type == TrackType.SUBTITLE } == true

    /** Ziel des Keyframe-Editors: der erste Bildclip und der erste Tonclip der Auswahl. */
    val keyframeClips: List<Clip>
        get() {
            val timeline = project?.timeline ?: return emptyList()
            val ids = if (linkedSelection) ClipEdits.expandLinks(timeline, selectedClipIds) else selectedClipIds
            val clips = ids.mapNotNull { timeline.findClip(it) }.sortedBy { it.startUs }
            return listOfNotNull(clips.firstOrNull(LookEdits::isTransformable), clips.firstOrNull { it.type == MediaType.AUDIO })
        }

    /** Ausgewählte Video-/Bildclips (Ziel der Farb- und Effektbearbeitung). */
    val selectedVisualClips: List<Clip>
        get() {
            val timeline = project?.timeline ?: return emptyList()
            val ids = if (linkedSelection) ClipEdits.expandLinks(timeline, selectedClipIds) else selectedClipIds
            return ids.mapNotNull { timeline.findClip(it) }.filter(LookEdits::isVisual).sortedBy { it.startUs }
        }

    val notFound: Boolean get() = !isLoading && project == null
    val hasSelection: Boolean get() = selectedClipIds.isNotEmpty()

    /** Ziel der Effektkette: gewählte Spur, sonst erste Audiospur. */
    val resolvedEffectTarget: String?
        get() {
            val timeline = project?.timeline ?: return null
            val target = effectTarget
            if (target == EffectTargets.MASTER) return target
            if (target != null && timeline.track(target)?.type == TrackType.AUDIO) return target
            return timeline.tracks.firstOrNull { it.type == TrackType.AUDIO }?.id ?: EffectTargets.MASTER
        }

    /** Geöffneter Effekt samt Ziel, falls noch vorhanden. */
    val openEffect: AudioEffect?
        get() {
            val timeline = project?.timeline ?: return null
            val id = openEffectId ?: return null
            val target = resolvedEffectTarget ?: return null
            return AudioEffectEdits.chain(timeline, target)?.firstOrNull { it.id == id }
        }

    /** true, wenn mindestens ein ausgewählter Clip mit einem anderen verknüpft ist. */
    val selectionHasLink: Boolean
        get() = project?.timeline?.let { timeline -> selectedClipIds.any { timeline.findClip(it)?.linkId != null } } == true

    /**
     * Was ausgewählt ist – bestimmt die Werkzeugleiste: Video/Bild (auch mit verknüpftem Ton) →
     * Clipwerkzeuge, nur Ton → Audiowerkzeuge, nur Text/Untertitel → Textwerkzeuge, nichts → allgemein.
     */
    val selectionKind: SelectionKind
        get() {
            val timeline = project?.timeline ?: return SelectionKind.NONE
            val types = selectedClipIds.mapNotNull { timeline.findClip(it)?.type }
            return when {
                types.any { it == MediaType.VIDEO || it == MediaType.IMAGE } -> SelectionKind.VIDEO
                types.any { it == MediaType.AUDIO } -> SelectionKind.AUDIO
                types.any { it == MediaType.TEXT } -> SelectionKind.TEXT
                else -> SelectionKind.NONE
            }
        }

    /** Offenes Bedienfeld – nur, wenn es zur Auswahl passt (sonst nur die Werkzeugleiste). */
    val panelCategory: ToolCategory
        get() = if (activeCategory in selectionKind.categories) activeCategory else ToolCategory.EDIT

    /** Tempo-Ziel: erster ausgewählter Video- bzw. Tonclip. */
    val speedClip: Clip?
        get() {
            val timeline = project?.timeline ?: return null
            return selectedClipIds.mapNotNull { timeline.findClip(it) }.filter(SpeedEdits::supports).minWithOrNull(compareBy({ it.type != MediaType.VIDEO }, { it.startUs }))
        }

    /** Videoclip für Stabilisierung und Tracking (erster ausgewählter Videoclip). */
    val motionClip: Clip? get() = selectedVisualClips.firstOrNull { MotionEdits.supportsMotion(it) }

    /** Element, das an ein Tracking gekoppelt werden kann (Text, Bild, Video). */
    val linkElement: Clip?
        get() {
            val timeline = project?.timeline ?: return null
            return selectedClipIds.mapNotNull { timeline.findClip(it) }.filter(MotionEdits::supportsLink).minByOrNull { if (it.type == MediaType.TEXT) 0 else 1 }
        }

    /** Vergrößerung der Vorschau – nur im Bedienfeld „Ausschneiden“. */
    val cutoutZoom: PreviewZoom?
        get() = previewZoom.takeIf { panelCategory == ToolCategory.CUTOUT && it.scale > 1.001f }

    val selectedTrack: MotionTrack?
        get() {
            val tracks = motionClip?.motionTracks ?: return null
            return tracks.firstOrNull { it.id == selectedTrackId } ?: tracks.lastOrNull()
        }
}

/** Werkzeug der Freistellung im Vorschaubild. */
enum class CutoutTool(val label: String) { SELECT("Auswählen"), ADD("Hinzufügen"), REMOVE("Entfernen") }

/** Vorschau der Stabilisierung: nachher (normal), vorher, geteilt (links vorher). */
enum class StabCompare(val label: String) { AFTER("Nachher"), BEFORE("Vorher"), SPLIT("Geteilt") }

/** Art der Auswahl in der Timeline und die Bedienfelder, die dazu gehören. */
enum class SelectionKind(val categories: Set<ToolCategory>) {
    NONE(setOf(ToolCategory.EDIT, ToolCategory.AUDIO, ToolCategory.TEXT)),
    VIDEO(setOf(ToolCategory.EDIT, ToolCategory.CUT, ToolCategory.AUDIO, ToolCategory.TEXT, ToolCategory.EFFECTS, ToolCategory.KEYFRAMES, ToolCategory.COLOR, ToolCategory.MASK, ToolCategory.SPEED, ToolCategory.STABILIZE, ToolCategory.TRACKING, ToolCategory.CUTOUT)),
    AUDIO(setOf(ToolCategory.EDIT, ToolCategory.CUT, ToolCategory.AUDIO, ToolCategory.KEYFRAMES, ToolCategory.SPEED)),
    TEXT(setOf(ToolCategory.EDIT, ToolCategory.CUT, ToolCategory.TEXT, ToolCategory.KEYFRAMES, ToolCategory.TRACKING)),
}

/** Reiter der Farbkorrektur. */
enum class ColorTab(val label: String) { ADJUST("Korrektur"), WHEELS("Farbräder"), CURVES("Kurven"), LUT("LUT") }

/** Reiter der Videoeffekte. */
enum class FxTab(val label: String) { EFFECTS("Effekte"), TRANSITIONS("Übergänge"), TRANSFORM("Transform") }

/** Reiter des Audio-Bereichs. */
enum class AudioTab(val label: String) { CLIP("Clip"), MIXER("Mixer"), EFFECTS("Effekte"), SFX("SFX") }

/** Speicherstand des Projekts für die Anzeige am Speichern-Knopf. */
data class SaveStatus(
    val lastSavedAt: Long? = null,
    val saving: Boolean = false,
    val error: String? = null,
    /** Es gibt Änderungen, die noch nicht auf dem Datenträger sind. */
    val unsaved: Boolean = false,
)

/**
 * Ein von Hand ausgelöster Speichervorgang für die Aufnahme-Animation. [id] zählt je Auslösen
 * hoch; [phase] folgt dem tatsächlichen Speichern (läuft → gespeichert bzw. fehlgeschlagen).
 */
data class SaveFeedback(val id: Long, val phase: Phase) {
    enum class Phase { SAVING, SAVED, FAILED }
}

sealed interface EditorEvent {
    data class Message(val text: String) : EditorEvent
}

/**
 * Zustand der Schnittoberfläche. Hält den aktuellen Projektstand, die Undo-Historie und
 * reicht Änderungen an Engine und Repository weiter. Jede Bearbeitung wird sofort gespeichert.
 */
class EditorViewModel(
    private val projectId: String,
    private val repository: ProjectRepository,
    private val engine: EditorEngine,
    private val media: MediaServices,
    private val presets: PresetRepository = InMemoryPresetRepository(),
    private val lutRepository: LutRepository? = null,
    private val sfx: SfxRepository? = null,
    private val thumbnails: ProjectThumbnails? = null,
    private val importer: ProjectMediaImporter? = null,
    /** Schriften für Texte (mitgeliefert und importiert). */
    private val fonts: FontCatalog? = null,
    /** Spracherkennung (automatische Untertitel). */
    private val speech: SpeechRecognizer = NoSpeechRecognizer,
    /** Grund, falls die Spracherkennung auf diesem Gerät fehlt. */
    private val speechProblem: String? = null,
    /** SRT lesen/speichern. */
    private val subtitleFiles: SubtitleFiles? = null,
) : ViewModel() {

    /** Zustand der GPU-Vorschau (Renderer, Bildrate, Rechenzeit). */
    val videoStats: StateFlow<VideoPreviewStats> = engine.video.stats

    private var lookClipboard: ClipLook? = null

    private val _uiState = MutableStateFlow(EditorUiState(engineName = engine.capabilities.name))
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    val playback: StateFlow<PlaybackState> = engine.playback.state

    /** Pegel je Spur und Master (~30 Hz) und Zustand der Audioausgabe. */
    val mixerMeters: StateFlow<MixerMeters> = engine.audio.mixerMeters
    val audioStatus: StateFlow<AudioStatus> = engine.audio.status

    /** KI-Zwischenbilder: Rechenwerk, Verfügbarkeit, Fortschritt der Vorschau je Clip. */
    val interpolationStatus: StateFlow<com.tingeltangel.videoeditor.engine.api.video.InterpolationStatus> = engine.interpolation.status

    /** Bewegungsanalyse (Stabilisierung, Tracking): Fortschritt und Ergebnis. */
    val motionState: StateFlow<MotionState> = engine.motion.state

    /** Automatisches Ausschneiden: Fortschritt, Vorschau und Ergebnis. */
    val cutoutState: StateFlow<CutoutState> = engine.cutout.state

    /** KI-Modelle der Freistellung sind in dieser App enthalten. */
    val cutoutAvailable: Boolean get() = engine.cutout.available

    private val pendingSave = java.util.concurrent.atomic.AtomicReference<Project?>(null)
    /** Stand beim „Speichern“ von Hand (eigener Platz, damit kein automatisches Speichern ihn verdrängt). */
    private val pendingManual = java.util.concurrent.atomic.AtomicReference<Project?>(null)
    private val saveSignal = Channel<Unit>(Channel.CONFLATED)

    /** Revision des zuletzt erfolgreich gespeicherten Stands und die dabei gespeicherte Ansicht. */
    @Volatile private var savedRevision = -1L
    @Volatile private var savedView: ProjectView? = null

    /** Zoom und Bildlauf der Timeline (von der Oberfläche gemeldet), für die gespeicherte Ansicht. */
    @Volatile private var viewportPps = 0f
    @Volatile private var viewportScrollUs = 0L

    /**
     * Eigener Bereich: Speichervorgänge laufen nacheinander im Hintergrund und auch nach dem
     * Schließen des Editors zu Ende. Mehrere schnelle Änderungen werden zusammengefasst (es wird
     * immer der neueste Stand geschrieben).
     */
    private val saveScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).also { scope ->
        scope.launch {
            for (signal in saveSignal) {
                val manual = pendingManual.getAndSet(null)
                val auto = pendingSave.getAndSet(null)
                // Der neuere Stand enthält den von Hand gespeicherten; nur dann gilt „gespeichert“ als bestätigt
                val project = listOfNotNull(manual, auto).maxByOrNull { it.revision } ?: continue
                writeProject(project, manual = manual != null)
            }
        }
    }

    /**
     * Zustand der Oberfläche nur auf dem Hauptthread ändern: Gespeichert wird im Hintergrund, die
     * Anzeige (Speicherstand) folgt auf dem UI-Thread.
     */
    private suspend fun onMain(block: () -> Unit) = withContext(Dispatchers.Main.immediate) { block() }

    /** Zähler der von Hand ausgelösten Speichervorgänge (Aufnahme-Animation). */
    private var saveFeedbackId = 0L
    /** Revision, die für die laufende Animation auf dem Datenträger stehen muss. */
    private var saveFeedbackRevision = Long.MAX_VALUE

    /** Ergebnis eines Speicherns von Hand an die Animation melden (nur für den laufenden Vorgang). */
    private fun finishFeedback(phase: SaveFeedback.Phase) {
        _uiState.update { state ->
            val current = state.saveFeedback
            if (current == null || current.phase != SaveFeedback.Phase.SAVING) state else state.copy(saveFeedback = current.copy(phase = phase))
        }
    }

    /** Animation abgeschlossen (von der Oberfläche gemeldet). */
    fun saveFeedbackShown(id: Long) {
        _uiState.update { state -> if (state.saveFeedback?.id == id && state.saveFeedback.phase != SaveFeedback.Phase.SAVING) state.copy(saveFeedback = null) else state }
    }

    /** Schreibt [project] samt aktueller Ansicht; meldet Erfolg (bei Hand) bzw. Fehler. */
    private suspend fun writeProject(project: Project, manual: Boolean) {
        val view = currentView()
        onMain { _uiState.update { it.copy(saveStatus = it.saveStatus.copy(saving = true)) } }
        val result = runCatching { repository.saveProject(project.copy(view = view)) }
        result.onSuccess {
            savedRevision = maxOf(savedRevision, project.revision)
            savedView = view
            onMain { _uiState.update { state ->
                state.copy(
                    saveStatus = SaveStatus(
                        lastSavedAt = System.currentTimeMillis(),
                        unsaved = (state.project?.revision ?: 0L) > savedRevision,
                    ),
                )
            } }
            // Bestätigung ohne Hinweistext: Rahmen und Aufnahmepunkt über der Vorschau (für
            // Bildschirmleser als Live-Region angesagt) – erst, wenn der beim Drücken aktuelle Stand
            // auf dem Datenträger ist
            if (manual) onMain { if (project.revision >= saveFeedbackRevision) finishFeedback(SaveFeedback.Phase.SAVED) }
        }.onFailure { error ->
            val reason = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
            onMain { _uiState.update { it.copy(saveStatus = it.saveStatus.copy(saving = false, error = reason, unsaved = true)) } }
            // Kein Erfolg vortäuschen: die Animation bricht ohne Bestätigung ab
            if (manual) onMain { finishFeedback(SaveFeedback.Phase.FAILED) }
            onMain { message("Speichern fehlgeschlagen: $reason. Deine Änderungen sind noch im Editor – erneut versuchen mit „Speichern“.") }
            // Beim nächsten Intervall automatisch erneut versuchen (sofern nichts Neueres wartet)
            pendingSave.compareAndSet(null, project)
        }
    }

    private fun currentView(): ProjectView {
        val state = _uiState.value
        return ProjectView(
            playheadUs = playback.value.positionUs,
            pixelsPerSecond = viewportPps,
            scrollUs = viewportScrollUs,
            snapping = state.snapping,
            linkedSelection = state.linkedSelection,
            selectedClipIds = state.selectedClipIds.toList(),
        )
    }

    /** „Speichern“: schreibt den aktuellen Stand sofort und bestätigt es. */
    fun saveNow() {
        val state = _uiState.value
        val project = state.project ?: return
        if (state.studio != null) return message("Erst „Übernehmen“ oder „Abbrechen“ im Vorschau-Editor")
        // Animation startet mit dem tatsächlichen Auslösen; sie folgt dem Ergebnis von writeProject
        saveFeedbackId++
        saveFeedbackRevision = project.revision
        _uiState.update { it.copy(saveFeedback = SaveFeedback(saveFeedbackId, SaveFeedback.Phase.SAVING)) }
        pendingManual.set(project)
        saveSignal.trySend(Unit)
    }

    /** Ungespeicherte Änderungen oder geänderte Ansicht sofort schreiben (App geht in den Hintergrund, Intervall). */
    fun flushSave() {
        val state = _uiState.value
        val project = state.project ?: return
        if (state.studio != null) return
        if (project.revision <= savedRevision && currentView() == savedView && pendingSave.get() == null && pendingManual.get() == null) return
        pendingSave.compareAndSet(null, project)
        saveSignal.trySend(Unit)
    }

    /** Die Timeline meldet Zoom und Bildlauf (gespeichert mit dem nächsten Speichervorgang). */
    fun reportViewport(pxPerSecond: Float, scrollUs: Long) {
        viewportPps = pxPerSecond
        viewportScrollUs = scrollUs
    }

    private val _events = Channel<EditorEvent>(Channel.BUFFERED)
    val events: Flow<EditorEvent> = _events.receiveAsFlow()

    private var clipboard: ClipboardContent? = null

    private val undoStack = ArrayDeque<Timeline>()
    private val redoStack = ArrayDeque<Timeline>()

    init {
        viewModelScope.launch {
            presets.presets.collect { list -> _uiState.update { it.copy(userPresets = list) } }
        }
        // Werkzeugleiste folgt der Auswahl: passt das offene Bedienfeld nicht mehr (z. B. Farbe bei
        // einem Tonclip oder nach dem Aufheben der Auswahl), schließt es.
        viewModelScope.launch {
            _uiState.map { it.selectionKind to it.activeCategory }.distinctUntilChanged().collect { (kind, category) ->
                if (category !in kind.categories && _uiState.value.studio == null) _uiState.update { it.copy(activeCategory = ToolCategory.EDIT) }
            }
        }
        lutRepository?.let { repo ->
            viewModelScope.launch { repo.luts.collect { list -> _uiState.update { it.copy(lutLibrary = list) } } }
        }
        viewModelScope.launch {
            repository.observeProject(projectId).collect { stored ->
                val current = _uiState.value.project
                when {
                    stored == null && current == null -> _uiState.update { it.copy(isLoading = false) }
                    stored == null -> Unit
                    current == null -> {
                        val view = stored.view
                        savedRevision = stored.revision
                        savedView = view
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                project = stored,
                                initialView = view,
                                snapping = view?.snapping ?: it.snapping,
                                linkedSelection = view?.linkedSelection ?: it.linkedSelection,
                                selectedClipIds = view?.selectedClipIds.orEmpty().filterTo(mutableSetOf()) { id -> stored.timeline.findClip(id) != null },
                                saveStatus = SaveStatus(lastSavedAt = stored.modifiedAt),
                            )
                        }
                        syncEngine(stored)
                        // Dort weitermachen, wo zuletzt gespeichert wurde
                        view?.playheadUs?.takeIf { it > 0 }?.let { engine.playback.seekTo(it.coerceAtMost(stored.durationUs)) }
                        checkMedia()
                    }

                    // Eigene Speicherungen kommen mit gleicher oder älterer Revision zurück und werden
                    // ignoriert. Neuere Revisionen stammen aus anderen Bildschirmen (Medienpool,
                    // Einstellungen) und werden übernommen – Timeline-Änderungen bleiben rückgängig machbar.
                    stored.revision > current.revision -> {
                        savedRevision = maxOf(savedRevision, stored.revision)
                        if (stored.mediaPool != current.mediaPool) checkMedia()
                        if (stored.timeline != current.timeline) pushHistory(current.timeline)
                        _uiState.update { state ->
                            state.copy(
                                project = stored,
                                canUndo = undoStack.isNotEmpty(),
                                canRedo = redoStack.isNotEmpty(),
                                selectedClipIds = state.selectedClipIds.filterTo(mutableSetOf()) { stored.timeline.findClip(it) != null },
                                focusedTrackId = state.focusedTrackId?.takeIf { stored.timeline.track(it) != null },
                            )
                        }
                        syncEngine(stored)
                    }

                    else -> Unit
                }
            }
        }
    }

    init {
        observeTextServices()
    }

    init {
        // Freistellung bearbeiten: durchsichtige Bereiche in der Vorschau als Schachbrett
        viewModelScope.launch {
            // Ebenso in der Maskenvorschau: außerhalb der Maske scheinen die Spuren darunter bzw. das Schachbrett durch
            _uiState.map { (it.panelCategory == ToolCategory.CUTOUT || (it.panelCategory == ToolCategory.MASK && it.maskEdit?.preview == true)) && !it.playerFullscreen && it.studio == null }.distinctUntilChanged().collect { on ->
                engine.video.setTransparencyGrid(on)
            }
        }
    }

    init {
        // Automatisch speichern in regelmäßigen Abständen (zusätzlich zum Speichern nach jeder Änderung):
        // fehlgeschlagene Versuche werden wiederholt, Abspielposition und Zoom kommen mit
        viewModelScope.launch {
            while (true) {
                delay(AUTOSAVE_INTERVAL_MS)
                flushSave()
            }
        }
    }

    // region Medien prüfen, neu zuordnen, importieren

    /** Prüft im Hintergrund, ob alle Mediendateien des Projekts noch lesbar sind. */
    fun checkMedia() {
        val project = _uiState.value.project ?: return
        viewModelScope.launch {
            val missing = withContext(Dispatchers.IO) {
                project.mediaPool.filterNot { asset -> runCatching { media.probe.isAvailable(asset.uri) }.getOrDefault(false) }
            }
            _uiState.update { state ->
                val pool = state.project?.mediaPool.orEmpty().associateBy { it.id }
                // Nur, was noch im Projekt und noch derselbe Verweis ist
                val stillMissing = missing.filter { pool[it.id]?.uri == it.uri }
                state.copy(missingMedia = stillMissing, missingMediaDialog = state.missingMediaDialog && stillMissing.isNotEmpty())
            }
        }
    }

    fun showMissingMedia(show: Boolean) = _uiState.update { it.copy(missingMediaDialog = show && it.missingMedia.isNotEmpty()) }

    /**
     * Fehlende Datei [assetId] durch [uri] ersetzen: gleiche Art (Video/Bild/Audio), dauerhafter
     * Zugriff; alle Clips behalten Lage, Länge und Einstellungen.
     */
    fun relinkMedia(assetId: String, uri: String) {
        val project = _uiState.value.project ?: return
        val old = project.asset(assetId) ?: return
        viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                if (importer != null) {
                    importer.prepare(listOf(uri)).imported.firstOrNull()
                } else {
                    media.probe.retainAccess(uri)
                    (media.probe.probe(uri) as? com.tingeltangel.videoeditor.engine.api.ProbeResult.Success)?.asset
                }
            }
            if (prepared == null) return@launch message("Die gewählte Datei kann nicht gelesen werden")
            if (prepared.type != old.type) return@launch message("„${prepared.name}“ ist ${typeLabel(prepared.type)} – für „${old.name}“ wird ${typeLabel(old.type)} gebraucht")
            val current = _uiState.value.project ?: return@launch
            val used = current.timeline.tracks.flatMap { it.clips }.filter { it.assetId == assetId }
            val needed = used.maxOfOrNull { it.sourceInUs + it.sourceDurationUs } ?: 0L
            val replacement = prepared.copy(id = old.id)
            commit(current.copy(mediaPool = current.mediaPool.map { if (it.id == assetId) replacement else it }))
            checkMedia()
            message(
                if (old.type != MediaType.IMAGE && replacement.durationUs + 40_000 < needed) {
                    "„${old.name}“ neu zugeordnet – die neue Datei ist kürzer als im Projekt verwendet"
                } else {
                    "„${old.name}“ neu zugeordnet: ${used.size} Clip${if (used.size == 1) "" else "s"} wieder verbunden"
                },
            )
        }
    }

    private fun typeLabel(type: MediaType) = when (type) {
        MediaType.VIDEO -> "ein Video"
        MediaType.IMAGE -> "ein Bild"
        MediaType.AUDIO -> "eine Audiodatei"
        MediaType.TEXT -> "ein Text"
    }

    /**
     * Medien (Galerie, Fotoauswahl, Dateien) ins geöffnete Projekt übernehmen und an die Timeline
     * anhängen – ein Undo-Schritt. Zugriff wie beim Import von der Startseite (dauerhaft oder Kopie).
     */
    fun importMedia(uris: List<String>) {
        if (uris.isEmpty()) return
        val imp = importer ?: return message("Import ist hier nicht verfügbar")
        if (_uiState.value.studio != null) return
        _uiState.update { it.copy(importStatus = "Medien werden übernommen …") }
        viewModelScope.launch {
            val known = _uiState.value.project?.mediaPool?.mapTo(HashSet()) { it.uri }.orEmpty()
            val report = withContext(Dispatchers.IO) {
                imp.prepare(uris, known) { done, total ->
                    viewModelScope.launch { _uiState.update { it.copy(importStatus = "Übernehme ${minOf(done + 1, total)} von $total …") } }
                }
            }
            val current = _uiState.value.project
            if (current != null && report.imported.isNotEmpty()) {
                var timeline = current.timeline
                report.imported.forEach { asset -> timeline = TimelineOps.appendAsset(timeline, asset) { newId() } }
                pushHistory(current.timeline)
                commit(current.copy(mediaPool = current.mediaPool + report.imported, timeline = timeline))
            }
            _uiState.update { it.copy(importStatus = null) }
            message(if (report.imported.isNotEmpty()) report.summary + " – an die Timeline angehängt" else report.summary)
        }
    }

    // endregion

    // region Transport

    fun togglePlayback() {
        sfxPreview?.pause()
        engine.playback.togglePlayback()
    }

    // region SFX-Bibliothek

    /** Projektübergreifende Bibliothek (leer, wenn keine angebunden ist). */
    val sfxLibrary: StateFlow<SfxLibrary> = sfx?.library ?: MutableStateFlow(SfxLibrary())

    val sfxWaveforms = SfxWaveforms { effect -> sfx?.let { media.waveforms.waveform(SfxPlacement.assetFor(effect, it.uriOf(effect))) } }

    private var sfxPreview: SfxPreview? = null
    private val _sfxPreviewState = MutableStateFlow(SfxPreviewState())
    val sfxPreviewState: StateFlow<SfxPreviewState> = _sfxPreviewState.asStateFlow()

    fun setSfxQuery(query: String) = _uiState.update { it.copy(sfxQuery = query) }

    fun setSfxCategory(category: String?) = _uiState.update { it.copy(sfxCategory = category) }

    /** Soundeffekt anhören bzw. pausieren (eigener Player; die Timeline-Wiedergabe hält an). */
    fun toggleSfxPreview(effectId: String) {
        val repository = sfx ?: return
        val effect = repository.library.value.effect(effectId) ?: return
        engine.playback.pause()
        val preview = sfxPreview ?: SfxPreview(media.createPlayer(), repository::uriOf, viewModelScope).also { created ->
            sfxPreview = created
            viewModelScope.launch { created.state.collect { _sfxPreviewState.value = it } }
        }
        preview.toggle(effect)
    }

    /**
     * Soundeffekt als normalen Audioclip auf [trackId] bei [atUs] einfügen (gezogen oder über
     * „Zur Timeline hinzufügen“). Belegte Stellen weichen auf die nächste freie Audiospur aus.
     */
    fun addSfx(effectId: String, trackId: String, atUs: Long) {
        val repository = sfx ?: return
        val project = _uiState.value.project ?: return
        val effect = repository.library.value.effect(effectId) ?: return message("Soundeffekt nicht mehr in der Bibliothek")
        val result = SfxPlacement.add(project, effect, repository.uriOf(effect), trackId, atUs, ::newId)
            ?: return message("Soundeffekte gehören auf eine Audiospur")
        lastCoalesceKey = null
        pushHistory(project.timeline)
        commit(result.project)
        _uiState.update { it.copy(selectedClipIds = setOf(result.clipId)) }
        val where = "${result.trackId} bei ${Timecode.format(result.startUs, project.settings.frameRate)}"
        message(
            when {
                result.addedTrack -> "„${effect.name}“ auf neuer Spur $where eingefügt"
                result.trackId != trackId -> "$trackId ist dort belegt – „${effect.name}“ auf $where eingefügt"
                else -> "„${effect.name}“ auf $where eingefügt"
            },
        )
    }

    /** Das Bild am Abspielkopf (mit allen Ebenen und Effekten) wird zum Vorschaubild auf der Startseite. */
    fun setPosterFromPlayhead() {
        val project = _uiState.value.project ?: return
        val store = thumbnails ?: return
        val ratio = project.settings.resolution.aspectRatio
        val (w, h) = if (ratio >= 1f) 640 to (640 / ratio).toInt().coerceAtLeast(1) else (640 * ratio).toInt().coerceAtLeast(1) to 640
        viewModelScope.launch {
            val snapshot = runCatching { engine.video.snapshot(playheadFrame(), w, h) }.getOrNull()
            val ok = snapshot != null && store.setCustom(project.id, snapshot.width, snapshot.height, snapshot.argb)
            message(if (ok) "Aktuelles Bild ist jetzt das Vorschaubild des Projekts" else "Vorschaubild konnte nicht erzeugt werden (keine GPU-Vorschau)")
        }
    }

    fun sfxDropMissed() = message("Zum Einfügen auf eine (nicht gesperrte) Audiospur ziehen")

    // endregion

    fun pause() = engine.playback.pause()

    /** Springt framegenau: Die Position wird auf den Anfang des getroffenen Bildes gesetzt. */
    fun seekTo(positionUs: Long) {
        val frameRate = _uiState.value.project?.settings?.frameRate
        engine.playback.seekTo(if (frameRate != null) Timecode.snapToFrame(positionUs.coerceAtLeast(0L), frameRate) else positionUs)
    }

    fun stepFrame(direction: Int) = engine.playback.stepFrames(direction)

    /**
     * Anhalten genau auf einem Bild: Die Wiedergabe stoppt, der Abspielkopf wird auf den Anfang des
     * Bildes gesetzt, das gerade zu sehen war (Vollbild-Wiedergabe: Pause und „−“/„+“ während der
     * Wiedergabe). Danach zählen Bildschritte von genau diesem Bild aus.
     */
    fun pauseOnFrame() {
        engine.playback.pause()
        seekTo(playback.value.positionUs)
    }

    /** Vollbild Wiedergabe/Pause: entschieden am Zustand der Engine im Moment des Tippens. */
    fun playPauseOnFrame() {
        if (playback.value.isPlaying) pauseOnFrame() else engine.playback.play()
    }

    /**
     * Vollbild „−“/„+“: läuft die Wiedergabe, nur anhalten (auf dem gezeigten Bild); sonst genau ein
     * Bild weiter. @return true, wenn ein Bildschritt gemacht wurde.
     */
    fun stepOrPause(direction: Int): Boolean {
        if (playback.value.isPlaying) {
            pauseOnFrame()
            return false
        }
        stepFrame(direction)
        return true
    }

    fun jumpToStart() = seekTo(0L)

    fun jumpToEnd() = engine.playback.seekTo(playback.value.durationUs)

    // endregion

    // region Ansicht

    /**
     * Tippen auf einen Clip (null = ins Leere). Normal ersetzt Tippen die Auswahl; im
     * Mehrfachauswahl-Modus schaltet es den Clip (samt Partnern) in der Auswahl um.
     */
    fun tapClip(clipId: String?) {
        val state = _uiState.value
        val timeline = state.project?.timeline ?: return
        // Anderen Clip wählen oder Auswahl aufheben beendet die Maskenbearbeitung: erst nachfragen
        val editing = state.maskEdit?.clipId
        if (editing != null && (clipId == null || clipId !in group(timeline, editing)) && guardMaskLeave { tapClip(clipId) }) return
        if (clipId == null || timeline.findClip(clipId) == null) {
            if (!state.multiSelect) clearSelection()
            _uiState.update { it.copy(selectedTransition = null, selectedKeyframes = emptySet()) }
            return
        }
        val group = group(timeline, clipId)
        val selection = when {
            !state.multiSelect -> group
            clipId in state.selectedClipIds -> state.selectedClipIds - group
            else -> state.selectedClipIds + group
        }
        _uiState.update { it.copy(selectedClipIds = selection, selectedTransition = null, selectedKeyframes = it.selectedKeyframes.filterTo(mutableSetOf()) { k -> k.clipId in selection }) }
        // Farbe ist offen, aber es war noch kein Clip da: Antippen öffnet die Großansicht
        val now = _uiState.value
        if (now.activeCategory == ToolCategory.COLOR && now.studio == null && now.selectedVisualClips.isNotEmpty()) openStudio(now.colorTab.studioTab)
        // Untertitel antippen: Bearbeitungsfenster (Text und Zeiten); Text antippen: Text-Bereich
        if (!state.multiSelect) {
            when (timeline.trackOf(clipId)?.type) {
                TrackType.SUBTITLE -> _uiState.update { it.copy(subtitleDialogClipId = clipId) }
                TrackType.TEXT -> if (now.activeCategory == ToolCategory.EDIT) _uiState.update { it.copy(activeCategory = ToolCategory.TEXT) }
                else -> Unit
            }
        }
    }

    /**
     * Beginn eines Zugs per langem Drücken. Liegt der Clip in der Auswahl, wird die ganze Auswahl
     * bewegt; sonst wird er (samt Partnern) ausgewählt. @return die zu bewegenden Clips
     */
    fun beginDrag(clipId: String): Set<String> {
        val state = _uiState.value
        val timeline = state.project?.timeline ?: return emptySet()
        if (timeline.findClip(clipId) == null) return emptySet()
        if (clipId !in state.selectedClipIds) {
            val group = group(timeline, clipId)
            _uiState.update { it.copy(selectedClipIds = if (state.multiSelect) state.selectedClipIds + group else group) }
        }
        return effectiveSelection()
    }

    /** Clips, die eine Trim-Geste an [clipId] mitnimmt (bei verknüpfter Auswahl die Partner). */
    fun trimGroup(clipId: String): Set<String> {
        val timeline = _uiState.value.project?.timeline ?: return emptySet()
        return group(timeline, clipId)
    }

    // region Einzelspur-Ansicht

    /**
     * Öffnet die Einzelspur-Ansicht. Es ist nur eine andere Darstellung desselben Projekts:
     * Clips, Auswahl, Zwischenablage, Modi und Undo-Verlauf bleiben unverändert erhalten.
     */
    fun focusTrack(trackId: String) {
        val timeline = _uiState.value.project?.timeline ?: return
        if (timeline.track(trackId) == null) return
        _uiState.update { it.copy(focusedTrackId = trackId, openEffectId = null) }
    }

    fun exitFocus() = _uiState.update { it.copy(focusedTrackId = null) }

    fun showAudioTab(tab: AudioTab) = _uiState.update { it.copy(audioTab = tab) }

    fun showColorTab(tab: ColorTab) {
        _uiState.update { it.copy(colorTab = tab) }
        if (_uiState.value.studio == null && _uiState.value.activeCategory == ToolCategory.COLOR) openStudio(tab.studioTab, quiet = true)
    }

    fun showFxTab(tab: FxTab) = _uiState.update { it.copy(fxTab = tab) }

    // region Übergänge

    /** Übergang auswählen (z. B. durch Antippen in der Timeline) und die Bearbeitung öffnen. */
    fun selectTransition(ref: TransitionRef?) {
        val timeline = _uiState.value.project?.timeline ?: return
        if (ref != null && TransitionEdits.get(timeline, ref) == null) return
        _uiState.update { state ->
            if (ref == null) {
                state.copy(selectedTransition = null)
            } else {
                state.copy(
                    selectedTransition = ref,
                    activeCategory = ToolCategory.EFFECTS,
                    fxTab = FxTab.TRANSITIONS,
                    selectedClipIds = if (state.selectedClipIds.isEmpty()) group(timeline, ref.clipId) else state.selectedClipIds,
                )
            }
        }
    }

    /** Übergang am Anfang oder Ende des ausgewählten Clips setzen bzw. die Art ändern. */
    fun applyTransition(type: TransitionType, edge: TransitionEdge) {
        val project = _uiState.value.project ?: return
        val selected = _uiState.value.selectedTransition
        val result = if (selected != null && TransitionEdits.get(project.timeline, selected) != null) {
            TransitionEdits.set(project.timeline, selected.clipId, selected.edge, type)
        } else {
            val clip = _uiState.value.selectedVisualClips.firstOrNull() ?: return message("Wähle einen Video- oder Bildclip aus")
            TransitionEdits.set(project.timeline, clip.id, edge, type)
        }
        if (result == null) {
            message(if (type.edge != null) "„${type.label}“ gibt es nur am Clip${if (type.edge == TransitionEdge.IN) "anfang" else "ende"}" else "Hier ist kein Übergang möglich")
            return
        }
        applyTimeline(result.timeline)
        _uiState.update { it.copy(selectedTransition = result.ref) }
    }

    /** Dauer auf ganze Bilder gerundet (mindestens ein Bild). */
    fun setTransitionDuration(ref: TransitionRef, durationUs: Long) {
        val project = _uiState.value.project ?: return
        val fps = project.settings.frameRate
        val snapped = Timecode.snapToFrame(durationUs, fps).coerceAtLeast(fps.frameDurationUs)
        TransitionEdits.setDuration(project.timeline, ref, snapped)?.let { applyTimeline(it, coalesce = "tdur:$ref") }
    }

    fun setTransitionParam(ref: TransitionRef, key: String, value: Float) {
        val project = _uiState.value.project ?: return
        TransitionEdits.setParam(project.timeline, ref, key, value)?.let { applyTimeline(it, coalesce = "tpar:$ref:$key") }
    }

    fun removeTransition(ref: TransitionRef) {
        val project = _uiState.value.project ?: return
        TransitionEdits.remove(project.timeline, ref)?.let { applyTimeline(it) }
        _uiState.update { it.copy(selectedTransition = null) }
    }

    /** Diesen Übergang an alle Schnitte seiner Spur setzen. */
    fun applyTransitionToAllCuts(ref: TransitionRef) {
        val project = _uiState.value.project ?: return
        val transition = TransitionEdits.get(project.timeline, ref) ?: return
        val track = project.timeline.trackOf(ref.clipId) ?: return
        val result = TransitionEdits.applyToAllCuts(project.timeline, track.id, transition)
        if (result == null) return message("Keine weiteren Schnitte auf ${track.name}")
        val count = TransitionLayout.resolve(result.track(track.id)!!).count { it.kind == TransitionKind.CUT }
        applyTimeline(result)
        message("„${transition.type.label}“ an $count Schnitten auf ${track.name}")
    }

    // endregion

    // region Bild: Farbkorrektur, Effekte, Transformation

    /** Bildausgabe anbinden (TextureView der Vorschau). */
    fun attachVideo(target: RenderTarget, width: Int, height: Int) = engine.video.attach(target, width, height)

    fun resizeVideo(width: Int, height: Int) = engine.video.resize(width, height)

    fun detachVideo(target: RenderTarget) = engine.video.detach(target)

    private fun visualSelectionOrMessage(): Set<String>? {
        val ids = _uiState.value.selectedVisualClips.mapTo(mutableSetOf()) { it.id }
        if (ids.isEmpty()) message("Wähle einen Video- oder Bildclip aus")
        return ids.ifEmpty { null }
    }

    private fun applyLook(coalesce: String? = null, edit: (Timeline, Set<String>) -> Timeline?) {
        val project = _uiState.value.project ?: return
        val ids = visualSelectionOrMessage() ?: return
        val result = edit(project.timeline, ids)
        if (result == null) {
            if (project.timeline.tracks.any { t -> t.isLocked && t.clips.any { it.id in ids } }) message("Die Spur ist gesperrt")
            return
        }
        applyTimeline(result, coalesce = coalesce?.let { "$it:$ids" })
        // Regler wird gezogen: Vorschau so lange in Entwurfsqualität
        if (coalesce != null && _uiState.value.studio != null) markInteraction()
    }

    fun setColor(param: ColorParam, value: Float) = applyLook("color:${param.key}") { t, ids -> LookEdits.setAdjust(t, ids, param, value) }

    /**
     * Transformation ändern. Ist die Eigenschaft eines Clips animiert, wird am Abspielkopf ein
     * Keyframe gesetzt bzw. geändert (Auto-Keyframe), sonst der feste Wert.
     */
    fun setTransform(param: TransformParam, value: Float) = applyLook("transform:${param.name}:${playheadFrame()}") { t, ids ->
        transformEdit(t, ids, param, value)
    }

    /** Transformation (fest oder als Keyframe am Abspielkopf, wenn animiert) für [ids]; null = unverändert. */
    private fun transformEdit(t: Timeline, ids: Set<String>, param: TransformParam, value: Float): Timeline? {
        val target = KeyframeUi.targetOf(param)
        var result = t
        var changed = false
        val position = playheadFrame()
        for (id in ids) {
            val clip = result.findClip(id) ?: continue
            val next = if (clip.isAnimated(target)) {
                if (position < clip.startUs || position > clip.endUs) continue
                val source = clip.sourceAt(position)
                val x = if (param == TransformParam.POSITION_Y) clip.valueAt(target, source) else value / 100f * (if (param == TransformParam.ROTATION) 100f else 1f)
                val y = when {
                    param == TransformParam.POSITION_Y -> value / 100f
                    target.property.isTwoDimensional -> clip.valueAt(target, source, y = true)
                    else -> 0f
                }
                KeyframeEdits.setKey(result, id, target, source, x, y, toleranceUs = keyframeTolerance)
            } else {
                LookEdits.setTransform(result, setOf(id), param, value)
            }
            if (next != null) {
                result = next
                changed = true
            }
        }
        return if (changed) result else null
    }

    fun setWheel(wheel: Wheel, value: WheelValue) = applyLook("wheel:${wheel.name}") { t, ids -> LookEdits.setWheel(t, ids, wheel, value) }

    fun setCurve(channel: CurveChannel, points: List<CurvePoint>) = applyLook("curve:${channel.name}") { t, ids -> LookEdits.setCurve(t, ids, channel, points) }

    fun selectLut(lut: LutInfo?) = applyLook { t, ids ->
        val current = _uiState.value.selectedVisualClips.firstOrNull()?.look?.lut
        LookEdits.setLut(t, ids, lut?.let { LutSelection(it.id, it.name, current?.intensity ?: 1f) })
    }

    fun setLutIntensity(intensity: Float) = applyLook("lut") { t, ids -> LookEdits.setLutIntensity(t, ids, intensity) }

    /** Effekt anwenden: öffnet die Großansicht (falls nötig) und klappt den neuen Effekt auf. */
    fun addVideoEffect(type: VideoEffectType) {
        if (_uiState.value.studio == null && !openStudio(StudioTab.EFFECTS)) return
        val id = "vfx-" + newId().take(8)
        applyLook { t, ids -> LookEdits.addEffect(t, ids, type, id) }
        _uiState.update { state -> state.copy(studio = state.studio?.copy(tab = StudioTab.EFFECTS, expandedEffectId = id)) }
    }

    /** Einstellungen eines Effekts öffnen – in der Großansicht. */
    fun editVideoEffect(effectId: String) {
        if (_uiState.value.studio == null && !openStudio(StudioTab.EFFECTS)) return
        _uiState.update { state -> state.copy(studio = state.studio?.copy(tab = StudioTab.EFFECTS, expandedEffectId = effectId)) }
    }

    fun removeVideoEffect(effectId: String) = applyLook { t, ids -> LookEdits.removeEffect(t, ids, effectId) }

    fun moveVideoEffect(effectId: String, delta: Int) = applyLook { t, ids -> LookEdits.moveEffect(t, ids, effectId, delta) }

    fun toggleVideoEffect(effectId: String) {
        val effect = _uiState.value.selectedVisualClips.firstOrNull()?.look?.effects?.firstOrNull { it.id == effectId } ?: return
        applyLook { t, ids -> LookEdits.setEffectEnabled(t, ids, effectId, !effect.enabled) }
    }

    fun setVideoEffectParam(effectId: String, key: String, value: Float) =
        applyLook("vfx:$effectId:$key") { t, ids -> LookEdits.setEffectParam(t, ids, effectId, key, value) }

    fun resetLook(section: LookSection) = applyLook { t, ids -> LookEdits.reset(t, ids, section) }

    fun copyLook() {
        val clip = _uiState.value.selectedVisualClips.firstOrNull() ?: return message("Wähle einen Video- oder Bildclip aus")
        lookClipboard = clip.look
        _uiState.update { it.copy(hasLookClipboard = true) }
        message("Look von „${clip.name}“ kopiert")
    }

    fun pasteLook() {
        val look = lookClipboard ?: return
        applyLook { t, ids -> LookEdits.paste(t, ids, look) { "vfx-" + newId().take(8) } }
    }

    /** .cube-Datei übernehmen und dem ausgewählten Clip zuweisen. */
    fun importLut(fileName: String, text: String) {
        val repo = lutRepository ?: return
        viewModelScope.launch {
            repo.import(fileName, text)
                .onSuccess { info ->
                    message("LUT „${info.name}“ importiert (${info.size}³)")
                    if (_uiState.value.selectedVisualClips.isNotEmpty()) selectLut(info)
                }
                .onFailure { message("LUT nicht lesbar: ${it.message}") }
        }
    }

    fun deleteLut(lut: LutInfo) {
        val repo = lutRepository ?: return
        if (lut.builtIn) return
        viewModelScope.launch {
            repo.delete(lut.id)
            message("LUT „${lut.name}“ gelöscht")
        }
    }

    // endregion

    // region Effekte

    /** Effektkette einer Spur oder des Masters zeigen (Effekte-Reiter). */
    fun selectEffectTarget(target: String) = _uiState.update {
        it.copy(effectTarget = target, audioTab = AudioTab.EFFECTS, openEffectId = it.openEffectId.takeIf { _ -> it.effectTarget == target })
    }

    /** Effekt-Editor öffnen (ersetzt die Timeline, Wiedergabe bleibt hörbar). */
    fun openEffect(target: String, effectId: String) = _uiState.update {
        it.copy(effectTarget = target, openEffectId = effectId, audioTab = AudioTab.EFFECTS, focusedTrackId = null)
    }

    fun closeEffect() = _uiState.update { it.copy(openEffectId = null) }

    fun addEffect(target: String, type: EffectType) {
        val project = _uiState.value.project ?: return
        val id = "fx-" + newId().take(8)
        val result = AudioEffectEdits.add(project.timeline, target, type, id) ?: run {
            message("Diese Spur ist gesperrt")
            return
        }
        applyTimeline(result)
        openEffect(target, id)
    }

    fun removeEffect(target: String, effectId: String) {
        val project = _uiState.value.project ?: return
        AudioEffectEdits.remove(project.timeline, target, effectId)?.let { applyTimeline(it) }
        if (_uiState.value.openEffectId == effectId) closeEffect()
    }

    /** Effekt in der Kette verschieben: −1 = früher im Signalweg, +1 = später. */
    fun moveEffect(target: String, effectId: String, delta: Int) {
        val project = _uiState.value.project ?: return
        AudioEffectEdits.move(project.timeline, target, effectId, delta)?.let { applyTimeline(it) }
    }

    fun toggleEffect(target: String, effectId: String) {
        val project = _uiState.value.project ?: return
        val effect = AudioEffectEdits.chain(project.timeline, target)?.firstOrNull { it.id == effectId } ?: return
        AudioEffectEdits.setEnabled(project.timeline, target, effectId, !effect.enabled)?.let { applyTimeline(it) }
    }

    fun setEffectParam(target: String, effectId: String, key: String, value: Float) {
        val project = _uiState.value.project ?: return
        AudioEffectEdits.setParam(project.timeline, target, effectId, key, value)?.let {
            applyTimeline(it, coalesce = "fx:$target:$effectId:$key")
        }
    }

    fun setEqBand(target: String, effectId: String, index: Int, band: EqBand) {
        val project = _uiState.value.project ?: return
        AudioEffectEdits.setBand(project.timeline, target, effectId, index, band)?.let {
            applyTimeline(it, coalesce = "eq:$target:$effectId:$index")
        }
    }

    fun applyPreset(target: String, effectId: String, preset: EffectPreset) {
        val project = _uiState.value.project ?: return
        val result = AudioEffectEdits.applyPreset(project.timeline, target, effectId, preset)
        if (result != null) applyTimeline(result)
        message("Preset „${preset.name}“ geladen")
    }

    /** Aktuelle Einstellung des Effekts als eigenes Preset speichern (gleicher Name ersetzt). */
    fun savePreset(target: String, effectId: String, name: String) {
        val project = _uiState.value.project ?: return
        val effect = AudioEffectEdits.chain(project.timeline, target)?.firstOrNull { it.id == effectId } ?: return
        val clean = name.trim()
        if (clean.isEmpty()) {
            message("Bitte einen Namen eingeben")
            return
        }
        viewModelScope.launch {
            presets.save(AudioEffectEdits.toPreset(effect, clean))
            message("Preset „$clean“ gespeichert")
        }
    }

    fun deletePreset(preset: EffectPreset) {
        if (preset.builtIn) return
        viewModelScope.launch {
            presets.delete(preset.type, preset.name)
            message("Preset „${preset.name}“ gelöscht")
        }
    }

    // endregion

    /** Wechselt in der Einzelspur-Ansicht zur Spur darüber (-1) oder darunter (+1). */
    fun focusStep(direction: Int) {
        val state = _uiState.value
        val tracks = state.project?.timeline?.tracks ?: return
        val index = tracks.indexOfFirst { it.id == state.focusedTrackId }
        if (index < 0) return
        val next = tracks.getOrNull(index + direction) ?: return
        _uiState.update { it.copy(focusedTrackId = next.id) }
    }

    // endregion

    fun selectAll() {
        val timeline = _uiState.value.project?.timeline ?: return
        _uiState.update { it.copy(selectedClipIds = ClipEdits.allClipIds(timeline)) }
    }

    fun clearSelection() {
        if (guardMaskLeave { clearSelection() }) return
        _uiState.update { it.copy(selectedClipIds = emptySet()) }
    }

    fun toggleMultiSelect() = _uiState.update { it.copy(multiSelect = !it.multiSelect) }

    fun toggleSnapping() = _uiState.update { it.copy(snapping = !it.snapping) }

    fun toggleLinkedSelection() {
        val state = _uiState.value
        val timeline = state.project?.timeline
        val linked = !state.linkedSelection
        // Beim Einschalten die Auswahl sofort um Partner ergänzen.
        val selection = if (linked && timeline != null) ClipEdits.expandLinks(timeline, state.selectedClipIds) else state.selectedClipIds
        _uiState.update { it.copy(linkedSelection = linked, selectedClipIds = selection) }
        message(if (linked) "Verknüpfte Auswahl an: Bild und Ton gemeinsam" else "Verknüpfte Auswahl aus: Bild und Ton einzeln bearbeiten")
    }

    private fun group(timeline: Timeline, clipId: String): Set<String> =
        if (_uiState.value.linkedSelection) TimelineOps.linkedClipIds(timeline, clipId) else setOf(clipId)

    /** Aktuelle Auswahl, bei verknüpfter Auswahl um Partner ergänzt. */
    private fun effectiveSelection(): Set<String> {
        val state = _uiState.value
        val timeline = state.project?.timeline ?: return emptySet()
        val existing = state.selectedClipIds.filterTo(mutableSetOf()) { timeline.findClip(it) != null }
        return if (state.linkedSelection) ClipEdits.expandLinks(timeline, existing) else existing
    }

    fun selectCategory(category: ToolCategory) {
        // Maskenbearbeitung mit unbestätigten Änderungen verlassen: erst nachfragen
        if (category != ToolCategory.MASK && _uiState.value.panelCategory == ToolCategory.MASK && guardMaskLeave { selectCategory(category) }) return
        val previous = _uiState.value.activeCategory
        _uiState.update { it.copy(activeCategory = category) }
        if (category == ToolCategory.CUTOUT && previous != ToolCategory.CUTOUT) onCutoutOpened()
        // Farbe öffnen = Einstellungen öffnen: gleich in der Großansicht
        if (category == ToolCategory.COLOR && _uiState.value.studio == null) {
            openStudio(_uiState.value.colorTab.studioTab, returnTo = previous, quiet = true)
        }
    }

    // region Vorschau-Editor (Großansicht für Farbe und Effekte)

    /** Stand beim Öffnen – Grundlage für Abbrechen und für den einen Undo-Schritt beim Übernehmen. */
    private var studioBase: Timeline? = null
    private var studioUndoDepth = 0
    private var studioRedo: List<Timeline> = emptyList()

    /** Alle Clips, die in diesem Bearbeitungsvorgang angezeigt (und damit evtl. geändert) wurden. */
    private val studioTouched = mutableSetOf<String>()
    private var studioReturnCategory = ToolCategory.EDIT
    private var studioReference: Project? = null
    private var draftJob: Job? = null

    /**
     * Öffnet die Großansicht für die ausgewählten Bildclips – ohne Auswahl für den sichtbaren Clip
     * am Abspielkopf (sonst den ersten). Die Vorschau springt in den Clip, falls der Abspielkopf
     * außerhalb liegt. @return false, wenn es keinen Bildclip gibt
     */
    fun openStudio(tab: StudioTab, returnTo: ToolCategory? = null, quiet: Boolean = false): Boolean {
        val state = _uiState.value
        val project = state.project ?: return false
        if (state.studio != null) {
            _uiState.update { it.copy(studio = it.studio?.copy(tab = tab)) }
            return true
        }
        val timeline = project.timeline
        val selected = state.selectedVisualClips
        val clip = selected.firstOrNull() ?: LookStudioOps.clipFor(timeline, playback.value.positionUs)
        if (clip == null) {
            if (!quiet) message("Füge zuerst ein Video oder Bild hinzu")
            return false
        }
        val selection = if (selected.isNotEmpty()) state.selectedClipIds else group(timeline, clip.id)
        studioBase = timeline
        studioUndoDepth = undoStack.size
        studioRedo = redoStack.toList()
        studioTouched.clear()
        studioTouched += selection
        studioReturnCategory = (returnTo ?: state.activeCategory).let { if (it == ToolCategory.COLOR) ToolCategory.EDIT else it }
        lastCoalesceKey = null
        val position = studioSeek(clip)
        _uiState.update {
            it.copy(
                studio = LookStudioState(tab, solo = LookStudioOps.isCovered(timeline, clip.id, position)),
                selectedClipIds = selection,
                selectedTransition = null,
                openEffectId = null,
                colorTab = tab.colorTab ?: it.colorTab,
            )
        }
        syncVideo()
        return true
    }

    /** Springt in den Clip, falls der Abspielkopf außerhalb liegt; liefert die Vorschauposition. */
    private fun studioSeek(clip: Clip): Long {
        val current = playback.value.positionUs
        val wanted = LookStudioOps.previewPosition(clip, current)
        if (wanted == current) return current
        val snapped = Timecode.snapToFrame(wanted, frameRate).coerceIn(clip.startUs, (clip.endUs - 1).coerceAtLeast(clip.startUs))
        engine.playback.seekTo(snapped)
        return snapped
    }

    fun setStudioTab(tab: StudioTab) = _uiState.update { state ->
        state.copy(studio = state.studio?.copy(tab = tab), colorTab = tab.colorTab ?: state.colorTab)
    }

    fun setStudioView(view: CompareView) {
        _uiState.update { it.copy(studio = it.studio?.copy(view = view)) }
        syncVideo()
    }

    fun setStudioSplit(split: Float) {
        val value = split.coerceIn(0f, 1f)
        _uiState.update { it.copy(studio = it.studio?.copy(split = value)) }
        if (_uiState.value.studio?.view == CompareView.SPLIT) engine.video.setComparison(studioReference, value)
    }

    fun toggleStudioSolo() {
        _uiState.update { state -> state.copy(studio = state.studio?.let { it.copy(solo = !it.solo) }) }
        syncVideo()
    }

    fun setStudioExpandedEffect(effectId: String?) = _uiState.update { it.copy(studio = it.studio?.copy(expandedEffectId = effectId)) }

    /** Zum vorherigen (−1) bzw. nächsten (+1) Bildclip wechseln; die Vorschau folgt. */
    fun studioStep(direction: Int) {
        val state = _uiState.value
        val timeline = state.project?.timeline ?: return
        val current = state.selectedVisualClips.firstOrNull() ?: return
        val next = LookStudioOps.neighbour(timeline, current.id, direction) ?: return
        studioSelectClip(next.id)
    }

    fun studioSelectClip(clipId: String) {
        val state = _uiState.value
        if (state.studio == null) return
        val timeline = state.project?.timeline ?: return
        val clip = timeline.findClip(clipId)?.takeIf(LookEdits::isVisual) ?: return
        val selection = group(timeline, clipId)
        studioTouched += selection
        lastCoalesceKey = null
        val position = studioSeek(clip)
        _uiState.update {
            it.copy(
                selectedClipIds = selection,
                studio = it.studio?.copy(expandedEffectId = null, solo = LookStudioOps.isCovered(timeline, clipId, position)),
            )
        }
        syncVideo()
    }

    /** Zurück-Taste: mit offenen Änderungen nachfragen, sonst schließen. */
    fun requestStudioClose() {
        val studio = _uiState.value.studio ?: return
        if (studio.dirty) _uiState.update { it.copy(studio = studio.copy(confirmClose = true)) } else finishStudio(apply = false)
    }

    fun dismissStudioConfirm() = _uiState.update { it.copy(studio = it.studio?.copy(confirmClose = false)) }

    /**
     * Großansicht schließen. Übernehmen: Änderungen werden gespeichert und bilden einen einzigen
     * Undo-Schritt. Abbrechen: Look und Keyframes der bearbeiteten Clips kehren auf den Stand beim
     * Öffnen zurück, der Undo-Verlauf auf den Stand davor.
     */
    fun finishStudio(apply: Boolean) {
        val state = _uiState.value
        val project = state.project ?: return
        val base = studioBase ?: return
        val ids = studioTouched.toSet()
        val changed = LookStudioOps.changed(project.timeline, base, ids)
        while (undoStack.size > studioUndoDepth) undoStack.removeLast()
        if (apply && changed) {
            pushHistory(base)
        } else {
            redoStack.clear()
            redoStack.addAll(studioRedo)
        }
        studioBase = null
        studioTouched.clear()
        studioReference = null
        lastCoalesceKey = null
        draftJob?.cancel()
        engine.video.setDraft(false)
        engine.video.setComparison(null, 0.5f)
        _uiState.update { it.copy(studio = null, activeCategory = studioReturnCategory) }
        when {
            apply && changed -> {
                commit(project)
                message("Änderungen übernommen")
            }
            changed -> {
                commit(project.copy(timeline = LookStudioOps.revert(project.timeline, base, ids)))
                message("Änderungen verworfen")
            }
            else -> {
                _uiState.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty()) }
                syncEngine(project)
            }
        }
    }

    /**
     * Regler wird bewegt: Vorschau in Entwurfsqualität. Ohne weitere Änderung schaltet sie nach
     * kurzer Zeit wieder auf volle Qualität (auch für Farbräder und Kurven ohne Loslass-Ereignis).
     */
    private fun markInteraction() {
        engine.video.setDraft(true)
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            delay(DRAFT_IDLE_MS)
            engine.video.setDraft(false)
        }
    }

    /** Regler losgelassen: gleich wieder in voller Qualität. */
    fun endLookInteraction() {
        if (_uiState.value.studio == null) return
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            delay(DRAFT_RELEASE_MS)
            engine.video.setDraft(false)
        }
    }

    /**
     * Was die Bildvorschau zeigt: normal das Projekt; im Vorschau-Editor wahlweise nur den Clip,
     * das Original oder (Vergleich) beides.
     */
    private fun videoProject(project: Project): Project {
        val state = _uiState.value
        val studio = state.studio
        if (studio == null) {
            studioReference = null
            // Maskenbearbeitung: Originalbild des Clips (Bearbeiten) bzw. Projekt mit dem Entwurf (Vorschau)
            val edit = state.maskEdit
            if (edit != null && state.panelCategory == ToolCategory.MASK && !state.playerFullscreen) {
                val shown = if (edit.preview) MaskDrafts.apply(project.timeline, edit.draft) else MaskDrafts.editView(project.timeline, edit.clipId)
                if (shown != null) return project.copy(timeline = shown)
            }
            val clip = state.motionClip
            if (state.stabCompare != StabCompare.AFTER && state.activeCategory == ToolCategory.STABILIZE && !state.playerFullscreen && clip?.stabilization != null) {
                // Vorher: derselbe Stand ohne Stabilisierung dieses Clips
                val before = MotionEdits.update(project.timeline, clip.id) { it.copy(stabilization = null) }?.let { project.copy(timeline = it) } ?: project
                if (state.stabCompare == StabCompare.BEFORE) return before
                studioReference = before
            }
            return project
        }
        val ids = state.selectedVisualClips.mapTo(mutableSetOf()) { it.id }
        val shown = if (studio.solo) project.copy(timeline = LookStudioOps.solo(project.timeline, ids)) else project
        val original = shown.copy(timeline = LookStudioOps.original(shown.timeline, ids))
        studioReference = if (studio.view == CompareView.SPLIT) original else null
        return if (studio.view == CompareView.ORIGINAL) original else shown
    }

    private fun syncVideo() {
        val project = _uiState.value.project ?: return
        engine.video.load(videoProject(project))
        engine.video.setComparison(studioReference, _uiState.value.studio?.split ?: 0.5f)
    }

    // endregion

    fun toggleSafeAreas() = _uiState.update { it.copy(showSafeAreas = !it.showSafeAreas) }

    /** Vollbild-Schnittmodus einschalten; aus dem Hochformat heraus wird ins Querformat gedreht. */
    fun enterFullscreen(forceLandscape: Boolean) =
        _uiState.update { it.copy(landscapeFullscreen = true, forceLandscape = it.forceLandscape || forceLandscape) }

    /** Vollbild verlassen: normale Ansicht, erzwungenes Querformat wird aufgehoben. */
    fun exitFullscreen() = _uiState.update { it.copy(landscapeFullscreen = false, forceLandscape = false) }

    /**
     * Vollbild-Wiedergabe öffnen: immer das fertige Ergebnis (ein Vorher/Nachher-Vergleich der
     * Stabilisierung gilt dort nicht). Position und Wiedergabe laufen unverändert weiter.
     */
    fun openPlayer() {
        if (_uiState.value.project == null || _uiState.value.studio != null) return
        _uiState.update { it.copy(playerFullscreen = true) }
        syncVideo()
    }

    /** Vollbild-Wiedergabe schließen; der Abspielkopf bleibt, wo er war. */
    fun closePlayer() {
        if (!_uiState.value.playerFullscreen) return
        _uiState.update { it.copy(playerFullscreen = false) }
        syncVideo()
    }

    /** Gerät im Hochformat: beim nächsten Drehen wieder automatisch im Vollbild-Schnittmodus. */
    fun onPortraitShown() = _uiState.update { if (it.landscapeFullscreen) it else it.copy(landscapeFullscreen = true) }

    // endregion

    // region Bearbeitung

    fun onToolSelected(tool: EditorTool) {
        when (tool) {
            EditorTool.SPLIT -> splitAtPlayhead()
            EditorTool.DELETE -> deleteSelection()
            EditorTool.RIPPLE_DELETE -> rippleDeleteSelection()
            EditorTool.COPY -> copySelection()
            EditorTool.PASTE -> pasteAtPlayhead()
            EditorTool.DUPLICATE -> duplicateSelection()
            EditorTool.TRIM_START -> trimToPlayhead(TrimEdge.START)
            EditorTool.TRIM_END -> trimToPlayhead(TrimEdge.END)
            EditorTool.NUDGE_BACK -> nudgeSelection(-1)
            EditorTool.NUDGE_FORWARD -> nudgeSelection(1)
            EditorTool.LINK -> toggleLink()
            EditorTool.DETACH_AUDIO -> unlinkSelection()
            EditorTool.POSTER -> setPosterFromPlayhead()
            EditorTool.MASK -> openMasks()
            EditorTool.SPEED -> if (_uiState.value.speedClip != null) selectCategory(ToolCategory.SPEED) else message("Wähle einen Video- oder Tonclip aus")
            EditorTool.MEDIA -> Unit // Navigation zum Medienpool übernimmt die UI.
            else -> message("„${tool.label}“ folgt in einer späteren Version")
        }
    }

    private val frameRate get() = _uiState.value.project?.settings?.frameRate ?: com.tingeltangel.videoeditor.core.model.FrameRate.FPS_30

    /** Abspielposition auf Bildgrenze gerundet. */
    private fun playheadFrame(): Long = Timecode.snapToFrame(playback.value.positionUs, frameRate)

    private fun requireSelection(): Set<String>? {
        val selection = effectiveSelection()
        if (selection.isEmpty()) {
            message("Tippe zuerst auf einen Clip, um ihn auszuwählen")
            return null
        }
        return selection
    }

    /**
     * Teilt an der Abspielposition (auf Bildgrenze gerundet): die ausgewählten Clips oder – ohne
     * Auswahl – alle Clips unter dem Abspielkopf auf nicht gesperrten Spuren.
     */
    fun splitAtPlayhead() {
        val project = _uiState.value.project ?: return
        val position = playheadFrame()
        val targets = effectiveSelection().takeIf { it.isNotEmpty() }
        val result = TimelineOps.splitAt(project.timeline, position, targets, ::newId)
        if (result === project.timeline) {
            message(if (targets == null) "Kein Clip an der Abspielposition" else "Abspielposition liegt nicht im ausgewählten Clip")
            return
        }
        applyTimeline(result)
    }

    fun deleteSelection() {
        val project = _uiState.value.project ?: return
        val selection = requireSelection() ?: return
        val result = ClipEdits.delete(project.timeline, selection) ?: return message("Clip liegt auf einer gesperrten Spur")
        applyTimeline(result)
        clearSelection()
    }

    /** Löschen und Lücke schließen: Nachfolgende Clips der betroffenen Spuren rücken auf. */
    fun rippleDeleteSelection() {
        val project = _uiState.value.project ?: return
        val selection = requireSelection() ?: return
        val result = ClipEdits.rippleDelete(project.timeline, selection) ?: return message("Clip liegt auf einer gesperrten Spur")
        applyTimeline(result)
        clearSelection()
    }

    fun copySelection() {
        val project = _uiState.value.project ?: return
        val selection = requireSelection() ?: return
        clipboard = ClipEdits.copy(project.timeline, selection)
        _uiState.update { it.copy(hasClipboard = clipboard != null) }
        message(if (selection.size == 1) "1 Clip kopiert" else "${selection.size} Clips kopiert")
    }

    /** Fügt die Zwischenablage am Abspielkopf ein und wählt die eingefügten Clips aus. */
    fun pasteAtPlayhead() {
        val project = _uiState.value.project ?: return
        val content = clipboard ?: return message("Zwischenablage ist leer – zuerst Clips kopieren")
        // Aufrunden: Steht der Abspielkopf am Ende eines Clips (oft zwischen zwei Bildern), landet
        // die Kopie dahinter statt eine Spur höher.
        val at = ClipEdits.ceilToFrame(playback.value.positionUs, frameRate)
        val result = ClipEdits.paste(project.timeline, content, at, ::newId)
            ?: return message("Kein Platz zum Einfügen – füge eine Spur hinzu")
        applyTimeline(result.timeline)
        _uiState.update { it.copy(selectedClipIds = result.newClipIds) }
    }

    fun duplicateSelection() {
        val project = _uiState.value.project ?: return
        val selection = requireSelection() ?: return
        val result = ClipEdits.duplicate(project.timeline, selection, frameRate, ::newId)
            ?: return message("Kein Platz zum Duplizieren – füge eine Spur hinzu")
        applyTimeline(result.timeline)
        _uiState.update { it.copy(selectedClipIds = result.newClipIds) }
    }

    /** Anfang bzw. Ende der ausgewählten Clips (ohne Auswahl: aller Clips) bis zum Abspielkopf trimmen. */
    fun trimToPlayhead(edge: TrimEdge) {
        val project = _uiState.value.project ?: return
        val position = playheadFrame()
        val candidates = effectiveSelection().ifEmpty {
            project.timeline.tracks.filter { !it.isLocked }.mapNotNullTo(mutableSetOf()) { it.clipAt(position)?.id }
        }
        val result = ClipEdits.trimToPosition(project.timeline, candidates, edge, position, frameRate, ClipEdits.SourceLimits.of(project))
            ?: return message("Der Abspielkopf liegt in keinem passenden Clip")
        applyTimeline(result)
    }

    /** Verschiebt die Auswahl um ganze Bilder. */
    fun nudgeSelection(frames: Int) {
        val project = _uiState.value.project ?: return
        val selection = requireSelection() ?: return
        val result = ClipEdits.nudge(project.timeline, selection, frames, frameRate)
            ?: return message("Dort ist kein Platz")
        applyTimeline(result)
    }

    /** Verknüpfte Auswahl lösen, sonst mehrere ausgewählte Clips verknüpfen. */
    fun toggleLink() {
        if (_uiState.value.selectionHasLink) unlinkSelection() else linkSelection()
    }

    fun unlinkSelection() {
        val project = _uiState.value.project ?: return
        val selection = requireSelection() ?: return
        val result = ClipEdits.unlink(project.timeline, selection) ?: return message("Die Auswahl ist nicht verknüpft")
        applyTimeline(result)
        message("Verknüpfung gelöst – Bild und Ton sind jetzt unabhängig")
    }

    fun linkSelection() {
        val project = _uiState.value.project ?: return
        val selection = requireSelection() ?: return
        val result = ClipEdits.link(project.timeline, selection, ::newId) ?: return message("Wähle mindestens zwei Clips zum Verknüpfen")
        applyTimeline(result)
        message("${selection.size} Clips verknüpft")
    }

    /** Verschiebt eine Clipgruppe zeitlich und um [trackShift] Spuren des Typs [shiftType]. */
    fun moveClips(clipIds: Set<String>, deltaUs: Long, trackShift: Int, shiftType: TrackType?): Boolean {
        val project = _uiState.value.project ?: return false
        val result = ClipEdits.moveClips(project.timeline, clipIds, deltaUs, trackShift, shiftType) ?: run {
            message("Dort ist kein Platz – Clips auf derselben Spur dürfen sich nicht überlappen")
            return false
        }
        applyTimeline(result)
        return true
    }

    /** Trimmt [edge] der Clips um [deltaUs] (begrenzt durch Nachbarn und Quelldatei, framegenau). */
    fun trimClips(clipIds: Set<String>, edge: TrimEdge, deltaUs: Long): Boolean {
        val project = _uiState.value.project ?: return false
        val result = ClipEdits.trim(project.timeline, clipIds, edge, deltaUs, frameRate, ClipEdits.SourceLimits.of(project))
            ?: return false
        applyTimeline(result.timeline)
        return true
    }

    fun toggleTrackMuted(trackId: String) = updateTrack(trackId) { it.copy(isMuted = !it.isMuted) }

    fun toggleTrackLocked(trackId: String) = updateTrack(trackId) { it.copy(isLocked = !it.isLocked) }

    fun toggleTrackVisible(trackId: String) = updateTrack(trackId) { it.copy(isVisible = !it.isVisible) }

    fun toggleTrackSolo(trackId: String) = updateTrack(trackId) { it.copy(isSolo = !it.isSolo) }

    fun setTrackVolume(trackId: String, volume: Float) {
        val project = _uiState.value.project ?: return
        applyTimeline(AudioEdits.setTrackVolume(project.timeline, trackId, volume), coalesce = "volume:$trackId")
    }

    // region Audio

    /** Ausgewählte Audioclips (bei verknüpfter Auswahl auch der Ton eines ausgewählten Videos). */
    fun selectedAudioClips(): List<Clip> {
        val timeline = _uiState.value.project?.timeline ?: return emptyList()
        return effectiveSelection().mapNotNull { timeline.findClip(it) }.filter { it.type == MediaType.AUDIO }.sortedBy { it.startUs }
    }

    private fun audioSelectionOrMessage(): Set<String>? {
        val ids = selectedAudioClips().mapTo(mutableSetOf()) { it.id }
        if (ids.isEmpty()) message("Wähle einen Audioclip aus")
        return ids.ifEmpty { null }
    }

    fun setClipGain(gainDb: Float) {
        val project = _uiState.value.project ?: return
        val ids = audioSelectionOrMessage() ?: return
        AudioEdits.setClipGain(project.timeline, ids, gainDb)?.let { applyTimeline(it, coalesce = "gain:$ids") }
    }

    fun setFadeIn(us: Long) {
        setFades(audioSelectionOrMessage() ?: return, us, null, coalesce = true)
    }

    fun setFadeOut(us: Long) {
        setFades(audioSelectionOrMessage() ?: return, null, us, coalesce = true)
    }

    /** Fades setzen (null = unverändert), auf Bildgrenzen gerundet. */
    fun setFades(clipIds: Set<String>, fadeInUs: Long?, fadeOutUs: Long?, coalesce: Boolean = false) {
        val project = _uiState.value.project ?: return
        val result = AudioEdits.setFades(
            project.timeline,
            clipIds,
            fadeInUs?.let { Timecode.snapToFrame(it.coerceAtLeast(0L), frameRate) },
            fadeOutUs?.let { Timecode.snapToFrame(it.coerceAtLeast(0L), frameRate) },
        ) ?: return
        applyTimeline(result, coalesce = if (coalesce) "fade:${fadeInUs != null}:$clipIds" else null)
    }

    private val keyframeTolerance get() = frameRate.frameDurationUs / 2

    /** Audioclip der Auswahl unter dem Abspielkopf. */
    private fun audioClipAtPlayhead(): Clip? {
        val position = playback.value.positionUs
        return selectedAudioClips().firstOrNull { position >= it.startUs && position <= it.endUs }
    }

    /** Keyframe an der Abspielposition setzen (Wert = aktueller Pegel der Hüllkurve). */
    fun addKeyframe() {
        val project = _uiState.value.project ?: return
        val clip = audioClipAtPlayhead() ?: return message("Der Abspielkopf liegt in keinem ausgewählten Audioclip")
        val position = playheadFrame()
        AudioEdits.addKeyframe(project.timeline, clip.id, position, toleranceUs = keyframeTolerance)?.let { applyTimeline(it) }
    }

    fun removeKeyframe() {
        val project = _uiState.value.project ?: return
        val clip = audioClipAtPlayhead() ?: return
        val key = AudioEdits.keyframeAt(clip, playback.value.positionUs, keyframeTolerance) ?: return message("Kein Keyframe an dieser Position")
        AudioEdits.removeKeyframe(project.timeline, clip.id, key)?.let { applyTimeline(it) }
    }

    fun setKeyframeGain(gainDb: Float) {
        val project = _uiState.value.project ?: return
        val clip = audioClipAtPlayhead() ?: return
        val key = AudioEdits.keyframeAt(clip, playback.value.positionUs, keyframeTolerance) ?: return
        AudioEdits.setKeyframeGain(project.timeline, clip.id, key, gainDb)?.let { applyTimeline(it, coalesce = "keyframe:${clip.id}:${key.sourceUs}") }
    }

    /** Zum vorherigen (−1) oder nächsten (+1) Keyframe der ausgewählten Audioclips springen. */
    fun jumpKeyframe(direction: Int) {
        val position = playback.value.positionUs
        val tolerance = keyframeTolerance
        val positions = selectedAudioClips().flatMap { AudioEdits.keyframePositions(it) }.sorted()
        val target = if (direction > 0) positions.firstOrNull { it > position + tolerance } else positions.lastOrNull { it < position - tolerance }
        if (target != null) engine.playback.seekTo(target) else message("Kein weiterer Keyframe")
    }

    // region Keyframes (alle Eigenschaften)

    private var keyframeClipboard: KeyframeClipboard? = null
    private var keyframeDragOrigin: Timeline? = null
    private var keyframeDragRefs: Set<KeyframeRef> = emptySet()
    private var keyframeDragAnchorUs = 0L
    private var keyframeDragId = 0

    /** Clip und Eigenschaft einer Keyframe-Spur, wenn sie zur aktuellen Auswahl gehört. */
    private fun lane(key: LaneKey?): Pair<Clip, AnimTarget>? {
        val clips = _uiState.value.keyframeClips
        if (key != null) {
            val clip = clips.firstOrNull { it.id == key.clipId }
            val target = AnimTarget.of(key.targetKey)
            if (clip != null && target != null && KeyframeEdits.supports(clip, target)) return clip to target
        }
        val first = clips.firstOrNull() ?: return null
        return KeyframeEdits.targets(first).firstOrNull()?.let { first to it }
    }

    fun selectKeyframeLane(key: LaneKey) = _uiState.update { it.copy(activeLane = key) }

    /** Keyframe auswählen ([additive]: zur Auswahl hinzufügen/entfernen) und den Abspielkopf daraufsetzen. */
    fun selectKeyframe(ref: KeyframeRef?, additive: Boolean) {
        if (ref == null) {
            _uiState.update { it.copy(selectedKeyframes = emptySet()) }
            return
        }
        val clip = _uiState.value.project?.timeline?.findClip(ref.clipId) ?: return
        _uiState.update { state ->
            val selection = when {
                !additive -> setOf(ref)
                ref in state.selectedKeyframes -> state.selectedKeyframes - ref
                else -> state.selectedKeyframes + ref
            }
            state.copy(selectedKeyframes = selection, activeLane = LaneKey(ref.clipId, ref.targetKey))
        }
        engine.playback.seekTo(clip.timelineAt(ref.sourceUs).coerceIn(clip.startUs, clip.endUs))
    }

    /** Keyframe der Eigenschaft am Abspielkopf setzen bzw. – wenn dort einer ist – entfernen. */
    fun toggleKeyframe(key: LaneKey?) {
        val project = _uiState.value.project ?: return
        val (clip, target) = lane(key ?: _uiState.value.activeLane) ?: return message("Wähle zuerst einen Clip aus")
        val position = playheadFrame()
        if (position < clip.startUs || position > clip.endUs) return message("Der Abspielkopf liegt nicht in „${clip.name}“")
        val laneKey = LaneKey(clip.id, target.key)
        val existing = KeyframeEdits.keyAt(clip, target, position, keyframeTolerance)
        if (existing != null) {
            val result = KeyframeEdits.remove(project.timeline, clip.id, target, setOf(existing.sourceUs)) ?: return lockedMessage()
            applyTimeline(result)
            _uiState.update { it.copy(activeLane = laneKey) }
        } else {
            val result = KeyframeEdits.addAt(project.timeline, clip.id, target, position, keyframeTolerance) ?: return lockedMessage()
            applyTimeline(result)
            _uiState.update { it.copy(activeLane = laneKey, selectedKeyframes = setOf(KeyframeRef(clip.id, target.key, clip.sourceAt(position)))) }
        }
    }

    /**
     * Wert einer Eigenschaft am Abspielkopf (Regler im Keyframe-Editor). Animierte Eigenschaften
     * bekommen dort einen Keyframe (neu oder geändert); bei nicht animierter Transformation ändert
     * sich der feste Wert, Effektintensität und Lautstärke beginnen eine Animation.
     */
    fun setKeyframedValue(key: LaneKey, value: Float, valueY: Float?) {
        val project = _uiState.value.project ?: return
        val (clip, target) = lane(key) ?: return
        val position = playheadFrame()
        val transformParams = KeyframeUi.transformParams(target.property)
        val result = (if (target.property.isMask) {
            // Masken: fest oder als Keyframe (wenn animiert) – wie beim Ziehen in der Vorschau
            if (position < clip.startUs || position > clip.endUs) return message("Der Abspielkopf liegt nicht in „${clip.name}“")
            MaskEdits.edit(project.timeline, clip.id, target.maskId ?: return, clip.sourceAt(position), keyframeTolerance) { it.withValue(target.property, value, valueY) }
        } else if (!clip.isAnimated(target) && transformParams.isNotEmpty()) {
            var t: Timeline? = project.timeline
            t = LookEdits.setTransform(t!!, setOf(clip.id), transformParams[0], value * target.property.displayFactor) ?: t
            if (valueY != null && transformParams.size > 1) t = LookEdits.setTransform(t!!, setOf(clip.id), transformParams[1], valueY * target.property.displayFactor) ?: t
            t.takeIf { it != project.timeline }
        } else {
            if (position < clip.startUs || position > clip.endUs) return message("Der Abspielkopf liegt nicht in „${clip.name}“")
            val source = clip.sourceAt(position)
            val y = valueY ?: if (target.property.isTwoDimensional) clip.valueAt(target, source, y = true) else 0f
            KeyframeEdits.setKey(project.timeline, clip.id, target, source, value, y, toleranceUs = keyframeTolerance)
        }) ?: return
        applyTimeline(result, coalesce = "kfset:$key:$position")
        _uiState.update { it.copy(activeLane = key) }
    }

    /** Beginn eines Zugs an einem Keyframe: ist er ausgewählt, wandert die ganze Auswahl mit. */
    fun beginKeyframeDrag(ref: KeyframeRef) {
        val state = _uiState.value
        val timeline = state.project?.timeline ?: return
        val refs = if (ref in state.selectedKeyframes) state.selectedKeyframes else setOf(ref)
        keyframeDragOrigin = timeline
        keyframeDragRefs = refs
        // Timeline-Position des gegriffenen Keyframes: auf sie wird beim Ziehen eingerastet
        keyframeDragAnchorUs = timeline.findClip(ref.clipId)?.timelineAt(ref.sourceUs) ?: 0L
        keyframeDragId++
        _uiState.update { it.copy(selectedKeyframes = refs, activeLane = LaneKey(ref.clipId, ref.targetKey)) }
    }

    /** Zug um [deltaUs] seit Beginn: der gegriffene Keyframe rastet auf den nächsten Bildanfang. */
    fun dragKeyframes(deltaUs: Long) {
        val origin = keyframeDragOrigin ?: return
        val target = Timecode.snapToFrame((keyframeDragAnchorUs + deltaUs + frameRate.frameDurationUs / 2).coerceAtLeast(0L), frameRate)
        val result = KeyframeEdits.move(origin, keyframeDragRefs, target - keyframeDragAnchorUs, keyframeTolerance) ?: return
        applyTimeline(result.timeline, coalesce = "kfdrag:$keyframeDragId")
        _uiState.update { it.copy(selectedKeyframes = result.moved) }
    }

    fun endKeyframeDrag() {
        keyframeDragOrigin = null
        keyframeDragRefs = emptySet()
    }

    /** Wert eines Keyframes direkt ändern (senkrechter Zug in der Kurvenansicht). */
    fun setKeyframeValue(ref: KeyframeRef, value: Float) {
        val project = _uiState.value.project ?: return
        KeyframeEdits.setValue(project.timeline, ref, value)?.let { applyTimeline(it, coalesce = "kfval:$ref") }
    }

    /** Keyframes, auf die sich Verlauf/Löschen beziehen: Auswahl, sonst der Keyframe am Abspielkopf. */
    private fun keyframeTargets(): Set<KeyframeRef> {
        val state = _uiState.value
        if (state.selectedKeyframes.isNotEmpty()) return state.selectedKeyframes
        val (clip, target) = lane(state.activeLane) ?: return emptySet()
        val key = KeyframeEdits.keyAt(clip, target, playheadFrame(), keyframeTolerance) ?: return emptySet()
        return setOf(KeyframeRef(clip.id, target.key, key.sourceUs))
    }

    fun setKeyframeEasing(easing: Easing) {
        val project = _uiState.value.project ?: return
        val refs = keyframeTargets()
        if (refs.isEmpty()) return message("Wähle einen Keyframe aus – der Verlauf gilt bis zum nächsten Keyframe")
        KeyframeEdits.setEasing(project.timeline, refs, easing)?.let { applyTimeline(it) }
    }

    fun deleteKeyframes() {
        val project = _uiState.value.project ?: return
        val refs = keyframeTargets()
        if (refs.isEmpty()) return message("Kein Keyframe ausgewählt")
        val result = KeyframeEdits.removeRefs(project.timeline, refs) ?: return lockedMessage()
        applyTimeline(result)
        _uiState.update { it.copy(selectedKeyframes = emptySet()) }
        message(if (refs.size == 1) "Keyframe gelöscht" else "${refs.size} Keyframes gelöscht")
    }

    /** Ausgewählte Keyframes kopieren (ohne Auswahl: alle der aktiven Eigenschaft). */
    fun copyKeyframes() {
        val state = _uiState.value
        val timeline = state.project?.timeline ?: return
        val refs = state.selectedKeyframes.ifEmpty {
            val (clip, target) = lane(state.activeLane) ?: return
            clip.keys(target).mapTo(mutableSetOf()) { KeyframeRef(clip.id, target.key, it.sourceUs) }
        }
        val board = KeyframeEdits.copy(timeline, refs)
        if (board.isEmpty) return message("Keine Keyframes zum Kopieren")
        keyframeClipboard = board
        _uiState.update { it.copy(hasKeyframeClipboard = true) }
        message(if (board.entries.size == 1) "1 Keyframe kopiert" else "${board.entries.size} Keyframes kopiert")
    }

    /** Kopierte Keyframes ab dem Abspielkopf in die ausgewählten Clips einfügen. */
    fun pasteKeyframes() {
        val state = _uiState.value
        val timeline = state.project?.timeline ?: return
        val board = keyframeClipboard ?: return message("Zuerst Keyframes kopieren")
        val clips = state.keyframeClips.map { it.id }
        if (clips.isEmpty()) return message("Wähle einen Clip aus, in den eingefügt wird")
        val (result, pasted) = KeyframeEdits.paste(timeline, clips, board, playheadFrame(), keyframeTolerance)
            ?: return message("Die Keyframes passen an dieser Stelle in keinen ausgewählten Clip")
        applyTimeline(result)
        _uiState.update { it.copy(selectedKeyframes = pasted) }
        message(if (pasted.size == 1) "1 Keyframe eingefügt" else "${pasted.size} Keyframes eingefügt")
    }

    /** Zum vorherigen (−1) oder nächsten (+1) Keyframe der Clips im Keyframe-Editor springen. */
    fun jumpToAnyKeyframe(direction: Int) {
        val position = playback.value.positionUs
        val positions = _uiState.value.keyframeClips.flatMap { KeyframeEdits.positions(it) }.distinct().sorted()
        val target = if (direction > 0) positions.firstOrNull { it > position + keyframeTolerance } else positions.lastOrNull { it < position - keyframeTolerance }
        if (target != null) engine.playback.seekTo(target) else message("Kein weiterer Keyframe")
    }

    private fun lockedMessage() = message("Die Spur ist gesperrt")

    // endregion

    fun setTrackPan(trackId: String, pan: Float) {
        val project = _uiState.value.project ?: return
        applyTimeline(AudioEdits.setTrackPan(project.timeline, trackId, pan), coalesce = "pan:$trackId")
    }

    fun setMasterGain(gainDb: Float) {
        val project = _uiState.value.project ?: return
        applyTimeline(AudioEdits.setMaster(project.timeline) { it.copy(gainDb = gainDb) }, coalesce = "master")
    }

    fun toggleMasterMute() {
        val project = _uiState.value.project ?: return
        applyTimeline(AudioEdits.setMaster(project.timeline) { it.copy(isMuted = !it.isMuted) })
    }

    fun toggleLimiter() {
        val project = _uiState.value.project ?: return
        applyTimeline(AudioEdits.setMaster(project.timeline) { it.copy(limiter = !it.limiter) })
    }

    // endregion

    fun addTrack(type: TrackType) {
        val project = _uiState.value.project ?: return
        val result = TimelineOps.addTrack(project.timeline, type)
        applyTimeline(result)
        val added = result.tracks.first { track -> project.timeline.track(track.id) == null }
        message("Spur ${added.name} hinzugefügt")
    }

    fun removeTrack(trackId: String) {
        val project = _uiState.value.project ?: return
        if (!TimelineOps.canRemoveTrack(project.timeline, trackId)) {
            message("Die letzte Spur eines Typs und gesperrte Spuren können nicht gelöscht werden")
            return
        }
        applyTimeline(TimelineOps.removeTrack(project.timeline, trackId))
    }

    /** Verschiebt einen Clip samt Partnern (Zeit und Spur); ungültige Ziele werden abgelehnt. */
    fun moveClip(clipId: String, targetTrackId: String, newStartUs: Long): Boolean {
        val project = _uiState.value.project ?: return false
        val result = TimelineOps.moveClip(project.timeline, clipId, targetTrackId, newStartUs) ?: run {
            message("Dort ist kein Platz – Clips auf derselben Spur dürfen sich nicht überlappen")
            return false
        }
        applyTimeline(result)
        return true
    }

    suspend fun filmstrip(asset: MediaAsset, frames: Int, heightPx: Int): Filmstrip? =
        media.thumbnails.filmstrip(asset, frames, heightPx)

    suspend fun waveform(asset: MediaAsset): Waveform? = media.waveforms.waveform(asset)

    fun undo() {
        // Während der Maskenbearbeitung: Schritte des Entwurfs (das Projekt ändert sich erst beim Übernehmen)
        if (undoMaskDraft(redo = false)) return
        lastCoalesceKey = null
        val project = _uiState.value.project ?: return
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(project.timeline)
        commit(project.copy(timeline = previous))
    }

    fun redo() {
        if (undoMaskDraft(redo = true)) return
        lastCoalesceKey = null
        val project = _uiState.value.project ?: return
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(project.timeline)
        commit(project.copy(timeline = next))
    }


    // region Werkzeugleiste und Tempo

    /** Eintrag der Werkzeugleiste antippen: Bedienfeld öffnen bzw. schließen oder Aktion ausführen. */
    fun onToolbar(item: ToolbarItem) {
        val state = _uiState.value
        when (item) {
            ToolbarItem.TEXT_NEW -> addText()
            ToolbarItem.TEXT_FOR_CLIP -> addTextForClip()
            ToolbarItem.DELETE -> if (state.hasSelection) deleteSelection() else deleteAtPlayhead()
            ToolbarItem.SPLIT -> splitAtPlayhead()
            ToolbarItem.PASTE -> pasteAtPlayhead()
            ToolbarItem.POSTER -> setPosterFromPlayhead()
            ToolbarItem.MEDIA, ToolbarItem.IMPORT -> Unit // Navigation übernimmt die Oberfläche
            else -> {
                val category = item.category ?: return
                val open = state.panelCategory == category && (item.audioTab == null || item.audioTab == state.audioTab)
                if (open) {
                    selectCategory(ToolCategory.EDIT)
                } else {
                    item.audioTab?.let { tab -> _uiState.update { it.copy(audioTab = tab) } }
                    selectCategory(category)
                }
            }
        }
    }

    /**
     * Text zum ausgewählten Videoclip: beginnt am Abspielkopf (liegt er nicht im Clip, am Clipanfang)
     * und läuft bis zum Clipende, höchstens [TEXT_FOR_CLIP_MAX_US].
     */
    fun addTextForClip() {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.selectedVisualClips.firstOrNull() ?: return addText()
        val position = playheadFrame()
        val start = if (position >= clip.startUs && position < clip.endUs - frameRate.frameDurationUs) position else clip.startUs
        val duration = (clip.endUs - start).coerceIn(frameRate.frameDurationUs, TEXT_FOR_CLIP_MAX_US)
        val (timeline, id) = TextEdits.addText(project.timeline, "Text", start, durationUs = duration, newId = ::newId)
        applyTimeline(timeline)
        _uiState.update { it.copy(selectedClipIds = setOf(id), activeCategory = ToolCategory.TEXT, textTab = TextTab.TEXT, textFocusRequest = it.textFocusRequest + 1) }
        if (position != start) engine.playback.seekTo(start)
    }

    /** „Löschen“ ohne Auswahl: der sichtbare Clip am Abspielkopf (oberste Videospur, sonst Ton) samt Verknüpfung. */
    fun deleteAtPlayhead() {
        val project = _uiState.value.project ?: return
        val position = playheadFrame()
        val timeline = project.timeline
        val clip = timeline.topVisibleVideoClipAt(position)
            ?: timeline.audioTracks.firstNotNullOfOrNull { it.clipAt(position) }
            ?: return message("Am Abspielkopf liegt kein Clip")
        val ids = ClipEdits.expandLinks(timeline, setOf(clip.id))
        val result = ClipEdits.delete(timeline, ids) ?: return message("Clip liegt auf einer gesperrten Spur")
        applyTimeline(result)
        message("„${clip.name}“ gelöscht")
    }

    /** Tempo der Auswahl (mit verknüpftem Bild bzw. Ton) setzen. */
    fun setSpeed(speed: Float) {
        val project = _uiState.value.project ?: return
        val ids = effectiveSelection().filterTo(mutableSetOf()) { id -> project.timeline.findClip(id)?.let(SpeedEdits::supports) == true }
        if (ids.isEmpty()) return message("Wähle einen Video- oder Tonclip aus")
        val result = SpeedEdits.setSpeed(project.timeline, ids, speed, frameRate) ?: run {
            val current = _uiState.value.speedClip?.speed
            when {
                project.timeline.tracks.any { t -> t.isLocked && t.clips.any { it.id in ids } } -> lockedMessage()
                current != null && !SpeedEdits.same(current, speed.coerceIn(SpeedEdits.MIN_SPEED, SpeedEdits.MAX_SPEED)) ->
                    message("Tempo nicht änderbar: verknüpfte Clips würden sich überlappen oder eine Spur ist gesperrt")
            }
            return
        }
        applyTimeline(result, coalesce = "speed:$ids")
    }

    fun setPreservePitch(preserve: Boolean) {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.speedClip ?: return
        val ids = effectiveSelection().filterTo(mutableSetOf()) { id -> project.timeline.findClip(id)?.let(SpeedEdits::supports) == true }
        SpeedEdits.setSpeed(project.timeline, ids, clip.speed, frameRate, preservePitch = preserve)?.let { applyTimeline(it) }
    }

    /** KI-Frame-Interpolation der ausgewählten Videoclips ein- oder ausschalten (Tempo und Ton bleiben). */
    fun setInterpolation(enabled: Boolean) {
        val project = _uiState.value.project ?: return
        val ids = effectiveSelection()
        val result = SpeedEdits.setInterpolation(project.timeline, ids, enabled)
        if (result == null) {
            if (project.timeline.tracks.any { t -> t.isLocked && t.clips.any { it.id in ids } }) lockedMessage()
            return
        }
        applyTimeline(result)
        if (enabled && (_uiState.value.speedClip?.speed ?: 1f) >= 1f) message("KI-Zwischenbilder wirken bei Zeitlupe (unter 100 %)")
    }

    // endregion

    // region Stabilisierung

    private fun motionClipOrMessage(): Clip? = _uiState.value.motionClip ?: run {
        message("Wähle zuerst einen Videoclip aus")
        null
    }

    /** Einstellungen ändern (legt die Stabilisierung an); ohne Analyse startet sie automatisch. */
    fun setStabilization(coalesce: String? = null, change: (Stabilization) -> Stabilization) {
        val project = _uiState.value.project ?: return
        val clip = motionClipOrMessage() ?: return
        val result = MotionEdits.setStabilization(project.timeline, clip.id, change) ?: run {
            if (project.timeline.trackOf(clip.id)?.isLocked == true) lockedMessage()
            return
        }
        applyTimeline(result, coalesce = coalesce?.let { "stab:${clip.id}:$it" })
        val updated = result.findClip(clip.id)?.stabilization
        if (updated != null && updated.strength > 0f && !analysisCovers(result.findClip(clip.id)!!)) analyzeStabilization()
    }

    private fun analysisCovers(clip: Clip): Boolean =
        clip.stabilization?.analysis?.covers(clip.sourceInUs, clip.sourceInUs + clip.sourceDurationUs) == true

    /** Kamerabewegung (neu) messen – im Hintergrund, die Bearbeitung bleibt möglich. */
    fun analyzeStabilization() {
        val project = _uiState.value.project ?: return
        val clip = motionClipOrMessage() ?: return
        val running = motionState.value
        if (running is MotionState.Running && running.task == MotionTask.Stabilize(clip.id)) return
        engine.motion.stabilize(project, clip.id) { analysis -> applyAnalysis(clip.id, analysis) }
    }

    /** Messergebnis übernehmen (ohne eigenen Rückgängig-Schritt: es ist Teil der Einstellung). */
    private fun applyAnalysis(clipId: String, analysis: MotionAnalysis) {
        val project = _uiState.value.project ?: return
        val result = MotionEdits.update(project.timeline, clipId) { c ->
            c.copy(stabilization = (c.stabilization ?: Stabilization()).copy(analysis = analysis))
        } ?: return
        commit(project.copy(timeline = result))
    }

    fun removeStabilization() {
        val project = _uiState.value.project ?: return
        val clip = motionClipOrMessage() ?: return
        if (motionState.value.let { it is MotionState.Running && it.task.clipId == clip.id }) engine.motion.stop()
        MotionEdits.removeStabilization(project.timeline, clip.id)?.let { applyTimeline(it) }
        setStabCompare(StabCompare.AFTER)
    }

    fun setStabCompare(mode: StabCompare) {
        _uiState.update { it.copy(stabCompare = mode) }
        syncVideo()
    }

    // endregion

    // region Motion Tracking

    fun selectTrack(id: String) = _uiState.update { it.copy(selectedTrackId = id) }

    /** Quellzeit des Clips am Abspielkopf (außerhalb: nächster Rand). */
    private fun sourceAtPlayhead(clip: Clip): Long {
        val t = playheadFrame().coerceIn(clip.startUs, clip.endUs - 1)
        return clip.sourceAt(t)
    }

    /** Neuen Tracking-Bereich am Abspielkopf anlegen (Bildmitte, danach im Bild verschieben). */
    fun addTrack(mode: TrackingMode) {
        val project = _uiState.value.project ?: return
        val clip = motionClipOrMessage() ?: return
        val aspect = project.asset(clip.assetId)?.aspectRatio ?: project.settings.resolution.aspectRatio
        val track = MotionTrack(
            id = newId(), name = MotionEdits.nextName(clip, mode), mode = mode,
            refUs = sourceAtPlayhead(clip), refQuad = TrackEdits.defaultQuad(mode, aspect).toList(), aspect = aspect,
        )
        val result = MotionEdits.addTrack(project.timeline, clip.id, track) ?: return lockedMessage()
        applyTimeline(result)
        _uiState.update { it.copy(selectedTrackId = track.id) }
        if (playheadFrame() !in clip.startUs until clip.endUs) seekTo(clip.startUs)
        // Kein Hinweis-Banner: es läge über dem Vorschaubild, in dem der Bereich gleich gezogen wird
        // (der Hinweis steht im Bedienfeld)
    }

    /**
     * Bereich am Abspielkopf setzen: ohne Ergebnisse wird der markierte Bereich verschoben, sonst
     * ist es eine manuelle Korrektur (Ausgangspunkt für erneutes Tracking).
     */
    fun setTrackQuad(quad: FloatArray, coalesce: String?) {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.motionClip ?: return
        val track = _uiState.value.selectedTrack ?: return
        if (motionState.value is MotionState.Running) engine.motion.stop()
        val at = sourceAtPlayhead(clip)
        val result = MotionEdits.updateTrack(project.timeline, clip.id, track.id) { t ->
            if (t.frameCount == 0) t.copy(refUs = at, refQuad = quad.toList()) else TrackEdits.correct(t, at, quad)
        } ?: return
        applyTimeline(result, coalesce = coalesce?.let { "trackquad:${track.id}:$it" })
    }

    fun setTrackSearchRadius(radius: Float) {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.motionClip ?: return
        val track = _uiState.value.selectedTrack ?: return
        MotionEdits.updateTrack(project.timeline, clip.id, track.id) { it.copy(searchRadius = radius.coerceIn(0.01f, 0.2f)) }
            ?.let { applyTimeline(it, coalesce = "trackradius:${track.id}") }
    }

    private var trackingDirection = true

    /**
     * Verfolgen ab dem Abspielkopf (vorwärts bis zum Clipende bzw. rückwärts bis zum Anfang).
     * Ergebnisse jenseits des Startpunkts werden ersetzt; die Vorschau läuft mit.
     */
    fun startTracking(forward: Boolean) {
        val project = _uiState.value.project ?: return
        val clip = motionClipOrMessage() ?: return
        val track = _uiState.value.selectedTrack ?: return message("Lege zuerst einen Tracking-Bereich an")
        if (project.timeline.trackOf(clip.id)?.isLocked == true) return lockedMessage()
        val start = sourceAtPlayhead(clip)
        val startQuad = if (track.frameCount == 0) track.refQuad.toFloatArray() else track.quadAt(start)
        // Referenzansicht: zuletzt von Hand gesetzter Bereich, der dem Start am nächsten liegt
        val keys = buildList {
            add(track.refUs to track.refQuad.toFloatArray())
            val times = com.tingeltangel.videoeditor.core.model.Packed.ints(track.times)
            val flags = com.tingeltangel.videoeditor.core.model.Packed.ints(track.flags)
            for (i in times.indices) if (flags.getOrElse(i) { 1 } == MotionTrack.FLAG_MANUAL) add(times[i].toLong() to track.quadAt(times[i].toLong()))
        }
        val template = keys.minByOrNull { kotlin.math.abs(it.first - start) }!!
        val limit = if (forward) clip.sourceInUs + clip.sourceDurationUs else clip.sourceInUs
        // Ein Rückgängig-Schritt für den ganzen Lauf
        pushHistory(project.timeline)
        val cleared = MotionEdits.updateTrack(project.timeline, clip.id, track.id) { TrackEdits.clearBeyond(if (it.frameCount == 0) it.copy(refUs = start) else it, start, forward) }
        if (cleared != null) commit(project.copy(timeline = cleared))
        trackingDirection = forward
        engine.motion.track(
            TrackRequest(
                project = _uiState.value.project ?: project, clipId = clip.id, trackId = track.id, mode = track.mode, forward = forward,
                startUs = start, startQuad = startQuad, templateUs = template.first, templateQuad = template.second, limitUs = limit,
            ),
        ) { frames -> applyTrackFrames(clip.id, track.id, frames) }
    }

    /** Laufende Ergebnisse übernehmen (ohne weitere Rückgängig-Schritte) und den Abspielkopf mitführen. */
    private fun applyTrackFrames(clipId: String, trackId: String, frames: Map<Long, Pair<FloatArray, Int>>) {
        val project = _uiState.value.project ?: return
        val result = MotionEdits.updateTrack(project.timeline, clipId, trackId) { TrackEdits.merge(it, frames) } ?: return
        commit(project.copy(timeline = result))
        val clip = result.findClip(clipId) ?: return
        val last = if (trackingDirection) frames.keys.max() else frames.keys.min()
        val timelineUs = clip.startUs + clip.timelineOffset(last - clip.sourceInUs)
        if (!playback.value.isPlaying) seekTo(timelineUs.coerceIn(clip.startUs, clip.endUs - 1))
    }

    fun stopTracking() = engine.motion.stop()

    /** Fortsetzen in der zuletzt gewählten Richtung ab dem Abspielkopf (nach Pause oder Korrektur). */
    fun resumeTracking() = startTracking(trackingDirection)

    fun resetTrack() {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.motionClip ?: return
        val track = _uiState.value.selectedTrack ?: return
        engine.motion.stop()
        MotionEdits.updateTrack(project.timeline, clip.id, track.id) { TrackEdits.reset(it) }?.let { applyTimeline(it) }
    }

    fun deleteTrack() {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.motionClip ?: return
        val track = _uiState.value.selectedTrack ?: return
        engine.motion.stop()
        val linked = MotionEdits.linkedElements(project.timeline, clip.id, track.id).size
        MotionEdits.removeTrack(project.timeline, clip.id, track.id)?.let { applyTimeline(it) }
        _uiState.update { it.copy(selectedTrackId = null) }
        message("„${track.name}“ gelöscht" + if (linked > 0) " – $linked Kopplung(en) gelöst" else "")
    }

    /** Ergebnis als neues Tracking kopieren (z. B. um eine Variante zu verfolgen). */
    fun duplicateTrack() {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.motionClip ?: return
        val track = _uiState.value.selectedTrack ?: return
        val copy = track.copy(id = newId(), name = MotionEdits.nextName(clip, track.mode))
        MotionEdits.addTrack(project.timeline, clip.id, copy)?.let { applyTimeline(it) }
        _uiState.update { it.copy(selectedTrackId = copy.id) }
    }

    // endregion

    // region Kopplung an Tracking

    /** Ausgewähltes Element (Text, Bild, Video) an ein Tracking koppeln – Anker ist der Abspielkopf. */
    fun linkToTrack(clipId: String, trackId: String, follow: TrackFollow) {
        val project = _uiState.value.project ?: return
        val element = _uiState.value.linkElement ?: return message("Wähle einen Text, ein Bild oder ein Video aus")
        val target = project.timeline.findClip(clipId) ?: return
        val track = target.motionTracks.firstOrNull { it.id == trackId } ?: return
        if (track.frameCount == 0) message("„${track.name}“ ist noch nicht verfolgt – das Element folgt, sobald Ergebnisse da sind")
        val anchor = sourceAtPlayhead(target)
        val result = MotionEdits.link(project.timeline, element.id, TrackLink(clipId, trackId, anchor, follow)) ?: return lockedMessage()
        applyTimeline(result)
        message("An „${track.name}“ gekoppelt – Lage zum jetzigen Bild bleibt, danach folgt es der Bewegung")
    }

    fun setLinkFollow(follow: TrackFollow) = updateLink { it.copy(follow = follow) }

    fun setLinkOcclusion(enabled: Boolean) = updateLink { it.copy(occlusion = enabled) }

    /** Anker neu setzen: die jetzige Lage des Elements gilt ab dem Bild am Abspielkopf. */
    fun reanchorLink() {
        val project = _uiState.value.project ?: return
        val link = _uiState.value.linkElement?.trackLink ?: return
        val target = project.timeline.findClip(link.clipId) ?: return
        updateLink { it.copy(anchorUs = sourceAtPlayhead(target)) }
    }

    fun unlink() {
        val project = _uiState.value.project ?: return
        val element = _uiState.value.linkElement ?: return
        MotionEdits.link(project.timeline, element.id, null)?.let { applyTimeline(it) }
    }

    private fun updateLink(change: (TrackLink) -> TrackLink) {
        val project = _uiState.value.project ?: return
        val element = _uiState.value.linkElement ?: return
        val link = element.trackLink ?: return
        MotionEdits.link(project.timeline, element.id, change(link))?.let { applyTimeline(it) }
    }

    // endregion

    // region Masken

    /** Bedienfeld „Maske“ öffnen (braucht einen ausgewählten Video- oder Bildclip). */
    fun openMasks() {
        if (_uiState.value.maskClip == null) return message("Wähle zuerst einen Video- oder Bildclip aus")
        selectCategory(ToolCategory.MASK)
    }

    private fun maskClipOrMessage(): Clip? = _uiState.value.maskClip ?: run {
        message("Wähle zuerst einen Video- oder Bildclip aus")
        null
    }

    /** Neue Maske in der Bildmitte; Freihand startet gleich mit dem Pinsel. */
    fun addMask(shape: MaskShape) {
        val project = _uiState.value.project ?: return
        val clip = maskClipOrMessage() ?: return
        if (clip.look.masks.size >= ClipMask.MAX_MASKS) return message("Höchstens ${ClipMask.MAX_MASKS} Masken je Clip")
        val aspect = project.asset(clip.assetId)?.aspectRatio ?: project.settings.resolution.aspectRatio
        val mask = MaskEdits.create(shape, "mask-" + newId().take(8), aspect, clip.look.masks)
        val result = MaskEdits.add(maskTimeline(clip) ?: return, clip.id, mask) ?: return lockedMessage()
        applyMaskDraft(result)
        _uiState.update {
            it.copy(
                selectedMaskId = mask.id,
                selectedMaskPoint = null,
                maskTool = if (shape.isFreehand) MaskTool.BRUSH else MaskTool.MOVE,
                maskTab = if (shape.isFreehand) MaskTab.BRUSH else MaskTab.SHAPE,
            )
        }
        // Ohne Abspielkopf im Clip sieht man die Maske nicht: auf den Clip springen
        seekIntoClip(clip)
    }

    fun selectMask(id: String) = _uiState.update { state ->
        val mask = state.maskClip?.look?.masks?.firstOrNull { it.id == id }
        state.copy(
            selectedMaskId = id,
            selectedMaskPoint = null,
            maskTool = if (mask?.shape?.isFreehand == true) state.maskTool else MaskTool.MOVE,
            maskTab = if (mask?.shape?.isFreehand != true && state.maskTab == MaskTab.BRUSH) MaskTab.SHAPE else state.maskTab,
        )
    }

    fun setMaskTool(tool: MaskTool) = _uiState.update { it.copy(maskTool = tool) }
    fun setMaskTab(tab: MaskTab) = _uiState.update { it.copy(maskTab = tab) }
    fun setBrushRadius(radius: Float) = _uiState.update { it.copy(brushRadius = radius.coerceIn(ClipMask.MIN_BRUSH, ClipMask.MAX_BRUSH)) }
    fun selectMaskPoint(index: Int?) = _uiState.update { it.copy(selectedMaskPoint = index) }

    /** Quellzeit, an der eine Maskenänderung wirkt: Abspielkopf (im Clip gehalten). */
    private fun maskSource(clip: Clip): Long = clip.sourceAt(playheadFrame().coerceIn(clip.startUs, maxOf(clip.startUs, clip.endUs - 1)))

    /** Springt in den Clip, wenn der Abspielkopf außerhalb liegt (dort wäre nichts zu sehen). */
    private fun seekIntoClip(clip: Clip) {
        val position = playback.value.positionUs
        if (position >= clip.startUs && position < clip.endUs) return
        val wanted = Timecode.snapToFrame(clip.startUs + minOf(1_000_000L, clip.durationUs / 3), frameRate)
        engine.playback.seekTo(wanted.coerceIn(clip.startUs, (clip.endUs - 1).coerceAtLeast(clip.startUs)))
    }

    /**
     * Maske ändern, wie sie am Abspielkopf aussieht. Animierte Eigenschaften bekommen dort einen
     * Keyframe, die übrigen ändern sich fest. [coalesce] fasst Regler- und Ziehbewegungen zu
     * einem Rückgängig-Schritt zusammen.
     */
    fun editMask(maskId: String, coalesce: String?, change: (ClipMask) -> ClipMask) {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.maskClip ?: return
        val result = MaskEdits.edit(maskTimeline(clip) ?: return, clip.id, maskId, maskSource(clip), keyframeTolerance, change)
        if (result == null) {
            if (project.timeline.trackOf(clip.id)?.isLocked == true) lockedMessage()
            return
        }
        applyMaskDraft(result, coalesce = coalesce?.let { "mask:$maskId:$it:${playheadFrame()}" })
    }

    /** Maske als Verdeckungsmaske (Vordergrund für gekoppelte Elemente) bzw. normale Maske. */
    fun setMaskOccluder(maskId: String, occluder: Boolean) {
        val clip = _uiState.value.maskClip ?: return
        MaskEdits.update(maskTimeline(clip) ?: return, clip.id, maskId) { it.copy(occluder = occluder) }?.let { applyMaskDraft(it) }
        if (occluder) message("Verdeckungsmaske: schneidet nicht dieses Video aus, sondern verdeckt daran gekoppelte Texte und Grafiken")
    }

    /** Maske einem Tracking des Clips folgen lassen (Anker = Bild am Abspielkopf) bzw. lösen. */
    fun setMaskTrack(maskId: String, trackId: String?) {
        val clip = _uiState.value.maskClip ?: return
        val anchor = sourceAtPlayhead(clip)
        MaskEdits.update(maskTimeline(clip) ?: return, clip.id, maskId) { it.copy(trackId = trackId, trackAnchorUs = anchor) }?.let { applyMaskDraft(it) }
    }

    /** Zum Ankerbild einer mitgeführten Maske springen (dort wird ihre Form bearbeitet). */
    fun seekToMaskAnchor(maskId: String) {
        val clip = _uiState.value.maskClip ?: return
        val mask = clip.look.masks.firstOrNull { it.id == maskId } ?: return
        seekTo(clip.startUs + clip.timelineOffset(mask.trackAnchorUs - clip.sourceInUs))
    }

    /** Keyframe einer Masken-Eigenschaft am Abspielkopf setzen bzw. entfernen (im Entwurf). */
    fun toggleMaskKeyframe(maskId: String, property: AnimProperty) {
        val clip = _uiState.value.maskClip ?: return
        val working = maskTimeline(clip) ?: return
        val position = playheadFrame()
        if (position < clip.startUs || position > clip.endUs) return message("Der Abspielkopf liegt nicht in „${clip.name}“")
        val target = AnimTarget.mask(property, maskId)
        val existing = KeyframeEdits.keyAt(clip, target, position, keyframeTolerance)
        val result = if (existing != null) {
            KeyframeEdits.remove(working, clip.id, target, setOf(existing.sourceUs))
        } else {
            KeyframeEdits.addAt(working, clip.id, target, position, keyframeTolerance)
        }
        applyMaskDraft(result ?: return lockedMessage())
    }

    fun duplicateMask(maskId: String) {
        val clip = maskClipOrMessage() ?: return
        if (clip.look.masks.size >= ClipMask.MAX_MASKS) return message("Höchstens ${ClipMask.MAX_MASKS} Masken je Clip")
        val id = "mask-" + newId().take(8)
        applyMaskDraft(MaskEdits.duplicate(maskTimeline(clip) ?: return, clip.id, maskId, id) ?: return lockedMessage())
        _uiState.update { it.copy(selectedMaskId = id, selectedMaskPoint = null) }
    }

    fun deleteMask(maskId: String) {
        val clip = maskClipOrMessage() ?: return
        val name = clip.look.masks.firstOrNull { it.id == maskId }?.name ?: return
        applyMaskDraft(MaskEdits.remove(maskTimeline(clip) ?: return, clip.id, maskId) ?: return lockedMessage())
        _uiState.update { it.copy(selectedMaskId = null, selectedMaskPoint = null) }
        message("„$name“ gelöscht")
    }

    fun moveMask(maskId: String, delta: Int) {
        val clip = maskClipOrMessage() ?: return
        MaskEdits.move(maskTimeline(clip) ?: return, clip.id, maskId, delta)?.let { applyMaskDraft(it) }
    }

    /** Kontrollpunkt nach dem gewählten (sonst nach dem ersten) einfügen. */
    fun insertMaskPoint(maskId: String) {
        val clip = maskClipOrMessage() ?: return
        val mask = clip.look.masks.firstOrNull { it.id == maskId } ?: return
        if (mask.points.size >= ClipMask.MAX_POINTS) return message("Höchstens ${ClipMask.MAX_POINTS} Punkte")
        val after = (_uiState.value.selectedMaskPoint ?: 0).coerceIn(0, mask.points.lastIndex)
        applyMaskDraft(MaskEdits.insertPoint(maskTimeline(clip) ?: return, clip.id, maskId, after) ?: return lockedMessage())
        _uiState.update { it.copy(selectedMaskPoint = after + 1) }
    }

    fun removeMaskPoint(maskId: String) {
        val clip = maskClipOrMessage() ?: return
        val index = _uiState.value.selectedMaskPoint ?: return message("Tippe zuerst einen Punkt in der Vorschau an")
        val result = MaskEdits.removePoint(maskTimeline(clip) ?: return, clip.id, maskId, index) ?: return message("Eine Form braucht mindestens ${ClipMask.MIN_POINTS} Punkte")
        applyMaskDraft(result)
        _uiState.update { it.copy(selectedMaskPoint = null) }
    }

    fun toggleMaskPointSmooth(maskId: String) {
        val clip = maskClipOrMessage() ?: return
        val index = _uiState.value.selectedMaskPoint ?: return message("Tippe zuerst einen Punkt in der Vorschau an")
        MaskEdits.toggleSmooth(maskTimeline(clip) ?: return, clip.id, maskId, index)?.let { applyMaskDraft(it) } ?: lockedMessage()
    }

    fun resetMaskShape(maskId: String) {
        val clip = maskClipOrMessage() ?: return
        MaskEdits.resetShape(maskTimeline(clip) ?: return, clip.id, maskId)?.let { applyMaskDraft(it) }
        _uiState.update { it.copy(selectedMaskPoint = null) }
    }

    /** Pinselstrich (Ebenen-Koordinaten des Clips) an die Freihandmaske anfügen. */
    fun addMaskStroke(maskId: String, points: List<Float>, radius: Float, erase: Boolean) {
        val clip = _uiState.value.maskClip ?: return
        val mask = clip.look.masks.firstOrNull { it.id == maskId } ?: return
        if (mask.strokes.size >= ClipMask.MAX_STROKES) return message("Höchstens ${ClipMask.MAX_STROKES} Pinselstriche je Maske – lösche zuerst einige")
        val result = MaskEdits.addStroke(maskTimeline(clip) ?: return, clip.id, maskId, maskSource(clip), points, radius, erase) ?: return lockedMessage()
        applyMaskDraft(result)
    }

    fun undoMaskStroke(maskId: String) {
        val clip = maskClipOrMessage() ?: return
        MaskEdits.undoStroke(maskTimeline(clip) ?: return, clip.id, maskId)?.let { applyMaskDraft(it) } ?: message("Kein Pinselstrich vorhanden")
    }

    fun clearMaskStrokes(maskId: String) {
        val clip = maskClipOrMessage() ?: return
        // Ohne Meldung: sie läge oben über der Vorschau, in der gleich neu gezeichnet wird
        MaskEdits.clearStrokes(maskTimeline(clip) ?: return, clip.id, maskId)?.let { applyMaskDraft(it) }
    }

    // endregion

    // region Maskenentwurf: Vorschau, Übernehmen, Verlassen

    /** Rückgängig-Verlauf des Entwurfs (unabhängig vom Projekt-Verlauf, der erst beim Übernehmen einen Schritt bekommt). */
    private val maskUndo = ArrayDeque<MaskDraft>()
    private val maskRedo = ArrayDeque<MaskDraft>()
    private var maskCoalesceKey: String? = null
    private var maskCoalesceAt = 0L

    /** Aktion, die das Verlassen ausgelöst hat – wird nach „Verwerfen“ bzw. „Übernehmen“ ausgeführt. */
    private var maskLeaveAction: (() -> Unit)? = null

    /** Clip, dessen Maskenbearbeitung gerade offen ist (Bedienfeld „Maske“), sonst null. */
    private fun maskContext(state: EditorUiState): String? =
        if (state.panelCategory == ToolCategory.MASK && state.studio == null) state.selectedVisualClips.firstOrNull()?.id else null

    init {
        // Bedienfeld „Maske“ geöffnet bzw. verlassen: Entwurf anlegen bzw. beenden. Wird die Bearbeitung
        // mit unbestätigten Änderungen auf einem Weg verlassen, der nicht vorher nachgefragt hat (z. B.
        // Auswahl eines anderen Clips), geht es zurück zum Clip und die Rückfrage erscheint.
        viewModelScope.launch {
            _uiState.map { maskContext(it) }.distinctUntilChanged().collect { context -> syncMaskEdit(context) }
        }
    }

    private fun syncMaskEdit(context: String?) {
        val state = _uiState.value
        val edit = state.maskEdit
        if (edit != null && edit.clipId == context) return
        if (edit != null) {
            val timeline = state.project?.timeline?.takeIf { it.findClip(edit.clipId) != null }
            if (edit.dirty && timeline != null) {
                val wantedCategory = state.activeCategory
                val wantedSelection = state.selectedClipIds
                maskLeaveAction = {
                    _uiState.update { s ->
                        val t = s.project?.timeline
                        s.copy(activeCategory = wantedCategory, selectedClipIds = wantedSelection.filterTo(mutableSetOf()) { t?.findClip(it) != null })
                    }
                }
                _uiState.update {
                    it.copy(
                        activeCategory = ToolCategory.MASK,
                        selectedClipIds = group(timeline, edit.clipId),
                        maskEdit = edit.copy(confirmLeave = true),
                    )
                }
                return
            }
            if (edit.dirty) message("Maskenentwurf verworfen – der Clip ist nicht mehr vorhanden")
            endMaskEdit()
        }
        if (context != null) beginMaskEdit(context)
    }

    /** Entwurf aus den bestätigten Masken des Clips anlegen; die Vorschau zeigt das Originalbild. */
    private fun beginMaskEdit(clipId: String): MaskEditState? {
        val clip = _uiState.value.project?.timeline?.findClip(clipId) ?: return null
        val edit = MaskEditState(MaskDrafts.capture(clip))
        clearMaskHistory()
        _uiState.update { it.copy(maskEdit = edit, canUndo = false, canRedo = false) }
        seekIntoClip(clip)
        syncVideo()
        return edit
    }

    private fun endMaskEdit() {
        clearMaskHistory()
        _uiState.update { it.copy(maskEdit = null, canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty()) }
        syncVideo()
    }

    private fun clearMaskHistory() {
        maskUndo.clear()
        maskRedo.clear()
        maskCoalesceKey = null
        maskLeaveAction = null
    }

    /** Timeline, auf der die Maskenwerkzeuge rechnen: das Projekt mit dem Entwurf des Clips. */
    private fun maskTimeline(clip: Clip): Timeline? {
        val state = _uiState.value
        val project = state.project ?: return null
        val edit = state.maskEdit?.takeIf { it.clipId == clip.id } ?: beginMaskEdit(clip.id) ?: return null
        return MaskDrafts.apply(project.timeline, edit.draft)
    }

    /** Ergebnis eines Maskenwerkzeugs in den Entwurf übernehmen – das Projekt bleibt unverändert. */
    private fun applyMaskDraft(result: Timeline, coalesce: String? = null) {
        val edit = _uiState.value.maskEdit ?: return
        val next = MaskDrafts.extract(result, edit.clipId) ?: return
        if (next == edit.draft) return
        val now = System.currentTimeMillis()
        val continues = coalesce != null && coalesce == maskCoalesceKey && now - maskCoalesceAt < COALESCE_WINDOW_MS
        if (!continues) {
            maskUndo.addLast(edit.draft)
            while (maskUndo.size > MAX_HISTORY) maskUndo.removeFirst()
        }
        maskRedo.clear()
        maskCoalesceKey = coalesce
        maskCoalesceAt = now
        setMaskDraft(next)
    }

    private fun setMaskDraft(draft: MaskDraft) {
        _uiState.update { s -> s.copy(maskEdit = s.maskEdit?.copy(draft = draft), canUndo = maskUndo.isNotEmpty(), canRedo = maskRedo.isNotEmpty()) }
        // Bearbeiten zeigt das Originalbild (unabhängig vom Entwurf); nur die Vorschau rechnet neu
        if (_uiState.value.maskEdit?.preview == true) syncVideo()
    }

    /** Rückgängig/Wiederholen während der Maskenbearbeitung: Schritte des Entwurfs. @return true, wenn behandelt */
    private fun undoMaskDraft(redo: Boolean): Boolean {
        val edit = _uiState.value.maskEdit ?: return false
        maskCoalesceKey = null
        val from = if (redo) maskRedo else maskUndo
        val to = if (redo) maskUndo else maskRedo
        val draft = from.removeLastOrNull() ?: return true
        to.addLast(edit.draft)
        setMaskDraft(draft)
        return true
    }

    /** Vorschau-Knopf (Auge): zwischen Bearbeiten (Originalbild + Umriss) und Ergebnis umschalten. Der Entwurf bleibt. */
    fun toggleMaskPreview() {
        val edit = _uiState.value.maskEdit ?: return
        _uiState.update { it.copy(maskEdit = edit.copy(preview = !edit.preview)) }
        syncVideo()
    }

    /** Häkchen: Entwurf als Maske des Clips übernehmen (ein Rückgängig-Schritt, gespeichert, im Export). */
    fun confirmMaskEdit() = finishMaskEdit(apply = true)

    /** Abbrechen: Entwurf verwerfen, die bestätigte Maske bleibt unverändert. */
    fun cancelMaskEdit() = finishMaskEdit(apply = false)

    /** Rückfrage: weiter bearbeiten (nichts verlassen). */
    fun continueMaskEdit() {
        maskLeaveAction = null
        _uiState.update { it.copy(maskEdit = it.maskEdit?.copy(confirmLeave = false)) }
    }

    /**
     * Maskenbearbeitung beenden. Mit [apply] wird der Entwurf in den Clip geschrieben, sonst
     * verworfen. Kam das Beenden aus der Rückfrage, folgt die unterbrochene Aktion (anderes
     * Werkzeug, anderer Clip, Zurück …); sonst schließt das Bedienfeld.
     */
    private fun finishMaskEdit(apply: Boolean) {
        val state = _uiState.value
        val edit = state.maskEdit ?: return
        val project = state.project
        val then = maskLeaveAction
        val changed = edit.dirty
        clearMaskHistory()
        _uiState.update {
            it.copy(
                maskEdit = null,
                activeCategory = if (then == null && it.activeCategory == ToolCategory.MASK) ToolCategory.EDIT else it.activeCategory,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        val result = if (apply && changed && project != null) MaskDrafts.apply(project.timeline, edit.draft) else null
        if (result != null) {
            lastCoalesceKey = null
            applyTimeline(result)
        } else {
            syncVideo()
        }
        message(
            when {
                result != null -> "Maske übernommen"
                apply && changed -> "Der Clip ist nicht mehr vorhanden – Maske nicht übernommen"
                changed -> "Maskenänderungen verworfen"
                else -> "Keine Änderungen an der Maske"
            },
        )
        then?.invoke()
    }

    /**
     * Verlassen der Maskenbearbeitung mit unbestätigten Änderungen: Rückfrage zeigen und [then]
     * merken. @return true, wenn nachgefragt wird (dann nichts weiter tun)
     */
    private fun guardMaskLeave(then: () -> Unit): Boolean {
        val edit = _uiState.value.maskEdit ?: return false
        if (!edit.dirty) return false
        maskLeaveAction = then
        _uiState.update { it.copy(maskEdit = edit.copy(confirmLeave = true)) }
        return true
    }

    /** Für Zurück und das Verlassen des Editors: bei unbestätigten Masken erst nachfragen, sonst [then]. */
    fun requestMaskLeave(then: () -> Unit) {
        if (!guardMaskLeave(then)) then()
    }

    // endregion

    // region Text und Untertitel

    private var speechJobProjectRange: LongRange? = null
    private var speechReplace = false
    private var speechOwner = false

    private fun observeTextServices() {
        fonts?.let { catalog -> viewModelScope.launch { catalog.fonts.collect { list -> _uiState.update { it.copy(fonts = list) } } } }
        _uiState.update { it.copy(speechAvailable = speech.isAvailable, speechProblem = speechProblem) }
        viewModelScope.launch { speech.models.collect { list -> _uiState.update { it.copy(speechModels = list) } } }
        viewModelScope.launch { speech.download.collect { d -> _uiState.update { it.copy(modelDownload = d) } } }
        viewModelScope.launch {
            speech.state.collect { state ->
                _uiState.update { it.copy(transcription = state) }
                if (!speechOwner) return@collect
                when (state) {
                    is TranscriptionState.Done -> {
                        speechOwner = false
                        applyTranscript(state.result)
                        speech.acknowledge()
                    }
                    is TranscriptionState.Failed -> {
                        speechOwner = false
                        message("Untertitel-Erkennung fehlgeschlagen: ${state.reason}")
                        speech.acknowledge()
                    }
                    TranscriptionState.Cancelled -> {
                        speechOwner = false
                        message("Untertitel-Erkennung abgebrochen")
                        speech.acknowledge()
                    }
                    else -> Unit
                }
            }
        }
    }

    /** Ausgewählter Text- oder Untertitelclip. */
    private fun selectedText(): Clip? = _uiState.value.selectedTextClip

    private fun textOrMessage(): Clip? = selectedText() ?: run {
        message("Wähle zuerst einen Text oder Untertitel aus")
        null
    }

    fun showTextTab(tab: TextTab) = _uiState.update { it.copy(textTab = tab) }

    /** Neuer Text am Abspielkopf (3 s) – ausgewählt und bereit zum Bearbeiten. */
    fun addText() {
        val project = _uiState.value.project ?: return
        val (timeline, id) = TextEdits.addText(project.timeline, "Text", playheadFrame(), newId = ::newId)
        applyTimeline(timeline)
        _uiState.update { it.copy(selectedClipIds = setOf(id), activeCategory = ToolCategory.TEXT, textTab = TextTab.TEXT, textFocusRequest = it.textFocusRequest + 1) }
    }

    fun setTextContent(text: String) {
        val project = _uiState.value.project ?: return
        val clip = textOrMessage() ?: return
        val result = TextEdits.setText(project.timeline, clip.id, text) ?: return
        applyTimeline(result, coalesce = "text:${clip.id}")
    }

    /**
     * Stil ändern: Text bzw. einzeln formatierter Untertitel → eigener Stil; Untertitel mit
     * globalem Stil → der gemeinsame Stil aller Untertitel ([Timeline.subtitleStyle]).
     */
    fun updateTextStyle(key: String, transform: (TextStyle) -> TextStyle) {
        val project = _uiState.value.project ?: return
        val clip = textOrMessage() ?: return
        val result = (
            if (clip.text?.useGlobalStyle == true) {
                updateGlobal(project.timeline) { it.copy(style = transform(it.style).clamped()) }
            } else {
                TextEdits.setStyle(project.timeline, setOf(clip.id), transform)
            }
            ) ?: return lockedOrNothing(clip)
        applyTimeline(result, coalesce = "style:$key:${clip.id}")
    }

    /** Gemeinsamer Untertitelstil direkt (Dialog „Alle Untertitel formatieren“). */
    fun updateGlobalSubtitleStyle(key: String, transform: (SubtitleStyle) -> SubtitleStyle) {
        val project = _uiState.value.project ?: return
        val result = updateGlobal(project.timeline, transform) ?: return
        applyTimeline(result, coalesce = "global:$key")
    }

    private fun updateGlobal(timeline: Timeline, transform: (SubtitleStyle) -> SubtitleStyle): Timeline? {
        val next = transform(timeline.subtitleStyle).let { it.copy(style = it.style.clamped(), positionX = it.positionX.coerceIn(-1f, 1f), positionY = it.positionY.coerceIn(-1f, 1f)) }
        return if (next == timeline.subtitleStyle) null else timeline.copy(subtitleStyle = next)
    }

    private fun lockedOrNothing(clip: Clip) {
        if (_uiState.value.project?.timeline?.trackOf(clip.id)?.isLocked == true) lockedMessage()
    }

    fun setTextAnimation(entering: Boolean, animation: TextAnimation, durationUs: Long? = null) {
        val project = _uiState.value.project ?: return
        val clip = textOrMessage() ?: return
        val result = TextEdits.setAnimation(project.timeline, setOf(clip.id), entering, animation, durationUs) ?: return lockedOrNothing(clip)
        applyTimeline(result, coalesce = "anim:$entering:${clip.id}")
    }

    /**
     * Position, Größe, Drehung, Deckkraft des ausgewählten Textes (mit Auto-Keyframe, wenn
     * animiert). Untertitel mit globalem Stil verschieben die Position aller Untertitel.
     */
    fun setTextTransform(param: TransformParam, value: Float) {
        val project = _uiState.value.project ?: return
        val clip = textOrMessage() ?: return
        val result = (
            if (clip.text?.useGlobalStyle == true) {
                when (param) {
                    TransformParam.POSITION_X -> updateGlobal(project.timeline) { it.copy(positionX = value / 100f) }
                    TransformParam.POSITION_Y -> updateGlobal(project.timeline) { it.copy(positionY = value / 100f) }
                    else -> return message("Größe, Drehung und Deckkraft gibt es für einzeln formatierte Untertitel – „Eigener Stil“ einschalten")
                }
            } else {
                transformEdit(project.timeline, setOf(clip.id), param, value)
            }
            ) ?: return lockedOrNothing(clip)
        applyTimeline(result, coalesce = "ttransform:${param.name}:${clip.id}:${playheadFrame()}")
    }

    /** Verschieben per Ziehen in der Vorschau (Anteil der Bildgröße, +Y = nach oben). */
    fun moveTextBy(dx: Float, dy: Float) {
        val project = _uiState.value.project ?: return
        val clip = selectedText() ?: return
        val position = playheadFrame()
        // Grundposition ohne Ein-/Ausblend-Versatz (sonst wanderte der Versatz in die Position)
        val base = if (clip.text?.useGlobalStyle == true) project.timeline.subtitleStyle.transform else clip.lookAtTimeline(position.coerceIn(clip.startUs, clip.endUs - 1)).transform
        setTextTransform(TransformParam.POSITION_X, ((base.positionX + dx) * 100f).coerceIn(-100f, 100f))
        val after = _uiState.value.project?.timeline?.findClip(clip.id) ?: return
        val baseY = if (after.text?.useGlobalStyle == true) _uiState.value.project!!.timeline.subtitleStyle.positionY else after.lookAtTimeline(position.coerceIn(after.startUs, after.endUs - 1)).transform.positionY
        setTextTransform(TransformParam.POSITION_Y, ((baseY + dy) * 100f).coerceIn(-100f, 100f))
    }

    /** Größe per Zwei-Finger-Geste in der Vorschau (Faktor); Untertitel mit globalem Stil: Schriftgröße. */
    fun scaleTextBy(factor: Float) {
        val clip = selectedText() ?: return
        if (clip.text?.useGlobalStyle == true) {
            updateTextStyle("pinch") { it.copy(sizePt = it.sizePt * factor) }
        } else {
            val current = clip.lookAtTimeline(playheadFrame().coerceIn(clip.startUs, clip.endUs - 1)).transform.scale
            setTextTransform(TransformParam.SCALE, current * factor * 100f)
        }
    }

    /** Keyframe für [param] am Abspielkopf setzen bzw. entfernen. */
    fun toggleTextKeyframe(param: TransformParam) {
        val clip = textOrMessage() ?: return
        if (clip.text?.useGlobalStyle == true) return message("Keyframes gibt es für Texte und einzeln formatierte Untertitel")
        toggleKeyframe(LaneKey(clip.id, KeyframeUi.targetOf(param).key))
    }

    fun importFont(uri: String) {
        val catalog = fonts ?: return message("Schriftimport ist hier nicht verfügbar")
        viewModelScope.launch {
            when (val r = catalog.importFont(uri)) {
                is FontImportResult.Success -> {
                    message("Schrift „${r.font.label}“ importiert")
                    if (selectedText() != null) updateTextStyle("font") { it.copy(fontId = r.font.id) }
                }
                is FontImportResult.Failure -> message(r.reason)
            }
        }
    }

    fun deleteFont(id: String) {
        val catalog = fonts ?: return
        viewModelScope.launch { if (catalog.deleteFont(id)) message("Schrift entfernt – Texte damit nutzen jetzt Roboto") }
    }

    // Untertitel

    /** Neuer Untertitel am Abspielkopf (bis zum nächsten, höchstens 2 s). */
    fun addSubtitle() {
        val project = _uiState.value.project ?: return
        val (timeline, id) = SubtitleEdits.addAt(project.timeline, playheadFrame(), "Untertitel", newId = ::newId)
            ?: return message(if (SubtitleEdits.subtitleTrack(project.timeline)?.isLocked == true) "Die Untertitelspur ist gesperrt" else "An dieser Stelle liegt schon ein Untertitel")
        applyTimeline(timeline)
        _uiState.update { it.copy(selectedClipIds = setOf(id), activeCategory = ToolCategory.TEXT, subtitleDialogClipId = id) }
    }

    fun openSubtitleDialog(clipId: String) = _uiState.update { it.copy(subtitleDialogClipId = clipId, selectedClipIds = setOf(clipId)) }

    fun closeSubtitleDialog() = _uiState.update { it.copy(subtitleDialogClipId = null) }

    fun setSubtitleText(clipId: String, text: String) {
        val project = _uiState.value.project ?: return
        val result = TextEdits.setText(project.timeline, clipId, text) ?: return
        applyTimeline(result, coalesce = "text:$clipId")
    }

    fun setSubtitleTimes(clipId: String, startUs: Long, endUs: Long) {
        val project = _uiState.value.project ?: return
        val result = SubtitleEdits.setTimes(project.timeline, clipId, startUs, endUs) ?: return
        applyTimeline(result, coalesce = "times:$clipId")
    }

    /** Untertitel um [deltaUs] verschieben (Nachbarn begrenzen). */
    fun shiftSubtitle(clipId: String, deltaUs: Long) {
        val project = _uiState.value.project ?: return
        val result = SubtitleEdits.shift(project.timeline, setOf(clipId), deltaUs) ?: return message("Dort liegt schon ein anderer Untertitel")
        applyTimeline(result, coalesce = "shift:$clipId")
    }

    /** Am Abspielkopf teilen (liegt er außerhalb, in der Mitte). */
    fun splitSubtitle(clipId: String) {
        val project = _uiState.value.project ?: return
        val clip = project.timeline.findClip(clipId) ?: return
        val at = playheadFrame().takeIf { it > clip.startUs + TextEdits.MIN_DURATION_US && it < clip.endUs - TextEdits.MIN_DURATION_US } ?: (clip.startUs + clip.durationUs / 2)
        val (result, ids) = SubtitleEdits.split(project.timeline, clipId, at, newId = ::newId) ?: return message("Der Untertitel ist zu kurz zum Teilen")
        applyTimeline(result)
        _uiState.update { it.copy(selectedClipIds = setOf(ids.first), subtitleDialogClipId = it.subtitleDialogClipId?.let { ids.first }) }
    }

    /** Mit dem nächsten Untertitel zusammenführen. */
    fun mergeSubtitleWithNext(clipId: String) {
        val project = _uiState.value.project ?: return
        val subs = SubtitleEdits.subtitles(project.timeline)
        val index = subs.indexOfFirst { it.id == clipId }
        val next = subs.getOrNull(index + 1) ?: return message("Danach folgt kein Untertitel")
        val (result, merged) = SubtitleEdits.merge(project.timeline, setOf(clipId, next.id)) ?: return lockedMessage()
        applyTimeline(result)
        _uiState.update { it.copy(selectedClipIds = setOf(merged)) }
    }

    /** Ausgewählte Untertitel zusammenführen (Mehrfachauswahl). */
    fun mergeSelectedSubtitles() {
        val project = _uiState.value.project ?: return
        val (result, merged) = SubtitleEdits.merge(project.timeline, _uiState.value.selectedClipIds) ?: return message("Wähle mindestens zwei Untertitel aus (Mehrfachauswahl)")
        applyTimeline(result)
        _uiState.update { it.copy(selectedClipIds = setOf(merged)) }
    }

    fun deleteSubtitle(clipId: String) {
        val project = _uiState.value.project ?: return
        val result = ClipEdits.delete(project.timeline, setOf(clipId)) ?: return lockedMessage()
        applyTimeline(result)
        _uiState.update { it.copy(selectedClipIds = it.selectedClipIds - clipId, subtitleDialogClipId = null) }
    }

    /** Einzeln formatieren (übernimmt den globalen Stil als Start) bzw. zurück zum globalen Stil. */
    fun setSubtitleUseGlobal(clipId: String, global: Boolean) {
        val project = _uiState.value.project ?: return
        val result = SubtitleEdits.setUseGlobal(project.timeline, setOf(clipId), global, project.timeline.subtitleStyle) ?: return
        applyTimeline(result)
    }

    /** Alle Untertitel auf den gemeinsamen Stil zurücksetzen. */
    fun resetAllSubtitlesToGlobal() {
        val project = _uiState.value.project ?: return
        val ids = SubtitleEdits.subtitles(project.timeline).map { it.id }.toSet()
        val result = SubtitleEdits.setUseGlobal(project.timeline, ids, true, project.timeline.subtitleStyle) ?: return message("Alle Untertitel nutzen schon den gemeinsamen Stil")
        applyTimeline(result)
        message("${ids.size} Untertitel nutzen jetzt den gemeinsamen Stil")
    }

    fun openGlobalSubtitleStyle(open: Boolean) = _uiState.update { it.copy(globalStyleOpen = open) }

    /** SRT-Datei als Untertitel übernehmen (fügt hinzu, ohne vorhandene zu ersetzen). */
    fun importSrt(uri: String) {
        val files = subtitleFiles ?: return message("SRT-Import ist hier nicht verfügbar")
        viewModelScope.launch {
            val text = runCatching { files.readText(uri) }.getOrElse { return@launch message("Datei nicht lesbar: ${it.message}") }
            val segments = Srt.parse(text)
            if (segments.isEmpty()) return@launch message("Keine Untertitel in der Datei gefunden (SRT-Format?)")
            val project = _uiState.value.project ?: return@launch
            val (result, ids) = SubtitleEdits.addSegments(project.timeline, segments, newId = ::newId) ?: return@launch message("Die Untertitelspur ist gesperrt")
            applyTimeline(result)
            message("${ids.size} Untertitel importiert")
        }
    }

    /** Alle Untertitel als SRT unter Download/VideoEditor speichern. */
    fun exportSrt() {
        val files = subtitleFiles ?: return message("SRT-Export ist hier nicht verfügbar")
        val project = _uiState.value.project ?: return
        val subs = SubtitleEdits.subtitles(project.timeline)
        if (subs.isEmpty()) return message("Es gibt noch keine Untertitel")
        viewModelScope.launch {
            runCatching { files.saveSrt(ExportPlan.safeFileName(project.name), Srt.format(subs)) }
                .onSuccess { message("${subs.size} Untertitel gespeichert: ${it.location}/${it.displayName}") }
                .onFailure { message("SRT nicht gespeichert: ${it.message ?: it.javaClass.simpleName}") }
        }
    }

    // Automatische Untertitel

    fun openAutoSubtitles(open: Boolean) = _uiState.update { it.copy(autoSubtitlesOpen = open) }

    /** Modell laden – nur nach Zustimmung im Dialog aufrufen (es werden keine Tondaten gesendet). */
    fun downloadSpeechModel(id: String) {
        viewModelScope.launch {
            when (val r = speech.downloadModel(id)) {
                is ModelResult.Success -> message("Sprachmodell „${r.model.label}“ installiert")
                is ModelResult.Failure -> message(r.reason)
                ModelResult.Cancelled -> message("Download abgebrochen")
            }
        }
    }

    fun cancelModelDownload() = speech.cancelDownload()

    fun importSpeechModel(uri: String) {
        viewModelScope.launch {
            when (val r = speech.importModel(uri)) {
                is ModelResult.Success -> message("Sprachmodell „${r.model.label}“ übernommen")
                is ModelResult.Failure -> message(r.reason)
                ModelResult.Cancelled -> Unit
            }
        }
    }

    fun deleteSpeechModel(id: String) {
        viewModelScope.launch { speech.deleteModel(id) }
    }

    /**
     * Erkennung starten: [trackId] null = alle hörbaren Spuren, [selectionOnly] = nur der Bereich
     * der Auswahl, [replace] = vorhandene Untertitel im Bereich ersetzen.
     */
    fun startTranscription(modelId: String, trackId: String?, language: String?, selectionOnly: Boolean, replace: Boolean) {
        val project = _uiState.value.project ?: return
        if (!speech.isAvailable) return message(speechProblem ?: "Spracherkennung auf diesem Gerät nicht verfügbar")
        val range = if (selectionOnly) {
            val clips = _uiState.value.selectedClipIds.mapNotNull { project.timeline.findClip(it) }
            if (clips.isEmpty()) return message("Für „Nur Auswahl“ zuerst einen Clip auswählen")
            clips.minOf { it.startUs }..clips.maxOf { it.endUs }
        } else {
            0L..project.timeline.durationUs
        }
        speechReplace = replace
        speechJobProjectRange = range
        if (!speech.start(project, TranscriptionRequest(modelId, trackId, range, language))) return message("Es läuft bereits eine Erkennung")
        speechOwner = true
    }

    fun cancelTranscription() = speech.cancel()

    private fun applyTranscript(result: TranscriptResult) {
        val project = _uiState.value.project ?: return
        val segments = result.segments.map { SubtitleEdits.Segment(it.startUs, it.endUs, it.text) }
        if (segments.isEmpty()) return message("Keine Sprache erkannt (${SpeechLanguages.label(result.language)})")
        val added = SubtitleEdits.addSegments(project.timeline, segments, if (speechReplace) result.range else null, ::newId)
            ?: return message("Die Untertitelspur ist gesperrt oder belegt – nichts eingefügt")
        applyTimeline(added.first)
        _uiState.update { it.copy(autoSubtitlesOpen = false, activeCategory = ToolCategory.TEXT) }
        message("${added.second.size} Untertitel erkannt (${SpeechLanguages.label(result.language)}, ${result.elapsedMs / 1000} s)")
    }

    // endregion

    // region Export

    /** Fortschritt, Restzeit und Ergebnis des Exports (läuft App-weit, auch nach dem Schließen des Editors). */
    val exportState: StateFlow<ExportState> = engine.exporter.state
        // Die Export-Engine meldet aus ihrem Arbeitsthread; die Oberfläche bekommt den Stand auf dem Hauptthread
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, engine.exporter.state.value)

    private var lastExportSettings: ExportSettings? = null

    /** Export-Dialog öffnen: zuletzt benutzte Einstellungen oder passend zum Projekt. */
    fun openExport() {
        val project = _uiState.value.project ?: return
        val settings = lastExportSettings ?: ExportSettings.defaultsFor(project)
        _uiState.update { it.copy(exportOpen = true, exportSettings = settings, exportProblem = settings.validate()) }
        viewModelScope.launch {
            val caps = withContext(Dispatchers.Default) { engine.exporter.capabilities() }
            val problem = withContext(Dispatchers.Default) { engine.exporter.check(_uiState.value.exportSettings) }
            _uiState.update { it.copy(exportCapabilities = caps, exportProblem = problem) }
        }
    }

    fun closeExport() = _uiState.update { it.copy(exportOpen = false) }

    /**
     * Export-Einstellung „Originalquelle“: Hauptvideo bestimmen, seine Datei auslesen und die
     * Werte in die Export-Einstellungen übernehmen (nächstbeste unterstützte Einstellung, wo nötig).
     */
    fun applyOriginalSource() {
        val project = _uiState.value.project ?: return
        val pick = OriginalSource.primary(project) ?: return message(OriginalSource.explainMissing(project))
        _uiState.update { it.copy(exportOriginalBusy = true) }
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.Default) {
                    val read = runCatching { media.probe.inspect(pick.asset.uri) }.getOrNull()
                    val details = read ?: SourceDetails.fromAsset(pick.asset)
                    val caps = _uiState.value.exportCapabilities.takeIf { it.encoders.isNotEmpty() } ?: engine.exporter.capabilities()
                    OriginalSource.apply(
                        details = details,
                        reason = pick.reason + if (read == null) " · Datei nicht lesbar, beim Import gespeicherte Angaben" else "",
                        current = _uiState.value.exportSettings,
                        projectAudio = project.settings.audio,
                        codecAvailable = { codec -> caps.encoders.isEmpty() || caps.supports(codec) },
                        maxVideoBitrate = { codec -> caps.best(codec)?.maxBitrate?.takeIf { it > 0 } },
                        check = { engine.exporter.check(it) },
                    )
                }
            }
            result.onSuccess { r ->
                lastExportSettings = r.settings
                _uiState.update { it.copy(exportSettings = r.settings, exportOriginal = r, exportOriginalBusy = false, exportProblem = r.settings.validate()) }
                val problem = withContext(Dispatchers.Default) { engine.exporter.check(r.settings) }
                _uiState.update { if (it.exportSettings == r.settings) it.copy(exportProblem = problem) else it }
                message(
                    if (r.adjusted.isEmpty()) "Originalquelle „${r.sourceName}“ übernommen" else "Originalquelle „${r.sourceName}“ übernommen – ${r.adjusted.size} Wert(e) angepasst",
                )
            }.onFailure { e ->
                _uiState.update { it.copy(exportOriginalBusy = false) }
                message("Originalquelle konnte nicht gelesen werden: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun updateExportSettings(transform: (ExportSettings) -> ExportSettings) {
        val settings = transform(_uiState.value.exportSettings)
        lastExportSettings = settings
        _uiState.update { it.copy(exportSettings = settings, exportProblem = settings.validate()) }
        viewModelScope.launch {
            val problem = withContext(Dispatchers.Default) { engine.exporter.check(settings) }
            _uiState.update { if (it.exportSettings == settings) it.copy(exportProblem = problem) else it }
        }
    }

    fun startExport() {
        val state = _uiState.value
        val project = state.project ?: return
        state.exportProblem?.let { return message(it) }
        engine.playback.pause()
        if (!engine.exporter.start(project, state.exportSettings)) message("Es läuft bereits ein Export")
    }

    fun cancelExport() = engine.exporter.cancel()

    /** Ergebnis gesehen: zurück zu den Einstellungen. */
    fun acknowledgeExport() = engine.exporter.acknowledge()

    fun export() = openExport()

    // endregion

    private fun updateTrack(trackId: String, transform: (Track) -> Track) {
        val project = _uiState.value.project ?: return
        applyTimeline(TimelineOps.updateTrack(project.timeline, trackId, transform))
    }

    /**
     * Übernimmt eine Bearbeitung. Mit [coalesce] werden fortlaufende Änderungen desselben Reglers
     * (z. B. beim Ziehen eines Faders) zu einem einzigen Undo-Schritt zusammengefasst.
     */
    private fun applyTimeline(timeline: Timeline, coalesce: String? = null) {
        val project = _uiState.value.project ?: return
        if (timeline == project.timeline) return
        val now = System.currentTimeMillis()
        val continues = coalesce != null && coalesce == lastCoalesceKey && now - lastCoalesceAt < COALESCE_WINDOW_MS
        if (!continues) pushHistory(project.timeline) else redoStack.clear()
        lastCoalesceKey = coalesce
        lastCoalesceAt = now
        commit(project.copy(timeline = timeline))
    }

    private var lastCoalesceKey: String? = null
    private var lastCoalesceAt = 0L

    private fun pushHistory(timeline: Timeline) {
        undoStack.addLast(timeline)
        while (undoStack.size > MAX_HISTORY) undoStack.removeFirst()
        redoStack.clear()
    }

    private fun commit(project: Project) {
        val updated = project.revised()
        _uiState.update { state ->
            state.copy(
                project = updated,
                // Während der Maskenbearbeitung gelten Rückgängig/Wiederholen dem Entwurf
                canUndo = if (state.maskEdit != null) maskUndo.isNotEmpty() else undoStack.isNotEmpty(),
                canRedo = if (state.maskEdit != null) maskRedo.isNotEmpty() else redoStack.isNotEmpty(),
                selectedClipIds = state.selectedClipIds.filterTo(mutableSetOf()) { updated.timeline.findClip(it) != null },
                // Wird die vergrößerte Spur gelöscht (z. B. durch Rückgängig), zurück zur Übersicht.
                focusedTrackId = state.focusedTrackId?.takeIf { updated.timeline.track(it) != null },
                subtitleDialogClipId = state.subtitleDialogClipId?.takeIf { updated.timeline.findClip(it) != null },
            ).let { next -> if (next.openEffectId != null && next.openEffect == null) next.copy(openEffectId = null) else next }
                .let { next -> if (next.selectedTransition != null && TransitionEdits.get(updated.timeline, next.selectedTransition) == null) next.copy(selectedTransition = null) else next }
                .let { next ->
                    val keys = next.selectedKeyframes.filterTo(mutableSetOf()) { ref ->
                        val clip = updated.timeline.findClip(ref.clipId)
                        clip != null && AnimTarget.of(ref.targetKey)?.let { target -> clip.keys(target).any { it.sourceUs == ref.sourceUs } } == true
                    }
                    if (keys.size != next.selectedKeyframes.size) next.copy(selectedKeyframes = keys) else next
                }
        }
        studioBase?.let { base ->
            val dirty = LookStudioOps.changed(updated.timeline, base, studioTouched)
            _uiState.update { it.copy(studio = it.studio?.copy(dirty = dirty)) }
        }
        syncEngine(updated)
        _uiState.update { it.copy(saveStatus = it.saveStatus.copy(unsaved = updated.revision > savedRevision)) }
        // Im Vorschau-Editor wird erst beim Übernehmen gespeichert
        if (_uiState.value.studio != null) return
        // Speichern zusammenfassen: bei schnellen Änderungen (Reglerzug) wird nur der jeweils neueste
        // Stand geschrieben, nicht jeder Zwischenschritt.
        pendingSave.set(updated)
        saveSignal.trySend(Unit)
    }

    private fun syncEngine(project: Project) {
        engine.playback.load(project)
        engine.audio.load(project)
        engine.video.load(videoProject(project))
        engine.video.setComparison(studioReference, _uiState.value.studio?.split ?: 0.5f)
    }

    /** Meldung von außen (z. B. Dateizugriff im Bildschirm). */
    fun reportMessage(text: String) = message(text)

    private fun message(text: String) {
        _events.trySend(EditorEvent.Message(text))
    }

    // region Automatisches Ausschneiden

    /** Bedienfeld geöffnet: ohne Auswahl gleich die Objekte im aktuellen Bild erkennen. */
    private fun onCutoutOpened() {
        val clip = _uiState.value.motionClip ?: return
        if (clip.cutout == null && cutoutAvailable) detectCutoutObjects()
    }

    /** Objekte im Bild am Abspielkopf erkennen (Abspielkopf außerhalb des Clips: an den Clipanfang). */
    fun detectCutoutObjects() {
        val project = _uiState.value.project ?: return
        val clip = motionClipOrMessage() ?: return
        if (!cutoutAvailable) return message("Die KI-Modelle fehlen in dieser App-Version")
        if (playheadFrame() !in clip.startUs until clip.endUs) seekTo(clip.startUs)
        val at = sourceAtPlayhead(clip)
        engine.cutout.detect(project, clip.id, at) { us, list ->
            _uiState.update { it.copy(cutoutCandidates = list, cutoutCandidatesUs = us, cutoutCandidatesClip = clip.id, cutoutTool = CutoutTool.SELECT) }
        }
    }

    /** Erkanntes Objekt übernehmen und die Masken für den ganzen Clip berechnen. */
    fun selectCutoutCandidate(candidate: CutoutCandidate) {
        val project = _uiState.value.project ?: return
        val clip = motionClipOrMessage() ?: return
        if (project.timeline.trackOf(clip.id)?.isLocked == true) return lockedMessage()
        val result = CutoutEdits.select(project.timeline, clip.id, candidate.target) ?: return
        applyTimeline(result)
        analyzeCutout()
    }

    /** Auswahl per Tipp ins Bild ([x], [y] normiert im Quellbild). */
    fun selectCutoutAt(x: Float, y: Float) {
        val project = _uiState.value.project ?: return
        val clip = motionClipOrMessage() ?: return
        if (!cutoutAvailable) return message("Die KI-Modelle fehlen in dieser App-Version")
        if (isCutoutBusy()) return message("Bitte warten, bis die laufende Berechnung fertig ist")
        engine.cutout.selectAt(project, clip.id, sourceAtPlayhead(clip), x, y) { candidate ->
            if (candidate == null) message("An dieser Stelle wurde kein Objekt gefunden") else selectCutoutCandidate(candidate)
        }
    }

    private fun isCutoutBusy(): Boolean = cutoutState.value is CutoutState.Running

    /** Masken berechnen bzw. eine angehaltene Berechnung fortsetzen. */
    fun analyzeCutout() {
        val project = _uiState.value.project ?: return
        val clip = motionClipOrMessage() ?: return
        val cutout = clip.cutout ?: return message("Wähle zuerst ein Objekt aus")
        engine.cutout.analyze(project, clip.id) { analysis -> applyCutoutAnalysis(clip.id, cutout.target, analysis) }
    }

    fun stopCutout() = engine.cutout.stop()

    /**
     * Ergebnis übernehmen – nur, wenn das Objekt noch dasselbe ist (sonst wurde inzwischen neu gewählt).
     * Kein eigener Rückgängig-Schritt: das Ergebnis gehört zur Auswahl bzw. Korrektur davor.
     */
    private fun applyCutoutAnalysis(clipId: String, target: CutoutTarget, analysis: CutoutAnalysis) {
        val project = _uiState.value.project ?: return
        val clip = project.timeline.findClip(clipId) ?: return
        if (clip.cutout?.target != target) return
        val result = CutoutEdits.setAnalysis(project.timeline, clipId, analysis) ?: return
        commit(project.copy(timeline = result))
    }

    fun setCutoutSettings(coalesce: String?, change: (CutoutSettings) -> CutoutSettings) {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.motionClip ?: return
        val cutout = clip.cutout ?: return
        CutoutEdits.setSettings(project.timeline, clip.id, change(cutout.settings))?.let { applyTimeline(it, coalesce = coalesce?.let { c -> "cutout:${clip.id}:$c" }) }
    }

    fun setCutoutEnabled(enabled: Boolean) {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.motionClip ?: return
        CutoutEdits.setEnabled(project.timeline, clip.id, enabled)?.let { applyTimeline(it) }
    }

    /** Freistellung entfernen: der Clip ist wieder vollständig sichtbar (Masken bleiben für Rückgängig erhalten). */
    fun removeCutout() {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.motionClip ?: return
        if ((cutoutState.value as? CutoutState.Running)?.clipId == clip.id) engine.cutout.stop()
        CutoutEdits.remove(project.timeline, clip.id)?.let { applyTimeline(it) }
        _uiState.update { it.copy(cutoutTool = CutoutTool.SELECT, previewZoom = PreviewZoom()) }
    }

    fun setCutoutTool(tool: CutoutTool) = _uiState.update { it.copy(cutoutTool = tool) }

    fun setCutoutBrushRadius(radius: Float) = _uiState.update { it.copy(cutoutBrushRadius = radius.coerceIn(0.004f, 0.1f)) }

    fun setCutoutSpread(frames: Int) = _uiState.update { it.copy(cutoutSpread = frames.coerceIn(0, 60)) }

    fun setPreviewZoom(zoom: PreviewZoom) = _uiState.update { it.copy(previewZoom = zoom.clamped()) }

    /**
     * Pinselkorrektur am aktuellen Bild ([points] normiert im Quellbild, x/y abwechselnd): wird
     * gespeichert und die betroffenen Bilder werden neu berechnet (Korrekturbild genau, die
     * Nachbarbilder folgen dem Objekt).
     */
    fun addCutoutStroke(points: List<Float>, add: Boolean) {
        val project = _uiState.value.project ?: return
        val clip = motionClipOrMessage() ?: return
        val cutout = clip.cutout ?: return
        if (cutout.analysis == null) return message("Erst die Masken berechnen, dann korrigieren")
        if (isCutoutBusy()) return message("Bitte warten, bis die laufende Berechnung fertig ist")
        if (points.size < 2) return
        val state = _uiState.value
        val stroke = CutoutStroke(newId(), sourceAtPlayhead(clip), add, state.cutoutBrushRadius, points, state.cutoutSpread)
        val result = CutoutEdits.addStroke(project.timeline, clip.id, stroke) ?: return lockedMessage()
        applyTimeline(result)
        recomputeCutout(clip.id, listOf(stroke))
    }

    /** Alle Korrekturen verwerfen und deren Bilder neu berechnen. */
    fun clearCutoutStrokes() {
        val project = _uiState.value.project ?: return
        val clip = _uiState.value.motionClip ?: return
        val strokes = clip.cutout?.corrections.orEmpty()
        if (strokes.isEmpty()) return
        if (isCutoutBusy()) return message("Bitte warten, bis die laufende Berechnung fertig ist")
        CutoutEdits.clearStrokes(project.timeline, clip.id)?.let { applyTimeline(it) }
        recomputeCutout(clip.id, strokes)
    }

    private fun recomputeCutout(clipId: String, strokes: List<CutoutStroke>) {
        val project = _uiState.value.project ?: return
        val clip = project.timeline.findClip(clipId) ?: return
        val cutout = clip.cutout ?: return
        val analysis = cutout.analysis ?: return
        val frameUs = if (analysis.frameCount > 1) (analysis.endUs - analysis.startUs) / (analysis.frameCount - 1) else 33_333L
        val clipEnd = clip.sourceInUs + clip.sourceDurationUs
        val ranges = strokes.map { CutoutEdits.affectedRange(it, frameUs, clip.sourceInUs, clipEnd) }
        val from = ranges.minOf { it.first }
        val to = ranges.maxOf { it.last }
        engine.cutout.recompute(project, clipId, strokes.last().sourceUs, from, to) { result -> applyCutoutAnalysis(clipId, cutout.target, result) }
    }

    // endregion

    private fun newId(): String = UUID.randomUUID().toString()

    override fun onCleared() {
        // Letzter Stand samt Ansicht (nicht im offenen Vorschau-Editor: dort gilt Abbrechen)
        val state = _uiState.value
        if (state.studio == null && state.project != null) pendingSave.compareAndSet(null, state.project)
        saveSignal.trySend(Unit)
        sfxPreview?.release()
        saveSignal.close() // ausstehenden Stand noch schreiben, dann endet die Speicher-Schleife
        engine.release()
    }

    companion object {
        /** Längster Text, der beim Anlegen über „Text“ einem Videoclip zugeordnet wird. */
        const val TEXT_FOR_CLIP_MAX_US = 10_000_000L
        private const val MAX_HISTORY = 100
        private const val COALESCE_WINDOW_MS = 1_500L

        /** Ohne weitere Reglerbewegung so lange, bis die Vorschau wieder in voller Qualität rechnet. */
        private const val DRAFT_IDLE_MS = 450L

        /** Automatisch speichern alle 20 s (wenn sich etwas geändert hat). */
        private const val AUTOSAVE_INTERVAL_MS = 20_000L
        private const val DRAFT_RELEASE_MS = 200L
    }
}
