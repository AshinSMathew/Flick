package `in`.ashinsabu.flick.journey


import org.junit.Assert.*
import org.junit.Test

import kotlin.math.abs

class RouteTest {
    private val a = City("West", "A", "", "Asia", Point(0.0,179.0), 300000)
    private val b = City("East", "A", "", "Oceania", Point(0.0,-179.0), 500000)
    private val route = Route(a,42,listOf(RoadLeg(b,listOf(a.at,b.at),mapOf(0 to "East"))))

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
        val trip=Route(a,42,route.legs + RoadLeg(c,listOf(b.at,c.at),mapOf(0 to "Next")))
        val d=route.length
        assertEquals(0,trip.progress(d-1).index)
        assertEquals(b.at,trip.progress(d).position)
        assertEquals(1,trip.progress(d).index)
        assertEquals(150L,trip.progress(d+150).along)
        assertEquals(-178.0,trip.progress(d+d/2).position.lon,1e-5)
        assertEquals("East",trip.road(trip.progress(d-1)))
        assertEquals("Next",trip.road(trip.progress(d)))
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
        assertTrue(runCatching { RoadLeg(a,listOf(a.at),emptyMap()) }.isFailure)
    }

    @Test fun veryLargeTotalsAndPoles() {
        assertEquals(b.at,route.progress(Long.MAX_VALUE).position)
        assertEquals(route.length,route.offsets.last())
        assertTrue(Point(90.0,0.0).toward(b.at,.5).lat.isFinite())
    }

    @Test fun discoveriesAndLimits() {
        val town=b.copy(name="Town",population=25000)
        val village=a.copy(name="Village",population=500,at=Point(.002,180.0))
        val event=requireNotNull(approach(a.at,b.at,village,0L))
        assertTrue(event.near)
        assertEquals(route.length/2.0,event.distance.toDouble(),5.0)
        assertNull(approach(a.at,b.at,village.copy(at=Point(.02,180.0)),0))
        assertNotNull(approach(a.at,b.at,village.copy(population=900000,at=Point(.02,180.0)),0))
        val log=Journal(route,listOf(event,Discovery(town,route.length,false)))
        val date="2026-12-27"
        val (posted,arrivals)=log.reserve(route.length,100,date,true,2)
        assertEquals(listOf(village,town),arrivals.map { it.city })
        assertFalse(posted.limits.allows(date,200,2))
        assertTrue(posted.limits.allows(date,20_000_000,2))
        assertFalse(posted.limits.allows(date,20_000_000,1))
        assertTrue(posted.limits.allows("2026-12-28",20_000_000,1))
        val raw=posted.encode()
        val restored=requireNotNull(Journal.parse(raw,requireNotNull(Route.decode(raw))))
        assertEquals(raw,restored.encode())
        assertTrue(restored.reserve(route.length,99999999,date,true,2).second.isEmpty())
        val denied=log.reserve(route.length,100,date,false,2)
        assertTrue(denied.second.isEmpty())
        assertTrue(denied.first.entries.all { it.status=="silent" })
    }

    @Test fun dateLineGeometryAndCamera() {
        val lines=arcLines(a.at,b.at)
        assertEquals(2,lines.size)
        assertEquals(180.0,lines.first().last().lon,1e-9)
        assertEquals(-180.0,lines.last().first().lon,1e-9)
        assertTrue(lines.all { it.zipWithNext().all { (x,y) -> abs(x.lon-y.lon)<180 } })
        assertEquals(EMPTY_GEO,lineData(listOf(a.at)))
        assertTrue(followZoom(1)>followZoom(500*KM))
        assertTrue(followZoom(Long.MAX_VALUE)>=10.0)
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
