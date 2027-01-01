# ![Rahelkadon](mastodon/src/main/res/mipmap-xhdpi/ic_launcher_round.png) Rahelkadon

An independent, privacy-focused Android fork for Mastodon and the Fediverse, developed and maintained by **Rachel Levieva**.

Repository: [https://github.com/shockwave-supernova/rahelkadon](https://github.com/shockwave-supernova/rahelkadon)

## Key Features

- **Modern Mastodon 4.3 / 5.0+ & Glitch-soc Support**: Native Quote Posts, v2 server-side filters (including `blur`), updated notifications (`quote`, `quoted_update`, moderation alerts), resilient API deserialization, and safe parsing of non-standard version strings (e.g., `5.0.4+glitch`).
- **UnifiedPush Ready**: Full UnifiedPush support with automatic VAPID key resolution (`/api/v2/instance` and legacy fallback), padding normalization, distributor/subscription status view, and one-tap push re-registration.
- **Privacy First**:
  - Automatic URL tracking parameter stripping (`utm_*`, `fbclid`, `gclid`, `si`, `igsh`, `ref`, X/Twitter `s`/`t`, and more) when opening, copying, or sharing links.
  - Automatic EXIF metadata stripping on image upload while preserving proper photo orientation.
- **Reading & Writing Tools**:
  - Dedicated **Boosts** tab on user profiles.
  - Copy clean post text (preserving line breaks) directly from the post menu.
  - Built-in post translation via instance API or a custom **LibreTranslate** server.
  - Optional toggles to hide link preview cards in timelines and hide trends in the search tab.
- **Modern Material You UI & Navigation**: Light/dark/true-black themes, color palettes, multi-account support, drafts, scheduled posts, flexible timelines, updated AppKit 1.5.3 foundation, and native Predictive Back gesture support.

## Installation

Download the latest signed APK from [GitHub Releases](https://github.com/shockwave-supernova/rahelkadon/releases) (also compatible with Obtainium).

## Building

Requires JDK 21+ and Android SDK:

```bash
./gradlew assembleDebug
```

The debug APK is generated at `mastodon/build/outputs/apk/debug/rahelkadon-debug.apk`.

## Support

Bitcoin (BTC): `bc1qvmm7xnx6usk6p8fscp056d2lm4rdyklrfz8mm0`

## Author & License

- **Author / Maintainer**: Rachel Levieva
- **Based on**: [Moshidon](https://github.com/LucasGGamerM/moshidon) and [Mastodon for Android](https://github.com/mastodon/mastodon-android)
- **License**: [GPL-3.0](./LICENSE)
