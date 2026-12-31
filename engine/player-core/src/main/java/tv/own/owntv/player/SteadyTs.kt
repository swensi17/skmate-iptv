package tv.own.owntv.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.ForwardingExtractorOutput
import androidx.media3.extractor.ForwardingExtractorsFactory
import androidx.media3.extractor.ForwardingTrackOutput
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.ts.TsExtractor

/** [readers], of which the one for MPEG-TS gives its samples by a [SteadyClock]. For a live stream alone: an archive is sought by its marks. */
@OptIn(UnstableApi::class)
internal class SteadyReaders(readers: ExtractorsFactory, private val onJump: (byMs: Long) -> Unit) : ForwardingExtractorsFactory(readers) {
    override fun createExtractors(): Array<Extractor> = steady(super.createExtractors())

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
        steady(super.createExtractors(uri, responseHeaders))

    private fun steady(all: Array<Extractor>): Array<Extractor> =
        Array(all.size) { i -> all[i].let { if (it is TsExtractor) SteadyTs(it, SteadyClock(onJump)) else it } }
}

@OptIn(UnstableApi::class)
private class SteadyTs(ts: Extractor, private val clock: SteadyClock) : ForwardingExtractor(ts) {
    override fun init(output: ExtractorOutput) = super.init(SteadyOutput(output, clock))

    override fun seek(position: Long, timeUs: Long) {
        clock.reset()
        super.seek(position, timeUs)
    }
}

@OptIn(UnstableApi::class)
internal class SteadyOutput(output: ExtractorOutput, private val clock: SteadyClock) : ForwardingExtractorOutput(output) {
    override fun track(id: Int, type: Int): TrackOutput = SteadyTrack(super.track(id, type), clock.Track())
}

@OptIn(UnstableApi::class)
private class SteadyTrack(output: TrackOutput, private val clock: SteadyClock.Track) : ForwardingTrackOutput(output) {
    override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) =
        super.sampleMetadata(if (timeUs == C.TIME_UNSET) timeUs else clock.steady(timeUs), flags, size, offset, cryptoData)
}
