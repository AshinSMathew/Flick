package `in`.ashinsabu.flick

import java.util.Locale

internal data class Country(val code: String, val name: String) {
    val flag = code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}

// Pin the ISO alpha-2 list from JDK 17 Locale.getISOCountries to match PostgreSQL
// even on Android releases whose ICU data contains additional unofficial codes.
internal val countries by lazy {
    "AD AE AF AG AI AL AM AO AQ AR AS AT AU AW AX AZ BA BB BD BE BF BG BH BI BJ BL BM BN BO BQ BR BS BT BV BW BY BZ CA CC CD CF CG CH CI CK CL CM CN CO CR CU CV CW CX CY CZ DE DJ DK DM DO DZ EC EE EG EH ER ES ET FI FJ FK FM FO FR GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GS GT GU GW GY HK HM HN HR HT HU ID IE IL IM IN IO IQ IR IS IT JE JM JO JP KE KG KH KI KM KN KP KR KW KY KZ LA LB LC LI LK LR LS LT LU LV LY MA MC MD ME MF MG MH MK ML MM MN MO MP MQ MR MS MT MU MV MW MX MY MZ NA NC NE NF NG NI NL NO NP NR NU NZ OM PA PE PF PG PH PK PL PM PN PR PS PT PW PY QA RE RO RS RU RW SA SB SC SD SE SG SH SI SJ SK SL SM SN SO SR SS ST SV SX SY SZ TC TD TF TG TH TJ TK TL TM TN TO TR TT TV TW TZ UA UG UM US UY UZ VA VC VE VG VI VN VU WF WS YE YT ZA ZM ZW".split(" ")
        .map { Country(it, Locale.Builder().setRegion(it).build().getDisplayCountry(Locale.ENGLISH)) }
        .sortedBy { it.name }
}
internal fun country(code: String) = countries.firstOrNull { it.code == code }

internal fun countriesMatching(query: String): List<Country> {
    val term = query.trim()
    return countries.filter { it.name.contains(term, true) || it.code.equals(term, true) }
        .sortedByDescending { it.code.equals(term, true) }
}

internal fun countryCodeForName(name: String): String =
    countries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }?.code.orEmpty()
