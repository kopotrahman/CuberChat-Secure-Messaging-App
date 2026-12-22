# CuberChat security design

This document explains what CuberChat protects, how, and where the limits are.
It is written for the project owner; no cryptography background is assumed.

## In one paragraph

Messages are encrypted on the sender's phone with the recipient's public key
and only decrypted on the recipient's phone. Firebase (the server) only ever
stores ciphertext plus the routing information it needs to deliver it. On the
phone, everything lives in an encrypted database that opens only with the
user's PIN (or their biometric). A second "duress" PIN opens a decoy space
with harmless chats, and nothing on the phone reveals that the decoy exists.

## 1. Message encryption (end-to-end)

| Item | Choice |
|---|---|
| Library | Google Tink (`tink-android`). No custom cryptography. |
| Scheme | HPKE, RFC 9180: `DHKEM_X25519_HKDF_SHA256` / `HKDF_SHA256` / `AES_256_GCM` |
| Identity key | One X25519 key pair per user and device, generated on first login |
| Private key storage | Tink keyset encrypted by a non-exportable Android Keystore key (`AndroidKeysetManager`) |
| Public key | Published in `users/{uid}.publicKey` and cached in the local encrypted database |
| Associated data | `conversationId + messageId + senderId`, length-prefixed. A ciphertext moved to another chat, re-labelled with another ID, or attributed to another sender fails to decrypt. |

**What the server sees per message:** sender UID, recipient UID, conversation
ID, message ID, server timestamp, an expiry time, the scheme name and the
ciphertext (whose length roughly reveals the message length). Text, disappearing
timer changes and other control messages all look identical: everything is inside
the ciphertext.

**Verification (safety numbers):** each chat has a *Safety number* screen
showing 60 digits (12 blocks of 5, plus a QR code) derived from both users'
public keys. If two people compare them in person or on a call and they match,
nobody is intercepting their messages. If a contact's key ever changes, the
chat shows "safety number changed" and the contact loses its *verified* badge.

**Push notifications** are data-only "you have mail" pings with no sender, no
text and no IDs. The phone fetches and decrypts messages itself.

They are sent by the **push relay** (`push-relay/`, a Cloudflare Worker), which
replaces the Cloud Function so the project runs on Firebase's free Spark plan.
After the server accepts a message, the sender's app tells the relay the
message's ID, signed in with its Firebase ID token. The relay checks that the
caller really wrote that message, then sends the content-free push through the
FCM HTTP v1 API. The relay sees only routing metadata (UIDs and document IDs,
the same as Firebase); it never sees ciphertext or plaintext. The Google
service-account key that FCM requires is stored only as a relay secret: it is
**not** in the app, because anyone can unpack an APK, and that key grants full
administrator access to the Firebase project.

Without the relay (or if a push is lost), a background check every 15 minutes
looks for waiting messages and shows the same masked notification.

## 2. Storage on the phone

- **Encrypted databases.** All chats, contacts and settings live in
  SQLCipher (AES-256) databases. The UI reads only from these databases.
  Firebase's own offline cache is disabled (memory-only), so no ciphertext or
  metadata is written to unencrypted storage.
- **Two vaults.** `vault_a.db` and `vault_b.db` each have their own random
  32-byte key. One is the real vault, the other the decoy (always created,
  even without a duress PIN). Which file is which is chosen at random.
- **PIN slots.** Each database key is encrypted ("wrapped") under a key derived
  from a PIN: PBKDF2-HMAC-SHA256, 310,000 iterations, random salt, then
  AES-256-GCM. Both wrapped keys are stored in a single metadata file **in
  random order**. Whether a slot is real or decoy, and which file it opens, is
  stored only *inside* the encrypted slot. Unlocking tries the PIN against both
  slots every time, so timing does not reveal which slot matched.
- **No duress PIN set?** The decoy slot is then sealed under a random key nobody
  knows. It looks exactly like a PIN-protected slot.
- **Device binding.** The metadata file and the wrong-PIN counter are also
  encrypted with an Android Keystore key. Copying the files to another computer
  is useless, so a PIN can only be guessed on the phone itself, under the rate limit.
- **Rate limiting.** 4 free wrong attempts, then 30 s, 1 min, 2 min… up to 1 h
  between attempts. The counter survives restarts. If its file is tampered
  with, the app assumes the longest lockout.
- **No backups.** Backup and device-to-device transfer are disabled; vault files
  live in `noBackupFilesDir`.

## 3. Duress PIN and decoy space

Entering the duress PIN opens the decoy vault, pre-filled with ordinary
conversations. It looks and behaves like the real app: you can read, send
messages to the seeded chats (delivered locally, with normal ticks), add
contacts, change the PIN and settings. It never talks to the server, so
real messages keep waiting, encrypted, on the server.

## 4. Biometric unlock

Optional, **on by default**. The real vault's key is encrypted with a Keystore
key that needs a strong biometric for every use and is invalidated when a new
fingerprint or face is enrolled. Biometrics **always open the real vault**,
never the decoy.

> **Risk to explain to users:** anyone who can force the owner's finger onto
> the sensor opens the real chats, and the duress PIN does not help then. Users
> facing that risk should turn biometric unlock off in *Privacy*.

## 5. Anti-snooping

- `FLAG_SECURE` on the single activity, plus all its dialogs and menus: blocks
  screenshots, screen recording, casting and the app-switcher thumbnail. It
  cannot be turned off.
- Notifications always say only "New message", including on the lock screen
  (`VISIBILITY_PRIVATE` with a generic public version). While the decoy is open,
  no notifications are shown at all.
- The chat list masks message previews.
- Auto-lock after a configurable time in the background (immediately up to
  15 min; default 30 s). Every cold start is locked.
- Release builds contain no log calls at all; debug logs never include message
  text, keys or PINs.

## 6. Disappearing messages

Per-chat timer (off, 30 s, 5 min, 1 h, 1 day, 7 days), shared with the other
person as an encrypted control message. Expired messages are hidden by every
database query the moment they expire, deleted every 15 s while unlocked, and
deleted by a background job. On the server, recipients delete each message as
soon as it is stored on their phone. Anything left over after the timer (or
after 30 days if undelivered) is deleted by the push relay's cron job every
15 minutes, and also by the recipient's phone the next time it checks its inbox.
(Firestore's own TTL policy would do this too, but it needs a billing account;
it can be re-enabled after moving to the Blaze plan.)

## 6b. Audio and video calls

| Item | Choice |
|---|---|
| Media | WebRTC, peer to peer, encrypted with DTLS-SRTP (mandatory in WebRTC) |
| Signaling | The SDP offer/answer and every ICE candidate are HPKE-encrypted to the other person's identity key (same suite as messages) before they are written to Firestore |
| Associated data | `callId + part + senderId` with its own domain label, so an offer cannot be replayed as an answer, moved to another call, or confused with a chat message |
| NAT traversal | Public STUN servers; optional TURN through the relay (Cloudflare Realtime TURN, short-lived credentials) |

The SDP contains the DTLS certificate fingerprints that key the media
encryption, so encrypting it keeps those fingerprints confidential and bound
to the call. A TURN server, when used, forwards packets it cannot decrypt.

**What the server sees per call:** caller and callee UIDs, when the call was
placed and answered, and how it ended (`ringing`, `accepted`, `declined`,
`busy`, `missed`, `ended`). Call documents are deleted when the call ends and
purged by the relay after 24 hours at the latest.

**Duress and locking:** incoming calls only ring while the real vault is open
or the app is locked (then as a masked "Incoming call" notification; the caller
is shown only after unlocking). The decoy never rings, and a call placed from
the decoy goes nowhere: it rings unanswered without touching the network. A
call stays connected if the app locks; it is shown again only in the vault it
belongs to. `FLAG_SECURE` also covers call video.

## 6c. Password reset

A forgotten **account password** is reset with a 6-digit code sent by email
through the relay (Brevo delivers it, so Brevo sees the address and the code).

- The code lasts 10 minutes, works once and allows 5 guesses. At most 5 codes
  per account per 24 hours, so an attacker gets 25 guesses a day out of a million.
- Only a keyed hash of the code is stored, in a collection no client can access.
- Asking for a code gives the same answer whether or not the account exists.
- A reset signs the account out of its other sessions.

**It does not recover chats or the PIN.** Whoever controls the mailbox can take
over the account, but not read stored messages: those need the phone and its
PIN. Signing in on another phone creates a new key, and contacts see "safety
number changed". Someone who knows an email can use up that account's 5 daily
codes; this blocks resets for a day, not normal sign-in.

## 6d. Profiles

The profile photo, name and about text are **not** end-to-end encrypted: like
the email address, any signed-in user who knows the account's UID (contacts and
people who look up the exact email) can read them. Photos are shrunk and
re-encoded on the phone, which strips the original's metadata such as location.
Each vault keeps its own copy: a profile edited in the decoy looks saved but
never reaches the server.

## 7. Known limits

These are deliberate trade-offs of the current design. Please read them before
making promises to end users.

1. **No forward secrecy.** Each user has one long-term key pair. If an attacker
   records ciphertext from the server *and later* steals the private key from
   the phone, they can decrypt the recorded messages. (Signal-style
   "double ratchet" protocols avoid this; this design does not.) Messages are
   deleted from the server after delivery, which shrinks this window.
2. **Single device.** One account works on one phone at a time. Signing in on a
   new phone creates a new key; contacts see "safety number changed", and
   messages encrypted for the old phone cannot be read on the new one.
3. **Sender identity relies on the server.** HPKE proves *who can read* a
   message, not who wrote it. Firestore rules stop users from impersonating each
   other, but someone with administrator access to the Firebase project could
   inject a message that appears to come from a contact. Comparing safety
   numbers detects key substitution, not message injection. The same applies
   to calls: such an administrator could forge call signaling and sit in the
   middle of a call. Fixing this needs a signing key per user (a later phase).
4. **Metadata is visible to the server.** Who talks to whom, when, and roughly
   how long messages are. Push delivery goes through Google FCM, and the push
   relay (Cloudflare) sees the same routing metadata as Firebase.
   - **Calls reveal IP addresses.** Peer-to-peer calls let each side learn the
     other's IP address (as with most calling apps). Forcing every call through
     TURN would hide it, at the cost of quality and bandwidth; not done yet.
5. **6-digit PIN.** A million possibilities. Protection relies on the Keystore
   binding plus rate limiting. A forensic lab able to extract Keystore keys from
   the phone's secure hardware could brute-force the PIN offline.
6. **Decoy limits.** The decoy content is created once at setup and does not
   grow on its own. Anyone who knows that CuberChat *has* a duress feature
   knows a decoy might exist, but can't prove it from the phone. Biometric unlock
   cannot be enabled from the decoy (it reports "couldn't enable", like a sensor
   error). "Sign out & erase" wipes **both** vaults, including from the decoy.
7. **Unlocked means exposed.** While the app is unlocked, keys are in memory.
   Disappearing messages cannot stop someone photographing the screen with
   another device, and a malicious recipient can modify their own app.
8. **Lookup by exact email.** Users find each other by exact email address.
   The directory cannot be browsed, but someone who guesses an email can
   confirm the person uses CuberChat.
9. **Server deletion is not instant.** The relay's purge runs every 15 minutes,
   so an expired, undelivered message can stay on the server up to ~15 minutes
   past its expiry (longer if the relay is not deployed and the recipient's
   phone is offline).
