package io.github.tsjworldcode.hailuome

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.tsjworldcode.hailuome.ui.theme.HailuoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HailuoTheme {
                HailuoApp()
            }
        }
    }
}
