package com.nevi.assistant.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.nevi.assistant.FloatingBubbleService
import com.nevi.assistant.LiveCallService
import com.nevi.assistant.NeviAccessibilityService
import com.nevi.assistant.ai.AiClient
import com.nevi.assistant.ai.AiProvider
import com.nevi.assistant.ai.AiTurn
import com.nevi.assistant.ai.ApiKeyVault
import com.nevi.assistant.ai.GeminiVoice
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

private val Night = Color(0xFF080B14)
private val Panel = Color(0xFF121A2A)
private val PanelSoft = Color(0xFF18243A)
private val Cyan = Color(0xFF80DEEA)
private val Muted = Color(0xFF9AAAC2)

private data class ChatMessage(val text: String, val fromUser: Boolean)

private enum class MainTab(val title: String, val symbol: String) {
    HOME("হোম", "⌂"),
    CHAT("চ্যাট", "✦"),
    LIVE("লাইভ", "◉"),
    SETTINGS("সেটিংস", "⚙")
}

@Composable
fun NEVIApp() {
    var selectedTab by remember { mutableStateOf(MainTab.HOME) }
    var prompt by remember { mutableStateOf("") }
    var showStatus by remember { mutableStateOf(false) }
    var connectionStatus by remember { mutableStateOf("Gemini বা Groq API Key সেট করুন") }
    val context = LocalContext.current
    var liveCallActive by remember { mutableStateOf(context.getSharedPreferences("nevi_live_call", android.content.Context.MODE_PRIVATE).getBoolean("active", false)) }
    var liveCallConnected by remember { mutableStateOf(context.getSharedPreferences("nevi_live_call", android.content.Context.MODE_PRIVATE).getBoolean("connected", false)) }
    var selectedProvider by remember { mutableStateOf(ApiKeyVault.getProvider(context)) }
    val scope = rememberCoroutineScope()
    val messages = remember {
        mutableStateListOf(ChatMessage("আসসালামু আলাইকুম! আমি NEVI। কীভাবে সাহায্য করতে পারি?", false))
    }
    LaunchedEffect(Unit) {
        while (true) {
            val livePrefs = context.getSharedPreferences("nevi_live_call", android.content.Context.MODE_PRIVATE)
            liveCallActive = livePrefs.getBoolean("active", false)
            liveCallConnected = livePrefs.getBoolean("connected", false)
            delay(1000L)
        }
    }

    val submitMessage: (String) -> Unit = { raw ->
        val clean = raw.trim()
        if (clean.isNotEmpty()) {
            val backupProvider = if (selectedProvider == AiProvider.GEMINI) AiProvider.GROQ else AiProvider.GEMINI
            if (!ApiKeyVault.hasKey(context, selectedProvider) && !ApiKeyVault.hasKey(context, backupProvider)) {
                connectionStatus = "${selectedProvider.label} API Key নেই। সেটিংসে Key যোগ করুন।"
                messages.add(ChatMessage(clean, true))
                messages.add(ChatMessage("${selectedProvider.label} API Key যোগ করতে সেটিংসে যান।", false))
            } else {
                messages.add(ChatMessage(clean, true))
                messages.add(ChatMessage("NEVI উত্তর তৈরি করছে…", false))
                val history = messages
                    .filterNot { !it.fromUser && it.text == "NEVI উত্তর তৈরি করছে…" }
                    .takeLast(12)
                    .map { AiTurn(if (it.fromUser) "user" else "assistant", it.text) }
                scope.launch {
                    connectionStatus = "${selectedProvider.label} সংযোগ হচ্ছে…"
                    val answer = try {
                        AiClient.answer(context.applicationContext, selectedProvider, history)
                    } catch (e: Exception) {
                        "উত্তর তৈরি করা যায়নি: ${e.message ?: "অজানা সমস্যা"}"
                    }
                    val pendingIndex = messages.indexOfLast { !it.fromUser && it.text == "NEVI উত্তর তৈরি করছে…" }
                    if (pendingIndex >= 0) messages[pendingIndex] = ChatMessage(answer, false)
                    connectionStatus = when {
                        answer.startsWith("উত্তর তৈরি করা যায়নি:") -> answer
                        answer.startsWith("〔") -> "${answer.substringBefore("〕").removePrefix("〔")} fallback সংযুক্ত"
                        else -> "${selectedProvider.label} সংযুক্ত"
                    }
                    if (!answer.startsWith("উত্তর তৈরি করা যায়নি:")) {
                        val spokenAnswer = answer.substringAfter("〕\n", answer)
                        if (ApiKeyVault.hasKey(context, AiProvider.GEMINI)) {
                            runCatching { GeminiVoice.speak(context.applicationContext, spokenAnswer, ApiKeyVault.getVoice(context)) }
                                .onFailure { connectionStatus = "উত্তর তৈরি হয়েছে; Gemini Voice ব্যর্থ: ${it.message}" }
                        } else {
                            connectionStatus = "উত্তর তৈরি হয়েছে। Gemini Key যোগ করলে Gemini Voice শোনা যাবে।"
                        }
                    }
                }
            }
        }
    }

    val currentSubmitMessage by rememberUpdatedState(submitMessage)
    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null
    }
    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { connectionStatus = "শুনছি—এখন কথা বলুন" }
            override fun onBeginningOfSpeech() { connectionStatus = "কথা শনাক্ত হচ্ছে…" }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { connectionStatus = "কথা প্রক্রিয়া করা হচ্ছে…" }
            override fun onError(error: Int) {
                connectionStatus = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "কথা শোনা যায়নি—আবার চেষ্টা করুন"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "মাইক্রোফোন অনুমতি প্রয়োজন"
                    else -> "ভয়েস শনাক্তকরণে সমস্যা হয়েছে (কোড $error)"
                }
            }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!spoken.isNullOrBlank()) currentSubmitMessage(spoken)
                else connectionStatus = "কোনো কথা শনাক্ত হয়নি"
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
    }
    val startSpeechRecognition: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn-BD")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        if (speechRecognizer == null) {
            connectionStatus = "এই ডিভাইসে Speech Recognition সার্ভিস পাওয়া যায়নি"
        } else {
            runCatching { speechRecognizer.startListening(intent) }
                .onFailure { connectionStatus = "মাইক্রোফোন চালু করা যায়নি: ${it.message}" }
        }
        Unit
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startSpeechRecognition()
        else connectionStatus = "ভয়েস ব্যবহারের জন্য মাইক্রোফোন অনুমতি প্রয়োজন"
    }
    val launchLiveCall: () -> Unit = {
        if (!ApiKeyVault.hasKey(context, AiProvider.GEMINI)) {
            connectionStatus = "লাইভ ভয়েসের জন্য Gemini API Key প্রয়োজন। সেটিংসে Key যোগ করুন।"
            selectedTab = MainTab.SETTINGS
        } else {
            val serviceIntent = Intent(context, LiveCallService::class.java).setAction(LiveCallService.ACTION_START)
            context.startForegroundService(serviceIntent)
            liveCallActive = true
            context.getSharedPreferences("nevi_live_call", android.content.Context.MODE_PRIVATE).edit().putBoolean("active", true).apply()
            connectionStatus = "Gemini Live কল সংযোগ হচ্ছে…"
        }
    }
    val liveMicPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchLiveCall()
        else connectionStatus = "লাইভ কলের জন্য মাইক্রোফোন অনুমতি প্রয়োজন"
    }
    val onStartLiveCall: () -> Unit = {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            launchLiveCall()
        } else {
            liveMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val screenCaptureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null && liveCallActive) {
            val shareIntent = Intent(context, LiveCallService::class.java)
                .setAction(LiveCallService.ACTION_SHARE_SCREEN)
                .putExtra(LiveCallService.EXTRA_RESULT_CODE, result.resultCode)
                .putExtra(LiveCallService.EXTRA_RESULT_DATA, result.data)
            context.startService(shareIntent)
            connectionStatus = "স্ক্রিন শেয়ার চালু করার অনুমতি দেওয়া হয়েছে"
        } else {
            connectionStatus = "স্ক্রিন শেয়ার শুরু হয়নি বা অনুমতি দেওয়া হয়নি"
        }
    }
    val onShareScreen: () -> Unit = {
        if (!liveCallConnected) {
            connectionStatus = "স্ক্রিন শেয়ার করার আগে লাইভ কল সংযুক্ত হতে দিন"
        } else {
            val manager = context.getSystemService(MediaProjectionManager::class.java)
            screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
        }
    }
    val onEndLiveCall: () -> Unit = {
        context.startService(Intent(context, LiveCallService::class.java).setAction(LiveCallService.ACTION_END))
        liveCallActive = false
        liveCallConnected = false
        context.getSharedPreferences("nevi_live_call", android.content.Context.MODE_PRIVATE).edit().putBoolean("active", false).putBoolean("connected", false).apply()
        connectionStatus = "লাইভ কল শেষ হয়েছে"
    }


    Scaffold(
        containerColor = Night,
        contentWindowInsets = WindowInsets.ime,
        bottomBar = { BottomNavigationBar(selected = selectedTab, onSelect = { selectedTab = it }) }
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF111C32), Night, Night)))
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                MainTab.HOME -> HomeScreen(onPrompt = {
                    selectedTab = MainTab.CHAT
                    prompt = it
                })
                MainTab.CHAT -> ChatScreen(
                    messages = messages,
                    prompt = prompt,
                    onPromptChange = { prompt = it },
                    onSend = { submitMessage(prompt); prompt = "" },
                    onMicClick = startSpeechRecognition,
                    onQuickPrompt = { prompt = it },
                    showStatus = showStatus,
                    modelStatus = connectionStatus,
                    onStatusClick = { showStatus = !showStatus }
                )
                MainTab.LIVE -> LiveScreen(
                    status = connectionStatus,
                    provider = selectedProvider.label,
                    callActive = liveCallActive,
                    callConnected = liveCallConnected,
                    onStartCall = onStartLiveCall,
                    onShareScreen = onShareScreen,
                    onEndCall = onEndLiveCall,
                    onOpenSettings = { selectedTab = MainTab.SETTINGS }
                )
                MainTab.SETTINGS -> SettingsScreen(
                    provider = selectedProvider,
                    onProviderChange = {
                        selectedProvider = it
                        ApiKeyVault.setProvider(context, it)
                        connectionStatus = "${it.label} নির্বাচিত"
                    },
                    connectionStatus = connectionStatus,
                    onSaveKeys = { gemini, groq ->
                        if (gemini.isNotBlank()) ApiKeyVault.saveKey(context, AiProvider.GEMINI, gemini)
                        if (groq.isNotBlank()) ApiKeyVault.saveKey(context, AiProvider.GROQ, groq)
                        connectionStatus = "API Key ডিভাইসে এনক্রিপ্ট করে সংরক্ষণ করা হয়েছে"
                    },
                    onDeleteKey = {
                        ApiKeyVault.deleteKey(context, it)
                        connectionStatus = "${it.label} Key মুছে ফেলা হয়েছে"
                    }
                )
            }
        }
    }
}

@Composable
private fun ChatScreen(
    messages: List<ChatMessage>,
    prompt: String,
    onPromptChange: (String) -> Unit,
    onSend: () -> Unit,
    onMicClick: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    showStatus: Boolean,
    modelStatus: String,
    onStatusClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 14.dp, bottom = 8.dp)
    ) {
        Header(onStatusClick = onStatusClick)
        AnimatedVisibility(showStatus) {
            StatusPanel(modelStatus)
        }
        if (messages.size == 1) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(18.dp))
                NeviOrb()
                Spacer(Modifier.height(18.dp))
                Text(
                    "আপনার প্রতিদিনের AI সহকারী",
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    "ভাবনা, লেখা ও কাজ—সবকিছু এক জায়গায়",
                    color = Muted,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(22.dp))
                MessageBubble(message = messages.first())
                Spacer(Modifier.height(20.dp))
                Text(
                    "শুরু করতে পারেন",
                    modifier = Modifier.fillMaxWidth(),
                    color = Muted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(10.dp))
                QuickPromptGrid(onSelect = onQuickPrompt)
                Spacer(Modifier.height(12.dp))
            }
        } else {
            val listState = rememberLazyListState()
            LaunchedEffect(messages.size) {
                if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                reverseLayout = false,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(messages) { _, message ->
                    MessageBubble(message = message)
                }
            }
        }
        Composer(
            value = prompt,
            onValueChange = onPromptChange,
            onSend = onSend,
            onMicClick = onMicClick
        )
        Text(
            "NEVI • Gemini / Groq Cloud AI",
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 7.dp),
            color = Muted.copy(alpha = 0.65f),
            fontSize = 10.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun Header(onStatusClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Brush.linearGradient(listOf(Cyan, Color(0xFF6B73FF)))),
                contentAlignment = Alignment.Center
            ) {
                Text("N", color = Night, fontWeight = FontWeight.Black, fontSize = 22.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("NEVI", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                Text("PERSONAL AI", color = Muted, fontSize = 9.sp, letterSpacing = 1.7.sp)
            }
        }
        Surface(
            color = Color(0xFF16283A),
            shape = CircleShape,
            modifier = Modifier.clickable(onClick = onStatusClick)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(Cyan))
                Spacer(Modifier.width(7.dp))
                Text("প্রিভিউ", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun StatusPanel(modelStatus: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        color = Panel,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text("NEVI Personal AI • 1.6.0", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Spacer(Modifier.height(4.dp))
            Text(modelStatus, color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun NeviOrb() {
    val transition = rememberInfiniteTransition(label = "nevi-orb")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb-pulse"
    )
    Box(
        modifier = Modifier
            .size(202.dp)
            .background(
                Brush.radialGradient(
                    listOf(
                        Color(0xFF5CE6F5).copy(alpha = 0.17f),
                        Color(0xFF6A6EFF).copy(alpha = 0.10f),
                        Color.Transparent
                    )
                ),
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size((142 * pulse).dp)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFFD9FCFF), Color(0xFF63DDEA), Color(0xFF5667F5), Color.Transparent)
                    ),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size((67 * pulse).dp)
                    .background(
                        Brush.linearGradient(listOf(Color(0xFFF0FFFF), Color(0xFF6CE4F1), Color(0xFF6B63E8))),
                        CircleShape
                    )
            )
        }
    }
}

@Composable
private fun QuickPromptGrid(onSelect: (String) -> Unit) {
    val prompts = listOf(
        "✎" to "একটি লেখা তৈরি করো",
        "◈" to "কোনো বিষয় বুঝিয়ে দাও",
        "⌁" to "আজকের কাজ সাজাও",
        "◎" to "নতুন আইডিয়া দাও"
    )
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        prompts.chunked(2).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                rowItems.forEach { item ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelect(item.second) },
                        color = Panel,
                        shape = RoundedCornerShape(15.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.first, color = Cyan, fontSize = 18.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(item.second, color = Color(0xFFDCE7F7), fontSize = 11.sp, lineHeight = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.88f),
            color = if (message.fromUser) Color(0xFF203B55) else Panel,
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomEnd = if (message.fromUser) 5.dp else 18.dp,
                bottomStart = if (message.fromUser) 18.dp else 5.dp
            )
        ) {
            Column(Modifier.padding(14.dp)) {
                if (!message.fromUser) {
                    Text("NEVI", color = Cyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    Spacer(Modifier.height(5.dp))
                }
                Text(message.text, color = Color(0xFFEAF2FF), fontSize = 13.sp, lineHeight = 20.sp)
            }
        }
    }
}

@Composable
private fun Composer(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onMicClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = PanelSoft,
        shape = RoundedCornerShape(22.dp)
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("NEVI-কে কিছু জিজ্ঞেস করুন…", fontSize = 12.sp, color = Muted) },
                maxLines = 4,
                shape = RoundedCornerShape(16.dp)
            )
            Spacer(Modifier.width(5.dp))
            Button(
                onClick = onMicClick,
                modifier = Modifier.size(44.dp),
                shape = CircleShape,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF263B55))
            ) {
                Text("🎙", fontSize = 18.sp)
            }
            Spacer(Modifier.width(5.dp))
            Button(
                onClick = onSend,
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Cyan)
            ) {
                Text("➤", color = Night, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HomeScreen(onPrompt: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 18.dp)
    ) {
        Text("হোম", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("আপনার AI সহকারী—এক জায়গায়", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(20.dp))
        FeatureCard("✎", "লেখালেখি", "বার্তা, পরিকল্পনা, সারাংশ ও সৃজনশীল খসড়া", Cyan) {
            onPrompt("আমাকে একটি সুন্দর লেখার খসড়া তৈরি করতে সাহায্য করো")
        }
        FeatureCard("◈", "শেখা ও ব্যাখ্যা", "কঠিন বিষয় সহজ ভাষায় বুঝে নিন", Color(0xFFB39DDB)) {
            onPrompt("একটি কঠিন বিষয় সহজ বাংলায় বুঝিয়ে দাও")
        }
        FeatureCard("⌁", "পরিকল্পনা", "কাজের তালিকা ও সময় ব্যবস্থাপনা", Color(0xFFFFC078)) {
            onPrompt("আমার কাজগুলো গুছিয়ে একটি পরিকল্পনা তৈরি করো")
        }
        FeatureCard("◎", "আইডিয়া", "নতুন ধারণা ও সমস্যা সমাধানের সহায়তা", Color(0xFF8CE0B5)) {
            onPrompt("আমাকে কিছু নতুন আইডিয়া দাও")
        }
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            color = Panel,
            shape = RoundedCornerShape(16.dp)
        ) {
            Text(
                "নোট: এই স্ক্রিনটি UI preview। প্রতিটি AI ফিচার পরবর্তী ধাপে নিরাপদ backend-এর সঙ্গে যুক্ত হবে।",
                modifier = Modifier.padding(16.dp),
                color = Muted,
                fontSize = 11.sp,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun FeatureCard(
    symbol: String,
    title: String,
    description: String,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 11.dp).clickable(onClick = onClick),
        color = Panel,
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier.padding(17.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(43.dp).clip(RoundedCornerShape(13.dp)).background(accent.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Text(symbol, color = accent, fontSize = 21.sp)
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(description, color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
            }
            Text("›", color = accent, fontSize = 25.sp)
        }
    }
}

@Composable
private fun LiveScreen(
    status: String,
    provider: String,
    callActive: Boolean,
    callConnected: Boolean,
    onStartCall: () -> Unit,
    onShareScreen: () -> Unit,
    onEndCall: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("লাইভ কল", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("NEVI-এর সঙ্গে স্বাভাবিক কথোপকথন", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(26.dp))
        NeviOrb()
        Spacer(Modifier.height(20.dp))
        Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (callConnected) "লাইভ কল সংযুক্ত" else if (callActive) "কল সংযোগের চেষ্টা চলছে" else "লাইভ কল প্রস্তুত", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(7.dp))
                Text(status, color = Muted, fontSize = 11.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
                Text("Provider: $provider • Gemini Live", color = Cyan, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onStartCall,
            enabled = !callActive,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22B879), disabledContainerColor = PanelSoft)
        ) { Text(if (callActive) "লাইভ কল চলছে" else "লাইভ কল শুরু করুন", color = if (callActive) Muted else Color.White, fontWeight = FontWeight.Bold) }
        Button(
            onClick = onShareScreen,
            enabled = callConnected,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF315B9A), disabledContainerColor = PanelSoft)
        ) { Text("▣  স্ক্রিন শেয়ার করুন", color = if (callConnected) Color.White else Muted) }
        Button(
            onClick = onEndCall,
            enabled = callActive,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB83D57), disabledContainerColor = PanelSoft)
        ) { Text("কল শেষ করুন", color = if (callActive) Color.White else Muted) }
        Spacer(Modifier.height(14.dp))
        TextButton(onClick = onOpenSettings) { Text("API Key ও অনুমতি সেটিংস", color = Cyan) }
        Text(
            "লাইভ কল চালু থাকলে অ্যাপের বাইরে গেলেও নোটিফিকেশনসহ চলবে। স্ক্রিন শেয়ার প্রতিবার Android-এর নিজস্ব সম্মতি নিয়ে শুরু হয়। Force Stop বা সিস্টেমের বাধায় কল বন্ধ হতে পারে।",
            color = Muted, fontSize = 10.sp, lineHeight = 16.sp, textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SettingsScreen(
    provider: AiProvider,
    onProviderChange: (AiProvider) -> Unit,
    connectionStatus: String,
    onSaveKeys: (String, String) -> Unit,
    onDeleteKey: (AiProvider) -> Unit
) {
    val settingsContext = LocalContext.current
    var geminiKey by remember { mutableStateOf("") }
    var groqKey by remember { mutableStateOf("") }
    var settingsSection by remember { mutableStateOf("main") }
    var selectedVoice by remember { mutableStateOf(ApiKeyVault.getVoice(settingsContext)) }
    var selectedMode by remember { mutableStateOf(ApiKeyVault.getMode(settingsContext)) }
    var permissionFeedback by remember { mutableStateOf("প্রয়োজনীয় অনুমতিগুলো এখানে দেখা ও পরিচালনা করা যাবে।") }
    var accessibilityEnabled by remember { mutableStateOf(NeviAccessibilityService.isEnabled(settingsContext)) }
    val permissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permissionFeedback = if (results.values.all { it }) "নির্বাচিত অনুমতিগুলো অনুমোদিত হয়েছে।" else "কিছু অনুমতি দেওয়া হয়নি। Android Settings থেকে পরিবর্তন করতে পারবেন।"
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)
    ) {
        Text("সেটিংস", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("AI Provider, API Key ও অ্যাপ অনুমতি", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(20.dp))
        if (settingsSection == "main") {
            SettingsAction("API Key", "Gemini ও Groq Key আলাদা সেকশনে পরিচালনা করুন") { settingsSection = "api" }
            SettingsAction("ভয়েস ও ব্যক্তিত্ব", "কণ্ঠ এবং হাসিখুশি / শিক্ষকসহ কথার ধরন বাছাই") { settingsSection = "voice" }
            SettingsAction("Floating Bubble", "অন্য অ্যাপের উপর NEVI-এর ভাসমান শর্টকাট") { settingsSection = "bubble" }
            SettingsAction("অনুমতি ও নিয়ন্ত্রণ", "মাইক্রোফোন, স্ক্রিন শেয়ার ও Android অ্যাপ সেটিংস") { settingsSection = "permissions" }
            SettingRow("অ্যাপ সংস্করণ", "1.7.0 • Voice Agent Foundation")
            Text(
                "NEVI প্রয়োজন অনুযায়ী অনুমতি চাইবে। অপ্রয়োজনীয় ফোন অনুমতি একসঙ্গে চাওয়া হবে না।",
                color = Muted, fontSize = 11.sp, lineHeight = 17.sp
            )
        } else {
            TextButton(onClick = { settingsSection = "main" }) { Text("← সেটিংসে ফিরে যান", color = Cyan) }
        }
        if (settingsSection == "api") {
        Text("AI Provider নির্বাচন", color = Color.White, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp, bottom = 14.dp)) {
            Button(
                onClick = { onProviderChange(AiProvider.GEMINI) },
                colors = ButtonDefaults.buttonColors(containerColor = if (provider == AiProvider.GEMINI) Cyan else PanelSoft)
            ) { Text("Gemini", color = if (provider == AiProvider.GEMINI) Night else Color.White) }
            Button(
                onClick = { onProviderChange(AiProvider.GROQ) },
                colors = ButtonDefaults.buttonColors(containerColor = if (provider == AiProvider.GROQ) Cyan else PanelSoft)
            ) { Text("Groq", color = if (provider == AiProvider.GROQ) Night else Color.White) }
        }
        Text("Gemini API Key", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = geminiKey, onValueChange = { geminiKey = it },
            modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
            placeholder = { Text(if (ApiKeyVault.hasKey(LocalContext.current, AiProvider.GEMINI)) "Key সংরক্ষিত আছে — নতুন Key দিলে প্রতিস্থাপন হবে" else "Gemini API Key লিখুন") },
            singleLine = true, visualTransformation = PasswordVisualTransformation()
        )
        TextButton(onClick = { onDeleteKey(AiProvider.GEMINI) }) { Text("Gemini Key মুছুন", color = Muted) }
        Spacer(Modifier.height(8.dp))
        Text("Groq API Key", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = groqKey, onValueChange = { groqKey = it },
            modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
            placeholder = { Text(if (ApiKeyVault.hasKey(LocalContext.current, AiProvider.GROQ)) "Key সংরক্ষিত আছে — নতুন Key দিলে প্রতিস্থাপন হবে" else "Groq API Key লিখুন") },
            singleLine = true, visualTransformation = PasswordVisualTransformation()
        )
        TextButton(onClick = { onDeleteKey(AiProvider.GROQ) }) { Text("Groq Key মুছুন", color = Muted) }
        Button(
            onClick = { onSaveKeys(geminiKey.trim(), groqKey.trim()); geminiKey = ""; groqKey = "" },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Cyan)
        ) { Text("API Key সংরক্ষণ করুন", color = Night, fontWeight = FontWeight.Bold) }
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            color = Panel, shape = RoundedCornerShape(14.dp)
        ) {
            Column(Modifier.padding(14.dp)) {
                Text("সংযোগের অবস্থা", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(connectionStatus, color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        SettingRow("প্রাথমিক ভাষা", "বাংলা")
        SettingRow("রঙের ধরন", "Dark futuristic")
        SettingRow("অ্যাপ সংস্করণ", "1.7.0 • Voice Agent Foundation")
        SettingRow("মাইক্রোফোন", "ব্যবহারের সময় অনুমতি চাইবে")
        SettingRow("ইন্টারনেট", "AI API ব্যবহারে প্রয়োজন")
        Text(
            "API Key এই ডিভাইসে Android Keystore-ভিত্তিক এনক্রিপশনে রাখা হয়। তবু সরাসরি মোবাইল অ্যাপ থেকে API ব্যবহার করলে Key সম্পূর্ণ গোপন রাখা যায় না। Key কখনো অন্য কারও সঙ্গে শেয়ার করবেন না। API অ্যাকাউন্ট/বিলিং ব্যবস্থাপনা প্রয়োজন হলে অভিভাবক বা অনুমোদিত প্রাপ্তবয়স্কের সহায়তা নিন।",
            color = Muted, fontSize = 11.sp, lineHeight = 17.sp,
            modifier = Modifier.padding(top = 10.dp, bottom = 18.dp)
        )
        } else if (settingsSection == "voice") {
            Text("Gemini কণ্ঠ নির্বাচন", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text("প্রাকৃতিক AI কণ্ঠ; Android-এর রোবট TTS ব্যবহার করা হবে না।", color = Muted, fontSize = 11.sp)
            listOf("Aoede", "Leda", "Kore", "Zephyr").forEach { voice ->
                Button(
                    onClick = { selectedVoice = voice; ApiKeyVault.setVoice(settingsContext, voice) },
                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (selectedVoice == voice) Cyan else PanelSoft)
                ) { Text("$voice ${if (selectedVoice == voice) "✓" else ""}", color = if (selectedVoice == voice) Night else Color.White) }
            }
            Spacer(Modifier.height(18.dp))
            Text("ব্যক্তিত্বের ধরন", color = Color.White, fontWeight = FontWeight.SemiBold)
            listOf("স্বাভাবিক", "হাসিখুশি", "অভিমানী", "রাগী", "শিক্ষক").forEach { mode ->
                Button(
                    onClick = { selectedMode = mode; ApiKeyVault.setMode(settingsContext, mode) },
                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (selectedMode == mode) Cyan else PanelSoft)
                ) { Text("$mode ${if (selectedMode == mode) "✓" else ""}", color = if (selectedMode == mode) Night else Color.White) }
            }
        } else if (settingsSection == "bubble") {
            Text("NEVI Floating Bubble", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text("এই বাটনটি অন্য অ্যাপের উপর দেখা যাবে। চালু করতে Android-এর বিশেষ Display over other apps অনুমতি প্রয়োজন। Bubble শুধু NEVI খুলবে; এটি নিজে থেকে অন্য অ্যাপে কোনো কাজ করবে না।", color = Muted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp, bottom = 14.dp))
            Button(
                onClick = {
                    if (android.provider.Settings.canDrawOverlays(settingsContext)) {
                        settingsContext.startForegroundService(Intent(settingsContext, FloatingBubbleService::class.java))
                    } else {
                        settingsContext.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + settingsContext.packageName)))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Cyan)
            ) { Text(if (android.provider.Settings.canDrawOverlays(settingsContext)) "Floating Bubble চালু করুন" else "Overlay Permission দিন", color = Night) }
            Button(
                onClick = { settingsContext.stopService(Intent(settingsContext, FloatingBubbleService::class.java)) },
                modifier = Modifier.fillMaxWidth().padding(top = 9.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PanelSoft)
            ) { Text("Floating Bubble বন্ধ করুন", color = Color.White) }
            Text("চালু থাকলে স্থায়ী নোটিফিকেশন দেখা যাবে। নোটিফিকেশন থেকেও Bubble বন্ধ করা যাবে।", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp))
        } else if (settingsSection == "permissions") {
            Text("Android অনুমতি ও নিয়ন্ত্রণ", color = Color.White, fontWeight = FontWeight.SemiBold)
            Text("NEVI কেবল চালু করা ফিচারের জন্য প্রয়োজনীয় অনুমতি ব্যবহার করবে। Android-এর নিরাপত্তার কারণে সব অনুমতি একসঙ্গে বা নীরবে দেওয়া যায় না।", color = Muted, fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
            val micGranted = settingsContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val overlayGranted = android.provider.Settings.canDrawOverlays(settingsContext)
            val notificationGranted = Build.VERSION.SDK_INT < 33 || settingsContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            val cameraGranted = settingsContext.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            SettingRow("মাইক্রোফোন", if (micGranted) "অনুমতি দেওয়া" else "অনুমতি প্রয়োজন")
            SettingRow("ক্যামেরা / Flashlight", if (cameraGranted) "অনুমতি দেওয়া" else "Flashlight ফিচারের জন্য অনুমতি প্রয়োজন")
            SettingRow("নোটিফিকেশন", if (notificationGranted) "অনুমতি দেওয়া / প্রয়োজন নেই" else "অনুমতি প্রয়োজন")
            SettingRow("Floating Bubble Overlay", if (overlayGranted) "অনুমতি দেওয়া" else "অনুমতি প্রয়োজন")
            SettingRow("স্ক্রিন শেয়ার", "প্রতিবার শুরুর সময় Android সম্মতি চাইবে")
            SettingRow("Accessibility", if (accessibilityEnabled) "সক্রিয়" else "Android Settings-এ চালু করতে হবে")
            SettingRow("ইন্টারনেট", "Manifest permission • AI সংযোগে প্রয়োজন")
            Button(
                onClick = {
                    val requested = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                    if (Build.VERSION.SDK_INT >= 33) requested.add(Manifest.permission.POST_NOTIFICATIONS)
                    permissionsLauncher.launch(requested.toTypedArray())
                },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Cyan)
            ) { Text("মাইক্রোফোন, ক্যামেরা ও নোটিফিকেশন অনুমতি", color = Night) }
            Button(
                onClick = {
                    settingsContext.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + settingsContext.packageName)))
                },
                modifier = Modifier.fillMaxWidth().padding(top = 9.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PanelSoft)
            ) { Text("Floating Bubble Overlay সেটিংস", color = Color.White) }
            Button(
                onClick = {
                    settingsContext.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                modifier = Modifier.fillMaxWidth().padding(top = 9.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PanelSoft)
            ) { Text("NEVI Accessibility সেটিংস খুলুন", color = Color.White) }
            Button(
                onClick = { accessibilityEnabled = NeviAccessibilityService.isEnabled(settingsContext) },
                modifier = Modifier.fillMaxWidth().padding(top = 9.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PanelSoft)
            ) { Text("Accessibility অবস্থা রিফ্রেশ", color = Color.White) }
            Button(
                onClick = {
                    settingsContext.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + settingsContext.packageName)))
                },
                modifier = Modifier.fillMaxWidth().padding(top = 9.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PanelSoft)
            ) { Text("সব অ্যাপ অনুমতি দেখুন", color = Color.White) }
            Text(permissionFeedback, color = Cyan, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
            Text(
                "Accessibility চালু করলে NEVI আপনার স্পষ্ট লাইভ ভয়েস নির্দেশে Home, Back, Screenshot, দৃশ্যমান non-password লেখা পড়া এবং focused text field-এ লেখা বসানো, কপি বা মুছে ফেলার চেষ্টা করতে পারবে। স্ক্রিন পড়ার অনুরোধে দৃশ্যমান লেখা Gemini-তে পাঠানো হবে। লেখা বসানো বা কপি/মুছতে শুধু focused field ব্যবহৃত হবে। সমর্থিত messaging app-এ খসড়া তৈরির পর আলাদা notification-এ আপনার ‘পাঠান’ নিশ্চিতকরণ ছাড়া Send হবে না; ভুল চ্যাট বা লেখা মিললে NEVI পাঠাবে না। Android Settings-এ আপনাকেই Accessibility চালু করতে হবে.",
                color = Muted, fontSize = 10.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 12.dp, bottom = 18.dp)
            )
        }
    }
}

@Composable
private fun SettingsAction(title: String, description: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).clickable(onClick = onClick),
        color = Panel,
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(description, color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
            }
            Text("›", color = Cyan, fontSize = 24.sp)
        }
    }
}

@Composable
private fun SettingRow(label: String, value: String) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 9.dp),
        color = Panel,
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(value, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun BottomNavigationBar(selected: MainTab, onSelect: (MainTab) -> Unit) {
    Surface(
        color = Color(0xFF0D1422),
        shadowElevation = 14.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = 9.dp,
                    bottom = 9.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                ),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MainTab.entries.forEach { tab ->
                val active = selected == tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(13.dp))
                        .clickable { onSelect(tab) }
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        tab.symbol,
                        color = if (active) Cyan else Muted,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        tab.title,
                        color = if (active) Cyan else Muted,
                        fontSize = 10.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}
