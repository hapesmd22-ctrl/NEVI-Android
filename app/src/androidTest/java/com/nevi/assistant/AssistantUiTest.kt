package com.nevi.assistant

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test

class AssistantUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun chatScreenShowsAssistantAndComposer() {
        composeRule.onNodeWithText("আপনার প্রতিদিনের AI সহকারী").assertIsDisplayed()
        composeRule.onNodeWithText("NEVI-কে কিছু জিজ্ঞেস করুন…").assertIsDisplayed()
    }

    @Test
    fun bottomNavigationOpensExploreAndSettings() {
        composeRule.onNodeWithText("এক্সপ্লোর").performClick()
        composeRule.onNodeWithText("শেখা ও ব্যাখ্যা").assertIsDisplayed()

        composeRule.onNodeWithText("সেটিংস").performClick()
        composeRule.onNodeWithText("বাংলা").assertIsDisplayed()
        composeRule.onNodeWithText("এখনো যুক্ত হয়নি").assertIsDisplayed()
    }

    @Test
    fun quickPromptPrefillsComposerAndCanBeSent() {
        composeRule.onNodeWithText("একটি লেখা তৈরি করো").performClick()
        composeRule.onNodeWithText("➤").performClick()
        composeRule.onNodeWithText("একটি লেখা তৈরি করো").assertIsDisplayed()
    }

    @Test
    fun composerAddsUserMessageAndPreviewReply() {
        composeRule.onNodeWithText("NEVI-কে কিছু জিজ্ঞেস করুন…")
            .performTextInput("পরীক্ষার বার্তা")
        composeRule.onNodeWithText("➤").performClick()

        composeRule.onNodeWithText("পরীক্ষার বার্তা").assertIsDisplayed()
        composeRule.onNodeWithText(
            "আপনার বার্তাটি পেয়েছি। NEVI-এর AI সার্ভিস এখনো যুক্ত করা হয়নি—এটি UI preview mode। পরবর্তী AI integration ধাপে বাস্তব উত্তর চালু হবে।"
        ).assertIsDisplayed()
    }
}
