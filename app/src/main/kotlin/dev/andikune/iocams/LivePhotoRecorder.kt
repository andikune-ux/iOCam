package dev.andikune.iocams

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Short rolling Live Photo recorder. Camera2 continuously feeds [inputSurface];
 * encoded H.264/AAC samples are held in a bounded in-memory ring until shutter.
 */
class LivePhotoRecorder(
    private val width: Int,
    private val height: Int,
    private val orientation: Int,
    private val outputFile: File,
    private val hasAudioPermission: () -> Boolean,
    private val onPostrollComplete: () -> Unit = {},
    private val onComplete: (File, Long) -> Unit,
    private val onError: (String) -> Unit
) {
    private data class Sample(
        val track: Int,
        val ptsUs: Long,
        val flags: Int,
        val bytes: ByteArray
    )

    private val lock = Any()
    private val videoSamples = ArrayDeque<Sample>()
    private val audioSamples = ArrayDeque<Sample>()
    private val finishing = AtomicBoolean(false)
    private val shutterMarked = AtomicBoolean(false)
    private var bufferedBytes = 0L
    private var videoFormat: MediaFormat? = null
    private var audioFormat: MediaFormat? = null
    private var videoCodec: MediaCodec? = null
    private var audioCodec: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var encoderSurface: Surface? = null
    private var captureThread: Thread? = null
    private var videoDrainThread: Thread? = null
    private var audioDrainThread: Thread? = null
    @Volatile private var captureEnded = false
    @Volatile private var videoEnded = false
    @Volatile private var audioEnded = false
    @Volatile private var shutterPtsUs = 0L
    @Volatile private var audioClockOffsetUs = 0L

    val inputSurface: Surface
        get() = encoderSurface ?: throw IllegalStateException("Encoder belum disiapkan")

    @SuppressLint("MissingPermission")
    fun start() {
        check(hasAudioPermission()) { "Izin mikrofon belum diberikan" }
        val video = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        videoCodec = video
        val videoConfig = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (width * height * 4).coerceIn(2_000_000, 5_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        video.configure(videoConfig, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoderSurface = video.createInputSurface()
        video.start()

        val sampleRate = 44100
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, channelConfig, AudioFormat.ENCODING_PCM_16BIT)
        require(minBuffer > 0) { "Format perekaman audio tidak didukung" }
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            channelConfig,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer * 2, 8192)
        )
        audioRecord = record
        check(record.state == AudioRecord.STATE_INITIALIZED) { "Mikrofon tidak dapat diinisialisasi" }

        val audio = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        audioCodec = audio
        val audioConfig = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxOf(minBuffer, 8192))
        }
        audio.configure(audioConfig, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        audio.start()

        videoDrainThread = thread(name = "iOCam-LiveVideoDrain") { drainVideo() }
        audioDrainThread = thread(name = "iOCam-LiveAudioDrain") { drainAudio() }
        record.startRecording()
        captureThread = thread(name = "iOCam-LiveAudioCapture") { captureAudio(record, audio, sampleRate) }
    }

    fun markShutter(sensorTimestampNs: Long = System.nanoTime()) {
        if (!shutterMarked.compareAndSet(false, true)) return
        shutterPtsUs = sensorTimestampNs / 1000L
        audioClockOffsetUs = shutterPtsUs - System.nanoTime() / 1000L
        thread(name = "iOCam-LivePhotoFinish") {
            try {
                Thread.sleep(1500L)
                onPostrollComplete()
                finishAndMux()
            } catch (e: Exception) {
                fail(e.message ?: "Gagal menyelesaikan Live Photo")
                releaseCodecs()
            }
        }
    }

    fun abort() {
        if (!finishing.compareAndSet(false, true)) return
        try { audioRecord?.stop() } catch (_: Exception) { }
        thread(name = "iOCam-LivePhotoAbort") {
            try { captureThread?.join(1500L) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
            try { videoCodec?.signalEndOfInputStream() } catch (_: Exception) { }
            try { videoDrainThread?.join(1500L) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
            try { audioDrainThread?.join(1500L) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
            releaseCodecs()
            outputFile.delete()
        }
    }

    @SuppressLint("MissingPermission")
    private fun captureAudio(record: AudioRecord, codec: MediaCodec, sampleRate: Int) {
        val pcm = ByteArray(8192)
        val basePtsUs = System.nanoTime() / 1000L
        var framesQueued = 0L
        try {
            while (!finishing.get()) {
                val count = record.read(pcm, 0, pcm.size)
                if (count <= 0) {
                    if (finishing.get()) break
                    continue
                }
                var offset = 0
                while (offset < count && !finishing.get()) {
                    val index = codec.dequeueInputBuffer(10_000)
                    if (index < 0) continue
                    val input = codec.getInputBuffer(index) ?: continue
                    input.clear()
                    val length = minOf(input.remaining(), count - offset)
                    input.put(pcm, offset, length)
                    val pts = basePtsUs + framesQueued * 1_000_000L / (sampleRate * 2L)
                    codec.queueInputBuffer(index, 0, length, pts, 0)
                    framesQueued += length / 2L
                    offset += length
                }
            }
        } catch (_: Exception) {
        } finally {
            captureEnded = true
            try {
                var attempts = 0
                while (attempts++ < 200) {
                    val index = codec.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        codec.queueInputBuffer(index, 0, 0, basePtsUs + framesQueued * 1_000_000L / (sampleRate * 2L), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        break
                    }
                }
            } catch (_: Exception) { audioEnded = true }
        }
    }

    private fun drainVideo() {
        val codec = videoCodec ?: return
        val info = MediaCodec.BufferInfo()
        try {
            while (!videoEnded) {
                val index = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> videoFormat = codec.outputFormat
                    index >= 0 -> {
                        val buffer = codec.getOutputBuffer(index)
                        if (info.size > 0 && buffer != null && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            addSample(Sample(0, info.presentationTimeUs, info.flags, ByteArray(info.size).also { buffer.get(it) }))
                        }
                        val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(index, false)
                        if (eos) videoEnded = true
                    }
                }
            }
        } catch (_: Exception) {
            videoEnded = true
        }
    }

    private fun drainAudio() {
        val codec = audioCodec ?: return
        val info = MediaCodec.BufferInfo()
        try {
            while (!audioEnded) {
                val index = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> audioFormat = codec.outputFormat
                    index >= 0 -> {
                        val buffer = codec.getOutputBuffer(index)
                        if (info.size > 0 && buffer != null && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            addSample(Sample(1, info.presentationTimeUs, info.flags, ByteArray(info.size).also { buffer.get(it) }))
                        }
                        val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(index, false)
                        if (eos) audioEnded = true
                    }
                }
            }
        } catch (_: Exception) {
            audioEnded = true
        }
    }

    private fun addSample(sample: Sample) {
        synchronized(lock) {
            val queue = if (sample.track == 0) videoSamples else audioSamples
            queue.addLast(sample)
            bufferedBytes += sample.bytes.size
            val newestPts = sample.ptsUs
            while (queue.isNotEmpty() && newestPts - queue.peekFirst().ptsUs > 5_000_000L) {
                bufferedBytes -= queue.removeFirst().bytes.size
            }
            while (bufferedBytes > MAX_BUFFER_BYTES) {
                val firstVideo = videoSamples.peekFirst()
                val firstAudio = audioSamples.peekFirst()
                val removeVideo = firstAudio == null || (firstVideo != null && firstVideo.ptsUs <= firstAudio.ptsUs)
                val removed = if (removeVideo) videoSamples.pollFirst() else audioSamples.pollFirst()
                if (removed != null) bufferedBytes -= removed.bytes.size else break
            }
        }
    }

    private fun finishAndMux() {
        if (!finishing.compareAndSet(false, true)) return
        try {
            try { audioRecord?.stop() } catch (_: Exception) { }
            try { captureThread?.join(1500L) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
            try { videoCodec?.signalEndOfInputStream() } catch (_: Exception) { }
            try { videoDrainThread?.join(4000L) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
            try { audioDrainThread?.join(4000L) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }

            val vFormat = videoFormat ?: throw IllegalStateException("Format video belum tersedia")
            val aFormat = audioFormat ?: throw IllegalStateException("Format audio belum tersedia")
            val video: List<Sample>
            val audio: List<Sample>
            synchronized(lock) {
                video = videoSamples.toList()
                audio = audioSamples.map { it.copy(ptsUs = it.ptsUs + audioClockOffsetUs) }
            }
            val keyframes = video.filter { it.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0 && it.ptsUs <= shutterPtsUs - PREROLL_US }
            val firstVideo = keyframes.maxByOrNull { it.ptsUs } ?: video.firstOrNull { it.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0 }
                ?: throw IllegalStateException("Frame video kunci tidak tersedia")
            val startUs = firstVideo.ptsUs
            val presentationTimestampUs = (shutterPtsUs - startUs).coerceAtLeast(0L)
            val endUs = shutterPtsUs + POSTROLL_US
            val selectedVideo = video.filter { it.ptsUs in startUs..endUs }
            val selectedAudio = audio.filter { it.ptsUs in startUs..endUs }
            if (selectedVideo.isEmpty()) throw IllegalStateException("Buffer video kosong")
            if (selectedAudio.isEmpty()) throw IllegalStateException("Buffer audio kosong")

            outputFile.parentFile?.mkdirs()
            val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                muxer.setOrientationHint(orientation)
                val videoTrack = muxer.addTrack(vFormat)
                val audioTrack = muxer.addTrack(aFormat)
                muxer.start()
                (selectedVideo + selectedAudio).sortedBy { it.ptsUs }.forEach { sample ->
                    val track = if (sample.track == 0) videoTrack else audioTrack
                    val data = ByteBuffer.wrap(sample.bytes)
                    val info = MediaCodec.BufferInfo().apply {
                        set(0, sample.bytes.size, (sample.ptsUs - startUs).coerceAtLeast(0L), sample.flags)
                    }
                    muxer.writeSampleData(track, data, info)
                }
                muxer.stop()
            } finally {
                muxer.release()
            }
            releaseCodecs()
            onComplete(outputFile, presentationTimestampUs)
        } catch (e: Exception) {
            releaseCodecs()
            fail(e.message ?: "Pembuatan Live Photo gagal")
        }
    }

    private fun fail(message: String) {
        outputFile.delete()
        onError(message)
    }

    private fun releaseCodecs() {
        try { audioRecord?.release() } catch (_: Exception) { }
        audioRecord = null
        try { audioCodec?.stop() } catch (_: Exception) { }
        try { audioCodec?.release() } catch (_: Exception) { }
        audioCodec = null
        try { videoCodec?.stop() } catch (_: Exception) { }
        try { videoCodec?.release() } catch (_: Exception) { }
        videoCodec = null
        try { encoderSurface?.release() } catch (_: Exception) { }
        encoderSurface = null
    }

    companion object {
        private const val PREROLL_US = 1_500_000L
        private const val POSTROLL_US = 1_500_000L
        private const val MAX_BUFFER_BYTES = 14L * 1024L * 1024L
    }
}
