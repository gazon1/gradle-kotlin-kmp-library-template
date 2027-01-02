package org.example.consumer

import io.kotest.matchers.shouldBe
import org.example.renamed.Tool
import kotlin.test.Test

class PublishedLibraryTest {
    @Test
    fun `the published library runs`() {
        Tool().add(1.0, 1.0) shouldBe 2.0
    }
}
