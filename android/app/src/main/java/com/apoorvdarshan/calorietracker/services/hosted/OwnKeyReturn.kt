package com.apoorvdarshan.calorietracker.services.hosted

/**
 * Whether AI goes back to the user's own key: the Worker has just said the free actions of
 * someone without a plan are used up, and their own provider is set up. Their next scan then
 * simply runs on their key, with no error and no paywall. Without one, hosted stays selected
 * and the plans are offered. A refusal that reports scans still left (Coach and transcription
 * need a plan) changes nothing.
 */
fun shouldReturnToOwnKey(
    snapshot: HostedQuotaSnapshot,
    mode: AiAccessMode,
    hasPlan: Boolean,
    ownProviderUsable: Boolean
): Boolean =
    snapshot.isFreeScans && snapshot.dailyRemaining == 0 &&
        mode == AiAccessMode.HOSTED && !hasPlan && ownProviderUsable

/** Applies [shouldReturnToOwnKey] to every quota snapshot the Worker sends (iOS `AIGate.noteQuota`). */
class OwnKeyReturn(
    private val mode: suspend () -> AiAccessMode,
    private val hasPlan: () -> Boolean,
    private val ownProviderUsable: suspend () -> Boolean,
    private val useOwnKey: suspend () -> Unit
) {
    suspend fun note(snapshot: HostedQuotaSnapshot) {
        // The saved key is read last, and only when everything else already says to go back.
        if (!shouldReturnToOwnKey(snapshot, mode(), hasPlan(), ownProviderUsable = true)) return
        if (ownProviderUsable()) useOwnKey()
    }
}
