package com.lichader.hipdanext.ui.post

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.vanniktech.emoji.RecentEmojiManager
import com.vanniktech.emoji.emoji.Default
import com.vanniktech.emoji.emoji.Dumb
import com.vanniktech.emoji.emoji.DumbDark
import com.vanniktech.emoji.emoji.Emoji
import com.vanniktech.emoji.emoji.Monkey
import com.vanniktech.emoji.emoji.MonkeyDark
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One of the forum's smiley sets, from the emoji library: each smiley's code and picture. */
private class SmileySet(val codes: Array<String>, val pictures: IntArray)

/** The forum's smiley sets, the dark pictures in a dark theme, as the text box draws them. */
private fun smileySets(dark: Boolean) = listOf(
    SmileySet(Default.EMOJIS, Default.DRAWABLES),
    if (dark) SmileySet(MonkeyDark.EMOJIS, MonkeyDark.DRAWABLES) else SmileySet(Monkey.EMOJIS, Monkey.DRAWABLES),
    if (dark) SmileySet(DumbDark.EMOJIS, DumbDark.DRAWABLES) else SmileySet(Dumb.EMOJIS, Dumb.DRAWABLES),
)

/**
 * The smileys, in the keyboard's place: the recent ones and the forum's three sets, a tab each, and a backspace
 * that repeats while held, as the emoji library's popup had.
 */
@Composable
internal fun EmojiPanel(dark: Boolean, onEmoji: (Emoji) -> Unit, onBackspace: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val recent = remember { RecentEmojiManager(context) }
    val sets = remember(dark) { smileySets(dark) }
    val pictures = remember(sets) { sets.flatMap { set -> set.codes.zip(set.pictures.toList()) }.toMap() }
    var tab by rememberSaveable { mutableIntStateOf(if (recent.recentEmojis.isEmpty()) 1 else 0) }
    DisposableEffect(recent) { onDispose { recent.persist() } }

    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier) {
        Column(Modifier.navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.weight(1f)) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }) {
                        Icon(painterResource(R.drawable.ic_history), contentDescription = "最近", modifier = Modifier.padding(12.dp))
                    }
                    sets.forEachIndexed { index, set ->
                        Tab(selected = tab == index + 1, onClick = { tab = index + 1 }) {
                            Image(
                                painterResource(set.pictures[0]),
                                contentDescription = "表情 ${index + 1}",
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(28.dp),
                            )
                        }
                    }
                }
                Backspace(onBackspace)
            }
            val shown: List<Pair<String, Int>> = if (tab == 0) {
                recent.recentEmojis.mapNotNull { emoji -> pictures[emoji.emoji]?.let { emoji.emoji to it } }
            } else {
                sets[tab - 1].let { set -> set.codes.zip(set.pictures.toList()) }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(56.dp),
                contentPadding = PaddingValues(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(shown, key = { it.first }) { (code, picture) ->
                    Smiley(code, picture) {
                        val emoji = Emoji.fromEmoji(code)
                        recent.addEmoji(emoji)
                        onEmoji(emoji)
                    }
                }
            }
        }
    }
}

@Composable
private fun Smiley(code: String, @DrawableRes picture: Int, onClick: () -> Unit) {
    Box(
        Modifier
            .aspectRatio(1f)
            .clickable(onClickLabel = "插入", onClick = onClick)
            .semantics { contentDescription = code },
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(picture), contentDescription = null, modifier = Modifier.size(36.dp))
    }
}

/** Deletes once when pressed, then over and over while held. */
@Composable
private fun Backspace(onBackspace: () -> Unit) {
    val scope = rememberCoroutineScope()
    val delete by rememberUpdatedState(onBackspace)
    Box(
        Modifier
            .size(56.dp, 48.dp)
            .semantics {
                role = Role.Button
                contentDescription = "删除"
                onClick {
                    delete()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    delete()
                    val repeat: Job = scope.launch {
                        delay(500)
                        while (true) {
                            delete()
                            delay(50)
                        }
                    }
                    waitForUpOrCancellation()
                    repeat.cancel()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_backspace), contentDescription = null)
    }
}
