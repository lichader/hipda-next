package com.lichader.hipdanext.ui.thread

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ExperimentalComposeRuntimeApi
import androidx.compose.runtime.RecomposeScope
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.tooling.CompositionObserver
import androidx.compose.runtime.tooling.ObservableComposition
import androidx.compose.runtime.tooling.setObserver
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.RunStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * How much of a post composes again for its pictures: a picture that loads recomposes only itself, however many
 * pictures the post has, and a post in a list whose width is known composes in one pass. Counted as the composition's
 * scopes and passes, in every composition, the post's own and those inside it.
 */
@OptIn(ExperimentalComposeRuntimeApi::class)
@RunWith(AndroidJUnit4::class)
class PostBodyRecompositionTest {

    @get:Rule
    val compose = createComposeRule()

    /** Counts the scopes that run, and the passes that run them, while [counting]. */
    private class ScopeCounter : CompositionObserver {
        var counting = false
        var scopes = 0
        var passes = 0

        override fun onScopeEnter(scope: RecomposeScope) {
            if (counting) scopes++
        }

        override fun onBeginComposition(composition: ObservableComposition) {
            if (counting) passes++
        }

        override fun onReadInScope(scope: RecomposeScope, value: Any) = Unit
        override fun onScopeExit(scope: RecomposeScope) = Unit
        override fun onEndComposition(composition: ObservableComposition) = Unit
        override fun onScopeInvalidated(scope: RecomposeScope, value: Any?) = Unit
        override fun onScopeDisposed(scope: RecomposeScope) = Unit
    }

    private val counter = ScopeCounter()
    private var parts by mutableStateOf(listOf<Part>())

    /** The width the post shares with the list it is in, or null for a post on its own. */
    private var shared: PostColumn? = null

    private fun show() = compose.setContent {
        // The post's own composition, and with it the ones made inside it, such as for a layout that composes as it
        // measures.
        currentComposer.composition.setObserver(counter)
        Column(
            Modifier
                .width(360.dp)
                .verticalScroll(rememberScrollState()),
        ) { CompositionLocalProvider(LocalPostColumn provides shared) { PostBody(parts, TextStyle()) {} } }
    }

    /** [count] pictures from addresses named after [post], each after a line of words. */
    private fun pictures(post: String, count: Int) =
        (1..count).flatMap { listOf(Part.Text("第 $it 张", RunStyle()), Part.ExternalImage("https://img.invalid/recomposition/$post/$it.jpg")) }

    /** How many passes compose [post], from when it replaces the post shown until it is laid out and drawn. */
    private fun passesToShow(post: List<Part>): Int {
        compose.runOnIdle {
            counter.passes = 0
            counter.counting = true
            parts = post
        }
        compose.waitForIdle()
        counter.counting = false
        return counter.passes
    }

    /** Shows a post of [count] pictures, each after a line of words; the first loads. How many scopes ran again for it. */
    private fun recomposedWhenOneOf(count: Int): Int {
        val urls = (1..count).map { "https://img.invalid/recomposition/$count/$it.jpg" }
        compose.runOnIdle { parts = urls.flatMap { listOf(Part.Text("第 $it 张", RunStyle()), Part.ExternalImage(it)) } }
        compose.waitForIdle()
        compose.runOnIdle {
            counter.scopes = 0
            counter.counting = true
            PictureSizes[urls.first()] = IntSize(400, 300)
        }
        compose.waitForIdle()
        counter.counting = false
        return counter.scopes
    }

    @Test
    fun aPictureLoadingRecomposesOnlyItself() {
        show()
        val inAPostOfTwo = recomposedWhenOneOf(2)
        val inAPostOfTwenty = recomposedWhenOneOf(20)
        println("Scopes recomposed when one picture loads: post of 2 pictures $inAPostOfTwo, post of 20 $inAPostOfTwenty")
        assertTrue("something recomposed: $inAPostOfTwo", inAPostOfTwo > 0)
        assertEquals("the same whatever the number of pictures", inAPostOfTwo, inAPostOfTwenty)
    }

    @Test
    fun aPostInAListWhoseWidthIsKnownComposesInOnePass() {
        shared = PostColumn()
        show()
        // The first post's pictures tell the list its width.
        passesToShow(pictures("first", 3))
        val inAList = passesToShow(pictures("second", 3))
        println("Passes to show a post of 3 pictures once the list's width is known: $inAList")
        assertEquals(1, inAList)
    }

    @Test
    fun aPostOnItsOwnLearnsItsWidthAtItsFirstLayout() {
        show()
        val onItsOwn = passesToShow(pictures("alone", 3))
        println("Passes to show a post of 3 pictures on its own: $onItsOwn")
        assertEquals("composed, then composed again at its width", 2, onItsOwn)
    }
}
