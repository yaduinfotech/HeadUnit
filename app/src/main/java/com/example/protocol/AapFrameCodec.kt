package com.example.protocol

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure big-endian encoder/decoder for Android Auto projection (AAP) frames, multi-frame
 * fragmentation/reassembly, 16-bit message ID prefixes, and VersionRequest/Response packets.
 */
object AapFrameCodec {

    const val DEFAULT_MAJOR_VERSION = 1
    const val DEFAULT_MINOR_VERSION = 6

    /**
     * Parses a 4-byte base header: `[channelId:1][flags:1][payloadLength:2 BE]`.
     */
    fun decodeBaseHeader(bytes: ByteArray, offset: Int = 0): AapFrameHeader {
        require(bytes.size - offset >= AapFrameHeader.BASE_HEADER_SIZE_BYTES) {
            "Buffer too short for AAP base header"
        }
        val channelId = bytes[offset].toInt() and 0xFF
        val flags = bytes[offset + 1].toInt() and 0xFF
        val payloadLength =
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or (bytes[offset + 3].toInt() and 0xFF)
        return AapFrameHeader(
            channelId = channelId,
            flags = flags,
            payloadLength = payloadLength,
            totalMessageLength = null,
        )
    }

    /**
     * Parses the optional 4-byte big-endian total length trailer on fragmented FIRST frames.
     */
    fun decodeTotalLength(bytes: ByteArray, offset: Int = 0): Int {
        require(bytes.size - offset >= 4) { "Buffer too short for totalMessageLength" }
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    /**
     * Serializes an [AapFrameHeader] and its [payload] into a single wire byte array.
     */
    fun encodeFrame(header: AapFrameHeader, payload: ByteArray): ByteArray {
        val headerSize = header.headerSizeBytes
        val out = ByteBuffer.allocate(headerSize + payload.size).order(ByteOrder.BIG_ENDIAN)
        out.put((header.channelId and 0xFF).toByte())
        out.put((header.flags and 0xFF).toByte())
        out.putShort((payload.size and 0xFFFF).toShort())
        if (header.isFragmentedFirst) {
            out.putInt(header.totalMessageLength ?: payload.size)
        }
        out.put(payload)
        return out.array()
    }

    /**
     * Fragments a message payload (already including its 2-byte message ID and optionally TLS-encrypted)
     * into one or more wire frames obeying [maxFramePayload].
     */
    fun fragmentMessage(
        channelId: Int,
        payload: ByteArray,
        isControl: Boolean,
        isEncrypted: Boolean,
        maxFramePayload: Int = AapFrameHeader.MAX_FRAME_PAYLOAD_SIZE,
    ): List<AapRawFrame> {
        require(maxFramePayload > 0 && maxFramePayload <= 0xFFFF) {
            "maxFramePayload out of range: $maxFramePayload"
        }

        val baseFlags = (if (isControl) AapFrameFlags.CONTROL_MESSAGE else 0) or
            (if (isEncrypted) AapFrameFlags.ENCRYPTED else 0)

        if (payload.size <= maxFramePayload) {
            return listOf(
                AapRawFrame(
                    header = AapFrameHeader(
                        channelId = channelId,
                        flags = baseFlags or AapFrameFlags.BULK,
                        payloadLength = payload.size,
                    ),
                    payload = payload,
                ),
            )
        }

        val frames = mutableListOf<AapRawFrame>()
        var offset = 0
        while (offset < payload.size) {
            val remaining = payload.size - offset
            val chunkSize = minOf(remaining, maxFramePayload)
            val isFirst = offset == 0
            val isLast = offset + chunkSize >= payload.size

            val fragmentFlags = baseFlags or
                (if (isFirst) AapFrameFlags.FIRST else 0) or
                (if (isLast) AapFrameFlags.LAST else 0)

            val chunk = payload.copyOfRange(offset, offset + chunkSize)
            frames.add(
                AapRawFrame(
                    header = AapFrameHeader(
                        channelId = channelId,
                        flags = fragmentFlags,
                        payloadLength = chunk.size,
                        totalMessageLength = if (isFirst && !isLast) payload.size else null,
                    ),
                    payload = chunk,
                ),
            )
            offset += chunkSize
        }
        return frames
    }

    /**
     * Prepends a 2-byte big-endian message ID to [body].
     */
    fun prependMessageId(messageId: Int, body: ByteArray = ByteArray(0)): ByteArray {
        val out = ByteArray(2 + body.size)
        out[0] = ((messageId ushr 8) and 0xFF).toByte()
        out[1] = (messageId and 0xFF).toByte()
        if (body.isNotEmpty()) {
            System.arraycopy(body, 0, out, 2, body.size)
        }
        return out
    }

    /**
     * Splits a reassembled message payload into its 16-bit BE `messageId` and remaining body bytes.
     */
    fun splitMessageId(data: ByteArray): Pair<Int, ByteArray> {
        require(data.size >= 2) { "AAP message shorter than 2-byte message ID" }
        val messageId = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        val body = if (data.size == 2) ByteArray(0) else data.copyOfRange(2, data.size)
        return messageId to body
    }

    /**
     * Encodes Control Channel `VERSION_REQUEST (0x0001)` carrying `[major:2 BE][minor:2 BE]`.
     */
    fun encodeVersionRequest(
        major: Int = DEFAULT_MAJOR_VERSION,
        minor: Int = DEFAULT_MINOR_VERSION,
    ): ByteArray {
        val buf = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
        buf.putShort(AapControlMessageId.VERSION_REQUEST.toShort())
        buf.putShort(major.toShort())
        buf.putShort(minor.toShort())
        return buf.array()
    }

    /**
     * Parses `VERSION_RESPONSE (0x0002)` body `[major:2 BE][minor:2 BE][status:2 BE]`.
     */
    fun decodeVersionResponse(body: ByteArray): AapProtocolVersion {
        require(body.size >= 4) { "VERSION_RESPONSE body too short: ${body.size}" }
        val buf = ByteBuffer.wrap(body).order(ByteOrder.BIG_ENDIAN)
        val major = buf.short.toInt() and 0xFFFF
        val minor = buf.short.toInt() and 0xFFFF
        val status = if (body.size >= 6) buf.short.toInt() else 0
        return AapProtocolVersion(major = major, minor = minor, status = status)
    }

    /**
     * Stateful per-channel fragment reassembler for incoming AAP frames.
     */
    class FrameReassembler {
        private val buffers = mutableMapOf<Int, ByteArrayOutputStream>()
        private val expectedTotals = mutableMapOf<Int, Int>()

        fun push(frame: AapRawFrame): ByteArray? {
            val ch = frame.header.channelId
            if (frame.header.isFirst && frame.header.isLast) {
                buffers.remove(ch)
                expectedTotals.remove(ch)
                return frame.payload
            }

            if (frame.header.isFirst) {
                val stream = ByteArrayOutputStream(frame.header.totalMessageLength ?: frame.payload.size)
                stream.write(frame.payload)
                buffers[ch] = stream
                frame.header.totalMessageLength?.let { expectedTotals[ch] = it }
                return null
            }

            val stream = buffers.getOrPut(ch) { ByteArrayOutputStream() }
            stream.write(frame.payload)
            if (frame.header.isLast) {
                buffers.remove(ch)
                expectedTotals.remove(ch)
                return stream.toByteArray()
            }
            return null
        }

        fun reset() {
            buffers.clear()
            expectedTotals.clear()
        }
    }
}
