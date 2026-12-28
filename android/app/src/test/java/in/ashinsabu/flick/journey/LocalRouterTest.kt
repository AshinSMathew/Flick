package `in`.ashinsabu.flick.journey

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LocalRouterTest {
    private fun fixture() = RoadTiles { path,start,size ->
        if (path.startsWith("/?")) "<Prefix>tiles/2026-12-16.0/</Prefix>".toByteArray()
        else {
            val name = if (start == 0L) "root" else start.toString()
            checkNotNull(javaClass.getResourceAsStream("/transport/$name")) { "Missing byte range $name" }
                .use { it.readBytes() }.also { assertEquals(size,it.size) }
        }
    }

    @Test fun tileRangesAreCachedForTheSelectedRelease() {
        val root = javaClass.getResourceAsStream("/transport/root")!!.use { it.readBytes() }
        val ranges = listOf(135087311216L,93096422847L,93096500576L).associateWith {
            javaClass.getResourceAsStream("/transport/$it")!!.use { stream -> stream.readBytes() }
        }
        val calls = mutableListOf<String>()
        var release = "2026-12-16.0"
        val tiles = RoadTiles { path,start,_ ->
            if (path.startsWith("/?")) "<Prefix>tiles/$release/</Prefix>".toByteArray()
            else {
                calls.add("$path $start")
                if (path.contains("/$release/")) {
                    if (start==0L) root else requireNotNull(ranges[start])
                } else error("Old release")
            }
        }
        val tile = Tile(11686,7780)
        val a = tiles.load(tile)
        assertArrayEquals(a,tiles.load(tile))
        assertEquals(3,calls.size)
        assertTrue(calls.all { it.contains(release) })
        assertEquals(3,calls.size)
    }

    @Test fun liveRoadDataCoversRepresentativeContinents() = runBlocking {
        if (System.getenv("FLICK_TEST_LIVE") != "1") return@runBlocking
        val tiles = RoadTiles()
        PlaceIndex(ApplicationProvider.getApplicationContext<Application>()).use { index ->
            for ((query,continent) in listOf(
                "Kollam, India" to "Asia", "London, UK" to "Europe",
                "Cape Town, South Africa" to "Africa", "Toronto, Canada" to "North America",
                "Sao Paulo, Brazil" to "South America", "Sydney, Australia" to "Oceania"
            )) {
                val origin = index.search(query).first()
                assertEquals(continent,origin.continent)
                val start = Route(origin,42)
                val leg = requireNotNull(LocalRouter(tiles::load).fetch(start,start.candidates(index).first())) {
                    "No connected road from " + query
                }
                val saved = Journal(start,emptyList()).append(leg,index,407_680_000L)
                assertTrue(saved.route.points.size > 2)
                assertTrue(saved.route.progress(407_680_000L).index > 0)
                assertTrue(saved.route.length > 407_680_000L)
                val current = saved.route.progress(407_680_000L)
                println(query + " · " + saved.route.points.size + " road vertices · " + saved.route.road(current))
            }
        }
    }

    @Test fun existingDistanceOnRealRoads() = runBlocking {
        val live = System.getenv("FLICK_TEST_LIVE") == "1"
        val tiles = if (live) RoadTiles() else fixture()
        PlaceIndex(ApplicationProvider.getApplicationContext<Application>()).use { index ->
            val start = index.search("Kottarakara, India").first()
            val path = Route(start,42)
            val router = LocalRouter(tiles::load)
            val goal = path.candidates(index).first()
            val leg = requireNotNull(router.fetch(path,goal))
            val total = 407_680_000L
            val log = Journal(path,emptyList()).append(leg,index,total)
            val route = log.route
            val now = route.progress(total)
            println("$start · $goal · ${route.points.size} points · ${route.length} · ${route.road(now)} · $now")
            assertTrue(route.length > total)
            assertTrue(route.points.first().distance(start.at) < 750_000_000L)
            assertTrue(now.index > 1)
            assertEquals(total,route.offsets[now.index]+now.along)
            assertFalse(route.road(now).isNullOrBlank())
            if (!live) {
                assertEquals("Kollam Tenkashi Road",route.road(now))
                assertEquals(9.000708,now.position.lat,.000002)
                assertEquals(76.771815,now.position.lon,.000002)
            }
            assertTrue(route.heading(total) in 0.0..360.0)
            val restored = Journal.restore(log.encode(),start)
            assertEquals(now,restored.route.progress(total))
            assertEquals(route.points,restored.route.points)
            assertEquals(start,restored.route.origin)
            assertTrue(restored.reserve(total,100,"today",true,2).second.isEmpty())
            assertNotEquals(EMPTY_GEO,lineData(route.points.take(now.index+1)+now.position))
            assertTrue(runCatching { RoadTiles { _,_,_ -> throw IOException() }.load(Tile.of(start.at)) }.isFailure)
            assertEquals(now,restored.route.progress(total))
            if (live) {
                var trip = restored
                repeat(3) {
                    val before = trip.route
                    val extension = requireNotNull(router.fetch(before,before.candidates(index).first()))
                    assertEquals(before.end,extension.points.first())
                    trip = trip.append(extension,index,total)
                    println("Extension $it · ${trip.route.length} · ${trip.route.end} · ${trip.entries.size} discoveries")
                    assertTrue(trip.route.length > before.length)
                    assertEquals(now,trip.route.progress(total))
                }
                val london = index.search("London, UK").first()
                val londonRoute = Route(london,23)
                val londonLeg = requireNotNull(router.fetch(londonRoute,londonRoute.candidates(index).first()))
                val londonLog = Journal(londonRoute,emptyList()).append(londonLeg,index,0L)
                println("London · ${londonLog.route.length} · ${londonLog.entries.size} discoveries")
                assertTrue(londonLog.entries.isNotEmpty())
                val (sent,arrivals) = londonLog.reserve(londonLog.route.length,1L,"today",true,2)
                assertTrue(arrivals.isNotEmpty())
                assertTrue(Journal.restore(sent.encode(),london).reserve(londonLog.route.length,2L,"today",true,2).second.isEmpty())
            }
        }
    }
}
