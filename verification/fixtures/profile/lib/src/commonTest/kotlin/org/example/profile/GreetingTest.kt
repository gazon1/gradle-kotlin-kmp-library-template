package org.example.profile

import kotlin.test.Test
import kotlin.test.assertEquals

class GreetingTest {
    @Test
    fun `greets the caller`() {
        assertEquals("hello", Greeting().greet())
    }
}
