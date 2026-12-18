package com.roamly.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.roamly.app.R
import com.roamly.app.model.Conversation
import com.roamly.app.ui.theme.RoamlyGradient
import com.roamly.app.util.AppLocale
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", AppLocale)
private val DayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", AppLocale)

private fun Instant.formatTime(): String = atZone(ZoneId.systemDefault()).format(TimeFormatter)

private fun Instant.formatShort(): String {
    val zoned = atZone(ZoneId.systemDefault())
    return if (zoned.toLocalDate() == LocalDate.now()) zoned.format(TimeFormatter) else zoned.format(DayFormatter)
}

/** Runs [action] now and then every [everyMs] while the screen is visible. */
@Composable
private fun PollWhileVisible(everyMs: Long, action: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                action()
                delay(everyMs)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(onBack: () -> Unit, viewModel: ChatViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val errorText = uiState.error?.let { stringResource(it) }

    var menuOpen by remember { mutableStateOf(false) }
    var reportOpen by remember { mutableStateOf(false) }
    var blockOpen by remember { mutableStateOf(false) }
    val noticeText = uiState.notice?.let { stringResource(it) }
    LaunchedEffect(uiState.blocked) { if (uiState.blocked) onBack() }
    LaunchedEffect(noticeText) {
        if (noticeText != null) {
            viewModel.onNoticeShown()
            snackbarHostState.showSnackbar(noticeText)
        }
    }

    PollWhileVisible(3_000) { viewModel.refresh() }
    LaunchedEffect(errorText) {
        if (errorText != null && uiState.messages.isNotEmpty()) {
            viewModel.onErrorShown()
            snackbarHostState.showSnackbar(errorText)
        }
    }
    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) listState.animateScrollToItem(uiState.messages.lastIndex)
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(uiState.partnerName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.chat_more))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_report)) },
                            onClick = { menuOpen = false; reportOpen = true },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.chat_block)) },
                            onClick = { menuOpen = false; blockOpen = true },
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = uiState.input,
                        onValueChange = viewModel::onInputChange,
                        placeholder = { Text(stringResource(R.string.chat_hint)) },
                        shape = RoundedCornerShape(24.dp),
                        maxLines = 4,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = viewModel::send,
                        enabled = uiState.input.isNotBlank() && !uiState.isSending,
                    ) {
                        if (uiState.isSending) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.chat_send), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        if (blockOpen) {
            AlertDialog(
                onDismissRequest = { blockOpen = false },
                title = { Text(stringResource(R.string.chat_block_title, uiState.partnerName)) },
                text = { Text(stringResource(R.string.chat_block_text)) },
                confirmButton = { TextButton(onClick = { blockOpen = false; viewModel.block() }) { Text(stringResource(R.string.chat_block)) } },
                dismissButton = { TextButton(onClick = { blockOpen = false }) { Text(stringResource(R.string.action_cancel)) } },
            )
        }
        if (reportOpen) {
            val reasons = listOf(
                "spam" to R.string.chat_reason_spam,
                "taciz" to R.string.chat_reason_abuse,
                "sahte" to R.string.chat_reason_fake,
                "uygunsuz" to R.string.chat_reason_inappropriate,
                "diger" to R.string.chat_reason_other,
            )
            AlertDialog(
                onDismissRequest = { reportOpen = false },
                title = { Text(stringResource(R.string.chat_report_title)) },
                text = {
                    Column {
                        reasons.forEach { (key, label) ->
                            TextButton(onClick = { reportOpen = false; viewModel.report(key) }) { Text(stringResource(label)) }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { reportOpen = false }) { Text(stringResource(R.string.action_cancel)) } },
            )
        }
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                uiState.isLoading -> com.roamly.app.ui.components.RoamlyLoader(Modifier.align(Alignment.Center))
                uiState.messages.isEmpty() -> Text(
                    stringResource(R.string.chat_empty, uiState.partnerName),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(uiState.messages, key = { it.id }) { m ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.fromMe) Arrangement.End else Arrangement.Start) {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 290.dp)
                                    .background(
                                        if (m.fromMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        RoundedCornerShape(
                                            topStart = 18.dp, topEnd = 18.dp,
                                            bottomStart = if (m.fromMe) 18.dp else 4.dp,
                                            bottomEnd = if (m.fromMe) 4.dp else 18.dp,
                                        ),
                                    )
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    m.body,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (m.fromMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    m.createdAt.formatTime(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = (if (m.fromMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.75f),
                                    modifier = Modifier.align(Alignment.End),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    onBack: () -> Unit,
    onOpenChat: (partnerId: String, partnerName: String) -> Unit,
    viewModel: ConversationsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    PollWhileVisible(5_000) { viewModel.refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.conversations_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                uiState.isLoading -> com.roamly.app.ui.components.RoamlyLoader(Modifier.align(Alignment.Center))
                uiState.conversations.isEmpty() -> Text(
                    stringResource(uiState.error ?: R.string.conversations_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(uiState.conversations, key = { it.partnerId }) { c ->
                        ConversationRow(c, onClick = { onOpenChat(c.partnerId, c.partnerName) })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationRow(c: Conversation, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(48.dp).background(RoamlyGradient, CircleShape), contentAlignment = Alignment.Center) {
            Text(c.partnerName.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(c.partnerName, style = MaterialTheme.typography.titleMedium)
            Text(
                (if (c.lastFromMe) stringResource(R.string.chat_you) + " " else "") + c.lastBody,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(c.lastAt.formatShort(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (c.unread > 0) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                    Text(
                        "${c.unread}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
