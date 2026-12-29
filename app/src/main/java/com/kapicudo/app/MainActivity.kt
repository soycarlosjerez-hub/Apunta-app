package com.kapicudo.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import org.json.JSONArray
import org.json.JSONObject

// ID de banner de AdMob
private const val ADMOB_BANNER_ID = "ca-app-pub-4285091066134599/5673864891"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this) {}
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    KapicuApp()
                }
            }
        }
    }
}

@Composable
private fun AdmobFooterBanner() {
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { context ->
            AdView(context).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = ADMOB_BANNER_ID
                loadAd(AdRequest.Builder().build())
            }
        }
    )
}

private enum class Screen {
    HOME, GAME, HISTORY
}

private data class RoundScore(val team1: Int, val team2: Int)

private data class MatchRecord(
    val id: Long,
    val goal: Int,
    val mode: String,
    val team1Name: String,
    val team2Name: String,
    val team1Points: Int,
    val team2Points: Int,
    val winner: String,
    val rounds: List<RoundScore>
)

private data class ActiveMatch(
    val goal: Int,
    val mode: String,
    val team1Name: String,
    val team2Name: String,
    val team1Points: Int,
    val team2Points: Int,
    val rounds: List<RoundScore>,
    val winnerText: String,
    val matchSaved: Boolean
)

private const val PREFS_NAME = "kapicu_prefs"
private const val HISTORY_KEY = "history_json"
private const val ACTIVE_MATCH_KEY = "active_match_json"

private fun loadHistory(context: Context): List<MatchRecord> {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getString(HISTORY_KEY, null) ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        val list = mutableListOf<MatchRecord>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val roundsArr = obj.optJSONArray("rounds") ?: JSONArray()
            val rounds = mutableListOf<RoundScore>()
            for (j in 0 until roundsArr.length()) {
                val r = roundsArr.getJSONObject(j)
                rounds.add(RoundScore(r.optInt("t1"), r.optInt("t2")))
            }
            list.add(
                MatchRecord(
                    id = obj.optLong("id"),
                    goal = obj.optInt("goal"),
                    mode = obj.optString("mode"),
                    team1Name = obj.optString("team1Name"),
                    team2Name = obj.optString("team2Name"),
                    team1Points = obj.optInt("team1Points"),
                    team2Points = obj.optInt("team2Points"),
                    winner = obj.optString("winner"),
                    rounds = rounds
                )
            )
        }
        list
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveHistory(context: Context, history: List<MatchRecord>) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val arr = JSONArray()
    history.forEach { match ->
        val obj = JSONObject()
        obj.put("id", match.id)
        obj.put("goal", match.goal)
        obj.put("mode", match.mode)
        obj.put("team1Name", match.team1Name)
        obj.put("team2Name", match.team2Name)
        obj.put("team1Points", match.team1Points)
        obj.put("team2Points", match.team2Points)
        obj.put("winner", match.winner)
        val roundsArr = JSONArray()
        match.rounds.forEach { r ->
            val ro = JSONObject()
            ro.put("t1", r.team1)
            ro.put("t2", r.team2)
            roundsArr.put(ro)
        }
        obj.put("rounds", roundsArr)
        arr.put(obj)
    }
    prefs.edit().putString(HISTORY_KEY, arr.toString()).apply()
}

private fun saveActiveMatch(context: Context, match: ActiveMatch?) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    if (match == null) {
        prefs.edit().remove(ACTIVE_MATCH_KEY).apply()
        return
    }
    val obj = JSONObject()
    obj.put("goal", match.goal)
    obj.put("mode", match.mode)
    obj.put("team1Name", match.team1Name)
    obj.put("team2Name", match.team2Name)
    obj.put("team1Points", match.team1Points)
    obj.put("team2Points", match.team2Points)
    obj.put("winnerText", match.winnerText)
    obj.put("matchSaved", match.matchSaved)
    val roundsArr = JSONArray()
    match.rounds.forEach { r ->
        val ro = JSONObject()
        ro.put("t1", r.team1)
        ro.put("t2", r.team2)
        roundsArr.put(ro)
    }
    obj.put("rounds", roundsArr)
    prefs.edit().putString(ACTIVE_MATCH_KEY, obj.toString()).apply()
}

private fun loadActiveMatch(context: Context): ActiveMatch? {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getString(ACTIVE_MATCH_KEY, null) ?: return null
    return try {
        val obj = JSONObject(raw)
        val roundsArr = obj.optJSONArray("rounds") ?: JSONArray()
        val rounds = mutableListOf<RoundScore>()
        for (j in 0 until roundsArr.length()) {
            val r = roundsArr.getJSONObject(j)
            rounds.add(RoundScore(r.optInt("t1"), r.optInt("t2")))
        }
        ActiveMatch(
            goal = obj.optInt("goal", 200),
            mode = obj.optString("mode", "Individual"),
            team1Name = obj.optString("team1Name", "Equipo 1"),
            team2Name = obj.optString("team2Name", "Equipo 2"),
            team1Points = obj.optInt("team1Points", 0),
            team2Points = obj.optInt("team2Points", 0),
            rounds = rounds,
            winnerText = obj.optString("winnerText", ""),
            matchSaved = obj.optBoolean("matchSaved", false)
        )
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun KapicuApp() {
    val context = LocalContext.current
    var screen by rememberSaveable { mutableStateOf(Screen.HOME.name) }

    var selectedGoal by rememberSaveable { mutableIntStateOf(200) }
    var selectedMode by rememberSaveable { mutableStateOf("Individual") }
    var team1Name by rememberSaveable { mutableStateOf("") }
    var team2Name by rememberSaveable { mutableStateOf("") }

    var activeGoal by rememberSaveable { mutableIntStateOf(200) }
    var activeMode by rememberSaveable { mutableStateOf("Individual") }
    var activeTeam1 by rememberSaveable { mutableStateOf("Equipo 1") }
    var activeTeam2 by rememberSaveable { mutableStateOf("Equipo 2") }
    var team1Points by rememberSaveable { mutableIntStateOf(0) }
    var team2Points by rememberSaveable { mutableIntStateOf(0) }
    val rounds = remember { mutableStateListOf<RoundScore>() }
    val history = remember { mutableStateListOf<MatchRecord>() }
    var winnerText by rememberSaveable { mutableStateOf("") }
    var matchSaved by rememberSaveable { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var hasActiveMatch by rememberSaveable { mutableStateOf(false) }

    fun persistActiveMatch() {
        saveActiveMatch(
            context,
            ActiveMatch(
                goal = activeGoal,
                mode = activeMode,
                team1Name = activeTeam1,
                team2Name = activeTeam2,
                team1Points = team1Points,
                team2Points = team2Points,
                rounds = rounds.toList(),
                winnerText = winnerText,
                matchSaved = matchSaved
            )
        )
        hasActiveMatch = true
    }

    fun clearActiveMatch() {
        saveActiveMatch(context, null)
        hasActiveMatch = false
    }

    LaunchedEffect(Unit) {
        if (!loaded) {
            history.clear()
            history.addAll(loadHistory(context))
            val saved = loadActiveMatch(context)
            if (saved != null) {
                activeGoal = saved.goal
                activeMode = saved.mode
                activeTeam1 = saved.team1Name
                activeTeam2 = saved.team2Name
                team1Points = saved.team1Points
                team2Points = saved.team2Points
                rounds.clear()
                rounds.addAll(saved.rounds)
                winnerText = saved.winnerText
                matchSaved = saved.matchSaved
                hasActiveMatch = true
                if (screen == Screen.HOME.name && (saved.rounds.isNotEmpty() || saved.team1Points > 0 || saved.team2Points > 0 || saved.winnerText.isNotEmpty())) {
                    screen = Screen.GAME.name
                }
            }
            loaded = true
        }
    }

    fun persistHistory() {
        saveHistory(context, history.toList())
    }

    fun resetMatchState() {
        team1Points = 0
        team2Points = 0
        rounds.clear()
        winnerText = ""
        matchSaved = false
    }

    fun startMatch() {
        val t1 = team1Name.trim().ifEmpty { "Equipo 1" }
        val t2 = team2Name.trim().ifEmpty { "Equipo 2" }
        activeGoal = selectedGoal
        activeMode = selectedMode
        activeTeam1 = t1
        activeTeam2 = t2
        resetMatchState()
        persistActiveMatch()
        screen = Screen.GAME.name
    }

    fun recalculateTotals() {
        team1Points = rounds.sumOf { it.team1 }
        team2Points = rounds.sumOf { it.team2 }
        winnerText = when {
            team1Points >= activeGoal && team1Points > team2Points -> "¡Gana $activeTeam1!"
            team2Points >= activeGoal && team2Points > team1Points -> "¡Gana $activeTeam2!"
            team1Points >= activeGoal && team2Points >= activeGoal && team1Points == team2Points -> "Empate"
            else -> ""
        }
        if (winnerText.isEmpty()) {
            matchSaved = false
        }
        persistActiveMatch()
    }

    fun saveMatchToHistory() {
        if (matchSaved || rounds.isEmpty()) return
        val winner = when {
            team1Points >= activeGoal && team1Points > team2Points -> activeTeam1
            team2Points >= activeGoal && team2Points > team1Points -> activeTeam2
            team1Points > team2Points -> activeTeam1
            team2Points > team1Points -> activeTeam2
            else -> "Empate"
        }
        winnerText = if (winner == "Empate") "Empate" else "¡Gana $winner!"
        history.add(
            0,
            MatchRecord(
                id = System.currentTimeMillis(),
                goal = activeGoal,
                mode = activeMode,
                team1Name = activeTeam1,
                team2Name = activeTeam2,
                team1Points = team1Points,
                team2Points = team2Points,
                winner = winner,
                rounds = rounds.toList()
            )
        )
        matchSaved = true
        persistHistory()
        persistActiveMatch()
    }

    val currentScreen = runCatching { Screen.valueOf(screen) }.getOrDefault(Screen.HOME)

    when (currentScreen) {
        Screen.HOME -> HomeScreen(
            selectedGoal = selectedGoal,
            onGoalChange = { selectedGoal = it },
            selectedMode = selectedMode,
            onModeChange = { selectedMode = it },
            team1Name = team1Name,
            onTeam1Change = { team1Name = it },
            team2Name = team2Name,
            onTeam2Change = { team2Name = it },
            hasActiveMatch = hasActiveMatch,
            onContinue = {
                persistActiveMatch()
                screen = Screen.GAME.name
            },
            onStart = { startMatch() },
            onOpenHistory = { screen = Screen.HISTORY.name }
        )

        Screen.GAME -> GameScreen(
            goal = activeGoal,
            mode = activeMode,
            team1Name = activeTeam1,
            team2Name = activeTeam2,
            team1Points = team1Points,
            team2Points = team2Points,
            rounds = rounds,
            winnerText = winnerText,
            matchSaved = matchSaved,
            onAddRound = { p1, p2 ->
                if (!matchSaved) {
                    rounds.add(RoundScore(p1, p2))
                    recalculateTotals()
                }
            },
            onDeleteRound = { index ->
                if (index in rounds.indices && !matchSaved) {
                    rounds.removeAt(index)
                    recalculateTotals()
                }
            },
            onDeleteLastRound = {
                if (rounds.isNotEmpty() && !matchSaved) {
                    rounds.removeAt(rounds.lastIndex)
                    recalculateTotals()
                }
            },
            onResetMatch = {
                if (!matchSaved) {
                    resetMatchState()
                    persistActiveMatch()
                }
            },
            onFinish = { saveMatchToHistory() },
            onNewMatch = {
                team1Name = activeTeam1
                team2Name = activeTeam2
                selectedGoal = activeGoal
                selectedMode = activeMode
                clearActiveMatch()
                resetMatchState()
                screen = Screen.HOME.name
            },
            onBack = {
                persistActiveMatch()
                screen = Screen.HOME.name
            }
        )

        Screen.HISTORY -> HistoryScreen(
            history = history,
            onDeleteMatch = { id ->
                history.removeAll { it.id == id }
                persistHistory()
            },
            onClearHistory = {
                history.clear()
                persistHistory()
            },
            onBack = { screen = Screen.HOME.name }
        )
    }
}

@Composable
private fun HomeScreen(
    selectedGoal: Int,
    onGoalChange: (Int) -> Unit,
    selectedMode: String,
    onModeChange: (String) -> Unit,
    team1Name: String,
    onTeam1Change: (String) -> Unit,
    team2Name: String,
    onTeam2Change: (String) -> Unit,
    hasActiveMatch: Boolean,
    onContinue: () -> Unit,
    onStart: () -> Unit,
    onOpenHistory: () -> Unit
) {
    Scaffold(
        bottomBar = {
            Surface(shadowElevation = 2.dp) {
                AdmobFooterBanner()
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "ApuntaTu",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Marcador de dominó",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.secondary
            )
            Text(
                text = "200 / 300 / 500 / 999 • Funciona sin conexión",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary
            )

            if (hasActiveMatch) {
                Spacer(modifier = Modifier.height(20.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(text = "Tienes una partida en curso", fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
                            Text("Continuar partida")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Meta de puntos",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(200, 300, 500, 999).forEach { goal ->
                    val selected = selectedGoal == goal
                    if (selected) {
                        Button(onClick = { onGoalChange(goal) }, modifier = Modifier.weight(1f)) { Text("$goal") }
                    } else {
                        OutlinedButton(onClick = { onGoalChange(goal) }, modifier = Modifier.weight(1f)) { Text("$goal") }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Modalidad",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Individual", "Dobles 2v2").forEach { mode ->
                    val selected = selectedMode == mode
                    val label = if (mode == "Individual") "Individual" else "Dobles 2v2"
                    if (selected) {
                        Button(onClick = { onModeChange(mode) }, modifier = Modifier.weight(1f)) { Text(label) }
                    } else {
                        OutlinedButton(onClick = { onModeChange(mode) }, modifier = Modifier.weight(1f)) { Text(label) }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            OutlinedTextField(
                value = team1Name,
                onValueChange = onTeam1Change,
                label = { Text("Equipo / Jugador 1") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = team2Name,
                onValueChange = onTeam2Change,
                label = { Text("Equipo / Jugador 2") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))

            Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                Text("Iniciar partida nueva")
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(onClick = onOpenHistory, modifier = Modifier.fillMaxWidth()) {
                Text("Ver historial")
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "La partida en curso se guarda automáticamente aunque cierres la app o salgas de la pantalla.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}

@Composable
private fun GameScreen(
    goal: Int,
    mode: String,
    team1Name: String,
    team2Name: String,
    team1Points: Int,
    team2Points: Int,
    rounds: List<RoundScore>,
    winnerText: String,
    matchSaved: Boolean,
    onAddRound: (Int, Int) -> Unit,
    onDeleteRound: (Int) -> Unit,
    onDeleteLastRound: () -> Unit,
    onResetMatch: () -> Unit,
    onFinish: () -> Unit,
    onNewMatch: () -> Unit,
    onBack: () -> Unit
) {
    var roundTeam1 by rememberSaveable { mutableStateOf("") }
    var roundTeam2 by rememberSaveable { mutableStateOf("") }

    Scaffold(
        bottomBar = {
            Surface(shadowElevation = 2.dp) {
                AdmobFooterBanner()
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("← Inicio") }
                Text(text = "Marcador", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(64.dp))
            }

            Text(
                text = "Meta: $goal puntos • $mode",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ScoreCard(name = team1Name, points = team1Points, goal = goal, modifier = Modifier.weight(1f))
                ScoreCard(name = team2Name, points = team2Points, goal = goal, modifier = Modifier.weight(1f))
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(text = "Ronda ${rounds.size + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = roundTeam1,
                    onValueChange = { roundTeam1 = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Pts $team1Name") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = roundTeam2,
                    onValueChange = { roundTeam2 = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Pts $team2Name") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Button(
                onClick = {
                    val p1 = roundTeam1.toIntOrNull() ?: 0
                    val p2 = roundTeam2.toIntOrNull() ?: 0
                    if (p1 == 0 && p2 == 0) return@Button
                    onAddRound(p1, p2)
                    roundTeam1 = ""
                    roundTeam2 = ""
                },
                enabled = !matchSaved,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Agregar ronda")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onDeleteLastRound,
                    enabled = !matchSaved && rounds.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) { Text("Borrar última") }

                OutlinedButton(
                    onClick = onResetMatch,
                    enabled = !matchSaved && rounds.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) { Text("Reiniciar") }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onFinish,
                    enabled = !matchSaved && rounds.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) { Text("Guardar partida") }

                OutlinedButton(
                    onClick = onNewMatch,
                    modifier = Modifier.weight(1f)
                ) { Text("Nueva partida") }
            }

            if (winnerText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(text = winnerText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(text = "Marcador actual: $team1Points - $team2Points", style = MaterialTheme.typography.bodyMedium)
                        if (matchSaved) {
                            Text(text = "Partida guardada en historial.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            Text(text = "Puedes borrar una ronda si hubo un error antes de guardar.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(text = "Rondas anotadas", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))

            if (rounds.isEmpty()) {
                Text(
                    text = "Aún no hay rondas. Agrega los puntos de cada mano.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            } else {
                rounds.forEachIndexed { index, round ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "Ronda ${index + 1}")
                            Text(text = "${round.team1} - ${round.team2}", fontWeight = FontWeight.Medium)
                        }
                        TextButton(onClick = { onDeleteRound(index) }, enabled = !matchSaved) {
                            Text("Borrar")
                        }
                    }
                    Divider()
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ScoreCard(
    name: String,
    points: Int,
    goal: Int,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "$points", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Text(text = "de $goal", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun HistoryScreen(
    history: List<MatchRecord>,
    onDeleteMatch: (Long) -> Unit,
    onClearHistory: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        bottomBar = {
            Surface(shadowElevation = 2.dp) {
                AdmobFooterBanner()
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("← Inicio") }
                Text(text = "Historial", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(64.dp))
            }

            if (history.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClearHistory) { Text("Borrar todo") }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (history.isEmpty()) {
                Spacer(modifier = Modifier.height(24.dp))
                Text(text = "No hay partidas guardadas todavía.", style = MaterialTheme.typography.bodyLarge)
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(history) { _, match ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    text = "${match.team1Name} vs ${match.team2Name}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Meta ${match.goal} • ${match.mode}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(text = "Marcador: ${match.team1Points} - ${match.team2Points}", style = MaterialTheme.typography.bodyMedium)
                                Text(text = "Ganador: ${match.winner}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(text = "Rondas: ${match.rounds.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { onDeleteMatch(match.id) }) {
                                        Text("Borrar partida")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
