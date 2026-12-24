package `in`.ashinsabu.flick.journey

import `in`.ashinsabu.flick.ui.Camera

import org.junit.Assert.*
import org.junit.Test

import kotlin.math.abs

class RouteTest {
    private val a = City("West", "A", "", "Asia", Point(0.0,179.0), 300000)
    private val b = City("East", "A", "", "Oceania", Point(0.0,-179.0), 500000)
    private val route = Route(listOf(a,b))

    @Test fun distanceAndDateLine() {
        assertEquals(222.39, a.at.distance(b.at).toDouble()/KM, .01)
        val mid = a.at.toward(b.at,.5)
        assertEquals(180.0, abs(mid.lon), 1e-7)
        assertEquals(0.0, mid.lat, 1e-7)
        assertEquals(a.at, a.at.toward(a.at,.5))
        assertTrue(Point(0.0,0.0).toward(Point(0.0,180.0),.5).lon.isFinite())
    }

    @Test fun passesExactBoundariesAndRetainsRemainder() {
        val c=b.copy(name="C",at=Point(0.0,-177.0),country="B")
        val trip=Route(listOf(a,b,c))
        val d=route.length
        assertEquals(0,trip.progress(d-1).index)
        assertEquals(b.at,trip.progress(d).position)
        assertEquals(1,trip.progress(d).index)
        assertEquals(150L,trip.progress(d+150).along)
        assertEquals(-178.0,trip.progress(d+d/2).position.lon,1e-5)
        assertTrue(trip.location(trip.progress(d-1)).startsWith("Approaching"))
        assertTrue(trip.location(trip.progress(d)).startsWith("In East"))
        assertFalse(trip.message(trip.progress(1),1).contains("passport"))
        assertEquals(listOf(a,b,c),Route.decode(trip.encode())!!.stops)
        assertEquals(kotlin.math.PI/2,a.at.bearing(b.at),1e-8)
    }

    @Test fun legacyAndCorruption() {
        val old = a.encode().substringBeforeLast('\t')+"\n"+b.encode()+"\n#trip1\n5000"
        assertNull(Route.decode(old))
        assertEquals(a,Route.origin(old))
        assertNull(Route.decode("#earth1\n"+a.encode()+"\nbad"))
        assertNull(Route.origin("broken"))
        assertTrue(runCatching { Route(listOf(a,a)) }.isFailure)
    }

    @Test fun veryLargeTotalsAndSphericalCamera() {
        val trip=Route(listOf(a,b,a))
        val now=trip.progress(Long.MAX_VALUE)
        assertEquals(Long.MAX_VALUE,now.laps*trip.length+trip.offsets[now.index]+now.along)
        val camera=Camera(a.at,1f)
        assertEquals(0f,camera.project(a.at,100f)!!.x,.001f)
        assertNull(camera.project(Point(0.0,0.0),100f))
        assertTrue(camera.project(b.at,100f)!!.x>0)
        assertTrue(Point(90.0,0.0).toward(b.at,.5).lat.isFinite())
    }

    @Test fun allNewCitiesNotifyOnceIncludingSmallTowns() {
        val town=b.copy(name="Town",population=25000)
        val city=b.copy(name="City",at=Point(0.0,-170.0))
        val first=Route(listOf(a,town))
        val onward=Route(listOf(a,town,city,b.copy(at=Point(0.0,-160.0))))
        assertTrue(onward.arrivalsFrom(null,first.length).isEmpty())
        assertTrue(onward.arrivalsFrom(first,first.length-1).isEmpty())
        assertEquals(listOf(town),onward.arrivalsFrom(first,first.length))
        assertTrue(onward.arrivalsFrom(onward,first.length).isEmpty())
        assertEquals(listOf(town,city),onward.arrivalsFrom(first,onward.offsets[2]))
        val restored=Route.decode(onward.encode())!!
        assertTrue(restored.arrivalsFrom(restored,onward.offsets[2]).isEmpty())
    }

    @Test fun comparisons() {
        for ((m,id) in listOf(250.0 to "pool",828.0 to "burj",42195.0 to "marathon",
            88490.0 to "everest",384400000.0 to "moon")) {
            val total=(m*1e6).toLong()
            val reference=equivalents(total).first()
            assertEquals(id,reference.id)
            assertTrue(reference.source.isNotEmpty())
            assertTrue(reference.describe(total).contains(reference.name))
        }
    }
}
