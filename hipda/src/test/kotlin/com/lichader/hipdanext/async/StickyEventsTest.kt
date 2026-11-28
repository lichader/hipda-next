package com.lichader.hipdanext.async

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class StickyEventsTest {

    private val events = StickyEvents<String>()
    private val listening = CoroutineScope(Dispatchers.Unconfined)

    @After
    fun tearDown() = listening.cancel()

    private fun listen(): List<String> = mutableListOf<String>().also { heard -> listening.launch { events.events.collect { heard += it } } }

    @Test
    fun listenersHearEachEventAndLateOnesTheLatest() {
        val early = listen()
        events.send("a")
        events.send("b")

        assertEquals(listOf("a", "b"), early)
        assertEquals(listOf("b"), listen())
    }

    @Test
    fun aTakenEventIsNotHeardAgain() {
        val sent = String(charArrayOf('a'))
        events.send(sent)
        events.take(String(charArrayOf('a'))) // an equal event, not the one kept
        assertEquals(listOf("a"), listen())

        events.take(sent)
        assertEquals(emptyList<String>(), listen())
    }
}
