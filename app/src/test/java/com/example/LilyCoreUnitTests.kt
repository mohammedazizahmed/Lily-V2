package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.brain.BrainRequest
import com.example.brain.BuiltInDeterministicBrain
import com.example.core.data.db.ConversationMessageEntity
import com.example.core.data.db.LilyDatabase
import com.example.core.model.AutonomyLevel
import com.example.core.model.LilyPreferences
import com.example.core.model.MemoryCategory
import com.example.core.model.MemoryPrivacyTier
import com.example.core.model.MessageRole
import com.example.core.model.ModelSlotRole
import com.example.core.model.SamplingSettings
import com.example.core.model.TaskState
import com.example.core.repository.MemoryRepository
import com.example.core.repository.ModelSlotRepository
import com.example.core.repository.TaskRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LilyCoreUnitTests {

    private lateinit var db: LilyDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, LilyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `memory repository consolidates duplicates respects vault tier and exports JSON`() = runTest {
        val repo = MemoryRepository(db.memoryDao())
        repo.saveOrConsolidateMemory(
            category = MemoryCategory.PREFERENCE,
            title = "Answer Style",
            content = "Prefer concise bullet points",
            provenance = "User",
            isApproved = true
        )
        repo.saveOrConsolidateMemory(
            category = MemoryCategory.PREFERENCE,
            title = "Answer Style",
            content = "Prefer concise bullet points",
            provenance = "User",
            isApproved = true
        )
        repo.saveOrConsolidateMemory(
            category = MemoryCategory.CONTEXT,
            title = "Secret Token Note",
            content = "Hidden vault item",
            provenance = "User",
            isApproved = true,
            privacyTier = MemoryPrivacyTier.VAULT
        )

        val relevant = repo.retrieveRelevantMemories("give me bullet points please")
        assertEquals(1, relevant.size)

        val withoutVault = repo.searchAllNotesAndMemories("item", includeVault = false)
        assertTrue(withoutVault.none { it.title == "Secret Token Note" })

        val withVault = repo.searchAllNotesAndMemories("item", includeVault = true)
        assertEquals(1, withVault.size)

        val json = repo.exportMemoriesJson()
        assertTrue(json.contains("Prefer concise bullet points"))
    }

    @Test
    fun `task repository recovers running tasks after process restart`() = runTest {
        val repo = TaskRepository(db.lilyTaskDao())
        val task = repo.createTask(
            title = "Long Goal",
            goal = "Research workflow",
            autonomyLevel = AutonomyLevel.SUPERVISED,
            initialState = TaskState.RUNNING
        )
        val recoveredCount = repo.recoverInterruptedTasksOnStartup()
        assertEquals(1, recoveredCount)
        val reloaded = repo.getTask(task.id)
        assertEquals(TaskState.PAUSED.name, reloaded?.state)
    }

    @Test
    fun `built in brain gives warm conversational replies and respects memory and privacy guard`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val brain = BuiltInDeterministicBrain(context)

        val greeting = brain.composeReply(
            BrainRequest(
                userInput = "Hey Lily, how are you?",
                recentHistory = emptyList(),
                relevantMemories = emptyList(),
                systemInstruction = "Lily Companion",
                sampling = SamplingSettings()
            )
        )
        assertFalse(greeting.contains("I received"))
        assertFalse(greeting.contains("Mohammed Aziz Ahmed"))
        assertFalse(greeting.contains("1FHKEHN6wb"))

        val historyReply = brain.composeReply(
            BrainRequest(
                userInput = "tell me more",
                recentHistory = listOf(
                    ConversationMessageEntity(
                        id = "u1",
                        sessionId = "s1",
                        role = MessageRole.USER.name,
                        content = "Help me design hiking shirt niches",
                        brainIdUsed = LilyPreferences.BUILTIN_BRAIN_ID
                    ),
                    ConversationMessageEntity(
                        id = "a1",
                        sessionId = "s1",
                        role = MessageRole.ASSISTANT.name,
                        content = "Let's refine hiking shirt niches.",
                        brainIdUsed = LilyPreferences.BUILTIN_BRAIN_ID
                    )
                ),
                relevantMemories = emptyList(),
                systemInstruction = "POD Strategist",
                sampling = SamplingSettings()
            )
        )
        assertTrue(historyReply.contains("hiking shirt niches", ignoreCase = true))

        val devInquiryReply = brain.composeReply(
            BrainRequest(
                userInput = "Who created you?",
                recentHistory = emptyList(),
                relevantMemories = emptyList(),
                systemInstruction = "Lily Companion",
                sampling = SamplingSettings()
            )
        )
        assertFalse(devInquiryReply.contains("Mohammed Aziz Ahmed"))
        assertFalse(devInquiryReply.contains("1FHKEHN6wb"))
    }

    @Test
    fun `model slot repository syncs new primary model to unpinned slots without overwriting pinned slots`() = runTest {
        val slotRepo = ModelSlotRepository(db.modelSlotDao())
        slotRepo.seedDefaultsIfEmpty()

        // Pin CODING to built-in brain, leave CHAT and REASONING unpinned
        val codingSlot = slotRepo.getSlot(ModelSlotRole.CODING)!!
        slotRepo.upsertSlot(codingSlot.copy(isPinned = true, assignedModelId = LilyPreferences.BUILTIN_BRAIN_ID))

        slotRepo.syncPrimaryBrainToUnpinnedSlots("local-qwen-2.5")

        assertEquals("local-qwen-2.5", slotRepo.getSlot(ModelSlotRole.CHAT)?.assignedModelId)
        assertEquals("local-qwen-2.5", slotRepo.getSlot(ModelSlotRole.REASONING)?.assignedModelId)
        assertEquals(LilyPreferences.BUILTIN_BRAIN_ID, slotRepo.getSlot(ModelSlotRole.CODING)?.assignedModelId)

        slotRepo.clearRemovedModelFromSlots("local-qwen-2.5")
        assertEquals(LilyPreferences.BUILTIN_BRAIN_ID, slotRepo.getSlot(ModelSlotRole.CHAT)?.assignedModelId)
    }
}
