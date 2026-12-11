package com.lichader.hipdanext.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.blacklist.BlacklistRepository
import com.lichader.hipdanext.data.user.UserRepository
import com.lichader.hipdanext.forum.user.ProfileSection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A count of the profile and what it counts, such as 100 and 帖子. */
data class Stat(val label: String, val value: String)

/**
 * The user info screen: loads a user's profile, and adds them to or removes them from the
 * blacklist. The list of the user's threads has its own [SimpleListViewModel] in the activity.
 */
@HiltViewModel
class UserInfoViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val users: UserRepository,
    private val blacklist: BlacklistRepository,
    private val errors: ForumErrorFormatter,
) : ViewModel() {

    /** The user's uid, from the activity's extras. */
    val uid: String = savedState.get<String>(UserInfoActivity.ARG_UID).orEmpty()

    data class UiState(
        /** From the extras until the profile loads, then the profile's spelling. */
        val username: String,
        val avatarUrl: String? = null,
        val online: Boolean = false,
        /** The signature from the user's posts, if the app has seen one in a thread. */
        val signature: String? = null,
        /** The profile's titled blocks as the forum gives them; see [stats] and [details]. */
        val sections: List<ProfileSection> = emptyList(),
        /** Why the profile could not load, or null. */
        val error: String? = null,
        /** True once the profile has loaded; the screen's menu and buttons work then. */
        val loaded: Boolean = false,
        val blacklisted: Boolean = false,
        /** How many times the avatar was refreshed: each time it loads again. */
        val avatarRefreshes: Int = 0,
    ) {
        /** Neither loaded nor failed yet. */
        val loading: Boolean get() = !loaded && error == null

        /** The counts for the stat cards. */
        val stats: List<Stat> by lazy { profileStats(sections) }

        /** The profile's other lines, as label and value, for the list below the stat cards. */
        val details: List<Pair<String, String>> by lazy { profileDetails(sections) }
    }

    private val _state = MutableStateFlow(UiState(username = savedState.get<String>(UserInfoActivity.ARG_USERNAME).orEmpty()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)

    /** Messages to show once, such as the result of a blacklist change. */
    val messages: Flow<String> = _messages.receiveAsFlow()

    private var blacklistJob: Job? = null

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            try {
                val info = users.info(uid)
                val username = info.profile.username.ifEmpty { _state.value.username }
                _state.update {
                    it.copy(
                        username = username,
                        avatarUrl = info.profile.avatarUrl,
                        online = info.profile.online,
                        signature = info.signature?.takeIf { signature -> signature.isNotEmpty() },
                        sections = info.profile.sections,
                        loaded = true,
                        blacklisted = blacklist.isBlacklisted(username),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = "获取信息失败 : " + errors.format(e)) }
            }
        }
    }

    fun addToBlacklist() = changeBlacklist(add = true)

    fun removeFromBlacklist() = changeBlacklist(add = false)

    /** The avatar's cached file is gone: the screen loads it again. */
    fun avatarRefreshed() = _state.update { it.copy(avatarRefreshes = it.avatarRefreshes + 1) }

    /** One change at a time: a second tap while the first is under way does nothing. */
    private fun changeBlacklist(add: Boolean) {
        if (blacklistJob?.isActive == true) return
        val username = _state.value.username
        blacklistJob = viewModelScope.launch {
            val message = try {
                if (add) blacklist.add(username) else blacklist.remove(username)
                _state.update { it.copy(blacklisted = blacklist.isBlacklisted(username)) }
                if (add) "已经将用户 <$username> 添加至黑名单" else "已经将用户 <$username> 从黑名单移除"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errors.format(e)
            }
            _messages.send(message)
        }
    }

    companion object {
        /** The labels of the lines that are counts; the screen shows them as cards. */
        private val STAT_LABELS = listOf("帖子", "精华", "页面访问量")

        /** A line such as "帖子: 100 篇" as its label and value, or null if it has no label. */
        private fun labelled(line: String): Pair<String, String>? {
            val at = line.indexOf(':')
            return if (at <= 0) null else line.substring(0, at).trim() to line.substring(at + 1).trim()
        }

        /**
         * The counts among the profile's lines (posts, digests, page views) and the credits in the second block's
         * title; each value is the line's first word, without its unit or its share of all posts.
         */
        fun profileStats(sections: List<ProfileSection>): List<Stat> {
            val lines = sections.flatMap { it.lines }.mapNotNull(::labelled).toMap()
            val credits = sections.getOrNull(1)?.title?.let(::labelled)?.takeIf { it.first == "积分" }
            return STAT_LABELS.mapNotNull { label -> lines[label]?.let { Stat(label, it.substringBefore(' ')) } } +
                listOfNotNull(credits?.let { Stat(it.first, it.second) })
        }

        /** The user group (the first block's title), then the lines that are not counts, as label and value. */
        fun profileDetails(sections: List<ProfileSection>): List<Pair<String, String>> {
            val group = sections.firstOrNull()?.let { listOf(labelled(it.title) ?: ("" to it.title)) }.orEmpty()
            val lines = sections.flatMap { it.lines }
                .map { it to labelled(it) }
                .filter { (_, parsed) -> parsed?.first !in STAT_LABELS }
                .map { (line, parsed) -> parsed ?: ("" to line) }
            return group + lines
        }
    }
}
