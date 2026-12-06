# PocketMiner

Native Android Monero (XMR) miner. Paste your payout address, pick a pool, press **Start**.

- Kotlin app, no third-party UI libraries
- [XMRig](https://github.com/xmrig/xmrig) 6.26.0 built for `arm64-v8a` with the Android NDK
- Foreground service with wake/Wi-Fi locks, thermal and low-battery safety stops
- APK built by GitHub Actions (`.github/workflows/build-apk.yml`)

## Build

The CI workflow builds everything. To build locally you need JDK 17, Android SDK 35,
NDK 27.2.12479018, CMake 3.22.1 and Gradle 8.9:

```bash
export ANDROID_NDK_ROOT=$ANDROID_HOME/ndk/27.2.12479018
export ANDROID_CMAKE=$ANDROID_HOME/cmake/3.22.1/bin/cmake
./scripts/build-xmrig.sh
gradle :app:assembleRelease
```

The APK is at `app/build/outputs/apk/release/app-release.apk`. It is signed with the
debug key so it installs directly; use your own keystore before publishing.

## Usage

1. Install the APK (`arm64-v8a` devices, Android 9.0+).
2. Paste your Monero address and choose a pool (default `pool.supportxmr.com:3333`).
3. Pick the number of threads and press **Start mining**.
4. Keep the phone charging and cool. Mining stops automatically on low battery or severe overheating.

Every device mines to the same wallet address, so the pool combines their hashrate.

## Limits

- Phone CPUs are slow compared with desktops; earnings are tiny.
- Pool must speak plain stratum (TLS is currently disabled in the XMRig build).
- Multi-device pairing is the next milestone.

## License

GPL-3.0. XMRig is GPL-3.0; see https://github.com/xmrig/xmrig.
