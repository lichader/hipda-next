package com.lichader.hipdanext.di

import com.lichader.hipdanext.async.EditorSender
import com.lichader.hipdanext.async.PostSender
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.account.DefaultAccountRepository
import com.lichader.hipdanext.data.blacklist.BlacklistRepository
import com.lichader.hipdanext.data.blacklist.BlockedKeywords
import com.lichader.hipdanext.data.blacklist.DefaultBlockedKeywords
import com.lichader.hipdanext.data.blacklist.DefaultBlacklistRepository
import com.lichader.hipdanext.data.drafts.DefaultDraftsRepository
import com.lichader.hipdanext.data.drafts.DraftsRepository
import com.lichader.hipdanext.data.favorites.DefaultFavoritesRepository
import com.lichader.hipdanext.data.favorites.FavoritesRepository
import com.lichader.hipdanext.data.history.DefaultHistoryRepository
import com.lichader.hipdanext.data.history.HistoryRepository
import com.lichader.hipdanext.data.lists.DefaultSimpleListRepository
import com.lichader.hipdanext.data.lists.SimpleListRepository
import com.lichader.hipdanext.data.messages.DefaultMessageRepository
import com.lichader.hipdanext.data.messages.MessageRepository
import com.lichader.hipdanext.data.post.DefaultPostRepository
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.data.report.DefaultReportRepository
import com.lichader.hipdanext.data.report.ReportRepository
import com.lichader.hipdanext.data.site.DefaultForumServerRepository
import com.lichader.hipdanext.data.site.DefaultNetworkCache
import com.lichader.hipdanext.data.site.ForumServerRepository
import com.lichader.hipdanext.data.site.NetworkCache
import com.lichader.hipdanext.data.thread.DefaultThreadRepository
import com.lichader.hipdanext.data.thread.FileSavedThreadPages
import com.lichader.hipdanext.data.thread.SavedThreadPages
import com.lichader.hipdanext.data.thread.HistoryReadingPositions
import com.lichader.hipdanext.data.thread.PollVotes
import com.lichader.hipdanext.data.thread.ReadingPositions
import com.lichader.hipdanext.data.thread.SavedPollVotes
import com.lichader.hipdanext.data.thread.SavedThreadDrafts
import com.lichader.hipdanext.data.thread.ThreadDrafts
import com.lichader.hipdanext.data.thread.ThreadRepository
import com.lichader.hipdanext.data.threads.DefaultThreadListRepository
import com.lichader.hipdanext.data.threads.FileThreadListCache
import com.lichader.hipdanext.data.threads.ThreadListCache
import com.lichader.hipdanext.data.threads.ThreadListRepository
import com.lichader.hipdanext.data.transfer.DefaultSettingsTransfer
import com.lichader.hipdanext.data.transfer.SettingsTransfer
import com.lichader.hipdanext.data.user.DefaultUserRepository
import com.lichader.hipdanext.data.user.UserRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    abstract fun bindAccountRepository(impl: DefaultAccountRepository): AccountRepository

    @Binds
    abstract fun bindBlacklistRepository(impl: DefaultBlacklistRepository): BlacklistRepository

    @Binds
    abstract fun bindBlockedKeywords(impl: DefaultBlockedKeywords): BlockedKeywords

    @Binds
    abstract fun bindFavoritesRepository(impl: DefaultFavoritesRepository): FavoritesRepository

    @Binds
    abstract fun bindForumServerRepository(impl: DefaultForumServerRepository): ForumServerRepository

    @Binds
    abstract fun bindSettingsTransfer(impl: DefaultSettingsTransfer): SettingsTransfer

    @Binds
    abstract fun bindNetworkCache(impl: DefaultNetworkCache): NetworkCache

    @Binds
    abstract fun bindHistoryRepository(impl: DefaultHistoryRepository): HistoryRepository

    @Binds
    abstract fun bindMessageRepository(impl: DefaultMessageRepository): MessageRepository

    @Binds
    abstract fun bindReportRepository(impl: DefaultReportRepository): ReportRepository

    @Binds
    abstract fun bindSimpleListRepository(impl: DefaultSimpleListRepository): SimpleListRepository

    @Binds
    abstract fun bindPostRepository(impl: DefaultPostRepository): PostRepository

    @Binds
    abstract fun bindEditorSender(impl: PostSender): EditorSender

    @Binds
    abstract fun bindThreadRepository(impl: DefaultThreadRepository): ThreadRepository

    @Binds
    abstract fun bindSavedThreadPages(impl: FileSavedThreadPages): SavedThreadPages

    @Binds
    abstract fun bindReadingPositions(impl: HistoryReadingPositions): ReadingPositions

    @Binds
    abstract fun bindPollVotes(impl: SavedPollVotes): PollVotes

    @Binds
    abstract fun bindDraftsRepository(impl: DefaultDraftsRepository): DraftsRepository

    @Binds
    abstract fun bindThreadDrafts(impl: SavedThreadDrafts): ThreadDrafts

    @Binds
    abstract fun bindThreadListRepository(impl: DefaultThreadListRepository): ThreadListRepository

    @Binds
    abstract fun bindThreadListCache(impl: FileThreadListCache): ThreadListCache

    @Binds
    abstract fun bindUserRepository(impl: DefaultUserRepository): UserRepository
}
