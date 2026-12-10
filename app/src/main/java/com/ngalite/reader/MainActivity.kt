package com.ngalite.reader

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ngalite.reader.data.SessionStore
import com.ngalite.reader.ui.NgaLiteApp

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val session = SessionStore(applicationContext)
        val startWithLogin = intent?.getStringExtra("screen") == "login"
        val startThreadId = intent?.getStringExtra("tid")?.toLongOrNull()
        val startVideoUrl = intent?.getStringExtra("video")
        setContent {
            NgaLiteApp(session, startWithLogin, startThreadId, startVideoUrl)
        }
    }
}
