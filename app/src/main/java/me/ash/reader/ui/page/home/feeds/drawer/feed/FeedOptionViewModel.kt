package me.ash.reader.ui.page.home.feeds.drawer.feed

import androidx.compose.material.ExperimentalMaterialApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.ash.reader.domain.model.feed.SubscriptionChoice
import me.ash.reader.domain.service.LocalRssService
import kotlinx.coroutines.withContext
import me.ash.reader.domain.model.feed.Feed
import me.ash.reader.domain.model.group.Group
import me.ash.reader.domain.repository.FeedDao
import me.ash.reader.domain.service.RssService
import me.ash.reader.infrastructure.di.ApplicationScope
import me.ash.reader.infrastructure.di.IODispatcher
import me.ash.reader.infrastructure.di.MainDispatcher
import me.ash.reader.infrastructure.rss.RssHelper

@OptIn(ExperimentalMaterialApi::class)
@HiltViewModel
class FeedOptionViewModel
@Inject
constructor(
    val rssService: RssService,
    @MainDispatcher private val mainDispatcher: CoroutineDispatcher,
    @IODispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val rssHelper: RssHelper,
    private val feedDao: FeedDao,
) : ViewModel() {

    private val _feedOptionUiState = MutableStateFlow(FeedOptionUiState())
    val feedOptionUiState: StateFlow<FeedOptionUiState> = _feedOptionUiState.asStateFlow()

    init {
        viewModelScope.launch(ioDispatcher) {
            rssService.flow().collectLatest {
                it.pullGroups().collectLatest { groups ->
                    _feedOptionUiState.update { it.copy(groups = groups) }
                }
            }
        }
    }

    private val sourceChanges = Mutex()

    suspend fun fetchFeed(feedId: String, openDrawer: Boolean = false) = sourceChanges.withLock {
        val feed = rssService.get().findFeedById(feedId)
        _feedOptionUiState.update {
            it.copy(feed = feed, selectedGroupId = feed?.groupId.orEmpty(), sourceSaveFailed = false,
                openRequest = feed?.id?.takeIf { openDrawer })
        }
    }

    fun consumeOpenRequest(id: String) {
        _feedOptionUiState.update { if (it.openRequest == id) it.copy(openRequest = null) else it }
    }

    fun showNewGroupDialog() {
        _feedOptionUiState.update { it.copy(newGroupDialogVisible = true, newGroupContent = "") }
    }

    fun hideNewGroupDialog() {
        _feedOptionUiState.update { it.copy(newGroupDialogVisible = false, newGroupContent = "") }
    }

    fun inputNewGroup(content: String) {
        _feedOptionUiState.update { it.copy(newGroupContent = content) }
    }

    fun addNewGroup() {
        val state = _feedOptionUiState.value
        val target = state.feed ?: return
        if (state.newGroupContent.isBlank()) return
        applicationScope.launch {
            val groupId = rssService.get().addGroup(destFeed = target, newGroupName = state.newGroupContent)
            moveToGroup(target, groupId)
            if (_feedOptionUiState.value.feed?.id == target.id) hideNewGroupDialog()
        }
    }

    fun selectedGroup(groupId: String) {
        val target = _feedOptionUiState.value.feed ?: return
        applicationScope.launch(ioDispatcher) { moveToGroup(target, groupId) }
    }

    private suspend fun moveToGroup(target: Feed, groupId: String) {
        rssService.get().moveFeed(originGroupId = target.groupId, feed = target.copy(groupId = groupId))
        refreshIfSelected(target)
    }

    private suspend fun refreshIfSelected(target: Feed) = sourceChanges.withLock {
        val active = _feedOptionUiState.value.feed ?: return@withLock
        if (active.id != target.id || active.accountId != target.accountId) return@withLock
        val feed = rssService.get().findFeedById(target.id)?.takeIf { it.accountId == target.accountId } ?: return@withLock
        _feedOptionUiState.update { it.copy(feed = feed, selectedGroupId = feed.groupId) }
    }

    // Queue taps in UI order. Only refresh the drawer that issued the write.
    private fun changePreferences(action: suspend (Feed) -> Unit) {
        val target = _feedOptionUiState.value.feed ?: return
        viewModelScope.launch {
            sourceChanges.withLock {
                val active = _feedOptionUiState.value.feed ?: return@withLock
                if (active.id != target.id || active.accountId != target.accountId) return@withLock
                try {
                    val updated = withContext(ioDispatcher) {
                        action(active)
                        checkNotNull(rssService.get().findFeedById(active.id)?.takeIf { it.accountId == active.accountId })
                    }
                    _feedOptionUiState.update { it.copy(feed = updated, sourceSaveFailed = false) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    _feedOptionUiState.update { it.copy(sourceSaveFailed = true) }
                }
            }
        }
    }

    fun chooseReadingSource(choice: SubscriptionChoice) = changePreferences { feed ->
        if (feed.isNewsletter) return@changePreferences
        val repository = rssService.get()
        if (choice == SubscriptionChoice.SERVER && repository is LocalRssService) return@changePreferences
        val mode = choice.mode
        if (mode == null) repository.rememberBrowserPreference(feed)
        else repository.rememberDisplayMode(feed, mode)
    }

    fun changeAllowNotificationPreset() = changePreferences { feed ->
        feedDao.updateNotification(feed.accountId, feed.id, !feed.isNotification)
    }

    fun changeNewsletterSource() = changePreferences { feed ->
        feedDao.updateNewsletter(feed.accountId, feed.id, !feed.isNewsletter)
    }

    fun delete(callback: () -> Unit = {}) {
        _feedOptionUiState.value.feed?.let {
            applicationScope.launch(ioDispatcher) {
                rssService.get().deleteFeed(it)
                withContext(mainDispatcher) { callback() }
            }
        }
    }

    fun hideDeleteDialog() {
        _feedOptionUiState.update { it.copy(deleteDialogVisible = false) }
    }

    fun showDeleteDialog() {
        _feedOptionUiState.update { it.copy(deleteDialogVisible = true) }
    }

    fun showClearDialog() {
        _feedOptionUiState.update { it.copy(clearDialogVisible = true) }
    }

    fun hideClearDialog() {
        _feedOptionUiState.update { it.copy(clearDialogVisible = false) }
    }

    fun clearFeed(callback: () -> Unit = {}) {
        _feedOptionUiState.value.feed?.let {
            viewModelScope.launch(ioDispatcher) {
                rssService.get().deleteArticles(feed = it)
                withContext(mainDispatcher) { callback() }
            }
        }
    }

    fun renameFeed() {
        _feedOptionUiState.value.feed?.let {
            applicationScope.launch {
                rssService.get().renameFeed(it.copy(name = _feedOptionUiState.value.newName))
                _feedOptionUiState.update { it.copy(renameDialogVisible = false) }
            }
        }
    }

    fun showRenameDialog() {
        _feedOptionUiState.update {
            it.copy(renameDialogVisible = true, newName = _feedOptionUiState.value.feed?.name ?: "")
        }
    }

    fun hideRenameDialog() {
        _feedOptionUiState.update { it.copy(renameDialogVisible = false, newName = "") }
    }

    fun inputNewName(content: String) {
        _feedOptionUiState.update { it.copy(newName = content) }
    }

    fun showFeedUrlDialog() {
        _feedOptionUiState.update {
            it.copy(
                changeUrlDialogVisible = true,
                newUrl = _feedOptionUiState.value.feed?.url ?: "",
            )
        }
    }

    fun hideFeedUrlDialog() {
        _feedOptionUiState.update { it.copy(changeUrlDialogVisible = false, newUrl = "") }
    }

    fun inputNewUrl(content: String) {
        _feedOptionUiState.update { it.copy(newUrl = content) }
    }

    fun changeFeedUrl() {
        _feedOptionUiState.value.feed?.let {
            applicationScope.launch {
                rssService.get().changeFeedUrl(it.copy(url = _feedOptionUiState.value.newUrl))
                _feedOptionUiState.update { it.copy(changeUrlDialogVisible = false) }
            }
        }
    }

    fun reloadIcon() {
        _feedOptionUiState.value.feed?.let { feed ->
            if (feed.isNewsletter) return
            viewModelScope.launch(ioDispatcher) {
                rssHelper.fetchAndSaveRssIcon(feedDao, feed)
                refreshIfSelected(feed)
            }
        }
    }
}

data class FeedOptionUiState(
    val openRequest: String? = null,
    val sourceSaveFailed: Boolean = false,
    val feed: Feed? = null,
    val selectedGroupId: String = "",
    val newGroupContent: String = "",
    val newGroupDialogVisible: Boolean = false,
    val groups: List<Group> = emptyList(),
    val deleteDialogVisible: Boolean = false,
    val clearDialogVisible: Boolean = false,
    val newName: String = "",
    val renameDialogVisible: Boolean = false,
    val newUrl: String = "",
    val changeUrlDialogVisible: Boolean = false,
)
