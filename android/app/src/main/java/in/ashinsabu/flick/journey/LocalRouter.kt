package `in`.ashinsabu.flick.journey

import java.util.PriorityQueue
import kotlin.math.*

// Nodes are keyed by both position and network identity. A bridge and the
// street below it can have the same pixel without sharing a connector.
private data class Node(val at: Point, val key: String)
private data class Edge(val to: Node, val road: Street, val length: Long)
private class Step(val node: Node, val prev: Step?, val via: Edge?, val cost: Double, val length: Long)

private class Roads {
    private val outgoing = HashMap<Node,MutableList<Edge>>()
    private val connectors = HashMap<Grid,MutableSet<String>>()
    private val streets = ArrayList<Street>()
    private val seams = HashMap<Pair<String,Grid>,Point>()
    private val positions = HashMap<Grid,Point>()

    fun add(tile: Tile, data: ByteArray) {
        readStreets(tile,data,{ at,id -> connectors.getOrPut(at) { hashSetOf() }.add(id) },streets::add)
    }

    private fun node(grid: Grid, road: Street): Node {
        val id = connectors[grid]?.firstOrNull { it in road.junctions }
        return Node(positions.getOrPut(grid,grid::point),id ?: road.id)
    }

    // Vector tiles overlap. Long edges may have different clipped endpoints.
    // Split them on the tile seam, joining only the SAME segment within one
    // quantisation unit. Never connect unrelated roads by proximity.
    private fun split(a: Grid, b: Grid, road: Street): List<Node> {
        val cuts = mutableListOf<Pair<Double,Grid>>()
        fun axis(u: Int,v: Int,horizontal: Boolean) {
            if (u == v) return
            val border = (Math.floorDiv(min(u,v),EXTENT)+1)*EXTENT
            if (border >= max(u,v)) return
            val t = (border-u).toDouble()/(v-u)
            val x = if (horizontal) border else (a.x+(b.x-a.x)*t).roundToInt()
            val y = if (horizontal) (a.y+(b.y-a.y)*t).roundToInt() else border
            cuts.add(t to Grid(x.mod(WORLD*EXTENT),y))
        }
        axis(a.x,b.x,true)
        axis(a.y,b.y,false)
        return cuts.sortedBy { it.first }.map { (_,at) ->
            val neighbours = if (at.x % EXTENT == 0) listOf(at,at.copy(y=at.y-1),at.copy(y=at.y+1))
                else listOf(at,at.copy(x=at.x-1),at.copy(x=at.x+1))
            val point = neighbours.firstNotNullOfOrNull { seams[road.id to it] }
                ?: at.point().also { seams[road.id to at] = it }
            Node(point,road.id)
        }
    }

    private fun connect(a: Node,b: Node,road: Street) {
        val d = a.at.roadDistance(b.at)
        if (d == 0L) return
        if (road.forward) outgoing.getOrPut(a) { arrayListOf() }.add(Edge(b,road,d))
        if (road.backward) outgoing.getOrPut(b) { arrayListOf() }.add(Edge(a,road,d))
    }

    fun route(path: Route, goal: City): RoadLeg? {
        for (road in streets) {
            var from = node(road.shape.first(),road)
            for (i in 1 until road.shape.size) {
                val grid = road.shape[i]
                for (cut in split(road.shape[i-1],grid,road)) {
                    connect(from,cut,road)
                    from = cut
                }
                val to = node(grid,road)
                connect(from,to,road)
                from = to
            }
        }
        val queue = PriorityQueue(compareBy<Step> { it.cost }.thenBy { it.node.key })
        val best = HashMap<Node,Double>()
        val previous = path.points.takeLast(5000).toHashSet()
        fun offer(step: Step) {
            if (step.cost < (best[step.node] ?: Double.MAX_VALUE)) {
                best[step.node] = step.cost
                queue.add(step)
            }
        }
        if (path.points.isEmpty()) {
            // Prefer nearby through roads. Multiple roots let a disconnected
            // cul-de-sac lose to a slightly more distant connected street.
            val roots = outgoing.entries.groupBy({ it.value.minOf { edge -> edge.road.cost } },{ it.key })
            for ((weight,nodes) in roots) {
                val snap = nodes.minBy { it.at.distance(path.end) }
                val gap = snap.at.distance(path.end)
                if (gap <= 750_000_000L) offer(Step(snap,null,null,gap*6.0+(weight-1)*150_000_000,0))
            }
        } else {
            val prior = path.points[path.points.lastIndex-1]
            for ((node,edges) in outgoing) if (node.at == prior)
                for (edge in edges) if (edge.to.at == path.end) offer(Step(edge.to,null,null,0.0,0))
        }
        val heading = path.end.bearing(goal.at)
        val forward = if (path.points.isEmpty()) heading else
            path.progress((path.length-700_000_000L).coerceAtLeast(0)).position.bearing(path.end)
        var winner: Step? = null
        var score = Double.NEGATIVE_INFINITY
        while (queue.isNotEmpty()) {
            val step = queue.remove()
            if (step.cost != best[step.node]) continue
            val edges = outgoing[step.node] ?: continue
            val at = step.node.at
            if (step.length >= 250_000_000L && edges.any { it.to != step.prev?.node && it.to.at !in previous }) {
                val bearing = path.end.bearing(at)
                val reach = path.end.distance(at)
                val value = reach*(2.3+cos(bearing-forward)*.65+cos(bearing-heading)*.4) -
                    step.cost*.8 - requireNotNull(step.via).road.cost*110_000_000
                if (value > score) {
                    score = value
                    winner = step
                }
            }
            if (step.length > 3*KM) continue
            for (edge in edges) {
                if (edge.to.at in previous || edge.to == step.prev?.node) continue
                val turn = if (step.via != null && step.via.road.id != edge.road.id) 15_000_000 else 0
                offer(Step(edge.to,step,edge,step.cost + edge.length*edge.road.cost + turn,step.length+edge.length))
            }
        }
        val chain = generateSequence(winner) { it.prev }.toList().asReversed()
        if (chain.size < 2) return null
        val names = linkedMapOf<Int,String>()
        var current: String? = null
        for (i in 1 until chain.size) {
            val label = requireNotNull(chain[i].via).road.name
            if (current != label) names[i-1] = label
            current = label
        }
        return RoadLeg(goal,chain.map { it.node.at },names)
    }
}

internal class LocalRouter(private val load: (Tile)->ByteArray?) {
    fun fetch(path: Route, goal: City): RoadLeg? {
        val center = Tile.of(path.end)
        val roads = Roads()
        val seen = hashSetOf<Tile>()
        fun include(tile: Tile) {
            if (tile.y in 0 until WORLD && seen.add(tile)) load(tile)?.let { roads.add(tile,it) }
        }
        include(center)
        if (path.points.isNotEmpty()) include(Tile.of(path.points[path.points.lastIndex-1]))
        val x = ((path.end.lon+180)/360*WORLD).mod(1.0)
        val y = ((1-asinh(tan(Math.toRadians(path.end.lat)))/PI)*WORLD/2).mod(1.0)
        val dx = if (x < .25) -1 else if (x > .75) 1 else 0
        val dy = if (y < .25) -1 else if (y > .75) 1 else 0
        if (dx != 0) include(Tile((center.x+dx).mod(WORLD),center.y))
        if (dy != 0) include(Tile(center.x,center.y+dy))
        if (dx != 0 && dy != 0) include(Tile((center.x+dx).mod(WORLD),center.y+dy))
        return roads.route(path,goal)
    }
}
