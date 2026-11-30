# Project: Secure Messenger (Android)

Native Android 1:1 secure messaging app. Client-facing freelance project — code must be clean, documented, production-quality.

## Stack (do not change without asking)
- Kotlin, Jetpack Compose (Material 3), single-activity, Navigation Compose
- MVVM + clean-ish layers: ui / domain / data. Hilt for DI. Coroutines + Flow.
- Room + SQLCipher (`net.zetetic:sqlcipher-android`, `SupportOpenHelperFactory`)
- Google Tink (`tink-android`) for all crypto. NEVER hand-roll crypto primitives.
- Firebase: Auth (phone or email), Firestore (transport only), FCM, Cloud Functions (TypeScript) only if needed
- androidx.biometric, WorkManager, DataStore
- minSdk 26, targetSdk/compileSdk latest stable. Gradle version catalog (libs.versions.toml), KSP not kapt.
- Use latest stable versions of every library.

## Features (definition of done)
1. App lock: PIN + BiometricPrompt (CryptoObject, Keystore key with setUserAuthenticationRequired). Lock on cold start and after N seconds in background (configurable).
2. E2EE chat: Firestore only ever stores ciphertext + routing metadata. Per-user identity key pair; public key published to Firestore `users/{uid}`. Encrypt with Tink HPKE (DHKEM_X25519_HKDF_SHA256 / HKDF_SHA256 / AES_256_GCM), recipient public key, associated data = conversationId + messageId + senderId.
3. Encrypted local DB: Room + SQLCipher is the single source of truth for the UI. Random 32-byte DB key, never stored in plaintext.
4. Disappearing messages: per-conversation timer (off/30s/5m/1h/1d/7d). `expiresAt` column. UI queries ALWAYS filter `expiresAt IS NULL OR expiresAt > now`. WorkManager purges locally. Firestore TTL policy on `expireAt` field deletes server copies; client also deletes after delivery.
5. Anti-snooping: FLAG_SECURE on the activity (blocks screenshots + recents thumbnail). Notifications: VISIBILITY_PRIVATE with public version "New message", no sender/content on lock screen.
6. Push + status: data-only FCM ("you have mail" ping, no content). Ticks: sent (Firestore write ack), delivered (recipient device writes receipt), read (recipient opens chat). Show single/double/blue ticks.
7. Duress PIN: second PIN opens a decoy workspace with plausible dummy chats. See security rules.

## Security rules (non-negotiable)
- Two separate SQLCipher databases: `vault_a.db`, `vault_b.db`. Each PIN derives a KEK (PBKDF2WithHmacSHA256, ≥310k iterations, random salt) that AES-GCM-decrypts ONE wrapped DB key. Store both wrapped slots in random order. No flag, filename, pref or log may reveal which slot is real. Unlock = try PIN against both slots; whichever decrypts opens.
- Vault metadata file is additionally encrypted with a non-auth Keystore AES key (stops off-device brute force).
- Biometric unlocks the REAL vault only if the client enables it (setting, default ON, documented risk).
- Wrong-PIN rate limiting with exponential backoff, persisted.
- Identity private key: Tink keyset wrapped by Android Keystore (AndroidKeysetManager).
- Incoming messages while locked: leave ciphertext on Firestore; FCM handler only shows the masked notification and writes the "delivered" receipt. Decrypt + store only after real vault unlock.
- Never log plaintext, keys or PINs. Timber with a release tree that drops logs.
- `android:allowBackup="false"` + dataExtractionRules excluding everything. R8 enabled for release.
- Firestore security rules: users can only read/write their own conversations; receipts writable only by recipient.

## Working rules for Claude
- Work only on the phase I give you. Don't start the next phase.
- After every phase: run `./gradlew assembleDebug` and `./gradlew testDebugUnitTest`; fix until green.
- Write unit tests for all crypto, vault, and expiry logic (pure Kotlin, JVM tests where possible).
- Keep files small and focused. No placeholder TODOs in finished phases — if something is skipped, list it at the end.
- End each phase with: what was built, files changed, how to test it manually, known gaps.
- Don't ask me questions you can answer with a sensible default; state the default you chose.