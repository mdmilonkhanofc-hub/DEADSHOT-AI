package com.deadshot.ai
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.deadshot.ai.ui.DeadshotApp
import com.deadshot.ai.ui.DeadshotTheme
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as DeadshotApplication).container
        setContent { DeadshotTheme { DeadshotApp(container) } }
    }
}
