package com.example.consumer

import com.example.library.Calculator
import com.example.library.formatResult
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class PublishedLibraryTest {
    @Test
    fun `the published JVM library runs`() {
        val calculator = Calculator()
        calculator.formatResult(calculator.add(1.0, 1.0)) shouldBe "2.00"
    }
}
