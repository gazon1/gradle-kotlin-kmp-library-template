package com.example.verification

import io.kotest.matchers.shouldBe
import kotlin.test.Test

class JvmProfileProbeTest {
    @Test
    fun `the JVM-only fixture library runs`() {
        jvmProfileProbe() shouldBe "jvm-library"
    }
}
