package me.ash.reader.ui.page.startup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ireward.htmlcompose.HtmlText
import kotlinx.coroutines.launch
import me.ash.reader.R
import me.ash.reader.ui.component.base.RYDialog
import me.ash.reader.ui.ext.DataStoreKey
import me.ash.reader.ui.ext.dataStore
import me.ash.reader.ui.ext.put

@Composable
fun StartupPage(
    onNavigateToFeeds: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tosVisible by remember { mutableStateOf(false) }

    var saveFailed by remember { mutableStateOf(false) }
    var accepting by remember { mutableStateOf(false) }
    fun accept() {
        if (accepting) return
        accepting = true
        // Finish saving before leaving the composition that owns this scope.
        scope.launch {
            try {
                context.dataStore.put(DataStoreKey.isFirstLaunch, false)
                onNavigateToFeeds()
            } catch (_: java.io.IOException) {
                accepting = false
                saveFailed = true
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val ink = Color.Black
            Box(Modifier.fillMaxWidth().height(3.dp).background(ink))
            Text(stringResource(R.string.inkread_brand), color = ink,
                fontSize = 46.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif,
                modifier = Modifier.padding(vertical = 10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(ink))
            Text(stringResource(R.string.welcome), color = ink, fontSize = 23.sp, fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 10.dp))
            Text(stringResource(R.string.tos_tips), color = ink, fontSize = 17.sp, lineHeight = 25.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp))
            if (saveFailed) Text(stringResource(R.string.reader_setup_failed), color = ink,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
            val action = Modifier.fillMaxWidth().heightIn(min = 54.dp)
            Box(action.border(1.dp, ink).clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                role = Role.Button, onClick = { tosVisible = true }).padding(12.dp), contentAlignment = Alignment.Center) {
                HtmlText(text = stringResource(R.string.browse_tos_tips),
                    style = MaterialTheme.typography.bodyLarge.copy(color = ink, textAlign = TextAlign.Center))
            }
            Spacer(Modifier.height(12.dp))
            Box(action.background(ink).clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                role = Role.Button, enabled = !accepting, onClick = ::accept).padding(12.dp),
                contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.agree), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }

    RYDialog(
        visible = tosVisible,
        onDismissRequest = { tosVisible = false },
        icon = {
            Icon(
                imageVector = Icons.Rounded.Balance,
                contentDescription = stringResource(R.string.change_log),
            )
        },
        title = { Text(text = stringResource(R.string.terms_of_service)) },
        text = {
            SelectionContainer {
                HtmlText(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    text = stringResource(R.string.tos_content),
                    style =
                        MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !accepting,
                onClick = { tosVisible = false; accept() }
            ) {
                Text(text = stringResource(R.string.agree))
            }
        },
        dismissButton = {
            TextButton(onClick = { tosVisible = false }) {
                Text(text = stringResource(R.string.cancel))
            }
        },
    )
}
