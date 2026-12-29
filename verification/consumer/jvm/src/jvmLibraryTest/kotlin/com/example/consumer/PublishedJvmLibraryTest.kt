package com.example.consumer

import com.example.verification.jvmProfileProbe
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class PublishedJvmLibraryTest {
    @Test
    fun `the published JVM-only library runs`() {
        jvmProfileProbe() shouldBe "jvm-library"
    }
}
