package com.docsmooth.thumbstitch.ui

import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import org.junit.Rule
import org.junit.Test

class PatternEditorTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun heartOffersFabricAndRedAndRemembersSelection() {
        rule.setContent {
            val assets = LocalContext.current.assets
            val pattern = remember(assets) { BuiltInPatterns(assets).loadHeart() }
            PatternEditor(pattern)
        }

        rule.onNodeWithText("Thread: red").performClick()
        rule.onNodeWithText("red").assertIsSelected()
        rule.onNodeWithText("Fabric (not stitchable)").performClick()
        rule.onNodeWithText("Thread: Fabric (not stitchable)").performClick()
        rule.onNodeWithText("Fabric (not stitchable)").assertIsSelected()
    }

    @Test
    fun cowShowsItsColorsWithoutUnusedFabric() {
        rule.setContent {
            val assets = LocalContext.current.assets
            val pattern = remember(assets) { BuiltInPatterns(assets).loadSmallCow() }
            PatternEditor(pattern)
        }

        rule.onNodeWithText("Thread: grass green").performClick()
        rule.onNodeWithText("Fabric (not stitchable)").assertDoesNotExist()
        rule.onNodeWithText("cow light").performClick()
        rule.onNodeWithText("Thread: cow light").performClick()
        rule.onNodeWithText("cow light").assertIsSelected()
    }
}
