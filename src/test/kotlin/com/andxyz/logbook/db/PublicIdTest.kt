package com.andxyz.logbook.db

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PublicIdTest {
  @Test
  fun `encode and decode round trip across the whole Long range`() {
    (listOf(0L, 1L, -1L, Long.MIN_VALUE, Long.MAX_VALUE) + List(1_000) { Random.nextLong() }).forEach { value ->
      val text = PublicId(value).encode()
      assertEquals(PublicId.LENGTH, text.length, text)
      assertEquals(value, PublicId.decode(text).value, text)
    }
  }

  @Test
  fun `decode accepts lowercase and the Crockford look-alikes`() {
    val id = PublicId(Random.nextLong())
    assertEquals(id, PublicId.decode(id.encode().lowercase()))
    assertEquals(PublicId.decode("0000000000011"), PublicId.decode("OOOOOOOOOOOIL"))
  }

  @Test
  fun `decode rejects bad input`() {
    assertFailsWith<IllegalArgumentException> { PublicId.decode("SHORT") }
    assertFailsWith<IllegalArgumentException> { PublicId.decode("000000000000U") }
    assertFailsWith<IllegalArgumentException> { PublicId.decode("G000000000000") }
  }

  @Test
  fun `an api id has the prefix of its resource`() {
    val id = PublicId(Random.nextLong())
    IdPrefix.entries.forEach { prefix ->
      val text = id.toApiId(prefix)
      assertEquals(prefix.text + id.encode(), text)
      assertEquals(id, PublicId.parseApiId(prefix, text))
    }
    assertEquals("lb_0000000000001", PublicId(1).toApiId(IdPrefix.LOGBOOK))
  }

  @Test
  fun `parseApiId accepts only the exact form that the api sends`() {
    val text = PublicId(1).toApiId(IdPrefix.LOGBOOK)
    listOf(
        PublicId(1).toApiId(IdPrefix.TX),
        text.removePrefix("lb_"),
        "LB_0000000000001",
        "lb_000000000000l",
        "lb_000000000000I",
        "lb_O000000000001",
        "lb_0000000000001 ",
        "lb_00000000000001",
        "lb_G000000000000",
        "",
      )
      .forEach { assertNull(PublicId.parseApiId(IdPrefix.LOGBOOK, it), it) }
  }
}
