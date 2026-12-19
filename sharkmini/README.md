# Shark Mini

Minimal two-button Shizuku wrapper around the Shark-Neo `6.6.127` plant
(`lib/arm64-v8a/libk66127.so`), focused on and verified on the **iQOO Neo 10
(Indian version, model I2405)** running **Android 17 (SDK 37)** with kernel
`6.6.127-android15-8-g9219fdbf541a-ab16467006-4k`. Kept as an independent app
(`com.shark.mini`) inside a fork of
[CYB3R0ID694/Shark-Moto](https://github.com/CYB3R0ID694/Shark-Moto).

## Tested device

| Field | Value |
| --- | --- |
| Device | iQOO Neo 10 (Indian version) — model `I2405` (vivo) |
| Android | 17 / SDK 37 |
| Build | `PD2453DF_EX_A_17.2.11.5.W30` |
| Kernel (`uname -r`) | `6.6.127-android15-8-g9219fdbf541a-ab16467006-4k` |
| Root manager | FinaSU (`me.yuki.fina`) |
| Plant | `libk66127.so` (`6.6.127`) via Shizuku |

## Download

**The APK is in GitHub Releases:** [Shark Mini v1.1 — iQOO Neo 10 (Indian version, I2405)](https://github.com/windowsclean/Shark-Moto/releases/tag/v1.1)
(`SharkMini-v1.1.apk`, sha256 `d88230904c2fd04232e67f4c9b2e5e2515cabd1cfa9c188e82187930a1be34ef`).
A copy is also kept at `releases/SharkMini-v1.1.apk` in this directory.

> **Personal device research only.** CVE-2026-98260 is a race-condition UAF.
> A failed run can panic or reboot the kernel. Use only on your own hardware,
> and reboot before retrying a failed attempt.

## Usage (own device, clean boot)

1. After a fresh reboot, wait ~5 minutes for the system to settle.
2. Start Shizuku (Wireless ADB) and authorize Shark Mini.
3. Open Shark Mini and tap **1. Request Shizuku access** (once).
4. Tap **2. Root phone (clean boot only)**.
5. Watch the log; success ends with `DONE`, `SU_ID_RC=0`, `POST_ROOT=OK selinux=Enforcing`.
6. FinaSU (`me.yuki.fina`) opens automatically.

If the device is already rooted, the button detects the live `kernelsu` module
and skips the plant/exploit, restoring SELinux to Enforcing and opening FinaSU.
If a plant run fails, reboot before trying again.

## Crash safety & diagnostics (v1.1)

- `PYB110_PLANT_ATTEMPTS=1`: stop after one failed plant attempt instead of
  auto-retrying in the same boot. A failed attempt has already zeroed
  SELinux/kptr/hook state; a same-boot retry was observed panicking the kernel
  during `stage fake_uid`.
- Shark Mini's own log (including plant stdout/wrapper lines) is persisted to
  `Android/data/com.shark.mini/files/shark-mini.log` (fallback: app files dir).
- `postRoot()` only runs when the plant exits `0`.

## Launch compatibility

The plant is launched exactly as the official Shark-Neo app does:

- argv: `<nativeLibraryDir>/libk66127.so run`
- cwd and `PYB110_DIR`: `nativeLibraryDir`
- full `PYB110_*` environment from `JailbreakCore.buildEnv()`:
  `PYB110_MANAGER=finasu`, `PYB110_MANAGER_PKG=me.yuki.fina`,
  `PYB110_LATE_LOAD=1`, `PYB110_GATE=1`, `PYB110_UNLOAD_GUARD=1`,
  `PYB110_DISABLE_ANTIROOT=1`, `PYB110_CHASE=1`,
  `PYB110_FILES_DIR=<app filesDir>`, `PYB110_LOGFILE=/data/local/tmp/shark-run.log`
- post-root step waits for `su`, restores SELinux Enforcing, and opens FinaSU

The wrapper never re-implements the exploit; it only `execve()`s the bundled
ELF from `nativeLibraryDir`, matching the full Shark-Neo app.

## Build

Requires JDK (`javac`, `jar`, `keytool`), Android SDK build-tools (`aapt2`,
`d8`, `apksigner`), `zip`, and a platform `android.jar` (API 33 recommended).
The script finds `android.jar` from `$ANDROID_JAR`, `./android.jar`, or
`$ANDROID_HOME` / `$ANDROID_SDK_ROOT`, and adds the latest SDK build-tools to
`PATH` when needed.

```sh
sh build.sh
# -> build/SharkMini.apk
```

A prebuilt, signed debug APK is published in GitHub Releases:
[Shark Mini v1.1 — iQOO Neo 10 (Indian version, I2405)](https://github.com/windowsclean/Shark-Moto/releases/tag/v1.1).
A mirror copy is kept at `releases/SharkMini-v1.1.apk` (sha256
`d88230904c2fd04232e67f4c9b2e5e2515cabd1cfa9c188e82187930a1be34ef`).

## Credits & license

- Shark Mini wrapper source: GPL-3.0 (see `LICENSE`).
- Bundled `lib/arm64-v8a/libk66127.so` is the unmodified prebuilt plant from
  the official Shark-Neo app, GPL-3.0; corresponding source is the upstream
  Shark-Moto/Shark-Neo `exploit/` tree in this fork.
- See `NOTICE` for third-party components and attribution.
- Third-party Shizuku SDK jars in `libs/` are included for convenience; see
  their upstream licenses/notices.
