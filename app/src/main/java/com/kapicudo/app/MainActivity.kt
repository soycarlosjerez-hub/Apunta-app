package com.kapicudo.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import org.json.JSONArray
import org.json.JSONObject

// ===================== IDs DE ADMOB =====================
private const val ADMOB_BANNER_ID = "ca-app-pub-4285091066134599/5673864891"

// ===================== PREFERENCIAS =====================
private const val PREFS_NAME = "apuntatu_prefs"
private const val KEY_HISTORY = "history_v2"
private const val KEY_TOURNAMENTS = "tournaments_v2"
private const val KEY_DARK_MODE = "dark_mode"
private const val KEY_LAST_NAMES = "last_names"
private const val KEY_LAST_GOAL = "last_goal"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this) {}
        setContent {
            ApuntaTuApp()
        }
    }
}

// ===================== MODELOS =====================
private enum class Screen {
    HOME, GAME, HISTORY, LEADERBOARD, TOURNAMENTS, TOURNAMENT_DETAIL, BACKUP
}

private data class MatchRecord(
    val id: Long,
    val goal: Int,
    val mode: String,
    val names: List<String>,
    val totals: List<Int>,
    val winner: String,
    val rounds: List<List<Int>>
)

private data class TMatch(
    val id: Long,
    val round: Int,
    val a: String,
    val b: String,
    val sa: Int,
    val sb: Int,
    val winner: String
)

private data class Tournament(
    val id: Long,
    val name: String,
    val goal: Int,
    val teams: List<String>,
    val matches: List<TMatch>,
    val champion: String
)

private data class PlayerStat(
    val name: String,
    val played: Int,
    val wins: Int,
    val losses: Int,
    val winPct: Int,
    val streak: Int,
    val bestStreak: Int,
    val avgPoints: Int
)

// ===================== UTILIDADES =====================
private fun shareText(context: Context, text: String) {
    try {
        val send = Intent(Intent.ACTION_SEND)
        send.type = "text/plain"
        send.putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, "Compartir"))
    } catch (_: Exception) {
    }
}

private fun winnerNameFor(totals: List<Int>, names: List<String>, goal: Int, requireGoal: Boolean): String {
    val maxScore = totals.maxOrNull() ?: 0
    val topIndices = totals.indices.filter { totals[it] == maxScore }
    if (topIndices.size == 1) {
        if (!requireGoal || maxScore >= goal) {
            return names.getOrElse(topIndices[0]) { "Jugador ${topIndices[0] + 1}" }
        }
    }
    return if (requireGoal && maxScore < goal) "" else "Empate"
}

private fun computeTotals(rounds: List<List<Int>>, playerCount: Int): List<Int> {
    val totals = MutableList(playerCount) { 0 }
    rounds.forEach { r ->
        for (i in 0 until minOf(playerCount, r.size)) {
            totals[i] += r[i]
        }
    }
    return totals
}

// ===================== PERSISTENCIA =====================
private fun saveHistoryPrefs(context: Context, history: List<MatchRecord>) {
    val arr = JSONArray()
    history.forEach { m ->
        val o = JSONObject()
        o.put("id", m.id)
        o.put("goal", m.goal)
        o.put("mode", m.mode)
        o.put("names", JSONArray(m.names))
        o.put("totals", JSONArray(m.totals))
        o.put("winner", m.winner)
        val rArr = JSONArray()
        m.rounds.forEach { r -> rArr.put(JSONArray(r)) }
        o.put("rounds", rArr)
        arr.put(o)
    }
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        .putString(KEY_HISTORY, arr.toString()).apply()
}

private fun loadHistoryPrefs(context: Context): List<MatchRecord> {
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_HISTORY, null)
        ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        val list = mutableListOf<MatchRecord>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val nArr = o.optJSONArray("names") ?: JSONArray()
            val names = mutableListOf<String>()
            for (j in 0 until nArr.length()) names.add(nArr.getString(j))
            val tArr = o.optJSONArray("totals") ?: JSONArray()
            val totals = mutableListOf<Int>()
            for (j in 0 until tArr.length()) totals.add(tArr.getInt(j))
            val rArr = o.optJSONArray("rounds") ?: JSONArray()
            val rounds = mutableListOf<List<Int>>()
            for (j in 0 until rArr.length()) {
                val one = rArr.getJSONArray(j)
                val r = mutableListOf<Int>()
                for (k in 0 until one.length()) r.add(one.getInt(k))
                rounds.add(r)
            }
            if (names.size >= 2) {
                list.add(
                    MatchRecord(
                        id = o.optLong("id"),
                        goal = o.optInt("goal", 200),
                        mode = o.optString("mode", "Individual"),
                        names = names,
                        totals = if (totals.size == names.size) totals else computeTotals(rounds, names.size),
                        winner = o.optString("winner", ""),
                        rounds = rounds
                    )
                )
            }
        }
        list
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveTournamentsPrefs(context: Context, list: List<Tournament>) {
    val arr = JSONArray()
    list.forEach { t ->
        val o = JSONObject()
        o.put("id", t.id)
        o.put("name", t.name)
        o.put("goal", t.goal)
        o.put("teams", JSONArray(t.teams))
        o.put("champion", t.champion)
        val mArr = JSONArray()
        t.matches.forEach { m ->
            val mo = JSONObject()
            mo.put("id", m.id)
            mo.put("round", m.round)
            mo.put("a", m.a)
            mo.put("b", m.b)
            mo.put("sa", m.sa)
            mo.put("sb", m.sb)
            mo.put("winner", m.winner)
            mArr.put(mo)
        }
        o.put("matches", mArr)
        arr.put(o)
    }
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        .putString(KEY_TOURNAMENTS, arr.toString()).apply()
}

private fun loadTournamentsPrefs(context: Context): List<Tournament> {
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_TOURNAMENTS, null)
        ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        val list = mutableListOf<Tournament>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val tArr = o.optJSONArray("teams") ?: JSONArray()
            val teams = mutableListOf<String>()
            for (j in 0 until tArr.length()) teams.add(tArr.getString(j))
            val mArr = o.optJSONArray("matches") ?: JSONArray()
            val matches = mutableListOf<TMatch>()
            for (j in 0 until mArr.length()) {
                val mo = mArr.getJSONObject(j)
                matches.add(
                    TMatch(
                        id = mo.optLong("id"),
                        round = mo.optInt("round", 1),
                        a = mo.optString("a", ""),
                        b = mo.optString("b", ""),
                        sa = mo.optInt("sa", 0),
                        sb = mo.optInt("sb", 0),
                        winner = mo.optString("winner", "")
                    )
                )
            }
            list.add(
                Tournament(
                    id = o.optLong("id"),
                    name = o.optString("name", "Torneo"),
                    goal = o.optInt("goal", 200),
                    teams = teams,
                    matches = matches,
                    champion = o.optString("champion", "")
                )
            )
        }
        list
    } catch (_: Exception) {
        emptyList()
    }
}

private fun computePlayerStats(history: List<MatchRecord>): List<PlayerStat> {
    val played = mutableMapOf<String, Int>()
    val wins = mutableMapOf<String, Int>()
    val pointsSum = mutableMapOf<String, Int>()
    val currentStreak = mutableMapOf<String, Int>()
    val bestStreak = mutableMapOf<String, Int>()

    // history[0] es la más reciente; recorremos de antigua a reciente para rachas
    history.asReversed().forEach { m ->
        m.names.forEachIndexed { idx, name ->
            played[name] = (played[name] ?: 0) + 1
            val pts = m.totals.getOrElse(idx) { 0 }
            pointsSum[name] = (pointsSum[name] ?: 0) + pts
            if (m.winner == name) {
                wins[name] = (wins[name] ?: 0) + 1
                val s = (currentStreak[name] ?: 0) + 1
                currentStreak[name] = s
                if (s > (bestStreak[name] ?: 0)) bestStreak[name] = s
            } else {
                currentStreak[name] = 0
            }
        }
    }
    return played.keys.sorted().map { name ->
        val p = played[name] ?: 0
        val w = wins[name] ?: 0
        val l = p - w
        val pct = if (p > 0) (w * 100) / p else 0
        val avg = if (p > 0) (pointsSum[name] ?: 0) / p else 0
        PlayerStat(name, p, w, l, pct, currentStreak[name] ?: 0, bestStreak[name] ?: 0, avg)
    }.sortedWith(compareByDescending<PlayerStat> { it.wins }.thenByDescending { it.winPct })
}

private fun computeHeadToHead(history: List<MatchRecord>): List<String> {
    val pairs = mutableMapOf<Pair<String, String>, IntArray>()
    history.forEach { m ->
        for (i in 0 until m.names.size) {
            for (j in i + 1 until m.names.size) {
                val a = m.names[i]
                val b = m.names[j]
                val key = if (a < b) Pair(a, b) else Pair(b, a)
                val counter = pairs.getOrPut(key) { intArrayOf(0, 0) }
                if (m.winner == key.first) counter[0]++ else if (m.winner == key.second) counter[1]++
            }
        }
    }
    return pairs.entries
        .sortedByDescending { it.value[0] + it.value[1] }
        .take(8)
        .map { "${it.key.first} ${it.value[0]} - ${it.value[1]} ${it.key.second}" }
}

// ===================== TORNEOS: LLAVE =====================
private fun advanceTournament(t: Tournament): Tournament {
    if (t.champion.isNotEmpty()) return t
    if (t.matches.isEmpty()) return t
    val maxRound = t.matches.maxOf { it.round }
    val current = t.matches.filter { it.round == maxRound }
    if (current.any { it.winner.isEmpty() }) return t
    val qualifiers = current.map { it.winner }
    if (qualifiers.size <= 1) {
        return t.copy(champion = qualifiers.firstOrNull() ?: "")
    }
    val nextRound = maxRound + 1
    val updated = t.matches.toMutableList()
    var base = System.currentTimeMillis()
    var idx = 0
    while (idx < qualifiers.size) {
        if (idx + 1 < qualifiers.size) {
            updated.add(TMatch(base++, nextRound, qualifiers[idx], qualifiers[idx + 1], 0, 0, ""))
        } else {
            // Bye: pasa directo sin jugar
            updated.add(TMatch(base++, nextRound, qualifiers[idx], "", 0, 0, qualifiers[idx]))
        }
        idx += 2
    }
    return advanceTournament(t.copy(matches = updated))
}

// ===================== ADMOB FOOTER =====================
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

@Composable
private fun ThinLine() {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

// ===================== APP PRINCIPAL =====================
@Composable
private fun ApuntaTuApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    var darkTheme by remember { mutableStateOf(prefs.getBoolean(KEY_DARK_MODE, false)) }

    MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {

            var screen by remember { mutableStateOf(Screen.HOME) }

            // Configuración nueva partida
            var goalText by remember { mutableStateOf(prefs.getInt(KEY_LAST_GOAL, 200).toString()) }
            var mode by remember { mutableStateOf("Individual") }
            var playerCount by remember { mutableIntStateOf(2) }
            var name1 by remember { mutableStateOf("") }
            var name2 by remember { mutableStateOf("") }
            var name3 by remember { mutableStateOf("") }
            var name4 by remember { mutableStateOf("") }
            var recentNames by remember {
                mutableStateOf(
                    (prefs.getString(KEY_LAST_NAMES, "") ?: "").split(",").filter { it.isNotBlank() }
                )
            }

            // Estado partida activa
            var activeGoal by remember { mutableIntStateOf(200) }
            var activeMode by remember { mutableStateOf("Individual") }
            var activeNames by remember { mutableStateOf(listOf("Jugador 1", "Jugador 2")) }
            val rounds = remember { mutableStateListOf<List<Int>>() }
            var winnerText by remember { mutableStateOf("") }
            var matchSaved by remember { mutableStateOf(false) }
            var showBigNumbers by remember { mutableStateOf(false) }
            var undoIndex by remember { mutableIntStateOf(-1) }
            var undoPoints by remember { mutableStateOf(listOf<Int>()) }

            // Datos guardados
            val history = remember { mutableStateListOf<MatchRecord>() }
            val tournaments = remember { mutableStateListOf<Tournament>() }
            var loaded by remember { mutableStateOf(false) }

            // Torneos UI
            var selectedTournamentLongId by remember { mutableLongStateOf(-1L) }
            var newTournamentName by remember { mutableStateOf("") }
            var newTournamentTeams by remember { mutableStateOf("") }
            var newTournamentGoal by remember { mutableStateOf("200") }
            var tournamentMessage by remember { mutableStateOf("") }

            // Partida vinculada a torneo
            var playingTournamentId by remember { mutableLongStateOf(0L) }
            var playingMatchId by remember { mutableLongStateOf(0L) }

            // Confirmaciones y backup
            var confirmTitle by remember { mutableStateOf("") }
            var confirmMessage by remember { mutableStateOf("") }
            var pendingConfirm by remember { mutableStateOf<(() -> Unit)?>(null) }
            var backupText by remember { mutableStateOf("") }
            var backupMessage by remember { mutableStateOf("") }

            LaunchedEffect(Unit) {
                if (!loaded) {
                    history.addAll(loadHistoryPrefs(context))
                    tournaments.addAll(loadTournamentsPrefs(context))
                    loaded = true
                }
            }

            fun persistHistory() = saveHistoryPrefs(context, history.toList())
            fun persistTournaments() = saveTournamentsPrefs(context, tournaments.toList())

            fun rememberNames(used: List<String>) {
                val clean = used.map { it.trim() }.filter { it.isNotEmpty() }
                val merged = (clean + recentNames).distinct().take(12)
                recentNames = merged
                prefs.edit().putString(KEY_LAST_NAMES, merged.joinToString(",")).apply()
            }

            fun askConfirm(title: String, message: String, action: () -> Unit) {
                confirmTitle = title
                confirmMessage = message
                pendingConfirm = action
            }

            fun recalcWinner() {
                val totals = computeTotals(rounds, activeNames.size)
                val w = winnerNameFor(totals, activeNames, activeGoal, true)
                winnerText = when {
                    w.isEmpty() -> ""
                    w == "Empate" -> "Empate en la meta ($activeGoal)"
                    else -> "¡Gana $w!"
                }
            }

            fun clearMatchState() {
                rounds.clear()
                winnerText = ""
                matchSaved = false
                undoIndex = -1
                undoPoints = emptyList()
            }

            fun startMatch(tournamentId: Long = 0L, matchId: Long = 0L, goal: Int, names: List<String>, modeName: String) {
                activeGoal = goal
                activeMode = modeName
                activeNames = names
                clearMatchState()
                playingTournamentId = tournamentId
                playingMatchId = matchId
                prefs.edit().putInt(KEY_LAST_GOAL, goal).apply()
                rememberNames(names)
                screen = Screen.GAME
            }

            fun saveCurrentMatch() {
                if (matchSaved || rounds.isEmpty()) return
                val totals = computeTotals(rounds, activeNames.size)
                val wName = winnerNameFor(totals, activeNames, activeGoal, false)
                val displayWinner = if (wName == "Empate") "Empate" else wName
                winnerText = if (wName == "Empate") "Empate final" else "¡Gana $wName!"
                history.add(
                    0,
                    MatchRecord(
                        id = System.currentTimeMillis(),
                        goal = activeGoal,
                        mode = activeMode,
                        names = activeNames,
                        totals = totals,
                        winner = displayWinner,
                        rounds = rounds.map { it.toList() }
                    )
                )
                matchSaved = true
                persistHistory()

                // Si la partida pertenece a un torneo, actualizar llave
                if (playingTournamentId != 0L && playingMatchId != 0L) {
                    val tIdx = tournaments.indexOfFirst { it.id == playingTournamentId }
                    if (tIdx >= 0) {
                        val t = tournaments[tIdx]
                        val mIdx = t.matches.indexOfFirst { it.id == playingMatchId }
                        if (mIdx >= 0 && t.matches[mIdx].winner.isEmpty()) {
                            val m = t.matches[mIdx]
                            val sa = totals.getOrElse(0) { 0 }
                            val sb = totals.getOrElse(1) { 0 }
                            val winner = if (wName == "Empate") {
                                // En torneo no puede haber empate: gana quien tenga más; si empata, local (a desempate manual no aplica)
                                m.a
                            } else {
                                if (wName == m.a) m.a else m.b
                            }
                            val newMatches = t.matches.toMutableList()
                            newMatches[mIdx] = m.copy(sa = sa, sb = sb, winner = winner)
                            val updated = advanceTournament(t.copy(matches = newMatches))
                            tournaments[tIdx] = updated
                            persistTournaments()
                            selectedTournamentLongId = t.id
                            screen = Screen.TOURNAMENT_DETAIL
                        }
                    }
                }
            }

            // Diálogo de confirmación genérico
            val confirmAction = pendingConfirm
            if (confirmAction != null) {
                AlertDialog(
                    onDismissRequest = { pendingConfirm = null },
                    title = { Text(confirmTitle) },
                    text = { Text(confirmMessage) },
                    confirmButton = {
                        TextButton(onClick = {
                            pendingConfirm = null
                            confirmAction.invoke()
                        }) { Text("Confirmar") }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingConfirm = null }) { Text("Cancelar") }
                    }
                )
            }

            // Modo números grandes (pantalla completa para la mesa)
            if (showBigNumbers) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable { showBigNumbers = false }
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val totals = computeTotals(rounds, activeNames.size)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = "Toca la pantalla para volver",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        activeNames.forEachIndexed { idx, name ->
                            Text(
                                text = name,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "${totals.getOrElse(idx) { 0 }}",
                                style = MaterialTheme.typography.displayLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                }
                return@Surface
            }

            when (screen) {
                Screen.HOME -> HomeScreen(
                    goalText = goalText,
                    onGoalTextChange = { goalText = it },
                    mode = mode,
                    onModeChange = { mode = it },
                    playerCount = playerCount,
                    onPlayerCountChange = { playerCount = it },
                    name1 = name1, onName1Change = { name1 = it },
                    name2 = name2, onName2Change = { name2 = it },
                    name3 = name3, onName3Change = { name3 = it },
                    name4 = name4, onName4Change = { name4 = it },
                    darkTheme = darkTheme,
                    onToggleDark = {
                        darkTheme = !darkTheme
                        prefs.edit().putBoolean(KEY_DARK_MODE, darkTheme).apply()
                    },
                    recentNames = recentNames,
                    onPickRecent = { picked ->
                        val emptySlot = when {
                            name1.isBlank() -> 1
                            name2.isBlank() -> 2
                            mode == "Individual" && playerCount >= 3 && name3.isBlank() -> 3
                            mode == "Individual" && playerCount >= 4 && name4.isBlank() -> 4
                            else -> 2
                        }
                        when (emptySlot) {
                            1 -> name1 = picked
                            2 -> name2 = picked
                            3 -> name3 = picked
                            else -> name4 = picked
                        }
                    },
                    onStart = {
                        val goal = (goalText.toIntOrNull() ?: 200).coerceIn(1, 9999)
                        val effectivePlayers = if (mode == "Dobles 2v2") 2 else playerCount
                        val rawNames = when (effectivePlayers) {
                            2 -> listOf(name1, name2)
                            3 -> listOf(name1, name2, name3)
                            else -> listOf(name1, name2, name3, name4)
                        }
                        val finalNames = rawNames.mapIndexed { i, s ->
                            s.trim().ifEmpty {
                                if (mode == "Dobles 2v2") "Equipo ${i + 1}" else "Jugador ${i + 1}"
                            }
                        }
                        startMatch(0L, 0L, goal, finalNames, mode)
                    },
                    onOpenHistory = { screen = Screen.HISTORY },
                    onOpenLeaderboard = { screen = Screen.LEADERBOARD },
                    onOpenTournaments = { screen = Screen.TOURNAMENTS },
                    onOpenBackup = { screen = Screen.BACKUP }
                )

                Screen.GAME -> {
                    val totals = computeTotals(rounds, activeNames.size)
                    GameScreen(
                        goal = activeGoal,
                        mode = activeMode,
                        names = activeNames,
                        totals = totals,
                        rounds = rounds,
                        winnerText = winnerText,
                        matchSaved = matchSaved,
                        undoIndex = undoIndex,
                        isTournamentMatch = playingTournamentId != 0L,
                        onAddRound = { pts ->
                            if (!matchSaved) {
                                rounds.add(pts)
                                undoIndex = -1
                                recalcWinner()
                            }
                        },
                        onUpdateRound = { index, pts ->
                            if (index in rounds.indices && !matchSaved) {
                                rounds[index] = pts
                                undoIndex = -1
                                recalcWinner()
                            }
                        },
                        onDeleteRound = { index ->
                            if (index in rounds.indices && !matchSaved) {
                                askConfirm("Borrar ronda", "¿Seguro que deseas borrar la ronda ${index + 1}?") {
                                    undoPoints = rounds[index]
                                    undoIndex = index
                                    rounds.removeAt(index)
                                    recalcWinner()
                                }
                            }
                        },
                        onUndoDelete = {
                            if (undoIndex in 0..rounds.size) {
                                rounds.add(undoIndex, undoPoints)
                            } else {
                                rounds.add(undoPoints)
                            }
                            undoIndex = -1
                            undoPoints = emptyList()
                            recalcWinner()
                        },
                        onResetMatch = {
                            if (rounds.isNotEmpty() && !matchSaved) {
                                askConfirm("Reiniciar partida", "¿Deseas borrar todas las rondas anotadas en esta partida?") {
                                    clearMatchState()
                                }
                            }
                        },
                        onSaveMatch = { saveCurrentMatch() },
                        onBigNumbers = { showBigNumbers = true },
                        onNewMatch = { screen = Screen.HOME },
                        onOpenTournamentsBack = { screen = Screen.TOURNAMENT_DETAIL },
                        onBack = { screen = Screen.HOME }
                    )
                }

                Screen.HISTORY -> HistoryScreen(
                    history = history,
                    onDeleteMatch = { id ->
                        val m = history.firstOrNull { it.id == id }
                        val label = m?.let { it.names.joinToString(" vs ") } ?: "esta partida"
                        askConfirm("Borrar partida", "¿Borrar la partida $label del historial?") {
                            history.removeAll { it.id == id }
                            persistHistory()
                        }
                    },
                    onClearHistory = {
                        askConfirm("Borrar todo", "¿Seguro que deseas borrar TODO el historial guardado?") {
                            history.clear()
                            persistHistory()
                        }
                    },
                    onBack = { screen = Screen.HOME }
                )

                Screen.LEADERBOARD -> LeaderboardScreen(
                    history = history,
                    onBack = { screen = Screen.HOME }
                )

                Screen.TOURNAMENTS -> TournamentsScreen(
                    tournaments = tournaments,
                    name = newTournamentName,
                    onNameChange = { newTournamentName = it },
                    teamsText = newTournamentTeams,
                    onTeamsChange = { newTournamentTeams = it },
                    goalText = newTournamentGoal,
                    onGoalChange = { newTournamentGoal = it },
                    message = tournamentMessage,
                    onCreate = {
                        val rawTeams = newTournamentTeams.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                        val teams = if (rawTeams.size > 16) rawTeams.take(16) else rawTeams
                        if (teams.size < 2) {
                            tournamentMessage = "Escribe al menos 2 equipos (uno por línea)."
                        } else {
                            val goal = (newTournamentGoal.toIntOrNull() ?: 200).coerceIn(1, 9999)
                            val matches = mutableListOf<TMatch>()
                            var base = System.currentTimeMillis()
                            var i = 0
                            while (i < teams.size) {
                                if (i + 1 < teams.size) {
                                    matches.add(TMatch(base++, 1, teams[i], teams[i + 1], 0, 0, ""))
                                } else {
                                    matches.add(TMatch(base++, 1, teams[i], "", 0, 0, teams[i]))
                                }
                                i += 2
                            }
                            val tName = newTournamentName.trim().ifEmpty { "Torneo 2v2 (${teams.size} equipos)" }
                            val t = advanceTournament(Tournament(System.currentTimeMillis(), tName, goal, teams, matches, ""))
                            tournaments.add(0, t)
                            persistTournaments()
                            newTournamentName = ""
                            newTournamentTeams = ""
                            tournamentMessage = "Torneo creado con ${teams.size} equipos."
                            selectedTournamentLongId = t.id
                            screen = Screen.TOURNAMENT_DETAIL
                        }
                    },
                    onOpenTournament = { id ->
                        selectedTournamentLongId = id
                        tournamentMessage = ""
                        screen = Screen.TOURNAMENT_DETAIL
                    },
                    onDeleteTournament = { id ->
                        askConfirm("Borrar torneo", "¿Seguro que deseas borrar este torneo?") {
                            tournaments.removeAll { it.id == id }
                            persistTournaments()
                        }
                    },
                    onBack = { screen = Screen.HOME }
                )

                Screen.TOURNAMENT_DETAIL -> {
                    val t = tournaments.firstOrNull { it.id == selectedTournamentLongId }
                    TournamentDetailScreen(
                        tournament = t,
                        onPlayMatch = { m ->
                            if (t != null) {
                                startMatch(t.id, m.id, t.goal, listOf(m.a, m.b), "Torneo 2v2")
                            }
                        },
                        onShareChampion = {
                            if (t != null && t.champion.isNotEmpty()) {
                                shareText(
                                    context,
                                    "🏆 Campeón del ${t.name}: ${t.champion}\n¡ApuntaTu - Marcador de dominó!"
                                )
                            }
                        },
                        onShareTournament = {
                            if (t != null) {
                                val sb = StringBuilder()
                                sb.appendLine("Llave: ${t.name} (Meta ${t.goal})")
                                val roundsList = t.matches.map { it.round }.distinct().sorted()
                                roundsList.forEach { r ->
                                    sb.appendLine("— Ronda $r —")
                                    t.matches.filter { it.round == r }.forEach { m ->
                                        if (m.b.isEmpty()) {
                                            sb.appendLine("${m.a} pasa directo")
                                        } else {
                                            val res = if (m.winner.isNotEmpty()) "${m.sa}-${m.sb} (Gana ${m.winner})" else "Pendiente"
                                            sb.appendLine("${m.a} vs ${m.b}: $res")
                                        }
                                    }
                                }
                                if (t.champion.isNotEmpty()) sb.appendLine("🏆 Campeón: ${t.champion}")
                                shareText(context, sb.toString().trim())
                            }
                        },
                        onBack = { screen = Screen.TOURNAMENTS }
                    )
                }

                Screen.BACKUP -> BackupScreen(
                    text = backupText,
                    onTextChange = { backupText = it },
                    message = backupMessage,
                    onExport = {
                        val root = JSONObject()
                        val hArr = JSONArray()
                        history.forEach { m ->
                            val o = JSONObject()
                            o.put("id", m.id)
                            o.put("goal", m.goal)
                            o.put("mode", m.mode)
                            o.put("names", JSONArray(m.names))
                            o.put("totals", JSONArray(m.totals))
                            o.put("winner", m.winner)
                            val rArr = JSONArray()
                            m.rounds.forEach { r -> rArr.put(JSONArray(r)) }
                            o.put("rounds", rArr)
                            hArr.put(o)
                        }
                        root.put("history", hArr)
                        val tArr = JSONArray()
                        tournaments.forEach { t ->
                            val o = JSONObject()
                            o.put("id", t.id)
                            o.put("name", t.name)
                            o.put("goal", t.goal)
                            o.put("teams", JSONArray(t.teams))
                            o.put("champion", t.champion)
                            val mArr = JSONArray()
                            t.matches.forEach { m ->
                                val mo = JSONObject()
                                mo.put("id", m.id)
                                mo.put("round", m.round)
                                mo.put("a", m.a)
                                mo.put("b", m.b)
                                mo.put("sa", m.sa)
                                mo.put("sb", m.sb)
                                mo.put("winner", m.winner)
                                mArr.put(mo)
                            }
                            o.put("matches", mArr)
                            tArr.put(o)
                        }
                        root.put("tournaments", tArr)
                        backupText = root.toString()
                        backupMessage = "Respaldo generado. Usa Compartir para guardarlo donde quieras."
                    },
                    onImport = {
                        try {
                            val root = JSONObject(backupText.trim())
                            val hArr = root.optJSONArray("history") ?: JSONArray()
                            val newHistory = mutableListOf<MatchRecord>()
                            for (i in 0 until hArr.length()) {
                                val o = hArr.getJSONObject(i)
                                val nArr = o.optJSONArray("names") ?: JSONArray()
                                val names = mutableListOf<String>()
                                for (j in 0 until nArr.length()) names.add(nArr.getString(j))
                                val tArr = o.optJSONArray("totals") ?: JSONArray()
                                val totals = mutableListOf<Int>()
                                for (j in 0 until tArr.length()) totals.add(tArr.getInt(j))
                                val rArr = o.optJSONArray("rounds") ?: JSONArray()
                                val rds = mutableListOf<List<Int>>()
                                for (j in 0 until rArr.length()) {
                                    val one = rArr.getJSONArray(j)
                                    val r = mutableListOf<Int>()
                                    for (k in 0 until one.length()) r.add(one.getInt(k))
                                    rds.add(r)
                                }
                                if (names.size >= 2) {
                                    newHistory.add(
                                        MatchRecord(
                                            id = o.optLong("id", System.currentTimeMillis() + i),
                                            goal = o.optInt("goal", 200),
                                            mode = o.optString("mode", "Individual"),
                                            names = names,
                                            totals = if (totals.size == names.size) totals else computeTotals(rds, names.size),
                                            winner = o.optString("winner", ""),
                                            rounds = rds
                                        )
                                    )
                                }
                            }
                            val tArr = root.optJSONArray("tournaments") ?: JSONArray()
                            val newTournaments = mutableListOf<Tournament>()
                            for (i in 0 until tArr.length()) {
                                val o = tArr.getJSONObject(i)
                                val teamsArr = o.optJSONArray("teams") ?: JSONArray()
                                val teams = mutableListOf<String>()
                                for (j in 0 until teamsArr.length()) teams.add(teamsArr.getString(j))
                                val mArr = o.optJSONArray("matches") ?: JSONArray()
                                val matches = mutableListOf<TMatch>()
                                for (j in 0 until mArr.length()) {
                                    val mo = mArr.getJSONObject(j)
                                    matches.add(
                                        TMatch(
                                            id = mo.optLong("id"),
                                            round = mo.optInt("round", 1),
                                            a = mo.optString("a", ""),
                                            b = mo.optString("b", ""),
                                            sa = mo.optInt("sa", 0),
                                            sb = mo.optInt("sb", 0),
                                            winner = mo.optString("winner", "")
                                        )
                                    )
                                }
                                newTournaments.add(
                                    Tournament(
                                        id = o.optLong("id"),
                                        name = o.optString("name", "Torneo"),
                                        goal = o.optInt("goal", 200),
                                        teams = teams,
                                        matches = matches,
                                        champion = o.optString("champion", "")
                                    )
                                )
                            }
                            askConfirm("Importar respaldo", "Se reemplazará tu historial y torneos actuales por los del respaldo (${newHistory.size} partidas, ${newTournaments.size} torneos). ¿Continuar?") {
                                history.clear()
                                history.addAll(newHistory)
                                tournaments.clear()
                                tournaments.addAll(newTournaments)
                                persistHistory()
                                persistTournaments()
                                backupMessage = "Respaldo importado correctamente."
                            }
                        } catch (e: Exception) {
                            backupMessage = "No se pudo importar: pega el texto completo del respaldo."
                        }
                    },
                    onShare = {
                        if (backupText.isBlank()) {
                            backupMessage = "Primero pulsa 'Generar respaldo'."
                        } else {
                            shareText(context, backupText)
                        }
                    },
                    onBack = { screen = Screen.HOME }
                )
            }
        }
    }
}

// ===================== PANTALLA INICIO =====================
@Composable
private fun HomeScreen(
    goalText: String,
    onGoalTextChange: (String) -> Unit,
    mode: String,
    onModeChange: (String) -> Unit,
    playerCount: Int,
    onPlayerCountChange: (Int) -> Unit,
    name1: String, onName1Change: (String) -> Unit,
    name2: String, onName2Change: (String) -> Unit,
    name3: String, onName3Change: (String) -> Unit,
    name4: String, onName4Change: (String) -> Unit,
    darkTheme: Boolean,
    onToggleDark: () -> Unit,
    recentNames: List<String>,
    onPickRecent: (String) -> Unit,
    onStart: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    onOpenTournaments: () -> Unit,
    onOpenBackup: () -> Unit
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "ApuntaTu", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onToggleDark) {
                    Text(if (darkTheme) "Modo claro" else "Modo oscuro")
                }
            }
            Text(
                text = "Anotador de puntos de dominó (no es un juego de dominó)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            Text(
                text = "Funciona sin conexión",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(text = "Meta de puntos (puedes escribir cualquiera)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = goalText,
                onValueChange = { onGoalTextChange(it.filter { ch -> ch.isDigit() }.take(4)) },
                label = { Text("Puntos para ganar (ej. 100, 200, 500, 750)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(200, 300, 500, 700).forEach { g ->
                    OutlinedButton(onClick = { onGoalTextChange("$g") }, modifier = Modifier.weight(1f)) {
                        Text("$g")
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { onGoalTextChange("100") }, modifier = Modifier.weight(1f)) { Text("100") }
                OutlinedButton(onClick = { onGoalTextChange("150") }, modifier = Modifier.weight(1f)) { Text("150") }
                OutlinedButton(onClick = { onGoalTextChange("999") }, modifier = Modifier.weight(1f)) { Text("999") }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(text = "Modalidad", style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode == "Individual") {
                    Button(onClick = { onModeChange("Individual") }, modifier = Modifier.weight(1f)) { Text("Individual") }
                } else {
                    OutlinedButton(onClick = { onModeChange("Individual") }, modifier = Modifier.weight(1f)) { Text("Individual") }
                }
                if (mode == "Dobles 2v2") {
                    Button(onClick = { onModeChange("Dobles 2v2") }, modifier = Modifier.weight(1f)) { Text("Dobles 2v2") }
                } else {
                    OutlinedButton(onClick = { onModeChange("Dobles 2v2") }, modifier = Modifier.weight(1f)) { Text("Dobles 2v2") }
                }
            }

            if (mode == "Individual") {
                Spacer(modifier = Modifier.height(12.dp))
                Text(text = "Número de jugadores", style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 3, 4).forEach { n ->
                        if (playerCount == n) {
                            Button(onClick = { onPlayerCountChange(n) }, modifier = Modifier.weight(1f)) { Text("$n jugadores") }
                        } else {
                            OutlinedButton(onClick = { onPlayerCountChange(n) }, modifier = Modifier.weight(1f)) { Text("$n jugadores") }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val count = if (mode == "Dobles 2v2") 2 else playerCount
            val p1Label = if (mode == "Dobles 2v2") "Equipo / Pareja 1" else "Jugador 1"
            val p2Label = if (mode == "Dobles 2v2") "Equipo / Pareja 2" else "Jugador 2"

            OutlinedTextField(value = name1, onValueChange = onName1Change, label = { Text(p1Label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(value = name2, onValueChange = onName2Change, label = { Text(p2Label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (count >= 3) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(value = name3, onValueChange = onName3Change, label = { Text("Jugador 3") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            if (count >= 4) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(value = name4, onValueChange = onName4Change, label = { Text("Jugador 4") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }

            if (recentNames.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(text = "Nombres recientes (toca para rellenar):", style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
                recentNames.take(6).forEach { rn ->
                    TextButton(onClick = { onPickRecent(rn) }, modifier = Modifier.align(Alignment.Start)) {
                        Text("+ $rn")
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                Text("Iniciar partida")
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenTournaments, modifier = Modifier.fillMaxWidth()) {
                Text("Torneos 2v2 (llaves)")
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenLeaderboard, modifier = Modifier.fillMaxWidth()) {
                Text("Tabla de posiciones y estadísticas")
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenHistory, modifier = Modifier.fillMaxWidth()) {
                Text("Historial de partidas")
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenBackup, modifier = Modifier.fillMaxWidth()) {
                Text("Copia de seguridad (exportar / importar)")
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

// ===================== FILA DE RONDA (con editar / borrar) =====================
@Composable
private fun RoundRow(
    index: Int,
    points: List<Int>,
    labels: List<String>,
    enabled: Boolean,
    onUpdate: (List<Int>) -> Unit,
    onDelete: () -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    var v0 by remember { mutableStateOf("") }
    var v1 by remember { mutableStateOf("") }
    var v2 by remember { mutableStateOf("") }
    var v3 by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (!editing) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Ronda ${index + 1}", fontWeight = FontWeight.Medium)
                    Text(text = points.joinToString(" - "))
                }
                TextButton(onClick = {
                    v0 = points.getOrElse(0) { 0 }.toString()
                    v1 = points.getOrElse(1) { 0 }.toString()
                    v2 = points.getOrElse(2) { 0 }.toString()
                    v3 = points.getOrElse(3) { 0 }.toString()
                    editing = true
                }, enabled = enabled) {
                    Text("Editar")
                }
                TextButton(onClick = onDelete, enabled = enabled) {
                    Text("Borrar")
                }
            }
        } else {
            Text(text = "Editando ronda ${index + 1}", fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = v0,
                    onValueChange = { v0 = it.filter { c -> c.isDigit() } },
                    label = { Text(labels.getOrElse(0) { "P1" }.take(8)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = v1,
                    onValueChange = { v1 = it.filter { c -> c.isDigit() } },
                    label = { Text(labels.getOrElse(1) { "P2" }.take(8)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            if (points.size >= 3) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = v2,
                        onValueChange = { v2 = it.filter { c -> c.isDigit() } },
                        label = { Text(labels.getOrElse(2) { "P3" }.take(8)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (points.size >= 4) {
                        OutlinedTextField(
                            value = v3,
                            onValueChange = { v3 = it.filter { c -> c.isDigit() } },
                            label = { Text(labels.getOrElse(3) { "P4" }.take(8)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            Row {
                TextButton(onClick = {
                    val updated = listOf(v0, v1, v2, v3).take(points.size).map { it.toIntOrNull() ?: 0 }
                    onUpdate(updated)
                    editing = false
                }) { Text("Guardar cambios") }
                TextButton(onClick = { editing = false }) { Text("Cancelar") }
            }
        }
        ThinLine()
    }
}

// ===================== PANTALLA JUEGO =====================
@Composable
private fun GameScreen(
    goal: Int,
    mode: String,
    names: List<String>,
    totals: List<Int>,
    rounds: List<List<Int>>,
    winnerText: String,
    matchSaved: Boolean,
    undoIndex: Int,
    isTournamentMatch: Boolean,
    onAddRound: (List<Int>) -> Unit,
    onUpdateRound: (Int, List<Int>) -> Unit,
    onDeleteRound: (Int) -> Unit,
    onUndoDelete: () -> Unit,
    onResetMatch: () -> Unit,
    onSaveMatch: () -> Unit,
    onBigNumbers: () -> Unit,
    onNewMatch: () -> Unit,
    onOpenTournamentsBack: () -> Unit,
    onBack: () -> Unit
) {
    var inputs by remember { mutableStateOf(mutableListOf("0", "0", "0", "0")) }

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
                TextButton(onClick = onBigNumbers) { Text("Grande") }
            }

            Text(
                text = "Meta: $goal puntos • $mode",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            Text(
                text = "Toca 'Grande' para ver los números grandes en la mesa.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Tarjetas de marcador
            if (names.size <= 2) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ScoreCard(name = names[0], points = totals[0], goal = goal, onClick = onBigNumbers, modifier = Modifier.weight(1f))
                    ScoreCard(name = names[1], points = totals[1], goal = goal, onClick = onBigNumbers, modifier = Modifier.weight(1f))
                }
            } else {
                names.forEachIndexed { idx, n ->
                    ScoreCard(name = n, points = totals.getOrElse(idx) { 0 }, goal = goal, onClick = onBigNumbers, modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(text = "Ronda ${rounds.size + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(6.dp))

            names.forEachIndexed { idx, n ->
                OutlinedTextField(
                    value = inputs[idx],
                    onValueChange = { newVal ->
                        val filtered = newVal.filter { it.isDigit() }
                        val next = inputs.toMutableList()
                        next[idx] = filtered
                        inputs = next
                    },
                    label = { Text("Pts $n") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    enabled = !matchSaved,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    val pts = names.indices.map { inputs.getOrElse(it) { "0" }.toIntOrNull() ?: 0 }
                    if (pts.all { it == 0 }) return@Button
                    onAddRound(pts)
                    val cleared = mutableListOf("0", "0", "0", "0")
                    inputs = cleared
                },
                enabled = !matchSaved,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Agregar ronda")
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onResetMatch,
                    enabled = !matchSaved && rounds.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) { Text("Reiniciar") }

                OutlinedButton(
                    onClick = onSaveMatch,
                    enabled = !matchSaved && rounds.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) { Text(if (isTournamentMatch) "Guardar y seguir torneo" else "Guardar partida") }
            }

            if (undoIndex >= 0 && !matchSaved) {
                Spacer(modifier = Modifier.height(8.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Ronda borrada")
                        TextButton(onClick = onUndoDelete) { Text("Deshacer") }
                    }
                }
            }

            if (winnerText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                Card(modifier = Modifier.fillMaxWidth().clickable { onBigNumbers() }) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(text = winnerText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(text = "Marcador: " + totals.joinToString(" - "))
                        Text(
                            text = if (matchSaved) "Guardada en el historial." else "Puedes editar/borrar rondas o guardar.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (matchSaved && isTournamentMatch) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(onClick = onOpenTournamentsBack, modifier = Modifier.fillMaxWidth()) {
                                Text("Ver llave del torneo")
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(text = "Rondas anotadas (${rounds.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(6.dp))

            if (rounds.isEmpty()) {
                Text(text = "Aún no hay rondas anotadas.", color = MaterialTheme.colorScheme.secondary)
            } else {
                rounds.forEachIndexed { index, pts ->
                    RoundRow(
                        index = index,
                        points = pts,
                        labels = names,
                        enabled = !matchSaved,
                        onUpdate = { newPts -> onUpdateRound(index, newPts) },
                        onDelete = { onDeleteRound(index) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onNewMatch, modifier = Modifier.fillMaxWidth()) {
                Text("Nueva partida")
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ScoreCard(name: String, points: Int, goal: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier = modifier.clickable { onClick() }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(text = "$points", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
            Text(text = "de $goal puntos", style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ===================== HISTORIAL =====================
@Composable
private fun HistoryScreen(
    history: List<MatchRecord>,
    onDeleteMatch: (Long) -> Unit,
    onClearHistory: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    Scaffold(
        bottomBar = {
            Surface(shadowElevation = 2.dp) {
                AdmobFooterBanner()
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("← Inicio") }
                Text(text = "Historial", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = onClearHistory, enabled = history.isNotEmpty()) { Text("Borrar todo") }
            }

            if (history.isEmpty()) {
                Spacer(modifier = Modifier.height(24.dp))
                Text(text = "No hay partidas guardadas todavía.", style = MaterialTheme.typography.bodyLarge)
            } else {
                Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    history.forEach { m ->
                        Card(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(text = m.names.joinToString(" vs "), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(text = "Meta ${m.goal} • ${m.mode}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(text = "Puntos: " + m.totals.joinToString(" - "))
                                Text(text = "Ganador: ${m.winner}", fontWeight = FontWeight.Medium)
                                Text(text = "Rondas: ${m.rounds.size}", style = MaterialTheme.typography.bodySmall)

                                m.rounds.forEachIndexed { idx, r ->
                                    Text(text = "  R${idx + 1}: ${r.joinToString("-")}", style = MaterialTheme.typography.bodySmall)
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = {
                                        val sb = StringBuilder()
                                        sb.appendLine("Resultado ApuntaTu (Meta ${m.goal} - ${m.mode}):")
                                        m.names.forEachIndexed { i, n ->
                                            sb.appendLine("$n: ${m.totals.getOrElse(i) { 0 }} pts")
                                        }
                                        sb.appendLine("Ganador: ${m.winner} (${m.rounds.size} rondas)")
                                        shareText(context, sb.toString().trim())
                                    }) { Text("Compartir") }
                                    TextButton(onClick = { onDeleteMatch(m.id) }) { Text("Borrar") }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

// ===================== TABLA DE POSICIONES Y ESTADÍSTICAS =====================
@Composable
private fun LeaderboardScreen(history: List<MatchRecord>, onBack: () -> Unit) {
    val stats = remember(history.toList()) { computePlayerStats(history) }
    val h2h = remember(history.toList()) { computeHeadToHead(history) }

    Scaffold(
        bottomBar = {
            Surface(shadowElevation = 2.dp) {
                AdmobFooterBanner()
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("← Inicio") }
                Text(text = "Posiciones", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(48.dp))
            }

            Text(
                text = "Calculado con las partidas guardadas en el historial.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (stats.isEmpty()) {
                Text(text = "Guarda al menos una partida para ver estadísticas.")
            } else {
                stats.forEach { s ->
                    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(text = s.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(text = "Jugados: ${s.played} • Ganados: ${s.wins} • Perdidos: ${s.losses}")
                            Text(text = "% Victorias: ${s.winPct}%", fontWeight = FontWeight.Medium)
                            Text(text = "Racha actual: ${s.streak} • Mejor racha: ${s.bestStreak}", style = MaterialTheme.typography.bodySmall)
                            Text(text = "Promedio por partida: ${s.avgPoints} pts", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(text = "Cara a cara (rivalidades)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(6.dp))
                if (h2h.isEmpty()) {
                    Text(text = "Aún no hay enfrentamientos repetidos.")
                } else {
                    h2h.forEach { line ->
                        Text(text = line, modifier = Modifier.padding(vertical = 3.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

// ===================== TORNEOS =====================
@Composable
private fun TournamentsScreen(
    tournaments: List<Tournament>,
    name: String, onNameChange: (String) -> Unit,
    teamsText: String, onTeamsChange: (String) -> Unit,
    goalText: String, onGoalChange: (String) -> Unit,
    message: String,
    onCreate: () -> Unit,
    onOpenTournament: (Long) -> Unit,
    onDeleteTournament: (Long) -> Unit,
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
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("← Inicio") }
                Text(text = "Torneos 2v2", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(48.dp))
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "Crear nuevo torneo (de 2 a 16 equipos)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(value = name, onValueChange = onNameChange, label = { Text("Nombre del torneo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(value = goalText, onValueChange = { onGoalChange(it.filter { c -> c.isDigit() }) }, label = { Text("Meta de puntos por partida (ej. 200)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = teamsText,
                onValueChange = onTeamsChange,
                label = { Text("Equipos (uno por línea, ej. Juan-Pedro)") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            Text(text = "Escribe un equipo por línea. Si son impares, uno pasa directo (bye). Máximo 16.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)

            if (message.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = message, style = MaterialTheme.typography.bodySmall)
            }

            Spacer(modifier = Modifier.height(10.dp))
            Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) {
                Text("Crear llave")
            }

            Spacer(modifier = Modifier.height(20.dp))
            Text(text = "Tus torneos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))

            if (tournaments.isEmpty()) {
                Text(text = "No hay torneos creados todavía.", color = MaterialTheme.colorScheme.secondary)
            } else {
                tournaments.forEach { t ->
                    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = t.name, fontWeight = FontWeight.Bold)
                                Text(text = "${t.teams.size} equipos • Meta ${t.goal}", style = MaterialTheme.typography.bodySmall)
                                if (t.champion.isNotEmpty()) {
                                    Text(text = "Campeón: ${t.champion}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            TextButton(onClick = { onOpenTournament(t.id) }) { Text("Ver") }
                            TextButton(onClick = { onDeleteTournament(t.id) }) { Text("Borrar") }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun TournamentDetailScreen(
    tournament: Tournament?,
    onPlayMatch: (TMatch) -> Unit,
    onShareChampion: () -> Unit,
    onShareTournament: () -> Unit,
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
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("← Torneos") }
                Text(text = "Llave", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = onShareTournament) { Text("Compartir") }
            }

            if (tournament == null) {
                Spacer(modifier = Modifier.height(24.dp))
                Text(text = "No se encontró el torneo.")
            } else {
                Text(text = tournament.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(text = "Meta de puntos: ${tournament.goal} • ${tournament.teams.size} equipos", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)

                if (tournament.champion.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(text = "🏆 CAMPEÓN 🏆", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = tournament.champion, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                            Text(text = tournament.name, style = MaterialTheme.typography.bodyMedium)
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(onClick = onShareChampion, modifier = Modifier.fillMaxWidth()) {
                                Text("Compartir tarjeta de campeón")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                val roundNumbers = tournament.matches.map { it.round }.distinct().sorted()
                roundNumbers.forEach { r ->
                    val roundName = when {
                        r == roundNumbers.size && tournament.champion.isEmpty() -> "Ronda $r"
                        tournament.matches.count { it.round == r } == 1 -> "Final"
                        tournament.matches.count { it.round == r } == 2 -> "Semifinal"
                        else -> "Ronda $r"
                    }
                    Text(text = roundName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    tournament.matches.filter { it.round == r }.forEach { m ->
                        Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                if (m.b.isEmpty()) {
                                    Text(text = "${m.a} pasa directo (sin rival)")
                                } else {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(text = m.a, fontWeight = if (m.winner == m.a && m.winner.isNotEmpty()) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                                        Text(text = "${m.sa}")
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(text = m.b, fontWeight = if (m.winner == m.b && m.winner.isNotEmpty()) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                                        Text(text = "${m.sb}")
                                    }
                                    if (m.winner.isNotEmpty()) {
                                        Text(text = "Ganador: ${m.winner}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    } else {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Button(onClick = { onPlayMatch(m) }, modifier = Modifier.fillMaxWidth()) {
                                            Text("Jugar partida en la app")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

// ===================== COPIA DE SEGURIDAD =====================
@Composable
private fun BackupScreen(
    text: String,
    onTextChange: (String) -> Unit,
    message: String,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onShare: () -> Unit,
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
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("← Inicio") }
                Text(text = "Copia de seguridad", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(48.dp))
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(text = "Exporta tus partidas y torneos como texto para guardarlos (WhatsApp, correo, notas) y recuperarlos en otro teléfono.", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(12.dp))

            Button(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Generar respaldo") }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onShare, modifier = Modifier.fillMaxWidth()) { Text("Compartir respaldo") }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Importar desde el texto de abajo") }

            if (message.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(text = message, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            }

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                label = { Text("Texto del respaldo (generado o pegado)") },
                minLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
