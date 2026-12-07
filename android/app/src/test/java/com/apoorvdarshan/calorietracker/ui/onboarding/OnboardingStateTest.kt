package com.apoorvdarshan.calorietracker.ui.onboarding

import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingStateTest {

    @Test
    fun providerChoiceBlocksContinue() {
        val state = OnboardingState(
            step = OnboardingStep.PROVIDER,
            aiPhase = OnboardingAiPhase.CHOICE
        )
        assertFalse(state.canAdvance)
    }

    @Test
    fun byokTermsDoNotSkipTheKey() {
        val state = OnboardingState(
            step = OnboardingStep.PROVIDER,
            aiPhase = OnboardingAiPhase.BYOK,
            aiProvider = AIProvider.GEMINI,
            apiKey = "",
            acceptedTerms = true
        )
        assertTrue(state.acceptedTerms)
        assertFalse(state.byokSetupComplete)
        assertFalse(state.canAdvance)
    }

    @Test
    fun byokWithoutKeyBlocksContinueForGemini() {
        val state = OnboardingState(
            step = OnboardingStep.PROVIDER,
            aiPhase = OnboardingAiPhase.BYOK,
            aiProvider = AIProvider.GEMINI,
            apiKey = ""
        )
        assertFalse(state.canAdvance)
        assertFalse(state.byokSetupComplete)
    }

    @Test
    fun byokWithKeyEnablesContinue() {
        val state = OnboardingState(
            step = OnboardingStep.PROVIDER,
            aiPhase = OnboardingAiPhase.BYOK,
            aiProvider = AIProvider.GEMINI,
            apiKey = "  test-key  "
        )
        assertTrue(state.byokSetupComplete)
        assertTrue(state.canAdvance)
    }

    @Test
    fun byokOllamaDoesNotRequireKey() {
        val state = OnboardingState(
            step = OnboardingStep.PROVIDER,
            aiPhase = OnboardingAiPhase.BYOK,
            aiProvider = AIProvider.OLLAMA,
            apiKey = ""
        )
        assertTrue(state.byokSetupComplete)
        assertTrue(state.canAdvance)
    }

    @Test
    fun providerStepReopensByokWhenConfigured() {
        val configured = OnboardingState(
            step = OnboardingStep.PLAN_READY,
            aiPhase = OnboardingAiPhase.BYOK,
            aiProvider = AIProvider.GEMINI,
            apiKey = "saved"
        )
        assertTrue(configured.aiPhaseForProviderStep() == OnboardingAiPhase.BYOK)

        val fresh = OnboardingState(step = OnboardingStep.PROVIDER)
        assertTrue(fresh.aiPhaseForProviderStep() == OnboardingAiPhase.CHOICE)
    }

    @Test
    fun startingFreeNeedsNoPlanToContinue() {
        val startingFree = OnboardingState(step = OnboardingStep.PROVIDER, aiPhase = OnboardingAiPhase.HOSTED, acceptedTerms = true)
        assertTrue(startingFree.canAdvance)
        assertEquals(AiAccessMode.HOSTED, startingFree.accessMode)
        val subscribed = startingFree.copy(hostedEntitled = true)
        assertTrue(subscribed.canAdvance)
        assertEquals(AiAccessMode.HOSTED, subscribed.accessMode)
    }

    @Test
    fun buildingThePlanDoesNotUseUpAFreeScan() {
        // Without a plan the mode stays on BYOK until onboarding ends, where it turns hosted.
        val startingFree = OnboardingState(step = OnboardingStep.PROVIDER, aiPhase = OnboardingAiPhase.HOSTED)
        assertEquals(AiAccessMode.BYOK, startingFree.planBuildingAccessMode)
        assertEquals(AiAccessMode.HOSTED, startingFree.accessMode)
        // A subscriber's plan is built by the plan they pay for.
        assertEquals(AiAccessMode.HOSTED, startingFree.copy(hostedEntitled = true).planBuildingAccessMode)
        // Their own key is used either way by someone who brought one, plan or no plan.
        val byok = OnboardingState(aiPhase = OnboardingAiPhase.BYOK, apiKey = "k")
        assertEquals(AiAccessMode.BYOK, byok.planBuildingAccessMode)
        assertEquals(AiAccessMode.BYOK, byok.copy(hostedEntitled = true).planBuildingAccessMode)
        assertEquals(AiAccessMode.BYOK, byok.accessMode)
    }

    @Test
    fun onlyStartFreeWithoutAPlanStartsOnTheFreeScans() {
        // It decides the speech default: hosted transcription needs a plan.
        val startingFree = OnboardingState(aiPhase = OnboardingAiPhase.HOSTED)
        assertTrue(startingFree.startsOnFreeScans)
        assertFalse(startingFree.copy(hostedEntitled = true).startsOnFreeScans)
        assertFalse(OnboardingState(aiPhase = OnboardingAiPhase.BYOK, apiKey = "k").startsOnFreeScans)
        assertFalse(OnboardingState(aiPhase = OnboardingAiPhase.CHOICE).startsOnFreeScans)
    }

    @Test
    fun thePlansAreOfferedAtTheEndOnlyToSomeoneStartingFreeWithoutAPlan() {
        val startingFree = OnboardingState(step = OnboardingStep.PLAN_READY, aiPhase = OnboardingAiPhase.HOSTED)
        assertTrue(startingFree.offersPlansAtEnd)
        assertEquals(FinalPlansOffer.NOT_SHOWN, startingFree.finalPlans)
        assertFalse(startingFree.copy(hostedEntitled = true).offersPlansAtEnd)
        val byok = OnboardingState(step = OnboardingStep.PLAN_READY, aiPhase = OnboardingAiPhase.BYOK, apiKey = "k")
        assertFalse(byok.offersPlansAtEnd)
        assertFalse(byok.copy(hostedEntitled = true).offersPlansAtEnd)
    }

    @Test
    fun providerStepReopensTheHostedStartWithOrWithoutAPlan() {
        val subscribed = OnboardingState(step = OnboardingStep.PLAN_READY, aiPhase = OnboardingAiPhase.HOSTED, hostedEntitled = true)
        assertEquals(OnboardingAiPhase.HOSTED, subscribed.aiPhaseForProviderStep())
        val startingFree = subscribed.copy(hostedEntitled = false)
        assertEquals(OnboardingAiPhase.HOSTED, startingFree.aiPhaseForProviderStep())
        // A key typed in before choosing Start Free does not pull the step back to it.
        assertEquals(OnboardingAiPhase.HOSTED, startingFree.copy(apiKey = "saved").aiPhaseForProviderStep())
    }
}
