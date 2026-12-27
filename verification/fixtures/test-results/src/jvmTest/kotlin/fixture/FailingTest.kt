package fixture

import kotlin.test.Test

class FailingTest {
    @Test
    fun `reports an intentional failure when requested`() {
        check(!java.lang.Boolean.getBoolean("failFixtureTest")) { "Deliberate fixture failure" }
    }
}
