package com.example.input

import java.io.ByteArrayOutputStream

/**
 * Lightweight zero-dependency Protocol Buffers wire-format encoder supporting varint and
 * length-delimited submessage fields used by Android Auto Input/Control messages.
 */
class ProtoWireWriter {
    private val out = ByteArrayOutputStream()

    fun writeVarintField(fieldNumber: Int, value: Long) {
        writeTag(fieldNumber, WIRE_TYPE_VARINT)
        writeRawVarint64(value)
    }

    fun writeVarintField(fieldNumber: Int, value: Int) {
        writeVarintField(fieldNumber, value.toLong() and 0xFFFF_FFFFL)
    }

    fun writeBooleanField(fieldNumber: Int, value: Boolean) {
        writeVarintField(fieldNumber, if (value) 1L else 0L)
    }

    fun writeStringField(fieldNumber: Int, value: String) {
        writeBytesField(fieldNumber, value.encodeToByteArray())
    }

    fun writeBytesField(fieldNumber: Int, bytes: ByteArray) {
        writeTag(fieldNumber, WIRE_TYPE_LENGTH_DELIMITED)
        writeRawVarint64(bytes.size.toLong())
        out.write(bytes)
    }

    fun writeSubmessage(fieldNumber: Int, builder: ProtoWireWriter.() -> Unit) {
        val nested = ProtoWireWriter().apply(builder).toByteArray()
        writeBytesField(fieldNumber, nested)
    }

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun writeTag(fieldNumber: Int, wireType: Int) {
        writeRawVarint64(((fieldNumber shl 3) or wireType).toLong())
    }

    private fun writeRawVarint64(input: Long) {
        var value = input
        while ((value and 0x7FL.inv()) != 0L) {
            out.write(((value.toInt() and 0x7F) or 0x80))
            value = value ushr 7
        }
        out.write(value.toInt() and 0x7F)
    }

    companion object {
        const val WIRE_TYPE_VARINT = 0
        const val WIRE_TYPE_LENGTH_DELIMITED = 2
    }
}
