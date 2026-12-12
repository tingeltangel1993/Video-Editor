package com.tingeltangel.videoeditor.feature.editor

import com.tingeltangel.videoeditor.core.model.MaskDraft
import com.tingeltangel.videoeditor.core.model.MaskDrafts

/**
 * Offene Bearbeitung im Bedienfeld „Maske“ (Maske erstellen).
 *
 * - **Bearbeiten** ([preview] = false): Die Vorschau zeigt das vollständige, unveränderte
 *   Originalbild des Clips ([MaskDrafts.editView]); die Masken liegen nur als Umriss und
 *   halbtransparente Überlagerung darüber. Alle Werkzeuge ändern nur den [draft].
 * - **Vorschau** ([preview] = true): Die Vorschau zeigt die Timeline mit dem Entwurf
 *   ([MaskDrafts.apply]) – dieselbe Masken-Pipeline wie Wiedergabe und Export; außerhalb der Maske
 *   scheinen die Spuren darunter bzw. ein Schachbrett durch.
 *
 * Erst „Übernehmen“ (Häkchen) schreibt den Entwurf in den Clip. [base] ist der bestätigte Stand beim
 * Öffnen: Abbrechen oder Verwerfen lässt ihn unverändert im Projekt.
 */
data class MaskEditState(
    val base: MaskDraft,
    val draft: MaskDraft = base,
    val preview: Boolean = false,
    /** Rückfrage „Verwerfen oder weiter bearbeiten?“ beim Verlassen mit unbestätigten Änderungen. */
    val confirmLeave: Boolean = false,
) {
    val clipId: String get() = draft.clipId

    /** Es gibt Änderungen, die noch nicht übernommen sind. */
    val dirty: Boolean get() = MaskDrafts.changed(draft, base)
}
