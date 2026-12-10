package com.lichader.hipdanext.ui.main

import androidx.annotation.DrawableRes
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.lichader.hipdanext.R
import com.lichader.hipdanext.data.history.HistoryEntry
import com.lichader.hipdanext.data.history.ReadProgress
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType

/** A forum the user follows, as the drawer lists it. */
data class ForumEntry(val fid: Int, val name: String)

/** The signed-in account, or a saved one; a saved account's uid is empty until a page told it. */
data class AccountEntry(val username: String, val uid: String)

/** Where users' avatar pictures are, by user ID; null for a user without one. */
fun interface AvatarSource {
    fun url(uid: String): String?
}

/** 打开站内地址: the address typed so far, and whether the app can open it. */
data class UrlDialog(val text: String, val valid: Boolean)

/** 草稿's counts on 我的: the posts that did not go out or may not have, and the drafts. */
data class DraftCounts(val unsent: Int = 0, val drafts: Int = 0)

/** The navigation bar's destinations: pages of this screen, which show in the list's place. */
enum class Destination(val label: String, @param:DrawableRes val icon: Int) {
    Forums("论坛", R.drawable.ic_forum),
    NewPosts("新帖", R.drawable.ic_bolt),
    Messages("消息", R.drawable.ic_mail),
    Favorites("收藏", R.drawable.ic_bookmark),
    Me("我的", R.drawable.ic_person),
}

/** What the main screen shows. */
data class MainScreenState(
    val forums: List<ForumEntry>,
    val forum: ForumEntry,
    val threads: List<ThreadSummary>,
    val loading: Boolean,
    /** The forum's thread types, 全部 first; empty if it has none. */
    val types: List<ThreadType> = emptyList(),
    /** The type shown, or empty for 全部. */
    val typeId: String = "",
    /** The list is loading again from its first page, for another type: the rows give way to a loading indicator. */
    val reloading: Boolean = false,
    /** The rows are the ones saved when the list was last shown, while its first page loads again. */
    val refreshingSaved: Boolean = false,
    /** Why the forum can't be opened, which shows in place of the threads; null when it can. */
    val down: String? = null,
    /** No network: the threads are the ones loaded at this time, under a banner that says so; null otherwise. */
    val offline: Long? = null,
    /** How many times the list found no network and asked nothing: each ends a pull, as nothing loads. */
    val offlineTries: Int = 0,
    /** The forum said the session is gone. */
    val loggedOut: Boolean,
    val account: AccountEntry?,
    /** The accounts saved on the device to switch between, the signed-in one among them. */
    val savedAccounts: List<AccountEntry> = emptyList(),
    /** Unread private messages and thread notifications, for the 消息 badge. */
    val unreadMessages: Int,
    /** Avatar pictures, or null to show the letter avatars only, as the avatar setting may ask on mobile data. */
    val avatars: AvatarSource? = null,
    val appearance: Appearance = Appearance(),
    /** The forum's threads are in the order they were started rather than of their latest reply. */
    val sortByPostTime: Boolean = false,
    /** Pinned threads are listed; the user can hide them. */
    val showSticky: Boolean = true,
    /** The threads the user has opened, by ID: their rows are a shade darker. */
    val visited: Set<String> = emptySet(),
    /** How many replies each opened thread had when the user last read to its end, where that is known. */
    val seenReplies: Map<String, Int> = emptyMap(),
    /** 打开站内地址, while it is open. */
    val urlDialog: UrlDialog? = null,
    /** The thread open beside the list, on a wide window. */
    val selected: String? = null,
    /** The page in the list's place: 论坛, the forum's threads, or another of the bar's destinations. */
    val page: Destination = Destination.Forums,
    /** 浏览记录, the last opened first; null until it is read. */
    val history: List<HistoryEntry>? = null,
    /** 全部浏览记录 is open from 我的, in the page's place. */
    val allHistory: Boolean = false,
    /** 收藏. */
    val saved: SavedPage = SavedPage(),
    /** How far the user has read each thread in 浏览记录, by ID, for the rows in 收藏. */
    val readProgress: Map<String, ReadProgress> = emptyMap(),
    /** 消息. */
    val messages: MessagesPage = MessagesPage(),
    /** 写短消息, while it is open. */
    val smsDialog: SmsDialog? = null,
    /** 登录, while its sheet is open. */
    val login: LoginForm? = null,
    /** Why the settings file picked from the login sheet couldn't be imported. */
    val importError: String? = null,
    /** 论坛's search is open, in the forum's threads' place. */
    val searching: Boolean = false,
    /** The last search sent, and its results. */
    val search: SearchResults = SearchResults(),
    /** 今日新帖. */
    val newPosts: PostsList = PostsList(),
    /** 我的帖子 or 我的回复, opened from 我的, in the page's place while it is open. */
    val myPosts: MyPosts? = null,
    /** The user's threads, and their replies. */
    val myThreads: PostsList = PostsList(),
    val myReplies: PostsList = PostsList(),
    /** 草稿's counts, on 我的; the posts that did not go out also badge its button in the bar. */
    val drafts: DraftCounts = DraftCounts(),
)

/**
 * Taps on the current page's button in the navigation bar, as a count the visible list watches: it scrolls to the top
 * each time the count grows (see [ScrollToTopEffect]).
 */
@Stable
class ScrollToTopRequests {
    var count by mutableIntStateOf(0)
        private set

    fun request() {
        count++
    }
}

internal val LocalScrollToTop = staticCompositionLocalOf { ScrollToTopRequests() }

/**
 * Scrolls [listState] back to the top when the navigation bar's current button is tapped. A long list jumps near the
 * top first, so it never animates through many rows. It only scrolls: nothing is requested from the forum.
 */
@Composable
internal fun ScrollToTopEffect(listState: LazyListState) {
    val requests = LocalScrollToTop.current
    // Only requests made while this list shows count; a list that comes back starts from the current count.
    val seen = remember { requests.count }
    LaunchedEffect(requests.count) {
        if (requests.count != seen) {
            if (listState.firstVisibleItemIndex > NearTopIndex) listState.scrollToItem(NearTopIndex)
            listState.animateScrollToItem(0)
        }
    }
}

private const val NearTopIndex = 3
