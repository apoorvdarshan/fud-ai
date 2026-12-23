package com.apoorvdarshan.calorietracker.models

import android.content.Context
import android.content.res.Resources
import android.telephony.TelephonyManager

/** Which units someone new starts with. Same rule as iOS's `UnitPreferenceMigration`. */
object UnitRegion {
    private val POUNDS_AND_FEET = setOf("US", "LR", "MM")

    fun usesMetric(country: String): Boolean = country.uppercase() !in POUNDS_AND_FEET

    /** The SIM's country when there is one: many phones outside the US are set to US English. */
    fun country(context: Context): String {
        val sim = (context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager)?.simCountryIso
        return if (sim.isNullOrBlank()) Resources.getSystem().configuration.locales[0]?.country.orEmpty() else sim
    }
}
