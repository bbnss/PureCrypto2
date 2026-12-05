# Specula

**Crypto prices that keep working when a data source doesn't.**

Specula is a free, open source crypto tracker for Android. It takes prices from several free sources and checks them against each other. If one source fails, freezes or disagrees with an independent exchange, Specula switches to the next and tells you where the price comes from and how old it is.

No account, no ads, no tracking. Your favourites, portfolio and alerts stay on your phone.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" alt="Market" width="200">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" alt="Coin page" width="200">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" alt="Portfolio" width="200">
</p>

## Features

- **Reliable prices**: CoinGecko, CoinPaprika, CoinMarketCap and Kraken, with automatic failover, a freshness check and cross-checks between sources.
- **Market**: up to 1,000 coins with 1h, 24h and 7d change, sparklines, search, favourites and sorting.
- **Market mood**: Fear & Greed index, total market cap, BTC dominance and Bitcoin network fees.
- **Coin pages**: interactive chart (24h, 7d, 30d, 1y), market cap, volume, supply and all-time high.
- **Portfolio**: record buys and sells, see value, gains and allocation. A past date is pre-filled with that day's price. Amounts can be hidden.
- **Price alerts**: above or below a price, or a sharp move in 1 or 24 hours.
- **Morning briefing**: one notification a day with your coins, portfolio and market mood.
- **Widgets**: single coin, favourites list and portfolio total.
- **Currencies**: USD, EUR, GBP, CHF, JPY, BTC and sats.
- **Backup**: favourites, portfolio and alerts in a JSON file you keep.
- Material You, light and dark theme. English, Italian, Spanish, French, Russian and Chinese.

## Download

Get it on Google Play, or download the APK from [Releases](https://github.com/bbnss/PureCrypto2/releases). Both are signed with the same key, so you can update one with the other.

<a href="https://play.google.com/store/apps/details?id=com.bbnss.purecrypto2">
  <img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" width="180"/>
</a>

Requires Android 7.0 or later.

## Privacy

The app has no analytics or crash reporting and sends nothing to the developer. It connects only to the public data services listed in the [privacy policy](PRIVACY.md).

## Build

You need JDK 17 or later and the Android SDK.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The debug APK is in `app/build/outputs/apk/debug/`. Release builds are minified with R8 and are not signed by the build.

## Data

Prices and market data by [CoinGecko](https://www.coingecko.com), [CoinPaprika](https://coinpaprika.com), [CoinMarketCap](https://coinmarketcap.com) and [Kraken](https://www.kraken.com). Fear & Greed index by [alternative.me](https://alternative.me/crypto/fear-and-greed-index/). Bitcoin fees by [mempool.space](https://mempool.space).

Information only, not financial advice. Prices may be delayed or inaccurate.

## License

[GNU General Public License v3.0](LICENSE).
