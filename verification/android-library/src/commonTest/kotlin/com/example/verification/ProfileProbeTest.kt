package com.example.verification

import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ProfileProbeTest {
    @Test
    fun `common code runs on both platforms`() {
        profileProbe() shouldBe "library"
    }
}
