package com.bipopush.updater

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset

/**
 * Names a TrueType/OpenType font answers to (family, full, PostScript and typographic family), read
 * from its `name` table, so `fontFamily: "Pacifico"` finds a file shipped as raw/…_pacificoregular.ttf.
 */
internal object FontNames {
  private val NAME_IDS = setOf(1, 4, 6, 16)

  fun read(file: File): Set<String> {
    val names = mutableSetOf<String>()
    try {
      val buf = ByteBuffer.wrap(file.readBytes())
      val numTables = buf.getShort(4).toInt() and 0xffff
      var nameOffset = -1
      for (i in 0 until numTables) {
        val record = 12 + i * 16
        val tag = String(ByteArray(4) { buf.get(record + it) }, Charsets.US_ASCII)
        if (tag == "name") {
          nameOffset = buf.getInt(record + 8)
          break
        }
      }
      if (nameOffset < 0) return names
      val count = buf.getShort(nameOffset + 2).toInt() and 0xffff
      val storage = nameOffset + (buf.getShort(nameOffset + 4).toInt() and 0xffff)
      for (i in 0 until count) {
        val r = nameOffset + 6 + i * 12
        val platform = buf.getShort(r).toInt() and 0xffff
        val nameId = buf.getShort(r + 6).toInt() and 0xffff
        if (nameId !in NAME_IDS) continue
        val length = buf.getShort(r + 8).toInt() and 0xffff
        val offset = buf.getShort(r + 10).toInt() and 0xffff
        val bytes = ByteArray(length) { buf.get(storage + offset + it) }
        val charset: Charset = if (platform == 1) Charsets.ISO_8859_1 else Charsets.UTF_16BE
        val value = String(bytes, charset).trim()
        if (value.isNotEmpty()) names.add(value)
      }
    } catch (_: Exception) {
      // Not a font we can read: fall back to the file name below.
    }
    return names
  }
}
