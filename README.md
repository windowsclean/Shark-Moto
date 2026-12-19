# Shark Mini — iQOO Neo 10 (Indian version, model I2405)

Minimal two-button Shizuku wrapper around the Shark-Neo `6.6.127` plant (`libk66127.so`), focused on and verified on the **iQOO Neo 10 (Indian version, model I2405)** running **Android 17 (SDK 37)**.

This is a fork of [CYB3R0ID694/Shark-Moto](https://github.com/CYB3R0ID694/Shark-Moto). The fork's app lives in [`sharkmini/`](sharkmini/); the rest of the tree is the unmodified upstream Shark-Moto source.

## 📥 Download APK

**The APK is published in [GitHub Releases](https://github.com/windowsclean/Shark-Moto/releases/latest).**

- File: `SharkMini-v1.1.apk`
- Direct download: [SharkMini-v1.1.apk](https://github.com/windowsclean/Shark-Moto/releases/download/v1.1/SharkMini-v1.1.apk)
- SHA-256: `d88230904c2fd04232e67f4c9b2e5e2515cabd1cfa9c188e82187930a1be34ef`
- Mirror in repo: [`sharkmini/releases/SharkMini-v1.1.apk`](sharkmini/releases/SharkMini-v1.1.apk)

## Tested device

| Field | Value |
| --- | --- |
| **Device** | iQOO Neo 10 (Indian version) — model `I2405` (vivo) |
| **Android** | Android 17 (SDK 37), build `PD2453DF_EX_A_17.2.11.5.W30` |
| **Kernel** (`uname -r`) | `6.6.127-android15-8-g9219fdbf541a-ab16467006-4k` |
| **Root manager** | FinaSU (`me.yuki.fina`) |
| **Plant** | `libk66127.so` (`6.6.127`) via Shizuku |

## What it does

- **Two-button flow:** request Shizuku access, then root on a clean boot.
- **Crash safety (v1.1):** single plant attempt per boot (`PYB110_PLANT_ATTEMPTS=1`), persistent log at `Android/data/com.shark.mini/files/shark-mini.log`, and `postRoot()` only runs when the plant exits `0`.
- **Auto-open manager:** restores SELinux to Enforcing and opens FinaSU after success.
- **Already-rooted detection:** skips the plant if the live `kernelsu` module is present.

## Usage (own device, clean boot)

1. After a fresh reboot, wait ~5 minutes for the system to settle.
2. Start Shizuku (Wireless ADB) and authorize Shark Mini.
3. Open Shark Mini and tap **1. Request Shizuku access** (once).
4. Tap **2. Root phone (clean boot only)**.
5. Watch the log; success ends with `DONE`, `SU_ID_RC=0`, `POST_ROOT=OK selinux=Enforcing`.
6. FinaSU (`me.yuki.fina`) opens automatically.

If a plant run fails, **reboot before trying again**.

> **Personal device research only.** CVE-2026-98260 is a race-condition UAF. A failed run can panic or reboot the kernel. Use only on your own hardware.

## Build from source

```sh
cd sharkmini
sh build.sh
# -> build/SharkMini.apk
```

See [`sharkmini/README.md`](sharkmini/README.md) for requirements, launch compatibility, and verification details.

## Credits & license

- Shark Mini wrapper and fork changes: GPL-3.0 (see [`LICENSE`](LICENSE)).
- Upstream project: [CYB3R0ID694/Shark-Moto](https://github.com/CYB3R0ID694/Shark-Moto).
- Bundled `sharkmini/lib/arm64-v8a/libk66127.so` is the unmodified prebuilt plant from the official Shark-Neo app, GPL-3.0.
- Third-party components and attribution: see [`NOTICE`](NOTICE).
