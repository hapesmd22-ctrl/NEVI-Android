package com.nevi.assistant

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import org.junit.Rule
import org.junit.Test

class AssistantUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun chatScreenShowsAssistantAndComposer() {
        composeRule.onNodeWithText("NEVI", substring = true).assertExists()
        composeRule.onNodeWithText("আপনার প্রতিদিনের AI সহকারী").assertExists()
        composeRule.onNodeWithText("NEVI-কে কিছু জিজ্ঞেস করুন…").assertExists()
    }

    @Test
    fun bottomNavigationOpensExploreAndSettings() {
        composeRule.onNodeWithText("এক্সপ্লোর").performClick()
        composeRule.onNodeWithText("শেখা ও ব্যাখ্যা").assertExists()

        composeRule.onNodeWithText("সেটিংস").performClick()
        composeRule.onNodeWithText("বাংলা • English").assertExists()
        composeRule.onNodeWithText("এখনো যুক্ত হয়নি").assertExists()
    }

    @Test
    fun composerAddsUserMessageAndPreviewReply() {
        composeRule.onNodeWithText("NEVI-কে কিছু জিজ্ঞেস করুন…")
            .performTextInput("পরীক্ষার বার্তা")
        composeRule.onNodeWithText("➤").performClick()

        composeRule.onNodeWithText("পরীক্ষার বার্তা").assertExists()
        composeRule.onNodeWithText(
            "আপনার বার্তাটি পেয়েছি। NEVI-এর AI সার্ভিস এখনো যুক্ত করা হয়নি—এটি UI preview mode। পরবর্তী AI integration ধাপে বাস্তব উত্তর চালু হবে।"
        ).assertExists()
    }
}
