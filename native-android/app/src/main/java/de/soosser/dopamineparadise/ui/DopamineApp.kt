package de.soosser.dopamineparadise.ui

import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.soosser.dopamineparadise.core.AppCore
import de.soosser.dopamineparadise.data.AppRepository
import de.soosser.dopamineparadise.data.StateOps
import de.soosser.dopamineparadise.modules.concept.ConceptModule
import de.soosser.dopamineparadise.modules.crew.CrewModule as CrewGameModule
import de.soosser.dopamineparadise.modules.crate.CrateModule as CrateGameModule
import de.soosser.dopamineparadise.modules.paradise.ParadiseModule as ParadiseGameModule
import de.soosser.dopamineparadise.modules.quest.QuestCoreModule as QuestGameModule
import de.soosser.dopamineparadise.modules.story.StoryModule as StoryGameModule
import de.soosser.dopamineparadise.ui.theme.DopaminePalette
import de.soosser.dopamineparadise.update.AppUpdater
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.min

@Composable
fun DopamineApp() {
    val context = LocalContext.current
    val repo = remember { AppRepository(context) }
    var stateJson by remember { mutableStateOf(repo.loadState()) }
    var tab by remember { mutableStateOf(0) }
    var confettiKey by remember { mutableStateOf(0) }
    var loot by remember { mutableStateOf<JSONObject?>(null) }
    var updateInfo by remember { mutableStateOf<JSONObject?>(null) }
    var updateProgress by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val gameModules = remember {
        val core = AppCore()
        val mods = listOf(
            CrateGameModule(core),
            QuestGameModule(core),
            ParadiseGameModule(core),
            CrewGameModule(core),
            StoryGameModule(core),
            ConceptModule
        )
        mods.forEach { core.register(it) }
        core.init()
        mods
    }
    @Suppress("UNCHECKED_CAST")
    val crateModule = gameModules[0] as CrateGameModule
    @Suppress("UNCHECKED_CAST")
    val questModule = gameModules[1] as QuestGameModule
    @Suppress("UNCHECKED_CAST")
    val paradiseModule = gameModules[2] as ParadiseGameModule
    @Suppress("UNCHECKED_CAST")
    val crewModule = gameModules[3] as CrewGameModule
    @Suppress("UNCHECKED_CAST")
    val storyModule = gameModules[4] as StoryGameModule
    val state = remember(stateJson) { runCatching { JSONObject(stateJson) }.getOrElse { StateOps.defaultState() } }

    fun onState(s: String) {
        repo.saveState(s)
        stateJson = s
    }

    LaunchedEffect(Unit) {
        val res = repo.syncDrop()
        if (res.ok && res.added > 0) {
            onState(repo.loadState())
            Toast.makeText(context, "Neuer Drop importiert: +${res.added}", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        updateInfo = AppUpdater.checkForUpdate()
    }

    LaunchedEffect(Unit) {
        ArtStore.manifestJson = repo.artManifestJson()
        if (repo.syncArt()) ArtStore.manifestJson = repo.artManifestJson()
    }

    fun startUpdate() {
        val url = updateInfo?.optString("apkUrl") ?: return
        if (url.isEmpty()) return
        updateProgress = 0
        scope.launch {
            try {
                val apk = AppUpdater.download(context.applicationContext, url) { p -> updateProgress = p }
                updateProgress = null
                updateInfo = null
                if (AppUpdater.canInstallPackages(context)) {
                    AppUpdater.install(context, apk)
                } else {
                    AppUpdater.openInstallPermissionSettings(context)
                    Toast.makeText(context, "Bitte Installation aus unbekannten Quellen erlauben", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                updateProgress = null
                Toast.makeText(context, "Update fehlgeschlagen", Toast.LENGTH_LONG).show()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                NavigationBar(
                    containerColor = Color(0xFF0B1020),
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        modifier = Modifier.markable("DopamineApp.kt:137 | NavigationBar > Heute"),
                        icon = { Icon(Icons.Default.Home, contentDescription = "Heute") },
                        label = { Text("Heute") },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Color(0x33FFFFFF),
                            selectedIconColor = Color.White,
                            selectedTextColor = Color.White,
                            unselectedIconColor = DopaminePalette.Muted,
                            unselectedTextColor = DopaminePalette.Muted
                        )
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        modifier = Modifier.markable("DopamineApp.kt:151 | NavigationBar > Module"),
                        icon = { Icon(Icons.Default.Star, contentDescription = "Module") },
                        label = { Text("Module") },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Color(0x33FFFFFF),
                            selectedIconColor = Color.White,
                            selectedTextColor = Color.White,
                            unselectedIconColor = DopaminePalette.Muted,
                            unselectedTextColor = DopaminePalette.Muted
                        )
                    )
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        modifier = Modifier.markable("DopamineApp.kt:165 | NavigationBar > Sync"),
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Sync") },
                        label = { Text("Sync") },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Color(0x33FFFFFF),
                            selectedIconColor = Color.White,
                            selectedTextColor = Color.White,
                            unselectedIconColor = DopaminePalette.Muted,
                            unselectedTextColor = DopaminePalette.Muted
                        )
                    )
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .background(Brush.verticalGradient(listOf(Color(0xFF0B1020), Color(0xFF131A33))))
            ) {
                UpdateBanner(updateInfo, updateProgress) { startUpdate() }
                Box(modifier = Modifier.weight(1f)) {
                    when (tab) {
                        0 -> HomeScreen(state, { onState(it) }, { confettiKey++ }, questModule)
                        1 -> ModulesScreen(state, { onState(it) }, { loot = it }, { confettiKey++ }, crateModule, paradiseModule, crewModule, storyModule)
                        else -> SyncScreen(state, { onState(it) }, repo, scope)
                    }
                }
            }
        }
        loot?.let { LootDialog(it) { loot = null } }
        ConfettiBurst(trigger = confettiKey)
        MarkingControls()
    }
}

@Composable
private fun UpdateBanner(info: JSONObject?, progress: Int?, onUpdate: () -> Unit) {
    if (info == null && progress == null) return
    val versionName = info?.optString("versionName")?.takeIf { it.isNotEmpty() } ?: ""
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        GlassCard(Modifier.markable("DopamineApp.kt:206 | UpdateBanner > GlassCard")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Update verfügbar",
                        modifier = Modifier.markable("DopamineApp.kt:211 | UpdateBanner > Title"),
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp
                    )
                    Text(
                        text = if (progress != null) "Lade App herunter… $progress%" else "Version $versionName ist bereit",
                        modifier = Modifier.markable("DopamineApp.kt:218 | UpdateBanner > Subtitle"),
                        color = DopaminePalette.Muted,
                        fontSize = 13.sp
                    )
                    if (progress != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = progress / 100f,
                            modifier = Modifier.markable("DopamineApp.kt:226 | UpdateBanner > Progress").fillMaxWidth().height(10.dp).clip(CircleShape),
                            color = DopaminePalette.Cyan,
                            trackColor = Color.White.copy(alpha = 0.12f)
                        )
                    }
                }
                if (progress == null) {
                    Spacer(modifier = Modifier.width(12.dp))
                    JellyButton(
                        text = "Update",
                        modifier = Modifier.markable("DopamineApp.kt:236 | UpdateBanner > JellyButton Update").width(110.dp),
                        textSize = 15.sp,
                        onClick = onUpdate
                    )
                }
            }
        }
    }
}

@Composable
private fun fieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.White.copy(alpha = 0.08f),
    unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    cursorColor = DopaminePalette.Cyan,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent
)

@Composable
private fun StatChip(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = DopaminePalette.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun HomeScreen(state: JSONObject, onState: (String) -> Unit, onCelebrate: () -> Unit, questModule: QuestGameModule) {
    fun commit() { onState(state.toString()) }
    val level = StateOps.level(state)
    val prog = StateOps.levelProgress(state)
    val xp = StateOps.xp(state)
    val coins = StateOps.coins(state)
    val streak = StateOps.streak(state)
    val quest = questModule.activeQuest(state)
    val pending = questModule.pendingDaily(state)
    val queue = questModule.dropQueue(state)
    var task by remember { mutableStateOf("") }
    var focus by remember { mutableStateOf("15") }

    Column(
        modifier = Modifier.markable("DopamineApp.kt:286 | HomeScreen > Root Column")
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "DOPAMIN PARADISE",
            modifier = Modifier.markable("DopamineApp.kt:294 | HomeScreen > Title Text"),
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-1).sp
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatChip("Level $level", Modifier.markable("DopamineApp.kt:301 | HomeScreen > StatChip Level").weight(1f))
            StatChip("$xp XP", Modifier.markable("DopamineApp.kt:302 | HomeScreen > StatChip XP").weight(1f))
            StatChip("$coins", Modifier.markable("DopamineApp.kt:303 | HomeScreen > StatChip Coins").weight(1f))
            StatChip("Serie $streak", Modifier.markable("DopamineApp.kt:304 | HomeScreen > StatChip Serie").weight(1f))
        }
        LinearProgressIndicator(
            progress = prog,
            modifier = Modifier.markable("DopamineApp.kt:308 | HomeScreen > Level Progress").fillMaxWidth().height(10.dp).clip(CircleShape),
            color = DopaminePalette.Pink,
            trackColor = Color.White.copy(alpha = 0.12f)
        )

        if (queue.length() > 0) {
            Row(
                modifier = Modifier.markable("DopamineApp.kt:315 | HomeScreen > Drop Queue Row").fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (i in 0 until minOf(6, queue.length())) {
                    val item = queue.optJSONObject(i) ?: continue
                    val type = item.optString("type", "quest")
                    val color = when (type) {
                        "loot" -> DopaminePalette.Gold
                        "story" -> DopaminePalette.Purple
                        "paradise" -> DopaminePalette.Green
                        "crew" -> DopaminePalette.Cyan
                        else -> DopaminePalette.Pink
                    }
                    Row(
                        modifier = Modifier.markable("DopamineApp.kt:329 | HomeScreen > Drop Queue Item")
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, color.copy(alpha = 0.5f), CircleShape)
                            .clickable {
                                val used = questModule.useDropItem(state, i)
                                if (used != null) { commit(); onCelebrate() }
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                        Text(
                            item.optString("title", "Impulse").take(24),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                if (queue.length() > 6) {
                    Text(
                        "+${queue.length() - 6}",
                        modifier = Modifier.markable("DopamineApp.kt:354 | HomeScreen > Drop Queue Overflow").align(Alignment.CenterVertically),
                        color = DopaminePalette.Muted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        pending?.let { p ->
            GlassCard(Modifier.markable("DopamineApp.kt:364 | HomeScreen > Tages-Impuls Card")) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Tages-Impuls", modifier = Modifier.markable("DopamineApp.kt:366 | HomeScreen > Tages-Impuls Title"), color = DopaminePalette.Gold, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    Text(p.optString("title", p.optString("text", "Neue Quest")), modifier = Modifier.markable("DopamineApp.kt:367 | HomeScreen > Tages-Impuls Text"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        JellyButton("Übernehmen", modifier = Modifier.markable("DopamineApp.kt:369 | HomeScreen > JellyButton Übernehmen").weight(1f), textSize = 15.sp) {
                            questModule.usePendingDaily(state); commit()
                        }
                        JellyButton("Später", modifier = Modifier.markable("DopamineApp.kt:372 | HomeScreen > JellyButton Später").weight(1f), textSize = 15.sp, colors = listOf(Color(0xFF3A4457), Color(0xFF5B6B8C))) {
                            questModule.dismissPendingDaily(state); commit()
                        }
                    }
                }
            }
        }

        if (quest != null) {
            val focusMin = quest.optInt("focus_minutes", 0)
            val xpGain = 40 + focusMin * 2 + quest.optInt("reward_xp", 0)
            val coinGain = 6 + focusMin + quest.optInt("reward_coins", 0)
            GlassCard(Modifier.markable("DopamineApp.kt:384 | HomeScreen > Aktive Aufgabe Card")) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Aktive Aufgabe", modifier = Modifier.markable("DopamineApp.kt:386 | HomeScreen > Aktive Aufgabe Title"), color = DopaminePalette.Cyan, fontWeight = FontWeight.Black, fontSize = 15.sp)
                    Text(quest.optString("title", "Aufgabe"), modifier = Modifier.markable("DopamineApp.kt:387 | HomeScreen > Aktive Aufgabe Text"), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                    Text("+${xpGain} XP · +${coinGain} Münzen", modifier = Modifier.markable("DopamineApp.kt:388 | HomeScreen > Aktive Aufgabe Rewards"), color = DopaminePalette.Muted, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        JellyButton("Erledigt", modifier = Modifier.markable("DopamineApp.kt:390 | HomeScreen > JellyButton Erledigt").weight(1f), colors = listOf(Color(0xFF67E8F9), Color(0xFF7EF0A5)), textSize = 16.sp) {
                            val res = questModule.completeQuest(state)
                            if (res != null) { commit(); onCelebrate() }
                        }
                        JellyButton("Pause", modifier = Modifier.markable("DopamineApp.kt:394 | HomeScreen > JellyButton Pause").weight(1f), textSize = 15.sp, colors = listOf(Color(0xFF5B6B8C), Color(0xFF3A4457))) {
                            questModule.cancelQuest(state); commit()
                        }
                    }
                }
            }
        } else {
            GlassCard(Modifier.markable("DopamineApp.kt:401 | HomeScreen > Neue Aufgabe Card")) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Eine Aufgabe für heute", modifier = Modifier.markable("DopamineApp.kt:403 | HomeScreen > Neue Aufgabe Label"), color = DopaminePalette.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    TextField(
                        value = task,
                        onValueChange = { task = it.take(140) },
                        placeholder = { Text("z. B. 10 Minuten rausgehen", color = DopaminePalette.Muted) },
                        colors = fieldColors(),
                        shape = RoundedCornerShape(24.dp),
                        singleLine = true,
                        modifier = Modifier.markable("DopamineApp.kt:411 | HomeScreen > TextField Aufgabe").fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = focus,
                            onValueChange = { focus = it.filter { c -> c.isDigit() }.take(3) },
                            placeholder = { Text("Min", color = DopaminePalette.Muted) },
                            colors = fieldColors(),
                            shape = RoundedCornerShape(20.dp),
                            singleLine = true,
                            modifier = Modifier.markable("DopamineApp.kt:421 | HomeScreen > TextField Fokus").width(110.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Fokus-Minuten", modifier = Modifier.markable("DopamineApp.kt:424 | HomeScreen > Fokus-Minuten Label"), color = DopaminePalette.Muted, fontSize = 13.sp)
                    }
                    JellyButton(
                        text = "Start",
                        onClick = {
                            val title = task.trim()
                            if (title.isNotEmpty()) {
                                questModule.startQuest(state, title, focus.toIntOrNull()?.coerceIn(0, 240) ?: 15)
                                task = ""
                                commit()
                            }
                        },
                        enabled = task.isNotBlank(),
                        modifier = Modifier.markable("DopamineApp.kt:437 | HomeScreen > JellyButton Start").fillMaxWidth(),
                        textSize = 20.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(18.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.35f))
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.04f))))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(28.dp))
            .padding(18.dp),
        content = content
    )
}

@Composable
private fun ModulesScreen(state: JSONObject, onState: (String) -> Unit, onLoot: (JSONObject) -> Unit, onConfetti: () -> Unit, crateModule: CrateGameModule, paradiseModule: ParadiseGameModule, crewModule: CrewGameModule, storyModule: StoryGameModule) {
    val commit: () -> Unit = { onState(state.toString()) }
    val level = StateOps.level(state)

    Column(
        modifier = Modifier.markable("DopamineApp.kt:467 | ModulesScreen > Root Column")
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Module", modifier = Modifier.markable("DopamineApp.kt:473 | ModulesScreen > Title Text"), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
        if (level < 2) {
            GlassCard(Modifier.markable("DopamineApp.kt:475 | ModulesScreen > Level Lock Card")) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Neue Module ab Level 2", modifier = Modifier.markable("DopamineApp.kt:477 | ModulesScreen > Level Lock Title"), color = DopaminePalette.Gold, fontWeight = FontWeight.Black, fontSize = 18.sp)
                    Text("Erledige Aufgaben, um Kisten, Paradies, Crew und Story freizuschalten.", modifier = Modifier.markable("DopamineApp.kt:478 | ModulesScreen > Level Lock Text"), color = DopaminePalette.Muted, fontSize = 14.sp)
                    LinearProgressIndicator(
                        progress = StateOps.levelProgress(state),
                        modifier = Modifier.markable("DopamineApp.kt:481 | ModulesScreen > Level Lock Progress").fillMaxWidth().height(10.dp).clip(CircleShape),
                        color = DopaminePalette.Pink,
                        trackColor = Color.White.copy(alpha = 0.12f)
                    )
                }
            }
        } else {
            if (level >= 2) CrateModule(state, commit, onLoot, onConfetti, crateModule)
            if (level >= 3) ParadiseModule(state, commit, onConfetti, paradiseModule)
            if (level >= 4) CrewModule(state, commit, crewModule)
            if (level >= 5) StoryModule(state, commit, onConfetti, storyModule)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CrateVisual(open: Boolean, artId: String? = null, onClick: () -> Unit) {
    val artUrl = remember(ArtStore.manifestJson, artId) { artId?.let { ArtStore.urlFor(it) } }
    val lidY by animateFloatAsState(
        targetValue = if (open) -56f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "lidY"
    )
    val lidRot by animateFloatAsState(
        targetValue = if (open) -20f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "lidR"
    )
    val glow by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "glow"
    )
    Box(
        modifier = Modifier.markable("DopamineApp.kt:516 | CrateVisual > Root Box").size(190.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(180.dp)
                .background(Color(0xFFFFD166).copy(alpha = 0.16f + 0.42f * glow), CircleShape)
        )
        Box(
            Modifier.size(120.dp)
                .background(Color(0xFFFFD166).copy(alpha = 0.30f * glow), CircleShape)
        )
        if (artUrl != null) {
            AsyncImage(
                model = artUrl,
                contentDescription = artId,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(150.dp)
                    .clip(RoundedCornerShape(24.dp))
            )
        } else Box(
            modifier = Modifier
                .size(width = 150.dp, height = 96.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF8A5A2B), Color(0xFF5B3418), Color(0xFF3D2210))), RoundedCornerShape(18.dp))
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
        ) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 10.dp)
                    .size(width = 150.dp, height = 46.dp)
                    .graphicsLayer {
                        translationY = lidY
                        rotationZ = lidRot
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 10.dp, bottomEnd = 10.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFFC98A3D), Color(0xFF7A4B1D), Color(0xFF4D2A10))))
                    .border(1.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 10.dp, bottomEnd = 10.dp))
            )
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(width = 8.dp, height = 56.dp)
                    .background(Brush.verticalGradient(listOf(Color(0xFFFFD166), Color(0xFFB7791F), Color(0xFFFFD166))))
            )
        }
    }
}

@Composable
private fun CrateModule(state: JSONObject, commit: () -> Unit, onLoot: (JSONObject) -> Unit, onConfetti: () -> Unit, crateModule: CrateGameModule) {
    var animOpen by remember { mutableStateOf(false) }
    val today = StateOps.today()
    val dailyOpen = animOpen || crateModule.claimedCrates(state).has("daily_$today")
    val dailyStatus = crateModule.crateStatus(state, "daily")
    val miniStatus = crateModule.crateStatus(state, "mini")
    val lastLoot = crateModule.lastLoot(state)

    val crateRarity = crateModule.latestCrateTemplate(state)?.optString("rarity", "")?.takeIf { it.isNotEmpty() } ?: "common"

    ModuleShell(modifier = Modifier.markable("DopamineApp.kt:577 | CrateModule > ModuleShell"), title = "Kisten & Loot", subtitle = "Runde Badges und Belohnungen") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CrateVisual(open = dailyOpen, artId = "crate_$crateRarity") {
                if (dailyStatus == "ok") {
                    animOpen = true
                    val lootObj = crateModule.openCrate(state, "daily")
                    if (lootObj != null) { commit(); onLoot(lootObj); onConfetti() }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                JellyButton(
                    text = if (dailyStatus == "claimed") "Daily offen" else "Daily-Kiste",
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.markable("DopamineApp.kt:591 | CrateModule > JellyButton Daily-Kiste").weight(1f),
                    textSize = 14.sp,
                    colors = listOf(Color(0xFF5B6B8C), Color(0xFF3A4457))
                )
                JellyButton(
                    text = if (miniStatus == "claimed") "Mini offen" else "Mini (-15)",
                    onClick = {
                        if (miniStatus == "ok") {
                            val lootObj = crateModule.openCrate(state, "mini")
                            if (lootObj != null) { commit(); onLoot(lootObj); onConfetti() }
                        }
                    },
                    enabled = miniStatus == "ok",
                    modifier = Modifier.markable("DopamineApp.kt:604 | CrateModule > JellyButton Mini-Kiste").weight(1f),
                    textSize = 14.sp
                )
            }
            lastLoot?.let { loot ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RarityBadge(loot.optString("rarity", "common"), Modifier.markable("DopamineApp.kt:610 | CrateModule > RarityBadge").size(44.dp))
                    Column {
                        Text(loot.optString("title", "Loot"), modifier = Modifier.markable("DopamineApp.kt:612 | CrateModule > Loot Title"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("+${loot.optInt("coins", 0)} Münzen · +${loot.optInt("xp", 0)} XP", modifier = Modifier.markable("DopamineApp.kt:613 | CrateModule > Loot Rewards"), color = DopaminePalette.Muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleShell(modifier: Modifier = Modifier, title: String, subtitle: String, content: @Composable () -> Unit) {
    GlassCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(title, modifier = Modifier.markable("DopamineApp.kt:627 | ModuleShell > Title"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    Text(subtitle, modifier = Modifier.markable("DopamineApp.kt:628 | ModuleShell > Subtitle"), color = DopaminePalette.Muted, fontSize = 13.sp)
                }
                Box(
                    Modifier.markable("DopamineApp.kt:631 | ModuleShell > Neu Badge").clip(CircleShape).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Neu", modifier = Modifier.markable("DopamineApp.kt:633 | ModuleShell > Neu Text"), color = DopaminePalette.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            content()
        }
    }
}

@Composable
private fun ParadiseModule(state: JSONObject, commit: () -> Unit, onConfetti: () -> Unit, paradiseModule: ParadiseGameModule) {
    val plots = paradiseModule.plots(state)
    val built = (0 until plots.length()).count { plots.optJSONObject(it)?.optBoolean("built", false) == true }
    ModuleShell(modifier = Modifier.markable("DopamineApp.kt:645 | ParadiseModule > ModuleShell"), title = "Paradies-Aufbau", subtitle = "$built/${plots.length()} Parzellen") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (rowStart in 0 until plots.length() step 3) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (i in rowStart until minOf(rowStart + 3, plots.length())) {
                        val plot = plots.optJSONObject(i) ?: continue
                        val isBuilt = plot.optBoolean("built", false)
                        val cost = plot.optInt("cost", 0)
                        Box(
                            modifier = Modifier.markable("DopamineApp.kt:654 | ParadiseModule > Plot Box")
                                .weight(1f)
                                .height(96.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (isBuilt) Color(0xFF7EF0A5).copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f))
                                .border(1.dp, if (isBuilt) Color(0xFF7EF0A5).copy(alpha = 0.5f) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                                .clickable {
                                    if (paradiseModule.buildPlot(state, i)) { commit(); onConfetti() }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(plot.optString("name", "Parzelle"), modifier = Modifier.markable("DopamineApp.kt:666 | ParadiseModule > Plot Name"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                                Text(if (isBuilt) "Gebaut" else "$cost", modifier = Modifier.markable("DopamineApp.kt:667 | ParadiseModule > Plot Cost"), color = DopaminePalette.Muted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CrewModule(state: JSONObject, commit: () -> Unit, crewModule: CrewGameModule) {
    val crew = crewModule.crew(state)
    val friends = crewModule.friends(state)
    ModuleShell(modifier = Modifier.markable("DopamineApp.kt:681 | CrewModule > ModuleShell"), title = "Begleiter & Crew", subtitle = "Helfer und Freunde") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                JellyButton("Begleiter (25)", modifier = Modifier.markable("DopamineApp.kt:684 | CrewModule > JellyButton Begleiter").weight(1f), textSize = 14.sp) {
                    if (crewModule.recruitCrew(state)) commit()
                }
                JellyButton("Freund (10)", modifier = Modifier.markable("DopamineApp.kt:687 | CrewModule > JellyButton Freund").weight(1f), textSize = 14.sp, colors = listOf(Color(0xFF67E8F9), Color(0xFF7EF0A5))) {
                    if (crewModule.inviteFriend(state)) commit()
                }
            }
            if (crew.length() == 0) {
                Text("Noch keine Begleiter. Die erste Crew wartet auf dich.", modifier = Modifier.markable("DopamineApp.kt:692 | CrewModule > Empty Text"), color = DopaminePalette.Muted, fontSize = 13.sp)
            } else {
                for (i in 0 until crew.length()) {
                    val c = crew.optJSONObject(i) ?: continue
                    CrewRow(c.optString("name", "?"), c.optString("role", ""), c.optInt("mood", 50))
                }
            }
            if (friends.length() > 0) {
                Text("Freunde", modifier = Modifier.markable("DopamineApp.kt:700 | CrewModule > Freunde Title"), color = DopaminePalette.Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                for (i in 0 until friends.length()) {
                    val f = friends.optJSONObject(i) ?: continue
                    CrewRow(f.optString("name", "?"), "Freund", 80)
                }
            }
        }
    }
}

@Composable
private fun CrewRow(name: String, role: String, mood: Int) {
    Row(
        modifier = Modifier.markable("DopamineApp.kt:713 | CrewRow > Root Row")
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.markable("DopamineApp.kt:723 | CrewRow > Avatar Box").size(44.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(DopaminePalette.Pink, DopaminePalette.Purple)))
                .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(name.take(1).uppercase(), modifier = Modifier.markable("DopamineApp.kt:728 | CrewRow > Avatar Initial"), color = Color.White, fontWeight = FontWeight.Black)
        }
        Column(Modifier.weight(1f)) {
            Text(name, modifier = Modifier.markable("DopamineApp.kt:731 | CrewRow > Name"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text("$role · Laune $mood%", modifier = Modifier.markable("DopamineApp.kt:732 | CrewRow > Role Mood"), color = DopaminePalette.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun StoryModule(state: JSONObject, commit: () -> Unit, onConfetti: () -> Unit, storyModule: StoryGameModule) {
    val chapters = storyModule.storyChapters(state)
    ModuleShell(modifier = Modifier.markable("DopamineApp.kt:740 | StoryModule > ModuleShell"), title = "Story", subtitle = "Mikro-Kapitel aus Impulsen") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            JellyButton("Nächstes Kapitel (5 Münzen)", modifier = Modifier.markable("DopamineApp.kt:742 | StoryModule > JellyButton Nächstes Kapitel").fillMaxWidth(), textSize = 15.sp) {
                if (storyModule.nextStory(state)) { commit(); onConfetti() }
            }
            if (chapters.length() == 0) {
                Text("Noch keine Kapitel.", modifier = Modifier.markable("DopamineApp.kt:746 | StoryModule > Empty Text"), color = DopaminePalette.Muted, fontSize = 13.sp)
            } else {
                for (i in 0 until minOf(5, chapters.length())) {
                    val c = chapters.optJSONObject(i) ?: continue
                    Column(
                        modifier = Modifier.markable("DopamineApp.kt:751 | StoryModule > Chapter Column")
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
                            .padding(12.dp)
                    ) {
                        Text(c.optString("title", "Kapitel"), modifier = Modifier.markable("DopamineApp.kt:758 | StoryModule > Chapter Title"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(c.optString("text", ""), modifier = Modifier.markable("DopamineApp.kt:759 | StoryModule > Chapter Text"), color = DopaminePalette.Muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncScreen(state: JSONObject, onState: (String) -> Unit, repo: AppRepository, scope: kotlinx.coroutines.CoroutineScope) {
    var conceptText by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("quest") }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val kinds = listOf("quest" to "Quest", "loot" to "Loot", "story" to "Story", "paradise" to "Paradise", "crew" to "Crew")

    Column(
        modifier = Modifier.markable("DopamineApp.kt:776 | SyncScreen > Root Column")
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Konzepte & Sync", modifier = Modifier.markable("DopamineApp.kt:782 | SyncScreen > Title Text"), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)

        GlassCard(Modifier.markable("DopamineApp.kt:784 | SyncScreen > Neues Konzept Card")) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Neues Konzept", modifier = Modifier.markable("DopamineApp.kt:786 | SyncScreen > Neues Konzept Title"), color = DopaminePalette.Cyan, fontWeight = FontWeight.Black, fontSize = 15.sp)
                TextField(
                    value = conceptText,
                    onValueChange = { conceptText = it.take(220) },
                    placeholder = { Text("z. B. 5 Minuten Musik", color = DopaminePalette.Muted) },
                    colors = fieldColors(),
                    shape = RoundedCornerShape(24.dp),
                    singleLine = true,
                    modifier = Modifier.markable("DopamineApp.kt:794 | SyncScreen > TextField Konzept").fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    kinds.forEach { (k, label) ->
                        val selected = kind == k
                        Box(
                            modifier = Modifier.markable("DopamineApp.kt:803 | SyncScreen > Kind Chip")
                                .clip(CircleShape)
                                .background(if (selected) DopaminePalette.Pink.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.08f))
                                .border(1.dp, if (selected) Color.White.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.12f), CircleShape)
                                .clickable { kind = k }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(label, modifier = Modifier.markable("DopamineApp.kt:810 | SyncScreen > Kind Chip Label"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                JellyButton(
                    text = "Hinzufügen",
                    onClick = {
                        val text = conceptText.trim()
                        if (text.isNotEmpty()) {
                            StateOps.addConcept(state, text, kind)
                            conceptText = ""
                            onState(state.toString())
                        }
                    },
                    enabled = conceptText.isNotBlank(),
                    modifier = Modifier.markable("DopamineApp.kt:825 | SyncScreen > JellyButton Hinzufügen").fillMaxWidth(),
                    textSize = 16.sp
                )
            }
        }

        GlassCard(Modifier.markable("DopamineApp.kt:831 | SyncScreen > Konzepte Card")) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Konzepte (${StateOps.concepts(state).length()})", modifier = Modifier.markable("DopamineApp.kt:833 | SyncScreen > Konzepte Title"), color = DopaminePalette.Muted, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                val concepts = StateOps.concepts(state)
                if (concepts.length() == 0) {
                    Text("Noch keine Konzepte.", modifier = Modifier.markable("DopamineApp.kt:836 | SyncScreen > Konzepte Empty"), color = DopaminePalette.Muted, fontSize = 13.sp)
                } else {
                    for (i in 0 until concepts.length()) {
                        val c = concepts.optJSONObject(i) ?: continue
                        Row(
                            modifier = Modifier.markable("DopamineApp.kt:841 | SyncScreen > Konzept Row")
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(c.optString("text", ""), modifier = Modifier.markable("DopamineApp.kt:849 | SyncScreen > Konzept Text"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(c.optString("kind", "quest"), modifier = Modifier.markable("DopamineApp.kt:850 | SyncScreen > Konzept Kind"), color = DopaminePalette.Muted, fontSize = 11.sp)
                            }
                            IconButton(
                                onClick = {
                                    StateOps.deleteConcept(state, c.optString("id", ""))
                                    onState(state.toString())
                                },
                                modifier = Modifier.markable("DopamineApp.kt:857 | SyncScreen > IconButton Konzept Löschen")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Löschen", tint = DopaminePalette.Muted)
                            }
                        }
                    }
                }
            }
        }

        GlassCard(Modifier.markable("DopamineApp.kt:867 | SyncScreen > Daily Drop Card")) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("daily_drop.json", modifier = Modifier.markable("DopamineApp.kt:869 | SyncScreen > Daily Drop Title"), color = DopaminePalette.Cyan, fontWeight = FontWeight.Black, fontSize = 15.sp)
                val sync = StateOps.lastSync(state)
                if (sync != null) {
                    Text("Letzter Sync: ${sync.optString("source", "auto")} · ${sync.optInt("queue_added", 0)} neu", modifier = Modifier.markable("DopamineApp.kt:872 | SyncScreen > Letzter Sync Text"), color = DopaminePalette.Muted, fontSize = 13.sp)
                } else {
                    Text("Noch kein Sync.", modifier = Modifier.markable("DopamineApp.kt:874 | SyncScreen > Kein Sync Text"), color = DopaminePalette.Muted, fontSize = 13.sp)
                }
                JellyButton(
                    text = "Drop jetzt laden",
                    onClick = {
                        scope.launch {
                            val res = repo.syncDrop()
                            onState(repo.loadState())
                            Toast.makeText(context, if (res.ok) "Sync: +${res.added} Einträge" else "Sync fehlgeschlagen", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.markable("DopamineApp.kt:885 | SyncScreen > JellyButton Drop laden").fillMaxWidth(),
                    textSize = 16.sp,
                    colors = listOf(Color(0xFF67E8F9), Color(0xFF7EF0A5))
                )
                JellyButton(
                    text = "state.json kopieren",
                    onClick = {
                        clipboard.setText(AnnotatedString(state.toString()))
                        Toast.makeText(context, "State kopiert", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.markable("DopamineApp.kt:895 | SyncScreen > JellyButton State Kopieren").fillMaxWidth(),
                    textSize = 15.sp,
                    colors = listOf(Color(0xFF5B6B8C), Color(0xFF3A4457))
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun LootDialog(loot: JSONObject, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Loot!", modifier = Modifier.markable("DopamineApp.kt:909 | LootDialog > Title"), color = Color.White, fontWeight = FontWeight.Black) },
        text = {
            Column(
                modifier = Modifier.markable("DopamineApp.kt:912 | LootDialog > Content Column").fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RarityBadge(loot.optString("rarity", "common"), Modifier.markable("DopamineApp.kt:916 | LootDialog > RarityBadge").size(96.dp))
                Text(loot.optString("title", "Belohnung"), modifier = Modifier.markable("DopamineApp.kt:917 | LootDialog > Loot Title"), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, textAlign = TextAlign.Center)
                Text(loot.optString("text", ""), modifier = Modifier.markable("DopamineApp.kt:918 | LootDialog > Loot Text"), color = DopaminePalette.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                Text("+${loot.optInt("coins", 0)} Münzen · +${loot.optInt("xp", 0)} XP", modifier = Modifier.markable("DopamineApp.kt:919 | LootDialog > Loot Rewards"), color = DopaminePalette.Gold, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        confirmButton = {
            JellyButton("Nice!", onClick = onDismiss, modifier = Modifier.markable("DopamineApp.kt:923 | LootDialog > JellyButton Nice").fillMaxWidth(), textSize = 16.sp)
        }
    )
}
