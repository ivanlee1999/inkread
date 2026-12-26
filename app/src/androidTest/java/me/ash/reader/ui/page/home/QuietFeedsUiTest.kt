package me.ash.reader.ui.page.home

import android.app.Notification
import android.content.Context
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.ModalBottomSheetState
import androidx.compose.material.ModalBottomSheetValue
import androidx.compose.material.rememberModalBottomSheetState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import me.ash.reader.ui.component.base.BottomDrawer
import me.ash.reader.ui.page.home.feeds.drawer.feed.FeedDrawerPresentation
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import me.ash.reader.ui.page.home.flow.EInkPaginationBar
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.runtime.mutableStateOf
import me.ash.reader.domain.model.feed.SubscriptionChoice
import me.ash.reader.ui.page.home.feeds.ReadingSourceChoices
import me.ash.reader.ui.page.home.reading.ArticleSourcePicker
import androidx.test.core.app.ApplicationProvider
import java.util.Date
import me.ash.reader.R
import me.ash.reader.domain.model.article.Article
import me.ash.reader.domain.model.feed.Feed
import me.ash.reader.infrastructure.android.NotificationHelper
import me.ash.reader.ui.page.home.feeds.EmptySubscriptions
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class QuietFeedsUiTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @OptIn(ExperimentalMaterialApi::class)
    @Test fun differentHeightSubscriptionsExpandAndBackDismissesOnlyTheDrawer() {
        val request = mutableStateOf<String?>(null)
        val newsletter = mutableStateOf(false)
        var outerBacks = 0
        lateinit var drawer: ModalBottomSheetState
        compose.setContent {
            drawer = rememberModalBottomSheetState(ModalBottomSheetValue.Hidden, skipHalfExpanded = true)
            BackHandler { outerBacks++ }
            FeedDrawerPresentation(drawer, request.value) { if (it == request.value) request.value = null }
            BottomDrawer(drawerState = drawer, sheetContent = {
                Spacer(Modifier.height(if (newsletter.value) 96.dp else 290.dp))
            })
        }
        for (id in listOf("newsletter", "regular", "newsletter")) {
            compose.runOnIdle {
                newsletter.value = id == "newsletter"
                request.value = id
            }
            compose.waitForIdle()
            compose.runOnIdle {
                assertEquals(ModalBottomSheetValue.Expanded, drawer.currentValue)
                assertNull(request.value)
            }
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitForIdle()
            compose.runOnIdle {
                assertEquals(ModalBottomSheetValue.Hidden, drawer.currentValue)
                assertEquals(0, outerBacks)
            }
        }
    }

    @Test fun sourceAndSelectionRemainAvailableWithoutAnAnnotationsMenuItem() {
        var chosen = false
        var selection = false
        compose.setContent {
            EInkPaginationBar(1, 1, {}, {}, onContentSource = { chosen = true }, onSelectText = { selection = true })
        }
        compose.onNodeWithTag("reader_more").performClick()
        compose.onNodeWithTag("reader_annotations_open").assertDoesNotExist()
        compose.onNodeWithTag("reader_content_source").assertIsDisplayed().performClick()
        assertTrue(chosen)
        compose.onNodeWithTag("reader_more").performClick()
        compose.onNodeWithTag("reader_select_text").assertIsDisplayed().performClick()
        assertTrue(selection)
    }

    @Test fun readerOffersSyncedOriginalOrFullWithExplicitScope() {
        val remember = mutableStateOf(true)
        val selected = mutableStateOf(SubscriptionChoice.SERVER)
        compose.setContent {
            ArticleSourcePicker(selected.value, true, remember.value, { remember.value = it }) { selected.value = it }
        }
        compose.onNodeWithTag("source_browser").assertDoesNotExist()
        compose.onNodeWithTag("source_remember").assertIsOn().performClick().assertIsOff()
        compose.onNodeWithTag("source_server").assertIsSelected()
        compose.onNodeWithTag("source_original").assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithTag("source_full").assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithTag("source_original").assertIsNotSelected()
    }

    @Test fun localSubscriptionOffersBrowserAndNoServer() {
        val selected = mutableStateOf(SubscriptionChoice.ORIGINAL)
        compose.setContent {
            ReadingSourceChoices(selected.value, supportsServer = false, includeBrowser = true) { selected.value = it }
        }
        compose.onNodeWithTag("source_server").assertDoesNotExist()
        compose.onNodeWithTag("source_original").assertIsSelected()
        compose.onNodeWithTag("source_browser").assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithTag("source_full").assertIsDisplayed().performClick().assertIsSelected()
        compose.onNodeWithTag("source_browser").assertIsNotSelected()
    }

    @Test fun standaloneStoryHasNoDeadPageOrArticleArrows() {
        compose.setContent {
            EInkPaginationBar(1, 1, {}, {}, onLibraryActions = {}, onBack = {}, progress = 100)
        }
        compose.onNodeWithText("100%").assertIsDisplayed()
        for (label in listOf(R.string.previous_page, R.string.next_page,
            R.string.reader_previous_article, R.string.next_article)) {
            compose.onNodeWithContentDescription(context.getString(label)).assertDoesNotExist()
        }
        compose.onNodeWithContentDescription(context.getString(R.string.reader_library_actions)).assertIsDisplayed()
    }

    @Test fun articleNavigationWorksIndependentlyOfSinglePageProgress() {
        var next = 0
        compose.setContent {
            EInkPaginationBar(1, 1, {}, {}, currentArticleIndex = 1, totalArticleCount = 2,
                progress = 100, onNextArticle = { next++ })
        }
        compose.onNodeWithText(context.getString(R.string.reader_article_position, 1, 2)).assertIsDisplayed()
        compose.onNodeWithText("1 / 1 (100%)").assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.reader_previous_article)).assertIsNotEnabled()
        compose.onNodeWithContentDescription(context.getString(R.string.next_article)).performClick()
        compose.runOnIdle { assertEquals(1, next) }
    }

    @Test fun emptyFilterOffersAllFeedsAndAccountSwitching() {
        var all = false
        var accounts = false
        compose.setContent {
            EmptySubscriptions("Reading", true, { error("Unexpected subscribe") },
                onAccounts = { accounts = true }, onShowAll = { all = true })
        }
        compose.onNodeWithText(context.getString(R.string.subscribe)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.show_all_feeds)).performClick()
        compose.onNodeWithText(context.getString(R.string.accounts)).performClick()
        compose.runOnIdle { assertTrue(all && accounts) }
    }

    @Test fun feedAlertsAreOptInReplaceableAndOnlyIncludeUnreadHeadlines() {
        val alerts = NotificationHelper(context)
        val feed = Feed("private-feed-url", "Journal", url = "https://example.org", groupId = "group", accountId = 1)
        val articles = (1..9).map {
            Article(id = "$it", date = Date(), title = "Story $it", rawDescription = "", shortDescription = "",
                link = "", feedId = feed.id, accountId = 1, isUnread = it > 1)
        }
        assertNull(alerts.digest(feed, articles))
        val optedIn = feed.copy(isNotification = true)
        assertNull(alerts.digest(optedIn, articles.take(1)))
        val (tag, alert) = requireNotNull(alerts.digest(optedIn, articles))
        assertFalse(tag.contains(feed.id))
        assertEquals(tag, alerts.digest(optedIn, articles.takeLast(1))?.first)
        assertNotEquals(tag, alerts.digest(optedIn.copy(accountId = 2), articles)?.first)
        assertTrue(alert.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertNotNull(alert.contentIntent)
        assertEquals(context.resources.getQuantityString(R.plurals.feed_alert_count, 8, 8),
            alert.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals((2..6).map { "Story $it" },
            alert.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() })
    }
}
