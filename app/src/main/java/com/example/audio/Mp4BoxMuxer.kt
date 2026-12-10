package com.example.audio

import android.media.MediaCodec
import android.media.MediaFormat
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin ISO BMFF (MP4 / M4A) container writer for AAC-LC audio and H.264 AVC video.
 * Streams media payloads directly into the `mdat` box in O(1) memory and writes the `moov`
 * index box on completion, completely avoiding Android's native MPEG4Writer log errors.
 */
internal class Mp4BoxMuxer(
    private val outputFile: File,
    private val isAudioOnlyM4a: Boolean
) : AutoCloseable {

    private data class TrackSample(
        val offset: Long,
        val size: Int,
        val ptsUs: Long,
        val isSync: Boolean
    )

    private var videoWidth: Int = 0
    private var videoHeight: Int = 0
    private var videoFps: Int = 24
    private val spsList = mutableListOf<ByteArray>()
    private val ppsList = mutableListOf<ByteArray>()
    private var hasVideoTrack = false
    private val videoSamples = mutableListOf<TrackSample>()

    private var audioSampleRate: Int = 44100
    private var audioChannelCount: Int = 2
    private var audioBitrate: Int = 128_000
    private var audioCsd0: ByteArray = byteArrayOf(0x12, 0x10)
    private var hasAudioTrack = false
    private val audioSamples = mutableListOf<TrackSample>()

    private val ftypBytes: ByteArray = buildFtypBox(isAudioOnlyM4a)
    private val mdatOffset: Long = ftypBytes.size.toLong()
    private val fos = FileOutputStream(outputFile)
    private val bos = BufferedOutputStream(fos, 65536)
    private var currentFileOffset: Long = 0L
    private var finished = false
    private var closed = false

    init {
        bos.write(ftypBytes)
        // Placeholder for 32-bit `mdat` size + "mdat"
        bos.write(byteArrayOf(0, 0, 0, 0, 'm'.code.toByte(), 'd'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte()))
        currentFileOffset = ftypBytes.size.toLong() + 8L
    }

    fun configureVideoTrack(format: MediaFormat, width: Int, height: Int, fps: Int = 24) {
        val csd0 = format.getByteBuffer("csd-0")?.let { bufferToByteArray(it) }
        val csd1 = format.getByteBuffer("csd-1")?.let { bufferToByteArray(it) }
        configureVideoParams(width = width, height = height, fps = fps, csd0 = csd0, csd1 = csd1)
    }

    internal fun configureVideoParams(
        width: Int,
        height: Int,
        fps: Int = 24,
        csd0: ByteArray? = null,
        csd1: ByteArray? = null
    ) {
        hasVideoTrack = true
        videoWidth = width
        videoHeight = height
        videoFps = fps.coerceIn(1, 120)

        csd0?.let { ingestAvcConfigBytes(it) }
        csd1?.let { ingestAvcConfigBytes(it) }
    }

    fun ingestAvcConfigBytes(configBytes: ByteArray) {
        val nalus = splitAnnexBNalUnits(configBytes)
        for (nalu in nalus) {
            if (nalu.isEmpty()) continue
            when (nalu[0].toInt() and 0x1F) {
                7 -> if (spsList.none { it.contentEquals(nalu) }) spsList.add(nalu)
                8 -> if (ppsList.none { it.contentEquals(nalu) }) ppsList.add(nalu)
            }
        }
    }

    fun configureAudioTrack(format: MediaFormat, fallbackSampleRate: Int = 44100, fallbackChannels: Int = 2) {
        val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else {
            fallbackSampleRate
        }
        val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        } else {
            fallbackChannels
        }
        val bitrate = if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
            format.getInteger(MediaFormat.KEY_BIT_RATE)
        } else {
            128_000
        }
        val csd0 = format.getByteBuffer("csd-0")?.let { bufferToByteArray(it) }
        configureAudioParams(
            sampleRate = sampleRate,
            channelCount = channels,
            bitrate = bitrate,
            csd0 = csd0
        )
    }

    internal fun configureAudioParams(
        sampleRate: Int = 44100,
        channelCount: Int = 2,
        bitrate: Int = 128_000,
        csd0: ByteArray? = null
    ) {
        hasAudioTrack = true
        audioSampleRate = sampleRate.coerceAtLeast(8000)
        audioChannelCount = channelCount.coerceIn(1, 2)
        audioBitrate = bitrate.coerceAtLeast(16_000)
        if (csd0 != null && csd0.isNotEmpty()) {
            audioCsd0 = csd0
        }
    }

    fun writeVideoSample(rawBytes: ByteArray, ptsUs: Long, flags: Int) {
        if (rawBytes.isEmpty()) return
        if (spsList.isEmpty() || ppsList.isEmpty()) {
            ingestAvcConfigBytes(rawBytes)
        }
        val avccBytes = annexBToAvcc(rawBytes)
        if (avccBytes.isEmpty()) return

        val sampleOffset = currentFileOffset
        bos.write(avccBytes)
        currentFileOffset += avccBytes.size

        val isIdr = (flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0 || containsIdrNalu(rawBytes)
        videoSamples.add(
            TrackSample(
                offset = sampleOffset,
                size = avccBytes.size,
                ptsUs = ptsUs.coerceAtLeast(0L),
                isSync = isIdr
            )
        )
    }

    fun writeAudioSample(rawBytes: ByteArray, ptsUs: Long) {
        if (rawBytes.isEmpty()) return
        val sampleOffset = currentFileOffset
        bos.write(rawBytes)
        currentFileOffset += rawBytes.size

        audioSamples.add(
            TrackSample(
                offset = sampleOffset,
                size = rawBytes.size,
                ptsUs = ptsUs.coerceAtLeast(0L),
                isSync = true
            )
        )
    }

    fun finish() {
        if (finished) return
        finished = true

        bos.flush()
        bos.close()
        closed = true

        val mdatSize = (currentFileOffset - mdatOffset).coerceAtLeast(8L)
        if (mdatSize > 0xFFFFFFFFL) {
            throw IllegalStateException("Dosya boyutu standart MP4 sınırını aşıyor")
        }

        val moovBytes = buildMoovBox()
        RandomAccessFile(outputFile, "rw").use { raf ->
            raf.seek(mdatOffset)
            raf.writeInt(mdatSize.toInt())
            raf.seek(currentFileOffset)
            raf.write(moovBytes)
        }
    }

    override fun close() {
        if (!closed) {
            closed = true
            try {
                bos.close()
            } catch (_: Exception) {}
        }
    }

    private fun buildMoovBox(): ByteArray {
        val movieTimescale = 1000L

        val videoTimescale = 90_000L
        val videoDefaultSampleTicks = (videoTimescale / videoFps.toLong()).coerceAtLeast(1L)
        val videoDurations = computeSampleDurations(
            samples = videoSamples,
            trackTimescale = videoTimescale,
            defaultSampleDurationTicks = videoDefaultSampleTicks
        )
        val videoTotalTicks = videoDurations.sum()
        val videoDurationMs = ((videoTotalTicks * movieTimescale) / videoTimescale).coerceAtLeast(0L)

        val audioTimescale = audioSampleRate.toLong().coerceAtLeast(8000L)
        val audioDurations = computeSampleDurations(
            samples = audioSamples,
            trackTimescale = audioTimescale,
            defaultSampleDurationTicks = 1024L
        )
        val audioTotalTicks = audioDurations.sum()
        val audioDurationMs = ((audioTotalTicks * movieTimescale) / audioTimescale).coerceAtLeast(0L)

        val overallDurationMs = maxOf(videoDurationMs, audioDurationMs).coerceAtLeast(1L)
        var nextTrackId = 1

        val videoTrakBytes = if (hasVideoTrack && videoSamples.isNotEmpty()) {
            val id = nextTrackId++
            buildVideoTrakBox(
                trackId = id,
                movieDurationMs = videoDurationMs.coerceAtLeast(1L),
                timescale = videoTimescale,
                trackDurationTicks = videoTotalTicks,
                durations = videoDurations
            )
        } else {
            null
        }

        val audioTrakBytes = if (hasAudioTrack && audioSamples.isNotEmpty()) {
            val id = nextTrackId++
            buildAudioTrakBox(
                trackId = id,
                movieDurationMs = audioDurationMs.coerceAtLeast(1L),
                timescale = audioTimescale,
                trackDurationTicks = audioTotalTicks,
                durations = audioDurations
            )
        } else {
            null
        }

        if (videoTrakBytes == null && audioTrakBytes == null) {
            throw IllegalStateException("Medya parçası yazılamadı")
        }

        return box("moov") { out ->
            out.write(buildMvhdBox(movieTimescale, overallDurationMs, nextTrackId))
            videoTrakBytes?.let { out.write(it) }
            audioTrakBytes?.let { out.write(it) }
        }
    }

    private fun buildMvhdBox(timescale: Long, duration: Long, nextTrackId: Int): ByteArray {
        return fullBox("mvhd", version = 0, flags = 0) { out ->
            out.writeInt(0) // creation_time
            out.writeInt(0) // modification_time
            out.writeInt(timescale.toInt())
            out.writeInt(duration.coerceAtMost(0xFFFFFFFFL).toInt())
            out.writeInt(0x00010000) // rate 1.0
            out.writeShort(0x0100) // volume 1.0
            out.writeShort(0) // reserved
            out.writeInt(0)
            out.writeInt(0)
            writeIdentityMatrix(out)
            repeat(6) { out.writeInt(0) } // pre_defined
            out.writeInt(nextTrackId)
        }
    }

    private fun buildVideoTrakBox(
        trackId: Int,
        movieDurationMs: Long,
        timescale: Long,
        trackDurationTicks: Long,
        durations: LongArray
    ): ByteArray {
        return box("trak") { out ->
            out.write(
                buildTkhdBox(
                    trackId = trackId,
                    duration = movieDurationMs,
                    volume = 0,
                    width = videoWidth,
                    height = videoHeight
                )
            )
            out.write(box("mdia") { mdia ->
                mdia.write(buildMdhdBox(timescale, trackDurationTicks))
                mdia.write(buildHdlrBox("vide", "VideoHandler"))
                mdia.write(box("minf") { minf ->
                    minf.write(buildVmhdBox())
                    minf.write(buildDinfBox())
                    minf.write(buildVideoStblBox(durations))
                })
            })
        }
    }

    private fun buildAudioTrakBox(
        trackId: Int,
        movieDurationMs: Long,
        timescale: Long,
        trackDurationTicks: Long,
        durations: LongArray
    ): ByteArray {
        return box("trak") { out ->
            out.write(
                buildTkhdBox(
                    trackId = trackId,
                    duration = movieDurationMs,
                    volume = 0x0100,
                    width = 0,
                    height = 0
                )
            )
            out.write(box("mdia") { mdia ->
                mdia.write(buildMdhdBox(timescale, trackDurationTicks))
                mdia.write(buildHdlrBox("soun", "SoundHandler"))
                mdia.write(box("minf") { minf ->
                    minf.write(buildSmhdBox())
                    minf.write(buildDinfBox())
                    minf.write(buildAudioStblBox(durations))
                })
            })
        }
    }

    private fun buildTkhdBox(
        trackId: Int,
        duration: Long,
        volume: Int,
        width: Int,
        height: Int
    ): ByteArray {
        // flags = 3 (track_enabled | track_in_movie)
        return fullBox("tkhd", version = 0, flags = 3) { out ->
            out.writeInt(0) // creation_time
            out.writeInt(0) // modification_time
            out.writeInt(trackId)
            out.writeInt(0) // reserved
            out.writeInt(duration.coerceAtMost(0xFFFFFFFFL).toInt())
            out.writeInt(0)
            out.writeInt(0)
            out.writeShort(0) // layer
            out.writeShort(0) // alternate_group
            out.writeShort(volume)
            out.writeShort(0) // reserved
            writeIdentityMatrix(out)
            out.writeInt(width shl 16)
            out.writeInt(height shl 16)
        }
    }

    private fun buildMdhdBox(timescale: Long, duration: Long): ByteArray {
        return fullBox("mdhd", version = 0, flags = 0) { out ->
            out.writeInt(0)
            out.writeInt(0)
            out.writeInt(timescale.toInt())
            out.writeInt(duration.coerceAtMost(0xFFFFFFFFL).toInt())
            out.writeShort(0x55C4) // "und"
            out.writeShort(0)
        }
    }

    private fun buildHdlrBox(handlerType: String, name: String): ByteArray {
        return fullBox("hdlr", version = 0, flags = 0) { out ->
            out.writeInt(0) // pre_defined
            out.write(handlerType.toByteArray(Charsets.US_ASCII), 0, 4)
            out.writeInt(0)
            out.writeInt(0)
            out.writeInt(0)
            out.write(name.toByteArray(Charsets.UTF_8))
            out.writeByte(0)
        }
    }

    private fun buildVmhdBox(): ByteArray {
        return fullBox("vmhd", version = 0, flags = 1) { out ->
            out.writeShort(0) // graphicsmode
            out.writeShort(0)
            out.writeShort(0)
            out.writeShort(0)
        }
    }

    private fun buildSmhdBox(): ByteArray {
        return fullBox("smhd", version = 0, flags = 0) { out ->
            out.writeShort(0) // balance
            out.writeShort(0) // reserved
        }
    }

    private fun buildDinfBox(): ByteArray {
        val urlBox = fullBox("url ", version = 0, flags = 1) {}
        val drefBox = fullBox("dref", version = 0, flags = 0) { out ->
            out.writeInt(1)
            out.write(urlBox)
        }
        return box("dinf") { out ->
            out.write(drefBox)
        }
    }

    private fun buildVideoStblBox(durations: LongArray): ByteArray {
        val avcC = buildAvcCBox()
        val avc1 = box("avc1") { out ->
            repeat(6) { out.writeByte(0) } // reserved
            out.writeShort(1) // data_reference_index
            out.writeShort(0) // pre_defined
            out.writeShort(0) // reserved
            repeat(3) { out.writeInt(0) } // pre_defined
            out.writeShort(videoWidth)
            out.writeShort(videoHeight)
            out.writeInt(0x00480000) // horizresolution 72 dpi
            out.writeInt(0x00480000) // vertresolution 72 dpi
            out.writeInt(0) // reserved
            out.writeShort(1) // frame_count
            repeat(32) { out.writeByte(0) } // compressorname
            out.writeShort(0x0018) // depth 24-bit
            out.writeShort(-1) // pre_defined
            out.write(avcC)
        }
        val stsd = fullBox("stsd", version = 0, flags = 0) { out ->
            out.writeInt(1)
            out.write(avc1)
        }
        val stts = buildSttsBox(durations)
        val stss = buildStssBox(videoSamples)
        val stsc = buildStscBox()
        val stsz = buildStszBox(videoSamples)
        val stco = buildStcoBox(videoSamples)

        return box("stbl") { out ->
            out.write(stsd)
            out.write(stts)
            if (stss != null) out.write(stss)
            out.write(stsc)
            out.write(stsz)
            out.write(stco)
        }
    }

    private fun buildAudioStblBox(durations: LongArray): ByteArray {
        val esds = buildEsdsBox()
        val mp4a = box("mp4a") { out ->
            repeat(6) { out.writeByte(0) } // reserved
            out.writeShort(1) // data_reference_index
            out.writeInt(0) // reserved
            out.writeInt(0) // reserved
            out.writeShort(audioChannelCount)
            out.writeShort(16) // sampleSize
            out.writeShort(0) // pre_defined
            out.writeShort(0) // reserved
            out.writeInt(audioSampleRate shl 16) // 16.16 fixed point
            out.write(esds)
        }
        val stsd = fullBox("stsd", version = 0, flags = 0) { out ->
            out.writeInt(1)
            out.write(mp4a)
        }
        val stts = buildSttsBox(durations)
        val stsc = buildStscBox()
        val stsz = buildStszBox(audioSamples)
        val stco = buildStcoBox(audioSamples)

        return box("stbl") { out ->
            out.write(stsd)
            out.write(stts)
            out.write(stsc)
            out.write(stsz)
            out.write(stco)
        }
    }

    private fun buildAvcCBox(): ByteArray {
        val sps = spsList.firstOrNull() ?: byteArrayOf(0x67, 0x42, 0xC0.toByte(), 0x1F)
        val profile = if (sps.size > 1) sps[1].toInt() and 0xFF else 0x42
        val compat = if (sps.size > 2) sps[2].toInt() and 0xFF else 0xC0
        val level = if (sps.size > 3) sps[3].toInt() and 0xFF else 0x1F

        return box("avcC") { out ->
            out.writeByte(1) // configurationVersion
            out.writeByte(profile) // AVCProfileIndication
            out.writeByte(compat) // profile_compatibility
            out.writeByte(level) // AVCLevelIndication
            out.writeByte(0xFF) // lengthSizeMinusOne = 3 (4-byte length)
            val spsItems = if (spsList.isNotEmpty()) spsList else listOf(sps)
            out.writeByte(0xE0 or (spsItems.size and 0x1F))
            for (s in spsItems) {
                out.writeShort(s.size)
                out.write(s)
            }
            out.writeByte(ppsList.size and 0xFF)
            for (p in ppsList) {
                out.writeShort(p.size)
                out.write(p)
            }
        }
    }

    private fun buildEsdsBox(): ByteArray {
        val csd = audioCsd0
        val decSpecInfoLen = 2 + csd.size
        val decConfigLen = 2 + 13 + decSpecInfoLen
        val slConfigLen = 3
        val esDescPayloadLen = 3 + decConfigLen + slConfigLen

        return fullBox("esds", version = 0, flags = 0) { out ->
            // ES_Descriptor (tag 0x03)
            out.writeByte(0x03)
            out.writeByte(esDescPayloadLen)
            out.writeShort(0x0001) // ES_ID
            out.writeByte(0x00) // flags

            // DecoderConfigDescriptor (tag 0x04)
            out.writeByte(0x04)
            out.writeByte(13 + decSpecInfoLen)
            out.writeByte(0x40) // MPEG-4 Audio (AAC)
            out.writeByte(0x15) // streamType = 5 (Audio) << 2 | 1
            // bufferSizeDB (24-bit)
            out.writeByte(0x00)
            out.writeByte(0x18)
            out.writeByte(0x00)
            out.writeInt(audioBitrate) // maxBitrate
            out.writeInt(audioBitrate) // avgBitrate

            // DecoderSpecificInfo (tag 0x05)
            out.writeByte(0x05)
            out.writeByte(csd.size)
            out.write(csd)

            // SLConfigDescriptor (tag 0x06)
            out.writeByte(0x06)
            out.writeByte(0x01)
            out.writeByte(0x02)
        }
    }

    private fun buildSttsBox(durations: LongArray): ByteArray {
        val runs = mutableListOf<Pair<Int, Int>>()
        for (d in durations) {
            val tick = d.coerceAtLeast(1L).toInt()
            if (runs.isNotEmpty() && runs.last().second == tick) {
                val last = runs.removeAt(runs.lastIndex)
                runs.add((last.first + 1) to tick)
            } else {
                runs.add(1 to tick)
            }
        }
        return fullBox("stts", version = 0, flags = 0) { out ->
            out.writeInt(runs.size)
            for ((count, delta) in runs) {
                out.writeInt(count)
                out.writeInt(delta)
            }
        }
    }

    private fun buildStssBox(samples: List<TrackSample>): ByteArray? {
        val syncIndices = mutableListOf<Int>()
        samples.forEachIndexed { idx, s ->
            if (s.isSync) syncIndices.add(idx + 1)
        }
        if (syncIndices.isEmpty()) return null
        return fullBox("stss", version = 0, flags = 0) { out ->
            out.writeInt(syncIndices.size)
            for (index1Based in syncIndices) {
                out.writeInt(index1Based)
            }
        }
    }

    private fun buildStscBox(): ByteArray {
        return fullBox("stsc", version = 0, flags = 0) { out ->
            out.writeInt(1)
            out.writeInt(1) // first_chunk
            out.writeInt(1) // samples_per_chunk
            out.writeInt(1) // sample_description_index
        }
    }

    private fun buildStszBox(samples: List<TrackSample>): ByteArray {
        return fullBox("stsz", version = 0, flags = 0) { out ->
            out.writeInt(0) // variable sample sizes
            out.writeInt(samples.size)
            for (s in samples) {
                out.writeInt(s.size)
            }
        }
    }

    private fun buildStcoBox(samples: List<TrackSample>): ByteArray {
        return fullBox("stco", version = 0, flags = 0) { out ->
            out.writeInt(samples.size)
            for (s in samples) {
                out.writeInt(s.offset.toInt())
            }
        }
    }

    private fun computeSampleDurations(
        samples: List<TrackSample>,
        trackTimescale: Long,
        defaultSampleDurationTicks: Long
    ): LongArray {
        if (samples.isEmpty()) return LongArray(0)
        val result = LongArray(samples.size)
        for (i in 0 until samples.lastIndex) {
            val deltaUs = (samples[i + 1].ptsUs - samples[i].ptsUs).coerceAtLeast(1L)
            val ticks = ((deltaUs * trackTimescale + 500_000L) / 1_000_000L).coerceAtLeast(1L)
            result[i] = ticks
        }
        result[samples.lastIndex] = defaultSampleDurationTicks.coerceAtLeast(1L)
        return result
    }

    private fun writeIdentityMatrix(out: DataOutputStream) {
        val matrix = intArrayOf(
            0x00010000, 0, 0,
            0, 0x00010000, 0,
            0, 0, 0x40000000
        )
        for (v in matrix) out.writeInt(v)
    }

    private inline fun box(type: String, block: (DataOutputStream) -> Unit): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        block(dos)
        dos.flush()
        val body = baos.toByteArray()
        val total = ByteBuffer.allocate(8 + body.size).order(ByteOrder.BIG_ENDIAN)
        total.putInt(8 + body.size)
        total.put(type.toByteArray(Charsets.US_ASCII), 0, 4)
        total.put(body)
        return total.array()
    }

    private inline fun fullBox(type: String, version: Int, flags: Int, block: (DataOutputStream) -> Unit): ByteArray {
        return box(type) { out ->
            out.writeInt(((version and 0xFF) shl 24) or (flags and 0xFFFFFF))
            block(out)
        }
    }

    private fun buildFtypBox(isM4a: Boolean): ByteArray {
        return box("ftyp") { out ->
            if (isM4a) {
                out.write("M4A ".toByteArray(Charsets.US_ASCII))
                out.writeInt(0)
                out.write("M4A ".toByteArray(Charsets.US_ASCII))
                out.write("mp42".toByteArray(Charsets.US_ASCII))
                out.write("isom".toByteArray(Charsets.US_ASCII))
            } else {
                out.write("isom".toByteArray(Charsets.US_ASCII))
                out.writeInt(0x200)
                out.write("isom".toByteArray(Charsets.US_ASCII))
                out.write("iso2".toByteArray(Charsets.US_ASCII))
                out.write("avc1".toByteArray(Charsets.US_ASCII))
                out.write("mp41".toByteArray(Charsets.US_ASCII))
            }
        }
    }

    private fun bufferToByteArray(buffer: ByteBuffer): ByteArray {
        val dup = buffer.duplicate()
        val bytes = ByteArray(dup.remaining())
        dup.get(bytes)
        return bytes
    }

    companion object {
        internal fun splitAnnexBNalUnits(data: ByteArray): List<ByteArray> {
            if (data.isEmpty()) return emptyList()
            val startOffsets = mutableListOf<Pair<Int, Int>>() // (startCodeStart, payloadStart)
            var i = 0
            while (i + 2 < data.size) {
                if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
                    if (i + 3 < data.size && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte()) {
                        startOffsets.add(i to (i + 4))
                        i += 4
                        continue
                    } else if (data[i + 2] == 1.toByte()) {
                        startOffsets.add(i to (i + 3))
                        i += 3
                        continue
                    }
                }
                i++
            }
            if (startOffsets.isEmpty()) {
                return listOf(data)
            }
            val result = mutableListOf<ByteArray>()
            for (idx in startOffsets.indices) {
                val payloadStart = startOffsets[idx].second
                val payloadEnd = if (idx + 1 < startOffsets.size) startOffsets[idx + 1].first else data.size
                if (payloadEnd > payloadStart) {
                    result.add(data.copyOfRange(payloadStart, payloadEnd))
                }
            }
            return result
        }

        internal fun annexBToAvcc(data: ByteArray): ByteArray {
            val hasStartCode = (data.size >= 4 && data[0] == 0.toByte() && data[1] == 0.toByte() &&
                ((data[2] == 0.toByte() && data[3] == 1.toByte()) || data[2] == 1.toByte()))
            if (!hasStartCode && !containsStartCode(data)) {
                // Already AVCC length-prefixed if valid
                if (data.size >= 4) {
                    val declaredLen = ByteBuffer.wrap(data, 0, 4).order(ByteOrder.BIG_ENDIAN).int
                    if (declaredLen in 1..(data.size - 4)) {
                        return data
                    }
                }
            }
            val nalus = splitAnnexBNalUnits(data)
            if (nalus.isEmpty()) return ByteArray(0)
            val baos = ByteArrayOutputStream(data.size + nalus.size * 4)
            val dos = DataOutputStream(baos)
            for (nalu in nalus) {
                if (nalu.isEmpty()) continue
                val naluType = nalu[0].toInt() and 0x1F
                // Skip inline SPS/PPS NALUs inside mdat payload if encoder emitted them inline
                if (naluType == 7 || naluType == 8) continue
                dos.writeInt(nalu.size)
                dos.write(nalu)
            }
            dos.flush()
            return baos.toByteArray()
        }

        private fun containsStartCode(data: ByteArray): Boolean {
            for (i in 0 until (data.size - 3)) {
                if (data[i] == 0.toByte() && data[i + 1] == 0.toByte() &&
                    ((data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte()) || data[i + 2] == 1.toByte())
                ) {
                    return true
                }
            }
            return false
        }

        private fun containsIdrNalu(data: ByteArray): Boolean {
            for (nalu in splitAnnexBNalUnits(data)) {
                if (nalu.isNotEmpty() && (nalu[0].toInt() and 0x1F) == 5) {
                    return true
                }
            }
            return false
        }
    }
}
