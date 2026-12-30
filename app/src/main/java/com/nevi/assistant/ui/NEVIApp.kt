package com.nevi.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween

@Composable
fun NEVIApp() {
    var prompt by remember { mutableStateOf("") }
    var response by remember { mutableStateOf("আমি NEVI। আপনার সহকারী অভিজ্ঞতার ভিত্তি প্রস্তুত হচ্ছে।") }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            androidx.compose.ui.graphics.Color(0xFF101A31),
                            androidx.compose.ui.graphics.Color(0xFF080B14),
                            androidx.compose.ui.graphics.Color(0xFF080B14)
                        )
                    )
                )
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("NEVI", fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 4.sp)
                Text("FOUNDATION 01", color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, letterSpacing = 1.5.sp)
            }

            Spacer(Modifier.height(42.dp))
            NeviOrb()
            Spacer(Modifier.height(28.dp))
            Text("আপনার AI সহকারী", fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "কথা বলুন, লিখুন—NEVI প্রস্তুত হচ্ছে",
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                fontSize = 14.sp
            )
            Spacer(Modifier.height(30.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = androidx.compose.ui.graphics.Color(0xFF121B2B),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    response,
                    modifier = Modifier.padding(18.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 23.sp
                )
            }

            Spacer(Modifier.weight(1f))
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("এখানে লিখুন…") },
                shape = RoundedCornerShape(18.dp),
                maxLines = 3
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    response = if (prompt.isBlank()) {
                        "আপনার বার্তাটি লিখুন। AI সংযোগ পরবর্তী মাইলস্টোনে যুক্ত হবে।"
                    } else {
                        "আপনার বার্তা গ্রহণ করা হয়েছে: “$prompt”\n\nএটি এখন Foundation demo mode। বাস্তব AI উত্তর দিতে নিরাপদ backend সংযোগ প্রয়োজন।"
                    }
                    prompt = ""
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("শুরু করুন", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = { response = "NEVI Foundation 1.0.0 • AI provider এখনো সংযুক্ত নয়।" }) {
                Text("অ্যাপের অবস্থা", color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun NeviOrb() {
    val transition = rememberInfiniteTransition(label = "nevi-orb")
    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb-pulse"
    )
    Box(
        modifier = Modifier
            .size(184.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(
                        androidx.compose.ui.graphics.Color(0xFFB9F7FF).copy(alpha = 0.95f),
                        androidx.compose.ui.graphics.Color(0xFF4DD0E1).copy(alpha = 0.75f),
                        androidx.compose.ui.graphics.Color(0xFF536DFE).copy(alpha = 0.45f),
                        androidx.compose.ui.graphics.Color.Transparent
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size((104 * pulse).dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            androidx.compose.ui.graphics.Color(0xFFE0FBFF),
                            androidx.compose.ui.graphics.Color(0xFF55DDEB),
                            androidx.compose.ui.graphics.Color(0xFF675BFF)
                        )
                    )
                )
        )
    }
}
