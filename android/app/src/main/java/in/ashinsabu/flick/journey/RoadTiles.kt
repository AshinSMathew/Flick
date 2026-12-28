package `in`.ashinsabu.flick.journey

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import kotlin.math.*

// Zoom 14 is the highest detail published for Overture transportation.
internal const val WORLD = 16384
internal const val EXTENT = 4096
internal data class Tile(val x: Int, val y: Int) {
    val id: Long get() {
        var a = x
        var b = y
        var n = WORLD / 2
        var d = (WORLD.toLong()*WORLD-1)/3
        while (n > 0) {
            val rx = if (a and n != 0) 1 else 0
            val ry = if (b and n != 0) 1 else 0
            d += n*n*((3*rx) xor ry)
            if (ry == 0) {
                val u = a
                a = if (rx == 0) b else n-1-b
                b = if (rx == 0) u else n-1-u
            }
            n /= 2
        }
        return d
    }

    companion object {
        fun of(at: Point): Tile {
            val x = (at.lon+180)/360 * WORLD
            val y = (1-asinh(tan(Math.toRadians(at.lat)))/PI)*WORLD/2
            require(y >= 0 && y < WORLD)
            return Tile(x.toInt().mod(WORLD),y.toInt())
        }
    }
}

private fun InputStream.bounded(limit: Int): ByteArray = use {
    val bytes = ByteArrayOutputStream()
    val buf = ByteArray(16384)
    while (true) {
        val n = read(buf)
        if (n < 0) break
        if (bytes.size()+n > limit) throw IOException("Road data too large")
        bytes.write(buf,0,n)
    }
    bytes.toByteArray()
}

internal fun inflateTile(bytes: ByteArray) = GZIPInputStream(bytes.inputStream()).bounded(12*1024*1024)

private const val BUCKET = "https://overturemaps-extras-us-west-2.s3.us-west-2.amazonaws.com"

private fun request(path: String, offset: Long, size: Int): ByteArray {
    require(size in 1..4194304 && offset >= 0)
    val http = URL(BUCKET+path).openConnection() as HttpURLConnection
    try {
        http.connectTimeout = 8000
        http.readTimeout = 15000
        http.instanceFollowRedirects = false
        http.setRequestProperty("User-Agent","FlickAndroid/ScrollJourney")
        http.setRequestProperty("Accept-Encoding","identity")
        val range = "$offset-${Math.addExact(offset,size.toLong()-1)}"
        val partial = path.endsWith(".pmtiles")
        if (partial) http.setRequestProperty("Range","bytes=$range")
        if (http.responseCode != (if (partial) 206 else 200)) throw IOException("Road archive HTTP ${http.responseCode}")
        if (partial && http.getHeaderField("Content-Range")?.startsWith("bytes $range/") != true)
            throw IOException("Invalid road range")
        return http.inputStream.bounded(size).also { require(!partial || it.size == size) }
    } finally { http.disconnect() }
}

// Minimal PMTiles v3 reader. Resolve the current release from the public S3
// catalog, then fetch only its root, the relevant leaf and individual tiles.
internal class RoadTiles(private val read: (String,Long,Int)->ByteArray = ::request) {
    private data class Archive(val url: String, val root: ByteArray, val leaf: Long, val data: Long)
    private var archive: Archive? = null
    private val recent = object : LinkedHashMap<Pair<String,Long>,ByteArray>(8,.75f,true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String,Long>,ByteArray>) = size > 6
    }

    private fun open(): Archive {
        val xml = read("/?list-type=2&delimiter=/&prefix=tiles/",0,65536).toString(Charsets.UTF_8)
        val release = Regex("""<Prefix>tiles/(\d{4}-\d\d-\d\d\.\d+)/</Prefix>""")
            .findAll(xml).map { it.groupValues[1] }.maxOrNull() ?: throw IOException("Missing road catalog")
        val url = "/tiles/$release/transportation.pmtiles"
        val header = ByteBuffer.wrap(read(url,0,16384)).order(ByteOrder.LITTLE_ENDIAN)
        require(String(header.array(),0,7,Charsets.US_ASCII) == "PMTiles" && header.get(7).toInt() == 3)
        require(header.get(97).toInt() == 2 && header.get(98).toInt() == 2 && header.get(99).toInt() == 1)
        require(header.get(101).toInt() == 14)
        val start = header.getLong(8).toInt()
        val end = start + header.getLong(16).toInt()
        require(start in 127 until end && end <= header.limit())
        return Archive(url,inflateTile(header.array().copyOfRange(start,end)),header.getLong(40),header.getLong(56))
    }

    fun load(tile: Tile): ByteArray? {
        try {
            val pack = archive ?: open().also { archive = it }
            var dir = pack.root
            repeat(4) {
                val entry = lookup(dir,tile.id) ?: return null
                val offset = Math.addExact(if (entry.leaf) pack.leaf else pack.data,entry.offset)
                val bytes = recent.getOrPut(pack.url to offset) { read(pack.url,offset,entry.size) }
                val expanded = inflateTile(bytes)
                if (!entry.leaf) return expanded
                dir = expanded
            }
            throw IOException("Invalid road directory depth")
        } catch (e: Exception) {
            // Old monthly releases expire. Refresh the catalog on retry.
            archive = null
            recent.clear()
            throw e
        }
    }

    private data class Entry(val offset: Long, val size: Int, val leaf: Boolean)
    private fun lookup(bytes: ByteArray, key: Long): Entry? {
        val input = ByteBuffer.wrap(bytes)
        val n = input.number().toInt()
        require(n in 1..100000)
        var pos = -1
        var id = 0L
        var first = 0L
        repeat(n) {
            id = Math.addExact(id,input.number())
            if (id <= key) { pos = it; first = id }
        }
        if (pos < 0) return null
        var run = 0L
        repeat(n) {
            val count = input.number()
            if (it == pos) run = count
        }
        if (run > 0 && key-first >= run) return null
        val sizes = IntArray(n) { input.number().toInt().also { require(it in 1..4194304) } }
        var offset = 0L
        repeat(pos+1) {
            val value = input.number()
            offset = if (value == 0L && it > 0) offset+sizes[it-1] else value-1
        }
        require(offset >= 0)
        return Entry(offset,sizes[pos],run == 0L)
    }
}

internal fun ByteBuffer.number(): Long {
    var value = 0L
    for (shift in 0..63 step 7) {
        val b = get().toInt()
        value = value or ((b and 127).toLong() shl shift)
        if (b >= 0) return value
    }
    throw IOException("Invalid road data")
}
