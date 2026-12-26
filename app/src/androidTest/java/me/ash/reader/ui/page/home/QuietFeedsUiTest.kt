package me.ash.reader.ui.page.home

import android.app.Notification
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import me.ash.reader.ui.page.home.flow.EInkPaginationBar
import androidx.compose.ui.test.performClick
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
