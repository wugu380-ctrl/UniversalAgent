package ai.universal.agent.files

import ai.universal.agent.Access
import ai.universal.agent.Profile
import ai.universal.agent.Protocol
import org.junit.Assert.*
import org.junit.Test

class AttachmentOptionsTest {
    private val documents = setOf("text/plain", "text/markdown", "text/csv", DocumentText.WORD, DocumentText.SLIDES)
    private val images = setOf("image/jpeg", "image/png", "image/gif", "image/webp")

    @Test fun localImportKeepsOriginalFileActionWhenVisionIsUnavailable() {
        for (profile in listOf(null, Profile(), Profile(vision = true, pdf = true, protocol = Protocol.MESSAGES),
            Profile(model = "basic"), Access.TENCENT_CODING.fresh().copy(model = "tc-code-latest", vision = true),
            Access.SPARK.fresh().copy(model = "spark-x2.6", vision = true))) {
            assertEquals(listOf(2), attachmentOptions(profile))
            assertEquals(documents, attachmentTypes(profile).toSet())
        }
    }

    @Test fun enabledVisionExposesOnlyDecodableImagesAndPreservesActionIds() {
        val imageModel = Profile(model = "vision", vision = true)
        assertEquals(listOf(0, 1, 2), attachmentOptions(imageModel))
        assertEquals(documents + images, attachmentTypes(imageModel).toSet())
        assertEquals(documents, attachmentTypes(imageModel.copy(vision = false)).toSet())
        assertTrue(attachmentTypes(imageModel).none { '*' in it })
    }

    @Test fun pdfRequiresOptInAndInlineFileSupportSeparatelyFromVision() {
        val glm = Access.GLM.fresh().copy(model = "glm-5.4", protocol = Protocol.CHAT, pdf = true)
        assertEquals(listOf(2), attachmentOptions(glm))
        assertEquals(documents + "application/pdf", attachmentTypes(glm).toSet())
        assertEquals(documents + images + "application/pdf", attachmentTypes(glm.copy(vision = true)).toSet())
        for (profile in listOf(glm.copy(pdf = false), glm.copy(model = "glm-5v-turbo"),
            glm.copy(protocol = Protocol.RESPONSES), Access.DEEPSEEK.fresh().copy(model = "deepseek-chat", pdf = true))) {
            assertEquals(documents, attachmentTypes(profile).toSet())
        }
    }
}
