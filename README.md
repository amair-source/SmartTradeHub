# SmartTrade Hub

> ## ⚠️ RISK WARNING — NOT FINANCIAL ADVICE
> **SmartTrade Hub is for educational and informational purposes only. Nothing in this app — scanner signals, indicators, saved setups, notifications, or AI chat responses — is financial, investment, trading, tax, or legal advice, or a recommendation to buy or sell any asset.**
>
> Trading and investing in crypto, forex, metals, and other markets involve **substantial risk, including the loss of all your capital**. Algorithmic signals, AI-generated content, and third-party market data can be wrong, delayed, incomplete, or unavailable. Past performance does not guarantee future results. You are solely responsible for your own research, risk management, and decisions. Always do your own research and consult a licensed professional where appropriate.
>
> **By using this app or any APK from this repository, you acknowledge and accept the full [DISCLAIMER](DISCLAIMER.md).** The software is provided **“AS IS”**, without warranties of any kind, and the developers accept no liability for any loss or damage.

---

SmartTrade Hub is an offline-first Android signal monitor built with Kotlin and Jetpack Compose. It scans BTC/USDT, gold (`XAU/USD (PAXG)` — Binance PAXG/USDT gold proxy), and EUR/USD on 1-minute candles, runs configurable technical strategies, saves detected setups locally, sends local notifications, and includes an AI chat analyst.

## Features

- **Parallel market scanner** — 3 assets scanned together on 1-minute candles (Binance public data for BTC/USDT and gold via PAXG/USDT, TwelveData for EUR/USD). Gold uses the PAXG/USDT tokenized-gold market as a 24/7 proxy for XAU/USD so it works without a paid TwelveData commodities plan.
- **Strategies** — Fib/VWAP/EMA Confluence, Bollinger Mean Reversion, Breakout Momentum, RSI Extreme Reversal. Each signal includes fixed ATR-based stop loss and take profit (no trailing, no auto-trading).
- **Background scanning** — foreground service with AlarmManager + WorkManager fallbacks, configurable 5/15/30/60 minute interval.
- **Trade history** — local SQLite history of app signals and AI-suggested setups with asset/source/direction filters.
- **AI Market Analyst** — bring your own key for Gemini, OpenRouter, Groq, or NVIDIA NIM; supports comma-separated key rotation and optional model overrides. Replies containing a `[SETUP: ...]` line can be saved to history.
- **Local notifications** — per-asset BUY/SELL alerts, deduplicated per 1-minute candle.
- **Privacy-friendly** — no backend server, no accounts, no analytics. API keys and data stay on the device. Keys are stored in plain SharedPreferences on-device — use device lock and do not share your device.

## Install

Download the latest APK from the **Releases** page and install it on Android 8.0+ (API 26+). You may need to allow “Install unknown apps” for your browser/file manager. Debug/release APKs built without a signing keystore are signed with the debug key; only install builds you trust.

On first launch the app shows a mandatory disclaimer that must be accepted before use.

## Configuration

Open **Settings** in the app to enter:

- **TwelveData API key(s)** — required for EUR/USD market data (comma-separated keys rotate automatically, with failover and rate-limit handling). BTC/USDT and gold (`XAU/USD (PAXG)`) use Binance public data and need no key.
- **AI provider key(s)** — optional; required only for the AI Chat tab. One or more comma-separated keys per provider, plus optional model overrides.
- **Scanner settings** — strategies, scan interval, SL/TP ATR multipliers, local notification toggle.

No API keys or signing secrets are included in this repository.

## Build from source

Requirements: JDK 17+ and Android SDK with platform 37. The Gradle wrapper uses Gradle 9.9.0 and AGP 9.5.1.

```bash
./gradlew testDebugUnitTest assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

The GitHub Actions workflow (`.github/workflows/android.yml`) runs the unit tests and builds the debug APK on every push to `main`. Optional repository secrets for stable release signing: `ANDROID_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

## Disclaimer

Read the complete [DISCLAIMER.md](DISCLAIMER.md) before using SmartTrade Hub. Key points:

- Not financial, investment, trading, tax, or legal advice.
- High risk; you can lose all of your capital.
- Algorithmic signals, AI responses, market data, and notifications can be wrong, delayed, or missed.
- No guarantees, no fiduciary relationship, no liability.
- You are solely responsible for your trades, decisions, and compliance with applicable laws.

## Project documentation

See [`instructionsforai.txt`](instructionsforai.txt) for a complete technical map of the app (architecture, scanner, keys, storage, signing, edit guide, invariants) maintained for AI agents and developers.
