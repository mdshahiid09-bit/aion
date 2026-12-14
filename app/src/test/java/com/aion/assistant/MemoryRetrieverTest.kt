package com.aion.assistant

import com.aion.assistant.core.memory.MemoryRetriever
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryRetrieverTest {
    @Test
    fun extractsMeaningfulKeywords() {
        val keys = MemoryRetriever.extractKeywords("Mera naam Rahul hai aur main Android app bana raha hoon")
        assertTrue(keys.contains("rahul"))
        assertTrue(keys.contains("android"))
    }
}
