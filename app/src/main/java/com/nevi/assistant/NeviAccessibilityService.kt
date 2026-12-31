package com.nevi.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * User-enabled bridge for explicitly requested, local device navigation actions.
 * No screen contents or accessibility events are collected in the background.
 */
class NeviAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInstance = this
        getSharedPreferences("nevi_accessibility", Context.MODE_PRIVATE)
            .edit().putBoolean("connected", true).apply()
        serviceInfo = serviceInfo.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_VIEW_FOCUSED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Deliberately do not inspect or store other apps' screen content here.
    }

    override fun onInterrupt() = Unit

    // Reads visible non-password text only after an explicit read_screen voice command.
    private fun readVisibleScreen(maxChars: Int = 3500): String? {
        val root = rootInActiveWindow ?: return null
        val output = StringBuilder()
        fun visit(node: AccessibilityNodeInfo?) {
            if (node == null || output.length >= maxChars) return
            try {
                if (!node.isPassword) {
                    val visibleText = node.text?.toString()?.trim().orEmpty()
                    val description = node.contentDescription?.toString()?.trim().orEmpty()
                    val candidate = if (visibleText.isNotBlank()) visibleText else description
                    if (candidate.isNotBlank() && output.indexOf(candidate) < 0) {
                        if (output.isNotEmpty()) output.append(" | ")
                        output.append(candidate.take(maxChars - output.length))
                    }
                }
                for (index in 0 until node.childCount) {
                    if (output.length >= maxChars) break
                    val child = node.getChild(index)
                    visit(child)
                    child?.recycle()
                }
            } catch (_: Exception) {
                // The active app can change while its visible nodes are traversed.
            }
        }
        try {
            visit(root)
        } finally {
            root.recycle()
        }
        return output.toString().trim().takeIf { it.isNotBlank() }
    }

    // Clears only the focused, non-password editable field.
    private fun clearFocusedField(): Boolean {
        val root = rootInActiveWindow ?: return false
        try {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (focused.isPassword || !focused.isEditable) return false
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
                }
                return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            } finally {
                focused.recycle()
            }
        } finally {
            root.recycle()
        }
    }

    // Sends only after the user confirms from NEVI's notification. The active app,
    // focused draft text, and a clearly labelled Send control must all match.
    private fun clickSendForMessage(targetPackage: String, message: String): Boolean {
        val root = rootInActiveWindow ?: return false
        try {
            if (root.packageName?.toString() != targetPackage) return false
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (focused.isPassword || focused.text?.toString()?.trim() != message.trim()) return false
            } finally {
                focused.recycle()
            }

            val sendLabels = setOf("send", "send message", "send now", "পাঠান", "বার্তা পাঠান")
            val sendIds = setOf("send", "send_button", "chat_send_button", "sendbutton")
            fun findSend(node: AccessibilityNodeInfo?, parent: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
                if (node == null) return null
                val label = listOf(
                    node.text?.toString().orEmpty(),
                    node.contentDescription?.toString().orEmpty()
                ).map { it.trim().lowercase() }
                val viewId = node.viewIdResourceName?.substringAfterLast('/')?.lowercase().orEmpty()
                val matches = label.any { it in sendLabels } || viewId in sendIds
                if (matches) {
                    if (node.isClickable) return AccessibilityNodeInfo.obtain(node)
                    if (parent?.isClickable == true) return AccessibilityNodeInfo.obtain(parent)
                }
                for (index in 0 until node.childCount) {
                    val child = node.getChild(index)
                    val found = findSend(child, node)
                    child?.recycle()
                    if (found != null) return found
                }
                return null
            }

            val sendNode = findSend(root, null) ?: return false
            return try {
                sendNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } finally {
                sendNode.recycle()
            }
        } catch (_: Exception) {
            return false
        } finally {
            root.recycle()
        }
    }

    // Copies the full text of the focused, non-password field to Android's clipboard.
    private fun copyFocusedField(): Boolean {
        val root = rootInActiveWindow ?: return false
        try {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (focused.isPassword) return false
                val value = focused.text?.toString().orEmpty()
                if (value.isBlank()) return false
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("NEVI copied text", value))
                return true
            } finally {
                focused.recycle()
            }
        } finally {
            root.recycle()
        }
    }

    // Fills only the currently focused, non-password editable field; never submits it.
    private fun typeIntoFocusedField(text: String): Boolean {
        val clean = text.trim().take(2000)
        if (clean.isEmpty()) return false
        val root = rootInActiveWindow ?: return false
        try {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (focused.isPassword || !focused.isEditable) return false
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, clean)
                }
                return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            } finally {
                focused.recycle()
            }
        } finally {
            root.recycle()
        }
    }

    override fun onDestroy() {
        if (serviceInstance === this) serviceInstance = null
        getSharedPreferences("nevi_accessibility", Context.MODE_PRIVATE)
            .edit().putBoolean("connected", false).apply()
        super.onDestroy()
    }

    companion object {
        @Volatile private var serviceInstance: NeviAccessibilityService? = null

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, NeviAccessibilityService::class.java)
                .flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return Settings.Secure.getInt(
                context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0
            ) == 1 && enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }

        fun readScreen(): String? = serviceInstance?.readVisibleScreen()

        fun typeText(text: String): Boolean = serviceInstance?.typeIntoFocusedField(text) == true

        fun clearFocusedText(): Boolean = serviceInstance?.clearFocusedField() == true

        fun copyFocusedText(): Boolean = serviceInstance?.copyFocusedField() == true

        fun confirmSend(targetPackage: String, message: String): Boolean =
            serviceInstance?.clickSendForMessage(targetPackage, message) == true

        fun perform(action: String): Boolean {
            val service = serviceInstance ?: return false
            val globalAction = when (action) {
                "home" -> GLOBAL_ACTION_HOME
                "back" -> GLOBAL_ACTION_BACK
                "recents" -> GLOBAL_ACTION_RECENTS
                "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
                "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
                "screenshot" -> GLOBAL_ACTION_TAKE_SCREENSHOT
                else -> return false
            }
            return service.performGlobalAction(globalAction)
        }
    }
}
