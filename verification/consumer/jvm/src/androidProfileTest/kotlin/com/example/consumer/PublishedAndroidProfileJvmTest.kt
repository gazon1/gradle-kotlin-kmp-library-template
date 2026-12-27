package com.example.consumer

import com.example.verification.profileProbe
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class PublishedAndroidProfileJvmTest {
    @Test
    fun `the Android plus JVM library runs on the JVM`() {
        profileProbe() shouldBe "library"
    }
}
