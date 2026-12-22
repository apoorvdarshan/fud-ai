package com.apoorvdarshan.calorietracker.models

/**
 * What more than one update pop-up asks of the person (Mascot Café, Wrapped, Home shortcuts,
 * What's new, Plus, Meet the developer). Each is asked once across all of them, by whichever
 * pop-up gets there first; Settings and About don't take part.
 */
enum class UpdateAsk {
    /** The X, Instagram and Discord links. */
    FOLLOW,

    /** The tip jar. */
    SUPPORT
}
