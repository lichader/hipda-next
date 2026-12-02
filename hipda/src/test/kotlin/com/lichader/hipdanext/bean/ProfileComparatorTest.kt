package com.lichader.hipdanext.bean

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TreeMap

/** TD-11: the account list's order is a valid comparator: newest login first, then by name. */
class ProfileComparatorTest {

    private fun profile(name: String, lastLogin: Long) = Profile(name, "", "", "", "").also {
        Profile::class.java.getDeclaredField("lastLogin").apply { isAccessible = true }.setLong(it, lastLogin)
    }

    private val profiles = mapOf(
        "A" to profile("a", 100),
        "B" to profile("b", 300),
        "C" to profile("c", 200),
        "D" to profile("d", 200),
    )
    private val comparator = ProfileComparator(profiles)

    @Test
    fun aKeyComparesEqualToItself() {
        for (key in profiles.keys) assertEquals(key, 0, comparator.compare(key, key))
    }

    @Test
    fun equalLoginTimesAreOrderedByNameBothWays() {
        assertEquals(-1, Integer.signum(comparator.compare("C", "D")))
        assertEquals(1, Integer.signum(comparator.compare("D", "C")))
    }

    @Test
    fun theLatestLoginComesFirst() {
        assertEquals(listOf("B", "C", "D", "A"), profiles.keys.sortedWith(comparator))
    }

    @Test
    fun puttingTheSameKeyTwiceKeepsOneEntry() {
        val sorted = TreeMap<String, Profile>(comparator)
        sorted.putAll(profiles)
        sorted.putAll(profiles)

        assertEquals(listOf("B", "C", "D", "A"), sorted.keys.toList())
    }
}
