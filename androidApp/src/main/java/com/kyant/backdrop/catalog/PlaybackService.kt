package com.kyant.backdrop.catalog

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.kyant.backdrop.catalog.appstore.music.MusicServices
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Exposes the current ExoPlayer to Android's native media controls and notification. */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var receiver: BroadcastReceiver? = null
    private var largeArtworkMediaId: String? = null
    private var largeArtworkStamp: Int = -1
    private var largeArtwork: Bitmap? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val listener =
        object : Player.Listener {
            override fun onEvents(
                player: Player,
                events: Player.Events,
            ) {
                updateNotification()
            }

            override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                updateNotification()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateNotification()
            }
        }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Service owns the playback runtime; ensure it exists even when started
        // before/without MainActivity (e.g. system media resumption).
        MusicRuntime.ensure(applicationContext)
        createChannel()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider(this).apply {
                setSmallIcon(android.R.drawable.ic_media_play)
            },
        )
        val player = MusicRuntime.playerOrNull()?.exoPlayer ?: return
        val contentIntent =
            PendingIntent.getActivity(
                this,
                0,
                appLaunchIntent(),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        session =
            MediaSession
                .Builder(this, BridgePlayer(player))
                .setSessionActivity(contentIntent)
                .setCallback(
                    object : MediaSession.Callback {
                        override fun onPlayerCommandRequest(
                            session: MediaSession,
                            controller: MediaSession.ControllerInfo,
                            command: Int,
                        ): Int {
                            if (command == Player.COMMAND_SEEK_TO_NEXT ||
                                command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
                            ) {
                                MusicServices.bridge.next()
                                return SessionResult.RESULT_SUCCESS
                            }
                            if (command == Player.COMMAND_SEEK_TO_PREVIOUS ||
                                command == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
                            ) {
                                MusicServices.bridge.previous()
                                return SessionResult.RESULT_SUCCESS
                            }
                            return super.onPlayerCommandRequest(session, controller, command)
                        }

                        override fun onMediaButtonEvent(
                            session: MediaSession,
                            controllerInfo: MediaSession.ControllerInfo,
                            intent: Intent,
                        ): Boolean {
                            val event = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                            when (event?.keyCode) {
                                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                                    MusicServices.bridge.next()
                                    return true
                                }

                                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                                    MusicServices.bridge.previous()
                                    return true
                                }
                            }
                            return super.onMediaButtonEvent(session, controllerInfo, intent)
                        }

                        override fun onPlaybackResumption(
                            session: MediaSession,
                            controllerInfo: MediaSession.ControllerInfo,
                        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                            val bridge = MusicServices.bridge as? MusicBridgeImpl
                            if (bridge == null) {
                                future.set(MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L))
                                return future
                            }
                            serviceScope.launch {
                                val result =
                                    try {
                                        bridge.buildResumptionMediaItem()
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Throwable) {
                                        null
                                    }
                                if (!future.isDone) {
                                    future.set(
                                        if (result != null) {
                                            MediaSession.MediaItemsWithStartPosition(
                                                listOf(result.first),
                                                0,
                                                result.second,
                                            )
                                        } else {
                                            MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
                                        },
                                    )
                                }
                            }
                            return future
                        }
                    },
                ).build()
        player.addListener(listener)
        val filter =
            IntentFilter().apply {
                addAction(ACTION_PREVIOUS)
                addAction(ACTION_TOGGLE)
                addAction(ACTION_NEXT)
            }
        receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    when (intent.action) {
                        ACTION_TOGGLE -> MusicRuntime.playerOrNull()?.toggle()
                        ACTION_PREVIOUS -> MusicServices.bridge.previous()
                        ACTION_NEXT -> MusicServices.bridge.next()
                    }
                    updateNotification()
                }
            }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        startMediaForeground()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Product policy: swiping the task keeps playback running while audio is
        // active; when paused there is no reason to keep the service/player alive.
        val playing = MusicRuntime.playerOrNull()?.exoPlayer?.isPlaying == true
        if (!playing) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        serviceScope.cancel()
        runCatching { receiver?.let { unregisterReceiver(it) } }
        receiver = null
        session?.player?.removeListener(listener)
        session?.release()
        session = null
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        MusicRuntime.release()
        super.onDestroy()
    }

    private fun startMediaForeground() {
        val notification = buildNotification() ?: return
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(ID, notification)
        }
    }

    private fun updateNotification() {
        val notification = buildNotification() ?: return
        runCatching {
            getSystemService(NotificationManager::class.java).notify(ID, notification)
        }
    }

    private fun buildNotification(): Notification? {
        val player = MusicRuntime.playerOrNull()?.exoPlayer ?: return null
        val token = session?.platformToken ?: return null
        val metadata = player.currentMediaItem?.mediaMetadata
        val title = metadata?.title ?: lastSong?.name ?: "音乐"
        val artist = metadata?.artist ?: lastSong?.artist ?: ""
        val contentIntent =
            PendingIntent.getActivity(
                this,
                0,
                appLaunchIntent(),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        fun action(
            action: String,
            icon: Int,
            request: Int,
        ): Notification.Action =
            Notification.Action
                .Builder(
                    android.graphics.drawable.Icon
                        .createWithResource(this, icon),
                    action,
                    PendingIntent.getBroadcast(
                        this,
                        request,
                        Intent(this, MediaActionReceiver::class.java).setAction(action),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                ).build()
        val style =
            Notification
                .MediaStyle()
                .setMediaSession(token)
                .setShowActionsInCompactView(0, 1, 2)
        val builder =
            if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(this, CHANNEL)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }
        val artwork = artworkBitmap(player)
        if (artwork != null) {
            builder.setLargeIcon(
                android.graphics.drawable.Icon
                    .createWithBitmap(artwork),
            )
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(contentIntent)
            .setStyle(style)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(action(ACTION_PREVIOUS, android.R.drawable.ic_media_previous, 1))
            .addAction(
                action(
                    ACTION_TOGGLE,
                    if (player.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    2,
                ),
            ).addAction(action(ACTION_NEXT, android.R.drawable.ic_media_next, 3))
            .build()
    }

    /** 通知大图标复用 MediaMetadata 里已加载的本地封面字节；切歌后按 mediaId + 内容指纹更新。 */
    private fun artworkBitmap(player: Player): Bitmap? {
        val item = player.currentMediaItem ?: return null
        val metadata = item.mediaMetadata
        val data = metadata.artworkData
        val uri = metadata.artworkUri
        val stamp = data?.contentHashCode() ?: uri?.hashCode() ?: 0
        if (item.mediaId == largeArtworkMediaId && stamp == largeArtworkStamp) return largeArtwork
        val bitmap =
            when {
                data != null && data.isNotEmpty() -> {
                    runCatching { BitmapFactory.decodeByteArray(data, 0, data.size) }.getOrNull()
                }

                uri != null -> {
                    runCatching {
                        contentResolver.openInputStream(uri)?.use { stream -> BitmapFactory.decodeStream(stream) }
                    }.getOrNull()
                }

                else -> {
                    null
                }
            }
        largeArtworkMediaId = item.mediaId
        largeArtworkStamp = stamp
        largeArtwork = bitmap
        return bitmap
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "媒体播放", NotificationManager.IMPORTANCE_LOW).apply {
                description = "系统媒体控制与播放通知"
                setShowBadge(false)
            },
        )
    }

    private fun appLaunchIntent(): Intent =
        packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setPackage(packageName)
            }

    companion object {
        @Volatile private var instance: PlaybackService? = null

        @Volatile private var lastSong: Song? = null

        fun refresh(song: Song? = null) {
            if (song != null) lastSong = song
            instance?.updateNotification()
        }

        private const val CHANNEL = "media_playback"
        private const val ID = 3001
        const val ACTION_PREVIOUS = "com.asmusic.app.media.PREVIOUS"
        const val ACTION_TOGGLE = "com.asmusic.app.media.TOGGLE"
        const val ACTION_NEXT = "com.asmusic.app.media.NEXT"
    }
}

@UnstableApi
private class BridgePlayer(
    player: Player,
) : ForwardingPlayer(player) {
    override fun getAvailableCommands(): Player.Commands =
        super
            .getAvailableCommands()
            .buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()

    override fun hasNextMediaItem(): Boolean = true

    override fun hasPreviousMediaItem(): Boolean = true

    override fun play() {
        // Route system media play through the retry-aware entry so a network
        // failure can be recovered from the lock screen / notification too.
        MusicRuntime.playerOrNull()?.resumePlay() ?: super.play()
    }

    override fun pause() {
        MusicRuntime.playerOrNull()?.pause() ?: super.pause()
    }

    override fun seekToNext() {
        MusicServices.bridge.next()
    }

    override fun seekToPrevious() {
        MusicServices.bridge.previous()
    }
}

/** Broadcast target for the media-style notification buttons. */
class MediaActionReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.action) {
            PlaybackService.ACTION_TOGGLE -> MusicRuntime.playerOrNull()?.toggle()
            PlaybackService.ACTION_PREVIOUS -> MusicServices.bridge.previous()
            PlaybackService.ACTION_NEXT -> MusicServices.bridge.next()
        }
    }
}
