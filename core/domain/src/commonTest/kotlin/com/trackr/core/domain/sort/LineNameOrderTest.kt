package com.trackr.core.domain.sort

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LineNameOrderTest {

    @Test
    fun sortsNumbersByValue_notByCharacter() {
        val names = listOf("10路", "2路", "1路", "325")
        assertEquals(listOf("1路", "2路", "10路", "325"), names.sortedWith(LineNameOrder))
    }

    @Test
    fun mixedLettersAndNumbers_digitsBeforeLetters_lettersIgnoreCase() {
        val names = listOf("M194", "B737", "10路", "2路")
        assertEquals(listOf("2路", "10路", "B737", "M194"), names.sortedWith(LineNameOrder))
    }

    @Test
    fun leadingZerosAreIgnored() {
        assertEquals(0, LineNameOrder.compare("01路", "1路"))
        assertEquals(0, LineNameOrder.compare("K007", "k7"))
    }

    @Test
    fun shorterPrefixComesFirst() {
        assertTrue(LineNameOrder.compare("1", "1路") < 0)
        assertTrue(LineNameOrder.compare("1路", "10路") < 0)
    }

    @Test
    fun longDigitRunsDoNotOverflow() {
        assertTrue(LineNameOrder.compare("99999999999999999999路", "100000000000000000000路") < 0)
    }
}
