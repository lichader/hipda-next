// Copyright 2007 Christian d'Heureuse, Inventec Informatik AG, Zurich, Switzerland
// www.source-code.biz, www.inventec.ch/chdh
//
// This module is multi-licensed and may be used under the terms
// of any of the following licenses:
//
//  EPL, Eclipse Public License, V1.0 or later, http://www.eclipse.org/legal
//  LGPL, GNU Lesser General Public License, V2 or later, http://www.gnu.org/licenses/lgpl.html
//  GPL, GNU General Public License, V2 or later, http://www.gnu.org/licenses/gpl.html
//  AL, Apache License, V2.0 or later, http://www.apache.org/licenses
//  BSD, BSD License, http://www.opensource.org/licenses/bsd-license.php
//
// Please contact the author if you need another license.
// This module is provided "as is", without warranties of any kind.
package com.lichader.hipdanext.cache

/**
 * An LRU cache, based on `LinkedHashMap`.
 *
 * This cache has a fixed maximum number of elements (`cacheSize`).
 * If the cache is full and another entry is added, the LRU (least recently used) entry is dropped.
 *
 * This class is thread-safe. All methods of this class are synchronized.
 *
 * Author: Christian d'Heureuse, Inventec Informatik AG, Zurich, Switzerland<br>
 * Multi-licensed: EPL / LGPL / GPL / AL / BSD.
 *
 * @param cacheSize the maximum number of entries that will be kept in this cache.
 */
class LRUCache<K, V>(private val cacheSize: Int) {

    private val map: LinkedHashMap<K, V>

    init {
        val hashTableCapacity = Math.ceil((cacheSize / hashTableLoadFactor).toDouble()).toInt() + 1
        map = object : LinkedHashMap<K, V>(hashTableCapacity, hashTableLoadFactor, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
                return size > this@LRUCache.cacheSize
            }
        }
    }

    /**
     * Retrieves an entry from the cache.<br>
     * The retrieved entry becomes the MRU (most recently used) entry.
     *
     * @param key the key whose associated value is to be returned.
     * @return the value associated to this key, or null if no value with this key exists in the cache.
     */
    @Synchronized
    fun get(key: K): V? {
        return map[key]
    }

    /**
     * Adds an entry to this cache.
     * The new entry becomes the MRU (most recently used) entry.
     * If an entry with the specified key already exists in the cache, it is replaced by the new entry.
     * If the cache is full, the LRU (least recently used) entry is removed from the cache.
     *
     * @param key   the key with which the specified value is to be associated.
     * @param value a value to be associated with the specified key.
     */
    @Synchronized
    fun put(key: K, value: V) {
        map[key] = value
    }

    /**
     * Clears the cache.
     */
    @Synchronized
    fun clear() {
        map.clear()
    }

    /**
     * Returns the number of used entries in the cache.
     *
     * @return the number of entries currently in the cache.
     */
    @Synchronized
    fun usedEntries(): Int {
        return map.size
    }

    @Synchronized
    fun containsKey(key: K): Boolean {
        return map.containsKey(key)
    }

    /**
     * Returns a `Collection` that contains a copy of all cache entries.
     *
     * @return a `Collection` with a copy of the cache content.
     */
    @Synchronized
    fun getAll(): Collection<Map.Entry<K, V>> {
        return ArrayList<Map.Entry<K, V>>(map.entries)
    }

    private companion object {
        private const val hashTableLoadFactor = 0.75f
    }
} // end class LRUCache
