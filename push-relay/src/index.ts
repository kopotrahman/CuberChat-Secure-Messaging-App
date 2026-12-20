/**
 * CuberChat push relay: a Cloudflare Worker that does what the Cloud Function
 * used to do, without needing Firebase's paid Blaze plan.
 *
 *   POST /v1/notify/message  { conversationId, messageId }  -> data-only "new_message" push
 *   POST /v1/notify/call     { callId }                     -> data-only "incoming_call" push
 *   POST /v1/ice-servers                                    -> STUN (+ TURN if configured)
 *   cron                                                    -> delete expired documents (TTL replacement)
 *
 * Every request carries the caller's Firebase ID token. The relay only ever
 * sees routing metadata (UIDs, document IDs); message and call content is
 * end-to-end encrypted and never read here. Nothing is logged except error codes.
 */
import { calleeForCall, recipientForMessage } from "./authorize";
import { HttpError, type Env } from "./env";
import { pushTo } from "./fcm";
import { verifyCaller } from "./firebaseIdToken";
import { getDocument, isSafeId } from "./firestore";
import { iceServers } from "./ice";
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

async function handle(request: Request, env: Env): Promise<Response> {
  if (request.method !== "POST") throw new HttpError(405, "method");
  const path = new URL(request.url).pathname;
  const callerId = await verifyCaller(request, env);
  const body = await readBody(request);

  switch (path) {
    case "/v1/notify/message": {
      const { conversationId, messageId } = body;
      if (!isSafeId(conversationId) || !isSafeId(messageId)) throw new HttpError(400, "bad_ids");
      const message = await getDocument(env, `conversations/${conversationId}/messages/${messageId}`);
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
  async fetch(request: Request, env: Env): Promise<Response> {
    try {
      return await handle(request, env);
    } catch (error) {
      if (error instanceof HttpError) return json(error.status, { error: error.code });
      console.warn("relay_error", error instanceof Error ? error.message : "unknown");
      return json(502, { error: "upstream" });
    }
  },

  async scheduled(_controller: ScheduledController, env: Env, ctx: ExecutionContext): Promise<void> {
    ctx.waitUntil(
      purgeExpired(env).catch((error: unknown) =>
        console.warn("purge_error", error instanceof Error ? error.message : "unknown"),
      ),
    );
  },
} satisfies ExportedHandler<Env>;
