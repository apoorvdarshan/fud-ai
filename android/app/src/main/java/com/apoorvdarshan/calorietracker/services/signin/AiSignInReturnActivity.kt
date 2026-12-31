package com.apoorvdarshan.calorietracker.services.signin

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.MainActivity

/**
 * Receives `fudai://ai-sign-in/<provider>` (COROS too) from our return page. The browser tab sits on top of
 * [MainActivity] in the same task, so opening that directly would start a second copy of the app.
 * This has no screen: it passes the answer on, then clears the tab away.
 */
class AiSignInReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Not on a restart: the answer works once.
        if (savedInstanceState == null) {
            val container = (application as FudAIApp).container
            val link = intent?.dataString
            if (!container.coros.answer(link)) container.aiSignIn.answer(link)
        }
        startActivity(
            Intent(this, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .putExtra(EXTRA_RETURNED, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }

    companion object {
        /** Tells [MainActivity] that this launch is part of a task, so no pop-ups open over it. */
        const val EXTRA_RETURNED = "ai_sign_in_returned"
    }
}
