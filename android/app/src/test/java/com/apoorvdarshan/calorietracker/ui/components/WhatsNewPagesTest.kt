package com.apoorvdarshan.calorietracker.ui.components

import com.apoorvdarshan.calorietracker.models.UpdateAsk
import com.apoorvdarshan.calorietracker.ui.components.WhatsNewPages.PlusLaunch
import org.junit.Assert.assertEquals
import org.junit.Test

class WhatsNewPagesTest {
    private val everyone = listOf(WhatsNewPage.LIVE_VOICE, WhatsNewPage.SUPPORT, WhatsNewPage.DEVELOPER)
    private val follow = setOf(UpdateAsk.FOLLOW)
    private val support = setOf(UpdateAsk.SUPPORT)
    private val withAccess = listOf(WhatsNewPage.LIVE_VOICE, WhatsNewPage.ACCESS, WhatsNewPage.SUPPORT, WhatsNewPage.DEVELOPER)

    @Test
    fun `an unchecked subscription leaves out the access page`() {
        assertEquals(everyone, WhatsNewPages.pages(null))
    }

    @Test
    fun `subscribers skip the access page`() {
        assertEquals(everyone, WhatsNewPages.pages(WhatsNewAccess(canBuyPlans = false, needsLiveVoiceSetup = false)))
    }

    @Test
    fun `the Plus edition offers Plus only to someone who can buy it`() {
        val canBuy = WhatsNewAccess(canBuyPlans = true, needsLiveVoiceSetup = false)
        val subscribed = WhatsNewAccess(canBuyPlans = false, needsLiveVoiceSetup = false)
        val followUp = listOf(WhatsNewPage.SUPPORT, WhatsNewPage.DEVELOPER)
        assertEquals(listOf(WhatsNewPage.PLUS_OFFER) + followUp, WhatsNewPages.pages(canBuy, WhatsNewEdition.PLUS))
        assertEquals(followUp, WhatsNewPages.pages(subscribed, WhatsNewEdition.PLUS))
        // Plans that could not be loaded are not offered either.
        assertEquals(followUp, WhatsNewPages.pages(null, WhatsNewEdition.PLUS))
        // Setting up Live Voice belongs to the other edition.
        val needsSetup = WhatsNewAccess(canBuyPlans = false, needsLiveVoiceSetup = true)
        assertEquals(followUp, WhatsNewPages.pages(needsSetup, WhatsNewEdition.PLUS))
    }

    @Test
    fun `the Live Voice edition never shows the Plus page`() {
        val canBuy = WhatsNewAccess(canBuyPlans = true, needsLiveVoiceSetup = true)
        assertEquals(withAccess, WhatsNewPages.pages(canBuy, WhatsNewEdition.LIVE_VOICE))
        assertEquals(WhatsNewPages.pages(canBuy), WhatsNewPages.pages(canBuy, WhatsNewEdition.LIVE_VOICE))
    }

    @Test
    fun `each edition leaves out what other pop-ups already asked`() {
        val canBuy = WhatsNewAccess(canBuyPlans = true, needsLiveVoiceSetup = false)
        val left = mapOf(
            emptySet<UpdateAsk>() to listOf(WhatsNewPage.SUPPORT, WhatsNewPage.DEVELOPER),
            follow to listOf(WhatsNewPage.SUPPORT),
            support to listOf(WhatsNewPage.DEVELOPER),
            follow + support to emptyList()
        )
        for ((asked, pages) in left) {
            assertEquals(
                listOf(WhatsNewPage.LIVE_VOICE, WhatsNewPage.ACCESS) + pages,
                WhatsNewPages.pages(canBuy, WhatsNewEdition.LIVE_VOICE, asked)
            )
            assertEquals(listOf(WhatsNewPage.PLUS_OFFER) + pages, WhatsNewPages.pages(canBuy, WhatsNewEdition.PLUS, asked))
        }
    }

    @Test
    fun `the Plus introduction never opens without a page`() {
        val canBuy = WhatsNewAccess(canBuyPlans = true, needsLiveVoiceSetup = false)
        val subscribed = WhatsNewAccess(canBuyPlans = false, needsLiveVoiceSetup = false)
        for (asked in listOf(emptySet(), follow, support)) {
            for (access in listOf(canBuy, subscribed, null)) assertEquals(PlusLaunch.SHOW, WhatsNewPages.plusLaunch(access, asked))
        }
        assertEquals(PlusLaunch.SHOW, WhatsNewPages.plusLaunch(canBuy, follow + support))
        assertEquals(PlusLaunch.DONE, WhatsNewPages.plusLaunch(subscribed, follow + support))
        // Offline: Plus may still be offered on a later launch.
        assertEquals(PlusLaunch.LATER, WhatsNewPages.plusLaunch(null, follow + support))
    }

    @Test
    fun `getting Live Voice follows the video`() {
        assertEquals(withAccess, WhatsNewPages.pages(WhatsNewAccess(canBuyPlans = true, needsLiveVoiceSetup = false)))
        assertEquals(withAccess, WhatsNewPages.pages(WhatsNewAccess(canBuyPlans = false, needsLiveVoiceSetup = true)))
        assertEquals(withAccess, WhatsNewPages.pages(WhatsNewAccess(canBuyPlans = true, needsLiveVoiceSetup = true)))
    }
}
