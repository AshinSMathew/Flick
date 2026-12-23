package `in`.ashinsabu.flick.journey

import `in`.ashinsabu.flick.ui.Projector
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs

class RouteTest {
    private val a = City("West", "A", "", "Asia", Point(0.0,179.0), 300000)
    private val b = City("East", "A", "", "Oceania", Point(0.0,-179.0), 500000)
    private val route = Route.plan(a,b,emptyList())

    @Test fun distanceAndDateLine() {
        assertEquals(222.39, a.at.distance(b.at).toDouble()/KM, .01)
        val mid = a.at.toward(b.at,.5)
        assertEquals(180.0, abs(mid.lon), 1e-7)
        assertEquals(0.0, mid.lat, 1e-7)
        assertEquals(a.at, a.at.toward(a.at,.5))
        assertTrue(Point(0.0,0.0).toward(Point(0.0,180.0),.5).lon.isFinite())
    }

    @Test fun tripCountsNewDistanceAndStopsExactlyOnce() {
        val encoded = route.encode(from=23*KM)
        val trip = Route.decode(encoded)!!
        val finish = trip.baseline+trip.length
        assertEquals(a.at, trip.progress(23*KM).position)
        assertEquals(0L, trip.progress(0).covered)
        assertEquals(20_000_000L,trip.progress(23*KM+20_000_000L).covered)
        assertEquals(1L,trip.progress(finish-1).remaining)
        assertFalse(trip.shouldNotify(finish-1))
        assertTrue(trip.shouldNotify(finish))
        assertEquals(b.at,trip.progress(finish).position)
        assertEquals(b.at,trip.progress(Long.MAX_VALUE).position)
        assertEquals(trip.length,trip.progress(Long.MAX_VALUE).covered)
        assertFalse(Route.decode(trip.encode(sent=true))!!.shouldNotify(finish+KM))
        assertNull(Route.decode("broken"))
    }

    @Test fun actualCitiesAndRoadsRoundTrip() {
        val cities = File("src/main/assets/journey/cities.tsv").readLines().map(City::parse)
        val start = cities.first { it.name == "New Delhi" }
        val lines = readRegion(File("src/main/assets/journey/regions.bin").inputStream(),start.country)
        val trip = cities.filter { it.country == start.country && it.at != start.at }
            .sortedBy { it.at.distance(start.at) }.take(10).asSequence()
            .map { Route.plan(start,it,lines) }.first { it.byRoad }
        assertEquals(trip.path,Route.decode(trip.encode())!!.path)
        assertEquals(trip.end.at,trip.progress(trip.length).position)
        assertFalse(Route.plan(start,cities.first { it.name == "Tokyo" },emptyList()).byRoad)
    }

    @Test fun followsRoadBendsAndFindsNearestPlace() {
        val bend = Point(1.0,179.0)
        val road = listOf(a.at,bend,b.at)
        val path = Route.plan(a,b,listOf(MapLine(2,road)))
        assertEquals(road,path.path)
        val here = path.progress(a.at.distance(bend))
        assertEquals(bend,here.position)
        assertEquals(bend.distance(b.at),here.remaining)
        assertEquals(a,bend.nearest(listOf(a,b)))
        assertEquals("north",a.at.directionTo(bend))
        assertEquals("east",a.at.directionTo(b.at))
    }

    @Test fun keepsLegacyStartAndRejectsIdenticalEndpoints() {
        val old = a.encode()+"\n"+b.encode()
        assertNull(Route.decode(old))
        assertEquals(a,Route.origin(old))
        assertTrue(runCatching { Route.plan(a,a,emptyList()) }.isFailure)
    }

    @Test fun mapFramesTwentyMetresAndWrapsDateLine() {
        val start = Point(12.5, 179.99995)
        val finish = Point(12.5, -179.99987)
        val map = Projector(listOf(start,finish),320f,268f,1f,Offset.Zero)
        val width = map.x(finish)-map.x(start)
        assertTrue(width > 50 && width < 320)
        assertEquals(20.0,width*map.metresPerPixel,.6)
        assertTrue(map.y(start) in 0f..268f)
        val zero = Projector(listOf(start,start),320f,268f,1f,Offset.Zero)
        assertEquals(160f,zero.x(start),.01f)
    }
}
