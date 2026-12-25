package com.kyant.backdrop.catalog

import android.content.Context
import com.kyant.backdrop.catalog.appstore.music.MusicServices

/**
 * Application-scoped music runtime owned by [PlaybackService] / the process,
 * rather than by [MainActivity]. The service creates it in onCreate and releases
 * it in onDestroy; keeping the bridge, player, cache and coroutine scope here lets
 * playback and queue progression survive Activity destruction.
 */
internal object MusicRuntime {
    @Volatile private var bridge: MusicBridgeImpl? = null

    @Volatile private var player: MusicPlayer? = null

    @Synchronized
    fun ensure(context: Context): MusicBridgeImpl {
        bridge?.let { return it }
        val app = context.applicationContext
        val config = AppConfig(app)
        injectLegacyCookie(app, config)
        val proxy = NeteaseApi(config)
        val direct = NeteaseDirect(config)
        val cache = MusicCache(app)
        // Reuse the runtime-owned player so only one SimpleCache opens the folder.
        val runtimePlayer =
            player ?: MusicPlayer(
                app,
                MusicServices.state,
                { message ->
                    (MusicServices.bridge as? MusicBridgeImpl)?.onPlayerError(message)
                        ?: MusicServices.bridge.showToast(message)
                },
                onEnded = { (MusicServices.bridge as? MusicBridgeImpl)?.onTrackEnded() },
                cacheLimitBytes = config.audioCacheLimitMb.toLong() * 1024L * 1024L,
            ).also { player = it }
        runtimePlayer.onPlayingChanged = { playing ->
            (MusicServices.bridge as? MusicBridgeImpl)?.onPlayerPlayingChanged(playing)
        }
        runtimePlayer.onPlaybackTick = {
            (MusicServices.bridge as? MusicBridgeImpl)?.onPlayerPlaybackTick()
        }
        val created =
            MusicBridgeImpl(
                app,
                config,
                proxy,
                direct,
                cache,
                runtimePlayer,
                openPicker = {
                    AppHost.current?.launchScriptPicker()
                        ?: run { MusicServices.state.toast = "请在应用内打开音源导入" }
                },
            )
        // 先完整初始化再发布，避免并发读者通过 MusicServices.bridge 拿到半成品。
        created.initState()
        MusicServices.installBridge(created)
        bridge = created
        return created
    }

    fun playerOrNull(): MusicPlayer? = player

    @Synchronized
    fun release() {
        val current = bridge ?: return
        bridge = null
        runCatching { current.release() }
        player = null
        MusicServices.resetBridge()
    }
}
