import io.kotest.assertions.throwables.shouldThrow
import kotlin.test.Test

class VerificationReportsTest {
    @Test
    fun `the production coverage report covers the library`() {
        verifyProductionCoverage(
            listOf("com/example/library/Calculator", "com/example/library/CalculatorJvmKt"),
        )
    }

    @Test
    fun `the production coverage report excludes the examples and the fixtures`() {
        shouldThrow<IllegalStateException> { verifyProductionCoverage(emptyList()) }
        shouldThrow<IllegalStateException> {
            verifyProductionCoverage(listOf("com/example/library/examples/CalculatorExample"))
        }
        shouldThrow<IllegalStateException> {
            verifyProductionCoverage(
                listOf("com/example/library/Calculator", "com/example/verification/Fixture"),
            )
        }
    }
}
