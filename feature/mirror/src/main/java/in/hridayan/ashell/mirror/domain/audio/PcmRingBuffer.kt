package `in`.hridayan.ashell.mirror.domain.audio

import kotlin.math.roundToInt

private const val BYTES_PER_SAMPLE = 2

internal class PcmRingBuffer(val capacityFrames: Int, val bytesPerFrame: Int) {

    private val data = ByteArray(capacityFrames * bytesPerFrame)
    private var readFrame = 0
    private var writeFrame = 0

    var bufferedFrames: Int = 0
        private set

    fun write(src: ByteArray, offsetBytes: Int, frameCount: Int): Int {
        if (frameCount <= 0) return 0
        val toWrite = minOf(frameCount, capacityFrames)
        val srcStart = offsetBytes + (frameCount - toWrite) * bytesPerFrame
        val dropped = dropIfNeeded(toWrite)
        writeWrapped(src, srcStart, toWrite)
        bufferedFrames += toWrite
        return dropped
    }

    fun writeSilence(frameCount: Int): Int {
        if (frameCount <= 0) return 0
        val toWrite = minOf(frameCount, capacityFrames)
        val dropped = dropIfNeeded(toWrite)
        zeroWrapped(toWrite)
        bufferedFrames += toWrite
        return dropped
    }

    fun fadeRecentTailIn(tailFrames: Int, maxFadeFrames: Int, channels: Int) {
        val writtenFrames = minOf(tailFrames, bufferedFrames, capacityFrames)
        val fadeCount = minOf(writtenFrames, maxFadeFrames)
        if (fadeCount <= 0) return
        val start = (writeFrame - writtenFrames + capacityFrames) % capacityFrames
        for (i in 0 until fadeCount) {
            val gain = (i + 1).toDouble() / (fadeCount + 1)
            val frameByte = ((start + i) % capacityFrames) * bytesPerFrame
            for (ch in 0 until channels) {
                val byteIdx = frameByte + ch * BYTES_PER_SAMPLE
                val sample = PcmFade.readSample(data, byteIdx)
                PcmFade.writeSample(data, byteIdx, (sample * gain).roundToInt())
            }
        }
    }

    fun read(dst: ByteArray, dstOffsetBytes: Int, requestedFrames: Int): Int {
        val count = minOf(requestedFrames, bufferedFrames)
        if (count <= 0) return 0
        readWrapped(dst, dstOffsetBytes, count)
        readFrame = (readFrame + count) % capacityFrames
        bufferedFrames -= count
        return count
    }

    fun dropOldest(count: Int) {
        val dropped = minOf(count, bufferedFrames)
        if (dropped <= 0) return
        readFrame = (readFrame + dropped) % capacityFrames
        bufferedFrames -= dropped
    }

    fun dropOldestWithCrossfade(count: Int, maxFadeFrames: Int, channels: Int) {
        val dropped = minOf(count, bufferedFrames)
        if (dropped <= 0) return
        val kept = bufferedFrames - dropped
        val fadeCount = minOf(dropped, kept, maxFadeFrames)
        if (fadeCount > 0) {
            val dropTailStart = (readFrame + dropped - fadeCount) % capacityFrames
            val keepHeadStart = (readFrame + dropped) % capacityFrames
            crossfadeSlice(dropTailStart, keepHeadStart, fadeCount, channels)
        }
        readFrame = (readFrame + dropped) % capacityFrames
        bufferedFrames -= dropped
    }

    fun clear() {
        readFrame = 0
        writeFrame = 0
        bufferedFrames = 0
    }

    private fun crossfadeSlice(dropTailStart: Int, keepHeadStart: Int, fadeCount: Int, channels: Int) {
        for (i in 0 until fadeCount) {
            val weight = (i + 1).toDouble() / (fadeCount + 1)
            val dropByte = ((dropTailStart + i) % capacityFrames) * bytesPerFrame
            val keepByte = ((keepHeadStart + i) % capacityFrames) * bytesPerFrame
            for (ch in 0 until channels) {
                val offset = ch * BYTES_PER_SAMPLE
                val droppedSample = PcmFade.readSample(data, dropByte + offset)
                val keptSample = PcmFade.readSample(data, keepByte + offset)
                val blended = ((1.0 - weight) * droppedSample + weight * keptSample).roundToInt()
                PcmFade.writeSample(data, keepByte + offset, blended)
            }
        }
    }

    private fun dropIfNeeded(toWrite: Int): Int {
        val overflow = bufferedFrames + toWrite - capacityFrames
        if (overflow <= 0) return 0
        dropOldest(overflow)
        return overflow
    }

    private fun writeWrapped(src: ByteArray, srcStart: Int, frameCount: Int) {
        val firstFrames = minOf(frameCount, capacityFrames - writeFrame)
        val firstBytes = firstFrames * bytesPerFrame
        src.copyInto(data, writeFrame * bytesPerFrame, srcStart, srcStart + firstBytes)
        val restFrames = frameCount - firstFrames
        if (restFrames > 0) {
            src.copyInto(data, 0, srcStart + firstBytes, srcStart + frameCount * bytesPerFrame)
        }
        writeFrame = (writeFrame + frameCount) % capacityFrames
    }

    private fun zeroWrapped(frameCount: Int) {
        val firstFrames = minOf(frameCount, capacityFrames - writeFrame)
        val writeByteStart = writeFrame * bytesPerFrame
        data.fill(0, writeByteStart, writeByteStart + firstFrames * bytesPerFrame)
        val restFrames = frameCount - firstFrames
        if (restFrames > 0) {
            data.fill(0, 0, restFrames * bytesPerFrame)
        }
        writeFrame = (writeFrame + frameCount) % capacityFrames
    }

    private fun readWrapped(dst: ByteArray, dstOffsetBytes: Int, frameCount: Int) {
        val firstFrames = minOf(frameCount, capacityFrames - readFrame)
        val firstBytes = firstFrames * bytesPerFrame
        val readByteStart = readFrame * bytesPerFrame
        data.copyInto(dst, dstOffsetBytes, readByteStart, readByteStart + firstBytes)
        val restFrames = frameCount - firstFrames
        if (restFrames > 0) {
            data.copyInto(dst, dstOffsetBytes + firstBytes, 0, restFrames * bytesPerFrame)
        }
    }
}
