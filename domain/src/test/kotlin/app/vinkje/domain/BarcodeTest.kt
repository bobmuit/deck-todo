package app.vinkje.domain

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BarcodeTest {
    @Test
    fun `round-trips through the card footer`() {
        val body = TaskBody().withBarcode(Barcode("CODE_128", "AB 12-34"))
        val description = TaskBodyCodec.format(body)
        assertEquals("---\nStreepjescode: CODE_128 AB 12-34", description)
        assertEquals(Barcode("CODE_128", "AB 12-34"), TaskBodyCodec.parse(description).barcode)
        assertNull(TaskBodyCodec.parse(description).withBarcode(null).barcode)
    }

    @Test
    fun `an ordinary task has no barcode`() {
        assertNull(TaskBodyCodec.parse("melk halen\n\n---\nHerhaling: FREQ=WEEKLY").barcode)
        assertNull(TaskBodyCodec.parse("een notitie\n---\nStreepjescode is iets anders").barcode)
    }

    @Test
    fun `rejects malformed values`() {
        assertNull(Barcode.parse("2620123456789"))
        assertNull(Barcode.parse("ean13 2620123456789"))
        assertNull(Barcode.parse("EAN_13 "))
    }

    @Test
    fun `guesses the format of a typed number`() {
        assertEquals("EAN_13", Barcode.guess("4006381333931").format)
        assertEquals("CODE_128", Barcode.guess("4006381333932").format) // check digit wrong
        assertEquals("EAN_8", Barcode.guess("96385074").format)
        assertEquals("CODE_128", Barcode.guess("NL-123 456").format)
        assertEquals("4006381333931", Barcode.guess(" 4006381333931 ").value)
        assertEquals(Barcode("EAN_13", "4006381333931"), Barcode.guess("4006 3813 3393 1"))
    }
}
