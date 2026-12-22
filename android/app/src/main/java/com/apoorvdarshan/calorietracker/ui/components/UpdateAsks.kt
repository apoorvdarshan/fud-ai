package com.apoorvdarshan.calorietracker.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.UpdateAsk

/**
 * What the update pop-ups had already asked when this one opened; null until read. Kept while
 * the pop-up is up (a rotation included), so its own asks never take a page away from it.
 */
@Composable
internal fun rememberAskedBefore(prefs: PreferencesStore): Set<UpdateAsk>? {
    var askedBefore by rememberSaveable { mutableStateOf<Set<UpdateAsk>?>(null) }
    LaunchedEffect(Unit) { if (askedBefore == null) askedBefore = prefs.updateAsksMade() }
    return askedBefore
}

/** Call from the page that shows [asks]: no later update pop-up makes them again. */
@Composable
internal fun MarkAsked(prefs: PreferencesStore, asks: Set<UpdateAsk>) {
    LaunchedEffect(asks) { prefs.markUpdateAsksMade(asks) }
}
