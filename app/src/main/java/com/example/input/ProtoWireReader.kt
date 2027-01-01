package com.example.input

/**
 * Lightweight zero-dependency Protocol Buffers wire-format decoder supporting varint,
 * length-delimited (bytes/strings/submessages), 32-bit, and 64-bit fields for parsing
 * incoming Android Auto control, AV setup, microphone, and sensor messages.
 */
class ProtoWireReader(private val data: ByteArray, private val start: Int = 0, private val end: Int = data.size) {

    data class Field(
        val number: Int,
        val wireType: Int,
        val varintValue: Long = 0L,
        val bytesValue: ByteArray = ByteArray(0),
        val fixed32Value: Int = 0,
        val fixed64Value: Long = 0L,
    ) {
        fun asInt(): Int = varintValue.toInt()
        fun asBoolean(): Boolean = varintValue != 0L
        fun asString(): String = bytesValue.decodeToString()
        fun asSubmessage(): ProtoWireReader = ProtoWireReader(bytesValue)
    }

    private var pos = start

    fun readAllFields(): List<Field> {
        val fields = mutableListOf<Field>()
        while (pos < end) {
            val tag = readRawVarint64() ?: break
            val fieldNumber = (tag ushr 3).toInt()
            val wireType = (tag and 0x07L).toInt()
            if (fieldNumber <= 0) break

            val field = when (wireType) {
                WIRE_TYPE_VARINT -> {
                    val value = readRawVarint64() ?: break
                    Field(number = fieldNumber, wireType = wireType, varintValue = value)
                }

                WIRE_TYPE_FIXED64 -> {
                    if (end - pos < 8) break
                    var v = 0L
                    for (i in 0 until 8) {
                        v = v or ((data[pos + i].toLong() and 0xFFL) shl (i * 8))
                    }
                    pos += 8
                    Field(number = fieldNumber, wireType = wireType, fixed64Value = v)
                }

                WIRE_TYPE_LENGTH_DELIMITED -> {
                    val length = readRawVarint64()?.toInt() ?: break
                    if (length < 0 || length > end - pos) break
                    val bytes = data.copyOfRange(pos, pos + length)
                    pos += length
                    Field(number = fieldNumber, wireType = wireType, bytesValue = bytes)
                }

                WIRE_TYPE_FIXED32 -> {
                    if (end - pos < 4) break
                    var v = 0
                    for (i in 0 until 4) {
                        v = v or ((data[pos + i].toInt() and 0xFF) shl (i * 8))
                    }
                    pos += 4
                    Field(number = fieldNumber, wireType = wireType, fixed32Value = v)
                }

                else -> break
            }
            fields.add(field)
        }
        return fields
    }

    private fun readRawVarint64(): Long? {
        var shift = 0
        var result = 0L
        while (shift < 64 && pos < end) {
            val b = data[pos++].toInt() and 0xFF
            result = result or ((b.toLong() and 0x7FL) shl shift)
            if ((b and 0x80) == 0) {
                return result
            }
            shift += 7
        }
        return null
    }

    companion object {
        const val WIRE_TYPE_VARINT = 0
        const val WIRE_TYPE_FIXED64 = 1
        const val WIRE_TYPE_LENGTH_DELIMITED = 2
        const val WIRE_TYPE_FIXED32 = 5

        fun parse(bytes: ByteArray): Map<Int, List<Field>> {
            return ProtoWireReader(bytes).readAllFields().groupBy { it.number }
        }
    }
}
