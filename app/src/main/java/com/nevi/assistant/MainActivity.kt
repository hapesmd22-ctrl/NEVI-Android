package com.nevi.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.nevi.assistant.ui.NEVIApp
import com.nevi.assistant.ui.theme.NEVITheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NEVITheme {
                NEVIApp()
            }
        }
    }
}
