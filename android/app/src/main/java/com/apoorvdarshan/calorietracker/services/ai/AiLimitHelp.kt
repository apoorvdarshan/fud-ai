package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.data.AiModelGroup
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.HostedPrompt
import com.apoorvdarshan.calorietracker.ui.settings.SettingsCategory
import com.apoorvdarshan.calorietracker.ui.settings.SettingsTarget
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What to offer when the person's own AI ran out of its limit: another model of their own, or
 * Fud AI's. Other errors, and people who already use Fud AI's AI, get nothing.
 *
 * @param group where "Add a Backup" goes on the AI Models page.
 * @param hosted null when plans can't be bought here.
 */
data class AiLimitHelp(val group: AiModelGroup, val hosted: Hosted?) {
    enum class Hosted {
        /** The plans screen. */
        PLANS,
        /** They have a plan and only need to switch. */
        ACCESS
    }

    companion object {
        private const val STORE_WAIT_MILLIS = 2_000L

        fun ways(error: Throwable, group: AiModelGroup, isHosted: Boolean, hasPlan: Boolean, canBuyPlans: Boolean): AiLimitHelp? {
            if (isHosted || (error as? AiError)?.kind?.isLimit != true) return null
            return AiLimitHelp(group, if (hasPlan) Hosted.ACCESS else Hosted.PLANS.takeIf { canBuyPlans })
        }

        suspend fun current(container: AppContainer, error: Throwable, photos: Int): AiLimitHelp? {
            val group = container.prefs.aiModelSettings.first().group(photos)
            val isHosted = container.prefs.aiAccessMode.first() == AiAccessMode.HOSTED
            val billing = container.billing
            fun ways() = ways(error, group, isHosted, billing.entitlement.value.isEntitled, billing.hasPurchasablePlans)
            val help = ways()
            if (help == null || help.hosted != null) return help
            // Ask the store once, but don't hold the message back for long.
            withTimeoutOrNull(STORE_WAIT_MILLIS) { billing.loadOfferings() }
            return ways()
        }
    }
}

/** "Add a Backup": opens AI Models where the backups are. */
internal fun AppContainer.openBackups(help: AiLimitHelp) = navigator.showSettings(
    SettingsCategory.AI_PROVIDERS, if (help.group == AiModelGroup.TEXT) SettingsTarget.TEXT else SettingsTarget.TOP
)

/** "Let Fud AI Run the AI": the plans, or AI Access for someone who has one. */
internal fun AppContainer.openHostedAi(hosted: AiLimitHelp.Hosted) = when (hosted) {
    AiLimitHelp.Hosted.PLANS -> hostedUi.show(HostedPrompt.Paywall)
    AiLimitHelp.Hosted.ACCESS -> navigator.showSettings(SettingsCategory.AI_ACCESS)
}
