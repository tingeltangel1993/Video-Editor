package com.tingeltangel.videoeditor.core.model

import kotlinx.serialization.Serializable

/**
 * Unterstützte Dateiformate für den Import. Die Erkennung bevorzugt die Dateiendung
 * (zuverlässiger, z. B. MOV vs. MP4) und fällt auf den MIME-Typ zurück.
 */
@Serializable
enum class MediaFileFormat(
    val label: String,
    val type: MediaType,
    val extensions: List<String>,
    val mimeTypes: List<String>,
) {
    MP4("MP4", MediaType.VIDEO, listOf("mp4", "m4v"), listOf("video/mp4", "video/x-m4v")),
    MOV("MOV", MediaType.VIDEO, listOf("mov", "qt"), listOf("video/quicktime")),
    WAV("WAV", MediaType.AUDIO, listOf("wav", "wave"), listOf("audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave")),
    MP3("MP3", MediaType.AUDIO, listOf("mp3"), listOf("audio/mpeg", "audio/mp3", "audio/mpeg3", "audio/x-mpeg-3")),
    AAC(
        "AAC", MediaType.AUDIO, listOf("aac", "m4a"),
        listOf("audio/aac", "audio/aac-adts", "audio/x-aac", "audio/mp4", "audio/x-m4a", "audio/m4a"),
    ),
    JPEG("JPG", MediaType.IMAGE, listOf("jpg", "jpeg"), listOf("image/jpeg", "image/jpg", "image/pjpeg")),
    PNG("PNG", MediaType.IMAGE, listOf("png"), listOf("image/png")),
    ;

    companion object {
        /** Breiter Filter für den Dateidialog; das genaue Format wird nach der Auswahl geprüft. */
        val pickerMimeTypes: Array<String> = arrayOf("video/*", "audio/*", "image/*")

        val supportedLabel: String = entries.joinToString(", ") { it.label }

        fun detect(mimeType: String?, fileName: String?): MediaFileFormat? {
            val extension = fileName
                ?.substringAfterLast('.', missingDelimiterValue = "")
                ?.lowercase()
                ?.takeIf { it.isNotEmpty() }
            if (extension != null) {
                entries.firstOrNull { extension in it.extensions }?.let { return it }
            }
            val mime = mimeType?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                ?: return null
            return entries.firstOrNull { mime in it.mimeTypes }
        }
    }
}
