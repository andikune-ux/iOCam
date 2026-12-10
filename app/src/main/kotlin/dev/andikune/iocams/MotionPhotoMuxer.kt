package dev.andikune.iocams

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Packages a JPEG and its companion MP4 as an Android Motion Photo 1.0 file.
 * The XMP APP1 segment describes the appended video; the MP4 remains the final
 * resource in the file, as required by the Motion Photo container format.
 */
object MotionPhotoMuxer {
    private val xmpIdentifier = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.US_ASCII)

    fun write(
        jpeg: ByteArray,
        videoFile: File,
        destination: File,
        presentationTimestampUs: Long
    ) {
        require(jpeg.size >= 4 && jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte()) {
            "Data foto bukan JPEG yang valid"
        }
        require(videoFile.isFile && videoFile.length() >= 12L) { "Klip Motion Photo tidak tersedia" }
        FileInputStream(videoFile).use { input ->
            val header = ByteArray(8)
            require(input.read(header) == header.size &&
                header.copyOfRange(4, 8).contentEquals("ftyp".toByteArray(Charsets.US_ASCII))) {
                "Klip Motion Photo bukan kontainer MP4 yang valid"
            }
        }
        require(presentationTimestampUs >= 0L) { "Timestamp Motion Photo tidak valid" }
        val jpegEnd = findJpegEnd(jpeg)
        val videoLength = videoFile.length()
        val xml = buildXmp(videoLength, presentationTimestampUs).toByteArray(Charsets.UTF_8)
        val payloadSize = xmpIdentifier.size + xml.size
        val app1Length = payloadSize + 2
        require(app1Length <= 0xFFFF) { "Metadata Motion Photo terlalu besar" }

        destination.parentFile?.mkdirs()
        FileOutputStream(destination).use { output ->
            // Preserve the JPEG SOI, then insert an XMP APP1 segment.
            output.write(jpeg, 0, 2)
            output.write(0xFF)
            output.write(0xE1)
            output.write((app1Length ushr 8) and 0xFF)
            output.write(app1Length and 0xFF)
            output.write(xmpIdentifier)
            output.write(xml)
            // Keep the original JPEG through its EOI marker.
            output.write(jpeg, 2, jpegEnd - 2)
            // Motion Photo video data must be the final bytes in the container.
            FileInputStream(videoFile).use { input -> input.copyTo(output) }
            output.fd.sync()
        }
    }

    private fun findJpegEnd(bytes: ByteArray): Int {
        for (index in bytes.size - 2 downTo 2) {
            if (bytes[index] == 0xFF.toByte() && bytes[index + 1] == 0xD9.toByte()) {
                return index + 2
            }
        }
        throw IllegalArgumentException("Penanda akhir JPEG tidak ditemukan")
    }

    private fun buildXmp(videoLength: Long, presentationTimestampUs: Long): String = """
        <?xpacket begin="﻿" id="W5M0MpCehiHzreSzNTczkc9d"?>
        <x:xmpmeta xmlns:x="adobe:ns:meta/">
          <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
            <rdf:Description rdf:about=""
              xmlns:Camera="http://ns.google.com/photos/1.0/camera/"
              Camera:MotionPhoto="1"
              Camera:MotionPhotoVersion="1"
              Camera:MotionPhotoPresentationTimestampUs="$presentationTimestampUs"
              xmlns:Container="http://ns.google.com/photos/1.0/container/"
              xmlns:Item="http://ns.google.com/photos/1.0/container/item/">
              <Container:Directory>
                <rdf:Seq>
                  <rdf:li rdf:parseType="Resource">
                    <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"/>
                  </rdf:li>
                  <rdf:li rdf:parseType="Resource">
                    <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="$videoLength"/>
                  </rdf:li>
                </rdf:Seq>
              </Container:Directory>
            </rdf:Description>
          </rdf:RDF>
        </x:xmpmeta>
        <?xpacket end="w"?>
    """.trimIndent()
}
