# For this build alone: made-up matches in the row of Home, which is itself out of the menu on a TV.
p='app/src/main/java/tv/own/owntv/features/home/HomeScreen.kt'; s=open(p,encoding='utf8').read()
a='        sportsVm.homeRow.collectAsStateWithLifecycle().value\n    } else emptyList()'; b='    val orderedRows = state.config.visibleOrder\n'
assert a in s and b in s
s=s.replace(a,'        MadeUp\n    } else MadeUp').replace(b,'    val orderedRows = (listOf(HomeRow.LIVE_SPORTS) + state.config.visibleOrder).distinct()\n')
s+="""
private val MadeUp = (1..14).map { n ->
    fun side(l: String, home: Boolean) = tv.own.owntv.core.sports.model.Competitor(
        tv.own.owntv.core.sports.model.Team("$n$l", "Команда $n$l"), home, null, tv.own.owntv.core.sports.model.Score("${n % 4}", n % 4),
    )
    tv.own.owntv.core.sports.model.Match(
        id = "$n", sport = tv.own.owntv.core.sports.model.Sport.SOCCER, feed = "soccer/rus.1", leagueSlug = "rus.1", leagueName = "Лига",
        startMs = System.currentTimeMillis(), state = tv.own.owntv.core.sports.model.MatchState.IN, statusText = "$n'", title = "Матч $n",
        clock = tv.own.owntv.core.sports.model.MatchClock("$n'", 1), competitors = listOf(side("А", true), side("Б", false)), venue = "Стадион $n",
    )
}
"""
open(p,'w',encoding='utf8').write(s)
