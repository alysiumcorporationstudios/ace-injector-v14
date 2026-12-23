package vpn.aceinjector.pro.by.toxicdeemodder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceUiState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceViewModel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceChip
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceEmptyState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceInlineBannerCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceScreenHeader
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceAvatarPalette
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.LocalAceColors

@Composable
fun CommunityScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onOpenAccount: () -> Unit
) {
    val ace = LocalAceColors.current
    val categories = listOf("" to "All", "feedback" to "Feedback", "request" to "Requests", "bug" to "Bugs", "idea" to "Ideas")
    var showCompose by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (state.communityPosts.isEmpty() && state.supabaseConfigured) {
            viewModel.refreshCommunity()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (!state.account.isAuthenticated) {
                        viewModel.emitToast("Sign in first to post in the community")
                        onOpenAccount()
                    } else {
                        showCompose = true
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("community_compose_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "New post")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AceScreenHeader(
                title = "Community",
                subtitle = "Feedback, requests & bug reports",
                trailing = {
                    IconButton(
                        onClick = { viewModel.refreshCommunity() },
                        modifier = Modifier.testTag("community_refresh_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh feed")
                    }
                }
            )

            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { (key, label) ->
                    FilterChip(
                        selected = state.communityCategory == key,
                        onClick = { viewModel.refreshCommunity(key) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("community_filter_${key.ifBlank { "all" }}")
                    )
                }
            }

            if (state.communityLoading && state.communityPosts.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (state.communityPosts.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AceEmptyState(
                        icon = Icons.Filled.Forum,
                        title = "No community posts yet",
                        body = if (state.supabaseConfigured) {
                            "Be the first to share feedback, report a bug, or suggest a feature."
                        } else {
                            "Configure SUPABASE_URL and SUPABASE_KEY in Secrets to load the live community feed."
                        },
                        action = {
                            Button(onClick = { viewModel.refreshCommunity() }) {
                                Text("Reload")
                            }
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(state.communityPosts, key = { _, p -> p.id }) { idx, post ->
                        LaunchedEffect(post.id) {
                            viewModel.recordCommunityView(post.id)
                        }
                        val avatarColor = AceAvatarPalette[(post.username.hashCode().let { if (it < 0) -it else it }) % AceAvatarPalette.size]
                        val engagementTotal = post.helpfulCount + post.notHelpfulCount + (if (post.adminReply.isNotBlank()) 1 else 0)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AceCard(modifier = Modifier.testTag("community_post_card")) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(avatarColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        post.username.firstOrNull()?.uppercase() ?: "A",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(post.username.ifBlank { "Member" }, style = MaterialTheme.typography.titleSmall)
                                        if (post.isPremiumAuthor) {
                                            AceChip(label = "PRO", color = AceGold)
                                        }
                                    }
                                    Text(
                                        post.createdAt.take(10),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AceChip(
                                    label = post.category.uppercase(),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (post.status.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                val statusColor = when (post.status.lowercase()) {
                                    "done", "shipped" -> ace.success
                                    "planned" -> MaterialTheme.colorScheme.primary
                                    "declined" -> ace.danger
                                    else -> ace.warning
                                }
                                AceChip(label = post.status.uppercase(), color = statusColor)
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                post.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (post.adminReply.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .padding(10.dp)
                                ) {
                                    Column {
                                        Text(
                                            "Developer reply",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            post.adminReply,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = { viewModel.voteCommunity(post.id, 1) },
                                        modifier = Modifier.testTag("vote_helpful_button")
                                    ) {
                                        Icon(
                                            Icons.Filled.ThumbUp,
                                            contentDescription = "Helpful",
                                            tint = if (post.myVote == 1) ace.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("${post.helpfulCount}")
                                    }
                                    TextButton(
                                        onClick = { viewModel.voteCommunity(post.id, -1) },
                                        modifier = Modifier.testTag("vote_unhelpful_button")
                                    ) {
                                        Icon(
                                            Icons.Filled.ThumbDown,
                                            contentDescription = "Not helpful",
                                            tint = if (post.myVote == -1) ace.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("${post.notHelpfulCount}")
                                    }
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Visibility,
                                            contentDescription = "Views",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "${post.viewsCount}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (post.adminReply.isNotBlank() || engagementTotal > 0) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.ChatBubbleOutline,
                                                contentDescription = "Engagement",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = "$engagementTotal",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (!state.account.isPremium && (idx == 1 || (idx > 1 && (idx - 1) % 4 == 0))) {
                            AceInlineBannerCard(
                                isPremium = state.account.isPremium,
                                adsInitialized = state.adState.initialized
                            )
                        }
                        }
                    }
                }
            }
        }
    }

    if (showCompose) {
        var cat by remember { mutableStateOf("feedback") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCompose = false },
            title = { Text("Share with ACE Community") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("feedback", "request", "bug", "idea").forEach { key ->
                            FilterChip(
                                selected = cat == key,
                                onClick = { cat = key },
                                label = { Text(key.replaceFirstChar(Char::uppercase)) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text("Message") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth().testTag("community_compose_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (body.trim().length < 4) {
                            viewModel.emitToast("Write a short message first")
                        } else {
                            viewModel.postCommunity(cat, body.trim())
                            showCompose = false
                        }
                    },
                    modifier = Modifier.testTag("community_post_submit_button")
                ) {
                    Text("Post")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCompose = false }) { Text("Cancel") }
            }
        )
    }
}
