import { HttpError } from "./env";
import type { Fields } from "./firestore";

/**
 * Pure authorization checks. A caller may only trigger a push for a document
 * they demonstrably wrote, so the relay cannot be used to ping arbitrary users:
 * Firestore rules already decide who may write those documents.
 */

/** @returns the UID to notify about a message that [callerId] sent. */
export function recipientForMessage(message: Fields | null, callerId: string): string {
  if (!message) throw new HttpError(404, "no_message");
  if (message["senderId"] !== callerId) throw new HttpError(403, "not_sender");
  const recipientId = message["recipientId"];
  if (!recipientId || recipientId === callerId) throw new HttpError(400, "bad_recipient");
  return recipientId;
}

/** A call older than this is no longer ringing, whatever its status says. */
export const CALL_RING_WINDOW_MS = 60_000;

/** @returns the UID to ring for a call that [callerId] placed. */
export function calleeForCall(call: Fields | null, callerId: string, nowMs: number): string {
  if (!call) throw new HttpError(404, "no_call");
  if (call["callerId"] !== callerId) throw new HttpError(403, "not_caller");
  if (call["status"] !== "ringing") throw new HttpError(409, "not_ringing");
  const createdAt = Date.parse(call["createdAt"] ?? "");
  if (!Number.isFinite(createdAt) || nowMs - createdAt > CALL_RING_WINDOW_MS) {
    throw new HttpError(409, "stale_call");
  }
  const calleeId = call["calleeId"];
  if (!calleeId || calleeId === callerId) throw new HttpError(400, "bad_callee");
  return calleeId;
}
