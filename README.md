# CuberChat: secure 1:1 messenger for Android

End-to-end encrypted chat with an encrypted local vault, PIN and biometric app
lock, a duress PIN that opens a decoy space, disappearing messages and masked
notifications. See [SECURITY.md](SECURITY.md) for the security design and its limits.

| | |
|---|---|
| Platform | Android 8.0+ (minSdk 26), compiled against Android 37.2 |
| UI | Kotlin, Jetpack Compose, Material 3 ("Obsidian Cipher" dark theme) |
| Architecture | Single activity, MVVM, ui / domain / data layers, Hilt, Coroutines + Flow |
| Local storage | Room + SQLCipher, two vault databases |
| Crypto | Google Tink: HPKE X25519 / HKDF-SHA256 / AES-256-GCM |
| Backend | Firebase Auth (email), Firestore (transport only), FCM, one Cloud Function |

## 1. Setup

### Prerequisites
- Android Studio (current stable) with Android SDK Platform **37.2**
- JDK 17+ (Android Studio's bundled JBR works)
- Node.js 22 and the Firebase CLI: `npm install -g firebase-tools`
- A Firebase project on the **Blaze** plan (Cloud Functions and TTL policies require it)

### Firebase project
1. In the [Firebase console](https://console.firebase.google.com) create a project.
2. **Authentication → Sign-in method:** enable **Email/Password**.
3. **Firestore Database:** create it in production mode.
4. **Project settings → Your apps → Add app → Android**, package name
   `com.cuberchat.messenger`. Download **`google-services.json`** and put it at:
   ```
   app/google-services.json
   ```
   (The file is git-ignored. The project builds without it, but the app cannot
   start without it.)
5. **Cloud Messaging:** nothing to configure; FCM is enabled by default.

### Deploy rules, indexes, TTL policy and the function
From the repository root:
```bash
firebase login
firebase use --add                # select your project
npm --prefix functions install
firebase deploy --only firestore:rules,firestore:indexes,functions
```
- `firestore.rules`: access control (see section 4).
- `firestore.indexes.json`: the collection-group indexes used for incoming
  messages and receipts, **and the TTL policy on `messages.expireAt`**.
- `functions/`: `notifyRecipient`, which sends the data-only push.

**Check the TTL policy:** in the console under *Firestore → Time-to-live* you
should see `messages` / `expireAt` as *Serving*. If it is missing, add it there
by hand (collection group `messages`, field `expireAt`). It can take a few
minutes to become active.

### Build and run
```bash
./gradlew assembleDebug           # debug APK: app/build/outputs/apk/debug/
./gradlew testDebugUnitTest       # 48 JVM tests (crypto, vault, backoff, expiry)
./gradlew connectedDebugAndroidTest   # on a device: proves vault files are unreadable without the key
./gradlew assembleRelease         # R8-minified release build (configure signing first)
```
Release signing is not configured in the repository: add a `signingConfig`
with your keystore, and keep that keystore out of version control.

## 2. Architecture

```mermaid
flowchart TB
    subgraph Phone["Android app"]
        UI["Compose UI<br/>(Lock, Chats, Chat, Safety number, Privacy)"]
        VM["ViewModels"]
        Repo["Repositories<br/>Chat · Contacts · Settings"]
        Vault["VaultManager<br/>2 PIN slots · backoff · biometric"]
        DB[("SQLCipher vaults<br/>vault_a.db / vault_b.db")]
        Sync["SyncEngine<br/>(real vault only)"]
        Transport["MessageTransport<br/>+ HPKE PayloadCodec"]
        Crypto["CryptoService<br/>Tink HPKE"]
        KS["Android Keystore<br/>identity key · metadata key · biometric key"]
        FCMsvc["MessagingService<br/>masked notification + delivered receipt"]
    end

    subgraph Firebase
        Auth["Auth (email)"]
        FS[("Firestore<br/>ciphertext + routing only")]
        Fn["Cloud Function<br/>notifyRecipient"]
        FCM["FCM"]
    end

    UI --> VM --> Repo
    Repo -->|reads/writes| DB
    Vault -->|opens with key| DB
    Vault --- KS
    Crypto --- KS
    Repo --> Transport
    Sync --> Transport
    Sync -->|stores decrypted| DB
    Transport --> Crypto
    Transport <-->|ciphertext| FS
    FS -->|onCreate message| Fn --> FCM -->|data-only ping| FCMsvc
    FCMsvc -->|delivered receipt| FS
    Repo --> Auth
```

**Message flow:**
1. *Send:* the message is saved in the local vault (status *pending*),
   HPKE-encrypted to the recipient's public key, written to
   `conversations/{id}/messages/{msgId}`, then marked *sent* when Firestore acknowledges the write.
2. The Cloud Function sends the recipient a content-free push. The recipient's
   phone shows "New message" and writes a *delivered* receipt, without decrypting anything.
3. When the recipient unlocks the real vault, the sync engine downloads,
   decrypts and stores the message, then **deletes the server copy**.
4. Opening the chat writes a *read* receipt. The sender's ticks update from
   the receipts.

**Code layout** (`app/src/main/java/com/cuberchat/messenger/`):

| Package | Contents |
|---|---|
| `crypto/` | `CryptoService` (HPKE), identity key storage, AAD encoding, safety numbers |
| `vault/` | `VaultManager`, PIN slots, Keystore-encrypted files, backoff, biometric key, decoy seeding, auto-lock |
| `data/local/` | Room entities and DAOs; SQLCipher database factory |
| `data/transport/` | Firestore transport and HPKE payload codec |
| `data/sync/` | Firestore → Room sync for the real vault |
| `data/push/` | FCM service, masked notifications, token registration |
| `data/expiry/` | Purge of expired messages (in-app loop + WorkManager) |
| `domain/` | Models, repository interfaces, validation |
| `ui/` | Compose screens and ViewModels |

## 3. Feature checklist

| # | Feature | Status |
|---|---|---|
| 1 | App lock: 6-digit PIN, BiometricPrompt with Keystore `CryptoObject`, lock on cold start and after a configurable background time | ✅ |
| 2 | E2EE chat: Tink HPKE, per-user identity key published to `users/{uid}`, AAD = conversationId + messageId + senderId, ciphertext-only Firestore | ✅ |
| 2b | Safety-number screen per contact (60 digits + QR), verified badge, key-change warning | ✅ |
| 3 | Encrypted local DB: Room + SQLCipher as the single source of truth, random 32-byte key never stored in plaintext | ✅ |
| 4 | Disappearing messages: per-chat timer synced as an encrypted control message, always-filtered queries, WorkManager purge, Firestore TTL, server delete after delivery | ✅ |
| 5 | Anti-snooping: FLAG_SECURE (also blocks the recents thumbnail), private notifications with a generic public version | ✅ |
| 6 | Data-only FCM ping, sent / delivered / read ticks | ✅ |
| 7 | Duress PIN opens a decoy vault with plausible chats; two indistinguishable slots | ✅ |
| – | No backups, R8 in release, no logs in release | ✅ |

## 4. Firestore access rules (summary)

- Profiles are readable by signed-in users by UID only; the directory can't be
  listed. People are found by **exact email** through `emailIndex/{sha256(email)}`.
- A conversation and its messages are readable only by its two participants
  (derived from the ID `lowUid_highUid`). Messages are immutable; only the
  recipient may delete one.
- Receipts are writable **only by the recipient** and only move forward
  (delivered → read). The original sender may delete them.
- FCM tokens (`users/{uid}/private/device`) are readable only by their owner
  and the Cloud Function.

## 5. How to test each feature on a device

Use two phones (or a phone and an emulator with Google Play), accounts **A** and **B**.

**First run and app lock**
1. Install, create account A. Set a PIN, confirm it, set a duress PIN, keep
   biometrics on, and accept the fingerprint prompt.
2. Swipe the app away and reopen it: the lock screen appears. The fingerprint
   prompt opens the real chats.
3. *Privacy → Auto-lock → 30s.* Leave the app for 40 s, come back: locked.
4. Enter 5 wrong PINs: "Too many attempts. Try again in 30 s". Force-stop and
   reopen: the countdown is still enforced.

**Encrypted chat, ticks and receipts**
1. On both phones add each other under *Contacts → Add contact* (exact email).
2. A sends "hello". A's tick goes clock → ✓ (sent).
3. With B's app locked or in the background, B gets a notification saying only
   "New message" (also on the lock screen). A shows ✓✓ grey (delivered).
4. B unlocks and opens the chat: the message appears. A shows ✓✓ blue (read).
5. In the Firestore console, open `conversations/…/messages`: while a message
   is waiting there, `payload` is base64 ciphertext. Once B has received it,
   the document is gone.

**Safety numbers**
1. In the chat tap the fingerprint icon. Compare the 12 blocks with the other
   phone: they are identical. Tap *Mark as verified*; a badge appears.
2. On B: *Privacy → Sign out & erase*, then sign in again (new key). On A,
   open the chat: "safety number changed" appears and the badge is gone.

**Disappearing messages**
1. In the chat tap the timer chip and choose **30s**. Both phones show "… set
   disappearing messages to 30s".
2. Send a message: it shows a countdown and vanishes on both phones when it hits 0.

**Duress PIN / decoy**
1. Lock the app (*Privacy → Lock now*) and enter the **duress PIN**: a normal-looking
   chat list with four conversations appears.
2. Send a message in a decoy chat: ticks go ✓ → ✓✓ like normal. Nothing reaches
   Firestore.
3. Have B send a message while the decoy is open: no notification appears. Lock,
   enter the real PIN: the message is there.
4. Biometric unlock always opens the real vault.

**Anti-snooping**
1. Try a screenshot anywhere in the app (including dialogs): blocked.
2. Open the app switcher: the CuberChat preview is blank.

## 6. Known gaps

- **QR scanning:** the safety-number QR code is displayed, but there is no camera
  scanner yet; compare the digits by eye or read them out.
- **Duress PIN after setup:** it can only be set during first-run setup (adding
  it later would need a flow that can't be told apart from a normal settings
  screen). "Sign out & erase" and setting up again allows adding one.
- **Incognito keyboard:** Compose has no API for `IME_FLAG_NO_PERSONALIZED_LEARNING`,
  so the system keyboard may learn words typed into chats.
- **Firestore rules tests:** the rules have been reviewed but not run against the
  Firebase emulator. Run `firebase emulators:start` with a rules test suite
  before going live.
- **Instrumented tests** (`VaultDatabaseEncryptionTest`) compile but need a
  device or emulator to run.
- Not built: calls, groups, attachments, multi-device, account recovery
  (see SECURITY.md §7).
