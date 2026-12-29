package com.deadshot.ai.ui

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.deadshot.ai.core.data.ChatMessage
import com.deadshot.ai.core.data.ChatRepository
import com.deadshot.ai.core.execution.ExecutionController
import com.deadshot.ai.core.motion.MotionEvent
import com.deadshot.ai.core.motion.MotionEventType
import com.deadshot.ai.core.motion.MotionRuntime
import com.deadshot.ai.core.motion.MotionState
import com.deadshot.ai.core.network.ConnectivityMonitor
import com.deadshot.ai.core.network.ConnectivityState
import com.deadshot.ai.core.security.ApiKeyVault
import com.deadshot.ai.di.AppContainer
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

private enum class Destination(val title: String) {
    CHAT("Chat"), HISTORY("History"), SETTINGS("Settings")
}

class ChatViewModel(
    private val chats: ChatRepository,
    private val execution: ExecutionController,
    connectivityMonitor: ConnectivityMonitor,
    private val motionRuntime: MotionRuntime
) : ViewModel() {
    val messages: StateFlow<List<ChatMessage>> = chats.observeRecent().stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )
    val connectivity = connectivityMonitor.state
    val motion = motionRuntime.state
    private val mutableBusy = MutableStateFlow(false)
    val busy = mutableBusy.asStateFlow()

    fun send(text: String) {
        val input = text.trim()
        if (input.isBlank() || busy.value) return
        viewModelScope.launch {
            mutableBusy.value = true
            val taskId = UUID.randomUUID().toString()
            try {
                chats.add("user", input, "chat")
                motionRuntime.dispatch(MotionEvent(taskId, 1, MotionEventType.REQUEST_RECEIVED))
                motionRuntime.dispatch(MotionEvent(taskId, 2, MotionEventType.ACTION_STARTED))
                val reply = execution.handle(input, connectivity.value)
                chats.add(
                    "assistant", reply.text,
                    if (reply.verified) "verified-local-execution" else "local-foundation"
                )
                if (reply.verified) {
                    motionRuntime.dispatch(MotionEvent(taskId, 3, MotionEventType.VERIFICATION_STARTED))
                    motionRuntime.dispatch(MotionEvent(taskId, 4, MotionEventType.VERIFICATION_PASSED))
                } else motionRuntime.dispatch(MotionEvent(taskId, 3, MotionEventType.RESET))
            } catch (_: Exception) {
                runCatching {
                    chats.add(
                        "assistant",
                        "কাজটি সম্পন্ন করা যায়নি। সফলতার দাবি করছি না; local storage ও permission পরীক্ষা করুন।",
                        "execution-error"
                    )
                }
                motionRuntime.dispatch(MotionEvent(taskId, 3, MotionEventType.FAILED))
            } finally {
                mutableBusy.value = false
            }
        }
    }
}

data class ProviderEntry(val id: String, val title: String, val note: String)
data class ProviderUiState(
    val saved: Set<String> = emptySet(),
    val busyId: String? = null,
    val message: String? = null
)

class ProviderSettingsViewModel(private val vault: ApiKeyVault) : ViewModel() {
    val catalog = listOf(
        ProviderEntry("gemini", "Google Gemini", "Provider adapter ও live quota handshake এখনো যুক্ত হয়নি।"),
        ProviderEntry("groq", "Groq", "Provider adapter ও Bangladesh account eligibility এখনো যাচাই হয়নি।"),
        ProviderEntry("openrouter", "OpenRouter", "Free-only model routing ও paid-fallback guard এখনো যুক্ত হয়নি।")
    )
    private val mutableState = MutableStateFlow(ProviderUiState())
    val state = mutableState.asStateFlow()
    init { refresh() }

    fun refresh() {
        viewModelScope.launch {
            runCatching { vault.listProviderIds() }
                .onSuccess { mutableState.value = mutableState.value.copy(saved = it) }
                .onFailure { mutableState.value = mutableState.value.copy(message = "Secure vault পড়া যায়নি।") }
        }
    }

    fun save(id: String, key: String) {
        if (key.isBlank()) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busyId = id, message = null)
            runCatching { vault.put(id, key) }
                .onSuccess {
                    mutableState.value = ProviderUiState(
                        saved = runCatching { vault.listProviderIds() }.getOrDefault(emptySet()),
                        message = "API key encrypted local vault-এ রাখা হয়েছে; provider connection এখনো test করা হয়নি।"
                    )
                }
                .onFailure { mutableState.value = mutableState.value.copy(message = "API key secure storage-এ রাখা যায়নি।") }
            mutableState.value = mutableState.value.copy(busyId = null)
        }
    }

    fun remove(id: String) {
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busyId = id, message = null)
            runCatching { vault.remove(id) }
                .onSuccess {
                    mutableState.value = ProviderUiState(
                        saved = runCatching { vault.listProviderIds() }.getOrDefault(emptySet()),
                        message = "সংরক্ষিত provider key মুছে ফেলা হয়েছে।"
                    )
                }
                .onFailure { mutableState.value = mutableState.value.copy(message = "Provider key মুছে ফেলা যায়নি।") }
            mutableState.value = mutableState.value.copy(busyId = null)
        }
    }
}

@Composable
fun DeadshotTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF75D6F4),
            onPrimary = Color(0xFF002B37),
            secondary = Color(0xFFB0A0FF),
            background = Color(0xFF070B13),
            surface = Color(0xFF101725),
            surfaceVariant = Color(0xFF1A2637),
            onBackground = Color(0xFFEAF2FA),
            onSurface = Color(0xFFEAF2FA),
            onSurfaceVariant = Color(0xFFB4C2D2),
            error = Color(0xFFFF7B83)
        ),
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeadshotApp(container: AppContainer) {
    var destination by remember { mutableStateOf(Destination.CHAT) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val chat: ChatViewModel = viewModel(factory = container.chatFactory)
    val settings: ProviderSettingsViewModel = viewModel(factory = container.settingsFactory)

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                Text("DEADSHOT AI", Modifier.padding(24.dp), style = MaterialTheme.typography.titleLarge)
                listOf(
                    Destination.CHAT to Icons.Default.Chat,
                    Destination.HISTORY to Icons.Default.History,
                    Destination.SETTINGS to Icons.Default.Settings
                ).forEach { (item, icon) ->
                    NavigationDrawerItem(
                        label = { Text(item.title) },
                        selected = destination == item,
                        onClick = {
                            destination = item
                            scope.launch { drawer.close() }
                        },
                        icon = { Icon(icon, contentDescription = null) }
                    )
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(destination.title) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawer.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Open navigation")
                        }
                    }
                )
            }
        ) { padding ->
            when (destination) {
                Destination.CHAT -> ChatScreen(chat, Modifier.padding(padding))
                Destination.HISTORY -> HistoryScreen(chat, Modifier.padding(padding))
                Destination.SETTINGS -> SettingsScreen(settings, container.connectivityMonitor, Modifier.padding(padding))
            }
        }
    }
}

@Composable
private fun ChatScreen(vm: ChatViewModel, modifier: Modifier) {
    val messages by vm.messages.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val motion by vm.motion.collectAsStateWithLifecycle()
    val network by vm.connectivity.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var draft by remember { mutableStateOf("") }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Box(
        modifier.fillMaxSize().background(
            Brush.verticalGradient(
                listOf(Color(0xFF070B13), Color(0xFF0B1422), Color(0xFF090F19))
            )
        )
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                "DEADSHOT AI",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                "YOUR ULTIMATE AI ASSISTANT",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Orb(motion)
            Surface(
                color = Color(0xFF111D2C),
                shape = RoundedCornerShape(50),
                tonalElevation = 2.dp
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    val ready = network == ConnectivityState.ONLINE_READY
                    Surface(
                        Modifier.size(7.dp),
                        shape = RoundedCornerShape(50),
                        color = if (ready) Color(0xFF68E0BD) else Color(0xFFFFC66D)
                    ) {}
                    Text(
                        when (network) {
                            ConnectivityState.ONLINE_READY -> "ONLINE · validated"
                            ConnectivityState.ONLINE_DEGRADED -> "NETWORK · unvalidated"
                            ConnectivityState.OFFLINE_LOCAL -> "OFFLINE · local capabilities"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 10.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        Surface(
                            color = Color(0x99131F30),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("কীভাবে সাহায্য করতে পারি?", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "বাংলায় বা English-এ লিখুন। বর্তমানে যাচাইকৃত local skill: “নোট তৈরি করো: ...”।",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                items(messages, key = { it.id }) { MessageBubble(it) }
            }
            Surface(
                color = Color(0xFF111B29),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                tonalElevation = 3.dp
            ) {
                Row(
                    Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("বাংলায় লিখুন বা ask DEADSHOT…") },
                        maxLines = 4,
                        shape = RoundedCornerShape(18.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            vm.send(draft)
                            draft = ""
                        }),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = Color.Transparent,
                            focusedBorderColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent
                        )
                    )
                    IconButton(enabled = draft.isNotBlank() && !busy, onClick = {
                        vm.send(draft)
                        draft = ""
                    }) {
                        if (busy) CircularProgressIndicator(Modifier.size(21.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Default.Send, contentDescription = "Send message")
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val user = message.role == "user"
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (user) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = if (user) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(0.88f)
        ) {
            Text(
                message.content,
                Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                color = if (user) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun HistoryScreen(vm: ChatViewModel, modifier: Modifier) {
    val messages = vm.messages.collectAsStateWithLifecycle().value
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (messages.isEmpty()) item { Text("এখনো কোনো conversation সংরক্ষিত নেই।") }
        items(messages.asReversed(), key = { it.id }) { message ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (message.role == "user") "You" else "DEADSHOT",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(message.content)
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    vm: ProviderSettingsViewModel,
    connectivityMonitor: ConnectivityMonitor,
    modifier: Modifier
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val network by connectivityMonitor.state.collectAsStateWithLifecycle()
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Connectivity", style = MaterialTheme.typography.titleLarge)
            Text(
                when (network) {
                    ConnectivityState.ONLINE_READY -> "Internet available and validated."
                    ConnectivityState.ONLINE_DEGRADED -> "Network present; internet validation incomplete."
                    ConnectivityState.OFFLINE_LOCAL -> "Offline: only tested local-capable features may run."
                }
            )
        }
        item {
            Text("AI model providers", style = MaterialTheme.typography.titleLarge)
            Text(
                "Provider API key encrypted local vault-এ রাখা যাবে। Key সংরক্ষণ মানেই provider connection সফল হয়েছে—এমন নয়।",
                style = MaterialTheme.typography.bodySmall
            )
        }
        items(vm.catalog, key = { it.id }) { provider ->
            ProviderCard(
                provider.id, provider.title, provider.note,
                state.saved.contains(provider.id), state.busyId == provider.id,
                { vm.save(provider.id, it) }, { vm.remove(provider.id) }
            )
        }
        state.message?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
        item {
            Text("Connectors", style = MaterialTheme.typography.titleLarge)
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "GitHub · YouTube · Google services · MCP\nOAuth/PKCE adapters এখনো যুক্ত হয়নি। Connector authorization ও AI provider key পৃথক থাকবে।",
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        item {
            Text("Privacy & security", style = MaterialTheme.typography.titleLarge)
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "Provider keys use an AES-GCM app-private vault with an Android Keystore key. Android backup is disabled in this foundation build.",
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun ProviderCard(
    id: String,
    title: String,
    note: String,
    saved: Boolean,
    busy: Boolean,
    save: (String) -> Unit,
    remove: () -> Unit
) {
    var draft by remember(id) { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(note, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("API key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = draft.isNotBlank() && !busy, onClick = {
                    save(draft)
                    draft = ""
                }) { Text(if (busy) "Saving…" else "Save key") }
                if (saved) TextButton(onClick = remove, enabled = !busy) { Text("Remove") }
            }
            Text(
                if (saved) "Key stored encrypted. Live provider connection is not verified."
                else "No key stored.",
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun Orb(state: MotionState) {
    val context = LocalContext.current
    val motionAllowed = remember {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        }.getOrDefault(true)
    }
    val transition = rememberInfiniteTransition(label = "deadshot-orb")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state == MotionState.IDLE) 3200 else 1350,
                easing = androidx.compose.animation.core.FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb-breath"
    )
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb-orbit"
    )
    val scale = if (motionAllowed) pulse else 1f
    val angle = Math.toRadians(rotation.toDouble())
    val color = when (state) {
        MotionState.VERIFIED -> Color(0xFF68E0BD)
        MotionState.FAILED, MotionState.CANCELLED -> Color(0xFFFF7B83)
        MotionState.AWAITING_APPROVAL -> Color(0xFFFFC66D)
        MotionState.PAUSED -> Color(0xFFB0A0FF)
        else -> Color(0xFF6AD7F4)
    }
    Canvas(Modifier.size(148.dp).semantics {
        contentDescription = when (state) {
            MotionState.IDLE -> "DEADSHOT প্রস্তুত"
            MotionState.VERIFIED -> "কাজ যাচাই হয়েছে"
            MotionState.FAILED -> "কাজে সমস্যা হয়েছে"
            MotionState.CANCELLED -> "কাজ বাতিল হয়েছে"
            MotionState.AWAITING_APPROVAL -> "অনুমতির অপেক্ষায়"
            MotionState.PAUSED -> "কাজ বিরতিতে"
            MotionState.VERIFYING -> "ফল যাচাই হচ্ছে"
            MotionState.EXECUTING -> "কাজ চলছে"
            else -> "DEADSHOT প্রস্তুতি নিচ্ছে"
        }
    }) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f
        drawCircle(color.copy(alpha = 0.055f), radius * 0.98f, center)
        drawCircle(color.copy(alpha = 0.12f), radius * 0.78f * scale, center)
        drawCircle(Color(0xFF101D31), radius * 0.64f * scale, center)
        drawCircle(
            color.copy(alpha = 0.42f),
            radius * 0.52f,
            center,
            style = Stroke(width = radius * 0.018f)
        )
        rotate(rotation) {
            drawArc(
                color = color,
                startAngle = 0f,
                sweepAngle = 104f,
                useCenter = false,
                topLeft = Offset(center.x - radius * 0.52f, center.y - radius * 0.52f),
                size = androidx.compose.ui.geometry.Size(radius * 1.04f, radius * 1.04f),
                style = Stroke(width = radius * 0.045f, cap = StrokeCap.Round)
            )
        }
        val orbitRadius = radius * 0.52f
        val orbitPoint = Offset(
            center.x + kotlin.math.cos(angle).toFloat() * orbitRadius,
            center.y + kotlin.math.sin(angle).toFloat() * orbitRadius
        )
        drawCircle(color.copy(alpha = 0.20f), radius * 0.105f, orbitPoint)
        drawCircle(color, radius * 0.052f, orbitPoint)
        drawCircle(Color(0xFF1C3854), radius * 0.36f * scale, center)
        drawCircle(
            color.copy(alpha = 0.9f),
            radius * 0.30f * scale,
            center,
            style = Stroke(width = radius * 0.025f)
        )
        drawCircle(Color(0xFFE9FBFF), radius * 0.115f * scale, center)
    }
}
