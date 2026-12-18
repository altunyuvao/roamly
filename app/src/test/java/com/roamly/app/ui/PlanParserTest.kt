package com.roamly.app.ui

import com.roamly.app.model.AiTripPlan
import com.roamly.app.ui.aiplan.DayPart
import com.roamly.app.ui.aiplan.parseAiPlan
import com.roamly.app.ui.aiplan.parsePlan
import com.roamly.app.ui.aiplan.parsePlanJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanParserTest {

    private val json = """
        {"overview":["Roma'ya hos geldin"],
         "days":[
           {"day":1,"title":"Antik Roma","morning":["Kolezyum"],"afternoon":["Forum Romanum"],"evening":[" "],"notes":["Bilet onceden alin"]},
           {"title":"  ","morning":[],"afternoon":["Trevi"],"evening":["Trastevere'de aksam yemegi"]}
         ],
         "warnings":["  Bir mekan dogrulanamadi ","" ],
         "bilinmeyen_alan": 5}
    """.trimIndent()

    @Test fun `yapilandirilmis plan gunlere ve bolumlere ayrilir`() {
        val plan = parsePlanJson(json)!!
        assertEquals(listOf("• Roma'ya hos geldin"), plan.overview)
        assertEquals(2, plan.days.size)
        val d1 = plan.days[0]
        assertEquals(1, d1.number)
        assertEquals("Antik Roma", d1.title)
        // Bos "aksam" satiri atilir; sabah ve ogleden sonra kalir.
        assertEquals(listOf(DayPart.Morning, DayPart.Afternoon), d1.slots.map { it.part })
        assertEquals(listOf("• Kolezyum"), d1.slots[0].lines)
        assertEquals(listOf("• Bilet onceden alin"), d1.notes)
    }

    @Test fun `gun numarasi yoksa sira kullanilir, bos baslik null olur`() {
        val d2 = parsePlanJson(json)!!.days[1]
        assertEquals(2, d2.number)
        assertNull(d2.title)
    }

    @Test fun `uyarilar kirpilir ve bos olanlar atilir`() {
        assertEquals(listOf("Bir mekan dogrulanamadi"), parsePlanJson(json)!!.warnings)
    }

    @Test fun `bozuk ya da gunsuz JSON null doner`() {
        assertNull(parsePlanJson("bu json degil"))
        assertNull(parsePlanJson("""{"days":[]}"""))
    }

    @Test fun `JSON kullanilamazsa duz metne dusulur`() {
        val plan = parseAiPlan(AiTripPlan("t1", "Gün 1: Tarihi Yarımada\nSabah: Ayasofya", json = "bozuk"))
        assertEquals(1, plan.days.size)
        assertEquals("Tarihi Yarımada", plan.days[0].title)
    }

    @Test fun `duz metin plan gunlere ve gun bolumlerine ayrilir`() {
        val text = """
            ## Genel bakis
            Guzel bir gezi.
            ## Gün 1 - Tarihi Yarımada
            **Sabah:** Ayasofya
            Öğleden sonra: Topkapi Sarayi
            * Yaninda su alin
            Akşam (19:00) Galata'da yemek
            ## 2. Gün
            Sabah: Kadikoy
        """.trimIndent()
        val plan = parsePlan(text)
        assertEquals(listOf("Genel bakis", "Guzel bir gezi."), plan.overview)
        assertEquals(2, plan.days.size)
        val d1 = plan.days[0]
        assertEquals("Tarihi Yarımada", d1.title)
        assertEquals(listOf(DayPart.Morning, DayPart.Afternoon, DayPart.Evening), d1.slots.map { it.part })
        assertEquals(listOf("Ayasofya"), d1.slots[0].lines)
        assertTrue(d1.slots[1].lines.contains("• Yaninda su alin"))
        assertEquals(2, plan.days[1].number)
    }

    @Test fun `tanimlanamayan metin kaybolmaz`() {
        val plan = parsePlan("Sadece serbest bir yazi\nBir satir daha")
        assertTrue(plan.days.isEmpty())
        assertEquals(2, plan.overview.size)
        assertNotNull(plan)
    }
}
