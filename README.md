# Anode

Universal, clean-room Android Battery Manager built with **Material You + Material 3 Expressive**, engineered for accurate telemetry across every Android device and ROM.

## Features
- **Material You + Material 3 Expressive**: Dynamic wallpaper theming, floating dock-style bottom navigation bar, tabular numerals (`tnum`), and zero visual clutter.
- **Full Battery & Doze Stats**: Screen On/Off duration & drain (`%/hr`, `mA`, `mW`), Deep Sleep vs. Awake %, Light & Deep Doze discharge, Components Estimated Power Use, and full Raw Stats Since Last Charge.
- **In-App Battery Health & Capacity**: Design capacity (`PowerProfile` / sysfs), Learned Actual Capacity (coulomb-counter integration + rolling median), Battery Health %, and Charging Cycles (hardware + Equivalent Full Cycles).
- **Inbuilt App Statistics**: Rootless `UsageStatsManager` power attribution, plus full `dumpsys batterystats` per-app CPU/wakelock breakdown via optional Shizuku, ADB `DUMP`, or Root.
- **Auto-Reset at 100%**: Archives the completed cycle as **Last Run** and resets counters when charged to 100% (on unplug or immediately), tracking reliably until battery death (`0%`) across reboots.
- **Deeply Customizable**: Tweakable polling intervals, manual design capacity & 2S1P multiplier overrides, polarity/unit calibration, dock style toggle, visible sections, alerts, and CSV/JSON export.

## Building with GitHub Actions
- Push to `main` or open a PR to run `.github/workflows/ci.yml` (unit tests, lint, and Debug APK artifact).
- Push a `v*` tag to run `.github/workflows/release.yml` (R8-minified signed Release APK + SHA-256).
