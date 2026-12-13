package com.andxyz.logbook.db

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@JvmInline
@Serializable(with = PublicIdSerializer::class)
value class PublicId(val value: Long) {
  fun encode(): String {
    var bits = value.toULong()
    val chars = CharArray(LENGTH)
    for (i in LENGTH - 1 downTo 0) {
      chars[i] = ALPHABET[(bits and 31u).toInt()]
      bits = bits shr 5
    }
    return String(chars)
  }

  override fun toString(): String = encode()

  fun toApiId(prefix: IdPrefix): String = prefix.text + encode()

  companion object {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    const val LENGTH = 13

    fun decode(text: String): PublicId {
      require(text.length == LENGTH) { "public id must be $LENGTH characters: $text" }
      var bits = 0uL
      text.uppercase().forEachIndexed { i, raw ->
        val c =
          when (raw) {
            'O' -> '0'
            'I',
            'L' -> '1'
            else -> raw
          }
        val digit = ALPHABET.indexOf(c)
        require(digit >= 0) { "public id has an invalid character: $text" }
        require(i > 0 || digit <= 15) { "public id is out of range: $text" } // 13 x 5 bits = 65, so the first char holds 4
        bits = (bits shl 5) or digit.toULong()
      }
      return PublicId(bits.toLong())
    }

    /** Accepts only the exact text that [toApiId] makes, so one resource never has two IDs in the API. */
    fun parseApiId(prefix: IdPrefix, text: String): PublicId? {
      if (!text.startsWith(prefix.text)) return null
      val body = text.substring(prefix.text.length)
      val id = runCatching { decode(body) }.getOrNull() ?: return null
      return id.takeIf { it.encode() == body }
    }
  }
}

enum class IdPrefix(val text: String) {
  USER("usr_"),
  LOGBOOK("lb_"),
  TX("tx_"),
  PROVIDER("prv_"),
  TAG("tag_"),
  API_TOKEN("tok_"),
}

object PublicIdSerializer : KSerializer<PublicId> {
  override val descriptor = PrimitiveSerialDescriptor("PublicId", PrimitiveKind.STRING)

  override fun serialize(encoder: Encoder, value: PublicId) = encoder.encodeString(value.encode())

  override fun deserialize(decoder: Decoder): PublicId = PublicId.decode(decoder.decodeString())
}
