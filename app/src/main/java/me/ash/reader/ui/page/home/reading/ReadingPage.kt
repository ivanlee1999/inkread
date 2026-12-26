package me.ash.reader.ui.page.home.reading

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import me.ash.reader.domain.model.feed.SubscriptionChoice
import me.ash.reader.ui.page.adaptive.SourceScope
import me.ash.reader.ui.page.home.feeds.ReadingSourceChoices
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.ash.reader.domain.annotation.AnnotationSource
import me.ash.reader.domain.annotation.AnnotationSourceKind
import me.ash.reader.ui.page.annotation.AnnotationReaderViewModel
import me.ash.reader.ui.page.annotation.AnnotationReaderDialogs
import me.ash.reader.ui.page.annotation.rememberAnnotationReaderUi
import me.ash.reader.R
import me.ash.reader.infrastructure.report.ExtractionProblemDraft
import me.ash.reader.infrastructure.report.ExtractionProblemFormatter
import me.ash.reader.infrastructure.report.ExtractionReportLimitException
import me.ash.reader.ui.component.report.ExtractionProblemReportDialog
import me.ash.reader.ui.component.report.ExtractionReportAction
import me.ash.reader.ui.component.report.extractionProblemShareIntent
import me.ash.reader.infrastructure.android.TextToSpeechManager
import me.ash.reader.infrastructure.android.VolumeKeyEventBus
import me.ash.reader.infrastructure.android.VolumeKeyPriority
import me.ash.reader.infrastructure.preference.LocalOpenLink
import me.ash.reader.infrastructure.preference.LocalOpenLinkSpecificBrowser
import me.ash.reader.infrastructure.preference.LocalPullToSwitchArticle
import me.ash.reader.infrastructure.preference.LocalReadingAutoHideToolbar
import me.ash.reader.infrastructure.preference.LocalReadingBoldCharacters
import me.ash.reader.infrastructure.preference.LocalReadingTextLineHeight
import me.ash.reader.infrastructure.preference.not
import me.ash.reader.ui.ext.collectAsStateValue
import me.ash.reader.ui.ext.openURL
import me.ash.reader.ui.ext.showToast
import me.ash.reader.ui.page.adaptive.ArticleListReaderViewModel
import me.ash.reader.ui.page.adaptive.NavigationAction
import me.ash.reader.ui.page.library.SaveRssToLibraryViewModel
import me.ash.reader.ui.page.adaptive.ReaderState
import me.ash.reader.ui.page.adaptive.ReaderContentPresentationGate
import me.ash.reader.ui.page.adaptive.newsletterReaderContent
import me.ash.reader.ui.page.adaptive.savedLibrarySnapshot
import me.ash.reader.ui.page.home.reading.tts.TtsButton
import me.ash.reader.ui.theme.isEInkMode

private const val UPWARD = 1
private const val DOWNWARD = -1

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterialApi::class)
@Composable
fun ReadingPage(
    //    navController: NavHostController,
    viewModel: ArticleListReaderViewModel,
    navigationAction: NavigationAction,
    onLoadArticle: (String, Int) -> Unit,
    onNavAction: (NavigationAction) -> Unit,
    onNavigateToStylePage: () -> Unit,
    saveToLibraryViewModel: SaveRssToLibraryViewModel = hiltViewModel(),
    annotationViewModel: AnnotationReaderViewModel = hiltViewModel(),
    requestedAnnotationId: String? = null,
    expectedAnnotationSourceId: String? = null,
    expectedAnnotationAccountId: Int? = null,
) {
    val usePaginatedReader = isEInkMode || requestedAnnotationId != null
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val openLink = LocalOpenLink.current
    val openLinkSpecificBrowser = LocalOpenLinkSpecificBrowser.current
    val isPullToSwitchArticleEnabled = requestedAnnotationId == null && LocalPullToSwitchArticle.current.value
    val readingUiState = viewModel.readingUiState.collectAsStateValue()
    val incomingReaderState = viewModel.readerStateStateFlow.collectAsStateValue()
    var newsletterImagesAllowed by rememberNewsletterImageConsent(incomingReaderState)
    val displayedContent = rememberNewsletterReaderContent(incomingReaderState, newsletterImagesAllowed)
    val contentPresentation = remember {
        ReaderContentPresentationGate<Triple<Int?, String?, Boolean>, ReaderState.ContentState> { it.documentBody }
    }
    // Derive both annotation and WebView state from the last presented body. A result may have
    // arrived before a native selection callback but not yet reached this composition.
    val readerState = incomingReaderState.copy(content = contentPresentation.present(
        Triple(incomingReaderState.sourceAccountId, incomingReaderState.articleId, incomingReaderState.isNewsletter), displayedContent))
    // Do not restore a dialog without its live WebView ownership guard after recreation.
    var showContentSource by remember(readerState.articleId, readerState.sourceAccountId) { mutableStateOf(false) }
    var showBrowserTextImport by remember(readerState.articleId, readerState.sourceAccountId) { mutableStateOf(false) }
    var contentSourceGuard by remember(readerState.articleId, readerState.sourceAccountId) {
        mutableStateOf<(() -> Boolean)?>(null)
    }
    val reportScope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val reportTitleText = stringResource(R.string.extraction_report_title)
    val reportShareText = stringResource(R.string.extraction_report_share)
    val reportSavedText = stringResource(R.string.extraction_report_saved)
    val reportCopiedText = stringResource(R.string.extraction_report_copied)
    val reportRemovedText = stringResource(R.string.extraction_report_removed)
    val reportFailedText = stringResource(R.string.extraction_report_failed)
    val reportUnavailableText = stringResource(R.string.extraction_report_unavailable)
    val reportLimitText = stringResource(R.string.extraction_report_limit)
    var reportDraft by remember(readerState.articleId, readerState.sourceAccountId, readerState.isNewsletter) { mutableStateOf<ExtractionProblemDraft?>(null) }
    var reportNotes by remember(readerState.articleId, readerState.sourceAccountId, readerState.isNewsletter) { mutableStateOf("") }
    var reportBusy by remember(readerState.articleId, readerState.sourceAccountId, readerState.isNewsletter) { mutableStateOf(false) }
    var reportError by remember(readerState.articleId, readerState.sourceAccountId, readerState.isNewsletter) { mutableStateOf<String?>(null) }
    fun closeContentSource() {
        showContentSource = false
        showBrowserTextImport = false
        contentSourceGuard = null
    }
    fun reportIsCurrent(draft: ExtractionProblemDraft): Boolean {
        val live = viewModel.readerStateStateFlow.value
        return reportDraft === draft && live.articleId == draft.articleId && live.sourceAccountId == draft.accountId &&
            live.isNewsletter == draft.newsletter
    }
    fun chooseContentSource(action: () -> Unit): Boolean {
        // A pending dialog callback must not import into a newer article or account, including
        // a navigation that reached the ViewModel before this composition has caught up.
        val live = viewModel.readerStateStateFlow.value
        val sameIdentity = readerState.articleId != null && readerState.sourceAccountId != null &&
            live.articleId == readerState.articleId && live.sourceAccountId == readerState.sourceAccountId
        val canReplace = sameIdentity && contentPresentation.onExplicitSourceChoice {
            contentSourceGuard?.invoke() == true
        }
        if (canReplace) {
            closeContentSource()
            action()
        }
        return canReplace
    }
    val feedFallback = (readerState.content as? ReaderState.Description)?.fallback == true
    val refreshFailed = (readerState.content as? ReaderState.FullContent)?.refreshFailed == true
    val showingBrowserText = (readerState.content as? ReaderState.FullContent)?.browserText == true
    val needsBrowser = (readerState.content as? ReaderState.FullContent)?.needsBrowser == true ||
        (readerState.content as? ReaderState.Description)?.needsBrowser == true
    val postponedContentReady = displayedContent.documentBody?.let {
        it != readerState.content.documentBody
    } == true
    val fallbackMessage = stringResource(if (refreshFailed) R.string.reader_content_previous_kept else R.string.reader_content_feed_kept)
    LaunchedEffect(readerState.articleId, readerState.sourceAccountId, feedFallback, refreshFailed) {
        if (feedFallback || refreshFailed) context.showToast(fallbackMessage)
    }
    LaunchedEffect(readerState.articleId, readerState.sourceAccountId, readerState.browserTextError) {
        readerState.browserTextError?.let { context.showToast(it) }
    }
    LaunchedEffect(readerState.articleId, readerState.sourceAccountId, readerState.feedSourceMessage) {
        readerState.feedSourceMessage?.let { context.showToast(it) }
    }
    var useForSubscription by remember(readerState.articleId, readerState.sourceAccountId) { mutableStateOf(true) }
    if (showContentSource) {
        var more by remember { mutableStateOf(false) }
        val scope = if (useForSubscription) SourceScope.SUBSCRIPTION else SourceScope.ARTICLE
        AlertDialog(
            onDismissRequest = ::closeContentSource,
            title = { Text(stringResource(R.string.reader_content_source)) },
            text = {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    Text(stringResource(when {
                        showingBrowserText -> R.string.reader_browser_text_current
                        readerState.content is ReaderState.FullContent -> R.string.reader_content_extracted_current
                        readerState.isNewsletter -> R.string.reader_newsletter_current
                        (readerState.content as? ReaderState.Description)?.originalFeed == true || !readerState.supportsServerContent -> R.string.reader_original_feed_current
                        else -> R.string.reader_server_content_current
                    }))
                    if ((readerState.content as? ReaderState.FullContent)?.previousVersion == true) {
                        Text(stringResource(R.string.reader_browser_text_previous_current))
                    }
                    if ((readerState.content as? ReaderState.Description)?.previousVersion == true) {
                        Text(stringResource(R.string.reader_feed_previous_current))
                    }
                    if (feedFallback || refreshFailed) Text(fallbackMessage)
                    if (needsBrowser) Text(stringResource(R.string.reader_browser_text_access_limited))
                    if (postponedContentReady) Text(stringResource(R.string.reader_content_update_ready))
                    readerState.browserTextError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    readerState.feedSourceMessage?.let { Text(it) }
                    if (readerState.isNewsletter) {
                        TextButton(onClick = { chooseContentSource { viewModel.renderOriginalContent() } }) {
                            Text(stringResource(R.string.reader_newsletter_use_body))
                        }
                        if (readerState.content.documentBody != null && !newsletterImagesAllowed) {
                            NewsletterImageControls(onLoadImages = { chooseContentSource { newsletterImagesAllowed = true } })
                        }
                    } else {
                        val selected = if (useForSubscription) {
                            val feed = readingUiState.articleWithFeed?.feed
                            SubscriptionChoice.current(readerState.supportsServerContent, readerState.preferredDisplayMode,
                                fullContent = feed?.isFullContent == true, browser = feed?.isBrowser == true)
                        } else when (val body = readerState.content) {
                            is ReaderState.Description -> when {
                                body.previousVersion -> null
                                body.originalFeed || !readerState.supportsServerContent -> SubscriptionChoice.ORIGINAL
                                else -> SubscriptionChoice.SERVER
                            }
                            is ReaderState.FullContent -> SubscriptionChoice.FULL.takeUnless { body.previousVersion || body.browserText }
                            else -> null
                        }
                        ArticleSourcePicker(selected, readerState.supportsServerContent, useForSubscription,
                            onRemember = { useForSubscription = it }) { choice ->
                            chooseContentSource {
                                when (choice) {
                                    SubscriptionChoice.SERVER -> viewModel.renderServerContent(scope)
                                    SubscriptionChoice.ORIGINAL -> viewModel.renderOriginalContent(scope)
                                    SubscriptionChoice.FULL -> viewModel.renderFullContent(scope = scope)
                                    SubscriptionChoice.BROWSER -> Unit // Only offered in subscription settings.
                                }
                            }
                        }
                    }
                    if (!more) {
                        TextButton(onClick = { more = true }, modifier = Modifier.testTag("source_more")) {
                            Text(stringResource(R.string.source_advanced))
                        }
                    } else {
                        if (!readerState.isNewsletter) {
                            TextButton(onClick = { chooseContentSource { viewModel.renderFullContent(forceRefresh = true, scope = scope) } }) {
                                Text(stringResource(R.string.reader_content_refresh))
                            }
                        }
                        if (readerState.canRefreshFeed) {
                            TextButton(enabled = !readerState.isRefreshingFeed,
                                onClick = { chooseContentSource { viewModel.refreshFeedContent(scope) } }) {
                                Text(stringResource(if (readerState.isRefreshingFeed) R.string.reader_feed_refreshing else R.string.reader_feed_refresh))
                            }
                        }
                        if (readerState.hasPreviousFeedContent) {
                            TextButton(onClick = { chooseContentSource { viewModel.renderPreviousFeedContent() } }) {
                                Text(stringResource(R.string.reader_feed_previous))
                            }
                        }
                        if (readerState.hasBrowserText) {
                            TextButton(onClick = { chooseContentSource { viewModel.renderBrowserText() } }) {
                                Text(stringResource(R.string.reader_browser_text_use))
                            }
                        }
                        if (readerState.hasPreviousFullContent && !readerState.isNewsletter) {
                            TextButton(onClick = { chooseContentSource { viewModel.renderPreviousFullContent() } }) {
                                Text(stringResource(R.string.reader_browser_text_previous_full))
                            }
                        }
                        if (readerState.hasPreviousBrowserText) {
                            TextButton(onClick = { chooseContentSource { viewModel.renderPreviousBrowserText() } }) {
                                Text(stringResource(R.string.reader_browser_text_previous_import))
                            }
                        }
                        readerState.link?.takeIf(String::isNotBlank)?.let { url ->
                            TextButton(onClick = {
                                closeContentSource()
                                context.openURL(url, openLink, openLinkSpecificBrowser)
                            }) {
                                Text(stringResource(R.string.reader_browser_text_open))
                            }
                        }
                        TextButton(onClick = {
                            // Keep the live ownership guard until Apply; opening a preview is not
                            // an explicit replacement and must not release the presentation pin.
                            showContentSource = false
                            showBrowserTextImport = true
                        }) {
                            Text(stringResource(R.string.reader_browser_text_import))
                        }
                        Text(stringResource(R.string.reader_browser_text_limitations))
                        TextButton(enabled = !reportBusy, onClick = reportOpen@ {
                            if (reportBusy) return@reportOpen
                            val presented = readerState
                            reportBusy = true
                            reportScope.launch {
                                try {
                                    val draft = viewModel.prepareExtractionProblemReport(presented)
                                    val live = viewModel.readerStateStateFlow.value
                                    if (draft != null && live.articleId == presented.articleId && live.sourceAccountId == presented.sourceAccountId &&
                                        live.isNewsletter == presented.isNewsletter) {
                                        // Reporting does not unpin the reader or change its chosen source.
                                        closeContentSource()
                                        reportNotes = draft.existingNotes
                                        reportError = null
                                        reportDraft = draft
                                    } else context.showToast(reportUnavailableText)
                                } catch (cancelled: CancellationException) { throw cancelled }
                                catch (_: Exception) { context.showToast(reportFailedText) }
                                finally { reportBusy = false }
                            }
                        }) { Text(stringResource(R.string.extraction_report_reading_action)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = ::closeContentSource) { Text(stringResource(R.string.close)) } },
        )
    }
    reportDraft?.let { draft ->
        ExtractionProblemReportDialog(
            notes = reportNotes,
            preview = ExtractionProblemFormatter.markdown(draft.snapshot, reportNotes),
            busy = reportBusy,
            error = reportError,
            canRemove = draft.hasExistingReport,
            onNotesChange = { reportNotes = it },
            onDismiss = { reportDraft = null },
            onRemove = reportRemove@ {
                if (reportBusy) return@reportRemove
                reportBusy = true
                reportScope.launch {
                    try {
                        viewModel.removeExtractionProblemReport(draft)
                        if (reportIsCurrent(draft)) {
                            reportDraft = null
                            context.showToast(reportRemovedText)
                        }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { if (reportIsCurrent(draft)) reportError = reportFailedText }
                    finally { reportBusy = false }
                }
            },
            onAction = reportAction@ { action ->
                if (reportBusy) return@reportAction
                val notes = reportNotes
                reportBusy = true
                reportScope.launch {
                    try {
                        val saved = viewModel.saveExtractionProblemReport(draft, notes)
                        if (reportIsCurrent(draft) && viewModel.isExtractionProblemReportCurrent(draft) && reportIsCurrent(draft)) {
                            val text = ExtractionProblemFormatter.markdown(saved)
                            when (action) {
                                ExtractionReportAction.COPY -> {
                                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(reportTitleText, text)))
                                    context.showToast(reportCopiedText)
                                }
                                ExtractionReportAction.SHARE -> context.startActivity(Intent.createChooser(
                                    extractionProblemShareIntent(text, reportTitleText),
                                    reportShareText))
                                ExtractionReportAction.SAVE -> context.showToast(reportSavedText)
                            }
                            reportDraft = null
                        }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: ExtractionReportLimitException) { if (reportIsCurrent(draft)) reportError = reportLimitText }
                    catch (_: Exception) { if (reportIsCurrent(draft)) reportError = reportFailedText }
                    finally { reportBusy = false }
                }
            },
        )
    }
    if (showBrowserTextImport) {
        BrowserTextImportDialog(
            onDismiss = ::closeContentSource,
            onApply = { text -> chooseContentSource { viewModel.importBrowserText(text) } },
        )
    }
    val annotationSource = if (usePaginatedReader && readerState.articleId != null && readerState.sourceAccountId != null &&
        (readerState.content is ReaderState.FullContent || readerState.content is ReaderState.Description)) {
        AnnotationSource(
            kind = AnnotationSourceKind.RSS,
            sourceId = readerState.articleId,
            accountId = readerState.sourceAccountId,
            url = readerState.link,
            title = readerState.title.orEmpty(),
            author = readerState.author,
            sourceName = readerState.feedName,
        )
    } else null
    val matchingRequestedAnnotation = requestedAnnotationId.takeIf {
        annotationSource != null && annotationSource.sourceId == expectedAnnotationSourceId &&
            annotationSource.accountId == expectedAnnotationAccountId
    }
    val annotations = rememberAnnotationReaderUi(annotationSource,
        readerState.content.documentBody ?: readerState.content, annotationViewModel, matchingRequestedAnnotation,
        onDocumentInteractionStarted = contentPresentation::onInteractionStarted)

    val savedSuccessMessage by rememberUpdatedState(stringResource(R.string.saved_rss_save_success))
    val savedFailureMessage by rememberUpdatedState(stringResource(R.string.saved_rss_save_failed))
    LaunchedEffect(saveToLibraryViewModel) {
        saveToLibraryViewModel.events.collect { result ->
            context.showToast(if (result.saved) savedSuccessMessage else savedFailureMessage)
        }
    }
    val saveArticle: (() -> Unit)? = readerState.savedLibrarySnapshot()?.let { snapshot ->
        {
            // Error messages are never stored as article HTML. A loading/failed
            // article can still be captured as a URL for the durable download queue.
            // Newsletters use only the displayed body (media blocked until explicitly loaded),
            // and never fall back to fetching a publisher URL while loading or after failure.
            saveToLibraryViewModel.save(snapshot)
        }
    }
    // Keep reader ownership during loading, so keys cannot turn or mark the list
    // underneath it. The ready content collects without a second registration.
    val volumeKeyOwner = remember(readerState.articleId) { Any() }
    EInkReaderVolumeReservation(usePaginatedReader && readerState.articleId != null, volumeKeyOwner)
    val boldCharacters = LocalReadingBoldCharacters.current
    val coroutineScope = rememberCoroutineScope()

    var isReaderScrollingDown by remember { mutableStateOf(false) }
    var showFullScreenImageViewer by remember { mutableStateOf(false) }

    var currentImageData by remember { mutableStateOf(ImageData()) }

    val isShowToolBar =
        if (LocalReadingAutoHideToolbar.current.value) {
            readerState.articleId != null && !isReaderScrollingDown
        } else {
            true
        }

    var showTopDivider by remember { mutableStateOf(false) }

    //    LaunchedEffect(readerState.listIndex) {
    //        readerState.listIndex?.let {
    //            navController.previousBackStackEntry?.savedStateHandle?.set("articleIndex", it)
    //        }
    //    }

    var bringToTop by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        content = { paddings ->
            Box(modifier = Modifier.fillMaxSize()) {
                if (readerState.articleId != null && !usePaginatedReader) {
                    TopBar(
                        isShow = isShowToolBar,
                        isScrolled = showTopDivider,
                        title = readerState.title,
                        link = readerState.link,
                        onClick = { bringToTop = true },
                        navigationAction = navigationAction,
                        onNavButtonClick = onNavAction,
                        onNavigateToStylePage = onNavigateToStylePage,
                        onSaveArticle = saveArticle,
                    )
                }

                val isNextArticleAvailable = requestedAnnotationId == null && readerState.nextArticle != null
                val isPreviousArticleAvailable = requestedAnnotationId == null && readerState.previousArticle != null

                if (readerState.articleId != null) {
                    if (usePaginatedReader) {
                        // E-Ink paginated content reader
                        if (readerState.content is ReaderState.Loading) {
                            // Show plain white placeholder while content is still loading
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surface),
                            )
                        } else {
                        CompositionLocalProvider(
                            LocalTextStyle provides
                                LocalTextStyle.current.run {
                                    merge(
                                        lineHeight =
                                            if (lineHeight.isSpecified)
                                                (lineHeight.value *
                                                        LocalReadingTextLineHeight.current)
                                                    .sp
                                            else TextUnit.Unspecified
                                    )
                                }
                        ) {
                            EInkPaginatedContent(
                                selectionMode = annotations.selectionMode,
                                onSelectionModeChange = annotations.onSelectionModeChange.takeIf { annotations.available },
                                annotationEditing = annotations.annotationEditing,
                                annotationsJson = annotations.annotationsJson,
                                onCreateAnnotation = annotations.onCreateAnnotation.takeIf { annotations.available },
                                onAnnotationLocationsChanged = annotations.onAnnotationLocationsChanged,
                                onAnnotationClick = annotations.onAnnotationClick,
                                annotationResizeRequest = annotations.resizeRequest,
                                onAnnotationResizeResult = annotations.onResizeResult,
                                onResizeSelection = annotations.onResizeSelection,
                                autoHighlightEnabled = annotations.autoHighlightEnabled,
                                onAutoCreateAnnotation = annotations.onAutoCreateAnnotation,
                                onUndoAutoHighlight = annotations.undoAutoHighlight,
                                annotationStatus = annotations.status,
                                annotationJumpRequest = annotations.jumpRequest,
                                onAnnotationJumpResult = annotations.onAnnotationJumpResult,
                                reserveVolumeKeys = false,
                                volumeKeyOwner = volumeKeyOwner,
                                articleId = readerState.articleId,
                                content = readerState.content.text ?: "",
                                feedName = readerState.feedName,
                                title = readerState.title.orEmpty(),
                                author = readerState.author,
                                link = readerState.link,
                                publishedDate = readerState.publishedDate,
                                onImageClick = { imgUrl, altText ->
                                    currentImageData = ImageData(imgUrl, altText)
                                    showFullScreenImageViewer = true
                                },
                                onLinkClick = { url ->
                                    context.openURL(url, openLink, openLinkSpecificBrowser)
                                },
                                onPrevArticle = if (isPreviousArticleAvailable) {
                                    {
                                        val (id, index) = readerState.previousArticle!!
                                        onLoadArticle(id, index)
                                    }
                                } else null,
                                onNextArticle = if (isNextArticleAvailable) {
                                    {
                                        val (id, index) = readerState.nextArticle!!
                                        onLoadArticle(id, index)
                                    }
                                } else null,
                                onNavigateToStylePage = onNavigateToStylePage,
                                onSaveArticle = saveArticle,
                                onDocumentInteractionStarted = contentPresentation::onInteractionStarted,
                                onContentSource = { guard ->
                                    if (annotations.canReplaceDocument()) {
                                        contentSourceGuard = { annotations.canReplaceDocument() && guard() }
                                        showContentSource = true
                                    }
                                },
                                onBack = { onNavAction(NavigationAction.Close) },
                                currentArticleIndex = readerState.articleOrdinal.takeIf { requestedAnnotationId == null },
                                totalArticleCount = readerState.totalArticleCount.takeIf { requestedAnnotationId == null },
                            )
                        }
                        }
                    } else {
                    // Content
                    AnimatedContent(
                        targetState = readerState,
                        transitionSpec = {
                            val direction =
                                when {
                                    initialState.nextArticle?.articleId == targetState.articleId ->
                                        UPWARD
                                    initialState.previousArticle?.articleId ==
                                        targetState.articleId -> DOWNWARD
                                    initialState.articleId == targetState.articleId -> {
                                        when (targetState.content) {
                                            is ReaderState.Description -> DOWNWARD
                                            else -> UPWARD
                                        }
                                    }

                                    else -> UPWARD
                                }
                            val exit = 100
                            val enter = exit * 2
                            (slideInVertically(
                                initialOffsetY = { (it * 0.2f * direction).toInt() },
                                animationSpec =
                                    spring(
                                        dampingRatio = .9f,
                                        stiffness = Spring.StiffnessLow,
                                        visibilityThreshold = IntOffset.VisibilityThreshold,
                                    ),
                            ) +
                                fadeIn(
                                    tween(
                                        delayMillis = exit,
                                        durationMillis = enter,
                                        easing = LinearOutSlowInEasing,
                                    )
                                )) togetherWith
                                (slideOutVertically(
                                    targetOffsetY = { (it * -0.2f * direction).toInt() },
                                    animationSpec =
                                        spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessLow,
                                            visibilityThreshold = IntOffset.VisibilityThreshold,
                                        ),
                                ) +
                                    fadeOut(
                                        tween(durationMillis = exit, easing = FastOutLinearInEasing)
                                    ))
                        },
                        label = "",
                    ) {
                        remember { it }
                            .run {
                                val state =
                                    rememberPullToLoadState(
                                        key = content,
                                        onLoadNext =
                                            if (isNextArticleAvailable) {
                                                {
                                                    val (id, index) = readerState.nextArticle
                                                    onLoadArticle(id, index)
                                                }
                                            } else null,
                                        onLoadPrevious =
                                            if (isPreviousArticleAvailable) {
                                                {
                                                    val (id, index) = readerState.previousArticle
                                                    onLoadArticle(id, index)
                                                }
                                            } else null,
                                    )

                                val listState =
                                    rememberSaveable(
                                        inputs = arrayOf(content),
                                        saver = LazyListState.Saver,
                                    ) {
                                        LazyListState()
                                    }

                                val scrollState = rememberScrollState()

                                val scope = rememberCoroutineScope()

                                LaunchedEffect(bringToTop) {
                                    if (bringToTop) {
                                        scope
                                            .launch {
                                                if (scrollState.value != 0) {
                                                    scrollState.animateScrollTo(0)
                                                } else if (listState.firstVisibleItemIndex != 0) {
                                                    listState.animateScrollToItem(0)
                                                }
                                            }
                                            .invokeOnCompletion { bringToTop = false }
                                    }
                                }

                                val topDividerVisible by remember {
                                    derivedStateOf {
                                        scrollState.value >= 120 ||
                                            listState.firstVisibleItemIndex != 0
                                    }
                                }
                                LaunchedEffect(topDividerVisible) {
                                    showTopDivider = topDividerVisible
                                }

                                CompositionLocalProvider(
                                    LocalTextStyle provides
                                        LocalTextStyle.current.run {
                                            merge(
                                                lineHeight =
                                                    if (lineHeight.isSpecified)
                                                        (lineHeight.value *
                                                                LocalReadingTextLineHeight.current)
                                                            .sp
                                                    else TextUnit.Unspecified
                                            )
                                        }
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Content(
                                            modifier =
                                                Modifier.pullToLoad(
                                                    state = state,
                                                    onScroll = { f ->
                                                        if (abs(f) > 2f)
                                                            isReaderScrollingDown = f < 0f
                                                    },
                                                    enabled = isPullToSwitchArticleEnabled,
                                                ),
                                            contentPadding = paddings,
                                            content = content.text ?: "",
                                            feedName = feedName,
                                            title = title.orEmpty(),
                                            author = author,
                                            link = link,
                                            publishedDate = publishedDate,
                                            isLoading = content is ReaderState.Loading,
                                            scrollState = scrollState,
                                            listState = listState,
                                            onImageClick = { imgUrl, altText ->
                                                currentImageData = ImageData(imgUrl, altText)
                                                showFullScreenImageViewer = true
                                            },
                                        )
                                        PullToLoadIndicator(
                                            state = state,
                                            canLoadPrevious = isPreviousArticleAvailable,
                                            canLoadNext = isNextArticleAvailable,
                                        )
                                    }
                                }
                            }
                    }
                    }
                }
                // Bottom Bar (hidden in E-Ink mode, pagination bar is used instead)
                if (readerState.articleId != null && !usePaginatedReader) {
                    BottomBar(
                        isShow = isShowToolBar,
                        isUnread = readingUiState.isUnread,
                        isStarred = readingUiState.isStarred,
                        isNextArticleAvailable = isNextArticleAvailable,
                        isFullContent =
                            readerState.content is ReaderState.FullContent ||
                                readerState.content is ReaderState.Error,
                        isBoldCharacters = boldCharacters.value,
                        onUnread = { viewModel.updateReadStatus(it) },
                        onStarred = { viewModel.updateStarredStatus(it) },
                        onNextArticle = {
                            readerState.nextArticle?.let {
                                val (id, index) = it
                                onLoadArticle(id, index)
                            }
                        },
                        onFullContent = {
                            // The ordinary reader has no E-Ink native capture/editor ownership.
                            contentSourceGuard = { true }
                            contentPresentation.onInteractionStarted()
                            showContentSource = true
                        },
                        onBoldCharacters = { (!boldCharacters).put(context, coroutineScope) },
                        onReadAloud = {
                            viewModel.textToSpeechManager.readHtml(
                                readerState.content.text ?: return@BottomBar
                            )
                        },
                        ttsButton = {
                            TtsButton(
                                onClick = {
                                    when (it) {
                                        TextToSpeechManager.State.Error -> {
                                            context.showToast("TextToSpeech initialization failed")
                                        }

                                        TextToSpeechManager.State.Idle -> {
                                            viewModel.textToSpeechManager.readHtml(
                                                readerState.content.text ?: ""
                                            )
                                        }

                                        is TextToSpeechManager.State.Reading -> {
                                            viewModel.textToSpeechManager.stop()
                                        }

                                        TextToSpeechManager.State.Preparing -> {
                                            /* no-op */
                                        }
                                    }
                                },
                                state =
                                    viewModel.textToSpeechManager.stateFlow.collectAsStateValue(),
                            )
                        },
                    )
                }
            }
        },
    )
    val imageSavedMessage = stringResource(R.string.image_saved)
    val imageSaveFailedMessage = stringResource(R.string.image_save_failed)
    if (showFullScreenImageViewer) {

        ReaderImageViewer(
            imageData = currentImageData,
            onDownloadImage = {
                viewModel.downloadImage(
                    it,
                    onSuccess = { context.showToast(imageSavedMessage) },
                    onFailure = { th ->
                        timber.log.Timber.e(th, "Image download failed")
                        context.showToast(
                            imageSaveFailedMessage
                        )
                    },
                )
            },
            onDismissRequest = { showFullScreenImageViewer = false },
        )
    }
    AnnotationReaderDialogs(annotations)
}

/** Shared production boundary for both reader renderers and Saved snapshots. */
@Composable
internal fun NewsletterImageControls(onLoadImages: () -> Unit) {
    Text(stringResource(R.string.reader_newsletter_images_notice))
    TextButton(onClick = onLoadImages) { Text(stringResource(R.string.reader_newsletter_load_images)) }
}

@Composable
internal fun rememberNewsletterImageConsent(state: ReaderState): MutableState<Boolean> =
    remember(state.sourceAccountId, state.articleId, state.isNewsletter) { mutableStateOf(false) }

@Composable
internal fun rememberNewsletterReaderContent(state: ReaderState, imagesAllowed: Boolean): ReaderState.ContentState {
    val source = state.content
    val prepareNewsletter = state.isNewsletter && source.documentBody != null
    val sourceKey = source to imagesAllowed
    val filtered by produceState<Pair<Pair<ReaderState.ContentState, Boolean>, ReaderState.ContentState>?>(
        initialValue = null, state.sourceAccountId to state.articleId, sourceKey, prepareNewsletter,
    ) {
        value = if (prepareNewsletter) withContext(Dispatchers.Default) {
            sourceKey to newsletterReaderContent(source, allowImages = imagesAllowed)
        } else null
    }
    // Image consent never grants permission for embedded pages, style requests or redirects.
    // Never mount the original body for a frame while preparing either display copy.
    return if (prepareNewsletter) filtered?.takeIf { it.first == sourceKey }?.second ?: ReaderState.Loading else source
}

@Composable
internal fun EInkReaderVolumeReservation(enabled: Boolean, owner: Any = VolumeKeyPriority.HIGH) {
    DisposableEffect(enabled, owner) {
        if (enabled) VolumeKeyEventBus.register(VolumeKeyPriority.HIGH, owner)
        onDispose {
            if (enabled) VolumeKeyEventBus.unregister(VolumeKeyPriority.HIGH, owner)
        }
    }
}

@Composable
internal fun ArticleSourcePicker(
    selected: SubscriptionChoice?,
    supportsServer: Boolean,
    rememberSource: Boolean,
    onRemember: (Boolean) -> Unit,
    onChoose: (SubscriptionChoice) -> Unit,
) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("source_remember")
                .toggleable(rememberSource, role = Role.Checkbox, onValueChange = onRemember),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = rememberSource, onCheckedChange = null)
            Text(stringResource(R.string.source_remember), modifier = Modifier.padding(start = 12.dp),
                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
        }
        ReadingSourceChoices(selected, supportsServer, includeBrowser = false, onChoose = onChoose)
    }
}
