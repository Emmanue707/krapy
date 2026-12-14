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
        assertTrue(SetupChecklist.restrictedSettingsHint().contains("Accessibility"))
    }

    @Test
    fun markCaptureOkCompletesRow() {
        val ctx = RuntimeEnvironment.getApplication()
        SetupChecklist.markCaptureOk(ctx)
        val cap = SetupChecklist.rows(ctx).first { it.id == SetupChecklist.ItemId.CAPTURE }
        assertTrue(cap.done)
    }
}