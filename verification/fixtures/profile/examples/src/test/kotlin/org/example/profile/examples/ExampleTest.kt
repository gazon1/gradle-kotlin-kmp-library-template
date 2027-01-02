package org.example.profile.examples

import org.example.profile.Greeting
import kotlin.test.Test
import kotlin.test.assertEquals

class ExampleTest {
    @Test
    fun `uses the library`() {
        assertEquals("hello", Greeting().greet())
    }
}
