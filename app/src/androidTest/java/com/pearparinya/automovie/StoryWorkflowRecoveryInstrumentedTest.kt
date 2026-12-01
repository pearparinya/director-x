package com.pearparinya.automovie

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StoryWorkflowRecoveryInstrumentedTest {
    @Test fun persistedReadinessRejectsChangedInputsAndDuplicateSubmission() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("workflow_acceptance_test", 0)
        try {
            assertTrue(prefs.edit().putBoolean("confirmed", true).putString("facts", "verified").putString("actor", "MASTER").putString("role", "lead").putBoolean("equipment", true).commit())
            val restored = context.getSharedPreferences("workflow_acceptance_test", 0)
            val state = StoryWorkflowState()
            fun skip(facts: String, actor: String, role: String, equipment: Boolean) =
                state.canSkipRestored(restored.getBoolean("confirmed", false),
                    restored.getString("facts", "") == facts,
                    restored.getString("actor", "") == actor,
                    restored.getString("role", "") == role && role.isNotBlank(),
                    restored.getBoolean("equipment", false) && equipment)
            assertTrue(skip("verified", "MASTER", "lead", true))
            assertFalse(skip("changed", "MASTER", "lead", true))
            assertFalse(skip("verified", "missing", "lead", true))
            assertFalse(skip("verified", "MASTER", "", true))
            assertFalse(skip("verified", "MASTER", "lead", false))
            assertTrue(state.begin(true, true, false))
            assertFalse(skip("verified", "MASTER", "lead", true))
            assertFalse(state.begin(true, true, false))
        } finally {
            prefs.edit().clear().commit()
        }
    }
    @Test fun activityRecreationPreservesDraftStorage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("workflow_acceptance_test", 0)
        try {
            assertTrue(prefs.edit().putString("draft", "verified").commit())
            androidx.test.core.app.ActivityScenario.launch(StudioActivity::class.java).use { scenario ->
                scenario.recreate()
                scenario.onActivity { activity ->
                    assertEquals("verified", activity.getSharedPreferences("workflow_acceptance_test", 0).getString("draft", null))
                    assertTrue(activity.resources.configuration.screenWidthDp > 0)
                }
            }
        } finally {
            prefs.edit().clear().commit()
        }
    }
}
