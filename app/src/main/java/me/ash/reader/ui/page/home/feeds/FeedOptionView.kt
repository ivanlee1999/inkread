package me.ash.reader.ui.page.home.feeds

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import me.ash.reader.ui.ext.showToast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import me.ash.reader.domain.model.feed.SubscriptionChoice
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.ash.reader.R
import me.ash.reader.domain.model.group.Group
import me.ash.reader.infrastructure.rss.newsletterFeedUrlSummary
import me.ash.reader.ui.component.base.RYSelectionChip
import me.ash.reader.ui.component.base.Subtitle
import me.ash.reader.ui.theme.palette.alwaysLight

@Composable
fun FeedOptionView(
    modifier: Modifier = Modifier,
    link: String = "",
    groups: List<Group> = emptyList(),
    selectedAllowNotificationPreset: Boolean = false,
    selectedSource: SubscriptionChoice = SubscriptionChoice.ORIGINAL,
    supportsServer: Boolean = false,
    onSourceChange: (SubscriptionChoice) -> Unit = {},
    selectedNewsletter: Boolean = false,
    newsletterOnClick: () -> Unit = {},
    errorMessage: String? = null,
    isMoveToGroup: Boolean = false,
    showGroup: Boolean = true,
    showUnsubscribe: Boolean = true,
    notSubscribeMode: Boolean = false,
    selectedGroupId: String = "",
    allowNotificationPresetOnClick: () -> Unit = {},
    clearArticlesOnClick: () -> Unit = {},
    unsubscribeOnClick: () -> Unit = {},
    onGroupClick: (groupId: String) -> Unit = {},
    onAddNewGroup: () -> Unit = {},
    onFeedUrlClick: () -> Unit = {},
    onFeedUrlLongClick: () -> Unit = {},
) {

    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        EditableUrl(text = if (selectedNewsletter) newsletterFeedUrlSummary(link) else link,
            onClick = onFeedUrlClick, onLongClick = onFeedUrlLongClick)
        errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Spacer(modifier = Modifier.height(12.dp))
        RYSelectionChip(content = stringResource(R.string.source_newsletter), selected = selectedNewsletter, onClick = newsletterOnClick)
        if (selectedNewsletter) {
            Spacer(modifier = Modifier.height(8.dp))
            Text("Reads the delivered feed body. Linked pages are opened only when you choose them. Removing this feed does not stop email delivery. Private newsletter URLs are excluded from OPML exports.",
                style = MaterialTheme.typography.bodySmall)
            if (!notSubscribeMode) Text("For a synced account, this feed URL is also sent to your existing sync server.",
                style = MaterialTheme.typography.bodySmall)
        }
        Spacer(modifier = Modifier.height(14.dp))

        Preset(
            selectedAllowNotificationPreset = selectedAllowNotificationPreset,
            selectedSource = selectedSource,
            supportsServer = supportsServer,
            onSourceChange = onSourceChange,
            selectedNewsletter = selectedNewsletter,
            showUnsubscribe = showUnsubscribe,
            notSubscribeMode = notSubscribeMode,
            allowNotificationPresetOnClick = allowNotificationPresetOnClick,
            clearArticlesOnClick = clearArticlesOnClick,
            unsubscribeOnClick = unsubscribeOnClick,
        )

        if (showGroup) {
            Spacer(modifier = Modifier.height(26.dp))

            AddToGroup(
                isMoveToGroup = isMoveToGroup,
                groups = groups,
                selectedGroupId = selectedGroupId,
                onGroupClick = onGroupClick,
                onAddNewGroup = onAddNewGroup,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditableUrl(text: String, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Text(
            modifier =
                Modifier.clip(MaterialTheme.shapes.small)
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            text = text,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Preset(
    selectedAllowNotificationPreset: Boolean = false,
    selectedSource: SubscriptionChoice = SubscriptionChoice.ORIGINAL,
    supportsServer: Boolean = false,
    onSourceChange: (SubscriptionChoice) -> Unit = {},
    selectedNewsletter: Boolean = false,
    showUnsubscribe: Boolean = true,
    notSubscribeMode: Boolean = false,
    allowNotificationPresetOnClick: () -> Unit = {},
    clearArticlesOnClick: () -> Unit = {},
    unsubscribeOnClick: () -> Unit = {},
) {
    if (!selectedNewsletter) {
        Subtitle(text = stringResource(R.string.reader_content_source))
        Spacer(modifier = Modifier.height(4.dp))
        ReadingSourceChoices(selectedSource, supportsServer, includeBrowser = true, onChoose = onSourceChange)
        Spacer(modifier = Modifier.height(18.dp))
    }

    val notificationClick = rememberNotificationChange(
        enabling = !selectedAllowNotificationPreset,
        onChange = allowNotificationPresetOnClick,
    )
    Subtitle(text = stringResource(R.string.source_subscription))
    Spacer(modifier = Modifier.height(10.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.Start),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        RYSelectionChip(
            modifier = Modifier,
            content = stringResource(R.string.allow_notification),
            selected = selectedAllowNotificationPreset,
            selectedIcon = {
                Icon(
                    modifier = Modifier.padding(start = 8.dp).size(20.dp),
                    imageVector = Icons.Outlined.Notifications,
                    contentDescription = stringResource(R.string.allow_notification),
                    tint = MaterialTheme.colorScheme.onSurface alwaysLight true,
                )
            },
        ) {
            notificationClick()
        }
        if (notSubscribeMode) {
            RYSelectionChip(
                modifier = Modifier,
                content = stringResource(R.string.clear_articles),
                selected = false,
            ) {
                clearArticlesOnClick()
            }
            if (showUnsubscribe) {
                RYSelectionChip(
                    modifier = Modifier,
                    content = if (selectedNewsletter) "Remove feed" else stringResource(R.string.unsubscribe),
                    selected = false,
                ) {
                    unsubscribeOnClick()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddToGroup(
    isMoveToGroup: Boolean = false,
    groups: List<Group>,
    selectedGroupId: String,
    onGroupClick: (groupId: String) -> Unit = {},
    onAddNewGroup: () -> Unit = {},
) {
    Subtitle(
        text = stringResource(if (isMoveToGroup) R.string.move_to_group else R.string.add_to_group)
    )
    Spacer(modifier = Modifier.height(10.dp))

    if (groups.size > 6) {
        LazyRow(verticalAlignment = Alignment.CenterVertically) {
            items(groups) {
                RYSelectionChip(
                    modifier = Modifier,
                    content = it.name,
                    selected = it.id == selectedGroupId,
                ) {
                    onGroupClick(it.id)
                }
                Spacer(modifier = Modifier.width(10.dp))
            }
            item { NewGroupButton(onAddNewGroup, Modifier) }
        }
    } else {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.Start),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        ) {
            groups.forEach {
                RYSelectionChip(
                    modifier = Modifier,
                    content = it.name,
                    selected = it.id == selectedGroupId,
                ) {
                    onGroupClick(it.id)
                }
            }
            NewGroupButton(onAddNewGroup, Modifier.align(Alignment.CenterVertically))
        }
    }
}

@Composable
private fun NewGroupButton(onAddNewGroup: () -> Unit, modifier: Modifier) {
    Box(
        modifier =
            modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { onAddNewGroup() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            modifier = Modifier.size(20.dp),
            imageVector = Icons.Outlined.Add,
            contentDescription = stringResource(R.string.create_new_group),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Ask only for an explicit opt-in. A denied request never flips the saved switch. */
@Composable
internal fun rememberNotificationChange(enabling: Boolean, onChange: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val manager = NotificationManagerCompat.from(context)
    val blocked = stringResource(R.string.feed_alerts_blocked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (enabling) {
            if (granted && manager.areNotificationsEnabled()) onChange()
            else context.showToast(blocked)
        }
    }
    return {
        when {
            !enabling || manager.areNotificationsEnabled() -> onChange()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> context.showToast(blocked)
        }
    }
}

/** The subscription sheet and both readers use the same options and ordering. */
@Composable
internal fun ReadingSourceChoices(
    selected: SubscriptionChoice?,
    supportsServer: Boolean,
    includeBrowser: Boolean,
    onChoose: (SubscriptionChoice) -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        for (choice in SubscriptionChoice.entries) {
            if (choice == SubscriptionChoice.SERVER && !supportsServer) continue
            if (choice == SubscriptionChoice.BROWSER && !includeBrowser) continue
            val (label, hint) = when (choice) {
                SubscriptionChoice.SERVER -> R.string.reader_display_mode_server to R.string.source_server_hint
                SubscriptionChoice.ORIGINAL -> R.string.reader_display_mode_original to
                    if (supportsServer) R.string.source_original_hint else R.string.source_local_hint
                SubscriptionChoice.FULL -> R.string.reader_display_mode_local to R.string.source_full_hint
                SubscriptionChoice.BROWSER -> R.string.open_in_browser to R.string.source_browser_hint
            }
            val chosen = selected == choice
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .testTag("source_" + choice.name.lowercase())
                    .selectable(chosen, role = Role.RadioButton, onClick = { onChoose(choice) })
                    .padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(20.dp).border(2.dp, ink, CircleShape), contentAlignment = Alignment.Center) {
                    if (chosen) Box(Modifier.size(10.dp).background(ink, CircleShape))
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(label), color = ink, style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium)
                    Text(stringResource(hint), color = ink, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
