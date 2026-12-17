package ai.universal.agent.life

import ai.universal.agent.Attachment
import ai.universal.agent.Draft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal fun Draft.combineShare(text: String, attachments: Int): Draft {
    require(attachments in 0..3 && files.size + attachments <= 3) { "合并后超过 3 个附件，请先移除附件或另开对话。" }
    val combined = listOf(sharedText, text).filter { it.isNotBlank() }.joinToString("\n\n")
    require(combined.length <= 64_000) { "分享文字合计超过 64000 个字符，请缩短后再试。" }
    require(text.isNotBlank() || attachments > 0) { "分享内容为空。" }
    return copy(sharedText = combined)
}

// Stage all files before publishing. The rollback also covers cancellation just after the IO
// block returns, when withContext can discard the result of a completed copy.
internal suspend fun <T> importBatch(
    sources: List<T>,
    read: (T) -> Attachment,
    remove: (Attachment) -> Unit,
    commit: (List<Attachment>) -> Unit
) {
    val staged = mutableListOf<Attachment>()
    var published = false
    try {
        withContext(Dispatchers.IO) {
            for (source in sources) {
                currentCoroutineContext().ensureActive()
                staged.add(read(source))
            }
        }
        currentCoroutineContext().ensureActive()
        commit(staged.toList())
        published = true
    } finally {
        if (!published && staged.isNotEmpty()) withContext(NonCancellable + Dispatchers.IO) {
            staged.forEach { runCatching { remove(it) } }
        }
    }
}
