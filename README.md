# Stock Signals 2.0 (native Android, Kotlin + Jetpack Compose)

Tabs: Analyze, Watchlist, Portfolio, Backtest.

## What it does
- BUY / HOLD / SELL on ~1 week, ~1 month or ~3 month timelines.
- Technical score: trend, MACD, RSI, Bollinger bands, recent return, volume.
- Safety filters: ADX (ignore choppy markets), weekly-trend filter (no buys against a falling weekly trend),
  2-day confirmation, minimum reward-to-risk for buys.
- Context score: market index trend, fundamentals (earnings growth, debt, P/E), news headline sentiment,
  your own view slider, earnings-date warning.
- Risk plan: ATR stop-loss, trailing stop, target, reward-to-risk, position-size calculator.
- Watchlist ranked by score; Portfolio with P/L, stops, targets and exit status.
- Alerts (notifications) for BUY/SELL flips, stop hit and target reached (checked about every 15 minutes).
- Backtest with trades, win rate, average win/loss, drawdown vs buy-and-hold, costs included, and a
  "tune for this stock" option that checks the chosen settings on unseen data.

## Build and install
1. Install Android Studio (developer.android.com/studio).
2. File > Open > this StockSignals folder. Accept prompts to download Gradle and Android SDK 34.
   Wait for the Gradle sync to finish.
3. Run on a phone with USB debugging, or Build > Build APK(s) and install the APK.

## Honest limits
- Prices come from Yahoo's unofficial public endpoints: usually delayed, can change or rate-limit.
  Fundamentals need a Yahoo "crumb" request and may be unavailable; the app then skips that factor.
- Sector trend is not included (market index only). News sentiment is a rough keyword count.
- Background alerts and the watchlist use price signals only; the Analyze tab adds the full context.
- For true real-time prices replace Api.chart() in Data.kt with a broker API (Zerodha Kite Connect,
  Upstox, Angel One SmartAPI, Dhan, Alpaca, Polygon). Keep returning List<Candle>.

Educational tool, not financial advice.

## Get an APK without installing Android Studio (GitHub Actions)
1. Create a free GitHub account and a new repository.
2. Upload the contents of this folder (app, gradle, build.gradle.kts, settings.gradle.kts, gradle.properties).
3. In the repository choose Add file > Create new file, name it `.github/workflows/build.yml`, paste in build.yml, commit.
4. Open the Actions tab, wait for "Build APK" to finish (about 5 minutes), open the run, download `StockSignals-debug-apk`.
5. Unzip it, copy app-debug.apk to your phone, open it, and allow "Install unknown apps" when asked.
