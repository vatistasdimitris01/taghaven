# Taghaven · Android NFC protection

A native Android 8.0+ APK for a phone you control. Use an NFC-capable phone and two writable NTAG213, NTAG215 or NTAG216 tags. Taghaven is independent of FoQos; the dashboard and settings take visual inspiration from the supplied FoQos reference images.

## First use

1. Install the signed APK on Android. If asked, allow APK installs for the app that opened the file. iPhone cannot install Android APKs.
2. Open Taghaven. Tap **Activation tag → Continue** and hold the ON tag to the back of the unlocked phone until registration completes. Register a separate OFF tag the same way. Label the tags physically. Use blank tags to avoid overwriting unrelated NFC data.
3. Keep Taghaven open and tap your ON tag to start (or open the shared scanner at the bottom). Accept Android’s VPN prompt the first time. The blue launcher and status show **ACTIVE** only after Android reports the VPN DNS route and a blocked lookup and a normal lookup both pass through it.
4. Tap the OFF tag to stop. The app waits for Android to remove the route and for the packet reader to exit before reporting **INACTIVE**. If Strict Mode is locked, OFF is rejected and nothing stops.

## What it filters

Taghaven's Android VPN is **DNS-only**: it routes ordinary IPv4 UDP system DNS to a local TUN packet handler; other network traffic is not tunneled. Hostnames on the local adult-domain list and their subdomains return NXDOMAIN. Other requests go over HTTPS to Cloudflare Families (Standard) or AdGuard Family Protection (Enhanced). Enhanced adds the provider’s ad and tracker filtering and may enforce supported SafeSearch results, depending on that resolver. The DNS provider sees allowed DNS queries. There is no account, analytics, content inspection or app-usage logging.

The app cannot see specific pages or in-app content on an allowed hostname, block direct-IP access, or reliably cover apps that use their own DNS, Android strict Private DNS, cached answers, or another VPN. DNS responses requiring TCP fallback are not supported in this build. For typical coverage, use apps that rely on Android system DNS without custom encrypted DNS. Android lets only one VPN run in a profile at a time. Taghaven does not offer Android Always-on VPN; reopen and scan ON after a reboot. Screens are not an assurance of coverage beyond the listed DNS checks.

The calendar shows the last 28 days of **verified protection time**, not all device activity. A day counts toward the streak after at least one minute of recorded verified protection. The current day starts empty and shows no invented history. Filter database updates are explicit in Settings; a downloaded update is used the next time filtering starts.

## Strict Mode and emergency recovery

In Settings choose a commitment of 1, 4, 12, 24 or 72 hours, then scan ON. Once DNS verification succeeds, the timer starts. The OFF tag and settings edits for tags or protection level cannot disable or weaken the app's protection before the timer expires. Scanning a second ON tag while an existing session is running doesn't reset the timer. The timer uses elapsed time rather than the Android wall clock. If you reboot during an unfinished commitment, the full duration restarts when you restore protection. After the timer hits zero, filtering stays on until you scan the OFF tag.

If you lose the OFF tag or urgently need unfiltered network access: open **Android Settings → Network & internet → VPN → Taghaven → Disconnect** (labels vary). The app includes an Emergency recovery shortcut to Android’s VPN settings. This stops the VPN at the operating-system level; it does not clear a running in-app commitment. Once the original commitment expires, reopen Taghaven, register a replacement OFF tag in Settings, and scan ON to restore filtering. If you want to keep filtering before replacing the lost tag, scan your ON tag again. The device owner can disconnect the VPN, force-stop or uninstall the app through Android: Taghaven does not attempt to restrict those critical OS controls.

## Tag security

Registration requires explicit confirmation. The phone generates a random 128-bit token per registration. The tag contains only an AES-256-GCM authenticated ciphertext and nonce. The AES key stays in the Android Keystore; the phone also binds the envelope to the physical tag UID as authenticated data, and keeps a hash of the registered token. Re-pairing invalidates the prior credential. A single scan is idempotent (separate ON and OFF). Tags can be read only while Taghaven is in the foreground; brief repeat scans are ignored, and no public NFC deep-link invokes a protection command. NTAG21x tags are not hardware security keys: a sophisticated emulator that reproduces both the UID and recorded NFC data can impersonate one. Do not share tags used as control keys.

## Build and verify

Dependencies: JDK 17, Google Android SDK platform 35 and build-tools 35.0.0. No Gradle or third-party app libraries required.

```sh
export ANDROID_SDK_ROOT=/path/to/sdk
./build.sh
```

Use `TAGHAVEN_KEYSTORE`, `TAGHAVEN_STOREPASS` (environment variable), and alias `taghaven` to sign with your own retained key for updates. The default script creates and retains a local sideload key under `build/`; signed builds distributed from different keys cannot upgrade one another in place. The source archive excludes private signing material. Re-run the host unit checks using `./test.sh`.

The bundled adult-domain list is the [StevenBlack/hosts porn-only extension](https://github.com/StevenBlack/hosts/tree/master/alternates/porn-only), dated 30 November 2026. Its upstream copyright and source notes are in `assets/adult.hosts` and `assets/hosts-license.txt`.

## Release status

[Download Taghaven 0.1.0 for Android](https://github.com/vatistasdimitris01/taghaven/releases/download/v0.1.0/Taghaven-0.1.0.apk) (requires GitHub access to this private repository).

This is a test build. Its APK signature and host-side DNS and commitment tests passed. The Android emulator did not finish booting, so installation, Android VPN behavior, the rendered interface and physical NFC scans have not been verified on Android. Do not rely on the filter for protection until you have tested it on your phone.
