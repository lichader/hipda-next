package com.lichader.hipdanext.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cache behind the image and signature containers: a fixed number of entries, the least recently used goes. */
class LRUCacheTest {

    @Test
    fun theLeastRecentlyUsedEntryGoesWhenTheCacheIsFull() {
        val cache = LRUCache<String, Int>(2)
        cache.put("a", 1)
        cache.put("b", 2)
        cache.get("a")
        cache.put("c", 3)

        assertFalse(cache.containsKey("b"))
        assertEquals(1, cache.get("a"))
        assertEquals(3, cache.get("c"))
        assertEquals(2, cache.usedEntries())
    }

    @Test
    fun lookingForAKeyIsNotAUse() {
        val cache = LRUCache<String, Int>(2)
        cache.put("a", 1)
        cache.put("b", 2)
        assertTrue(cache.containsKey("a"))
        cache.put("c", 3)

        assertFalse(cache.containsKey("a"))
        assertNull(cache.get("a"))
    }

    @Test
    fun aKeyPutAgainIsReplacedAndUsed() {
        val cache = LRUCache<String, Int>(2)
        cache.put("a", 1)
        cache.put("b", 2)
        cache.put("a", 10)
        cache.put("c", 3)

        assertEquals(10, cache.get("a"))
        assertFalse(cache.containsKey("b"))
        assertEquals(2, cache.usedEntries())
    }

    @Test
    fun getAllCopiesTheEntriesLeastRecentlyUsedFirst() {
        val cache = LRUCache<String, Int>(3)
        cache.put("a", 1)
        cache.put("b", 2)
        cache.get("a")

        val all = cache.getAll()
        cache.put("c", 3)

        assertEquals(listOf("b" to 2, "a" to 1), all.map { it.key to it.value })
    }

    @Test
    fun clearEmptiesIt() {
        val cache = LRUCache<String, Int>(2)
        cache.put("a", 1)
        cache.clear()

        assertEquals(0, cache.usedEntries())
        assertNull(cache.get("a"))
    }

    @Test
    fun nullKeysAndValuesAreKept() {
        val cache = LRUCache<String?, Int?>(2)
        cache.put(null, null)
        cache.put("a", null)

        assertTrue(cache.containsKey(null))
        assertTrue(cache.containsKey("a"))
        assertNull(cache.get(null))
    }
}
