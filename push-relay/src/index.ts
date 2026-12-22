/**
 * CuberChat push relay: a Cloudflare Worker that does what the Cloud Function
 * used to do, without needing Firebase's paid Blaze plan.
 *
 *   POST /v1/notify/message  { conversationId, messageId }  -> data-only "new_message" push
 *   POST /v1/notify/call     { callId }                     -> data-only "incoming_call" push
 *   POST /v1/ice-servers                                    -> STUN (+ TURN if configured)
 *   POST /v1/password-reset/request  { email }                    -> emails a 6-digit code
 *   POST /v1/password-reset/confirm  { email, code, newPassword } -> sets the new password
 *   cron                                                    -> delete expired documents (TTL replacement)
 *
 * Every request except password reset carries the caller's Firebase ID token. The relay only ever
 * sees routing metadata (UIDs, document IDs); message and call content is
 * end-to-end encrypted and never read here. Nothing is logged except error codes.
 */
import { calleeForCall, recipientForMessage } from "./authorize";
import { HttpError, type Env } from "./env";
import { pushTo } from "./fcm";
import { verifyCaller } from "./firebaseIdToken";
import { getDocument, isSafeId } from "./firestore";
import { iceServers } from "./ice";
import { assertResetConfigured, confirmReset, issueCode, normalizeEmail } from "./passwordReset";
import { purgeExpired } from "./purge";

const MAX_BODY_BYTES = 1024;

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json", "cache-control": "no-store" },
  });
}

async function readBody(request: Request): Promise<Record<string, unknown>> {
  const text = await request.text();
  if (text.length > MAX_BODY_BYTES) throw new HttpError(413, "too_large");
  if (text.length === 0) return {};
  try {
    const parsed: unknown = JSON.parse(text);
    if (typeof parsed !== "object" || parsed === null) throw new Error();
    return parsed as Record<string, unknown>;
  } catch {
    throw new HttpError(400, "bad_json");
  }
}

const logFailure = (label: string) => (error: unknown) =>
  console.warn(label, error instanceof Error ? error.message : "unknown");

/** The caller is signed out here, so these routes are limited per IP and per account instead. */
async function handlePasswordReset(path: string, request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
  assertResetConfigured(env);
  const ip = request.headers.get("cf-connecting-ip") ?? "unknown";
  if (env.RESET_LIMITER && !(await env.RESET_LIMITER.limit({ key: ip })).success) {
    throw new HttpError(429, "rate_limited");
  }
  const body = await readBody(request);
  const email = normalizeEmail(body["email"]);

  switch (path) {
    case "/v1/password-reset/request":
      // Same answer, at the same speed, whether or not the account exists.
      ctx.waitUntil(issueCode(env, email).catch(logFailure("reset_error")));
      return json(202, {});
    case "/v1/password-reset/confirm":
      await confirmReset(env, email, body["code"], body["newPassword"]);
      return json(200, {});
    default:
      throw new HttpError(404, "not_found");
  }
}

async function handle(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
  if (request.method !== "POST") throw new HttpError(405, "method");
  const path = new URL(request.url).pathname;
  if (path.startsWith("/v1/password-reset/")) return handlePasswordReset(path, request, env, ctx);
  const callerId = await verifyCaller(request, env);
  const body = await readBody(request);

  switch (path) {
    case "/v1/notify/message": {
      const { conversationId, messageId } = body;
      if (!isSafeId(conversationId) || !isSafeId(messageId)) throw new HttpError(400, "bad_ids");
      const message = await getDocument(env, `conversations/${conversationId}/messages/${messageId}`, ["senderId", "recipientId"]);
      const recipientId = recipientForMessage(message, callerId);
      return json(200, { delivered: await pushTo(env, recipientId, "new_message") });
    }
    case "/v1/notify/call": {
      const { callId } = body;
      if (!isSafeId(callId)) throw new HttpError(400, "bad_ids");
      const call = await getDocument(env, `calls/${callId}`);
      const calleeId = calleeForCall(call, callerId, Date.now());
      return json(200, { delivered: await pushTo(env, calleeId, "incoming_call") });
    }
    case "/v1/ice-servers":
      return json(200, { iceServers: await iceServers(env) });
    default:
      throw new HttpError(404, "not_found");
  }
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    try {
      return await handle(request, env, ctx);
    } catch (error) {
      if (error instanceof HttpError) return json(error.status, { error: error.code });
      console.warn("relay_error", error instanceof Error ? error.message : "unknown");
      return json(502, { error: "upstream" });
    }
  },

  async scheduled(_controller: ScheduledController, env: Env, ctx: ExecutionContext): Promise<void> {
    ctx.waitUntil(purgeExpired(env).catch(logFailure("purge_error")));
  },
} satisfies ExportedHandler<Env>;
