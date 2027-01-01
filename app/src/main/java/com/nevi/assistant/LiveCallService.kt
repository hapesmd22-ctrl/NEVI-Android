package com.nevi.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Base64
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.nevi.assistant.ai.AiProvider
import com.nevi.assistant.ai.ApiKeyVault
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * User-started, persistent Gemini Live voice session.
 * Audio input is 16 kHz mono PCM16; model audio output is 24 kHz mono PCM16.
 */
class LiveCallService : Service() {
    private val running = AtomicBoolean(false)
    private val client by lazy { OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build() }
    private var socket: WebSocket? = null
    private var recorder: AudioRecord? = null
    private var player: AudioTrack? = null
    private var audioThread: Thread? = null
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var projectionThread: HandlerThread? = null
    private var projectionHandler: Handler? = null
    private var frameRunnable: Runnable? = null
    private var callConnected = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_END -> {
                stopCall()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CONFIRM_SEND -> {
                confirmPendingSend()
                if (!running.get()) stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_CANCEL_SEND -> {
                cancelPendingSend()
                if (!running.get()) stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_SHARE_SCREEN -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val data = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (data != null && resultCode == android.app.Activity.RESULT_OK) startScreenShare(resultCode, data)
                return START_STICKY
            }
            ACTION_START, null -> {
                if (!running.get()) {
                    startForegroundCall()
                    startLiveConnection()
                }
            }
        }
        return START_STICKY
    }

    private fun startForegroundCall() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "NEVI Live Call", NotificationManager.IMPORTANCE_LOW)
        )
        val openPending = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getService(
            this, 1, Intent(this, LiveCallService::class.java).setAction(ACTION_END),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle("NEVI লাইভ কল")
            .setContentText("NEVI-এর সঙ্গে লাইভ ভয়েস সংযোগ চলছে")
            .setContentIntent(openPending)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "কল শেষ করুন", stopPending)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        running.set(true)
        persistCallState(true)
    }

    private fun startLiveConnection() {
        val key = ApiKeyVault.getKey(applicationContext, AiProvider.GEMINI)
        if (key.isNullOrBlank()) {
            updateNotification("Gemini API Key নেই — সেটিংসে যোগ করুন")
            stopCall()
            stopSelf()
            return
        }
        val encodedKey = URLEncoder.encode(key, "UTF-8")
        val request = Request.Builder()
            .url("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$encodedKey")
            .build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val setup = JSONObject().put("setup", JSONObject()
                    .put("model", "models/gemini-4-live")
                    .put("generationConfig", JSONObject()
                        .put("responseModalities", JSONArray().put("AUDIO"))
                        .put("speechConfig", JSONObject().put("voiceConfig", JSONObject()
                            .put("prebuiltVoiceConfig", JSONObject().put("voiceName", ApiKeyVault.getVoice(applicationContext))))))
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject()
                        .put("text", "তুমি NEVI, ব্যবহারকারীর ব্যক্তিগত AI সহকারী। স্বাভাবিক ও সংক্ষিপ্ত বাংলায় কথা বলবে। ব্যবহারকারী কথা শেষ করলে উত্তর দেবে। ব্যক্তিত্বের ধরন: ${ApiKeyVault.getMode(applicationContext)}। ব্যবহারকারী স্পষ্টভাবে ফোনে কোনো কাজ করতে বললে ঘোষিত tool ব্যবহার করবে। Flashlight কেবল ব্যবহারকারীর স্পষ্ট চালু/বন্ধ নির্দেশে বদলাবে। কাজ সফল হয়েছে বলার আগে tool result দেখবে। কেবল read_screen নির্দেশ পেলে তখনই দৃশ্যমান non-password লেখা পড়বে; কেবল type_text, clear_focused_text বা copy_focused_text নির্দেশ পেলে focused non-password field-এ কাজ করবে। বার্তা পাঠাতে হলে আগে focused field-এ খসড়া বসিয়ে request_send_confirmation চালাবে; ব্যবহারকারী আলাদা notification-এ পাঠানোর বোতাম না চাপা পর্যন্ত কিছু পাঠাবে না। কোনো Send/Post/Enter action নিজে থেকে করবে না।"))))
                    .put("tools", JSONArray().put(JSONObject().put("functionDeclarations", JSONArray()
                        .put(JSONObject().put("name", "go_home").put("description", "ব্যবহারকারীর অনুরোধে Home screen-এ যাবে").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject())))
                        .put(JSONObject().put("name", "go_back").put("description", "ব্যবহারকারীর অনুরোধে Back করবে").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject())))
                        .put(JSONObject().put("name", "take_screenshot").put("description", "ব্যবহারকারীর অনুরোধে screenshot নেবে").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject())))
                        .put(JSONObject().put("name", "open_app").put("description", "সমর্থিত ইনস্টল করা অ্যাপ খুলবে").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject().put("app", JSONObject().put("type", "STRING").put("description", "youtube, whatsapp, facebook, telegram, messenger, imo, instagram, chrome, settings"))).put("required", JSONArray().put("app"))))
                        .put(JSONObject().put("name", "search_youtube").put("description", "YouTube-এ ব্যবহারকারীর বলা ভিডিও বা বিষয় খুঁজবে").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject().put("query", JSONObject().put("type", "STRING"))).put("required", JSONArray().put("query"))))
                        .put(JSONObject().put("name", "set_flashlight").put("description", "ব্যবহারকারীর স্পষ্ট নির্দেশে ফোনের Flashlight চালু বা বন্ধ করবে").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject().put("enabled", JSONObject().put("type", "BOOLEAN"))).put("required", JSONArray().put("enabled"))))
                        .put(JSONObject().put("name", "read_screen").put("description", "ব্যবহারকারী স্পষ্টভাবে চাইলে বর্তমান স্ক্রিনের দৃশ্যমান non-password লেখা পড়বে").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject())))
                        .put(JSONObject().put("name", "type_text").put("description", "ব্যবহারকারীর বলা লেখা focused editable field-এর বর্তমান লেখা replace করে বসাবে; কোনো Send বা Submit করবে না").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject().put("text", JSONObject().put("type", "STRING"))).put("required", JSONArray().put("text"))))
                        .put(JSONObject().put("name", "clear_focused_text").put("description", "ব্যবহারকারীর স্পষ্ট নির্দেশে focused non-password text field খালি করবে").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject())))
                        .put(JSONObject().put("name", "copy_focused_text").put("description", "ব্যবহারকারীর স্পষ্ট নির্দেশে focused non-password field-এর লেখা clipboard-এ কপি করবে").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject())))
                        .put(JSONObject().put("name", "request_send_confirmation").put("description", "সমর্থিত messaging app-এ বর্তমানে focused draft-এর জন্য user-confirmation notification দেখাবে; নিজে থেকে পাঠাবে না").put("parameters", JSONObject().put("type", "OBJECT").put("properties", JSONObject().put("app", JSONObject().put("type", "STRING").put("description", "whatsapp, telegram, messenger, imo, instagram")).put("message", JSONObject().put("type", "STRING"))).put("required", JSONArray().put("app").put("message"))))
                    )))
                )
                webSocket.send(setup.toString())
                updateNotification("Gemini Live-এর সঙ্গে সংযোগ হচ্ছে…")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val message = JSONObject(text)
                    if (message.has("setupComplete")) {
                        callConnected = true
                        persistCallConnected(true)
                        startAudioCapture()
                        updateNotification("লাইভ কল সংযুক্ত — কথা বলুন")
                        webSocket.send(JSONObject().put("realtimeInput", JSONObject().put(
                            "text", "আমি NEVI। বাংলায় কথা বলুন, আমি শুনছি।"
                        )).toString())
                    }
                    if (message.has("toolCall")) {
                        handleToolCall(message.optJSONObject("toolCall") ?: JSONObject())
                    }
                    val serverContent = message.optJSONObject("serverContent")
                    if (serverContent?.optBoolean("interrupted") == true) {
                        runCatching {
                            player?.pause()
                            player?.flush()
                            player?.play()
                        }
                    }
                    val parts = serverContent?.optJSONObject("modelTurn")?.optJSONArray("parts")
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val inline = parts.optJSONObject(i)?.optJSONObject("inlineData")
                            val encoded = inline?.optString("data").orEmpty()
                            if (encoded.isNotBlank()) {
                                val pcm = Base64.decode(encoded, Base64.DEFAULT)
                                player?.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING)
                            }
                        }
                    }
                    val error = message.optJSONObject("error")
                    if (error != null) updateNotification("Live API সমস্যা: ${error.optString("message").take(90)}")
                }.onFailure { updateNotification("লাইভ অডিও প্রসেসিং সমস্যা হয়েছে") }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                updateNotification("লাইভ সংযোগ ব্যর্থ: ${t.message?.take(90) ?: "নেটওয়ার্ক সমস্যা"}")
                stopCall()
                stopSelf()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (running.get()) {
                    updateNotification("লাইভ সংযোগ বন্ধ হয়েছে")
                    stopCall()
                    stopSelf()
                }
            }
        })
    }


    private fun handleToolCall(toolCall: JSONObject) {
        val calls = toolCall.optJSONArray("functionCalls") ?: return
        val responses = JSONArray()
        for (index in 0 until calls.length()) {
            val call = calls.optJSONObject(index) ?: continue
            val name = call.optString("name")
            val id = call.optString("id")
            val args = call.optJSONObject("args") ?: JSONObject()
            val result = runCatching {
                when (name) {
                    "go_home" -> {
                        check(NeviAccessibilityService.perform("home")) {
                            "NEVI Accessibility চালু নেই। Android Settings-এ গিয়ে নিজে enable করুন।"
                        }
                        "Home screen খোলা হয়েছে"
                    }
                    "go_back" -> {
                        check(NeviAccessibilityService.perform("back")) { "Accessibility চালু নেই বা Back action ব্যর্থ হয়েছে" }
                        "Back action সম্পন্ন"
                    }
                    "take_screenshot" -> {
                        check(NeviAccessibilityService.perform("screenshot")) { "Screenshot-এর জন্য NEVI Accessibility enable করতে হবে" }
                        "Android screenshot action চালানো হয়েছে"
                    }
                    "open_app" -> {
                        val app = args.optString("app").lowercase()
                        val packages = mapOf(
                            "youtube" to "com.google.android.youtube",
                            "whatsapp" to "com.whatsapp",
                            "facebook" to "com.facebook.katana",
                            "telegram" to "org.telegram.messenger",
                            "messenger" to "com.facebook.orca",
                            "imo" to "com.imo.android.imoim",
                            "instagram" to "com.instagram.android",
                            "chrome" to "com.android.chrome",
                            "settings" to "com.android.settings"
                        )
                        val packageName = packages[app] ?: error("এই অ্যাপটি এখন সমর্থিত নয়")
                        val launch = packageManager.getLaunchIntentForPackage(packageName)
                            ?: error("অ্যাপটি ইনস্টল করা নেই")
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(launch)
                        "$app খোলা হয়েছে"
                    }
                    "read_screen" -> {
                        val screenText = NeviAccessibilityService.readScreen()
                            ?: error("স্ক্রিন পড়া যায়নি। NEVI Accessibility চালু আছে কি না দেখুন এবং দৃশ্যমান স্ক্রিন খুলুন।")
                        JSONObject().put("screen_text", screenText)
                    }
                    "type_text" -> {
                        val textToType = args.optString("text")
                        require(textToType.isNotBlank()) { "লেখার জন্য text খালি" }
                        check(NeviAccessibilityService.typeText(textToType)) {
                            "কোনো উপযুক্ত focused text field পাওয়া যায়নি। Password field-এ লেখা বসানো হয় না।"
                        }
                        "লেখা focused field-এ বসানো হয়েছে; কোনো মেসেজ পাঠানো হয়নি"
                    }
                    "clear_focused_text" -> {
                        check(NeviAccessibilityService.clearFocusedText()) {
                            "কোনো উপযুক্ত focused non-password text field পাওয়া যায়নি"
                        }
                        "Focused text field খালি করা হয়েছে"
                    }
                    "copy_focused_text" -> {
                        check(NeviAccessibilityService.copyFocusedText()) {
                            "কপি করার মতো focused non-password text পাওয়া যায়নি"
                        }
                        "Focused field-এর লেখা clipboard-এ কপি করা হয়েছে"
                    }
                    "request_send_confirmation" -> {
                        val app = args.optString("app")
                        val message = args.optString("message").trim()
                        require(message.isNotBlank()) { "বার্তা খালি" }
                        require(message.length <= 2000) { "বার্তা ২০০০ অক্ষরের বেশি হতে পারবে না" }
                        requestSendConfirmation(app, message)
                        "বার্তা প্রস্তুত। NEVI notification-এ পাঠানোর বোতাম চাপলে পাঠানো হবে; এখনো পাঠানো হয়নি।"
                    }
                    "set_flashlight" -> {
                        val enabled = args.optBoolean("enabled", false)
                        val cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
                        val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                            cameraManager.getCameraCharacteristics(id)
                                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                        } ?: error("এই ফোনে Flashlight hardware পাওয়া যায়নি")
                        cameraManager.setTorchMode(cameraId, enabled)
                        getSharedPreferences("nevi_device_controls", Context.MODE_PRIVATE)
                            .edit().putBoolean("flashlight_on", enabled).apply()
                        if (enabled) "Flashlight চালু হয়েছে" else "Flashlight বন্ধ হয়েছে"
                    }
                    "search_youtube" -> {
                        val query = args.optString("query").trim()
                        require(query.isNotBlank()) { "YouTube search query খালি" }
                        val uri = android.net.Uri.parse(
                            "https://www.youtube.com/results?search_query=" +
                                URLEncoder.encode(query, "UTF-8")
                        )
                        startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        "YouTube-এ $query খোঁজা হয়েছে"
                    }
                    else -> error("এই command NEVI সমর্থন করে না")
                }
            }
            val response = if (result.isSuccess) {
                JSONObject().put("status", "ok").put("retryable", false)
                    .put("message", result.getOrNull())
            } else {
                JSONObject().put("status", "error").put("retryable", false)
                    .put("message", result.exceptionOrNull()?.message ?: "কাজটি করা যায়নি")
            }
            responses.put(JSONObject().put("name", name).put("id", id).put("response", response))
        }
        if (responses.length() > 0) {
            socket?.send(JSONObject().put("toolResponse",
                JSONObject().put("functionResponses", responses)).toString())
        }
    }

    private fun requestSendConfirmation(app: String, message: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) error("বার্তা পাঠানোর নিশ্চিতকরণ দেখাতে Notification permission প্রয়োজন")

        val targets = mapOf(
            "whatsapp" to ("com.whatsapp" to "WhatsApp"),
            "telegram" to ("org.telegram.messenger" to "Telegram"),
            "messenger" to ("com.facebook.orca" to "Messenger"),
            "imo" to ("com.imo.android.imoim" to "IMO"),
            "instagram" to ("com.instagram.android" to "Instagram")
        )
        val target = targets[app.trim().lowercase()] ?: error("এই messaging app-এর send confirmation এখন সমর্থিত নয়")
        runCatching { packageManager.getApplicationInfo(target.first, 0) }
            .getOrElse { error("${target.second} ইনস্টল করা নেই") }
        val manager = getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) error("NEVI notification বন্ধ আছে; Android Settings থেকে চালু করুন")
        val prefs = getSharedPreferences("nevi_pending_send", Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("pending", true)
            .putString("package", target.first)
            .putString("app_label", target.second)
            .putString("message", message)
            .putLong("created_at", System.currentTimeMillis())
            .apply()

        manager.createNotificationChannel(
            NotificationChannel(SEND_CHANNEL_ID, "NEVI Message Confirmation", NotificationManager.IMPORTANCE_HIGH)
        )
        val confirmPending = PendingIntent.getService(
            this, 1602, Intent(this, LiveCallService::class.java).setAction(ACTION_CONFIRM_SEND),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelPending = PendingIntent.getService(
            this, 1603, Intent(this, LiveCallService::class.java).setAction(ACTION_CANCEL_SEND),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = "অ্যাপ: ${target.second}\nবার্তা:\n$message\n\nআপনি সঠিক চ্যাট ও লেখা যাচাই করে ‘পাঠান’ চাপলে তবেই NEVI পাঠানোর চেষ্টা করবে। ২ মিনিটের মধ্যে নিশ্চিত না করলে অনুরোধ বাতিল হবে।"
        val notification = NotificationCompat.Builder(this, SEND_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("NEVI: বার্তা পাঠানোর আগে নিশ্চিত করুন")
            .setContentText("অ্যাপ: ${target.second} • এখনো পাঠানো হয়নি")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setTimeoutAfter(120_000L)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(android.R.drawable.ic_menu_send, "পাঠান", confirmPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "বাতিল", cancelPending)
            .build()
        manager.notify(SEND_CONFIRMATION_NOTIFICATION_ID, notification)
    }

    private fun confirmPendingSend() {
        val prefs = getSharedPreferences("nevi_pending_send", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("pending", false)) {
            getSystemService(NotificationManager::class.java).cancel(SEND_CONFIRMATION_NOTIFICATION_ID)
            if (running.get()) updateNotification("পাঠানোর কোনো pending অনুরোধ নেই")
            return
        }
        val createdAt = prefs.getLong("created_at", 0L)
        val targetPackage = prefs.getString("package", "").orEmpty()
        val message = prefs.getString("message", "").orEmpty()
        val appLabel = prefs.getString("app_label", "অ্যাপ").orEmpty()
        prefs.edit().clear().apply()
        getSystemService(NotificationManager::class.java).cancel(SEND_CONFIRMATION_NOTIFICATION_ID)

        val success = System.currentTimeMillis() - createdAt <= 120_000L &&
            targetPackage.isNotBlank() && message.isNotBlank() &&
            NeviAccessibilityService.confirmSend(targetPackage, message)
        val status = if (success) {
            "$appLabel-এ Send বোতাম চাপা হয়েছে; delivery status অ্যাপে যাচাই করুন।"
        } else {
            "বার্তা পাঠানো হয়নি। সঠিক চ্যাট, খসড়া ও Send বোতাম মেলেনি; নিজে যাচাই করুন।"
        }
        showSendStatus(status)
        if (running.get()) updateNotification(status)
    }

    private fun cancelPendingSend() {
        getSharedPreferences("nevi_pending_send", Context.MODE_PRIVATE).edit().clear().apply()
        getSystemService(NotificationManager::class.java).cancel(SEND_CONFIRMATION_NOTIFICATION_ID)
        showSendStatus("বার্তা পাঠানোর অনুরোধ বাতিল করা হয়েছে")
        if (running.get()) updateNotification("বার্তা পাঠানোর অনুরোধ বাতিল করা হয়েছে")
    }

    private fun showSendStatus(message: String) {
        val manager = getSystemService(NotificationManager::class.java)
        val notification = NotificationCompat.Builder(this, SEND_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("NEVI: বার্তার অবস্থা")
            .setContentText(message)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .build()
        manager.notify(SEND_CONFIRMATION_NOTIFICATION_ID, notification)
    }

    private fun startAudioCapture() {
        if (!running.get() || audioThread != null) return
        val minSize = AudioRecord.getMinBufferSize(
            INPUT_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minSize <= 0) {
            updateNotification("এই ডিভাইসে মাইক্রোফোন চালু করা যায়নি")
            return
        }
        val bufferSize = maxOf(minSize * 2, 6400)
        val audioRecord = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            INPUT_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )
        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            updateNotification("মাইক্রোফোন প্রস্তুত করা যায়নি")
            return
        }
        val minOutput = AudioTrack.getMinBufferSize(
            OUTPUT_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        player = AudioTrack.Builder()
            .setAudioAttributes(android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(OUTPUT_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(minOutput * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        player?.play()
        recorder = audioRecord
        audioRecord.startRecording()
        audioThread = Thread {
            val buffer = ByteArray(3200)
            while (running.get() && !Thread.currentThread().isInterrupted) {
                val count = audioRecord.read(buffer, 0, buffer.size)
                if (count > 0) {
                    val data = Base64.encodeToString(buffer.copyOf(count), Base64.NO_WRAP)
                    val packet = JSONObject().put("realtimeInput", JSONObject().put(
                        "audio", JSONObject()
                            .put("mimeType", "audio/pcm;rate=16000")
                            .put("data", data)
                    ))
                    if (socket?.send(packet.toString()) != true) break
                }
            }
        }.apply { name = "NEVI-Live-Microphone"; start() }
    }

    private fun startScreenShare(resultCode: Int, data: Intent) {
        if (!callConnected) {
            updateNotification("আগে লাইভ কল সংযুক্ত করুন")
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.sym_call_incoming)
                    .setContentTitle("NEVI লাইভ কল ও স্ক্রিন শেয়ার")
                    .setContentText("আপনার স্ক্রিন Gemini Live-এ পাঠানো হচ্ছে")
                    .setOngoing(true).build()
                startForeground(
                    NOTIFICATION_ID, notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            }
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mediaProjection = manager.getMediaProjection(resultCode, data)
                ?: run {
                    updateNotification("Android স্ক্রিন শেয়ার সেশন তৈরি করতে পারেনি")
                    return
                }
            projection = mediaProjection
            val thread = HandlerThread("NEVI-Screen-Share").apply { start() }
            projectionThread = thread
            val handler = Handler(thread.looper)
            projectionHandler = handler
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
            val scale = minOf(1f, 768f / maxOf(metrics.widthPixels, metrics.heightPixels).toFloat())
            val width = (metrics.widthPixels * scale).toInt().coerceAtLeast(1)
            val height = (metrics.heightPixels * scale).toInt().coerceAtLeast(1)
            val density = metrics.densityDpi
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            mediaProjection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopScreenShare() }
            }, handler)
            virtualDisplay = mediaProjection.createVirtualDisplay(
                "NEVI Screen Share", width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, handler
            )
            val runnable = object : Runnable {
                override fun run() {
                    val image = runCatching { reader.acquireLatestImage() }.getOrNull()
                    if (image != null) {
                        try {
                            val plane = image.planes[0]
                            val pixelStride = plane.pixelStride
                            val rowStride = plane.rowStride
                            val paddedWidth = rowStride / pixelStride
                            val bitmap = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
                            bitmap.copyPixelsFromBuffer(plane.buffer)
                            val cropped = Bitmap.createBitmap(bitmap, 0, 0, width, height)
                            val output = ByteArrayOutputStream()
                            cropped.compress(Bitmap.CompressFormat.JPEG, 62, output)
                            val encoded = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
                            val packet = JSONObject().put("realtimeInput", JSONObject().put(
                                "video", JSONObject()
                                    .put("mimeType", "image/jpeg")
                                    .put("data", encoded)
                            ))
                            socket?.send(packet.toString())
                            if (cropped !== bitmap) cropped.recycle()
                            bitmap.recycle()
                        } catch (_: Exception) {
                            updateNotification("স্ক্রিন ফ্রেম পাঠানো যায়নি")
                        } finally {
                            image.close()
                        }
                    }
                    if (projection != null && running.get()) handler.postDelayed(this, 1000L)
                }
            }
            frameRunnable = runnable
            handler.post(runnable)
            updateNotification("লাইভ কল চলছে • স্ক্রিন শেয়ার চালু")
        } catch (error: Exception) {
            updateNotification("স্ক্রিন শেয়ার চালু হয়নি: ${error.message?.take(70) ?: "অনুমতি/ডিভাইস সমস্যা"}")
            stopScreenShare()
        }
    }

    private fun stopScreenShare() {
        frameRunnable?.let { projectionHandler?.removeCallbacks(it) }
        frameRunnable = null
        val oldProjection = projection
        projection = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { oldProjection?.stop() }
        projectionThread?.quitSafely()
        projectionThread = null
        projectionHandler = null
        if (running.get()) updateNotification("লাইভ কল চলছে • স্ক্রিন শেয়ার বন্ধ")
    }

    private fun persistCallState(active: Boolean) {
        getSharedPreferences("nevi_live_call", Context.MODE_PRIVATE).edit()
            .putBoolean("active", active)
            .putBoolean("connected", false)
            .apply()
    }

    private fun persistCallConnected(connected: Boolean) {
        getSharedPreferences("nevi_live_call", Context.MODE_PRIVATE).edit()
            .putBoolean("connected", connected).apply()
    }

    private fun updateNotification(message: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle("NEVI লাইভ কল")
            .setContentText(message)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "কল শেষ করুন",
                PendingIntent.getService(this, 1, Intent(this, LiveCallService::class.java).setAction(ACTION_END),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun stopCall() {
        if (!running.getAndSet(false)) return
        persistCallState(false)
        stopScreenShare()
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        audioThread?.interrupt()
        audioThread = null
        runCatching { player?.pause() }
        runCatching { player?.flush() }
        runCatching { player?.release() }
        player = null
        callConnected = false
        socket?.close(1000, "User ended call")
        socket = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        stopCall()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.nevi.assistant.action.START_LIVE_CALL"
        const val ACTION_END = "com.nevi.assistant.action.END_LIVE_CALL"
        const val ACTION_SHARE_SCREEN = "com.nevi.assistant.action.SHARE_SCREEN"
        const val ACTION_CONFIRM_SEND = "com.nevi.assistant.action.CONFIRM_SEND"
        const val ACTION_CANCEL_SEND = "com.nevi.assistant.action.CANCEL_SEND"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        private const val CHANNEL_ID = "nevi_live_call"
        private const val NOTIFICATION_ID = 1601
        private const val SEND_CONFIRMATION_NOTIFICATION_ID = 1602
        private const val SEND_CHANNEL_ID = "nevi_message_confirmation"
        private const val INPUT_RATE = 16000
        private const val OUTPUT_RATE = 24000
    }
}
