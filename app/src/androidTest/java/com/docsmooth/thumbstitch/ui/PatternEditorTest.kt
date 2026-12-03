package com.docsmooth.thumbstitch.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.docsmooth.thumbstitch.persistence.BuiltInPatterns
import com.docsmooth.thumbstitch.persistence.LocalProgressRepository
import com.docsmooth.thumbstitch.domain.CellPosition
import com.docsmooth.thumbstitch.domain.Pattern
import com.docsmooth.thumbstitch.domain.PatternProgress
import com.docsmooth.thumbstitch.domain.StitchConnection
import com.docsmooth.thumbstitch.persistence.SavedProgress
import com.docsmooth.thumbstitch.persistence.ProgressRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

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

    @Test
    fun editorRestoresAndSavesAcrossRecreation() {
        val generation = mutableIntStateOf(0)
        lateinit var directory: File
        rule.setContent {
            val context = LocalContext.current
            directory = remember { File(context.cacheDir, "progress-test-${System.nanoTime()}").apply { mkdirs() } }
            val pattern = remember { BuiltInPatterns(context.assets).loadHeart() }
            val repository = remember { LocalProgressRepository(directory) }
            remember {
                repository.save(
                    SavedProgress(
                        PatternProgress(pattern).withStitch(CellPosition(0, 0), StitchConnection.SLASH, "1"),
                        "1",
                    ),
                )
            }
            key(generation.intValue) { PatternEditor(pattern, repository = repository) }
        }

        try {
            rule.onNodeWithText("Thread: red").performClick()
            rule.onNodeWithText("Fabric (not stitchable)").performClick()
            rule.runOnIdle { generation.intValue++ }
            rule.onNodeWithText("Thread: Fabric (not stitchable)").assertExists()
            rule.runOnIdle {
                val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
                val pattern = BuiltInPatterns(context.assets).loadHeart()
                val restored = LocalProgressRepository(directory).load(pattern)!!
                assertEquals(null, restored.selectedColorId)
                assertEquals(setOf(StitchConnection.SLASH), restored.progress.cells[CellPosition(0, 0)]?.connections)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun interruptedWriteDoesNotReplaceSavedProgressOrCreateAPartialFirstSave() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "progress-test-${System.nanoTime()}").apply { mkdirs() }
        try {
            val pattern = BuiltInPatterns(context.assets).loadHeart()
            val repository = LocalProgressRepository(directory)
            val state = SavedProgress(PatternProgress(pattern), "1")
            repository.save(state)
            val base = directory.listFiles()!!.single()
            val pending = File(base.path + ".new")
            pending.writeText("{")
            assertEquals("1", repository.load(pattern)?.selectedColorId)
            base.delete()
            pending.writeText("{")
            assertNull(repository.load(pattern))
            repository.save(state)
            assertEquals("1", repository.load(pattern)?.selectedColorId)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun failedSaveIsRetriedWithoutAnotherEdit() {
        val attempts = AtomicInteger()
        var saved: SavedProgress? = null
        val repository = object : ProgressRepository {
            override fun load(pattern: Pattern): SavedProgress? = null
            override fun save(state: SavedProgress) {
                if (attempts.incrementAndGet() == 1) throw java.io.IOException("Temporary failure")
                saved = state
            }
        }
        rule.setContent {
            val assets = LocalContext.current.assets
            val pattern = remember(assets) { BuiltInPatterns(assets).loadHeart() }
            PatternEditor(pattern, repository = repository)
        }
        rule.onNodeWithText("Thread: red").performClick()
        rule.onNodeWithText("Fabric (not stitchable)").performClick()
        rule.waitUntil(timeoutMillis = 10_000) { attempts.get() >= 2 }
        rule.runOnIdle {
            assertEquals(2, attempts.get())
            assertNull(saved?.selectedColorId)
        }
    }
}
