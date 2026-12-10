package com.lichader.hipdanext.ui.thread

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.main.AvatarSource

/** What the thread screen shows besides the view model's state. */
data class ThreadScreenExtras(
    /** The forum's name, for the chip above the title; empty if unknown. */
    val forumName: String = "",
    /** The thread's starter, who gets the 楼主 tag on every page. */
    val starterUid: String = "",
    /** The user's own uid and name: their posts can be edited and deleted. */
    val ownUid: String = "",
    val ownName: String = "",
    val avatars: AvatarSource? = null,
    /** Post text, with the reader's size and line spacing settings applied. */
    val postStyle: TextStyle = TextStyle(fontSize = 17.sp, lineHeight = 26.sp),
    /** The 外观与字号 settings, which can be changed while reading. */
    val appearance: Appearance = Appearance(),
    /** False beside the thread list, where the thread has no back button. */
    val showBack: Boolean = true,
)

sealed interface ThreadAction {
    data object Back : ThreadAction
    data object AuthorOnly : ThreadAction
    data object Share : ThreadAction
    data object Reply : ThreadAction
    /** Goes on with the reply the user left unsent in the thread ([ThreadScreenViewModel.UiState.draft]). */
    data object ContinueDraft : ThreadAction
    /** Closes the quick-reply bar; its draft stays. */
    data object CloseReply : ThreadAction
    data class GoTo(val page: Int) : ThreadAction
    data class GoToFloor(val floor: Int) : ThreadAction
    /** The thread's last post. */
    data object Latest : ThreadAction
    data object Retry : ThreadAction
    /** 清除网络缓存后重试, after the forum couldn't be opened. */
    data object ClearCacheAndRetry : ThreadAction
    data object Login : ThreadAction
    data class Tap(val tap: PostTap) : ThreadAction
    /**
     * Shows the quoted post [pid] of thread [tid] over the thread; [from] is the post whose quote was tapped, or null
     * for a quote in the quoted post shown.
     */
    data class PeekQuote(val pid: String, val tid: String, val from: String?) : ThreadAction
    /** Closes the quoted post; the reader stays where they were. */
    data object ClosePeek : ThreadAction
    data object RetryPeek : ThreadAction
    /** Closes the quoted post and shows it in the thread. */
    data object JumpToPeek : ThreadAction
    /** Votes in the thread's poll for the options with these IDs. */
    data class Vote(val answers: List<String>) : ThreadAction
    data class ReplyTo(val post: Post) : ThreadAction
    data class Quote(val post: Post) : ThreadAction
    data class SharePost(val post: Post) : ThreadAction
    data class Copy(val post: Post) : ThreadAction
    /** Shows only the posts of [post]'s author, as 只看楼主 does for the thread's. */
    data class ShowOnly(val post: Post) : ThreadAction
    /** Puts [post]'s author on the blacklist; the user can take it back. */
    data class Block(val post: Post) : ThreadAction
    /** Takes [post]'s author off the blacklist, from their opened post. */
    data class Unblock(val post: Post) : ThreadAction
    data class Edit(val post: Post) : ThreadAction
    /** Deletes [post], or empties it where the forum doesn't allow deleting; the user confirmed it. */
    data class Delete(val post: Post) : ThreadAction
    /** Reports [post] to the moderators; the user's own posts can't be. */
    data class Report(val post: Post) : ThreadAction
    data class UserInfo(val uid: String, val name: String) : ThreadAction
    data class Warnings(val uid: String) : ThreadAction
    data object CloseWarnings : ThreadAction
    /** The reader scrolled up to the top of the loaded pages. */
    data object LoadPrevious : ThreadAction
    data object RetryPrevious : ThreadAction
    data object RetryNext : ThreadAction
    data object Refresh : ThreadAction
    /** At the end of the thread, the reader asked whether it has new replies. */
    data object CheckNew : ThreadAction
    data object ToggleFavorite : ThreadAction
    data object ToggleAttention : ThreadAction
    data object OpenInBrowser : ThreadAction
    data object CopyAddress : ThreadAction
    data class ChangeAppearance(val appearance: Appearance) : ThreadAction
}

/** Whether the thread is in the user's 收藏 and 关注 lists, for the 更多 menu's wording. */
data class SavedState(val favorite: Boolean = false, val attention: Boolean = false)
