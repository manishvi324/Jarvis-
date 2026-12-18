package com.jarvis.ai.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.ai.JarvisViewModel
import com.jarvis.ai.Status
import com.jarvis.ai.data.ChatMsg
import com.jarvis.ai.data.MemoryItem
import kotlin.math.PI
import kotlin.math.sin

val Neon = Color(0xFF00B4FF)
val Panel = Color(0xFF0A111C)
val ErrRed = Color(0xFFFF5252)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Neon,
            onPrimary = Color.Black,
            background = Color.Black,
            surface = Panel,
            onSurface = Color.White,
            onBackground = Color.White
        ),
        content = content
    )
}

@Composable
fun JarvisApp(vm: JarvisViewModel, hasMic: () -> Boolean, requestPerms: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var showPerm by remember { mutableStateOf(false) }
    val tabs = listOf("Chat" to "💬", "Memory" to "🧠", "Settings" to "⚙️")

    Scaffold(
        containerColor = Color.Black,
        bottomBar = {
            NavigationBar(containerColor = Panel) {
                tabs.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(icon) },
                        label = { Text(label) }
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> ChatScreen(vm) { if (hasMic()) vm.toggleMic() else showPerm = true }
                1 -> MemoryScreen(vm)
                else -> SettingsScreen(vm) { showPerm = true }
            }
        }
    }

    if (showPerm) {
        AlertDialog(
            onDismissRequest = { showPerm = false },
            title = { Text("Permissions kyun chahiye?") },
            text = {
                Text(
                    "• Microphone: aapki awaaz sunne ke liye, sirf jab aap mic dabate ho.\n" +
                        "• Contacts: 'Mummy ko call lagao' mein naam se number dhundhne ke liye. Contacts kahin upload nahi hote.\n" +
                        "• Phone call: seedha call lagane ke liye. Iske bina dialer khulega.\n\n" +
                        "Har call ya message se pehle main aapse confirm karungi."
                )
            },
            confirmButton = { TextButton(onClick = { showPerm = false; requestPerms() }) { Text("Aage badho") } },
            dismissButton = { TextButton(onClick = { showPerm = false }) { Text("Abhi nahi") } }
        )
    }
}

// ---------------- CHAT ----------------
@Composable
fun ChatScreen(vm: JarvisViewModel, onMic: () -> Unit) {
    val msgs by vm.messages.collectAsState()
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) listState.animateScrollToItem(msgs.size - 1) }

    Column(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("JARVIS AI", color = Neon, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Spacer(Modifier.weight(1f))
            Chip("Gemini", vm.lastProvider == "Gemini")
            Spacer(Modifier.width(6.dp))
            Chip("ChatGPT", vm.lastProvider == "ChatGPT")
            Spacer(Modifier.width(8.dp))
            Text(
                if (vm.online) "● Online" else "● Offline",
                color = if (vm.online) Color(0xFF00E676) else ErrRed,
                fontSize = 11.sp
            )
        }

        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.clickable { vm.orbTap() }, contentAlignment = Alignment.Center) {
                Orb(vm.status, vm.level)
            }
            Text(vm.status.label, color = Neon, fontSize = 13.sp)
            Waveform(
                level = if (vm.status == Status.SPEAKING) 0.55f else vm.level,
                active = vm.status == Status.LISTENING || vm.status == Status.SPEAKING
            )
            vm.info?.let { Text(it, color = Color(0xFFFFB74D), fontSize = 12.sp) }
        }

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(msgs, key = { it.id }) { Bubble(it) }
        }

        vm.pendingPrompt?.let {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.send("haan") }, modifier = Modifier.weight(1f)) { Text("✔ Haan, kar do") }
                OutlinedButton(onClick = { vm.send("nahi") }, modifier = Modifier.weight(1f)) { Text("✖ Cancel") }
            }
        }

        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Continuous conversation", color = Color.Gray, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Switch(checked = vm.convo, onCheckedChange = { vm.convo = it })
        }

        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Bolo ya likho...") },
                singleLine = true
            )
            Spacer(Modifier.width(6.dp))
            Button(onClick = { vm.send(input); input = "" }) { Text("➤") }
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = onMic,
                colors = ButtonDefaults.buttonColors(containerColor = if (vm.status == Status.LISTENING) ErrRed else Neon)
            ) { Text("🎙") }
        }
    }
}

@Composable
fun Chip(label: String, active: Boolean) {
    Text(
        label,
        color = if (active) Color.Black else Neon,
        fontSize = 11.sp,
        modifier = Modifier
            .background(if (active) Neon else Color.Transparent, RoundedCornerShape(50))
            .border(1.dp, Neon, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
fun Bubble(m: ChatMsg) {
    val isUser = m.role == "user"
    val isErr = m.role == "error"
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
        Text(
            m.text,
            color = if (isErr) ErrRed else Color.White,
            modifier = Modifier
                .background(if (isUser) Color(0xFF0B2A44) else Panel, RoundedCornerShape(14.dp))
                .border(1.dp, if (isErr) ErrRed else if (isUser) Color(0xFF16507F) else Neon.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .padding(10.dp)
        )
    }
}

@Composable
fun Orb(status: Status, level: Float) {
    val inf = rememberInfiniteTransition(label = "orb")
    val pulse by inf.animateFloat(
        initialValue = 0.94f, targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val spin by inf.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2500, easing = LinearEasing)),
        label = "spin"
    )
    val lvl by animateFloatAsState(level, label = "lvl")
    Canvas(Modifier.size(150.dp)) {
        val c = center
        val base = size.minDimension / 2f
        val s = pulse * (1f + lvl * 0.3f)
        val glowR = base * s
        val coreR = base * 0.55f * s
        drawCircle(
            Brush.radialGradient(listOf(Neon.copy(alpha = 0.5f), Color.Transparent), center = c, radius = glowR),
            radius = glowR, center = c
        )
        drawCircle(
            Brush.radialGradient(listOf(Color.White, Neon, Color(0xFF002A52)), center = c, radius = coreR),
            radius = coreR, center = c
        )
        val ringR = base * 0.82f
        drawArc(
            color = Neon,
            startAngle = if (status == Status.IDLE) 0f else spin,
            sweepAngle = if (status == Status.THINKING) 270f else 90f,
            useCenter = false,
            topLeft = Offset(c.x - ringR, c.y - ringR),
            size = Size(ringR * 2, ringR * 2),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun Waveform(level: Float, active: Boolean) {
    val inf = rememberInfiniteTransition(label = "wave")
    val t by inf.animateFloat(
        initialValue = 0f, targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "t"
    )
    Canvas(Modifier.fillMaxWidth().height(36.dp)) {
        val n = 32
        val w = size.width / n
        for (i in 0 until n) {
            val amp = if (active) (0.15f + 0.85f * level) * (0.5f + 0.5f * sin(t + i * 0.5f)) else 0.06f
            val h = size.height * amp.coerceIn(0.05f, 1f)
            drawLine(
                Neon,
                Offset(i * w + w / 2, (size.height - h) / 2),
                Offset(i * w + w / 2, (size.height + h) / 2),
                strokeWidth = w * 0.5f,
                cap = StrokeCap.Round
            )
        }
    }
}

// ---------------- MEMORY ----------------
@Composable
fun MemoryScreen(vm: JarvisViewModel) {
    val mems by vm.memories.collectAsState()
    var newText by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<MemoryItem?>(null) }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("Memory Dashboard", color = Neon, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(
            "Main sirf wahi yaad rakhti hoon jo aap 'yaad rakhna ki ...' bolo ya yahan khud add karo.",
            color = Color.Gray, fontSize = 12.sp
        )
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newText, onValueChange = { newText = it },
                modifier = Modifier.weight(1f), placeholder = { Text("Naya memory add karo") }, singleLine = true
            )
            Spacer(Modifier.width(6.dp))
            Button(onClick = { vm.addMemory(newText); newText = "" }) { Text("Add") }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(mems, key = { it.id }) { m ->
                Row(
                    Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(m.text, Modifier.weight(1f), color = Color.White)
                    TextButton(onClick = { editing = m }) { Text("Edit") }
                    TextButton(onClick = { vm.deleteMemory(m) }) { Text("Delete", color = ErrRed) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.clearChat() }, modifier = Modifier.weight(1f)) { Text("Chat clear") }
            OutlinedButton(onClick = { vm.clearMemories() }, modifier = Modifier.weight(1f)) { Text("Saari memory delete") }
        }
    }

    editing?.let { m ->
        var t by remember(m.id) { mutableStateOf(m.text) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Memory edit karo") },
            text = { OutlinedTextField(value = t, onValueChange = { t = it }) },
            confirmButton = { TextButton(onClick = { vm.updateMemory(m, t); editing = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}

// ---------------- SETTINGS ----------------
@Composable
fun SettingsScreen(vm: JarvisViewModel, onPermissions: () -> Unit) {
    val s = vm.store
    var nick by remember { mutableStateOf(s.nickname) }
    var gKey by remember { mutableStateOf(s.geminiKey) }
    var gModel by remember { mutableStateOf(s.geminiModel) }
    var oKey by remember { mutableStateOf(s.openaiKey) }
    var oModel by remember { mutableStateOf(s.openaiModel) }
    var mode by remember { mutableStateOf(s.mode) }
    var speed by remember { mutableFloatStateOf(s.speed) }

    Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Settings", color = Neon, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        OutlinedTextField(nick, { nick = it }, Modifier.fillMaxWidth(), label = { Text("Mera nickname (jo AI bulayegi)") }, singleLine = true)
        OutlinedTextField(
            gKey, { gKey = it }, Modifier.fillMaxWidth(), label = { Text("Gemini API key") },
            singleLine = true, visualTransformation = PasswordVisualTransformation()
        )
        OutlinedTextField(gModel, { gModel = it }, Modifier.fillMaxWidth(), label = { Text("Gemini model ID") }, singleLine = true)
        OutlinedTextField(
            oKey, { oKey = it }, Modifier.fillMaxWidth(), label = { Text("OpenAI API key") },
            singleLine = true, visualTransformation = PasswordVisualTransformation()
        )
        OutlinedTextField(oModel, { oModel = it }, Modifier.fillMaxWidth(), label = { Text("OpenAI model ID") }, singleLine = true)

        Text("AI provider", color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("AUTO" to "Auto router", "GEMINI" to "Gemini", "OPENAI" to "ChatGPT").forEach { (key, label) ->
                Button(
                    onClick = { mode = key },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (mode == key) Neon else Panel,
                        contentColor = if (mode == key) Color.Black else Color.White
                    )
                ) { Text(label, fontSize = 12.sp) }
            }
        }

        Text("Bolne ki speed: ${"%.1f".format(speed)}x", color = Color.White)
        Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.5f..1.8f)

        Button(
            onClick = { vm.saveSettings(nick, gKey, gModel, oKey, oModel, mode, speed) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save") }
        OutlinedButton(onClick = onPermissions, modifier = Modifier.fillMaxWidth()) { Text("Permissions do (mic, contacts, call)") }

        vm.info?.let { Text(it, color = Color(0xFFFFB74D), fontSize = 12.sp) }
        Text(
            "API keys is phone mein hi encrypted (Android Keystore) save hoti hain. Ye app seedha Google/OpenAI ko request bhejta hai. " +
                "Apni key kisi ko mat dena.",
            color = Color.Gray, fontSize = 12.sp
        )
    }
}
