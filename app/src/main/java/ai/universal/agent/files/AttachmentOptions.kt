package ai.universal.agent.files

import ai.universal.agent.Profile
import ai.universal.agent.supportsPdfInput
import ai.universal.agent.textOnly

private fun canAttachImages(profile: Profile?): Boolean = profile != null &&
    profile.model.isNotBlank() && profile.vision && !profile.textOnly

/** Stable action IDs used by the camera, photo picker and document picker respectively. */
internal fun attachmentOptions(profile: Profile?): List<Int> =
    if (canAttachImages(profile)) listOf(0, 1, 2) else listOf(2)

/** Text and Office documents can be read locally, even without a model. */
internal fun attachmentTypes(profile: Profile?): Array<String> = buildList {
    add("text/plain")
    add("text/markdown")
    add("text/csv")
    add(DocumentText.WORD)
    add(DocumentText.SLIDES)
    if (canAttachImages(profile)) {
        add("image/jpeg")
        add("image/png")
        add("image/gif")
        add("image/webp")
    }
    if (profile != null && profile.model.isNotBlank() && !profile.textOnly &&
        profile.pdf && profile.supportsPdfInput) add("application/pdf")
}.toTypedArray()
