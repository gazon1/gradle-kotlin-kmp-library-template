package org.example.renamed

import kotlin.test.Test
import kotlin.test.assertEquals

class ToolTest {
    @Test
    fun `adds two numbers`() {
        assertEquals(3.0, Tool().add(1.0, 2.0))
    }
}
