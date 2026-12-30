package ua.monosync.core

import org.junit.Assert.*
import org.junit.Test

class StatementGuideTest {
    @Test fun everyBankHasSteps() {
        assertEquals(UaBanks.all.map { it.key }.toSet(), StatementGuides.keys.toSet())
        UaBanks.all.forEach { assertTrue(it.name, StatementGuides.of(it.key).steps.size >= 2) }
    }

    @Test fun unknownBankGetsCommonSteps() = assertFalse(StatementGuides.of("own-1").known)
}
