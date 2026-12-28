package app.vinkje.domain

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class SpokenItemsTest {
    private fun check(text: String, vararg items: String) = assertEquals(items.toList(), SpokenItems.split(text))

    @Test
    fun `an enumeration becomes separate tasks`() {
        check("Melk, eieren en brood.", "Melk", "Eieren", "Brood")
        check("melk, eieren en brood", "Melk", "Eieren", "Brood")
        check("Melk, eieren, en een half brood.", "Melk", "Eieren", "Een half brood")
        check("Melk, twee pakken yoghurt en een brood", "Melk", "Twee pakken yoghurt", "Een brood")
    }

    @Test
    fun `sentences and lines are separate tasks`() {
        check("Melk. Eieren. Brood.", "Melk", "Eieren", "Brood")
        check("Melk\nEieren", "Melk", "Eieren")
        check("Jan en Piet bellen. Melk, eieren en brood.", "Jan en Piet bellen", "Melk", "Eieren", "Brood")
    }

    @Test
    fun `en without commas only separates single words`() {
        check("Wc-papier en tandpasta.", "Wc-papier", "Tandpasta")
        check("Melk en eieren en brood", "Melk", "Eieren", "Brood")
        check("Jan en Piet bellen.", "Jan en Piet bellen")
    }

    @Test
    fun `numbers stay whole`() {
        check("1,5 liter melk, 2.5 kilo aardappels", "1,5 liter melk", "2.5 kilo aardappels")
        check("Om 3 uur bellen, 6 eieren", "Om 3 uur bellen", "6 eieren")
    }

    @Test
    fun `nothing said gives nothing`() {
        check("")
        check(" ... ")
        check(",\n.")
    }
}
