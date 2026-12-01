# Taghaven · Android NFC protection

A native Android 8.0+ APK for a phone you control. Use an NFC-capable phone and one writable NTAG213, NTAG215 or NTAG216 tag. Taghaven is independent of FoQos; the dashboard and settings take visual inspiration from the supplied FoQos reference images.

## First use

1. Install the signed APK on Android. If asked, allow APK installs for the app that opened the file. iPhone cannot install Android APKs.
2. Open Taghaven and tap **Protection tag → Continue**. Hold one blank, writable tag against the back of the unlocked phone. Leave it in place until Taghaven reads the encrypted code back. If prompted to verify after formatting, lift and tap the same tag again. If Android reports the tag cannot be written, try an NDEF-formatted tag. Scan only one sticker at a time, away from the other stickers and metal surfaces. Remove a thick or metal case if tags are not detected. An unformatted tag, a read-only tag, a tag with unrelated NFC data, and a tag that moves away mid-read can require different next steps; the scanner reports what Android was able to detect.
3. Tap **Scan NFC tag**, then hold the registered tag against the phone to start protection. Accept Android’s VPN prompt the first time. **ACTIVE** appears only after Android reports the VPN DNS route and a blocked lookup and a normal lookup both pass through it.
4. To stop, open the same scanner and tap the same tag. The app waits for Android to remove the route and for the packet reader to exit before reporting **INACTIVE**. Strict Mode blocks stopping until the commitment ends. A tag already against the phone must be removed before a new scan.

Upgrading from 0.1.0: your original registered **ON** tag can now start and stop protection; the separate **OFF** tag is no longer accepted. If you'd rather use a new tag, re-pair it from Settings after the VPN stops and any commitment ends. The app stays foreground-only for NFC control.

## What it filters

Taghaven's Android VPN is **DNS-only**: it routes ordinary IPv4 UDP system DNS to a local TUN packet handler; other network traffic is not tunneled. Hostnames on the local adult-domain list and their subdomains return NXDOMAIN. Other requests go over HTTPS to Cloudflare Families (Standard) or AdGuard Family Protection (Enhanced). Enhanced adds the provider’s ad and tracker filtering and may enforce supported SafeSearch results, depending on that resolver. The DNS provider sees allowed DNS queries. There is no account, analytics, content inspection or app-usage logging.

The app cannot see specific pages or in-app content on an allowed hostname, block direct-IP access, or reliably cover apps that use their own DNS, Android strict Private DNS, cached answers, or another VPN. DNS responses requiring TCP fallback are not supported in this build. For typical coverage, use apps that rely on Android system DNS without custom encrypted DNS. Android lets only one VPN run in a profile at a time. Taghaven does not offer Android Always-on VPN; reopen and scan your tag after a reboot. Screens are not an assurance of coverage beyond the listed DNS checks.

The calendar shows the last 28 days of **verified protection time**, not all device activity. A day counts toward the streak after at least one minute of recorded verified protection. The current day starts empty and shows no invented history. Filter database updates are explicit in Settings; a downloaded update is used the next time filtering starts.

## Strict Mode and emergency recovery

In Settings choose a commitment of 1, 4, 12, 24 or 72 hours, then start protection with your tag. Once DNS verification succeeds, the timer starts. While it runs, a scan can restore an interrupted VPN but cannot stop an active one. Tag and protection-level edits are also blocked. The timer uses elapsed time rather than the Android wall clock. If you reboot during an unfinished commitment, the full duration restarts when you restore protection. Once the timer hits zero, filtering stays on until the next deliberate scan.

If the tag is lost or you urgently need unfiltered network access: open **Android Settings → Network & internet → VPN → Taghaven → Disconnect** (labels vary). The app includes an Emergency recovery shortcut. The operating system can disconnect the VPN without clearing an in-app commitment. Once the commitment has expired and the VPN is stopped, you can register a replacement. The device owner can also force-stop or uninstall the app through Android: Taghaven does not restrict these critical OS controls.

## Tag security

Registration requires explicit confirmation. The phone generates a random 128-bit token and writes an app-specific MIME-type NFC record holding only AES-256-GCM ciphertext and a nonce. The AES key remains in the Android Keystore. The envelope is bound to the physical tag UID, and the phone retains only a hash of the registered token. Re-pairing invalidates the previous credential. Taghaven uses Android’s NDEF read/write interface first. When Android only exposes NFC-A, it can recognize NTAG213/215/216 directly and write the same NDEF record to an empty sticker with a standard writable capability container. This fallback refuses unknown chips, locked tags, nonstandard layouts, and existing data; it never rewrites the capability container or lock/config pages. A sticker without the standard formatting still needs an NDEF-capable formatter or a replacement. Each foreground scanner session accepts one verified tap. There is no public NFC deep-link that can toggle protection. NTAG21x tags are not hardware security keys: a device emulating both the UID and the stored NFC record can impersonate a paired tag. Do not share tags used as control keys.

## Build and verify

Dependencies: JDK 17, Google Android SDK platform 35 and build-tools 35.0.0. No Gradle or third-party app libraries required.

```sh
export ANDROID_SDK_ROOT=/path/to/sdk
./build.sh
```

Use `TAGHAVEN_KEYSTORE`, `TAGHAVEN_STOREPASS` (environment variable), and alias `taghaven` to sign with your own retained key for updates. The default script creates and retains a local sideload key under `build/`; signed builds distributed from different keys cannot upgrade one another in place. The source archive excludes private signing material. Re-run the host unit checks using `./test.sh`.

The bundled adult-domain list is the [StevenBlack/hosts porn-only extension](https://github.com/StevenBlack/hosts/tree/master/alternates/porn-only), dated 30 November 2026. Its upstream copyright and source notes are in `assets/adult.hosts` and `assets/hosts-license.txt`.

## Release status

[Download Taghaven 0.2.1 for Android](https://github.com/vatistasdimitris01/taghaven/releases/download/v0.2.1/Taghaven-0.2.1.apk).

This is a test build. The APK signature and host-side DNS, NFC-code and commitment checks passed. Physical NFC enrollment and filtering through an Android VPN must still be tested on your phone before relying on this app.
