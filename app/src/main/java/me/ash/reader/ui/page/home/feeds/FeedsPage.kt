package me.ash.reader.ui.page.home.feeds

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.ModalBottomSheetValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.rememberModalBottomSheetState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.eventFlow
import androidx.work.WorkInfo
import kotlin.collections.set
import kotlinx.coroutines.launch
import me.ash.reader.R
import me.ash.reader.domain.model.general.Filter
import me.ash.reader.infrastructure.preference.LocalEInkMode
import me.ash.reader.infrastructure.preference.LocalFeedsFilterBarPadding
import me.ash.reader.infrastructure.preference.LocalFeedsFilterBarStyle
import me.ash.reader.infrastructure.preference.LocalFeedsFilterBarTonalElevation
import me.ash.reader.infrastructure.preference.LocalFeedsGroupListExpand
import me.ash.reader.infrastructure.preference.LocalFeedsTopBarTonalElevation
import me.ash.reader.infrastructure.preference.LocalNewVersionNumber
import me.ash.reader.infrastructure.preference.LocalSkipVersionNumber
import me.ash.reader.ui.component.FilterBar
import me.ash.reader.ui.component.base.FeedbackIconButton
import me.ash.reader.ui.component.base.RYScaffold
import me.ash.reader.ui.ext.collectAsStateValue
import me.ash.reader.ui.ext.currentAccountId
import me.ash.reader.ui.ext.findActivity
import me.ash.reader.ui.ext.getCurrentVersion
import me.ash.reader.ui.ext.surfaceColorAtElevation
import me.ash.reader.ui.page.home.feeds.accounts.AccountsTab
import me.ash.reader.ui.page.home.feeds.drawer.feed.FeedOptionDrawer
import me.ash.reader.ui.page.home.feeds.drawer.feed.FeedOptionViewModel
import me.ash.reader.ui.page.home.feeds.drawer.group.GroupOptionDrawer
import me.ash.reader.ui.page.home.feeds.drawer.group.GroupOptionViewModel
import me.ash.reader.ui.page.home.feeds.subscribe.SubscribeDialog
import me.ash.reader.ui.page.home.feeds.subscribe.SubscribeState
import me.ash.reader.ui.page.home.feeds.subscribe.SubscribeViewModel
import me.ash.reader.ui.page.settings.accounts.AccountViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun FeedsPage(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    accountViewModel: AccountViewModel = hiltViewModel(),
    feedsViewModel: FeedsViewModel = hiltViewModel(),
    subscribeViewModel: SubscribeViewModel = hiltViewModel(),
    navigateToSettings: () -> Unit,
    navigationToFlow: () -> Unit,
    navigateToAccountList: () -> Unit,
    navigateToAccountDetail: (Int) -> Unit,
    navigateToSavedLibrary: () -> Unit = {},
) {
    var accountTabVisible by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val einkMode = LocalEInkMode.current.isEInkMode()
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val topBarTonalElevation = LocalFeedsTopBarTonalElevation.current
    val groupListExpand = LocalFeedsGroupListExpand.current
    val filterBarStyle = LocalFeedsFilterBarStyle.current
    val filterBarPadding = LocalFeedsFilterBarPadding.current
    val filterBarTonalElevation = LocalFeedsFilterBarTonalElevation.current

    val accounts = accountViewModel.accounts.collectAsStateValue(initial = emptyList())

    val subscribeState = subscribeViewModel.subscribeState.collectAsStateValue()
    val feedsUiState = feedsViewModel.feedsUiState.collectAsStateValue()
    val filterState = feedsViewModel.filterStateFlow.collectAsStateValue()
    val importantSum = feedsUiState.importantSum
    val groupWithFeedList = feedsViewModel.groupWithFeedsListFlow.collectAsStateValue()
    val groupsVisible: SnapshotStateMap<String, Boolean> = feedsUiState.groupsVisible
    val hasGroupVisible by
        remember(groupWithFeedList, groupListExpand) {
            derivedStateOf { groupWithFeedList.fastAny { groupsVisible[it.group.id] ?: groupListExpand.value } }
        }

    val newVersion = LocalNewVersionNumber.current
    val skipVersion = LocalSkipVersionNumber.current
    val currentVersion = remember { context.getCurrentVersion() }
    val listState =
        if (groupWithFeedList.isNotEmpty()) feedsUiState.listState else rememberLazyListState()

    val folderState = rememberSaveable(feedsUiState.account?.id, saver = FolderNewspaperState.Saver) { FolderNewspaperState() }
    val groupOptionViewModel: GroupOptionViewModel = hiltViewModel()
    val feedOptionViewModel: FeedOptionViewModel = hiltViewModel()
    val folderSections = remember(groupWithFeedList) {
        groupWithFeedList.map { (group, feeds) ->
            FolderSection(group.id, group.name, feeds.map { feed ->
                FolderPublication(feed.id, feed.name,
                    source = android.net.Uri.parse(feed.url).host.orEmpty().removePrefix("www."),
                    iconUrl = feed.icon, count = feed.important)
            })
        }
    }
    val expandedFolders = groupWithFeedList.mapNotNull { (group, _) ->
        group.id.takeIf { groupsVisible[it] ?: groupListExpand.value }
    }.toSet()

    val owner = LocalLifecycleOwner.current

    var isSyncing by remember { mutableStateOf(false) }
    val doSync: () -> Unit = {
        if (!isSyncing) {
            isSyncing = true
            feedsViewModel.sync()
        }
    }

    DisposableEffect(owner) {
        val observer = scope.launch {
            owner.lifecycle.eventFlow.collect {
                when (it) {
                    Lifecycle.Event.ON_RESUME,
                    Lifecycle.Event.ON_PAUSE -> {
                        feedsViewModel.commitDiffs()
                    }

                    else -> {
                        /* no-op */
                    }
                }
            }
        }
        val syncObserver = androidx.lifecycle.Observer<List<WorkInfo>> { work ->
            isSyncing = work.any { it.state == WorkInfo.State.RUNNING }
        }
        feedsViewModel.syncWorkLiveData.observe(owner, syncObserver)
        onDispose {
            observer.cancel()
            feedsViewModel.syncWorkLiveData.removeObserver(syncObserver)
        }
    }

    val allGroups = feedsViewModel.unfilteredFeeds.collectAsStateValue()
    val empty = folderSections.isEmpty() && feedsUiState.account != null
    val filteredOut = !filterState.filter.isAll() && allGroups.any { it.feeds.isNotEmpty() }
    val canSubscribe = subscribeViewModel.rssService.get().addSubscription
    fun expandAllGroups() {
        groupWithFeedList.forEach { groupWithFeed -> groupsVisible[groupWithFeed.group.id] = true }
    }

    fun collapseAllGroups() {
        groupWithFeedList.forEach { groupWithFeed -> groupsVisible[groupWithFeed.group.id] = false }
    }

    val groupDrawerState =
        rememberModalBottomSheetState(initialValue = ModalBottomSheetValue.Hidden, skipHalfExpanded = true)
    val feedDrawerState = rememberModalBottomSheetState(initialValue = ModalBottomSheetValue.Hidden, skipHalfExpanded = true)

    BackHandler(true) { context.findActivity()?.moveTaskToBack(false) }

    RYScaffold(
        reserveBottomBarSpace = true,
        topBarTonalElevation = topBarTonalElevation.value.dp,
        topBar = {
            TopAppBar(
                modifier =
                    Modifier.clickable(
                        onClick = {
                            folderState.firstPage()
                            scope.launch {
                                if (listState.firstVisibleItemIndex != 0) {
                                    listState.scrollToItem(0)
                                }
                            }
                        },
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                    ),
                title = {
                    if (isSyncing) {
                        Text(stringResource(R.string.syncing), style = MaterialTheme.typography.labelLarge)
                    }
                },
                navigationIcon = {
                    FeedbackIconButton(
                        modifier = Modifier.size(20.dp),
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.settings),
                        tint = MaterialTheme.colorScheme.onSurface,
                        showBadge = newVersion.whetherNeedUpdate(currentVersion, skipVersion),
                    ) {
                        navigateToSettings()
                    }
                },
                actions = {
                    Box(
                        Modifier.heightIn(min = 48.dp).testTag("feeds-open-saved")
                            .clickable(role = Role.Button, indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = navigateToSavedLibrary).padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(stringResource(R.string.saved_stories), style = MaterialTheme.typography.labelLarge) }
                    FeedbackIconButton(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.refresh),
                        isSound = !einkMode,
                        isHaptic = !einkMode,
                        enabled = !isSyncing && feedsUiState.account != null,
                        onClick = doSync,
                    )
                    if (canSubscribe && (!empty || filteredOut)) {
                        FeedbackIconButton(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.subscribe),
                            tint = MaterialTheme.colorScheme.onSurface,
                        ) {
                            subscribeViewModel.showDrawer()
                        }
                    }
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor =
                            MaterialTheme.colorScheme.surfaceColorAtElevation(
                                topBarTonalElevation.value.dp
                            )
                    ),
            )
        },
        content = {
            FeedsRefreshContainer(einkMode = einkMode, isSyncing = isSyncing, onRefresh = doSync) {
                Column(Modifier.fillMaxSize()) {
                    if (empty) {
                        EmptySubscriptions(
                            title = feedsUiState.account?.name.orEmpty(),
                            canSubscribe = canSubscribe,
                            onSubscribe = { subscribeViewModel.showDrawer() },
                            onAccounts = { accountTabVisible = true },
                            onShowAll = if (filteredOut) ({
                                feedsViewModel.changeFilter(filterState.copy(filter = Filter.All, group = null, feed = null))
                            }) else null,
                        )
                        return@Column
                    }
                    FolderEditionHeader(
                        title = feedsUiState.account?.name.orEmpty(),
                        folderCount = folderSections.size,
                        publicationCount = folderSections.sumOf { it.publications.size },
                        state = folderState,
                        paged = einkMode,
                        navigationEnabled = !accountTabVisible && subscribeState is SubscribeState.Hidden &&
                            groupDrawerState.currentValue == ModalBottomSheetValue.Hidden &&
                            groupDrawerState.targetValue == ModalBottomSheetValue.Hidden &&
                            feedDrawerState.currentValue == ModalBottomSheetValue.Hidden &&
                            feedDrawerState.targetValue == ModalBottomSheetValue.Hidden,
                        onOpenAccounts = {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                            accountTabVisible = true
                        },
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        FeedsBanner(
                            modifier = Modifier.weight(1f),
                            filter = filterState.filter,
                            desc = importantSum.ifEmpty { stringResource(R.string.loading) },
                            compact = true,
                        ) {
                            feedsViewModel.changeFilter(filterState.copy(group = null, feed = null))
                            navigationToFlow()
                        }
                        if (folderSections.size > 1) FeedbackIconButton(
                            modifier = Modifier.size(24.dp),
                            imageVector = if (hasGroupVisible) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
                            contentDescription = stringResource(
                                if (hasGroupVisible) R.string.unfold_less else R.string.unfold_more),
                            tint = MaterialTheme.colorScheme.onSurface,
                        ) {
                            if (hasGroupVisible) collapseAllGroups() else expandAllGroups()
                        }
                    }
                    FolderNewspaperEdition(
                        modifier = Modifier.weight(1f),
                        sections = folderSections,
                        expanded = expandedFolders,
                        countLabel = filterState.filter.toName(),
                        state = folderState,
                        paged = einkMode,
                        listState = listState,
                        onOpenFolder = { id ->
                            groupWithFeedList.firstOrNull { it.group.id == id }?.group?.let { group ->
                                feedsViewModel.changeFilter(filterState.copy(group = group, feed = null))
                                navigationToFlow()
                            }
                        },
                        onToggleFolder = { id ->
                            groupsVisible[id] = !(groupsVisible[id] ?: groupListExpand.value)
                        },
                        onFolderOptions = { id ->
                            groupOptionViewModel.fetchGroup(id)
                            scope.launch { groupDrawerState.show() }
                        },
                        onOpenPublication = { id ->
                            groupWithFeedList.asSequence().flatMap { it.feeds.asSequence() }
                                .firstOrNull { it.id == id }?.let { feed ->
                                    feedsViewModel.changeFilter(filterState.copy(feed = feed, group = null))
                                    navigationToFlow()
                                }
                        },
                        onPublicationOptions = { id ->
                            scope.launch {
                                feedOptionViewModel.fetchFeed(id)
                                feedDrawerState.show()
                            }
                        },
                        onRefresh = doSync,
                    )
                }
            }
        },
        bottomBar = {
            FilterBar(
                modifier = Modifier,
                filter = filterState.filter,
                filterBarStyle = filterBarStyle.value,
                filterBarFilled = true,
                filterBarPadding = filterBarPadding.dp,
                filterBarTonalElevation = filterBarTonalElevation.value.dp,
            ) {
                feedsViewModel.changeFilter(filterState.copy(filter = it))
            }
        },
    )

    SubscribeDialog(subscribeViewModel = subscribeViewModel)

    GroupOptionDrawer(drawerState = groupDrawerState)
    FeedOptionDrawer(drawerState = feedDrawerState)

    val currentAccountId = feedsUiState.account?.id

    AccountsTab(
        visible = accountTabVisible,
        accounts = accounts,
        currentAccountId = currentAccountId,
        onAccountSwitch = { accountViewModel.switchAccount(it) { accountTabVisible = false } },
        onClickSettings = {
            accountTabVisible = false
            currentAccountId?.let(navigateToAccountDetail)
        },
        onClickManage = {
            accountTabVisible = false
            navigateToAccountList()
        },
        onDismissRequest = { accountTabVisible = false },
    )
}

@Composable
internal fun EmptySubscriptions(
    title: String,
    canSubscribe: Boolean,
    onSubscribe: () -> Unit,
    onAccounts: () -> Unit,
    onShowAll: (() -> Unit)?,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(title, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(stringResource(if (onShowAll != null) R.string.feeds_empty_view else R.string.feeds_empty_account),
            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        val target = Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 52.dp)
        if (canSubscribe || onShowAll != null) {
            Box(target.background(MaterialTheme.colorScheme.onSurface)
                .clickable(role = Role.Button, onClick = onShowAll ?: onSubscribe).padding(12.dp),
                contentAlignment = Alignment.Center) {
                Text(stringResource(if (onShowAll != null) R.string.show_all_feeds else R.string.subscribe),
                    color = MaterialTheme.colorScheme.surface,
                    fontWeight = FontWeight.Bold)
            }
        }
        Box(target.border(1.dp, MaterialTheme.colorScheme.onSurface)
            .clickable(role = Role.Button, onClick = onAccounts).padding(12.dp),
            contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.accounts))
        }
    }
}

/** E-ink uses a deliberate down-swipe at the top and static toolbar feedback, never a spinner. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedsRefreshContainer(
    einkMode: Boolean,
    isSyncing: Boolean,
    onRefresh: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (einkMode) {
        content()
    } else {
        PullToRefreshBox(
            state = rememberPullToRefreshState(),
            isRefreshing = isSyncing,
            onRefresh = onRefresh,
        ) {
            content()
        }
    }
}
