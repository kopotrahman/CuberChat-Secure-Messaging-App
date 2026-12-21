import { sendResetCode } from "./email";
import { HttpError, type Env } from "./env";
import { getVersioned, writeIfUnchanged, type Fields } from "./firestore";
import { findUidByEmail, setPassword } from "./identity";

/**
 * Password reset with a 6-digit code sent by email.
 *
 * State lives in `passwordResets/{HMAC(email)}`, which no client can read or
 * write (no security rule matches it). Only an HMAC of the code is stored.
 * Every write is conditional on the version that was read, so parallel
 * requests cannot get around the attempt or send limits.
 */
export const RESET_COLLECTION = "passwordResets";
export const CODE_TTL_MS = 10 * 60_000;
export const MAX_ATTEMPTS = 5;
export const RESEND_COOLDOWN_MS = 60_000;
export const SEND_WINDOW_MS = 24 * 60 * 60_000;
export const MAX_SENDS_PER_WINDOW = 5;
const MIN_PASSWORD_LENGTH = 8;
const MAX_PASSWORD_LENGTH = 512;

const encoder = new TextEncoder();
const iso = (ms: number): string => new Date(ms).toISOString();

export function normalizeEmail(value: unknown): string {
  const email = typeof value === "string" ? value.trim().toLowerCase() : "";
  if (email.length > 320 || !/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(email)) throw new HttpError(400, "bad_email");
  return email;
}

/** Uniform 6-digit code. Rejection sampling avoids modulo bias. */
export function generateCode(): string {
  const limit = Math.floor(2 ** 32 / 1_000_000) * 1_000_000;
  const buffer = new Uint32Array(1);
  do crypto.getRandomValues(buffer);
  while (buffer[0]! >= limit);
  return String(buffer[0]! % 1_000_000).padStart(6, "0");
}

/** Keyed with the service-account key, so a database leak does not expose the codes. */
async function hmacKey(env: Env): Promise<CryptoKey> {
  const { private_key } = JSON.parse(env.GOOGLE_SERVICE_ACCOUNT_JSON) as { private_key: string };
  return crypto.subtle.importKey("raw", encoder.encode(private_key), { name: "HMAC", hash: "SHA-256" }, false, [
    "sign",
    "verify",
  ]);
}

async function hmacHex(key: CryptoKey, text: string): Promise<string> {
  const mac = new Uint8Array(await crypto.subtle.sign("HMAC", key, encoder.encode(text)));
  return [...mac].map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

const documentPath = async (key: CryptoKey, email: string): Promise<string> =>
  `${RESET_COLLECTION}/${await hmacHex(key, `reset-id:${email}`)}`;

const codeMessage = (uid: string, code: string): string => `reset-code:${uid}:${code}`;

async function codeMatches(key: CryptoKey, fields: Fields, code: string): Promise<boolean> {
  const bytes = Uint8Array.from((fields["codeHash"] ?? "").match(/../g) ?? [], (hex) => parseInt(hex, 16));
  // subtle.verify compares in constant time.
  return crypto.subtle.verify("HMAC", key, bytes, encoder.encode(codeMessage(fields["uid"] ?? "", code)));
}

/** Send counter after one more code, or null if the cooldown or the daily limit forbids it. */
export function nextSend(previous: Fields | null, nowMs: number): { windowStart: string; sends: string } | null {
  const windowStart = Date.parse(previous?.["windowStart"] ?? "");
  if (!previous || !(nowMs - windowStart < SEND_WINDOW_MS)) return { windowStart: iso(nowMs), sends: "1" };
  if (nowMs - Date.parse(previous["sentAt"] ?? "") < RESEND_COOLDOWN_MS) return null;
  const sends = Number(previous["sends"]);
  return sends < MAX_SENDS_PER_WINDOW ? { windowStart: iso(windowStart), sends: String(sends + 1) } : null;
}

export function assertResetConfigured(env: Env): void {
  if (!env.BREVO_API_KEY || !env.RESET_EMAIL_FROM) throw new HttpError(503, "reset_not_configured");
}

/** Outcome for the Worker's logs, which only the owner can see. Never includes the email or UID. */
const logOutcome = (outcome: "sent" | "no_account" | "limited" | "conflict"): void => console.log("reset_request", outcome);

/**
 * Emails a code if the account exists and the limits allow it. Runs after the
 * response is sent, so the caller learns nothing about whether the account exists.
 */
export async function issueCode(env: Env, email: string, nowMs: number = Date.now()): Promise<void> {
  const uid = await findUidByEmail(env, email);
  if (!uid) return logOutcome("no_account");

  const key = await hmacKey(env);
  const path = await documentPath(key, email);
  const current = await getVersioned(env, path);
  const send = nextSend(current?.fields ?? null, nowMs);
  if (!send) return logOutcome("limited");

  const code = generateCode();
  const saved = await writeIfUnchanged(env, path, current?.updateTime ?? null, {
    uid,
    codeHash: await hmacHex(key, codeMessage(uid, code)),
    codeExpiresAt: iso(nowMs + CODE_TTL_MS),
    attempts: "0",
    sentAt: iso(nowMs),
    ...send,
  }, new Date(Date.parse(send.windowStart) + SEND_WINDOW_MS));
  if (!saved) return logOutcome("conflict");
  await sendResetCode(env, email, code, CODE_TTL_MS / 60_000);
  logOutcome("sent");
}

/** Checks the code and sets the new password. A code works once. */
export async function confirmReset(
  env: Env,
  email: string,
  code: unknown,
  newPassword: unknown,
  nowMs: number = Date.now(),
): Promise<void> {
  if (typeof newPassword !== "string" || newPassword.length < MIN_PASSWORD_LENGTH || newPassword.length > MAX_PASSWORD_LENGTH) {
    throw new HttpError(400, "weak_password");
  }
  const invalid = new HttpError(400, "invalid_code");
  if (typeof code !== "string" || !/^\d{6}$/.test(code)) throw invalid;

  const key = await hmacKey(env);
  const path = await documentPath(key, email);
  const current = await getVersioned(env, path);
  if (!current) throw invalid;
  const { fields } = current;
  const attempts = Number(fields["attempts"]);
  const live = Boolean(fields["codeHash"]) && nowMs < Date.parse(fields["codeExpiresAt"] ?? "") && attempts < MAX_ATTEMPTS;
  if (!live) throw invalid;

  // Record the outcome before acting on it or revealing it: a wrong guess is
  // counted and a right one is used up, even if requests race.
  const matches = await codeMatches(key, fields, code);
  const { expireAt, ...rest } = fields;
  const updated = matches ? { ...rest, codeHash: "" } : { ...rest, attempts: String(attempts + 1) };
  if (!(await writeIfUnchanged(env, path, current.updateTime, updated, new Date(expireAt ?? nowMs)))) {
    throw new HttpError(429, "try_again");
  }
  if (!matches) throw invalid;
  await setPassword(env, fields["uid"]!, newPassword, nowMs);
}
