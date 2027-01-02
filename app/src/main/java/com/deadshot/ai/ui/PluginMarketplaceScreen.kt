package com.deadshot.ai.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deadshot.ai.di.AppContainer

/**
 * The only user-facing integration marketplace. Connect is enabled solely
 * for plugins backed by a real authorization adapter in this build.
 */
private data class MarketplacePluginEntry(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val capabilities: String,
    val isConnectable: Boolean = false
)

private val marketplaceCatalog = listOf(
    MarketplacePluginEntry("youtube", "YouTube", "Media", "Connect a Google account to inspect authorized YouTube channel and video metadata.", "Read-only channel/video metadata. Write scopes require separate owner consent.", true),
    MarketplacePluginEntry("gmail", "Gmail", "Google Workspace", "Search, read, draft and organize email.", "Search, read and draft; sending requires explicit authorization."),
    MarketplacePluginEntry("google-calendar", "Google Calendar", "Google Workspace", "Events, schedules, availability and reminders.", "Read calendars, create events, update and RSVP."),
    MarketplacePluginEntry("google-drive", "Google Drive", "Google Workspace", "Find, read and organize cloud files.", "Search and access user-authorized Drive files."),
    MarketplacePluginEntry("google-docs", "Google Docs", "Google Workspace", "Document search, creation and editing.", "Read and update authorized documents."),
    MarketplacePluginEntry("google-sheets", "Google Sheets", "Google Workspace", "Spreadsheet data, formulas and reports.", "Read ranges, update cells and create sheets."),
    MarketplacePluginEntry("google-slides", "Google Slides", "Google Workspace", "Presentation search and editing.", "Read and update authorized presentations."),
    MarketplacePluginEntry("google-keep", "Google Keep", "Google Workspace", "Notes and quick capture.", "Official account API capabilities only."),
    MarketplacePluginEntry("google-tasks", "Google Tasks", "Google Workspace", "Personal task lists and reminders.", "Create, update and complete tasks."),
    MarketplacePluginEntry("outlook", "Outlook", "Microsoft 365", "Email, calendar and contact workflows.", "Scoped Microsoft Graph actions."),
    MarketplacePluginEntry("onedrive", "OneDrive", "Microsoft 365", "Cloud files and sharing.", "Search and manage authorized files."),
    MarketplacePluginEntry("teams", "Microsoft Teams", "Microsoft 365", "Messages, meetings and team collaboration.", "Supported Microsoft Graph actions."),
    MarketplacePluginEntry("sharepoint", "SharePoint", "Microsoft 365", "Team sites and document libraries.", "Search and manage authorized sites."),
    MarketplacePluginEntry("telegram", "Telegram", "Communication", "Telegram bot and supported messaging workflows.", "Official bot/API capabilities only."),
    MarketplacePluginEntry("whatsapp-business", "WhatsApp Business", "Communication", "Business messaging workflows.", "Official WhatsApp Business Cloud API only."),
    MarketplacePluginEntry("slack", "Slack", "Communication", "Workspace messages, channels and search.", "Read and send with scoped permissions."),
    MarketplacePluginEntry("discord", "Discord", "Communication", "Servers, channels and bot workflows.", "Bot-authorized actions only."),
    MarketplacePluginEntry("google-chat", "Google Chat", "Communication", "Spaces and business messages.", "Authorized Google Chat API actions."),
    MarketplacePluginEntry("zoom", "Zoom", "Meetings", "Meetings and meeting metadata.", "Authorized Zoom API actions."),
    MarketplacePluginEntry("notion", "Notion", "Productivity", "Knowledge base, notes and databases.", "Search, read and update authorized pages."),
    MarketplacePluginEntry("todoist", "Todoist", "Productivity", "Tasks, projects and reminders.", "Create, complete and organize tasks."),
    MarketplacePluginEntry("ticktick", "TickTick", "Productivity", "Tasks, habits and reminders.", "Supported account API actions."),
    MarketplacePluginEntry("trello", "Trello", "Project Management", "Boards, lists and cards.", "Create and manage authorized boards and cards."),
    MarketplacePluginEntry("asana", "Asana", "Project Management", "Projects, tasks and team workflows.", "Read and update authorized projects."),
    MarketplacePluginEntry("clickup", "ClickUp", "Project Management", "Tasks, docs and project tracking.", "Manage authorized workspace objects."),
    MarketplacePluginEntry("jira", "Jira", "Project Management", "Issues, projects and sprint workflows.", "Search and update authorized issues."),
    MarketplacePluginEntry("linear", "Linear", "Project Management", "Issues, projects and cycles.", "Search and manage authorized issues."),
    MarketplacePluginEntry("dropbox", "Dropbox", "Storage", "Cloud files and shared folders.", "Search and manage authorized files."),
    MarketplacePluginEntry("box", "Box", "Storage", "Enterprise file storage.", "Search and manage authorized files."),
    MarketplacePluginEntry("nextcloud", "Nextcloud", "Storage", "Self-hosted files and collaboration.", "Official account integration where supported."),
    MarketplacePluginEntry("github", "GitHub", "Developer Tools", "Repositories, issues, pull requests and code review.", "Official OAuth/GitHub App authorization; no personal-token paste."),
    MarketplacePluginEntry("gitlab", "GitLab", "Developer Tools", "Repositories, merge requests and CI.", "Official OAuth authorization."),
    MarketplacePluginEntry("bitbucket", "Bitbucket", "Developer Tools", "Repositories and pull requests.", "Official OAuth authorization."),
    MarketplacePluginEntry("vercel", "Vercel", "Developer Tools", "Deployments, logs and project controls.", "Authorized Vercel API actions."),
    MarketplacePluginEntry("cloudflare", "Cloudflare", "Developer Tools", "DNS, Workers and platform analytics.", "Scoped Cloudflare permissions."),
    MarketplacePluginEntry("sentry", "Sentry", "Developer Tools", "Errors, issues and monitoring.", "Read and manage authorized projects."),
    MarketplacePluginEntry("figma", "Figma", "Design", "Design files and collaboration.", "Supported Figma API actions."),
    MarketplacePluginEntry("canva", "Canva", "Design", "Design creation and content workflows.", "Official Canva Connect API."),
    MarketplacePluginEntry("spotify", "Spotify", "Media", "Playback and playlist workflows.", "Supported Spotify account scopes."),
    MarketplacePluginEntry("n8n", "n8n", "Automation", "Workflow automation.", "Supported official account integrations."),
    MarketplacePluginEntry("zapier", "Zapier", "Automation", "Cross-app automation.", "Supported Zapier workflows."),
    MarketplacePluginEntry("make", "Make", "Automation", "Visual workflow automation.", "Supported Make API workflows."),
    MarketplacePluginEntry("home-assistant", "Home Assistant", "Smart Home", "Local smart-home control.", "Secure user-authorized connection."),
    MarketplacePluginEntry("hubspot", "HubSpot", "Business", "CRM contacts, companies and deals.", "Scoped HubSpot CRM access."),
    MarketplacePluginEntry("salesforce", "Salesforce", "Business", "CRM records and workflows.", "Authorized Salesforce API access."),
    MarketplacePluginEntry("shopify", "Shopify", "Business", "Store, products and order workflows.", "Authorized Shopify Admin API actions."),
    MarketplacePluginEntry("openai", "OpenAI", "AI Providers", "Model access and AI services.", "Provider credentials remain in Model Provider settings."),
    MarketplacePluginEntry("anthropic", "Anthropic", "AI Providers", "Claude model access.", "Provider credentials remain in Model Provider settings."),
    MarketplacePluginEntry("gemini", "Google Gemini", "AI Providers", "Gemini model access.", "Provider credentials remain in Model Provider settings."),
    MarketplacePluginEntry("groq", "Groq", "AI Providers", "Fast model inference.", "Provider credentials remain in Model Provider settings."),
    MarketplacePluginEntry("openrouter", "OpenRouter", "AI Providers", "Unified model routing.", "Provider credentials remain in Model Provider settings.")
)

private fun Context.findMarketplaceHostActivity(): Activity? {
    var current = this
    while (true) {
        when (current) {
            is Activity -> return current
            is ContextWrapper -> current = current.baseContext
            else -> return null
        }
    }
}

@Composable
fun PluginMarketplaceScreen(
    container: AppContainer,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val session = container.youtubeOAuthSession
    val youtubeConnected by session.connectedState
    val youtubeStatus by session.statusState
    val grantedScopes by session.scopesState
    var search by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val authorizationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val activity = context.findMarketplaceHostActivity()
        val completed = activity != null && session.completeAuthorization(activity, result.data)
        statusMessage = if (completed) {
            "YouTube connected. Authorized channel tools are available."
        } else {
            session.statusState.value
        }
    }

    val categories = remember {
        listOf("All") + marketplaceCatalog.map { it.category }.distinct().sorted()
    }
    val visiblePlugins = remember(search, selectedCategory) {
        marketplaceCatalog.filter { entry ->
            (selectedCategory == "All" || entry.category == selectedCategory) &&
                (search.isBlank() ||
                    entry.name.contains(search.trim(), ignoreCase = true) ||
                    entry.category.contains(search.trim(), ignoreCase = true) ||
                    entry.description.contains(search.trim(), ignoreCase = true))
        }
    }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Plugin Marketplace", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "এক জায়গা থেকেই আপনার দৈনন্দিন অ্যাপ ও সার্ভিস খুঁজুন এবং অনুমোদিত account সংযুক্ত করুন।",
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedTextField(
            value = search,
            onValueChange = { search = it.take(120) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search apps and services") }
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            categories.forEach { item ->
                FilterChip(
                    selected = selectedCategory == item,
                    onClick = { selectedCategory = item },
                    label = { Text(item) }
                )
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Connected accounts", fontWeight = FontWeight.SemiBold)
                Text(
                    if (youtubeConnected) "YouTube · Connected" else "No account connected yet.",
                    color = if (youtubeConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (youtubeConnected) {
                    Text("Granted YouTube scopes: ${grantedScopes.size}", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        session.disconnectLocalSession()
                        statusMessage = "YouTube disconnected from this app session."
                    }) { Text("Disconnect YouTube") }
                }
                Text(youtubeStatus, style = MaterialTheme.typography.labelSmall)
                statusMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text("${visiblePlugins.size} services in catalogue", style = MaterialTheme.typography.labelMedium)
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(visiblePlugins, key = { it.id }) { entry ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.name, style = MaterialTheme.typography.titleMedium)
                                Text(entry.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                            Text(
                                when {
                                    entry.id == "youtube" && youtubeConnected -> "CONNECTED"
                                    entry.isConnectable -> "READY"
                                    else -> "NOT CONNECTED"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (entry.id == "youtube" && youtubeConnected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(entry.description, style = MaterialTheme.typography.bodySmall)
                        Text(entry.capabilities, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (entry.id == "youtube") {
                            if (youtubeConnected) {
                                OutlinedButton(onClick = {
                                    session.disconnectLocalSession()
                                    statusMessage = "YouTube disconnected."
                                }) { Text("Disconnect") }
                            } else {
                                Button(onClick = {
                                    val activity = context.findMarketplaceHostActivity()
                                    if (activity == null) {
                                        statusMessage = "Open DEADSHOT in the foreground before connecting."
                                    } else {
                                        runCatching { session.beginAuthorization(activity, authorizationLauncher) }
                                            .onFailure { statusMessage = it.message ?: "Google authorization could not start." }
                                    }
                                }) { Text("Connect") }
                            }
                        } else {
                            Text(
                                "এই integration-এর official authorization adapter এখনো এই build-এ সংযুক্ত হয়নি।",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
