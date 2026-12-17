package ai.universal.agent.files

import ai.universal.agent.Attachment
import ai.universal.agent.life.AppChooser
import androidx.compose.foundation.horizontalScroll
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun Context.notice(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

private fun Context.launchFile(file: Attachment, share: Boolean) {
    try {
        val uri = FileStore.contentUri(this, file)
        val intent = if (share) {
            Intent(Intent.ACTION_SEND).apply {
                type = file.mime
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(file.name, uri)
            }
        } else {
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, file.mime)
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(intent, if (share) "分享文件" else "打开文件")
        if (share) chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS,
            arrayOf(android.content.ComponentName(this, ai.universal.agent.MainActivity::class.java)))
        startActivity(chooser)
    } catch (_: Exception) {
        notice("无法打开文件，请检查文件是否存在或安装相应应用")
    }
}

@Composable
fun FileCard(file: Attachment, onRemove: (() -> Unit)? = null) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val compact = onRemove != null
    val image = file.mime.startsWith("image/")
    val shape = RoundedCornerShape(if (compact) 13.dp else 18.dp)
    var showPreview by remember(file.id) { mutableStateOf(false) }
    Surface(
        onClick = { showPreview = true },
        shape = shape,
        color = if (compact) colors.primaryContainer else colors.surfaceContainer,
        contentColor = colors.onSurface,
        modifier = Modifier.widthIn(max = if (compact) 192.dp else 320.dp)
    ) {
        Column(Modifier.padding(6.dp)) {
            if (image && !compact) {
                FileImage(file, 650, Modifier.fillMaxWidth().height(158.dp).clip(RoundedCornerShape(13.dp)))
            }
            Row(
                Modifier.heightIn(min = if (compact) 38.dp else 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (image && compact) {
                    FileImage(file, 125, Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)))
                } else if (!image) {
                    Icon(
                        if (file.mime == "application/pdf") Icons.Outlined.PictureAsPdf else Icons.Outlined.Description,
                        contentDescription = null,
                        modifier = Modifier.padding(start = 6.dp).size(if (compact) 21.dp else 28.dp),
                        tint = colors.primary
                    )
                }
                Column(
                    Modifier.padding(horizontal = 9.dp).weight(1f, fill = !compact)
                ) {
                    Text(
                        file.name,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    if (!compact) {
                        Text(
                            Formatter.formatShortFileSize(context, file.size),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                        )
                    }
                }
                if (onRemove != null) {
                    IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.Close, "移除" + file.name, Modifier.size(18.dp))
                    }
                } else {
                    Icon(
                        Icons.Outlined.MoreHoriz, "预览与分享", Modifier.padding(end = 8.dp).size(22.dp),
                        tint = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
    if (showPreview) {
        Preview(file) { showPreview = false }
    }
}

@Composable
private fun Preview(file: Attachment, onClose: () -> Unit) {
    val context = LocalContext.current
    var chooseApp by remember(file.id) { mutableStateOf(false) }
    if (chooseApp) {
        AppChooser(file = file) { chooseApp = false }
        return
    }
    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(file.mime)) { output ->
        if (output != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    require(output.scheme == "content" && output.authority?.substringAfterLast('@') != context.packageName + ".files")
                    FileStore.local(context, file).inputStream().use { source ->
                        checkNotNull(context.contentResolver.openOutputStream(output, "wt")).use { sink ->
                            check(source.copyTo(sink) == file.size)
                        }
                    }
                }
                context.notice("已保存副本")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                context.notice("未能保存，请检查存储空间或更换位置")
            }
        }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.widthIn(max = 680.dp).fillMaxWidth(.94f).fillMaxHeight(.82f),
            color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(24.dp)
        ) {
            Column {
                Row(
                    Modifier.padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        file.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium
                    )
                    IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "关闭预览") }
                }
                HorizontalDivider()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        file.mime.startsWith("image/") -> FileImage(file, 1800, Modifier.fillMaxSize(), zoom = true)
                        file.mime == "application/pdf" -> Column(
                            Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Outlined.PictureAsPdf, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("使用其他应用查看 PDF", Modifier.padding(vertical = 16.dp))
                            FilledTonalButton(onClick = { context.launchFile(file, false) }) { Text("打开 PDF") }
                        }
                        else -> TextPreview(file)
                    }
                }
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    TextButton(onClick = { context.launchFile(file, false) }) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp))
                        Text(" 打开")
                    }
                    TextButton(onClick = { context.launchFile(file, true) }) {
                        Icon(Icons.Outlined.Share, null, Modifier.size(18.dp))
                        Text(" 分享")
                    }
                    TextButton(onClick = { chooseApp = true }) {
                        Icon(Icons.Outlined.Apps, null, Modifier.size(18.dp))
                        Text(" 指定应用")
                    }
                    TextButton(onClick = {
                        runCatching { save.launch(file.name) }.onFailure { context.notice("设备无法打开文件选择器") }
                    }) {
                        Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
                        Text(" 保存")
                    }
                }
            }
        }
    }
}

@Composable
private fun FileImage(file: Attachment, side: Int, modifier: Modifier, zoom: Boolean = false) {
    val context = LocalContext.current
    var bitmap by remember(file.id, side) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file.id, side) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching { FileStore.decodeImage(FileStore.local(context, file), side) }.getOrNull()
        }
    }
    Box(
        modifier.clip(RoundedCornerShape(0.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val preview = bitmap
        if (preview == null) {
            Icon(Icons.Outlined.Image, "图片预览不可用", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            var scale by remember(file.id) { mutableFloatStateOf(1f) }
            var shift by remember(file.id) { mutableStateOf(Offset.Zero) }
            val gesture = rememberTransformableState { factor, pan, _ ->
                scale = (scale * factor).coerceIn(1f, 5f)
                shift = if (scale == 1f) Offset.Zero else shift + pan
            }
            Image(
                preview.asImageBitmap(), file.name,
                modifier = Modifier.fillMaxSize().then(
                    if (zoom) Modifier.graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        val xLimit = size.width * (scale - 1f) / 2f
                        val yLimit = size.height * (scale - 1f) / 2f
                        translationX = shift.x.coerceIn(-xLimit, xLimit)
                        translationY = shift.y.coerceIn(-yLimit, yLimit)
                    }.transformable(gesture) else Modifier
                ),
                contentScale = if (zoom) ContentScale.Fit else ContentScale.Crop
            )
        }
    }
}

@Composable
private fun TextPreview(file: Attachment) {
    val context = LocalContext.current
    var content by remember(file.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(file.id) {
        content = withContext(Dispatchers.IO) {
            runCatching { DocumentText.read(FileStore.local(context, file), file.mime) }
                .getOrElse { "无法读取此文件" }
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp)) {
        if (file.mime == DocumentText.WORD || file.mime == DocumentText.SLIDES) {
            Text("仅预览提取的正文", color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(10.dp))
        }
        val text = content
        when {
            text == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            file.mime == "text/markdown" -> Markdown(text)
            else -> SelectionContainer { Text(text) }
        }
    }
}
