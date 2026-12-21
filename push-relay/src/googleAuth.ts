import { importPKCS8, SignJWT } from "jose";
import type { Env } from "./env";

/**
 * OAuth access token for the service account, used for the Firestore REST API,
 * the FCM HTTP v1 API and Firebase Auth (password reset). The key never leaves the Worker's secrets.
 */
const SCOPES = [
  "https://www.googleapis.com/auth/datastore",
  "https://www.googleapis.com/auth/firebase.messaging",
  "https://www.googleapis.com/auth/identitytoolkit",
].join(" ");

interface ServiceAccount {
  client_email: string;
  private_key: string;
  token_uri?: string;
}

interface CachedToken {
  value: string;
  expiresAtMs: number;
}

// Isolate-level cache: tokens live for an hour, refreshed 5 minutes early.
let cached: CachedToken | undefined;
const REFRESH_MARGIN_MS = 5 * 60 * 1000;

export async function accessToken(env: Env, nowMs: number = Date.now()): Promise<string> {
  if (cached && cached.expiresAtMs - REFRESH_MARGIN_MS > nowMs) return cached.value;

  const account = JSON.parse(env.GOOGLE_SERVICE_ACCOUNT_JSON) as ServiceAccount;
  const tokenUri = account.token_uri ?? "https://oauth2.googleapis.com/token";
  const key = await importPKCS8(account.private_key, "RS256");
  const nowSeconds = Math.floor(nowMs / 1000);
  const assertion = await new SignJWT({ scope: SCOPES })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(account.client_email)
    .setAudience(tokenUri)
    .setIssuedAt(nowSeconds)
    .setExpirationTime(nowSeconds + 3600)
    .sign(key);

  const response = await fetch(tokenUri, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!response.ok) throw new Error(`oauth_token_${response.status}`);
  const body = (await response.json()) as { access_token: string; expires_in: number };
  cached = { value: body.access_token, expiresAtMs: nowMs + body.expires_in * 1000 };
  return body.access_token;
}
