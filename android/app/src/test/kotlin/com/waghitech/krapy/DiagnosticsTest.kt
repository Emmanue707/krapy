package com.waghitech.krapy

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DiagnosticsTest {
    @Test
    fun buildIncludesVersionAndEncoderLine() {
        val ctx = RuntimeEnvironment.getApplication()
        val text = Diagnostics.buildText(ctx)
        assertTrue(text.contains("krapy diagnostics"))
        assertTrue(text.contains("encoder "))
        assertTrue(text.contains("version "))
    }
}