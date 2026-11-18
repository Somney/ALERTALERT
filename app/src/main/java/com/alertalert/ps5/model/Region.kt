package com.alertalert.ps5.model

/**
 * Everything that differs between Canada and the US: stores, base prices, Amazon site, units.
 * The region is picked automatically from the postal code / ZIP the user enters.
 */
enum class Region(
    val label: String,
    val country: String,
    val usesMiles: Boolean,
    val msrpDigital: Double,
    val msrpDisc: Double,
    val msrpPro: Double,
    val walmartBase: String,
    val amazonDomain: String,
    val amazonMerchant: String,
    /** Amazon product IDs to watch by default, with the model each one is. */
    val amazonAsins: Map<String, Ps5Model>,
    val nowInStockUrl: String,
) {
    CA(
        label = "Canada", country = "CA", usesMiles = false,
        // Best Buy / Sony list prices, Nov 2026.
        msrpDigital = 749.99, msrpDisc = 819.99, msrpPro = 1099.99,
        walmartBase = "https://www.walmart.ca",
        amazonDomain = "www.amazon.ca", amazonMerchant = "A3DWYIK6Y9EEQB",
        amazonAsins = mapOf(
            "B0CL7NKBBL" to Ps5Model.DIGITAL,
            "B0CL7RQRY9" to Ps5Model.DISC,
            "B0DGYL8TDZ" to Ps5Model.PRO,
        ),
        nowInStockUrl = "https://www.nowinstock.net/ca/videogaming/consoles/sonyps5/",
    ),
    US(
        label = "United States", country = "US", usesMiles = true,
        // Sony / Walmart / Amazon list prices, Nov 2026.
        msrpDigital = 599.99, msrpDisc = 649.99, msrpPro = 899.99,
        walmartBase = "https://www.walmart.com",
        amazonDomain = "www.amazon.com", amazonMerchant = "ATVPDKIKX0DER",
        amazonAsins = mapOf(
            "B0FRGMYJMG" to Ps5Model.DIGITAL,
            "B0CL61F39H" to Ps5Model.DISC,
            "B0DGY63Z2H" to Ps5Model.PRO,
            "B0FTMY4YZ2" to Ps5Model.PRO,
        ),
        nowInStockUrl = "https://www.nowinstock.net/videogaming/consoles/sonyps5/",
    );

    val walmartSearchUrl: String get() = if (this == CA) "$walmartBase/en/search?q=playstation+5+console"
        else "$walmartBase/search?q=playstation+5+console"

    companion object {
        private val CA_POSTAL = Regex("^[A-Za-z]\\d[A-Za-z][ -]?\\d[A-Za-z]\\d$")
        private val CA_FSA = Regex("^[A-Za-z]\\d[A-Za-z]$")
        private val US_ZIP = Regex("^\\d{5}(-\\d{4})?$")

        /** "L8P 4R5" -> CA, "10001" -> US, anything else -> null. */
        fun detect(code: String): Region? {
            val c = code.trim()
            return when {
                CA_POSTAL.matches(c) || CA_FSA.matches(c) -> CA
                US_ZIP.matches(c) -> US
                else -> null
            }
        }

        /** Normalized form: "L8P4R5" for Canada, "10001" for the US. */
        fun normalize(code: String): String {
            val c = code.trim().uppercase().replace(" ", "").replace("-", "")
            return if (c.length >= 5 && c.take(5).all { it.isDigit() }) c.take(5) else c
        }
    }
}
