# Taghaven · Android NFC protection

A native Android 8.0+ APK for a phone you control. Use an NFC-capable phone and one tag. Writable NTAG213, NTAG215 and NTAG216 support encrypted pairing; other NFC-A stickers may support read-only tag ID pairing. Taghaven is independent of FoQos; the dashboard and settings take visual inspiration from the supplied FoQos reference images.

## First use

1. Install the signed APK on Android. If asked, allow APK installs for the app that opened the file. iPhone cannot install Android APKs.
2. Open Taghaven and tap **Protection tag**. Choose **Write app code** to enroll a blank writable tag, or **Use tag ID** if Android sees your NFC-A sticker but cannot write to it. For tag ID pairing, confirm the warning, then scan the same sticker twice, lifting it between scans. Keep other tags and metal away. This mode writes nothing to the sticker and requires an Android screen lock. For encrypted pairing, keep the tag steady until the write has been verified. If prompted to verify after formatting, lift and scan the same tag again.
3. With the phone awake and unlocked, hold the registered tag against it. A tag with a readable Taghaven code should open the app directly if Android has no competing handler. For tag ID pairing, choose **Taghaven** if Android shows a list. If it does not appear, or the tag is no longer in range after choosing it, open Taghaven, choose **Scan NFC tag**, and lift and tap again. Accept Android’s VPN prompt the first time. **ACTIVE** appears only after Android reports the VPN DNS route and a blocked lookup and a normal lookup both pass through it.
4. To stop, open the same scanner and tap the same tag. With tag ID pairing, Android then asks you to confirm your screen lock. The app waits for Android to remove the route and for the packet reader to exit before reporting **INACTIVE**. Strict Mode blocks stopping until the commitment ends. A tag already against the phone must be removed before a new scan.

Upgrading from 0.1.0: your original registered **ON** tag can now start and stop protection; the separate **OFF** tag is no longer accepted. If you'd rather use a new tag, re-pair it from Settings after the VPN stops and any commitment ends. Existing encrypted tags still work with no re-pairing. Open Taghaven once after installing or upgrading. Android can route existing encrypted tags without re-pairing if it recognizes their NDEF record.

## What it filters

Taghaven uses Android’s built-in local VPN API for DNS filtering, not OpenVPN or a remote VPN tunnel. The Android VPN prompt and status icon are expected. It is **DNS-only**: it routes ordinary IPv4 UDP system DNS to a local TUN packet handler; other network traffic is not tunneled. Hostnames on the local adult-domain list and their subdomains return NXDOMAIN. Other requests go over HTTPS to Cloudflare Families (Standard) or AdGuard Family Protection (Enhanced). Enhanced adds the provider’s ad and tracker filtering and may enforce supported SafeSearch results, depending on that resolver. The DNS provider sees allowed DNS queries. There is no account, analytics, content inspection or app-usage logging.

The app cannot see specific pages or in-app content on an allowed hostname, block direct-IP access, or reliably cover apps that use their own DNS, Android strict Private DNS, cached answers, or another VPN. DNS responses requiring TCP fallback are not supported in this build. For typical coverage, use apps that rely on Android system DNS without custom encrypted DNS. Android lets only one VPN run in a profile at a time. Taghaven does not offer Android Always-on VPN; reopen and scan your tag after a reboot. Screens are not an assurance of coverage beyond the listed DNS checks.

The calendar shows the last 28 days of **verified protection time**, not all device activity. A day counts toward the streak after at least one minute of recorded verified protection. The current day starts empty and shows no invented history. Filter database updates are explicit in Settings; a downloaded update is used the next time filtering starts.

## Strict Mode and emergency recovery

In Settings choose a commitment of 1, 4, 12, 24 or 72 hours, then start protection with your tag. Once DNS verification succeeds, the timer starts. While it runs, a scan can restore an interrupted VPN but cannot stop an active one. Tag and protection-level edits are also blocked. The timer uses elapsed time rather than the Android wall clock. If you reboot during an unfinished commitment, the full duration restarts when you restore protection. Once the timer hits zero, filtering stays on until the next deliberate scan.

If the tag is lost or you urgently need unfiltered network access: open **Android Settings → Network & internet → VPN → Taghaven → Disconnect** (labels vary). The app includes an Emergency recovery shortcut. The operating system can disconnect the VPN without clearing an in-app commitment. Once the commitment has expired and the VPN is stopped, you can register a replacement. The device owner can also force-stop or uninstall the app through Android: Taghaven does not restrict these critical OS controls.

## Tag security

Registration requires explicit confirmation. The phone generates a random 128-bit token and writes an app-specific MIME-type NFC record holding only AES-256-GCM ciphertext and a nonce. The AES key remains in the Android Keystore. The envelope is bound to the physical tag UID, and the phone retains only a hash of the registered token. Re-pairing invalidates the previous credential. Taghaven uses Android’s NDEF read/write interface first. When Android only exposes NFC-A, it can recognize NTAG213/215/216 directly and write the same NDEF record to an empty sticker with a standard writable capability container. This fallback refuses unknown chips, locked tags, nonstandard layouts, and existing data; it never rewrites the capability container or lock/config pages. A sticker without standard formatting may need NDEF formatting for encrypted pairing; do not format a tag if it contains data you want to keep. Android routes readable Taghaven NFC records by their MIME type. The app checks the live registered tag before acting; just launching the activity or sending a URI won’t change protection. Scans are ignored while the device is locked or a protection change is already being processed. NTAG21x tags are not hardware security keys: a device emulating both the UID and the stored NFC record can impersonate a paired tag. Do not share tags used as control keys.


Compatibility pairing is a separate, explicitly selected, read-only mode, based on Android’s reported NFC-A identifier. It requires two matching scans and rejects missing identifiers and the standard NFC-A random-ID marker. A match on two scans does not guarantee the identifier will stay stable. The phone stores a local fingerprint, but the identifier is public and can be copied, and a copy may start protection. Stopping in this mode requires confirmation of the Android screen lock in addition to the scan, and Strict Mode still blocks in-app stopping before the commitment expires. Android matches this mode by NFC-A technology, not by enrolled tag ID, so the app may appear for other NFC-A tags even though they can’t change protection. Other apps or Android settings can affect which handler opens. On Android 16 and later, check **Settings → Apps → Special app access → Launch via NFC** if you previously disabled dispatch for Taghaven. Switching pairing modes replaces the phone’s previous registration; it does not erase the previous tag.

The fallback design was informed by [Switchly’s UID-pairing release notes](https://release.saltyy.at/), [TapBlok’s NDEF writer](https://github.com/cajdata/TapBlok/blob/HEAD/app/src/main/java/com/cj/tapblok/NfcWriteActivity.kt) and the [Android Tag API](https://developer.android.com/reference/android/nfc/Tag#getId()).
## Build and verify

Dependencies: JDK 17, Google Android SDK platform 35 and build-tools 35.0.0. No Gradle or third-party app libraries required.

```sh
export ANDROID_SDK_ROOT=/path/to/sdk
./build.sh
```

Use `TAGHAVEN_KEYSTORE`, `TAGHAVEN_STOREPASS` (environment variable), and alias `taghaven` to sign with your own retained key for updates. The default script creates and retains a local sideload key under `build/`; signed builds distributed from different keys cannot upgrade one another in place. The source archive excludes private signing material. Re-run the host unit checks using `./test.sh`.

The bundled adult-domain list is the [StevenBlack/hosts porn-only extension](https://github.com/StevenBlack/hosts/tree/master/alternates/porn-only), dated 30 November 2026. Its upstream copyright and source notes are in `assets/adult.hosts` and `assets/hosts-license.txt`.

## Release status

[Download Taghaven 0.2.2 for Android](https://github.com/vatistasdimitris01/taghaven/releases/download/v0.2.2/Taghaven-0.2.2.apk).

This is a test build. The APK signature and host-side DNS, NFC-code and commitment checks passed. Physical NFC enrollment and filtering through an Android VPN must still be tested on your phone before relying on this app.
