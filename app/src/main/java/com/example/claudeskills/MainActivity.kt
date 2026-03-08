package com.example.claudeskills

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.claudeskills.core.navigation.NavGraph
import com.example.claudeskills.core.ui.theme.ClaudeSkillsTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ClaudeSkillsTheme {
                NavGraph()
            }
        }
    }
}
