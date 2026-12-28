package com.example.library

import io.kotest.matchers.shouldBe
import kotlin.test.Test

class CalculatorAdvancedTest {
    @Test
    fun `test calculator`() {
        // Create a real calculator
        val calculator = Calculator()

        // Use power-assert to verify complex expressions
        // Note: Power-assert transforms assertions at compile time
        // to provide more detailed error messages
        val a = 5.0
        val b = 3.0
        val c = 2.0

        // This will show the values of all variables and expressions if it fails
        (calculator.add(a, b) - calculator.multiply(c, c)) shouldBe 4.0

        // Test a more complex calculation
        val result =
            calculator.add(
                calculator.multiply(a, b),
                calculator.divide(b, c),
            )

        result shouldBe 16.5
    }
}
