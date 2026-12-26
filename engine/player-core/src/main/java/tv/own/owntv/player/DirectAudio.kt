package tv.own.owntv.player

import android.content.Context
import android.media.AudioFormat
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities
import org.videolan.libvlc.MediaPlayer

/**
 * "Straight to the amplifier": Dolby and DTS leave the box as they came, for the soundbar or receiver to decode. Off
 * unless the viewer turned it on. On, only what the output now says it takes goes undecoded, the rest plays as always.
 */
@OptIn(UnstableApi::class)
internal object DirectAudio {
    private val ENCODINGS = linkedMapOf(
        MimeTypes.AUDIO_AC3 to AudioFormat.ENCODING_AC3,
        MimeTypes.AUDIO_E_AC3 to AudioFormat.ENCODING_E_AC3,
        MimeTypes.AUDIO_DTS to AudioFormat.ENCODING_DTS,
        MimeTypes.AUDIO_DTS_HD to AudioFormat.ENCODING_DTS_HD,
        MimeTypes.AUDIO_TRUEHD to AudioFormat.ENCODING_DOLBY_TRUEHD,
    )

    /** libVLC's name for an output that takes these formats undecoded, or null when it [takes] none of them. */
    fun vlcDevice(takes: (String) -> Boolean): String? {
        val flags = ENCODINGS.filterKeys(takes).values.fold(0L) { all, encoding -> all or (1L shl encoding) }
        return if (flags == 0L) null else "encoded:$flags"
    }

    fun takesAny(context: Context): Boolean = ENCODINGS.keys.any { outputTakes(context, it) }

    /** Whether the output in use now (HDMI, ARC) takes [mime] undecoded. */
    fun outputTakes(context: Context, mime: String): Boolean = runCatching {
        AudioCapabilities.getCapabilities(context, OWNTV_MEDIA_AUDIO, null, emptyList())
            .isPassthroughPlaybackSupported(Format.Builder().setSampleMimeType(mime).build(), OWNTV_MEDIA_AUDIO)
    }.getOrDefault(false)
}

/** Something that decodes Dolby or DTS itself (a receiver, a soundbar, the TV) is on the output in use now. */
fun amplifierConnected(context: Context): Boolean = DirectAudio.takesAny(context)

/** Which way libVLC's sound goes. Called on the control thread: asking the output is a call to another process. */
@OptIn(UnstableApi::class)
internal class LiveSoundRoute(private val context: Context) {
    private var routed: MediaPlayer? = null
    private var device: String? = null

    /** [direct]: wanted by the viewer and heard now. A stream sent undecoded has no volume, so a muted one is decoded. */
    fun apply(p: MediaPlayer, direct: Boolean) {
        val before = if (routed === p) device else null
        val now = if (direct) DirectAudio.vlcDevice { DirectAudio.outputTakes(context, it) } else null
        routed = p
        device = now
        if (now == before) return
        LiveDiagnosticsLog.event("sound: ${now ?: "decoded"}")
        p.setAudioOutputDevice(now)
    }
}
