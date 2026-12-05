@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.stocksignals

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val Green = Color(0xFF16A34A)
private val Red = Color(0xFFDC2626)
private val Amber = Color(0xFFD97706)
private val Blue = Color(0xFF2563EB)

private fun f2(d: Double) = "%,.2f".format(d)
private fun pc(d: Double) = "%.1f%%".format(d * 100)
private fun actColor(a: String) = when (a) { "BUY" -> Green; "SELL" -> Red; else -> Amber }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { App() }
            }
        }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var ticker by rememberSaveable { mutableStateOf("RELIANCE.NS") }
    var params by remember { mutableStateOf(store.params()) }
    val setParams = { p: Params -> params = p; store.saveParams(p) }
    val tabs = listOf("📈" to "Analyze", "⭐" to "Watchlist", "💼" to "Portfolio", "🧪" to "Backtest")

    Scaffold(bottomBar = {
        NavigationBar {
            tabs.forEachIndexed { i, t ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i },
                    icon = { Text(t.first) }, label = { Text(t.second, fontSize = 11.sp) })
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                0 -> AnalyzeTab(ticker, { ticker = it }, params, setParams, store)
                1 -> WatchlistTab(params, store) { ticker = it; tab = 0 }
                2 -> PortfolioTab(params, store)
                else -> BacktestTab(ticker, params, setParams, store)
            }
        }
    }
}

// ---------------- small helpers ----------------

@Composable
fun <T> Chips(items: List<T>, sel: T, label: (T) -> String, onSel: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { FilterChip(selected = it == sel, onClick = { onSel(it) }, label = { Text(label(it)) }) }
    }
}

@Composable
fun NumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = modifier
    )
}

@Composable
fun Badge(action: String, size: Int = 30) {
    Box(Modifier.clip(RoundedCornerShape(12.dp)).background(actColor(action)).padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(action, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun Muted(text: String, size: Int = 12) =
    Text(text, fontSize = size.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content
    )
}

// ---------------- Analyze ----------------

@Composable
fun AnalyzeTab(ticker: String, onTicker: (String) -> Unit, params: Params, onParams: (Params) -> Unit, store: Store) {
    var input by remember(ticker) { mutableStateOf(ticker) }
    var adj by rememberSaveable { mutableStateOf(0) }
    var refresh by rememberSaveable { mutableStateOf(60) }
    var cs by remember { mutableStateOf<List<Candle>>(emptyList()) }
    var status by remember { mutableStateOf("Loading…") }
    var ctx by remember { mutableStateOf<List<Reason>>(emptyList()) }
    var warns by remember { mutableStateOf<List<String>>(emptyList()) }
    var ctxStatus by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var watched by remember(ticker) { mutableStateOf(ticker in store.watchlist) }

    LaunchedEffect(ticker) {
        ctx = emptyList(); warns = emptyList(); ctxStatus = "Loading market, fundamentals and news…"
        val idx = try { Repo.candles(Api.marketSymbol(ticker), 600_000) } catch (e: Exception) { null }
        val fu = Api.fundamentals(ticker)
        val nw = Api.news(ticker)
        val m = marketReason(idx); val fr = fundReason(fu); val nr = newsReason(nw)
        ctx = listOfNotNull(m, fr, nr)
        warns = earningsWarnings(fu)
        fun tick(b: Boolean) = if (b) "✓" else "✗"
        ctxStatus = "Context: market ${tick(m != null)} · fundamentals ${tick(fr != null)} · news ${tick(nr != null)} " +
            "(✗ means unavailable, so it is left out of the score)"
    }
    LaunchedEffect(ticker, refresh) {
        while (true) {
            try {
                cs = Repo.candles(ticker, 5_000)
                status = "Updated " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()) + " · data is usually delayed"
            } catch (e: Exception) { status = "Couldn’t load: " + (e.message ?: "network error") }
            delay(refresh * 1000L)
        }
    }
    val a = remember(cs, params, adj, ctx, warns) {
        if (cs.size >= 130) analyze(cs, params, ctx, warns, adj, store.cost) else null
    }

    Page {
        Text("📈 Stock Signals", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input, onValueChange = { input = it.uppercase() }, singleLine = true,
                label = { Text("Ticker (India: .NS or .BO)") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onTicker(input.trim()) }),
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { onTicker(input.trim()) }) { Text("Go") }
        }
        Chips(Horizon.values().toList(), params.hz, { it.label }) { onParams(params.copy(hz = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Refresh", fontSize = 13.sp)
            Chips(listOf(15, 60, 300), refresh, { if (it < 60) "${it}s" else "${it / 60}m" }) { refresh = it }
        }
        Text("Your own view (news you know, sector): ${listOf("very negative", "negative", "neutral", "positive", "very positive")[adj + 2]}", fontSize = 13.sp)
        Slider(value = adj.toFloat(), onValueChange = { adj = it.roundToInt() }, valueRange = -2f..2f, steps = 3)
        Muted(status); Muted(ctxStatus, 11)

        if (a == null) {
            Text("Waiting for enough price history (about 130 trading days)…")
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Badge(a.action)
                Column {
                    Text("$ticker  ${f2(a.last)}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("${"%+.2f".format(a.chg)}% today · score ${if (a.total > 0) "+" else ""}${a.total}",
                        fontSize = 13.sp, color = if (a.chg >= 0) Green else Red)
                }
            }
            Muted("Buy at +${params.threshold} or more, sell at −${params.threshold} or less · horizon ${params.hz.label}")
            a.note?.let { Text("ℹ️ $it", fontSize = 13.sp, color = Amber) }
            a.warnings.forEach { Text(it, fontSize = 13.sp, color = Amber) }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Safety filters", fontWeight = FontWeight.Bold)
                    a.filters.forEach { Text("• $it", fontSize = 13.sp) }
                }
            }
            a.reasons.forEach {
                val dot = if (it.value > 0) "🟢" else if (it.value < 0) "🔴" else "⚪"
                Text("$dot ${it.name} (${if (it.value > 0) "+" else ""}${it.value}): ${it.note}", fontSize = 14.sp)
            }

            PriceChart(a)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("— price", fontSize = 11.sp); Text("— fast", fontSize = 11.sp, color = Blue)
                Text("— slow", fontSize = 11.sp, color = Amber); Text("▲ buy", fontSize = 11.sp, color = Green)
                Text("▼ exit", fontSize = 11.sp, color = Red)
            }
            RsiChart(a)

            val riskPerShare = a.last - a.stopNew
            val shares = if (riskPerShare > 0)
                min(floor(store.capital * store.riskPct / 100 / riskPerShare), floor(store.capital / a.last)) else 0.0
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Risk plan", fontWeight = FontWeight.Bold)
                    Text("Stop-loss for a new buy: ${f2(a.stopNew)} (${"%.1f".format(a.atr / a.last * 100 * 1.0)}% daily range, stop ${pc((a.last - a.stopNew) / a.last)} below)")
                    Text("Trailing stop if you already hold: ${f2(a.trail)}")
                    Text("Target: ${f2(a.target)} · reward-to-risk ${"%.1f".format(a.rr)}")
                    Text("Position size: ${shares.toLong()} shares (≈ ${f2(shares * a.last)}), risking ${store.riskPct}% of ${f2(store.capital)}")
                    Muted("Change capital and risk % in the Portfolio tab.")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    store.watchlist = if (watched) store.watchlist - ticker else store.watchlist + ticker
                    watched = !watched; msg = if (watched) "Added to watchlist" else "Removed from watchlist"
                }) { Text(if (watched) "★ In watchlist" else "☆ Watchlist") }
                OutlinedButton(onClick = {
                    if (shares > 0) { store.positions = store.positions + Position(ticker, a.last, shares); msg = "Added to Portfolio" }
                }) { Text("I bought this") }
            }
            if (msg.isNotEmpty()) Muted(msg, 13)
        }
        Muted("Educational tool, not financial advice. Indicators describe past prices and often give false signals. Free Yahoo data is usually delayed.", 11)
    }
}

private fun DrawScope.series(d: List<Double>, x: (Int) -> Float, y: (Double) -> Float, c: Color, w: Float, dashed: Boolean = false) {
    val p = Path(); var started = false
    d.forEachIndexed { i, v ->
        if (v.isNaN()) started = false
        else if (!started) { p.moveTo(x(i), y(v)); started = true } else p.lineTo(x(i), y(v))
    }
    drawPath(p, c, style = Stroke(w, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 8f)) else null))
}

@Composable
fun PriceChart(a: Analysis) {
    val line = MaterialTheme.colorScheme.onSurface
    val grey = MaterialTheme.colorScheme.outline
    Canvas(Modifier.fillMaxWidth().height(260.dp)) {
        val vals = (a.close + a.fast + a.slow + a.up + a.lw).filter { !it.isNaN() }
        val mn = vals.min(); val mx = vals.max(); val pad = (mx - mn) * 0.06
        val n = a.close.size
        val x = { i: Int -> i * size.width / (n - 1).coerceAtLeast(1) }
        val y = { v: Double -> (size.height * (1 - (v - (mn - pad)) / ((mx + pad) - (mn - pad)))).toFloat() }
        series(a.up, x, y, grey, 2f, true); series(a.lw, x, y, grey, 2f, true)
        series(a.slow, x, y, Amber, 3f); series(a.fast, x, y, Blue, 3f); series(a.close, x, y, line, 4.5f)
        a.buys.forEach { i ->
            val px = x(i); val py = y(a.close[i]) + 10f
            drawPath(Path().apply { moveTo(px, py); lineTo(px - 16f, py + 28f); lineTo(px + 16f, py + 28f); close() }, Green)
        }
        a.sells.forEach { i ->
            val px = x(i); val py = y(a.close[i]) - 10f
            drawPath(Path().apply { moveTo(px, py); lineTo(px - 16f, py - 28f); lineTo(px + 16f, py - 28f); close() }, Red)
        }
    }
}

@Composable
fun RsiChart(a: Analysis) {
    val grey = MaterialTheme.colorScheme.outline
    Canvas(Modifier.fillMaxWidth().height(80.dp)) {
        val n = a.rsi.size
        val x = { i: Int -> i * size.width / (n - 1).coerceAtLeast(1) }
        val y = { v: Double -> (size.height * (1 - v / 100.0)).toFloat() }
        drawLine(Red, Offset(0f, y(70.0)), Offset(size.width, y(70.0)), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        drawLine(Green, Offset(0f, y(30.0)), Offset(size.width, y(30.0)), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        series(a.rsi, x, y, Blue, 3.5f)
        drawRect(grey, style = Stroke(1.5f))
    }
}

// ---------------- Watchlist ----------------

@Composable
fun WatchlistTab(params: Params, store: Store, onOpen: (String) -> Unit) {
    var list by remember { mutableStateOf(store.watchlist) }
    var input by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<Map<String, Quick?>>(emptyMap()) }
    var status by remember { mutableStateOf("") }

    LaunchedEffect(list, params) {
        while (true) {
            status = "Refreshing…"
            for (t in list) {
                val q = try { quick(Repo.candles(t, 20_000), params) } catch (e: Exception) { null }
                rows = rows + (t to q)
            }
            status = "Updated " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()) + " · ${params.hz.label} view"
            delay(60_000L)
        }
    }
    Page {
        Text("⭐ Watchlist", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input, onValueChange = { input = it.uppercase() }, singleLine = true,
                label = { Text("Add ticker (e.g. HDFCBANK.NS)") }, modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                val t = input.trim()
                if (t.isNotEmpty() && t !in list) { store.watchlist = list + t; list = store.watchlist }
                input = ""
            }) { Text("Add") }
        }
        Muted(status)
        Muted("Ranked by technical score, best first. Tap a stock to open it.")
        list.sortedByDescending { rows[it]?.score ?: -99 }.forEach { t ->
            val q = rows[t]
            Card(Modifier.fillMaxWidth().clickable { onOpen(t) }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(t, fontWeight = FontWeight.Bold)
                        if (q != null) Text("${f2(q.last)}  ${"%+.2f".format(q.chg)}%  · score ${q.score}", fontSize = 13.sp,
                            color = if (q.chg >= 0) Green else Red) else Muted("loading or unavailable")
                    }
                    if (q != null) Badge(q.action, 16)
                    TextButton(onClick = { store.watchlist = list - t; list = store.watchlist }) { Text("✕") }
                }
            }
        }
        Muted("The watchlist score uses price factors only (no news or fundamentals), so open a stock for the full reading.", 11)
    }
}

// ---------------- Portfolio ----------------

data class PosLive(val last: Double, val stop: Double, val target: Double, val status: String)

@Composable
fun PortfolioTab(params: Params, store: Store) {
    val ctx = LocalContext.current
    var pos by remember { mutableStateOf(store.positions) }
    var live by remember { mutableStateOf<Map<String, PosLive>>(emptyMap()) }
    var capital by remember { mutableStateOf(store.capital.toString()) }
    var risk by remember { mutableStateOf(store.riskPct.toString()) }
    var cost by remember { mutableStateOf((store.cost * 100).toString()) }
    var alerts by remember { mutableStateOf(store.alerts) }
    var nt by remember { mutableStateOf("") }; var ne by remember { mutableStateOf("") }; var nq by remember { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(pos, params) {
        while (true) {
            for (p in pos) {
                try {
                    val cs = Repo.candles(p.t, 20_000)
                    if (cs.size < 130) continue
                    val x = Ind(cs, params.hz); val i = x.n - 1; val last = x.c[i]
                    val stop = max(p.entry - params.stopMult * x.atr[i], x.chand(i, params))
                    val tgt = x.target(i, params).first
                    val st = if (last <= stop) "EXIT: stop hit" else if (x.signal(i, 0, params).dir == -1) "EXIT: SELL signal"
                    else if (last >= tgt) "TARGET reached: consider booking profit" else "HOLD"
                    live = live + (p.t to PosLive(last, stop, tgt, st))
                } catch (e: Exception) { }
            }
            delay(60_000L)
        }
    }
    Page {
        Text("💼 Portfolio", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        var total = 0.0
        pos.forEach { p ->
            val l = live[p.t]
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${p.t} · ${p.shares.toLong()} shares @ ${f2(p.entry)}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { store.positions = pos - p; pos = store.positions }) { Text("Remove") }
                    }
                    if (l == null) Muted("loading…") else {
                        val pl = (l.last - p.entry) * p.shares; total += pl
                        Text("Now ${f2(l.last)} · P/L ${f2(pl)} (${pc(l.last / p.entry - 1)})", color = if (pl >= 0) Green else Red)
                        Text("Stop ${f2(l.stop)} · Target ${f2(l.target)}", fontSize = 13.sp)
                        Text(l.status, fontWeight = FontWeight.Bold,
                            color = if (l.status.startsWith("EXIT")) Red else if (l.status.startsWith("TARGET")) Green else Amber)
                    }
                }
            }
        }
        if (pos.isEmpty()) Muted("No positions yet. Add one below, or tap “I bought this” on the Analyze tab.")
        else Text("Total P/L (open positions): ${f2(total)}", fontWeight = FontWeight.Bold)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Add a position you already hold", fontWeight = FontWeight.Bold)
                OutlinedTextField(value = nt, onValueChange = { nt = it.uppercase() }, singleLine = true, label = { Text("Ticker") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Buy price", ne, { ne = it }, Modifier.weight(1f)); NumField("Shares", nq, { nq = it }, Modifier.weight(1f))
                }
                Button(onClick = {
                    val e = ne.toDoubleOrNull(); val q = nq.toDoubleOrNull()
                    if (nt.isNotBlank() && e != null && q != null && e > 0 && q > 0) {
                        store.positions = store.positions + Position(nt.trim(), e, q); pos = store.positions; nt = ""; ne = ""; nq = ""
                    }
                }) { Text("Add position") }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Risk settings", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Capital", capital, { capital = it; it.toDoubleOrNull()?.let { v -> if (v > 0) store.capital = v } }, Modifier.weight(1f))
                    NumField("Risk per trade %", risk, { risk = it; it.toDoubleOrNull()?.let { v -> if (v > 0) store.riskPct = v } }, Modifier.weight(1f))
                }
                NumField("Cost per side % (brokerage + taxes)", cost, { cost = it; it.toDoubleOrNull()?.let { v -> if (v >= 0) store.cost = v / 100 } }, Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Alerts (BUY/SELL flips, stop hit, target reached)")
                        Muted("Checks watchlist and portfolio every 15 minutes using price signals.", 11)
                    }
                    Switch(checked = alerts, onCheckedChange = {
                        alerts = it; store.alerts = it; Alerts.schedule(ctx, it)
                        if (it && Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    })
                }
            }
        }
        Muted("Educational tool, not financial advice.", 11)
    }
}

// ---------------- Backtest ----------------

@Composable
fun BacktestTab(ticker: String, params: Params, onParams: (Params) -> Unit, store: Store) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf("") }
    var bt by remember { mutableStateOf<Bt?>(null) }
    var tn by remember { mutableStateOf<Tune?>(null) }

    Page {
        Text("🧪 Backtest · $ticker", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Muted("Replays the signals over the last two years: buy at the next open after a confirmed BUY, exit on a confirmed SELL or the trailing ATR stop, minus costs. Change the stock on the Analyze tab.")
        Text("Timeline", fontSize = 13.sp)
        Chips(Horizon.values().toList(), params.hz, { it.label }) { onParams(params.copy(hz = it)); bt = null }
        Text("Strictness (score needed)", fontSize = 13.sp)
        Chips(listOf(2, 3), params.threshold, { "±$it" }) { onParams(params.copy(threshold = it)); bt = null }
        Text("Stop width (× daily range)", fontSize = 13.sp)
        Chips(listOf(1.5, 2.0, 3.0), params.stopMult, { "$it×" }) { onParams(params.copy(stopMult = it)); bt = null }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = busy.isEmpty(), onClick = {
                scope.launch {
                    busy = "Running…"
                    try {
                        bt = withContext(Dispatchers.Default) {
                            val x = Ind(Repo.candles(ticker, 60_000), params.hz); backtest(x, params, 0, x.n, store.cost)
                        }
                    } catch (e: Exception) { busy = "Failed: " + (e.message ?: "error"); return@launch }
                    busy = ""
                }
            }) { Text("Run backtest") }
            OutlinedButton(enabled = busy.isEmpty(), onClick = {
                scope.launch {
                    busy = "Tuning…"
                    try {
                        tn = withContext(Dispatchers.Default) { tune(Repo.candles(ticker, 60_000), store.cost) }
                        if (tn == null) { busy = "Not enough history or trades to tune"; return@launch }
                    } catch (e: Exception) { busy = "Failed: " + (e.message ?: "error"); return@launch }
                    busy = ""
                }
            }) { Text("Tune for this stock") }
        }
        if (busy.isNotEmpty()) Muted(busy, 13)

        bt?.let { r ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Result", fontWeight = FontWeight.Bold)
                    Text("Trades: ${r.trades.size} · Win rate ${pc(r.winRate)}")
                    Text("Average win ${pc(r.avgWin)} · Average loss ${pc(r.avgLoss)}")
                    Text("Strategy return ${pc(r.strat)} vs buy & hold ${pc(r.hold)}")
                    Text("Worst drop from a peak: ${pc(r.maxDd)}")
                    Text("Stopped out: ${r.trades.count { it.stopped }} of ${r.trades.size} trades")
                    Text(if (r.strat > r.hold) "Beat simply holding on this stock." else "Did not beat simply holding on this stock.",
                        color = if (r.strat > r.hold) Green else Amber)
                    Muted("Uses price factors only (news and fundamentals are not available historically). Costs of ${"%.2f".format(store.cost * 100)}% per side are included.", 11)
                }
            }
        }
        tn?.let { t ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Best settings found", fontWeight = FontWeight.Bold)
                    Text("${t.p.hz.label} timeline · strictness ±${t.p.threshold} · stop ${t.p.stopMult}×")
                    Text("First 70% of history (used to choose): ${pc(t.train)}")
                    Text("Last 30% (never used to choose): ${pc(t.test)} vs buy & hold ${pc(t.hold)}, ${t.trades} trades, worst drop ${pc(t.dd)}")
                    Muted("If the last 30% is much worse than the first 70%, the settings were fitted to the past and may not hold up.", 11)
                    Button(onClick = { onParams(t.p); bt = null }) { Text("Use these settings") }
                }
            }
        }
        Muted("Past results do not guarantee future returns. Educational tool, not financial advice.", 11)
    }
}
