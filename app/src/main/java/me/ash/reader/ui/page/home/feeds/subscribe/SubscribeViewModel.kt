package me.ash.reader.ui.page.home.feeds.subscribe

import me.ash.reader.domain.model.feed.SubscriptionChoice

import androidx.compose.foundation.text.input.TextFieldState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rometools.rome.feed.synd.SyndFeed
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.InputStream
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.ash.reader.R
import me.ash.reader.domain.model.group.Group
import me.ash.reader.domain.service.AccountService
import me.ash.reader.domain.service.OpmlService
import me.ash.reader.domain.service.RssService
import me.ash.reader.infrastructure.android.AndroidStringsHelper
import me.ash.reader.infrastructure.di.ApplicationScope
import me.ash.reader.infrastructure.rss.RssHelper
import me.ash.reader.ui.ext.formatUrl

@HiltViewModel
class SubscribeViewModel
@Inject
constructor(
    private val opmlService: OpmlService,
    val rssService: RssService,
    private val rssHelper: RssHelper,
    private val androidStringsHelper: AndroidStringsHelper,
    @ApplicationScope private val applicationScope: CoroutineScope,
    accountService: AccountService,
) : ViewModel() {

    private val _subscribeUiState = MutableStateFlow(SubscribeUiState())
    val subscribeUiState: StateFlow<SubscribeUiState> = _subscribeUiState.asStateFlow()

    private val _subscribeState: MutableStateFlow<SubscribeState> =
        MutableStateFlow(SubscribeState.Hidden)
    val subscribeState = _subscribeState.asStateFlow()

    val groupsFlow = MutableStateFlow<List<Group>>(emptyList())

    init {
        viewModelScope.launch {
            accountService.currentAccountFlow.collectLatest {
                rssService.get().pullGroups().collect { groupsFlow.value = it }
            }
        }
        viewModelScope.launch {
            groupsFlow.collect { groups ->
                _subscribeState.update {
                    when (it) {
                        is SubscribeState.Configure -> it.copy(groups = groups)
                        else -> it
                    }
                }
            }
        }
    }

    fun reset() {
        cancelSearch()
    }

    fun importFromInputStream(inputStream: InputStream) {
        applicationScope.launch {
            opmlService.saveToDatabase(inputStream)
            rssService.get().doSyncOneTime()
        }
    }

    fun selectedGroup(groupId: String) {
        _subscribeState.update {
            when (it) {
                is SubscribeState.Configure -> it.copy(selectedGroupId = groupId)
                else -> it
            }
        }
    }

    fun addNewGroup() {
        if (_subscribeUiState.value.newGroupContent.isNotBlank()) {
            applicationScope.launch {
                // TODO: How to add a single group without no feeds via Google Reader API?
                selectedGroup(
                    rssService.get().addGroup(null, _subscribeUiState.value.newGroupContent)
                )
                hideNewGroupDialog()
                _subscribeUiState.update { it.copy(newGroupContent = "") }
            }
        }
    }

    fun chooseReadingSource(choice: SubscriptionChoice) {
        _subscribeState.update { state ->
            if (state !is SubscribeState.Configure || state.newsletter || state.pending != null) state
            else state.copy(source = choice)
        }
    }

    fun toggleAllowNotificationPreset() {
        _subscribeState.update { state ->
            when (state) {
                is SubscribeState.Configure -> state.copy(notification = !state.notification)
                else -> state
            }
        }
    }

    fun toggleNewsletter() {
        _subscribeState.update { state ->
            when (state) {
                is SubscribeState.Idle -> state.copy(newsletter = !state.newsletter, errorMessage = null)
                is SubscribeState.Configure -> state.copy(newsletter = !state.newsletter,
                    source = null, errorMessage = null)
                else -> state
            }
        }
    }

    fun searchFeed() {
        val currentState = _subscribeState.value
        if (currentState !is SubscribeState.Idle) return
        viewModelScope.launch {
            val feedLink = currentState.linkState.text.trim().toString().formatUrl()
            currentState.linkState.edit { this.replace(0, length, feedLink) }

            if (rssService.get().isFeedExist(feedLink)) {
                _subscribeState.value =
                    currentState.copy(
                        errorMessage = androidStringsHelper.getString(R.string.already_subscribed)
                    )
                return@launch
            }
            val groups = groupsFlow.value
            val firstGroupId = groups.firstOrNull()?.id ?: return@launch

            val job =
                viewModelScope.launch {
                    runCatching { rssHelper.searchFeed(feedLink, newsletter = currentState.newsletter) }
                        .onSuccess {
                            if (rssService.get().isFeedExist(it.feedLink)) {
                                _subscribeState.value =
                                    currentState.copy(
                                        errorMessage =
                                            androidStringsHelper.getString(
                                                R.string.already_subscribed
                                            )
                                    )
                                return@onSuccess
                            }
                            val groups = groupsFlow.value
                            _subscribeState.value =
                                SubscribeState.Configure(
                                    searchedFeed = it.feed,
                                    feedLink = it.feedLink,
                                    groups = groups,
                                    selectedGroupId = firstGroupId,
                                    newsletter = currentState.newsletter,
                                )
                        }
                        .onFailure {
                            if (it is CancellationException) throw it
                            _subscribeState.value = currentState.copy(errorMessage =
                                if (currentState.newsletter) "Could not read this newsletter feed. Enter a direct RSS or Atom feed URL."
                                else it.message)
                        }
                }

            _subscribeState.value =
                SubscribeState.Fetching(linkState = currentState.linkState, job = job, newsletter = currentState.newsletter)
        }
    }

    fun cancelSearch() {
        _subscribeState.value.let {
            if (it is SubscribeState.Fetching && it.job.isActive) {
                it.job.cancel()
            }
        }
    }

    fun subscribe() {
        val state = _subscribeState.value
        if (state !is SubscribeState.Configure || state.pending != null) return
        val request = Any()
        if (!_subscribeState.compareAndSet(state, state.copy(pending = request, errorMessage = null))) return
        val repository = rssService.get()
        applicationScope.launch {
            try {
                repository.subscribe(
                    searchedFeed = state.searchedFeed,
                    feedLink = state.feedLink,
                    groupId = state.selectedGroupId,
                    isNotification = state.notification,
                    isFullContent = state.fullContent && !state.newsletter,
                    isBrowser = state.browser && !state.newsletter,
                    isNewsletter = state.newsletter,
                    displayMode = state.source?.mode?.takeUnless { state.newsletter },
                )
                _subscribeState.update { live ->
                    if (live is SubscribeState.Configure && live.pending === request) SubscribeState.Hidden else live
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Backend exception messages may contain the entire private feed URL.
                _subscribeState.update { live ->
                    if (live is SubscribeState.Configure && live.pending === request) live.copy(
                        pending = null, errorMessage = "The feed could not be added. Check your connection and try again."
                    ) else live
                }
            }
        }
    }

    fun inputNewGroup(content: String) {
        _subscribeUiState.update { it.copy(newGroupContent = content) }
    }

    fun handleSharedUrlFromIntent(url: String) {
        viewModelScope
            .launch {
                _subscribeState.update { SubscribeState.Idle(linkState = TextFieldState(url)) }
                delay(50)
            }
            .invokeOnCompletion { searchFeed() }
    }

    fun showDrawer() {
        _subscribeState.value =
            SubscribeState.Idle(importFromOpmlEnabled = rssService.get().importSubscription)
    }

    fun hideDrawer() {
        cancelSearch()
        _subscribeState.value = SubscribeState.Hidden
    }

    fun showNewGroupDialog() {
        _subscribeUiState.update { it.copy(newGroupDialogVisible = true) }
    }

    fun hideNewGroupDialog() {
        _subscribeUiState.update { it.copy(newGroupDialogVisible = false) }
    }

    fun showRenameDialog() {
        _subscribeUiState.update { it.copy(renameDialogVisible = true) }
        _subscribeUiState.update { uiState ->
            (_subscribeState.value as? SubscribeState.Configure)?.searchedFeed?.title?.let { title
                ->
                uiState.copy(newName = title)
            } ?: uiState
        }
    }

    fun hideRenameDialog() {
        _subscribeUiState.update { it.copy(renameDialogVisible = false, newName = "") }
    }

    fun inputNewName(content: String) {
        _subscribeUiState.update { it.copy(newName = content) }
    }

    fun renameFeed() {
        _subscribeState.update { state ->
            when (state) {
                is SubscribeState.Configure ->
                    state.copy(
                        searchedFeed =
                            state.searchedFeed.apply { title = _subscribeUiState.value.newName }
                    )

                else -> state
            }
        }
    }
}

data class SubscribeUiState(
    val newGroupDialogVisible: Boolean = false,
    val newGroupContent: String = "",
    val newName: String = "",
    val renameDialogVisible: Boolean = false,
)

sealed interface SubscribeState {
    object Hidden : SubscribeState

    sealed interface Visible

    sealed interface Input : SubscribeState, Visible {
        val linkState: TextFieldState
        val newsletter: Boolean
    }

    data class Idle(
        override val linkState: TextFieldState = TextFieldState(),
        val importFromOpmlEnabled: Boolean = false,
        val errorMessage: String? = null,
        override val newsletter: Boolean = false,
    ) : SubscribeState, Input

    data class Fetching(override val linkState: TextFieldState, val job: Job, override val newsletter: Boolean = false) :
        SubscribeState, Input

    data class Configure(
        val searchedFeed: SyndFeed,
        val feedLink: String,
        val groups: List<Group> = emptyList(),
        val notification: Boolean = false,
        val source: SubscriptionChoice? = null,
        val pending: Any? = null,
        val selectedGroupId: String,
        val newsletter: Boolean = false,
        val errorMessage: String? = null,
    ) : SubscribeState, Visible {
        val fullContent get() = source == SubscriptionChoice.FULL
        val browser get() = source == SubscriptionChoice.BROWSER
    }
}
