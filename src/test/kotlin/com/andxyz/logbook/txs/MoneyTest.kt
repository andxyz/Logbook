package com.andxyz.logbook.txs

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MoneyTest {
    @Test
    fun `accepts up to 4 decimals and defaults to CAD`() {
        val money = Money(TxEntryType.SPEND, BigDecimal("12.3456"))
        assertEquals("CAD", money.currencyCode)
        Money(TxEntryType.SPEND, BigDecimal("12.34560000"))
        Money(TxEntryType.FUND, BigDecimal.ZERO)
    }

    @Test
    fun `rejects negative amounts, more than 4 decimals and bad currency codes`() {
        assertFailsWith<IllegalArgumentException> { Money(TxEntryType.SPEND, BigDecimal("-0.01")) }
        assertFailsWith<IllegalArgumentException> { Money(TxEntryType.SPEND, BigDecimal("10.00005")) }
        assertFailsWith<IllegalArgumentException> { Money(TxEntryType.SPEND, BigDecimal.ONE, "cad") }
    }
}
