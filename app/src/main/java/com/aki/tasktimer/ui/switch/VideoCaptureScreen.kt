package com.aki.tasktimer.ui.switch

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aki.tasktimer.data.video.VideoStore
import com.aki.tasktimer.ui.component.SecondaryButton
import com.aki.tasktimer.ui.theme.Accent
import com.aki.tasktimer.ui.theme.Ink
import com.aki.tasktimer.ui.theme.Mono
import com.aki.tasktimer.ui.theme.OnAccent
import com.aki.tasktimer.ui.theme.OnInk
import com.aki.tasktimer.ui.theme.OnInkMuted
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * 2秒動画の全画面撮影。プレビューは全画面、操作は右手の親指が届く右下に集約する。
 *
 * 音声は録らない（RECORD_AUDIO を宣言しない）。シャッターを押すと 2.0 秒で自動停止し、
 * 保存できたら [onCaptured] に動画の URI（content://）を返して閉じる。
 */
@Composable
fun VideoCaptureScreen(
    sessionId: Long,
    videoStore: VideoStore,
    onCaptured: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val previewView = remember(context) {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { allowed -> granted = allowed }
    LaunchedEffect(Unit) {
        if (!granted) requestPermission.launch(Manifest.permission.CAMERA)
    }

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var bindError by remember { mutableStateOf<String?>(null) }

    if (granted) {
        DisposableEffect(lensFacing, lifecycleOwner) {
            val future = ProcessCameraProvider.getInstance(context)
            val listener = Runnable {
                try {
                    val provider = future.get()
                    cameraProvider = provider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val recorder = Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(Quality.HD))
                        .build()
                    val capture = VideoCapture.withOutput(recorder)
                    capture.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
                    val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                    videoCapture = capture
                } catch (e: Exception) {
                    bindError = "カメラを起動できませんでした"
                }
            }
            future.addListener(listener, executor)
            onDispose {
                runCatching { cameraProvider?.unbindAll() }
                videoCapture = null
            }
        }
    }

    var isRecording by remember { mutableStateOf(false) }
    var recordingStarted by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }

    val startRecording = {
        val capture = videoCapture
        if (capture == null) {
            error = "カメラの準備ができていません"
        } else {
            try {
                val pending = capture.output.prepareRecording(
                    context,
                    videoStore.newOutputOptions(sessionId),
                )
                recording = pending.start(executor) { event ->
                    when (event) {
                        is VideoRecordEvent.Start -> recordingStarted = true
                        is VideoRecordEvent.Finalize -> {
                            isRecording = false
                            recordingStarted = false
                            val outputUri = event.outputResults.outputUri
                            if (event.hasError()) {
                                if (outputUri != Uri.EMPTY) videoStore.delete(outputUri.toString())
                                error = "録画に失敗しました"
                            } else {
                                onCaptured(outputUri.toString())
                            }
                        }
                    }
                }
                isRecording = true
                progress = 0f
            } catch (e: Exception) {
                error = "録画を開始できませんでした"
            }
        }
    }

    // 録画が実際に始まってから止める。カメラの開始待ちが約0.2秒あるので、2.2秒で止めて
    // ファイルの中身が約2.0秒になるようにする。
    LaunchedEffect(recordingStarted) {
        if (!recordingStarted) return@LaunchedEffect
        val started = System.currentTimeMillis()
        while (recordingStarted) {
            val elapsed = System.currentTimeMillis() - started
            progress = (elapsed / 2000f).coerceIn(0f, 1f)
            if (elapsed >= 2200L) break
            delay(16)
        }
        runCatching { recording?.stop() }
    }

    BackHandler(enabled = true) {
        if (!isRecording) onClose()
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

            if (isRecording) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp)
                        .clip(CircleShape)
                        .background(Ink.copy(alpha = 0.7f))
                        .border(1.dp, Accent, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Accent))
                    Text(
                        text = String.format(Locale.US, "REC %.1f / 2.0s", progress * 2f),
                        color = OnInk,
                        fontSize = 10.sp,
                        fontFamily = Mono,
                    )
                }
            } else {
                Text(
                    text = if (lensFacing == CameraSelector.LENS_FACING_BACK) "背面カメラ" else "前面カメラ",
                    color = OnInkMuted,
                    fontSize = 10.sp,
                    fontFamily = Mono,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 16.dp)
                        .clip(CircleShape)
                        .background(Ink.copy(alpha = 0.5f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            Text(
                text = if (isRecording) "録画中は閉じる・切替を無効化" else "押すと2秒録画 → 自動停止",
                color = OnInkMuted,
                fontSize = 10.sp,
                fontFamily = Mono,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 120.dp),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(16.dp),
            ) {
                RoundIconButton(
                    icon = Icons.Default.Close,
                    description = "閉じる",
                    enabled = !isRecording,
                    onClick = onClose,
                )
                RoundIconButton(
                    icon = Icons.Default.Refresh,
                    description = "前面/背面を切り替え",
                    enabled = !isRecording,
                    onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                    },
                )
                Shutter(
                    isRecording = isRecording,
                    progress = progress,
                    enabled = !isRecording,
                    onClick = startRecording,
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize().padding(24.dp),
            ) {
                Text(
                    text = "カメラを許可すると2秒動画を撮れます",
                    color = OnInk,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(16.dp))
                SecondaryButton(
                    text = "設定を開く",
                    onClick = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    },
                )
                Spacer(Modifier.height(8.dp))
                SecondaryButton(text = "閉じる", onClick = onClose)
            }
        }
    }

    (error ?: bindError)?.let { message ->
        AlertDialog(
            onDismissRequest = {
                error = null
                bindError = null
                onClose()
            },
            title = { Text("2秒動画") },
            text = { Text(message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        error = null
                        bindError = null
                        onClose()
                    },
                ) { Text("閉じる") }
            },
        )
    }
}

@Composable
private fun RoundIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Ink.copy(alpha = 0.6f))
            .border(1.dp, if (enabled) OnInk else OnInkMuted, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) OnInk else OnInkMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun Shutter(
    isRecording: Boolean,
    progress: Float,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(96.dp),
    ) {
        if (isRecording) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawArc(
                    color = Accent,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(78.dp)
                .clip(CircleShape)
                .background(Accent)
                .clickable(enabled = enabled, onClick = onClick),
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(Ink),
            )
        }
    }
}
