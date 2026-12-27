package fixture

import kotlin.test.Test

class FailingTest {
    @Test
    fun `reports an intentional failure`(): Unit = error("Deliberate fixture failure")
}
