package org.schabi.newpipe.cast

import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.mediarouter.app.MediaRouteChooserDialog
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.cast.framework.media.NotificationOptions
import com.google.android.gms.common.images.WebImage
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.helper.PlayerHolder
import org.schabi.newpipe.util.ExtractorHelper

/** Tells the Cast framework to use Google's default receiver: no receiver app of our own. */
class ChromecastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions {
        val notification = NotificationOptions.Builder()
            .setTargetActivityClassName(MainActivity::class.java.name)
            .build()
        return CastOptions.Builder()
            .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .setCastMediaOptions(
                CastMediaOptions.Builder().setNotificationOptions(notification).build()
            )
            .setStopReceiverApplicationWhenEndingSession(true)
            .build()
    }

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

/**
 * Casting to a TV or Chromecast through Google Cast. The video goes through [HlsRelay] on the
 * phone: HLS (HD, separate audio) when the service offers it, else a single-file stream.
 */
object Chromecast {
    private const val TAG = "Chromecast"

    private data class Pending(val serviceId: Int, val url: String, val positionMs: Long)

    private var pending: Pending? = null
    private var listening = false

    private fun castContext(context: Context): CastContext? = try {
        @Suppress("DEPRECATION")
        CastContext.getSharedInstance(context.applicationContext)
    } catch (e: Exception) {
        // no Google Play services on this device
        Log.w(TAG, "Cast unavailable: $e")
        null
    }

    /** The TV currently casting to, if any. */
    fun connectedDeviceName(context: Context): String? {
        val session = castContext(context)?.sessionManager?.currentCastSession ?: return null
        return if (session.isConnected) session.castDevice?.friendlyName else null
    }

    /** Pick a TV, then play [url] on it from [positionMs]. */
    fun pickAndCast(activity: AppCompatActivity, serviceId: Int, url: String, positionMs: Long) {
        val cc = castContext(activity)
        if (cc == null) {
            Toast.makeText(activity, R.string.playt_cast_unavailable, Toast.LENGTH_LONG).show()
            return
        }
        listen(activity.applicationContext, cc)
        pending = Pending(serviceId, url, positionMs)
        val session = cc.sessionManager.currentCastSession
        if (session != null && session.isConnected) {
            loadPending(activity.applicationContext, session)
            return
        }
        val selector = cc.mergedSelector ?: return
        MediaRouteChooserDialog(activity).apply { routeSelector = selector }.show()
    }

    /** Stop casting and hang up. */
    fun stop(context: Context) {
        castContext(context)?.sessionManager?.endCurrentSession(true)
        HlsRelay.stop()
    }

    private fun listen(app: Context, cc: CastContext) {
        if (listening) return
        listening = true
        cc.sessionManager.addSessionManagerListener(object : SessionManagerListener<CastSession> {
            override fun onSessionStarted(session: CastSession, sessionId: String) =
                loadPending(app, session)

            override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) =
                loadPending(app, session)

            override fun onSessionEnded(session: CastSession, error: Int) = HlsRelay.stop()
            override fun onSessionStartFailed(session: CastSession, error: Int) {
                pending = null
                Toast.makeText(app, R.string.playt_cast_failed, Toast.LENGTH_LONG).show()
            }

            override fun onSessionStarting(session: CastSession) {}
            override fun onSessionEnding(session: CastSession) {}
            override fun onSessionResuming(session: CastSession, sessionId: String) {}
            override fun onSessionResumeFailed(session: CastSession, error: Int) {}
            override fun onSessionSuspended(session: CastSession, reason: Int) {}
        }, CastSession::class.java)
    }

    private fun loadPending(app: Context, session: CastSession) {
        val p = pending ?: return
        pending = null
        ExtractorHelper.getStreamInfo(p.serviceId, p.url, false)
            .subscribeOn(Schedulers.io())
            .map { info -> info to media(info, session) }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ (info, media) ->
                if (media == null) {
                    Toast.makeText(app, R.string.playt_cast_no_stream, Toast.LENGTH_LONG).show()
                    return@subscribe
                }
                val client = session.remoteMediaClient ?: return@subscribe
                client.load(
                    MediaLoadRequestData.Builder()
                        .setMediaInfo(media)
                        .setAutoplay(true)
                        .setCurrentTime(if (info.streamType.isLive()) 0 else p.positionMs)
                        .build()
                )
                // the TV plays it now: pause the phone
                PlayerHolder.getInstance().player?.pause()
                Toast.makeText(
                    app, app.getString(R.string.playt_casting_to,
                        session.castDevice?.friendlyName ?: "TV"), Toast.LENGTH_SHORT
                ).show()
            }, { e ->
                Log.w(TAG, "cast load failed", e)
                Toast.makeText(app, R.string.playt_cast_failed, Toast.LENGTH_LONG).show()
            })
    }

    private fun StreamType.isLive() =
        this == StreamType.LIVE_STREAM || this == StreamType.AUDIO_LIVE_STREAM

    /** What the TV should load, through the relay; null when nothing castable exists. */
    private fun media(info: StreamInfo, session: CastSession): MediaInfo? {
        if (!HlsRelay.start(session.castDevice?.inetAddress)) return null
        val hls = info.hlsUrl
        val (url, type) = if (!hls.isNullOrEmpty()) {
            HlsRelay.playlistUrl(hls) to "application/x-mpegURL"
        } else {
            val file = info.videoStreams
                .filter { it.isUrl && it.content.isNotEmpty() }
                .maxByOrNull { it.resolution.filter(Char::isDigit).take(4).toIntOrNull() ?: 0 }
                ?: return null
            HlsRelay.fileUrl(file.content) to (file.format?.mimeType ?: "video/mp4")
        }
        val meta = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, info.name)
            putString(MediaMetadata.KEY_SUBTITLE, info.uploaderName)
            info.thumbnailUrl?.takeIf { it.isNotEmpty() }?.let { addImage(WebImage(Uri.parse(it))) }
        }
        return MediaInfo.Builder(url)
            .setStreamType(
                if (info.streamType.isLive()) MediaInfo.STREAM_TYPE_LIVE
                else MediaInfo.STREAM_TYPE_BUFFERED
            )
            .setContentType(type)
            .setMetadata(meta)
            .build()
    }
}
