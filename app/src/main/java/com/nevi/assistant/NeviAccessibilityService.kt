package com.nevi.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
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
