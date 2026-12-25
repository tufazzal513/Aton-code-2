package com.atoncode.app.feature.projects

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atoncode.app.core.files.ProjectFileManager
import com.atoncode.app.core.ui.components.FileTypeIcon
import com.atoncode.app.core.ui.theme.AtonMonoTypography
import com.atoncode.app.core.ui.theme.LocalAtonTokens
import com.atoncode.app.core.ui.theme.IdeColors
import com.atoncode.app.core.ui.theme.IdeDimensions
import com.atoncode.app.core.ui.theme.IdeTypography
import com.atoncode.app.domain.model.FileNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_DECODED_IMAGE_DIM_PX = 2048

private fun calculatePowerOfTwoSampleSize(
    rawWidth: Int,
    rawHeight: Int,
    reqMaxWidth: Int = MAX_DECODED_IMAGE_DIM_PX,
    reqMaxHeight: Int = MAX_DECODED_IMAGE_DIM_PX
): Int {
    var inSampleSize = 1
    if (rawHeight > reqMaxHeight || rawWidth > reqMaxWidth) {
        val halfHeight = rawHeight / 2
        val halfWidth = rawWidth / 2
        while (halfHeight / inSampleSize >= reqMaxHeight && halfWidth / inSampleSize >= reqMaxWidth) {
            inSampleSize *= 2
        }
    }
    return inSampleSize.coerceAtLeast(1)
}

private fun decodeDownsampledBitmap(
    context: android.content.Context,
    uriString: String
): Result<Bitmap> = runCatching {
    val parsedUri = runCatching { Uri.parse(uriString) }.getOrNull()
    val localFile: File? = when {
        parsedUri == null -> File(uriString)
        parsedUri.scheme == "file" -> parsedUri.path?.let { File(it) }
        parsedUri.scheme.isNullOrBlank() -> File(uriString)
        else -> null
    }

    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    if (localFile != null) {
        BitmapFactory.decodeFile(localFile.absolutePath, boundsOpts)
    } else if (parsedUri != null) {
        context.contentResolver.openInputStream(parsedUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: error("Cannot open image stream")
    } else {
        error("Unsupported image location")
    }

    require(boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
        "Unable to read image dimensions"
    }

    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = calculatePowerOfTwoSampleSize(boundsOpts.outWidth, boundsOpts.outHeight)
    }
    val bitmap = if (localFile != null) {
        BitmapFactory.decodeFile(localFile.absolutePath, decodeOpts)
    } else {
        context.contentResolver.openInputStream(parsedUri!!)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }
    bitmap ?: error("Failed to decode image")
}

@Composable
fun ImageViewerPane(
    node: FileNode,
    onOpenWithOtherApp: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val themeTokens = LocalAtonTokens.current
    val ide = IdeColors.current()
    val context = LocalContext.current
    var decodedBitmap by remember(node.uriString) { mutableStateOf<Bitmap?>(null) }
    var decodeError by remember(node.uriString) { mutableStateOf<String?>(null) }
    var isDecoding by remember(node.uriString) { mutableStateOf(true) }
    var scale by remember(node.uriString) { mutableFloatStateOf(1f) }
    var panOffset by remember(node.uriString) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(node.uriString) {
        isDecoding = true
        decodeError = null
        decodedBitmap = null
        scale = 1f
        panOffset = Offset.Zero
        val result = withContext(Dispatchers.IO) {
            decodeDownsampledBitmap(context, node.uriString)
        }
        result.fold(
            onSuccess = { bmp ->
                decodedBitmap = bmp
                isDecoding = false
            },
            onFailure = { err ->
                decodeError = err.message ?: "Unable to decode image"
                isDecoding = false
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ide.editorBg)
            .padding(16.dp)
            .testTag("image_viewer_pane"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ide.panelBg,
            border = BorderStroke(1.dp, ide.border),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .clipToBounds()
                    .pointerInput(node.uriString) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 6f)
                            scale = nextScale
                            panOffset = if (nextScale <= 1.01f) {
                                Offset.Zero
                            } else {
                                panOffset + pan
                            }
                        }
                    }
                    .pointerInput(node.uriString) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    panOffset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isDecoding -> {
                        CircularProgressIndicator()
                    }
                    decodedBitmap != null -> {
                        val bmp = decodedBitmap!!
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = node.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = panOffset.x,
                                    translationY = panOffset.y
                                )
                        )
                        if (scale > 1.05f) {
                            IconButton(
                                onClick = {
                                    scale = 1f
                                    panOffset = Offset.Zero
                                },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ZoomOutMap,
                                    contentDescription = "Reset zoom"
                                )
                            }
                        }
                    }
                    else -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BrokenImage,
                                contentDescription = null,
                                tint = themeTokens.text.secondary,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = decodeError ?: "Unable to preview image",
                                style = MaterialTheme.typography.bodySmall,
                                color = themeTokens.text.secondary
                            )
                        }
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(IdeDimensions.SheetCorner),
            color = ide.panelBg,
            border = BorderStroke(1.dp, ide.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = node.name,
                    style = IdeTypography.toolbarTitle,
                    color = ide.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val dimensionsText = decodedBitmap?.let { " · ${it.width}×${it.height}" }.orEmpty()
                Text(
                    text = "${node.extension.uppercase().ifBlank { "IMAGE" }} · ${ProjectFileManager.formatFileSize(node.sizeBytes)}$dimensionsText",
                    style = AtonMonoTypography.small,
                    color = ide.muted
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenWithOtherApp,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ide.accent,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open")
                    }
                    FilledTonalButton(
                        onClick = onShare,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ide.selection,
                            contentColor = ide.text
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share")
                    }
                }
            }
        }
    }
}

@Composable
fun BinaryFileInfoPane(
    node: FileNode,
    onOpenWithOtherApp: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ide = IdeColors.current()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ide.editorBg)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(IdeDimensions.SheetCorner),
            color = ide.panelBg,
            border = BorderStroke(1.dp, ide.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ide.editorBg,
                    border = BorderStroke(1.dp, ide.border),
                    modifier = Modifier.size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        FileTypeIcon(fileNode = node, size = 30.dp)
                    }
                }
                Text(
                    text = node.name,
                    style = IdeTypography.toolbarTitle,
                    color = ide.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Binary file (${node.extension.uppercase().ifBlank { "BIN" }} · ${ProjectFileManager.formatFileSize(node.sizeBytes)})",
                    style = MaterialTheme.typography.bodySmall,
                    color = ide.muted
                )
                Text(
                    text = node.relativePath,
                    style = AtonMonoTypography.small,
                    color = ide.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenWithOtherApp,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ide.accent,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open")
                    }
                    FilledTonalButton(
                        onClick = onShare,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ide.selection,
                            contentColor = ide.text
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share")
                    }
                }
            }
        }
    }
}
