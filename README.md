# CuberChat: secure 1:1 messenger for Android

End-to-end encrypted chat with an encrypted local vault, PIN and biometric app
lock, a duress PIN that shows only the chats you choose, photos, voice notes and
locations, calls, disappearing messages and masked notifications. See [SECURITY.md](SECURITY.md) for the security design and its limits.

| | |
|---|---|
| Platform | Android 8.0+ (minSdk 26), compiled against Android 37.2 |
| UI | Kotlin, Jetpack Compose, Material 3 ("Obsidian Cipher" dark theme) |
| Architecture | Single activity, MVVM, ui / domain / data layers, Hilt, Coroutines + Flow |
| Local storage | Room + SQLCipher, two vault databases |
| Crypto | Google Tink: HPKE X25519 / HKDF-SHA256 / AES-256-GCM |
| Backend | Firebase **Spark (free) plan**: Auth (email), Firestore (transport only), FCM |
| Push relay | `push-relay/`: a Cloudflare Worker (free plan) that sends FCM pushes, mints TURN credentials and purges expired data |
| Calls | WebRTC (`io.getstream:stream-webrtc-android`), Firestore signaling, HPKE-encrypted SDP/ICE |

## 1. Setup

### Prerequisites
- Android Studio (current stable) with Android SDK Platform **37.2**
- JDK 17+ (Android Studio's bundled JBR works)
- Node.js 22+ and the Firebase CLI: `npm install -g firebase-tools`
- A Firebase project. The free **Spark** plan is enough: nothing here needs
  Cloud Functions or a billing account.
- A free Cloudflare account, for the push relay (recommended; see below)

### Firebase project
1. In the [Firebase console](https://console.firebase.google.com) create a project.
2. **Authentication → Sign-in method:** enable **Email/Password**.
3. **Firestore Database:** create it in production mode.
4. **Project settings → Your apps → Add app → Android**, package name
   `com.cuberchat.messenger`. Download **`google-services.json`** and put it at:
   ```
   app/google-services.json
   ```
   (The file is git-ignored. Without it, debug builds open but sign-in, messaging
   and push do not work, and release builds stop at launch.)
5. **Cloud Messaging:** nothing to configure; FCM is enabled by default.

### Deploy rules and indexes
From the repository root:
```bash
firebase login
firebase use --add                # select your project
firebase deploy --only firestore:rules,firestore:indexes
```
- `firestore.rules`: access control (see section 4).
- `firestore.indexes.json`: the collection-group indexes for incoming messages
  and receipts, and the `expireAt` indexes the relay's purge job queries.

### Deploy the push relay (free)
Cloud Functions and Firestore TTL both need the paid Blaze plan. The relay does
their jobs on Cloudflare's free plan (100,000 requests a day):

| Job | Before (Blaze) | Now (Spark) |
|---|---|---|
| "New message" push | Cloud Function on message create | App asks the relay after sending; relay calls the FCM HTTP v1 API |
| Expired-data deletion | Firestore TTL policy | Relay cron every 15 min, plus the recipient's phone |
| Incoming-call push | (none) | App asks the relay after placing a call |
| TURN credentials | (none) | Relay, optional |

1. **Service-account key.** Firebase console → *Project settings → Service
   accounts → Generate new private key*. Keep the downloaded JSON safe and out
   of git; it is an admin key for the whole project.
2. **Deploy:**
   ```bash
   cd push-relay
   npm install
   npx wrangler login
   # Set FIREBASE_PROJECT_ID in wrangler.toml if it is not cuberchat-eea6a.
   npx wrangler secret put GOOGLE_SERVICE_ACCOUNT_JSON < /path/to/service-account.json
   npx wrangler deploy               # prints https://cuberchat-push-relay.<you>.workers.dev
   ```
3. **Point the app at it.** In `local.properties` (git-ignored) add:
   ```
   cuberchat.pushRelayUrl=https://cuberchat-push-relay.<you>.workers.dev
   ```
   and rebuild.
4. **Optional: TURN for calls.** Without TURN, calls between two phones on
   strict networks (many mobile carriers, corporate Wi-Fi) may fail to connect.
   In the Cloudflare dashboard create a *Realtime → TURN* key (free tier), then:
   ```bash
   npx wrangler secret put TURN_KEY_ID
   npx wrangler secret put TURN_KEY_API_TOKEN
   ```
5. **Password reset emails.** Firebase can only email a reset *link*, so the
   relay sends the 6-digit code through [Brevo](https://www.brevo.com) (free
   tier). Create an account, verify a sender address (*Senders & domains*),
   create an API key (*SMTP & API*), then:
   ```bash
   npx wrangler secret put BREVO_API_KEY
   npx wrangler secret put RESET_EMAIL_FROM
   ```
   With your own domain, authenticate it in Brevo so codes don't land in spam.
   Without this step "Forgot password?" says it isn't available yet.

**Without the relay** the app still works: messages arrive whenever the
recipient opens the app, and a background check every 15 minutes shows the
"New message" notification. Calls then only ring while the callee has the app
open and unlocked.

### Build and run
```bash
./gradlew assembleDebug           # debug APK: app/build/outputs/apk/debug/
./gradlew testDebugUnitTest       # 105 JVM tests (crypto, vault, decoy, attachments, expiry, migration, calls, inbox)
(cd push-relay && npm test)       # relay authorization and password reset tests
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
        Calls["CallManager<br/>WebRTC + encrypted signaling"]
    end

    subgraph Firebase["Firebase (Spark plan)"]
        Auth["Auth (email)"]
        FS[("Firestore<br/>ciphertext + routing only")]
        FCM["FCM"]
    end

    Relay["Push relay<br/>(Cloudflare Worker)"]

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
    Transport -->|"notify(messageId)"| Relay
    Calls -->|"encrypted offer/answer/ICE"| FS
    Calls -->|"notify(callId), ICE servers"| Relay
    Relay -->|"verify sender"| FS
    Relay -->|"HTTP v1 send"| FCM -->|data-only ping| FCMsvc
    Relay -.->|"cron: purge expired"| FS
    FCMsvc -->|delivered receipt| FS
    Calls <-.->|"DTLS-SRTP media, peer to peer"| Peer(("Other phone"))
    Repo --> Auth
```

**Message flow:**
1. *Send:* the message is saved in the local vault (status *pending*),
   HPKE-encrypted to the recipient's public key, written to
   `conversations/{id}/messages/{msgId}`, then marked *sent* when Firestore acknowledges the write.
2. The sender's app asks the push relay to notify the recipient. The relay
   confirms the caller wrote that message, then sends a content-free push.
   The recipient's phone shows "New message" and writes a *delivered* receipt,
   without decrypting anything.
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
| `data/push/` | FCM service, push-relay client, masked notifications, inbox check, token registration |
| `data/call/` | `CallManager`, WebRTC session, encrypted signaling over Firestore, audio routing, foreground service |
| `domain/call/` | Call models, encrypted signal format, call policy (timeouts, status transitions) |
| `ui/call/` | Call screen overlay, video renderer, permission request |
| `data/decoy/` | Copies the chosen chats into the decoy vault |
| `data/presence/` | Active status (online / last seen) |
| `data/media/` | Photo shrinking, in-memory voice recorder and player, one-off location |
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
| 7 | Duress PIN opens a decoy vault showing only the real chats the user picked (sample chats until then); two indistinguishable slots; biometrics can open it instead of the real one | ✅ |
| – | No backups, R8 in release, no logs in release | ✅ |
| 8 | Works on the free Spark plan: push relay (FCM HTTP v1), relay cron purge, 15-min inbox fallback | ✅ |
| 9 | Audio and video calls: WebRTC peer to peer, HPKE-encrypted signaling, masked incoming-call notification, call history in chat, decoy-safe | ✅ |
| 10 | Forgot password: 6-digit code by email (relay + Brevo) | ✅ |
| 11 | Editable profile: photo, name, about; shown to contacts | ✅ |
| 12 | Active status (online / last seen) for contacts, with an off switch | ✅ |
| 13 | Voice calls can switch to video at any time | ✅ |
| 14 | Encrypted photos, voice notes (up to 2 min) and locations | ✅ |
| 15 | App sound excluded from screen recording (Android 10+) | ✅ |

## 4. Firestore access rules (summary)

- Profiles are readable by signed-in users by UID only; the directory can't be
  listed. People are found by **exact email** through `emailIndex/{sha256(email)}`.
- A conversation and its messages are readable only by its two participants
  (derived from the ID `lowUid_highUid`). Messages are immutable; only the
  recipient may delete one.
- Receipts are writable **only by the recipient** and only move forward
  (delivered → read). The original sender may delete them.
- Active status (`presence/{uid}`) is readable only by people in that user's
  contact list.
- FCM tokens (`users/{uid}/private/device`) are readable only by their owner
  and the push relay (service account).
- Calls (`calls/{id}`) are readable only by caller and callee. Only the caller
  creates one, only the callee answers, declines or reports busy (once, while
  ringing), and either side may end or delete it. Offer, answer and ICE
  candidates are ciphertext.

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

**Forgot password** (needs the relay and Brevo)
1. Signed out, tap *Forgot password?*, enter the account's email, *Send code*.
2. Enter the emailed code and a new password: "Password changed". Sign in with it.
3. Reuse the code, or enter 5 wrong ones: it is rejected and you need a new one.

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
4. In the real space open *Privacy → Chat visibility*, enter the duress PIN and
   switch one chat on. Lock, enter the duress PIN: only that chat is listed, with
   its real messages, and the samples are gone. Switch it off again: it is gone.
5. In the duress space, *Chat visibility* answers every PIN with "Wrong PIN".
6. Turn on *Biometrics open this space* and lock: the fingerprint now opens the
   duress space. Turning biometric unlock off and on in the real space's
   *Privacy* points it back.

**Photos, voice notes, location, active status**
1. In a chat tap **+ → Photo** and pick one. It appears on both phones; tap it to
   zoom. In Firestore the waiting message is ciphertext like any other.
2. Tap the microphone, speak, tap send. Play it on the other phone.
3. **+ → Location → Send.** The other phone shows the position and opens it in maps.
4. With both apps open the chat header says "ONLINE"; leave the app on one phone and
   the other shows "Last seen …". Turn *Privacy → Active status* off: both disappear.

**Push on the free plan**
1. With the relay deployed and `cuberchat.pushRelayUrl` set, lock B (or swipe
   it away). A sends a message: B shows "New message" within seconds.
2. In the Cloudflare dashboard, *Workers → cuberchat-push-relay → Logs*, you see
   `POST /v1/notify/message` with status 200 and no message content.
3. Without the relay: build without `cuberchat.pushRelayUrl`, lock B, send from
   A. The notification appears within ~15 minutes (the periodic check; Android
   may stretch this in battery saver / Doze). Opening B delivers it at once.

**Voice and video calls**
1. A opens the chat with B and taps the phone icon. A sees "Calling…" and hears
   a ringback tone.
2. With B's app unlocked: B's phone rings and shows A's name with Accept / Decline.
   With B locked: B gets a masked "Incoming call" notification (no name).
   Unlocking B shows the call.
3. B taps Accept and allows the microphone: both see a running timer. Try
   Mute, Speaker (voice calls start on the earpiece; the screen turns off near your ear).
4. Repeat with the camera icon: B sees A's video full-screen and its own
   preview top-right. Try Camera off and Flip camera.
   In a voice call tap **Video**: the other side sees your picture, and can tap
   *Video* to send theirs.
5. Hang up on either side: both see "Call ended", and the chat shows
   "Outgoing video call · 0:42" / "Incoming video call · 0:42".
6. Let a call ring out: A sees "No answer", B's chat shows "Missed voice call".
7. Decoy: unlock with the duress PIN and call a decoy contact. It rings, then
   "No answer". Nothing appears in Firestore's `calls` collection. Calls from
   real contacts never ring inside the decoy.
8. In Firestore, open `calls/…` during a call: `offer`, `answer` and the
   `candidates` payloads are base64 ciphertext. The document disappears after
   the call.

**Anti-snooping**
1. Try a screenshot anywhere in the app (including dialogs): blocked.
2. Open the app switcher: the CuberChat preview is blank.
3. Record the screen with sound while playing a voice note: the recording is black
   and silent (set the recorder to *device audio*, not the microphone).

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
- **Calls, not yet built:** group calls, a
  "minimise" button to chat during a call, Bluetooth headset routing, and
  Android Telecom integration (showing in the system call log, car/watch
  controls). Calls are untested on real devices in this repository; test steps
  are above.
- **Without TURN** some calls between strict networks will not connect.
- **Firestore rules tests** for `calls` were run against the emulator during
  development, but the suite is not part of the repository yet.
- **Attachments** are limited to one photo at a time (shrunk to about 480 KB),
  2-minute voice notes, and the current position (no picking a place on a map, no
  live location). Bigger files need Firebase Storage, which needs the Blaze plan.
- **Older app versions** show new message types as "could not be decrypted" and
  cannot switch a call to video. Update both phones.
- Not built: groups, multi-device, account recovery
  (see SECURITY.md §7).
