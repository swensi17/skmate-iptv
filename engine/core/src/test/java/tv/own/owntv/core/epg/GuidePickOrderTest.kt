package tv.own.owntv.core.epg

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The order of the "Match EPG" list. A big guide used to open at the letter "А" and end at the 300th name. */
class GuidePickOrderTest {

    private fun guide(name: String, id: String = name, programmes: Boolean = true) = GuideCandidate(
        epgChannelId = id,
        displayName = name,
        hasProgrammes = programmes,
        normName = EpgMatcher.normalizeForEpg(name),
        normId = EpgMatcher.normalizeForEpg(id),
    )

    private val filler = ('А'..'Я').filter { it !in "ЪЫЬ" }
        .flatMap { l -> (0 until 100).map { guide("$l$l${l}ович ${'а' + it % 32}${'а' + it / 32}", "f$l$it") } }

    private fun pick(name: String, items: List<GuideCandidate>, vararg also: String, whole: Boolean = true) =
        runBlocking { GuidePickOrder.of(listOf(name) + also, items, whole) }

    @Test
    fun aCyrillicChannelFindsItsLatinGuideName() {
        assertEquals("Rossiya 1", pick("RU: Россия 1 FHD", filler + guide("Rossiya 1") + guide("Rossiya 24")).similar.first().displayName)
        assertEquals("REN TV", pick("Рен ТВ", filler + guide("REN TV") + guide("RTVi")).similar.first().displayName)
    }

    @Test
    fun aLatinChannelFindsItsCyrillicGuideName() {
        assertEquals("Россия 1", pick("Rossiya 1 HD", filler + guide("Россия 24") + guide("Россия 1")).similar.first().displayName)
        assertEquals("Матч ТВ", pick("Match TV", filler + guide("Матч ТВ")).similar.first().displayName)
    }

    @Test
    fun prefixesQualityAndTimeShiftDoNotHideTheChannel() {
        val items = filler + guide("Рен ТВ") + guide("Рен ТВ +4") + guide("Рен ТВ +2") + guide("Россия 1")
        assertEquals("Рен ТВ +2", pick("Рен ТВ +2", items).similar.first().displayName)
        assertEquals("Рен ТВ", pick("RU | Рен ТВ HD", items).similar.first().displayName)
        assertEquals("Россия 1", pick("RU: Россия 1 FHD", items).similar.first().displayName)
    }

    @Test
    fun aRenamedChannelIsFoundByItsOwnName() {
        val list = pick("Дедушкин", filler + guide("Звезда"), "Звезда HD")
        assertEquals("Звезда", list.similar.first().displayName)
    }

    @Test
    fun aFaintLikenessIsStillOffered() {
        val list = pick("Qwxz", listOf(guide("Zq one"), guide("Alpha", programmes = false)))
        assertEquals("Zq one", list.similar.first().displayName)
    }

    @Test
    fun channelsWithProgrammesStandAboveEmptyOnes() {
        val list = pick("НТВ", filler + guide("НТВ", "empty", programmes = false) + guide("НТВ Хит", "full"))
        assertEquals("full", list.similar.first().epgChannelId)
        assertEquals("empty", list.similar.last().epgChannelId)
    }

    @Test
    fun everyChannelIsListedUnderItsLetter() {
        val items = (filler + guide("Россия 1") + guide("ёлка") + guide("«Рыжий»") + guide("2x2")).shuffled()
        val list = pick("Россия 1", items)
        assertEquals(items.size, list.others.size)
        val keys = list.others.map { GuidePickOrder.key(it.displayName.orEmpty()) }
        assertEquals(keys.sorted(), keys)
        assertEquals("#", list.letters.first().text)
        assertEquals("Р", list.letters[list.ownLetter].text)
        list.letters.drop(1).forEach { assertTrue(keys[it.at].startsWith(it.text.lowercase())) }
        assertTrue(list.letters.none { it.text == "Ё" })
    }

    @Test
    fun aSearchListsEachChannelOnce() {
        val items = listOf(guide("Россия 1"), guide("Россия 24"), guide("Россия К"))
        val list = pick("Россия 1", items, whole = false)
        assertEquals(3, (list.similar + list.others).distinctBy { it.epgChannelId }.size)
        assertEquals(3, list.similar.size + list.others.size)
    }
}
