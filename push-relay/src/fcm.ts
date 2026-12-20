import { accessToken } from "./googleAuth";
import { deleteDocument, getDocument } from "./firestore";
import type { Env } from "./env";

/** Push kinds. Must match CuberChatMessagingService on Android. */
export type PushType = "new_message" | "incoming_call";

const PUSH_OPTIONS: Record<PushType, { collapseKey: string; ttl: string }> = {
  // Collapse bursts into one wake-up; the content is identical anyway.
  new_message: { collapseKey: "new_message", ttl: `${24 * 60 * 60}s` },
  // A call that is not answered within a minute is over: never deliver it late.
  incoming_call: { collapseKey: "incoming_call", ttl: "60s" },
};

/**
 * Sends a DATA-ONLY, content-free push to [uid]'s device. The push carries
 * only its type: never the sender, IDs or ciphertext. The device fetches
 * everything itself.
 *
 * @returns false if the user has no registered device.
 */
export async function pushTo(env: Env, uid: string, type: PushType): Promise<boolean> {
  const devicePath = `users/${uid}/private/device`;
  const token = (await getDocument(env, devicePath))?.["fcmToken"];
  if (!token) return false;

  const options = PUSH_OPTIONS[type];
  const response = await fetch(
    `https://fcm.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/messages:send`,
    {
      method: "POST",
      headers: {
        authorization: `Bearer ${await accessToken(env)}`,
        "content-type": "application/json",
      },
      body: JSON.stringify({
        message: {
          token,
          data: { type },
          android: { priority: "HIGH", collapse_key: options.collapseKey, ttl: options.ttl },
        },
      }),
    },
  );

  if (response.ok) return true;
  // UNREGISTERED (404) or an invalid token (400 INVALID_ARGUMENT): forget it.
  const error = (await response.json().catch(() => ({}))) as { error?: { status?: string } };
  if (response.status === 404 || error.error?.status === "UNREGISTERED") {
    await deleteDocument(env, devicePath);
    return false;
  }
  throw new Error(`fcm_${response.status}`);
}
