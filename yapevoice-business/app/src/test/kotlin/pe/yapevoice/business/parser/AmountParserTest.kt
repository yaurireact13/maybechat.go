package pe.yapevoice.business.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountParserTest {
    @Test fun integers() {
        assertEquals(5000L, AmountParser.toCents("50"))
        assertEquals(100L, AmountParser.toCents("1"))
    }

    @Test fun decimalsWithDotOrComma() {
        assertEquals(5000L, AmountParser.toCents("50.00"))
        assertEquals(5050L, AmountParser.toCents("50.5"))
        assertEquals(5025L, AmountParser.toCents("50,25"))
        assertEquals(5L, AmountParser.toCents("0.05"))
    }

    @Test fun thousandsSeparators() {
        assertEquals(123_450L, AmountParser.toCents("1,234.50"))
        assertEquals(123_450L, AmountParser.toCents("1.234,50"))
        assertEquals(123_400L, AmountParser.toCents("1,234"))
        assertEquals(123_400L, AmountParser.toCents("1.234"))
        assertEquals(123_456_700L, AmountParser.toCents("1,234,567"))
    }

    @Test fun rejectsInvalidOrAmbiguous() {
        assertNull(AmountParser.toCents(""))
        assertNull(AmountParser.toCents("abc"))
        assertNull(AmountParser.toCents("0"))
        assertNull(AmountParser.toCents("0.00"))
        assertNull(AmountParser.toCents("1234.567")) // ambiguo: no se adivina
        assertNull(AmountParser.toCents("12."))
        assertNull(AmountParser.toCents(".5"))
        assertNull(AmountParser.toCents("99999999999")) // fuera de rango
    }
}
