package com.apoorvdarshan.calorietracker.services.hosted

import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.AiErrorKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the AI services need to route a request through Hosted AI. The client-side
 * gate only short-circuits a known non-subscriber, when the free actions are used up
 * or the request is the app's own work; the Worker is the authority and meters every
 * call that reaches it.
 */
class HostedAiAccess(
    val client: HostedAiClient,
    private val entitlement: () -> HostedEntitlement,
    private val freeActionsRemaining: () -> Int
) {
    /** RevenueCat reports a Plus/Pro plan. False while it has not answered yet. */
    val hasPlan: Boolean get() = entitlement().isEntitled

    /**
     * Throws when the request may not go to the Worker. With a Plus/Pro plan it always may.
     * Without one, what the user starts themselves is stopped here once RevenueCat has
     * answered and none of the free actions are left. While any are, the Worker has the
     * last word: it spends them on one-shot analysis only, and answers Coach,
     * transcription and live voice with "subscription required".
     *
     * @param automatic work the user did not start themselves (the weekly Adaptive Goals
     *   run, a follow-up request). It never spends a free action, so unless RevenueCat
     *   has confirmed a plan it is stopped here, before any network call.
     */
    fun requireEntitlement(automatic: Boolean = false) {
        val current = entitlement()
        if (current.isEntitled) return
        if (automatic || (current.loaded && freeActionsRemaining() <= 0)) {
            throw AiError.Hosted(AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED, "subscription_required")
        }
    }
}

sealed interface HostedPrompt {
    data object Paywall : HostedPrompt
    /** The paywall opened on the yearly plans, for someone whose monthly plan is running out. */
    data object YearlyPlans : HostedPrompt
    data object Credits : HostedPrompt
    data object OutOfQuota : HostedPrompt
}

/**
 * App-wide request for the paywall / credits / out-of-quota UI. One value at a
 * time, rendered by a single host, so two modals are never stacked.
 */
class HostedUiRouter {
    private val _prompt = MutableStateFlow<HostedPrompt?>(null)
    val prompt: StateFlow<HostedPrompt?> = _prompt.asStateFlow()

    fun show(prompt: HostedPrompt) {
        _prompt.value = prompt
    }

    fun dismiss() {
        _prompt.value = null
    }

    /**
     * Routes a Hosted AI paywall error to its UI. Returns true when handled, so the
     * caller can skip its own error dialog.
     */
    fun handle(error: Throwable?): Boolean {
        val kind = (error as? AiError)?.kind ?: return false
        when (kind) {
            AiErrorKind.HOSTED_QUOTA_EXCEEDED -> show(HostedPrompt.OutOfQuota)
            AiErrorKind.HOSTED_SUBSCRIPTION_REQUIRED -> show(HostedPrompt.Paywall)
            else -> return false
        }
        return true
    }
}
