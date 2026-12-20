import { createRemoteJWKSet, jwtVerify } from "jose";
import { HttpError, type Env } from "./env";

/** Google's public keys for Firebase Auth ID tokens (cached by jose between requests). */
const JWKS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);

/**
 * Verifies a Firebase Auth ID token from `Authorization: Bearer <token>` and
 * returns the caller's UID. Follows the checks in the Firebase docs for
 * verifying ID tokens with a third-party JWT library.
 */
export async function verifyCaller(request: Request, env: Env): Promise<string> {
  const header = request.headers.get("authorization") ?? "";
  const match = /^Bearer (.+)$/.exec(header);
  if (!match?.[1]) throw new HttpError(401, "missing_token");

  try {
    const { payload } = await jwtVerify(match[1], JWKS, {
      algorithms: ["RS256"],
      issuer: `https://securetoken.google.com/${env.FIREBASE_PROJECT_ID}`,
      audience: env.FIREBASE_PROJECT_ID,
    });
    const authTime = payload["auth_time"];
    if (typeof payload.sub !== "string" || payload.sub.length === 0) throw new Error("no_sub");
    if (typeof authTime !== "number" || authTime * 1000 > Date.now()) throw new Error("bad_auth_time");
    return payload.sub;
  } catch {
    throw new HttpError(401, "invalid_token");
  }
}
