package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable
import java.text.Normalizer
import java.util.Locale

/**
 * Ein Soundeffekt der projektübergreifenden SFX-Bibliothek. Die Audiodatei liegt als Kopie
 * ([fileName]) im SFX-Ordner der App; das Original wird beim Import nur gelesen.
 */
@Serializable
data class SoundEffect(
    val id: String,
    /** Anzeigename (umbenennbar). */
    val name: String,
    /** Dateiname der Kopie im SFX-Ordner, z. B. `sfx-1a2b3c4d.wav`. */
    val fileName: String,
    /** Name der importierten Originaldatei. */
    val originalName: String,
    val format: MediaFileFormat? = null,
    val durationUs: Long,
    val fileSizeBytes: Long = 0L,
    val sampleRate: Int? = null,
    val channelCount: Int? = null,
    val audioCodec: String? = null,
    val bitrate: Int? = null,
    val category: String? = null,
    val importedAt: Long = 0L,
) {
    /** WAV, MP3, AAC oder M4A (AAC im MP4-Container) – nach der Dateiendung. */
    val formatLabel: String
        get() = if (fileName.endsWith(".m4a", ignoreCase = true)) "M4A" else format?.label ?: fileName.substringAfterLast('.').uppercase()
}

/** Inhalt der Bibliothek, gespeichert als `library.json` im SFX-Ordner. */
@Serializable
data class SfxLibrary(
    val effects: List<SoundEffect> = emptyList(),
    val categories: List<String> = emptyList(),
    val version: Int = 1,
) {
    fun effect(id: String): SoundEffect? = effects.firstOrNull { it.id == id }
}

/** Reine Bearbeitungen der Bibliothek (ohne Dateizugriff). */
object SfxLibraryOps {
    const val MAX_NAME_LENGTH = 80

    /** Dateiendungen, die als Soundeffekt importiert werden. */
    val supportedExtensions = listOf("wav", "wave", "mp3", "aac", "m4a")
    const val SUPPORTED_LABEL = "WAV, MP3, AAC, M4A"

    /** Breiter Filter für den Dateidialog; das genaue Format wird nach der Auswahl geprüft. */
    val pickerMimeTypes: Array<String> = arrayOf("audio/*")

    /** Audioformat einer Datei oder null, wenn sie kein unterstützter Soundeffekt ist. */
    fun formatOf(fileName: String?, mimeType: String?): MediaFileFormat? {
        val extension = fileName?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotEmpty() }
        if (extension != null && extension !in supportedExtensions) {
            // Bekannte Endung, aber kein Audio (z. B. .ogg, .mp4) → nicht unterstützt
            if (MediaFileFormat.detect(null, fileName)?.type != MediaType.AUDIO) return null
        }
        return MediaFileFormat.detect(mimeType, fileName)?.takeIf { it.type == MediaType.AUDIO }
    }

    /** Anzeigename aus dem Dateinamen: ohne Endung, Unterstriche als Leerzeichen. */
    fun displayName(fileName: String): String =
        fileName.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { "Soundeffekt" }.take(MAX_NAME_LENGTH)

    fun rename(library: SfxLibrary, id: String, name: String): SfxLibrary {
        val clean = name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH)
        if (clean.isEmpty()) return library
        return library.copy(effects = library.effects.map { if (it.id == id) it.copy(name = clean) else it })
    }

    fun remove(library: SfxLibrary, id: String): SfxLibrary =
        library.copy(effects = library.effects.filterNot { it.id == id })

    /** Kategorie zuweisen; null = ohne Kategorie. Unbekannte Kategorien werden angelegt. */
    fun setCategory(library: SfxLibrary, id: String, category: String?): SfxLibrary {
        val clean = category?.trim()?.takeIf { it.isNotEmpty() }
        val withCategory = if (clean != null) addCategory(library, clean) else library
        val canonical = clean?.let { c -> withCategory.categories.first { it.equals(c, ignoreCase = true) } }
        return withCategory.copy(effects = withCategory.effects.map { if (it.id == id) it.copy(category = canonical) else it })
    }

    /** Neue Kategorie (ohne Duplikate, Groß-/Kleinschreibung egal); alphabetisch sortiert. */
    fun addCategory(library: SfxLibrary, name: String): SfxLibrary {
        val clean = name.trim().replace(Regex("\\s+"), " ").take(40)
        if (clean.isEmpty() || library.categories.any { it.equals(clean, ignoreCase = true) }) return library
        return library.copy(categories = (library.categories + clean).sortedWith(String.CASE_INSENSITIVE_ORDER))
    }

    /** Kategorie löschen; ihre Soundeffekte bleiben erhalten (ohne Kategorie). */
    fun removeCategory(library: SfxLibrary, name: String): SfxLibrary = library.copy(
        categories = library.categories.filterNot { it == name },
        effects = library.effects.map { if (it.category == name) it.copy(category = null) else it },
    )

    /**
     * Suche: alle Wörter von [query] müssen in Name, Originaldateiname, Kategorie oder Format vorkommen
     * (ohne Rücksicht auf Groß-/Kleinschreibung und Umlaute). [category] filtert zusätzlich;
     * [UNCATEGORIZED] = nur Soundeffekte ohne Kategorie. Ergebnis alphabetisch.
     */
    fun search(library: SfxLibrary, query: String, category: String? = null): List<SoundEffect> {
        val words = normalize(query).split(' ').filter { it.isNotEmpty() }
        return library.effects
            .filter { effect ->
                when (category) {
                    null -> true
                    UNCATEGORIZED -> effect.category == null
                    else -> effect.category == category
                }
            }
            .filter { effect ->
                val haystack = normalize("${effect.name} ${effect.originalName} ${effect.category.orEmpty()} ${effect.formatLabel}")
                words.all { it in haystack }
            }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    const val UNCATEGORIZED = "\u0000ohne"

    private fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.GERMAN), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace('ß', 's')
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
}

/** Verwendung eines Soundeffekts in einem Projekt (für Lösch-Hinweise und Aufräumen). */
object SfxUsage {
    /** Asset-ID eines Soundeffekts im Medienpool eines Projekts (gleich bei jedem Einfügen). */
    fun assetId(effectId: String) = "sfx-$effectId"

    /** Projekte, deren Medienpool den Soundeffekt (bzw. seine Datei [uri]) enthält. */
    fun projectsUsing(projects: List<Project>, effectId: String, uri: String): List<Project> =
        projects.filter { project -> project.mediaPool.any { it.sfxId == effectId || it.uri == uri } }

    /** Alle Datei-URIs, auf die irgendein Projekt verweist. */
    fun referencedUris(projects: List<Project>): Set<String> =
        projects.flatMapTo(mutableSetOf()) { project -> project.mediaPool.map { it.uri } }
}

/** Einfügen eines Soundeffekts in die Timeline. */
object SfxPlacement {
    data class Result(val project: Project, val clipId: String, val trackId: String, val startUs: Long, val addedTrack: Boolean)

    /** Medienpool-Eintrag für einen Soundeffekt; die Datei bleibt im SFX-Ordner der App. */
    fun assetFor(effect: SoundEffect, uri: String): MediaAsset = MediaAsset(
        id = SfxUsage.assetId(effect.id),
        uri = uri,
        name = effect.name,
        type = MediaType.AUDIO,
        durationUs = effect.durationUs,
        hasAudio = true,
        format = effect.format,
        fileSizeBytes = effect.fileSizeBytes,
        audioCodec = effect.audioCodec,
        sampleRate = effect.sampleRate,
        channelCount = effect.channelCount,
        bitrate = effect.bitrate,
        importedAt = effect.importedAt,
        sfxId = effect.id,
    )

    /**
     * Legt [effect] als normalen Audioclip auf [trackId] bei [atUs] (auf ein Bild gerundet) an.
     * Ist dort kein Platz oder die Spur gesperrt, weicht der Clip auf die nächste freie Audiospur aus
     * (höhere Nummern zuerst); notfalls entsteht eine neue Audiospur. Der Soundeffekt kommt einmal in
     * den Medienpool (mehrfaches Einfügen nutzt denselben Eintrag).
     *
     * @return null, wenn [trackId] keine Audiospur ist oder der Soundeffekt keine Länge hat
     */
    fun add(project: Project, effect: SoundEffect, uri: String, trackId: String, atUs: Long, newId: () -> String): Result? {
        val timeline = project.timeline
        val target = timeline.track(trackId)?.takeIf { it.type == TrackType.AUDIO } ?: return null
        if (effect.durationUs <= 0) return null
        val frameRate = project.settings.frameRate
        val frame = Timecode.frameIndex(atUs.coerceAtLeast(0L) + Timecode.frameStartUs(1, frameRate) / 2, frameRate)
        val start = Timecode.frameStartUs(frame, frameRate)
        val duration = effect.durationUs

        val ordered = ClipEdits.tracksOfTypeAscending(timeline, TrackType.AUDIO)
        val index = ordered.indexOfFirst { it.id == target.id }
        val candidates = listOf(target) + ordered.drop(index + 1) + ordered.take(index.coerceAtLeast(0))
        var working = timeline
        var track = candidates.firstOrNull { !it.isLocked && TimelineOps.isFree(it, start, duration) }
        var addedTrack = false
        if (track == null) {
            working = TimelineOps.addTrack(working, TrackType.AUDIO)
            track = working.tracks.last { it.type == TrackType.AUDIO && timeline.track(it.id) == null }
            addedTrack = true
        }
        val asset = project.mediaPool.firstOrNull { it.sfxId == effect.id } ?: assetFor(effect, uri)
        val clip = Clip(
            id = newId(), assetId = asset.id, name = effect.name, type = MediaType.AUDIO,
            startUs = start, durationUs = duration,
        )
        val placedTrack = track
        working = TimelineOps.updateTrack(working, placedTrack.id) { it.copy(clips = (it.clips + clip).sortedBy { c -> c.startUs }) }
        val pool = if (project.mediaPool.any { it.id == asset.id }) project.mediaPool else project.mediaPool + asset
        return Result(project.copy(timeline = working, mediaPool = pool), clip.id, placedTrack.id, start, addedTrack)
    }
}
