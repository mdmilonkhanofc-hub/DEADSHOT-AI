package com.deadshot.ai.core.plugins

enum class PluginCategory(val displayName: String) {
    GOOGLE_WORKSPACE("Google Workspace"),
    MICROSOFT_365("Microsoft 365"),
    MESSAGING("Messaging"),
    MEETINGS("Meetings"),
    PRODUCTIVITY("Productivity"),
    PROJECT_MANAGEMENT("Project management"),
    FILE_STORAGE("File storage"),
    DEVELOPMENT("Development"),
    CLOUD("Cloud platforms"),
    DESIGN("Design"),
    MEDIA("Media"),
    AUTOMATION("Automation"),
    SMART_HOME("Smart home"),
    BUSINESS("CRM and business"),
    COMMERCE("E-commerce"),
    FINANCE("Finance and payments"),
    AI_PROVIDERS("AI providers"),
    LOCAL_SERVICES("Local services")
}

enum class PluginAvailability(val displayLabel: String) {
    CONNECTABLE("Available"),
    ADAPTER_PENDING("Integration pending"),
    OFFICIAL_AUTH_REQUIRED("Official authorization adapter required")
}

data class MarketplacePlugin(
    val id: String,
    val name: String,
    val category: PluginCategory,
    val description: String,
    val availability: PluginAvailability,
    val capabilities: List<String>
)

/**
 * User-facing app catalogue. A listing is not a claim that an adapter is live:
 * only CONNECTABLE entries may expose an authorization action in the UI.
 */
object PluginMarketplaceCatalog {
    val entries: List<MarketplacePlugin> = listOf(
        MarketplacePlugin("youtube", "YouTube", PluginCategory.MEDIA,
            "Channel inspection, analytics and owner-approved publishing.",
            PluginAvailability.CONNECTABLE, listOf("Channel", "Analytics", "Publishing")),
        MarketplacePlugin("gmail", "Gmail", PluginCategory.GOOGLE_WORKSPACE,
            "Email search, drafts, sending and inbox organization.",
            PluginAvailability.ADAPTER_PENDING, listOf("Email", "Search", "Drafts")),
        MarketplacePlugin("google-calendar", "Google Calendar", PluginCategory.GOOGLE_WORKSPACE,
            "Calendar search, availability and event management.",
            PluginAvailability.ADAPTER_PENDING, listOf("Events", "Availability")),
        MarketplacePlugin("google-drive", "Google Drive", PluginCategory.GOOGLE_WORKSPACE,
            "Search, read and organize cloud files.",
            PluginAvailability.ADAPTER_PENDING, listOf("Files", "Search")),
        MarketplacePlugin("microsoft-365", "Microsoft 365", PluginCategory.MICROSOFT_365,
            "Outlook, OneDrive, Teams and Office workflows.",
            PluginAvailability.ADAPTER_PENDING, listOf("Mail", "Files", "Meetings")),
        MarketplacePlugin("telegram", "Telegram", PluginCategory.MESSAGING,
            "Authorized messaging and conversation workflows.",
            PluginAvailability.ADAPTER_PENDING, listOf("Messages")),
        MarketplacePlugin("slack", "Slack", PluginCategory.MESSAGING,
            "Workspace messages, search and channel actions.",
            PluginAvailability.ADAPTER_PENDING, listOf("Messages", "Search")),
        MarketplacePlugin("discord", "Discord", PluginCategory.MESSAGING,
            "Authorized server and messaging workflows.",
            PluginAvailability.ADAPTER_PENDING, listOf("Messages")),
        MarketplacePlugin("whatsapp-business", "WhatsApp Business", PluginCategory.MESSAGING,
            "Business messaging through approved Meta APIs.",
            PluginAvailability.OFFICIAL_AUTH_REQUIRED, listOf("Business messages")),
        MarketplacePlugin("zoom", "Zoom", PluginCategory.MEETINGS,
            "Meeting scheduling and authorized meeting operations.",
            PluginAvailability.ADAPTER_PENDING, listOf("Meetings")),
        MarketplacePlugin("notion", "Notion", PluginCategory.PRODUCTIVITY,
            "Search and manage workspace pages and databases.",
            PluginAvailability.ADAPTER_PENDING, listOf("Pages", "Databases")),
        MarketplacePlugin("trello", "Trello", PluginCategory.PROJECT_MANAGEMENT,
            "Boards, lists, cards and task workflows.",
            PluginAvailability.ADAPTER_PENDING, listOf("Boards", "Tasks")),
        MarketplacePlugin("asana", "Asana", PluginCategory.PROJECT_MANAGEMENT,
            "Projects, tasks and work tracking.",
            PluginAvailability.ADAPTER_PENDING, listOf("Projects", "Tasks")),
        MarketplacePlugin("todoist", "Todoist", PluginCategory.PRODUCTIVITY,
            "Personal tasks, projects and due dates.",
            PluginAvailability.ADAPTER_PENDING, listOf("Tasks")),
        MarketplacePlugin("github", "GitHub", PluginCategory.DEVELOPMENT,
            "Repositories, issues, pull requests and code workflows.",
            PluginAvailability.OFFICIAL_AUTH_REQUIRED, listOf("Repositories", "Issues", "Pull requests")),
        MarketplacePlugin("gitlab", "GitLab", PluginCategory.DEVELOPMENT,
            "Projects, merge requests and CI workflows.",
            PluginAvailability.ADAPTER_PENDING, listOf("Projects", "Merge requests")),
        MarketplacePlugin("dropbox", "Dropbox", PluginCategory.FILE_STORAGE,
            "Cloud file search and management.",
            PluginAvailability.ADAPTER_PENDING, listOf("Files")),
        MarketplacePlugin("nextcloud", "Nextcloud", PluginCategory.FILE_STORAGE,
            "Files, calendars and supported self-hosted services.",
            PluginAvailability.OFFICIAL_AUTH_REQUIRED, listOf("Files", "Calendar")),
        MarketplacePlugin("vercel", "Vercel", PluginCategory.CLOUD,
            "Projects, deployments and runtime diagnostics.",
            PluginAvailability.ADAPTER_PENDING, listOf("Deployments", "Logs")),
        MarketplacePlugin("cloudflare", "Cloudflare", PluginCategory.CLOUD,
            "DNS, zones and approved platform operations.",
            PluginAvailability.ADAPTER_PENDING, listOf("DNS", "Zones")),
        MarketplacePlugin("figma", "Figma", PluginCategory.DESIGN,
            "Design files, components and collaboration context.",
            PluginAvailability.ADAPTER_PENDING, listOf("Design files")),
        MarketplacePlugin("canva", "Canva", PluginCategory.DESIGN,
            "Design creation and asset workflows.",
            PluginAvailability.ADAPTER_PENDING, listOf("Designs")),
        MarketplacePlugin("spotify", "Spotify", PluginCategory.MEDIA,
            "Music library and playback-control integrations.",
            PluginAvailability.ADAPTER_PENDING, listOf("Library", "Playback")),
        MarketplacePlugin("n8n", "n8n", PluginCategory.AUTOMATION,
            "Owner-authorized workflow automation.",
            PluginAvailability.OFFICIAL_AUTH_REQUIRED, listOf("Workflows")),
        MarketplacePlugin("zapier", "Zapier", PluginCategory.AUTOMATION,
            "Approved cross-service automation.",
            PluginAvailability.ADAPTER_PENDING, listOf("Automations")),
        MarketplacePlugin("home-assistant", "Home Assistant", PluginCategory.SMART_HOME,
            "Authorized local smart-home control.",
            PluginAvailability.OFFICIAL_AUTH_REQUIRED, listOf("Devices", "Scenes")),
        MarketplacePlugin("hubspot", "HubSpot", PluginCategory.BUSINESS,
            "CRM contacts, companies and sales workflows.",
            PluginAvailability.ADAPTER_PENDING, listOf("CRM")),
        MarketplacePlugin("shopify", "Shopify", PluginCategory.COMMERCE,
            "Store catalogue and approved commerce operations.",
            PluginAvailability.ADAPTER_PENDING, listOf("Products", "Orders")),
        MarketplacePlugin("stripe", "Stripe", PluginCategory.FINANCE,
            "Read-only business payment insights where authorized.",
            PluginAvailability.OFFICIAL_AUTH_REQUIRED, listOf("Payments", "Reports")),
        MarketplacePlugin("openai", "OpenAI", PluginCategory.AI_PROVIDERS,
            "Model provider and supported API capabilities.",
            PluginAvailability.ADAPTER_PENDING, listOf("Models", "Inference")),
        MarketplacePlugin("gemini", "Gemini", PluginCategory.AI_PROVIDERS,
            "Google AI model provider integration.",
            PluginAvailability.ADAPTER_PENDING, listOf("Models", "Inference")),
        MarketplacePlugin("anthropic", "Anthropic", PluginCategory.AI_PROVIDERS,
            "Claude model provider integration.",
            PluginAvailability.ADAPTER_PENDING, listOf("Models", "Inference")),
        MarketplacePlugin("openrouter", "OpenRouter", PluginCategory.AI_PROVIDERS,
            "Account-scoped model catalogue and routing.",
            PluginAvailability.ADAPTER_PENDING, listOf("Models", "Routing")),
        MarketplacePlugin("android-files", "Android Files", PluginCategory.LOCAL_SERVICES,
            "Android document picker and local file actions.",
            PluginAvailability.ADAPTER_PENDING, listOf("Files", "Share"))

        ,MarketplacePlugin("google-docs", "Google Docs", PluginCategory.GOOGLE_WORKSPACE,
            "Create, search and manage Google documents.",
            PluginAvailability.ADAPTER_PENDING, listOf("Documents", "Editing"))
        ,MarketplacePlugin("google-sheets", "Google Sheets", PluginCategory.GOOGLE_WORKSPACE,
            "Read and manage spreadsheets.",
            PluginAvailability.ADAPTER_PENDING, listOf("Spreadsheets", "Data"))
        ,MarketplacePlugin("google-keep", "Google Keep", PluginCategory.GOOGLE_WORKSPACE,
            "Search and manage notes and lists.",
            PluginAvailability.ADAPTER_PENDING, listOf("Notes", "Lists"))
        ,MarketplacePlugin("google-tasks", "Google Tasks", PluginCategory.GOOGLE_WORKSPACE,
            "Manage tasks and due dates.",
            PluginAvailability.ADAPTER_PENDING, listOf("Tasks"))
        ,MarketplacePlugin("google-meet", "Google Meet", PluginCategory.MEETINGS,
            "Meeting links and supported meeting operations.",
            PluginAvailability.ADAPTER_PENDING, listOf("Meetings"))
        ,MarketplacePlugin("outlook", "Outlook", PluginCategory.MICROSOFT_365,
            "Email, calendar and contacts through approved Microsoft APIs.",
            PluginAvailability.ADAPTER_PENDING, listOf("Email", "Calendar"))
        ,MarketplacePlugin("onedrive", "OneDrive", PluginCategory.MICROSOFT_365,
            "Search and manage Microsoft cloud files.",
            PluginAvailability.ADAPTER_PENDING, listOf("Files"))
        ,MarketplacePlugin("microsoft-teams", "Microsoft Teams", PluginCategory.MICROSOFT_365,
            "Teams messages, meetings and collaboration.",
            PluginAvailability.ADAPTER_PENDING, listOf("Messages", "Meetings"))
        ,MarketplacePlugin("word", "Microsoft Word", PluginCategory.MICROSOFT_365,
            "Create and manage Word documents.",
            PluginAvailability.ADAPTER_PENDING, listOf("Documents"))
        ,MarketplacePlugin("excel", "Microsoft Excel", PluginCategory.MICROSOFT_365,
            "Read and manage Excel workbooks.",
            PluginAvailability.ADAPTER_PENDING, listOf("Spreadsheets"))
        ,MarketplacePlugin("powerpoint", "Microsoft PowerPoint", PluginCategory.MICROSOFT_365,
            "Create and manage presentations.",
            PluginAvailability.ADAPTER_PENDING, listOf("Presentations"))
        ,MarketplacePlugin("microsoft-todo", "Microsoft To Do", PluginCategory.MICROSOFT_365,
            "Tasks, lists and reminders.",
            PluginAvailability.ADAPTER_PENDING, listOf("Tasks"))
        ,MarketplacePlugin("sharepoint", "SharePoint", PluginCategory.MICROSOFT_365,
            "Approved site, list and document library operations.",
            PluginAvailability.ADAPTER_PENDING, listOf("Sites", "Files"))
        ,MarketplacePlugin("clickup", "ClickUp", PluginCategory.PRODUCTIVITY,
            "Tasks, docs and project workflows.",
            PluginAvailability.ADAPTER_PENDING, listOf("Tasks", "Projects"))
        ,MarketplacePlugin("ticktick", "TickTick", PluginCategory.PRODUCTIVITY,
            "Tasks, habits and reminders.",
            PluginAvailability.ADAPTER_PENDING, listOf("Tasks", "Reminders"))
        ,MarketplacePlugin("monday", "Monday.com", PluginCategory.PROJECT_MANAGEMENT,
            "Boards, projects and work management.",
            PluginAvailability.ADAPTER_PENDING, listOf("Boards", "Projects"))
        ,MarketplacePlugin("linear", "Linear", PluginCategory.PROJECT_MANAGEMENT,
            "Issues, projects and engineering workflows.",
            PluginAvailability.ADAPTER_PENDING, listOf("Issues", "Projects"))
        ,MarketplacePlugin("bitbucket", "Bitbucket", PluginCategory.DEVELOPMENT,
            "Repositories, pull requests and pipelines.",
            PluginAvailability.ADAPTER_PENDING, listOf("Repositories", "Pull requests"))
        ,MarketplacePlugin("netlify", "Netlify", PluginCategory.CLOUD,
            "Sites, deployments and build diagnostics.",
            PluginAvailability.ADAPTER_PENDING, listOf("Deployments", "Logs"))
        ,MarketplacePlugin("box", "Box", PluginCategory.FILE_STORAGE,
            "Enterprise cloud content search and management.",
            PluginAvailability.ADAPTER_PENDING, listOf("Files", "Search"))
        ,MarketplacePlugin("make", "Make", PluginCategory.AUTOMATION,
            "Owner-authorized visual workflow automation.",
            PluginAvailability.ADAPTER_PENDING, listOf("Automations"))
        ,MarketplacePlugin("ifttt", "IFTTT", PluginCategory.AUTOMATION,
            "Approved applets and cross-service automation.",
            PluginAvailability.ADAPTER_PENDING, listOf("Automations"))
        ,MarketplacePlugin("together-ai", "Together AI", PluginCategory.AI_PROVIDERS,
            "Hosted model inference and model catalogue.",
            PluginAvailability.ADAPTER_PENDING, listOf("Models", "Inference"))
        ,MarketplacePlugin("anthropic-claude", "Claude", PluginCategory.AI_PROVIDERS,
            "Anthropic model provider capabilities.",
            PluginAvailability.ADAPTER_PENDING, listOf("Models", "Inference"))
    )

    fun search(query: String = "", category: PluginCategory? = null): List<MarketplacePlugin> {
        val normalized = query.trim().lowercase()
        return entries.filter { plugin ->
            (category == null || plugin.category == category) &&
                (normalized.isBlank() ||
                    plugin.name.lowercase().contains(normalized) ||
                    plugin.category.displayName.lowercase().contains(normalized) ||
                    plugin.description.lowercase().contains(normalized) ||
                    plugin.capabilities.any { it.lowercase().contains(normalized) })
        }.sortedWith(
            compareBy<MarketplacePlugin> { it.availability != PluginAvailability.CONNECTABLE }
                .thenBy { it.category.displayName }
                .thenBy { it.name }
        )
    }

    fun find(id: String): MarketplacePlugin? = entries.firstOrNull { it.id == id }
}
