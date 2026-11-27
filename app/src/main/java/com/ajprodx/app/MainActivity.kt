package com.ajprodx.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val perms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Ble.start(applicationContext)
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        val p = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 31) {
            p += Manifest.permission.BLUETOOTH_SCAN
            p += Manifest.permission.BLUETOOTH_CONNECT
        }
        perms.launch(p.toTypedArray())
        setContent { App() }
    }
}

private val Gray = Color(0xFF8A8A8A)

@Composable
fun App() {
    var splash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(3200); splash = false }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (splash) Splash() else Main()
    }
}

@Composable
fun Splash() {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(2000, easing = LinearEasing)) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        DotText("welcome to\nmy world", 3.dp, reveal = a.value)
    }
}

@Composable
fun Chip(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.border(1.dp, Color.White, shape).clip(shape).clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) { DotText(label, 2.dp) }
}

@Composable
fun Main() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var notifOn by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            notifOn = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
            delay(2000)
        }
    }

    val photo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            msg = "sending photo"
            msg = try {
                val jpg = Media.fitJpeg(Media.loadImage(ctx, uri), intArrayOf(80, 60, 45, 30, 20))
                if (Ble.send(2, jpg)) "photo sent" else "not connected"
            } catch (e: Exception) { "photo failed" }
        }
    }
    val video = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            try { Media.video(ctx, uri) { msg = it } } catch (e: Exception) { msg = "video failed" }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        DotText("AJPRODX", 4.dp)
        DotText(Ble.status.value, 2.dp, Gray)

        Box(
            Modifier.fillMaxWidth()
                .drawBehind { drawLine(Color.White, Offset(0f, size.height), Offset(size.width, size.height), 2f) }
                .padding(bottom = 10.dp)
        ) {
            if (text.isEmpty()) DotText("type here", 2.dp, Gray)
            BasicTextField(
                value = text, onValueChange = { text = it },
                textStyle = TextStyle(color = Color.White, fontSize = 18.sp, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier.fillMaxWidth()
            )
        }
        Chip("send text") {
            val t = text.trim()
            if (t.isNotEmpty()) scope.launch(Dispatchers.IO) {
                msg = if (Ble.send(1, Media.textBitmap(t))) "text sent" else "not connected"
            }
        }
        Chip("photo") { photo.launch("image/*") }
        Chip("video  10s") { video.launch("video/*") }
        Chip(if (notifOn) "notifications  on" else "allow notifications") {
            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        Chip("sync") {
            scope.launch(Dispatchers.IO) { Sync.all(ctx); msg = "synced" }
        }
        if (msg.isNotEmpty()) DotText(msg, 2.dp, Gray)
    }
}
