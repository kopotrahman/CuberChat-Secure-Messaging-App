import { describe, expect, it } from "vitest";
import { CALL_RING_WINDOW_MS, calleeForCall, recipientForMessage } from "../src/authorize";
import { HttpError } from "../src/env";
import { decodeFields, isSafeId } from "../src/firestore";

function codeOf(fn: () => unknown): string | undefined {
  try {
    fn();
  } catch (error) {
    return error instanceof HttpError ? error.code : "other";
  }
  return undefined;
}

describe("recipientForMessage", () => {
  const message = { senderId: "alice", recipientId: "bob" };

  it("returns the recipient when the caller is the sender", () => {
    expect(recipientForMessage(message, "alice")).toBe("bob");
  });

  it("rejects anyone else, so the relay cannot ping arbitrary users", () => {
    expect(codeOf(() => recipientForMessage(message, "mallory"))).toBe("not_sender");
    expect(codeOf(() => recipientForMessage(message, "bob"))).toBe("not_sender");
  });

  it("rejects missing documents and self-addressed messages", () => {
    expect(codeOf(() => recipientForMessage(null, "alice"))).toBe("no_message");
    expect(codeOf(() => recipientForMessage({ senderId: "alice", recipientId: "alice" }, "alice"))).toBe("bad_recipient");
  });
});

describe("calleeForCall", () => {
  const now = Date.parse("2026-12-19T12:00:00Z");
  const call = { callerId: "alice", calleeId: "bob", status: "ringing", createdAt: "2026-12-19T11:59:50Z" };

  it("returns the callee for a fresh ringing call placed by the caller", () => {
    expect(calleeForCall(call, "alice", now)).toBe("bob");
  });

  it("rejects other callers, finished calls and stale calls", () => {
    expect(codeOf(() => calleeForCall(call, "bob", now))).toBe("not_caller");
    expect(codeOf(() => calleeForCall({ ...call, status: "ended" }, "alice", now))).toBe("not_ringing");
    expect(codeOf(() => calleeForCall(call, "alice", now + CALL_RING_WINDOW_MS))).toBe("stale_call");
    expect(codeOf(() => calleeForCall({ ...call, createdAt: "garbage" }, "alice", now))).toBe("stale_call");
  });
});

describe("firestore helpers", () => {
  it("accepts only plain document IDs, never path segments", () => {
    expect(isSafeId("a1B2_c3-d4")).toBe(true);
    expect(isSafeId("uidA_uidB")).toBe(true);
    expect(isSafeId("../users/x")).toBe(false);
    expect(isSafeId("a/b")).toBe(false);
    expect(isSafeId("")).toBe(false);
    expect(isSafeId(42)).toBe(false);
  });

  it("decodes string and timestamp fields", () => {
    const fields = decodeFields({
      name: "x",
      fields: {
        senderId: { stringValue: "alice" },
        createdAt: { timestampValue: "2026-12-19T11:59:50Z" },
      },
    });
    expect(fields).toEqual({ senderId: "alice", createdAt: "2026-12-19T11:59:50Z" });
  });
});
