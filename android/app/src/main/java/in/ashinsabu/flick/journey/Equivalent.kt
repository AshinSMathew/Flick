package `in`.ashinsabu.flick.journey

import java.text.DecimalFormat
import kotlin.math.*

internal enum class Measure(val template: String) {
    Length("the length of"), Height("the height of"), Elevation("the elevation of"),
    Circuit("the circumference of"), Direct("the direct distance from"), Orbit("the average distance from")
}

internal data class Reference(val id: String, val name: String, val metres: Double,
                              val type: Measure, val category: String, val source: String) {
    fun describe(total: Long): String {
        val ratio = total / 1e6 / metres
        val unit = "${type.template} $name"
        if (ratio < .01) return "For scale, $unit is ${DecimalFormat("0.##").format(metres)} m."
        val times = DecimalFormat(if (ratio < .1) "0.00" else "#,##0.#").format(ratio)
        return if (ratio == 1.0) "That’s $unit." else "About $times × $unit."
    }
}

private fun cities(id: String, names: String, a: Point, b: Point) =
    Reference(id, names, a.distance(b)/1e6, Measure.Direct, "Geography", "GeoNames city centres, mean-radius sphere")

private val references = listOf(
    Reference("pool","an Olympic pool",50.0,Measure.Length,"Everyday","World Aquatics FR 3"),
    Reference("track","a standard athletics lap",400.0,Measure.Length,"Everyday","World Athletics TR 14"),
    Reference("marathon","a marathon",42195.0,Measure.Length,"Everyday","World Athletics TR 55"),
    Reference("liberty","the Statue of Liberty, base to torch",305.0833333333333*.3048,Measure.Height,
        "Landmark","US National Park Service, Statue of Liberty Facts"),
    Reference("eiffel","the Eiffel Tower",330.0,Measure.Height,"Landmark","SETE, Eiffel Tower key figures"),
    Reference("burj","the Burj Khalifa",828.0,Measure.Height,"Landmark","Emaar, Burj Khalifa fact sheet"),
    Reference("kilimanjaro","Kilimanjaro",5895.0,Measure.Elevation,"Nature","UNESCO Kilimanjaro National Park"),
    Reference("everest","Everest",8848.86,Measure.Elevation,"Nature","Nepal and China joint announcement, 2020"),
    cities("channel","London to Paris",Point(51.50853,-.12574),Point(48.85341,2.3488)),
    cities("atlantic","London to New York",Point(51.50853,-.12574),Point(40.71427,-74.00597)),
    cities("pacific","Sydney to Tokyo",Point(-33.86785,151.20732),Point(35.6895,139.69171)),
    Reference("earth","Earth at the equator",2*PI*6378137,Measure.Circuit,"Geography","WGS 84 equatorial radius"),
    Reference("moon","Earth to the Moon",384400000.0,Measure.Orbit,"Space","NASA Moon Facts")
)

internal fun equivalents(total: Long): List<Reference> {
    val metres = total / 1e6
    return references.sortedBy {
        val ratio = metres / it.metres
        val neat = if (ratio in .99..12.01 && abs(ratio-round(ratio)) < .015) 1.2 else 0.0
        abs(ln(ratio.coerceAtLeast(1e-10))) * (if (ratio < 1) 2.6 else .45) - neat
    }.filterIndexed { i, item -> i == 0 || metres/item.metres in .15..30.0 }.take(5)
}
