package com.chatmakerpro

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

private fun videoPos(startMs: Long, tMs: Long, durMs: Long): Int = ((startMs + tMs) % maxOf(durMs, 1L)).toInt()

private fun applyCover(tv: TextureView, vw: Int, vh: Int) {
    val w = tv.width.toFloat()
    val h = tv.height.toFloat()
    if (vw <= 0 || vh <= 0 || w <= 0f || h <= 0f) return
    val va = vw.toFloat() / vh
    val ta = w / h
    var sx = 1f
    var sy = 1f
    if (va > ta) sy = ta / va else sx = va / ta
    val k = 1f / minOf(sx, sy)
    val m = Matrix()
    m.setScale(sx * k, sy * k, w / 2f, h / 2f)
    tv.setTransform(m)
}

/** Vídeo de fondo silenciado, recortado a pantalla completa (cover), que arranca en startMs + tMs. */
@Composable
fun BgVideo(uriStr: String, durMs: Long, startMs: Long, tMs: Long, playing: Boolean, modifier: Modifier = Modifier) {
    val player = remember(uriStr) { mutableStateOf<MediaPlayer?>(null) }
    var ready by remember(uriStr) { mutableStateOf(false) }
    val vsize = remember(uriStr) { intArrayOf(0, 0) }

    DisposableEffect(uriStr) {
        onDispose {
            try { player.value?.release() } catch (_: Exception) {}
            player.value = null
        }
    }
    LaunchedEffect(playing, ready) {
        val mp = player.value
        if (mp == null || !ready) return@LaunchedEffect
        try {
            if (playing) {
                mp.seekTo(videoPos(startMs, tMs, durMs), MediaPlayer.SEEK_CLOSEST)
                mp.start()
            } else if (mp.isPlaying) {
                mp.pause()
            }
        } catch (_: Exception) {}
    }
    LaunchedEffect(tMs, playing, ready) {
        val mp = player.value
        if (mp != null && ready && !playing) {
            try { mp.seekTo(videoPos(startMs, tMs, durMs), MediaPlayer.SEEK_CLOSEST) } catch (_: Exception) {}
        }
    }
    AndroidView(modifier = modifier, factory = { c ->
        val tv = TextureView(c)
        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                try {
                    val mp = MediaPlayer()
                    mp.setDataSource(c, Uri.parse(uriStr))
                    mp.setSurface(Surface(st))
                    mp.isLooping = true
                    mp.setVolume(0f, 0f)
                    mp.setOnVideoSizeChangedListener { _, vw, vh ->
                        vsize[0] = vw
                        vsize[1] = vh
                        applyCover(tv, vw, vh)
                    }
                    mp.setOnPreparedListener {
                        it.seekTo(videoPos(startMs, tMs, durMs), MediaPlayer.SEEK_CLOSEST)
                        ready = true
                    }
                    player.value = mp
                    mp.prepareAsync()
                } catch (_: Exception) {}
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) { applyCover(tv, vsize[0], vsize[1]) }
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                try { player.value?.release() } catch (_: Exception) {}
                player.value = null
                ready = false
                return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
        tv
    })
}
