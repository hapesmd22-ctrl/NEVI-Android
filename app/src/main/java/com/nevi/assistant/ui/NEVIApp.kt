package com.nevi.assistant.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.nevi.assistant.ai.LocalAi
import com.nevi.assistant.ai.OfflineVoice
import kotlinx.coroutines.launch

private val Night = Color(0xFF080B14)
private val Panel = Color(0xFF121A2A)
private val PanelSoft = Color(0xFF18243A)
private val Cyan = Color(0xFF80DEEA)
private val Muted = Color(0xFF9AAAC2)

private data class ChatMessage(val text: String, val fromUser: Boolean)

private enum class MainTab(val title: String, val symbol: String) {
    CHAT("চ্যাট", "✦"),
    EXPLORE("এক্সপ্লোর", "⌕"),
    SETTINGS("সেটিংস", "⚙")
}

@Composable
fun NEVIApp() {
    var selectedTab by remember { mutableStateOf(MainTab.CHAT) }
    var prompt by remember { mutableStateOf("") }
    var showStatus by remember { mutableStateOf(false) }
    var modelStatus by remember { mutableStateOf("লোকাল মডেল প্রস্তুত হচ্ছে…") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages = remember {
        mutableStateListOf(
            ChatMessage("আসসালামু আলাইকুম! আমি NEVI। কীভাবে সাহায্য করতে পারি?", false)
        )
    }
    val submitMessage: (String) -> Unit = { raw ->
        val clean = raw.trim()
        if (clean.isNotEmpty()) {
            messages.add(ChatMessage(clean, true))
            messages.add(ChatMessage("NEVI উত্তর তৈরি করছে…", false))
            scope.launch {
                val answer = try { LocalAi.answer(clean) }
                catch (e: Exception) { "উত্তর তৈরি করা যায়নি: " + (e.message ?: "অজানা সমস্যা") }
                val pendingIndex = messages.indexOfLast { !it.fromUser && it.text == "NEVI উত্তর তৈরি করছে…" }
                if (pendingIndex >= 0) messages[pendingIndex] = ChatMessage(answer, false)
                OfflineVoice.speak(answer)
            }
        }
    }
    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) submitMessage(spoken)
    }
    val startSpeechRecognition = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn-BD")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "বাংলায় কথা বলুন")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try { speechLauncher.launch(intent) }
        catch (_: Exception) { modelStatus = "এই ডিভাইসে Speech Recognition সার্ভিস পাওয়া যায়নি" }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startSpeechRecognition()
        else modelStatus = "ভয়েস ব্যবহারের জন্য মাইক্রোফোন অনুমতি প্রয়োজন"
    }
    val onMicClick = {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startSpeechRecognition()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    LaunchedEffect(Unit) {
        OfflineVoice.initialize(context.applicationContext)
        modelStatus = try { LocalAi.prepare(context.applicationContext) }
        catch (e: Exception) { "লোকাল AI চালু হয়নি: " + (e.message ?: "অজানা সমস্যা") }
    }

    Scaffold(
        containerColor = Night,
        contentWindowInsets = WindowInsets.ime,
        bottomBar = {
            BottomNavigationBar(
                selected = selectedTab,
                onSelect = { selectedTab = it }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF111C32), Night, Night)
                    )
                )
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                MainTab.CHAT -> ChatScreen(
                    messages = messages,
                    prompt = prompt,
                    onPromptChange = { prompt = it },
                    onSend = {
                        submitMessage(prompt)
                        prompt = ""
                    },
                    onMicClick = onMicClick,
                    onQuickPrompt = { prompt = it },
                    showStatus = showStatus,
                    modelStatus = modelStatus,
                    onStatusClick = { showStatus = !showStatus }
                )
                MainTab.EXPLORE -> ExploreScreen(
                    onPrompt = {
                        selectedTab = MainTab.CHAT
                        prompt = it
                    }
                )
                MainTab.SETTINGS -> SettingsScreen(
                    onStatusClick = { showStatus = !showStatus },
                    showStatus = showStatus,
                    modelStatus = modelStatus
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
            "NEVI • API Key ছাড়া লোকাল AI",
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
            Text("NEVI Offline AI • 1.1.0", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
private fun ExploreScreen(onPrompt: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 18.dp)
    ) {
        Text("এক্সপ্লোর", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("NEVI দিয়ে কী কী করতে পারবেন", color = Muted, fontSize = 13.sp)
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
private fun SettingsScreen(onStatusClick: () -> Unit, showStatus: Boolean, modelStatus: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(18.dp)
    ) {
        Text("সেটিংস", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("NEVI অভিজ্ঞতা ও অ্যাপের তথ্য", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(20.dp))
        SettingRow("প্রাথমিক ভাষা", "বাংলা")
        SettingRow("রঙের ধরন", "Dark futuristic")
        SettingRow("অ্যাপ সংস্করণ", "1.1.0 • Offline AI")
        SettingRow("AI সংযোগ", "লোকাল মডেল • API Key নেই")
        SettingRow("মডেল", "Qwen3 0.6B • Q4_K_M")
        SettingRow("মডেলের অবস্থা", modelStatus)
        SettingRow("অফলাইন ভয়েস", OfflineVoice.status)
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clickable(onClick = onStatusClick),
            color = Panel,
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("সিস্টেমের অবস্থা", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(
                    if (showStatus) modelStatus else "বিস্তারিত দেখতে চাপ দিন",
                    color = Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "গোপনীয়তা: প্রয়োজনীয় অনুমতি ছাড়া NEVI মাইক্রোফোন, ক্যামেরা বা স্ক্রিন ব্যবহার করবে না।",
            color = Muted,
            fontSize = 11.sp,
            lineHeight = 17.sp
        )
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
