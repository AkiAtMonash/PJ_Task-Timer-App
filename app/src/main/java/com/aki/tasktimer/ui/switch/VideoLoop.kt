package com.aki.tasktimer.ui.switch

import android.net.Uri
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.aki.tasktimer.data.video.isContentRef
import java.io.File

/**
 * 2秒動画の自動ループ再生。
 *
 * VideoView（SurfaceView）は Compose の画面階層に描画されず、角丸の箱の中で真っ黒になった。
 * TextureView なら普通の View として描画され、Compose の角丸・背景の中でも映像が出る。
 * 回転メタデータ（縦撮り）は ExoPlayer が処理する。
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoLoop(path: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val textureView = remember(context) { TextureView(context) }
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }
    DisposableEffect(player, path) {
        val uri = if (isContentRef(path)) Uri.parse(path) else Uri.fromFile(File(path))
        player.setVideoTextureView(textureView)
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.play()
        onDispose {
            runCatching { player.stop() }
            runCatching { player.clearVideoTextureView(textureView) }
        }
    }

    AndroidView(factory = { textureView }, modifier = modifier)
}
