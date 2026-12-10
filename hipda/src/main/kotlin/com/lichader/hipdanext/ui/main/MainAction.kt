package com.lichader.hipdanext.ui.main

import com.lichader.hipdanext.data.history.HistoryEntry
import com.lichader.hipdanext.forum.lists.ListItem as Message
import com.lichader.hipdanext.forum.lists.ListItem as SavedThread
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.forum.threads.ThreadSummary

/** What the user asked the main screen to do. */
sealed interface MainAction {
    data class SelectForum(val forum: ForumEntry) : MainAction
    data class SelectType(val typeId: String) : MainAction
    data object Refresh : MainAction
    /** 清除网络缓存后重试, after the forum couldn't be opened. */
    data object ClearCacheAndRetry : MainAction
    data object LoadMore : MainAction
    /** Opens [thread], at its last reply if [atLastPage]. */
    data class OpenThread(val thread: ThreadSummary, val atLastPage: Boolean = false) : MainAction
    /** Opens [entry]'s thread from 浏览记录, at its last reply if [atLastPage]. */
    data class OpenHistory(val entry: HistoryEntry, val atLastPage: Boolean = false) : MainAction
    /** Takes thread [tid] out of 浏览记录. */
    data class DeleteHistory(val tid: String) : MainAction
    /** Empties 浏览记录, after the user confirmed. */
    data object ClearHistory : MainAction
    /** Shows [list] on the 收藏 page: 全部 for the favorites, 有提醒 for the attention list. */
    data class SwitchSaved(val list: SavedThreads) : MainAction
    data object RefreshSaved : MainAction
    data object LoadMoreSaved : MainAction
    /** Opens [item]'s thread from 收藏, at its last reply if [atLastPage]. */
    data class OpenSaved(val item: SavedThread, val atLastPage: Boolean = false) : MainAction
    /** Opens or, with null, closes the sheet of thread [tid]. */
    data class ShowSavedMenu(val tid: String?) : MainAction
    /** Turns 有新回复时提醒 (the forum's attention) [on] or off for thread [tid]; on also saves it if it isn't. */
    data class SetReminder(val tid: String, val on: Boolean) : MainAction
    /** 取消收藏 of thread [tid]; with [reminder] on, its reminder goes too. */
    data class RemoveSaved(val tid: String, val reminder: Boolean) : MainAction
    /** Shows [list] on the 消息 page. */
    data class SwitchMessages(val list: MessageList) : MainAction
    data object RefreshMessages : MainAction
    data object LoadMoreMessages : MainAction
    /** 全部标为已读 on 信息提醒. */
    data object MarkNoticesRead : MainAction
    /** Opens a conversation, or what a notice is about; for a notice, [atLastPage] opens the thread's last page. */
    data class OpenMessage(val item: Message, val atLastPage: Boolean = false) : MainAction
    /** 写短消息: open its dialog, edit it, send it, close it. */
    data object NewMessage : MainAction
    data class EditSms(val recipient: String, val content: String) : MainAction
    data object SendSms : MainAction
    data object CloseSmsDialog : MainAction
    data class SortByPostTime(val byPostTime: Boolean) : MainAction
    data class ShowSticky(val show: Boolean) : MainAction
    data object NewThread : MainAction
    /** Opens 论坛's search, in the forum's threads' place. */
    data object Search : MainAction
    /** Sends a search for [query], in the full text or the titles, in all forums or the one shown. */
    data class SubmitSearch(val query: String, val fullText: Boolean, val allForums: Boolean) : MainAction
    data object CloseSearch : MainAction
    data object LoadMoreSearch : MainAction
    /** Sends the last search again, after it came back empty too soon after the one before. */
    data object RetrySearch : MainAction
    /** Opens a search result, a new post or one of the user's own: the thread or the post, or with [atLastPage] the
     * thread's last page. */
    data class OpenPost(val item: Message, val atLastPage: Boolean = false) : MainAction
    data object RefreshNewPosts : MainAction
    data object LoadMoreNewPosts : MainAction
    /** Shows [list] on the 我的帖子 page. */
    data class SwitchMyPosts(val list: MyPosts) : MainAction
    data object RefreshMyPosts : MainAction
    data object LoadMoreMyPosts : MainAction
    data class Open(val destination: Destination) : MainAction
    data object MyThreads : MainAction
    data object MyReplies : MainAction
    /** 全部浏览记录, from 我的. */
    data object AllHistory : MainAction
    /** 草稿: the drafts' page, with the posts that did not go out. */
    data object Drafts : MainAction
    data object Blacklist : MainAction
    data object Settings : MainAction
    /** Open the login sheet. */
    data object Login : MainAction
    data class EditLogin(val username: String, val password: String, val question: String, val answer: String) : MainAction
    data object SubmitLogin : MainAction
    data object CloseLogin : MainAction
    /** 导入设置文件, from the login sheet. */
    data object ImportSettings : MainAction
    data class ChangeAppearance(val appearance: Appearance) : MainAction
    /** 打开站内地址: ask for an address, as typed, to open. */
    data object AskForUrl : MainAction
    data class EditUrl(val text: String) : MainAction
    data class OpenUrl(val text: String) : MainAction
    data object CloseUrlDialog : MainAction
    /** Log out; [forget] also forgets the account, as 退出并清除登录信息 does. */
    data class Logout(val forget: Boolean) : MainAction
    /** Switches to saved account [username]. */
    data class SwitchAccount(val username: String) : MainAction
    /** 添加账号: the login sheet, empty. */
    data object AddAccount : MainAction
    /** Takes saved account [username] off the list, after the user confirmed. */
    data class RemoveAccount(val username: String) : MainAction
}
