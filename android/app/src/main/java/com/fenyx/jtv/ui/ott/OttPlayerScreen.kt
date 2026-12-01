package com.fenyx.jtv.ui.ott

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.fenyx.jtv.R
import com.fenyx.jtv.data.JioApiClient
import com.fenyx.jtv.data.SettingsManager
import com.fenyx.jtv.player.JioExoPlayerFactory
import com.fenyx.jtv.ui.components.JText
import com.fenyx.jtv.theme.Jtv
import com.fenyx.jtv.ui.components.JtvClickable

/**
 * The premium-VOD player: resolves the item through geturl (stream_type=provider / vod) and plays
 * the Widevine DASH (or plain HLS fallback) on the same tuned ExoPlayer the live channels use.
 *
 * Deliberately separate from TvPlayerScreen: VOD is a file, not live — it wants a seek bar and
 * position rather than a channel strap, so the stock Media3 controller is the right control set.
 */
@OptIn(UnstableApi::class)
@Composable
fun OttPlayerScreen(
    vod: JioApiClient.VodParams,
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }
    val authData by settingsManager.authDataFlow.collectAsState(initial = null)

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    val exoPlayer = remember {
        JioExoPlayerFactory.create(context, preferredAudioLang = "")
    }

    BackHandler { onBack() }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                error = e.message ?: "Playback error"
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) error = null
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(authData, vod) {
        val auth = authData ?: return@LaunchedEffect
        loading = true; error = null
        com.fenyx.jtv.data.OttRepository.playUrl(context, vod, auth)
            .onSuccess { data ->
                val builder = MediaItem.Builder()
                    .setUri(data.streamUrl)
                    .setMimeType(if (data.isMpd) MimeTypes.APPLICATION_MPD else MimeTypes.APPLICATION_M3U8)
                    .setMediaMetadata(
                        androidx.media3.common.MediaMetadata.Builder().setTitle(title).build()
                    )
                if (data.isMpd && data.licenseUrl.isNotEmpty() && !data.licenseUrl.startsWith("jwk:")) {
                    builder.setDrmConfiguration(
                        MediaItem.DrmConfiguration.Builder(androidx.media3.common.C.WIDEVINE_UUID)
                            .setLicenseUri(data.licenseUrl)
                            .setLicenseRequestHeaders(data.licenseHeaders)
                            .setPlayClearContentWithoutKey(true)
                            .build()
                    )
                }
                exoPlayer.setMediaItem(builder.build())
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
                loading = false
            }
            .onFailure { e ->
                loading = false
                error = e.message ?: "Couldn't load this title"
            }
    }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true            // VOD: stock seek bar + play controls
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(color = Jtv.colors.acc)
            }
        }
        error?.let { msg ->
            Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    JText(msg, 17.sp, color = Color.White, maxLines = 3)
                    JtvClickable(
                        onClick = onBack,
                        modifier = Modifier.padding(top = 18.dp),
                        container = Jtv.colors.s1,
                    ) { _ ->
                        JText(stringResource(R.string.ott_back), 15.sp, color = Jtv.colors.tx,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 9.dp))
                    }
                }
            }
        }
    }
}
