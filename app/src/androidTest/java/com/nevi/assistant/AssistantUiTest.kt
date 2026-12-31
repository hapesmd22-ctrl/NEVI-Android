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
        composeRule.onNodeWithText("চ্যাট").performClick()
        composeRule.onNodeWithText("আপনার প্রতিদিনের AI সহকারী").assertIsDisplayed()
        composeRule.onNodeWithText("NEVI-কে কিছু জিজ্ঞেস করুন…").assertIsDisplayed()
        composeRule.onNodeWithText("🎙").assertIsDisplayed()
    }

    @Test
    fun bottomNavigationOpensAllFourSections() {
        composeRule.onNodeWithText("হোম").assertIsDisplayed()
        composeRule.onNodeWithText("চ্যাট").performClick()
        composeRule.onNodeWithText("NEVI-কে কিছু জিজ্ঞেস করুন…").assertIsDisplayed()
        composeRule.onNodeWithText("লাইভ").performClick()
        composeRule.onNodeWithText("লাইভ ভয়েস কথোপকথন").assertIsDisplayed()
        composeRule.onNodeWithText("সেটিংস").performClick()
        composeRule.onNodeWithText("API Key").performClick()
        composeRule.onNodeWithText("Gemini API Key").assertIsDisplayed()
        composeRule.onNodeWithText("Groq API Key").assertIsDisplayed()
    }

    @Test
    fun floatingBubbleSettingsExplainsOverlayPermissionAndControls() {
        composeRule.onNodeWithText("সেটিংস").performClick()
        composeRule.onNodeWithText("Floating Bubble").performClick()
        composeRule.onNodeWithText("NEVI Floating Bubble").assertIsDisplayed()
        composeRule.onNodeWithText("Floating Bubble বন্ধ করুন").assertIsDisplayed()
    }

    @Test
    fun quickPromptPrefillsComposerAndCanBeSent() {
        composeRule.onNodeWithText("চ্যাট").performClick()
        composeRule.onNodeWithText("একটি লেখা তৈরি করো").performClick()
        composeRule.onNodeWithText("➤").performClick()
        composeRule.onNodeWithText("একটি লেখা তৈরি করো").assertIsDisplayed()
    }

    @Test
    fun composerAddsUserMessageWithoutApiKey() {
        composeRule.onNodeWithText("চ্যাট").performClick()
        composeRule.onNodeWithText("NEVI-কে কিছু জিজ্ঞেস করুন…")
            .performTextInput("পরীক্ষার বার্তা")
        composeRule.onNodeWithText("➤").performClick()

        composeRule.onNodeWithText("পরীক্ষার বার্তা").assertIsDisplayed()
        composeRule.onNodeWithText("Gemini API Key যোগ করতে সেটিংসে যান।").assertIsDisplayed()
    }
}
