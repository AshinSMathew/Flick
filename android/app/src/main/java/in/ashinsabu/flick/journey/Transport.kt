package `in`.ashinsabu.flick.journey

import org.json.JSONArray
import java.nio.ByteBuffer
import kotlin.math.*

// Overture transportation PMTiles use Mapbox Vector Tile protobuf messages.
// Work in the global tile grid so neighbouring tiles share the same vertices.
internal data class Grid(val x: Int, val y: Int) {
    fun point(): Point {
        val scale = WORLD.toDouble()*EXTENT
        fun rounded(v: Double) = (v*1e6).roundToInt()/1e6
        return Point(rounded(Math.toDegrees(atan(sinh(PI*(1-2*y/scale))))),
            rounded(x.mod(WORLD*EXTENT)*360.0/scale-180))
    }
}

internal data class Street(val id: String, val name: String, val cost: Double,
    val forward: Boolean, val backward: Boolean, val junctions: Set<String>, val shape: List<Grid>)

private fun ByteBuffer.block(): ByteBuffer {
    val n = number().toInt()
    require(n in 0..remaining())
    val part = slice()
    part.limit(n)
    position(position()+n)
    return part
}

private inline fun ByteBuffer.fields(consume: (Int,ByteBuffer)->Unit) {
    while (hasRemaining()) {
        val tag = number().toInt()
        when (tag and 7) {
            0 -> number()
            1 -> position(position()+8)
            2 -> consume(tag ushr 3,block())
            5 -> position(position()+4)
            else -> error("Unknown vector tile field")
        }
    }
}

private fun ByteBuffer.text() = String(array(),arrayOffset()+position(),remaining(),Charsets.UTF_8)
private fun ByteBuffer.delta(): Int {
    val v = number().toInt()
    return (v ushr 1) xor -(v and 1)
}

private fun Tile.lines(data: ByteBuffer, emit: (List<Grid>)->Unit) {
    var px = x*EXTENT
    var py = y*EXTENT
    var line = arrayListOf<Grid>()
    while (data.hasRemaining()) {
        val command = data.number().toInt()
        val op = command and 7
        require(op == 1 || op == 2)
        require(command ushr 3 <= data.remaining()/2)
        repeat(command ushr 3) {
            if (op == 1 && line.isNotEmpty()) {
                emit(line)
                line = arrayListOf()
            }
            px += data.delta()
            py += data.delta()
            require(px-x*EXTENT in -EXTENT..2*EXTENT && py-y*EXTENT in -EXTENT..2*EXTENT)
            line.add(Grid(px,py))
        }
    }
    if (line.isNotEmpty()) emit(line)
}

private val weights = mapOf("motorway" to 1.0,"trunk" to 1.05,"primary" to 1.1,
    "secondary" to 1.3,"tertiary" to 1.65,"unclassified" to 2.45,
    "residential" to 3.2,"living_street" to 4.0)
private val wanted = setOf("id","subtype","class","connectors","access_restrictions",
    "prohibited_transitions","@name","routes")

internal fun readStreets(tile: Tile, bytes: ByteArray, junction: (Grid,String)->Unit, street: (Street)->Unit) {
    ByteBuffer.wrap(bytes).fields { field,layer ->
        if (field != 3) return@fields
        val keys = ArrayList<String>()
        val values = ArrayList<ByteBuffer>()
        val features = ArrayList<ByteBuffer>()
        var name = ""
        layer.fields { tag,v ->
            when (tag) {
                1 -> name = v.text()
                2 -> features.add(v)
                3 -> keys.add(v.text())
                4 -> values.add(v)
            }
        }
        if (name != "connector" && name != "segment") return@fields
        for (feature in features) {
            val tags = HashMap<String,String>()
            var geometry: ByteBuffer? = null
            feature.fields { tag,v ->
                if (tag == 4) geometry = v
                if (tag == 2) while (v.hasRemaining()) {
                    val key = keys[v.number().toInt()]
                    val value = values[v.number().toInt()]
                    if (key in wanted) value.duplicate().fields { type,data ->
                        if (type == 1) tags[key] = data.text()
                    }
                }
            }
            val id = tags["id"] ?: continue
            val shape = geometry ?: continue
            if (name == "connector") {
                tile.lines(shape) { junction(it.first(),id) }
                continue
            }
            if (tags["subtype"] != "road") continue
            val cost = weights[tags["class"]] ?: continue
            var forward = true
            var backward = true
            val restrictions = tags["access_restrictions"]?.let(::JSONArray)
            for (i in 0 until (restrictions?.length() ?: 0)) {
                val rule = requireNotNull(restrictions).getJSONObject(i)
                if (rule.optString("access_type") == "allowed") continue
                val condition = rule.optJSONObject("when")
                val modes = condition?.optJSONArray("mode")
                if (modes != null && (0 until modes.length()).none {
                    modes.optString(it) in listOf("car","motor_vehicle","vehicle","motorcar")
                }) continue
                when (condition?.optString("heading")) {
                    "forward" -> forward = false
                    "backward" -> backward = false
                    else -> { forward = false; backward = false }
                }
            }
            if (!forward && !backward) continue
            val refs = JSONArray(tags["connectors"] ?: continue)
            val ids = buildSet {
                for (i in 0 until refs.length()) add(refs.getJSONObject(i).getString("connector_id"))
            }
            val label = tags["@name"].orEmpty().ifBlank {
                tags["routes"]?.let { JSONArray(it).optJSONObject(0)?.optString("ref") }.orEmpty()
            }
            // Avoid making a prohibited turn when a conditional rule is present.
            val links = if ("prohibited_transitions" in tags) emptySet() else ids
            tile.lines(shape) { line ->
                if (line.size > 1) street(Street(id,label,cost,forward,backward,links,line))
            }
        }
    }
}
