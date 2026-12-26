package me.ash.reader.infrastructure.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import java.util.UUID
import me.ash.reader.R
import me.ash.reader.domain.model.article.Article
import me.ash.reader.domain.model.feed.Feed
import me.ash.reader.domain.model.feed.FeedWithArticle
import me.ash.reader.ui.page.common.ExtraName
import me.ash.reader.ui.page.common.NotificationGroupName
import timber.log.Timber

class NotificationHelper
@Inject
constructor(
    @ApplicationContext private val context: Context,
) {
    private val notificationManager: NotificationManagerCompat =
        NotificationManagerCompat.from(context).apply {
            createNotificationChannel(
                NotificationChannel(
                    NotificationGroupName.ARTICLE_UPDATE,
                    NotificationGroupName.ARTICLE_UPDATE,
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
        }

    // One silent, replaceable digest per account and feed. No image fetches or per-story alerts.
    fun notify(feed: Feed, articles: List<Article>) {
        if (!notificationManager.areNotificationsEnabled()) return
        val (identity, alert) = digest(feed, articles) ?: return
        try {
            notificationManager.notify(identity, 0, alert)
        } catch (_: SecurityException) {
            // Android can revoke permission between the availability check and posting.
            Timber.d("Feed notifications unavailable")
        }
    }

    internal fun digest(feed: Feed, articles: List<Article>): Pair<String, Notification>? {
        if (!feed.isNotification || articles.isEmpty()) return null
        val unread = articles.filter { it.isUnread }
        if (unread.isEmpty()) return null
        val summary = context.resources.getQuantityString(R.plurals.feed_alert_count, unread.size, unread.size)
        val headlines = NotificationCompat.InboxStyle().setSummaryText(summary)
        unread.take(5).forEach { headlines.addLine(it.title) }
        // Provider IDs can contain private URLs. Keep them out of the notification tag/action.
        val identity = UUID.nameUUIDFromBytes("${feed.accountId}:${feed.id}".toByteArray()).toString()
        val openFeed = Intent(context, MainActivity::class.java).apply {
            action = identity
            putExtra(ExtraName.ACCOUNT_ID, feed.accountId)
            putExtra(ExtraName.FEED_ID, feed.id)
        }
        val alert = NotificationCompat.Builder(context, NotificationGroupName.ARTICLE_UPDATE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(feed.name)
            .setContentText(summary)
            .setStyle(headlines)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, 0, openFeed,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .build()
        return identity to alert
    }

    fun notify(feedWithArticle: FeedWithArticle) {
        notify(feedWithArticle.feed, feedWithArticle.articles)
    }
}
