package ua.monosync.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneModelsTest {
    private fun ids(soc: String, gb: Double) = PhoneModels.forPhone(soc, (gb * 1e9).toLong()).map { it.id.removePrefix("gemma-4-") }

    @Test fun picksByChip() {
        assertEquals(listOf("e2b-g5", "e2b"), ids("Tensor G5", 12.2))
        assertEquals(listOf("e4b-g4", "e2b"), ids("Tensor G4", 16.1))
        assertEquals(listOf("e2b"), ids("Tensor G4", 7.9))
        assertEquals(listOf("e2b", "e4b-g3"), ids("Tensor G3", 7.9))
        assertEquals(listOf("e2b", "e2b-sm8750"), ids("SM8750-AC", 12.0))
        assertEquals(listOf("e2b"), ids("SM87501", 12.0))
        assertEquals(listOf("e2b"), ids("MT6989", 5.9))
        assertEquals(listOf("e2b"), ids("", 7.0))
        assertTrue(ids("Tensor G5", 3.9).isEmpty())
        assertTrue(PhoneModels.forPhone("SM8750", 12_000_000_000, arm64 = false).isEmpty())
    }

    @Test fun files() {
        assertEquals(PhoneModels.FILES.size, PhoneModels.FILES.map { it.id }.toSet().size)
        PhoneModels.FILES.forEach { assertTrue(it.sha256.matches(Regex("[0-9a-f]{64}")) && it.url.matches(Regex("https://huggingface\\.co/\\S+/resolve/[0-9a-f]{40}/\\S+\\.litertlm"))) }
    }
}
