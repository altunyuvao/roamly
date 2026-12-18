package com.roamly.app.ui

import com.roamly.app.ui.map.parseMapData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MapDataTest {

    @Test fun `gecerli mekanlar okunur, gecersiz koordinat ve bos isim atilir`() {
        val data = parseMapData(
            """{"center":{"lat":41.9,"lon":12.5},
                "places":[
                  {"name":"Kolezyum","category":"tarihi yer","lat":41.89,"lon":12.49,"day":1},
                  {"name":"","lat":41.0,"lon":12.0},
                  {"name":"Okyanus Ortasi","lat":95.0,"lon":12.0},
                  {"name":"Tarihten","lat":41.0,"lon":200.0}
                ]}""",
        )!!
        assertEquals(1, data.places.size)
        assertEquals("Kolezyum", data.places[0].name)
        assertEquals(1, data.places[0].day)
        assertEquals(41.9, data.center!!.lat, 0.0)
    }

    @Test fun `konumsuz mekanlarda yerel ad yoksa isim kullanilir`() {
        val data = parseMapData("""{"places":[],"unplaced":[{"name":"Trevi","category":"gezilecek yer"},{"name":" "}]}""")!!
        assertEquals(1, data.unplaced.size)
        assertEquals("Trevi", data.unplaced[0].localName)
    }

    @Test fun `merkez olmasa da harita verisi gelir`() {
        assertNull(parseMapData("""{"places":[]}""")!!.center)
    }

    @Test fun `bozuk JSON null doner, bilinmeyen alanlar yok sayilir`() {
        assertNull(parseMapData("{bozuk"))
        assertNotNull(parseMapData("""{"places":[],"baska":1}"""))
    }
}
