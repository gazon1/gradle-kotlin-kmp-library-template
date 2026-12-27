package com.example.verification

import io.kotest.matchers.shouldBe
import kotlin.test.Test

class AndroidProfileProbeTest {
    @Test
    fun `Android code runs in the host test`() {
        androidProfileProbe() shouldBe 26
    }
}
