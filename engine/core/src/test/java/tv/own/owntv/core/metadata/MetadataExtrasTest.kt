package tv.own.owntv.core.metadata

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetadataExtrasTest {
    private val film = JSONObject(
        """
        {"tagline":"The world will know his name","status":"Released","runtime":150,"release_date":"2026-07-15","budget":400000000,
         "production_countries":[{"iso_3166_1":"US","name":"United States"},{"iso_3166_1":"GB","name":"United Kingdom"}],
         "production_companies":[{"name":"Syncopy"},{"name":"Universal Pictures"},{"name":"Syncopy"}],
         "keywords":{"keywords":[{"id":1,"name":"ancient greece"},{"id":2,"name":"odyssey"}]},
         "release_dates":{"results":[
            {"iso_3166_1":"US","release_dates":[{"certification":""},{"certification":"PG-13"}]},
            {"iso_3166_1":"RU","release_dates":[{"certification":"16+"}]}]}}
        """,
    )

    @Test
    fun `a film says all of it`() {
        val e = MetadataExtras.of(film, "RU")
        assertEquals("The world will know his name", e.tagline)
        assertEquals("Released", e.status)
        assertEquals(150, e.runtimeMin)
        assertEquals("2026-07-15", e.date)
        assertEquals(400_000_000L, e.budget)
        assertEquals("16+", e.age)
        assertEquals(listOf("US", "GB"), e.countries)
        assertEquals(listOf("Syncopy", "Universal Pictures"), e.companies)
        assertEquals(listOf("ancient greece", "odyssey"), e.tags)
    }

    @Test
    fun `a region with no mark of its own takes the American one`() {
        assertEquals("13+", MetadataExtras.of(film, "UZ").age)
    }

    @Test
    fun `a show keeps its words elsewhere`() {
        val show = JSONObject(
            """
            {"status":"Returning Series","first_air_date":"2024-01-21","episode_run_time":[45],"origin_country":["JP"],
             "keywords":{"results":[{"id":1,"name":"anime"}]},"content_ratings":{"results":[{"iso_3166_1":"US","rating":"TV-14"}]}}
            """,
        )
        val e = MetadataExtras.of(show, "RU")
        assertEquals("2024-01-21", e.date)
        assertEquals(45, e.runtimeMin)
        assertEquals(listOf("JP"), e.countries)
        assertEquals(listOf("anime"), e.tags)
        assertEquals("14+", e.age)
    }

    @Test
    fun `what TMDB leaves empty is not there`() {
        val e = MetadataExtras.of(JSONObject("""{"tagline":"","budget":0,"runtime":0,"release_date":null,"production_companies":[]}"""), "RU")
        assertEquals(MetadataExtras(), e)
    }

    @Test
    fun `kept in one column and read back`() {
        val e = MetadataExtras.of(film, "RU")
        assertEquals(e, MetadataExtras.parse(e.toJson()))
        // Asked and empty is not the same as never asked.
        assertEquals(MetadataExtras(), MetadataExtras.parse(MetadataExtras().toJson()))
        assertNull(MetadataExtras.parse(null))
        assertNull(MetadataExtras.parse("not json"))
    }

    @Test
    fun `age marks are said as an age`() {
        assertEquals("13+", MetadataExtras.ageMark("PG-13"))
        assertEquals("7+", MetadataExtras.ageMark("TV-Y7"))
        assertEquals("17+", MetadataExtras.ageMark("R"))
        assertEquals("12+", MetadataExtras.ageMark("12"))
        assertEquals("PG", MetadataExtras.ageMark("PG"))
        assertNull(MetadataExtras.ageMark("NR"))
    }
}
