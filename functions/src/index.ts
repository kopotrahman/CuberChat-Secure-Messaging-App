/**
 * CuberChat Cloud Functions.
 *
 * notifyRecipient: when a message document is created, send the recipient a
 * DATA-ONLY FCM message ("you have mail"). The push never contains the sender,
 * the ciphertext, or any IDs: the device fetches messages itself after unlock.
 */
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import { onDocumentCreated } from "firebase-functions/v2/firestore";
import { logger } from "firebase-functions";

initializeApp();

const STALE_TOKEN_ERRORS = new Set([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token",
]);

export const notifyRecipient = onDocumentCreated(
  "conversations/{conversationId}/messages/{messageId}",
  async (event) => {
    const recipientId = event.data?.get("recipientId");
    if (typeof recipientId !== "string" || recipientId.length === 0) return;

    const deviceRef = getFirestore().doc(`users/${recipientId}/private/device`);
    const token = (await deviceRef.get()).get("fcmToken");
    if (typeof token !== "string" || token.length === 0) return;

    try {
      await getMessaging().send({
        token,
        data: { type: "new_message" },
        android: {
          priority: "high",
          // Collapse bursts into one wake-up; the content is identical anyway.
          collapseKey: "new_message",
          ttl: 24 * 60 * 60 * 1000,
        },
      });
    } catch (error: unknown) {
      const code = (error as { code?: string }).code ?? "unknown";
      if (STALE_TOKEN_ERRORS.has(code)) {
        await deviceRef.delete();
        return;
      }
      // Log only the error code: never user IDs or payloads.
      logger.warn("FCM send failed", { code });
    }
  },
);
