package com.example.ui.chat

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.ActiveBackend
import com.example.data.model.ConversationEntity
import com.example.data.model.InferenceRuntime
import com.example.data.model.MessageEntity
import com.example.data.model.ModelLoadState
import com.example.data.model.ModelRecord
import com.example.engine.AttachedImage
import com.example.engine.GeminiNanoState
import com.example.engine.NanoFeatureAvailability
import com.example.engine.UnifiedEngineState
import com.example.ui.components.MarkdownMessage
import com.example.ui.components.ResourceMonitorPanel
import com.example.ui.components.formatMb
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onOpenModels: () -> Unit,
    onOpenHardware: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val conversations by viewModel.conversations.collectAsStateWithLifecycle()
    val currentConvId by viewModel.currentConversationId.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val engineState by viewModel.unifiedEngineState.collectAsStateWithLifecycle()
    val nanoState by viewModel.geminiNanoState.collectAsStateWithLifecycle()
    val generationState by viewModel.generationState.collectAsStateWithLifecycle()
    val resourceSnapshot by viewModel.resourceSnapshot.collectAsStateWithLifecycle()
    val monitorExpanded by viewModel.isMonitorExpanded.collectAsStateWithLifecycle()
    val pendingAttachments by viewModel.pendingAttachments.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val bannerError by viewModel.uiBannerError.collectAsStateWithLifecycle()

    var inputText by rememberSaveable { mutableStateOf("") }
    var showModelSheet by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(4)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.addImagesFromUris(uris)
    }

    val multiFileImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.addImagesFromUris(uris)
    }

    val replacePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        viewModel.replaceAttachmentFromUri(uri)
    }

    LaunchedEffect(messages.size, generationState.streamingText.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val activeError = bannerError ?: generationState.errorMessage
    LaunchedEffect(activeError) {
        if (!activeError.isNullOrBlank()) {
            snackbarHostState.showSnackbar(activeError)
            viewModel.clearErrors()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatHistoryDrawer(
                conversations = conversations,
                activeConversationId = currentConvId,
                searchQuery = searchQuery,
                onSearchChange = viewModel::updateSearchQuery,
                onNewChat = {
                    viewModel.startNewConversation()
                    scope.launch { drawerState.close() }
                },
                onSelectConversation = { id ->
                    viewModel.selectConversation(id)
                    scope.launch { drawerState.close() }
                },
                onDeleteConversation = viewModel::deleteConversation,
                onOpenModels = {
                    scope.launch { drawerState.close() }
                    onOpenModels()
                },
                onOpenHardware = {
                    scope.launch { drawerState.close() }
                    onOpenHardware()
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                }
            )
        }
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = { scope.launch { drawerState.open() } },
                            modifier = Modifier.testTag("menu_drawer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Menu,
                                contentDescription = "Open navigation drawer"
                            )
                        }
                    },
                    title = {
                        ModelSelectorPill(
                            engineState = engineState,
                            onClick = { showModelSheet = true }
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = viewModel::toggleResourceMonitor,
                            modifier = Modifier.testTag("toggle_monitor_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MonitorHeart,
                                contentDescription = "Toggle live resource monitor",
                                tint = if (monitorExpanded) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = viewModel::startNewConversation,
                            modifier = Modifier.testTag("new_chat_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "New conversation"
                            )
                        }
                    }
                )
            },
            bottomBar = {
                ChatComposerBar(
                    text = inputText,
                    onTextChange = { inputText = it },
                    attachments = pendingAttachments,
                    isGenerating = generationState.isGenerating,
                    supportsVision = engineState.supportsVision,
                    hasLoadedModel = engineState.loadState == ModelLoadState.LOADED,
                    onAttachClick = { showAttachSheet = true },
                    onRemoveAttachment = viewModel::removeAttachment,
                    onReplaceAttachment = { id ->
                        viewModel.beginReplaceAttachment(id)
                        replacePhotoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onSendClick = {
                        val toSend = inputText
                        inputText = ""
                        viewModel.sendUserMessage(toSend)
                    },
                    onStopClick = viewModel::stopGeneration
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 820.dp)
                        .align(Alignment.TopCenter)
                ) {
                    ResourceMonitorPanel(
                        visible = monitorExpanded,
                        snapshot = resourceSnapshot
                    )

                    if (messages.isEmpty()) {
                        EmptyChatWelcome(
                            engineState = engineState,
                            nanoState = nanoState,
                            onOpenModels = onOpenModels,
                            onUseGeminiNano = viewModel::loadGeminiNano,
                            onQuickPrompt = { prompt ->
                                if (engineState.loadState != ModelLoadState.LOADED) {
                                    onOpenModels()
                                } else {
                                    viewModel.sendUserMessage(prompt)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                val isStreamingThis = generationState.isGenerating &&
                                    generationState.streamingMessageId == msg.id
                                val displayText = if (isStreamingThis) {
                                    generationState.streamingText
                                } else {
                                    msg.content
                                }

                                if (msg.role == "user") {
                                    UserMessageBubble(
                                        text = displayText,
                                        imagePaths = viewModel.decodeImagePaths(msg.imagePathsJson)
                                    )
                                } else {
                                    AssistantMessageItem(
                                        message = msg,
                                        displayText = displayText,
                                        isStreaming = isStreamingThis,
                                        onCopy = {
                                            clipboard.setText(AnnotatedString(displayText))
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Copied response to clipboard")
                                            }
                                        },
                                        onRegenerate = { viewModel.regenerateMessage(msg) },
                                        onShare = {
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, displayText)
                                            }
                                            context.startActivity(
                                                Intent.createChooser(shareIntent, "Share LocalMind response")
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showModelSheet) {
        ModalBottomSheet(
            onDismissRequest = { showModelSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            ModelQuickSwitchSheet(
                models = models,
                engineState = engineState,
                nanoState = nanoState,
                onSelectModel = { model ->
                    showModelSheet = false
                    viewModel.loadModel(model)
                },
                onSelectGeminiNano = {
                    showModelSheet = false
                    viewModel.loadGeminiNano()
                },
                onDownloadGeminiNano = {
                    viewModel.downloadGeminiNano()
                },
                onUnloadModel = {
                    showModelSheet = false
                    viewModel.unloadModel()
                },
                onOpenModelManager = {
                    showModelSheet = false
                    onOpenModels()
                }
            )
        }
    }

    if (showAttachSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            AttachmentSourceSheet(
                loadedModelName = engineState.activeModelName,
                supportsVision = engineState.supportsVision,
                onPickPhotos = {
                    showAttachSheet = false
                    multiPhotoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onPickFiles = {
                    showAttachSheet = false
                    multiFileImagePicker.launch(arrayOf("image/*"))
                }
            )
        }
    }
}

@Composable
private fun ModelSelectorPill(
    engineState: UnifiedEngineState,
    onClick: () -> Unit
) {
    val label = when (engineState.loadState) {
        ModelLoadState.LOADING -> "Loading model…"
        ModelLoadState.LOADED -> engineState.activeModelName ?: "Model Ready"
        ModelLoadState.ERROR -> "Load Error"
        ModelLoadState.UNLOADED -> "Select Model"
    }
    val dotColor = when (engineState.loadState) {
        ModelLoadState.LOADED -> MaterialTheme.colorScheme.primary
        ModelLoadState.LOADING -> MaterialTheme.colorScheme.tertiary
        ModelLoadState.ERROR -> MaterialTheme.colorScheme.error
        ModelLoadState.UNLOADED -> MaterialTheme.colorScheme.outline
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .testTag("model_selector_button")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (engineState.loadState == ModelLoadState.LOADING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp)
            )
            if (engineState.loadState == ModelLoadState.LOADED && engineState.activeBackend != ActiveBackend.NONE) {
                val badgeBg = when (engineState.activeBackend) {
                    ActiveBackend.GPU -> MaterialTheme.colorScheme.secondaryContainer
                    ActiveBackend.AICORE_NPU -> MaterialTheme.colorScheme.tertiaryContainer
                    else -> MaterialTheme.colorScheme.primaryContainer
                }
                val badgeFg = when (engineState.activeBackend) {
                    ActiveBackend.GPU -> MaterialTheme.colorScheme.onSecondaryContainer
                    ActiveBackend.AICORE_NPU -> MaterialTheme.colorScheme.onTertiaryContainer
                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                }
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = engineState.activeBackend.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = "Choose model",
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptyChatWelcome(
    engineState: UnifiedEngineState,
    nanoState: GeminiNanoState,
    onOpenModels: () -> Unit,
    onUseGeminiNano: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLoaded = engineState.loadState == ModelLoadState.LOADED && engineState.activeModelName != null
    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
                        )
                    )
                )
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp)
            )
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "LocalMind AI",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "Private on-device LiteRT-LM & AICore inference",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(22.dp))

        if (!isLoaded) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "No Local Model Loaded",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Import a .litertlm model from device storage (such as Gemma 4 E2B) or use Google Gemini Nano via Android AICore if supported on your device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (nanoState.availability == NanoFeatureAvailability.AVAILABLE) {
                        Button(
                            onClick = onUseGeminiNano,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("welcome_use_nano_button")
                        ) {
                            Text("Warm Up ${nanoState.baseModelName} (AICore)")
                        }
                        OutlinedButton(
                            onClick = onOpenModels,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("welcome_open_models_button")
                        ) {
                            Text("Manage .litertlm Models")
                        }
                    } else {
                        Button(
                            onClick = onOpenModels,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("welcome_open_models_button")
                        ) {
                            Text("Import or Load Local Model")
                        }
                    }
                }
            }
        } else {
            val prompts = listOf(
                "Explain how on-device quantization works in simple terms",
                "Write a clean Kotlin Coroutines Flow retry helper",
                "Summarize key architectural differences between CPU, GPU, and NPU LLM inference"
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Ready with ${engineState.activeModelName} (${engineState.activeBackend.label})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(4.dp))
                prompts.forEach { sample ->
                    Surface(
                        onClick = { onQuickPrompt(sample) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                    ) {
                        Text(
                            text = sample,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UserMessageBubble(
    text: String,
    imagePaths: List<String>
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (imagePaths.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                imagePaths.forEach { path ->
                    AsyncImage(
                        model = File(path),
                        contentDescription = "Attached user image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(120.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                    )
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.widthIn(max = 560.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun AssistantMessageItem(
    message: MessageEntity,
    displayText: String,
    isStreaming: Boolean,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onShare: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = message.modelName ?: "LocalMind",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!message.backendUsed.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = message.backendUsed,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            val tps = message.tokensPerSecond
            if (tps != null && tps > 0f && !isStreaming) {
                Text(
                    text = String.format(Locale.US, "%.1f tok/s", tps),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (isStreaming) {
                Text(
                    text = "Generating…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (message.isError) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else if (isStreaming && displayText.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Text(
                    text = "Thinking on-device…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            MarkdownMessage(
                markdown = displayText,
                isStreaming = isStreaming,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp)
            )
        }

        AnimatedVisibility(visible = !isStreaming && displayText.isNotBlank(), enter = fadeIn(), exit = fadeOut()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.testTag("copy_response_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy response",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRegenerate,
                    modifier = Modifier.testTag("regenerate_response_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Regenerate response",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier.testTag("share_response_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share response",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatComposerBar(
    text: String,
    onTextChange: (String) -> Unit,
    attachments: List<AttachedImage>,
    isGenerating: Boolean,
    supportsVision: Boolean,
    hasLoadedModel: Boolean,
    onAttachClick: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onReplaceAttachment: (String) -> Unit,
    onSendClick: () -> Unit,
    onStopClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (attachments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    attachments.forEach { item ->
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        ) {
                            AsyncImage(
                                model = File(item.localPath),
                                contentDescription = "Pending image attachment",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                onClick = { onRemoveAttachment(item.id) },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(22.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove attached image",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Surface(
                                onClick = { onReplaceAttachment(item.id) },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .size(22.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Replace attached image",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                if (hasLoadedModel && !supportsVision) {
                    Text(
                        text = "Loaded model is text-only. Switch to a vision-capable model before sending images.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                IconButton(
                    onClick = onAttachClick,
                    enabled = !isGenerating,
                    modifier = Modifier.testTag("attach_image_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = "Attach image",
                        tint = if (supportsVision || !hasLoadedModel) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }

                TextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("message_input"),
                    placeholder = {
                        Text(
                            text = if (hasLoadedModel) "Ask anything offline…" else "Load a model to start chatting…",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    },
                    maxLines = 5,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (!isGenerating && (text.isNotBlank() || attachments.isNotEmpty())) {
                                onSendClick()
                            }
                        }
                    )
                )

                val canSend = text.isNotBlank() || attachments.isNotEmpty()
                IconButton(
                    onClick = { if (isGenerating) onStopClick() else onSendClick() },
                    enabled = isGenerating || canSend,
                    modifier = Modifier
                        .padding(end = 2.dp, bottom = 2.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isGenerating -> MaterialTheme.colorScheme.error
                                canSend -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        )
                        .testTag("send_or_stop_button")
                ) {
                    Icon(
                        imageVector = if (isGenerating) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                        contentDescription = if (isGenerating) "Stop generation" else "Send message",
                        tint = when {
                            isGenerating -> MaterialTheme.colorScheme.onError
                            canSend -> MaterialTheme.colorScheme.onPrimary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatHistoryDrawer(
    conversations: List<ConversationEntity>,
    activeConversationId: String?,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onOpenModels: () -> Unit,
    onOpenHardware: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }

    ModalDrawerSheet(
        modifier = Modifier.widthIn(max = 310.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "LocalMind AI",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                AssistChip(
                    onClick = onOpenSettings,
                    label = { Text("Offline", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                )
            }

            Button(
                onClick = onNewChat,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drawer_new_chat_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("New Conversation")
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search chats…", style = MaterialTheme.typography.bodyMedium) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drawer_search_input")
            )

            Text(
                text = "CONVERSATIONS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (conversations.isEmpty()) {
                    item {
                        Text(
                            text = "No saved conversations yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp)
                        )
                    }
                } else {
                    items(conversations, key = { it.id }) { conv ->
                        val isSelected = conv.id == activeConversationId
                        Surface(
                            onClick = { onSelectConversation(conv.id) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else Color.Transparent,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = conv.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = buildString {
                                        append(conv.modelName ?: "No model")
                                        append(" • ")
                                        append(formatter.format(Date(conv.updatedAt)))
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteConversation(conv.id) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete conversation",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            NavigationDrawerItem(
                label = { Text("Local Models") },
                icon = { Icon(Icons.Outlined.Description, contentDescription = null) },
                selected = false,
                onClick = onOpenModels,
                modifier = Modifier.testTag("drawer_models_nav")
            )
            NavigationDrawerItem(
                label = { Text("Hardware Acceleration") },
                icon = { Icon(Icons.Outlined.Memory, contentDescription = null) },
                selected = false,
                onClick = onOpenHardware,
                modifier = Modifier.testTag("drawer_hardware_nav")
            )
            NavigationDrawerItem(
                label = { Text("Settings & Privacy") },
                icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                selected = false,
                onClick = onOpenSettings,
                modifier = Modifier.testTag("drawer_settings_nav")
            )
        }
    }
}

@Composable
private fun ModelQuickSwitchSheet(
    models: List<ModelRecord>,
    engineState: UnifiedEngineState,
    nanoState: GeminiNanoState,
    onSelectModel: (ModelRecord) -> Unit,
    onSelectGeminiNano: () -> Unit,
    onDownloadGeminiNano: () -> Unit,
    onUnloadModel: () -> Unit,
    onOpenModelManager: () -> Unit
) {
    val isNanoLoaded = engineState.activeRuntime == InferenceRuntime.GEMINI_NANO_AICORE &&
        engineState.loadState == ModelLoadState.LOADED

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Select On-Device Model", style = MaterialTheme.typography.titleLarge)
            if (engineState.loadState == ModelLoadState.LOADED) {
                TextButton(onClick = onUnloadModel) {
                    Text("Unload", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        // System AI: Google Gemini Nano via Android AICore
        Text(
            text = "SYSTEM ON-DEVICE AI (ANDROID AICORE)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            onClick = {
                when {
                    isNanoLoaded -> Unit
                    nanoState.availability == NanoFeatureAvailability.AVAILABLE -> onSelectGeminiNano()
                    nanoState.availability == NanoFeatureAvailability.DOWNLOADABLE -> onDownloadGeminiNano()
                }
            },
            shape = RoundedCornerShape(14.dp),
            color = if (isNanoLoaded) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (isNanoLoaded) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(14.dp)
                )
                .testTag("sheet_gemini_nano_card")
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${nanoState.baseModelName} (AICore)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = when (nanoState.availability) {
                            NanoFeatureAvailability.CHECKING -> "Checking AICore support…"
                            NanoFeatureAvailability.AVAILABLE -> "System-managed • Multimodal • Ready"
                            NanoFeatureAvailability.DOWNLOADABLE -> "Supported • Tap to download via AICore"
                            NanoFeatureAvailability.DOWNLOADING -> nanoState.statusMessage
                            NanoFeatureAvailability.UNAVAILABLE -> "Not supported on this device"
                            NanoFeatureAvailability.ERROR -> nanoState.errorMessage ?: "AICore error"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                when {
                    isNanoLoaded -> Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Active Gemini Nano model",
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                    nanoState.availability == NanoFeatureAvailability.DOWNLOADING ||
                        nanoState.availability == NanoFeatureAvailability.CHECKING -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    nanoState.availability == NanoFeatureAvailability.DOWNLOADABLE -> Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Download Gemini Nano",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    nanoState.availability == NanoFeatureAvailability.AVAILABLE -> Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = "Load Gemini Nano",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Text(
            text = "LOCAL LITERT-LM MODELS",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (models.isEmpty()) {
            Text(
                text = "No .litertlm models registered yet. Import a model file from your device storage.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            models.forEach { model ->
                val isLoaded = engineState.activeRuntime == InferenceRuntime.LITERT_LM &&
                    engineState.activeModelId == model.id &&
                    engineState.loadState == ModelLoadState.LOADED
                Surface(
                    onClick = { if (!isLoaded) onSelectModel(model) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isLoaded) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (isLoaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(14.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = model.displayName,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${formatMb(model.sizeBytes)} • ${if (model.supportsVision) "Multimodal Vision" else "Text Only"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isLoaded) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Active model",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = "Load model",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onOpenModelManager,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Manage & Import Models")
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AttachmentSourceSheet(
    loadedModelName: String?,
    supportsVision: Boolean,
    onPickPhotos: () -> Unit,
    onPickFiles: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Attach Image for Local Vision", style = MaterialTheme.typography.titleLarge)

        if (loadedModelName != null && !supportsVision) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "$loadedModelName is marked text-only. You can still preview attachments, or switch to a multimodal model like Gemma 4 E2B or Gemini Nano to analyze images.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Surface(
            onClick = onPickPhotos,
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("photo_picker_option")
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("Android Photo Picker", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Zero-permission media gallery selection",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Surface(
            onClick = onPickFiles,
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("file_picker_option")
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Column {
                    Text("Android File Picker", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Browse device folders & Downloads for image files",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
