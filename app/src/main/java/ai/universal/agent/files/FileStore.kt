package ai.universal.agent.files

import ai.universal.agent.Attachment
import ai.universal.agent.InputFile
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

/** All file I/O and decoding must be run off the main thread. */
object FileStore {
    private fun directory(context: Context, id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(context.filesDir, "attachments/$id")
    }

    internal fun local(context: Context, file: Attachment): File {
        require(file.name == DocumentText.safeName(file.name))
        return File(directory(context, file.id), file.name)
    }

    internal fun contentUri(context: Context, file: Attachment): Uri {
        val path = local(context, file)
        require(path.isFile) { "本地文件已不存在" }
        return FileProvider.getUriForFile(context, context.packageName + ".files", path)
    }

    fun delete(context: Context, file: Attachment) {
        val path = local(context, file)
        if (!path.exists() || path.delete()) path.parentFile?.delete()
    }

    fun generate(context: Context, name: String, text: String): Attachment {
        val type = DocumentText.generatedType(name, text)
        return write(context, name) { target ->
            target.writeText(text, Charsets.UTF_8)
            check(target.readText(Charsets.UTF_8) == text) { "文件写入验证失败" }
            type
        }
    }

    fun importFile(context: Context, uri: Uri): Attachment {
        require(uri.scheme == "content") { "请通过相册或系统文件选择器添加附件" }
        require(uri.authority?.substringAfterLast('@') != context.packageName + ".files" ||
            uri.pathSegments.firstOrNull() == "camera") { "不支持此文件来源" }
        val resolver = context.contentResolver
        val displayName = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: "附件"
        val name = DocumentText.safeName(displayName)
        val suppliedType = runCatching { resolver.getType(uri) }.getOrNull().orEmpty()
        return write(context, name) { target ->
            val count = requireNotNull(resolver.openInputStream(uri)) { "文件无法打开，请重新选择" }.use { source ->
                target.outputStream().use { sink ->
                    DocumentText.copyBounded(source, sink, DocumentText.MAX_BYTES, "单个附件不能超过 12 MB")
                }
            }
            require(count > 0) { "所选文件为空" }
            val type = detect(target, suppliedType)
            when {
                type.startsWith("image/") -> decodeImage(target, 160).recycle()
                type == "application/pdf" -> require(count <= DocumentText.PDF_BYTES) { "请选择 4 MB 以内的 PDF" }
                else -> DocumentText.read(target, type)
            }
            type
        }
    }

    private fun write(context: Context, name: String, writer: (File) -> String): Attachment {
        val id = UUID.randomUUID().toString()
        val dir = directory(context, id)
        check(dir.mkdirs()) { "无法创建本地附件目录" }
        val file = File(dir, name)
        var completed = false
        try {
            val type = writer(file)
            check(file.isFile && file.length() > 0) { "附件保存失败" }
            return Attachment(id, name, type, file.length()).also { completed = true }
        } finally {
            if (!completed) {
                file.delete()
                dir.delete()
            }
        }
    }

    private fun detect(file: File, suppliedType: String): String {
        val header = ByteArray(5)
        file.inputStream().use { it.read(header) }
        val ext = file.extension.lowercase()
        if (header.contentEquals("%PDF-".toByteArray())) return "application/pdf"
        if (ext == "pdf" || suppliedType == "application/pdf") error("无法识别此 PDF，请重新选择")
        if (ext == "docx" || suppliedType == DocumentText.WORD) return DocumentText.WORD
        if (ext == "pptx" || suppliedType == DocumentText.SLIDES) return DocumentText.SLIDES
        val bitmap = bounds(file)
        if (bitmap.outWidth > 0 && bitmap.outHeight > 0) {
            require(bitmap.outMimeType in setOf("image/jpeg", "image/png", "image/gif", "image/webp")) {
                "请将图片转成 JPEG、PNG、GIF 或 WebP 格式"
            }
            return bitmap.outMimeType
        }
        require(!suppliedType.startsWith("image/")) { "图片损坏或格式不受支持" }
        return when (ext) {
            "md", "markdown" -> "text/markdown"
            "csv" -> "text/csv"
            else -> "text/plain"
        }
    }

    fun input(context: Context, file: Attachment): InputFile {
        val path = local(context, file)
        require(path.isFile && path.length() == file.size && file.size in 1L..DocumentText.MAX_BYTES.toLong()) {
            "找不到完整附件，请重新添加"
        }
        if (file.mime.startsWith("image/")) {
            // Flatten the first frame onto white. Re-encoding excludes the source photo's EXIF/GPS.
            val image = decodeImage(path, 1600)
            try {
                val output = ByteArrayOutputStream()
                check(image.compress(Bitmap.CompressFormat.JPEG, 85, output)) { "图片压缩失败" }
                val name = file.name.substringBeforeLast('.') + ".jpg"
                return InputFile(name, "image/jpeg", dataUrl = dataUrl("image/jpeg", output.toByteArray()))
            } finally {
                image.recycle()
            }
        }
        if (file.mime == "application/pdf") {
            require(file.size <= DocumentText.PDF_BYTES) { "请选择 4 MB 以内的 PDF" }
            return InputFile(file.name, file.mime, dataUrl = dataUrl(file.mime, path.readBytes()))
        }
        return InputFile(file.name, file.mime, text = DocumentText.read(path, file.mime))
    }

    private fun dataUrl(type: String, bytes: ByteArray): String =
        "data:$type;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun bounds(file: File): BitmapFactory.Options = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.path, this)
    }

    internal fun decodeImage(file: File, maxSide: Int): Bitmap {
        val options = bounds(file)
        val side = maxOf(options.outWidth, options.outHeight)
        require(side in 1..32768 && options.outWidth.toLong() * options.outHeight in 1L..100_000_000L) {
            "图片过大或无法解码"
        }
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (side / options.inSampleSize > maxSide * 1.5f) options.inSampleSize *= 2
        val source = requireNotNull(BitmapFactory.decodeFile(file.path, options)) { "图片解码失败" }
        try {
            val exif = runCatching { ExifInterface(file) }.getOrNull()
            val transform = Matrix()
            if (exif?.isFlipped == true) transform.setScale(-1f, 1f)
            transform.postRotate(exif?.rotationDegrees?.toFloat() ?: 0f)
            val scale = minOf(1f, maxSide.toFloat() / maxOf(source.width, source.height))
            transform.postScale(scale, scale)
            val box = android.graphics.RectF(0f, 0f, source.width.toFloat(), source.height.toFloat())
            transform.mapRect(box)
            transform.postTranslate(-box.left, -box.top)
            val result = Bitmap.createBitmap(
                box.width().roundToInt().coerceAtLeast(1),
                box.height().roundToInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
            Canvas(result).apply {
                drawColor(Color.WHITE)
                drawBitmap(source, transform, Paint(Paint.FILTER_BITMAP_FLAG))
            }
            return result
        } finally {
            source.recycle()
        }
    }
}
