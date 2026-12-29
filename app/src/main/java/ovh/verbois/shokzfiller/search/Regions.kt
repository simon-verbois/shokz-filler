package ovh.verbois.shokzfiller.search

import java.util.Locale

/** Countries for which YouTube Music publishes charts (desktop `regions.py`). */
object Regions {
    const val GLOBAL = "ZZ"
    private val codes =
        ("AR AU AT BE BO BR CA CL CO CR CZ DK DO EC EG SV EE FI FR DE GT HN HK HU IS IN ID IE IL IT JP KE " +
            "LU MY MX NL NZ NI NG NO PA PY PE PH PL PT RO RU SA RS SG ZA KR ES SE CH TW TZ TH TR UG UA AE " +
            "GB US UY VN ZW").split(' ')

    fun default(country: String): String = if (country in codes) country else GLOBAL

    fun name(code: String, locale: Locale = Locale.ENGLISH): String =
        if (code == GLOBAL) "Global" else Locale.Builder().setRegion(code).build()
            .getDisplayCountry(locale)

    fun code(englishName: String): String =
        if (englishName == "Global") GLOBAL else codes.firstOrNull { name(it).equals(englishName, ignoreCase = true) }.orEmpty()

    val all: List<String> get() = listOf(GLOBAL) + codes.sortedBy { name(it) }
}
