import { accessToken } from "./googleAuth";
import { HttpError, type Env } from "./env";

/** Firebase Auth admin calls (Identity Toolkit REST API, service account). */
async function accounts(env: Env, method: "lookup" | "update", body: unknown): Promise<Response> {
  return fetch(`https://identitytoolkit.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/accounts:${method}`, {
    method: "POST",
    headers: { authorization: `Bearer ${await accessToken(env)}`, "content-type": "application/json" },
    body: JSON.stringify(body),
  });
}

/** @returns the UID of the enabled account with this email, or null. */
export async function findUidByEmail(env: Env, email: string): Promise<string | null> {
  const response = await accounts(env, "lookup", { email: [email] });
  if (!response.ok) throw new Error(`auth_lookup_${response.status}`);
  const { users } = (await response.json()) as { users?: Array<{ localId: string; disabled?: boolean }> };
  const user = users?.[0];
  return user && !user.disabled ? user.localId : null;
}

/** Sets a new password and signs the account out everywhere. */
export async function setPassword(env: Env, uid: string, password: string, nowMs: number): Promise<void> {
  const response = await accounts(env, "update", {
    localId: uid,
    password,
    // Refresh tokens issued before this moment stop working.
    validSince: String(Math.floor(nowMs / 1000)),
  });
  if (response.ok) return;
  const { error } = (await response.json().catch(() => ({}))) as { error?: { message?: string } };
  if (/^(WEAK_PASSWORD|PASSWORD_DOES_NOT_MEET_REQUIREMENTS)/.test(error?.message ?? "")) {
    throw new HttpError(400, "weak_password");
  }
  throw new Error(`auth_update_${response.status}`);
}
