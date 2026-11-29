package com.quantstrato.quantmusic.data.lyrics

internal fun ByteArray.u8(offset: Int): Int = this[offset].toInt() and 0xFF

internal fun ByteArray.int32BE(offset: Int): Int =
    (u8(offset) shl 24) or (u8(offset + 1) shl 16) or (u8(offset + 2) shl 8) or u8(offset + 3)

internal fun ByteArray.uint32LE(offset: Int): Int =
    u8(offset) or (u8(offset + 1) shl 8) or (u8(offset + 2) shl 16) or (u8(offset + 3) shl 24)

internal fun ByteArray.syncSafeInt(offset: Int): Int =
    (u8(offset) shl 21) or (u8(offset + 1) shl 14) or (u8(offset + 2) shl 7) or u8(offset + 3)

internal fun ByteArray.ascii(offset: Int, length: Int): String =
    String(this, offset, length, Charsets.ISO_8859_1)
