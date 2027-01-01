package com.example.transport

import java.io.Closeable

/**
 * Full-duplex binary byte transport consumed by the Android Auto projection framing layer.
 * Implemented by USB AOA bulk endpoints in Step 1 and by the TCP/TLS socket client in Step 2.
 */
interface ProjectionTransport : Closeable {

    val transportName: String

    val isOpen: Boolean

    /**
     * Reads up to [buffer].size bytes into [buffer] starting at index 0.
     *
     * @return Number of bytes read, `0` on read timeout, or a negative value on EOF / transport error.
     */
    suspend fun read(buffer: ByteArray, timeoutMs: Int = DEFAULT_TRANSFER_TIMEOUT_MS): Int

    /**
     * Writes [length] bytes from [data] starting at [offset].
     *
     * @return Number of bytes written, or a negative value on transport error.
     */
    suspend fun write(
        data: ByteArray,
        offset: Int = 0,
        length: Int = data.size - offset,
        timeoutMs: Int = DEFAULT_TRANSFER_TIMEOUT_MS,
    ): Int

    companion object {
        const val DEFAULT_TRANSFER_TIMEOUT_MS = 2_000
    }
}
