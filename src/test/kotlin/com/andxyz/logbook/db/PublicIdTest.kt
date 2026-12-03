package com.andxyz.logbook.db

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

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
}
