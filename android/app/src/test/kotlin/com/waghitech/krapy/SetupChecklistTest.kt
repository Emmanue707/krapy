package com.waghitech.krapy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SetupChecklistTest {
    @Test
    fun cardHiddenWhenDismissed() {
        val ctx = RuntimeEnvironment.getApplication()
        SetupChecklist.dismiss(ctx)
        assertFalse(SetupChecklist.shouldShowCard(ctx))
    }

    @Test
    fun restrictedHintMentionsAccessibility() {
        val ctx = RuntimeEnvironment.getApplication()
        assertTrue(SetupChecklist.restrictedSettingsHint(ctx).contains("Accessibility"))
    }

    @Test
    fun rowsExcludeScreenCapture() {
        val ctx = RuntimeEnvironment.getApplication()
        assertTrue(SetupChecklist.rows(ctx).none { it.title.contains("capture", ignoreCase = true) })
    }
}