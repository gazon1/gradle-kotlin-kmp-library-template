package fixture

import kotlin.test.Ignore
import kotlin.test.Test

class SkippedTest {
    @Ignore
    @Test
    fun `would otherwise fail`(): Unit = error("Deliberately skipped")
}
