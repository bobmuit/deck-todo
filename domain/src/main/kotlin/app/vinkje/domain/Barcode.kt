package app.vinkje.domain

/**
 * A loyalty card's barcode, stored in the card footer as `Streepjescode: EAN_13 2620123456789`.
 * [format] is a ZXing BarcodeFormat name; the value is everything after the first space, so
 * it may hold spaces of its own.
 */
data class Barcode(val format: String, val value: String) {
    fun format(): String = "$format $value"

    companion object {
        private val formatName = Regex("""[A-Z][A-Z0-9_]*""")

        fun parse(text: String): Barcode? {
            val space = text.indexOf(' ')
            if (space <= 0) return null
            val format = text.substring(0, space)
            val value = text.substring(space + 1).trim()
            return if (formatName.matches(format) && value.isNotEmpty()) Barcode(format, value) else null
        }

        /** The format for a number typed by hand: the retail formats by length, else Code 128. */
        fun guess(value: String): Barcode {
            // "2620 1234 5678 9" as printed on the card: the spaces are not part of the code.
            val compact = value.filterNot { it.isWhitespace() }
            val digits = compact.isNotEmpty() && compact.all { it.isDigit() }
            val v = if (digits) compact else value.trim()
            val format = when {
                digits && v.length == 13 && ean13CheckOk(v) -> "EAN_13"
                digits && v.length == 8 -> "EAN_8"
                digits && v.length == 12 -> "UPC_A"
                else -> "CODE_128"
            }
            return Barcode(format, v)
        }

        private fun ean13CheckOk(v: String): Boolean {
            val sum = v.take(12).mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum()
            return (10 - sum % 10) % 10 == v[12] - '0'
        }
    }
}
