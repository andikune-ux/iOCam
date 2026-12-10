package dev.andikune.iocams

import java.io.File
import java.nio.charset.Charset
import org.junit.Assert.*
import org.junit.Test

class MotionPhotoMuxerTest {
    private val jpeg = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(),
        0xFF.toByte(), 0xE0.toByte(), 0x00, 0x02,
        0xFF.toByte(), 0xD9.toByte()
    )
    private val mp4 = byteArrayOf(
        0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70,
        0x69, 0x73, 0x6F, 0x6D, 0x00, 0x00, 0x02, 0x00
    )

    @Test
    fun writesXmpAndAppendsMp4AfterCompleteJpeg() {
        val dir = createTempDir(prefix = "iocam-motion-photo-")
        try {
            val video = File(dir, "clip.mp4").apply { writeBytes(mp4) }
            val output = File(dir, "photo_MP.jpg")
            MotionPhotoMuxer.write(jpeg, video, output, 750_000L)

            val bytes = output.readBytes()
            assertEquals(0xFF.toByte(), bytes[0])
            assertEquals(0xD8.toByte(), bytes[1])
            assertEquals(0xFF.toByte(), bytes[2])
            assertEquals(0xE1.toByte(), bytes[3])
            val app1Length = ((bytes[4].toInt() and 0xFF) shl 8) or (bytes[5].toInt() and 0xFF)
            val xmpStart = 6
            val xmpEnd = xmpStart + app1Length - 2
            val xmp = String(bytes, xmpStart, xmpEnd - xmpStart, Charset.forName("UTF-8"))
            assertTrue(xmp.contains("Camera:MotionPhoto=\"1\""))
            assertTrue(xmp.contains("Camera:MotionPhotoPresentationTimestampUs=\"750000\""))
            assertTrue(xmp.contains("Item:Length=\"16\""))
            assertEquals(2, Regex("<rdf:li ").findAll(xmp).count())
            // The original JPEG APP0 segment must remain intact before its EOI marker.
            assertEquals(0xFF.toByte(), bytes[xmpEnd])
            assertEquals(0xE0.toByte(), bytes[xmpEnd + 1])
            assertEquals(0xFF.toByte(), bytes[xmpEnd + 4])
            assertEquals(0xD9.toByte(), bytes[xmpEnd + 5])
            assertArrayEquals(mp4, bytes.copyOfRange(bytes.size - mp4.size, bytes.size))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonJpegInput() {
        val dir = createTempDir(prefix = "iocam-motion-photo-")
        try {
            val video = File(dir, "clip.mp4").apply { writeBytes(mp4) }
            MotionPhotoMuxer.write(byteArrayOf(1, 2, 3, 4), video, File(dir, "bad.jpg"), 0L)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonMp4Video() {
        val dir = createTempDir(prefix = "iocam-motion-photo-")
        try {
            val video = File(dir, "clip.mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)) }
            MotionPhotoMuxer.write(jpeg, video, File(dir, "bad.jpg"), 0L)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMissingJpegEndMarker() {
        val dir = createTempDir(prefix = "iocam-motion-photo-")
        try {
            val video = File(dir, "clip.mp4").apply { writeBytes(mp4) }
            MotionPhotoMuxer.write(jpeg.copyOfRange(0, jpeg.size - 2), video, File(dir, "bad.jpg"), 0L)
        } finally {
            dir.deleteRecursively()
        }
    }
}
