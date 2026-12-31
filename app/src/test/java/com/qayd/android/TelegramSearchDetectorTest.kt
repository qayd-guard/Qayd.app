package com.qayd.android

import com.qayd.android.core.model.KeywordMatcher
import com.qayd.android.core.model.TelegramSearchDetector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramSearchDetectorTest {

    private fun signals(
        rawScreen: String = "",
        hasTopEdit: Boolean = false,
        editFocused: Boolean = false,
        editText: String = "",
        editHint: String = "",
        singleChatComposer: Boolean = false,
        tabCount: Int = 0,
        globalOnlyTab: Boolean = false,
        recentAndClear: Boolean = false,
        settingsHeader: Boolean = false,
        localHint: Boolean = false,
        clickedGlobal: Boolean = false,
        typing: Boolean = false
    ) = TelegramSearchDetector.ScreenSignals(
        screenNorm = KeywordMatcher.normalizeText(rawScreen),
        hasTopSearchEditText = hasTopEdit,
        topSearchEditTextFocused = editFocused,
        topSearchEditTextText = editText,
        topSearchEditTextHintNorm = KeywordMatcher.normalizeText(editHint),
        hasSingleChatComposer = singleChatComposer,
        hasGlobalSearchTabLabelsCount = tabCount,
        hasGlobalOnlyTabLabel = globalOnlyTab,
        hasRecentSectionAndClear = recentAndClear,
        hasSettingsHeader = settingsHeader,
        isLocalChatSearchHint = localHint,
        clickedSearchIconOrGlobalTab = clickedGlobal,
        eventIsTypingInSearchEdit = typing
    )

    @Test
    fun blocksGlobalSearchResultsEvenWhenKeyboardClosedAndEditTextUnfocused() {
        // Arabic Telegram header with hamza ("الإتصال") must normalize cleanly and STILL block!
        assertTrue(
            TelegramSearchDetector.isGlobalSearchActive(
                signals(
                    rawScreen = "الدردشات وجهات الإتصال البحث العام إظهار المزيد",
                    hasTopEdit = true,
                    editFocused = false,
                    editText = "اخبار"
                )
            )
        )
        // Even if EditText scrolled off or unfocused with zero EditText node found!
        assertTrue(
            TelegramSearchDetector.isGlobalSearchActive(
                signals(
                    rawScreen = "Global search Show more Public posts",
                    hasTopEdit = false,
                    editFocused = false
                )
            )
        )
    }

    @Test
    fun blocksOpenGlobalSearchWithTabsOrRecentBeforeUserEvenTypes() {
        assertTrue(
            TelegramSearchDetector.isGlobalSearchActive(
                signals(
                    rawScreen = "الدردشات القنوات التطبيقات المنشورات",
                    hasTopEdit = true,
                    editFocused = false,
                    tabCount = 4,
                    globalOnlyTab = true
                )
            )
        )
        assertTrue(
            TelegramSearchDetector.isGlobalSearchActive(
                signals(
                    rawScreen = "الأخيرة مسح الكل",
                    hasTopEdit = true,
                    editFocused = true,
                    editHint = "بحث",
                    recentAndClear = true
                )
            )
        )
    }

    @Test
    fun blocksNonEmptyTopSearchInputOnMainDialogsListEvenWithoutHeaders() {
        assertTrue(
            TelegramSearchDetector.isGlobalSearchActive(
                signals(
                    hasTopEdit = true,
                    editFocused = false,
                    editText = "testchannel",
                    editHint = "Search"
                )
            )
        )
        assertTrue(
            TelegramSearchDetector.isGlobalSearchActive(
                signals(
                    clickedGlobal = true,
                    singleChatComposer = false
                )
            )
        )
    }

    @Test
    fun allowsNormalChatsListInChatMessageSearchAndSettingsSearch() {
        // Normal Telegram chats list (no EditText, no global headers/tabs)
        assertFalse(
            TelegramSearchDetector.isGlobalSearchActive(
                signals(rawScreen = "Telegram Chats Ahmed Ali")
            )
        )
        // In-chat message search inside a single conversation
        assertFalse(
            TelegramSearchDetector.isGlobalSearchActive(
                signals(
                    rawScreen = "Search messages",
                    hasTopEdit = true,
                    editFocused = true,
                    editHint = "Search messages",
                    singleChatComposer = true,
                    localHint = true
                )
            )
        )
        // Telegram Settings search (so user can find In-App Browser setting!)
        assertFalse(
            TelegramSearchDetector.isGlobalSearchActive(
                signals(
                    rawScreen = "الإعدادات",
                    hasTopEdit = true,
                    editFocused = true,
                    editHint = "بحث",
                    settingsHeader = true
                )
            )
        )
    }

    @Test
    fun recognizesTelegramClearAndBackButtonDescriptionsInArabicAndEnglish() {
        assertTrue(TelegramSearchDetector.CLEAR_BUTTON_CD_REGEX.containsMatchIn("Clear text"))
        assertTrue(TelegramSearchDetector.CLEAR_BUTTON_CD_REGEX.containsMatchIn("مسح البحث"))
        assertTrue(TelegramSearchDetector.CLEAR_BUTTON_CD_REGEX.containsMatchIn("مسح"))
        assertTrue(TelegramSearchDetector.BACK_BUTTON_CD_REGEX.containsMatchIn("Go back"))
        assertTrue(TelegramSearchDetector.BACK_BUTTON_CD_REGEX.containsMatchIn("رجوع"))
        assertTrue(TelegramSearchDetector.BACK_BUTTON_CD_REGEX.containsMatchIn("العودة"))
    }
}
