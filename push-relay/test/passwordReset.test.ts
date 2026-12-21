import { exportPKCS8, generateKeyPair } from "jose";
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import type { Env } from "../src/env";
import worker from "../src/index";
import { CODE_TTL_MS, MAX_ATTEMPTS, MAX_SENDS_PER_WINDOW, SEND_WINDOW_MS, generateCode, nextSend } from "../src/passwordReset";

const EMAIL = "alice@example.com";
const PASSWORD = "new-password-1";
let env: Env;

/** In-memory Google and Brevo: real endpoints, preconditions included. */
let docs: Map<string, { fields: Record<string, unknown>; updateTime: string }>;
let sentCodes: string[];
let passwords: Array<{ localId: string; password: string; validSince: string }>;
let version = 0;

const reply = (status: number, body: unknown) => new Response(JSON.stringify(body), { status });

async function fakeFetch(input: string | URL | Request, init?: RequestInit): Promise<Response> {
  const url = String(input);
  const body = typeof init?.body === "string" && init.body.startsWith("{") ? JSON.parse(init.body) : {};
  if (url.includes("oauth2")) return reply(200, { access_token: "t", expires_in: 3600 });
  if (url.endsWith("accounts:lookup")) return reply(200, body.email[0] === EMAIL ? { users: [{ localId: "uid1" }] } : {});
  if (url.endsWith("accounts:update")) {
    passwords.push(body);
    return reply(200, {});
  }
  if (url.includes("brevo")) {
    sentCodes.push(/\d{6}/.exec(body.textContent)![0]);
    return reply(201, {});
  }
  if (url.endsWith(":commit")) {
    const { update, currentDocument } = body.writes[0];
    const existing = docs.get(update.name);
    if (currentDocument.exists === false ? existing : existing?.updateTime !== currentDocument.updateTime) {
      return reply(400, { error: { status: "FAILED_PRECONDITION" } });
    }
    docs.set(update.name, { fields: update.fields, updateTime: `v${++version}` });
    return reply(200, {});
  }
  const doc = docs.get(url.replace("https://firestore.googleapis.com/v1/", ""));
  return doc ? reply(200, { name: url, ...doc }) : reply(404, {});
}

async function post(path: string, body: unknown, overrides: Partial<Env> = {}) {
  const pending: Promise<unknown>[] = [];
  const ctx = { waitUntil: (p: Promise<unknown>) => pending.push(p) } as unknown as ExecutionContext;
  const request = new Request(`https://relay/v1/password-reset/${path}`, { method: "POST", body: JSON.stringify(body) });
  const response = await worker.fetch(request, { ...env, ...overrides }, ctx);
  await Promise.all(pending);
  return { status: response.status, body: (await response.json()) as { error?: string } };
}

const request = (email = EMAIL) => post("request", { email });
const confirm = (code: string, newPassword = PASSWORD) => post("confirm", { email: EMAIL, code, newPassword });
const wrong = (code: string) => (code === "000000" ? "111111" : "000000");

beforeAll(async () => {
  const { privateKey } = await generateKeyPair("RS256", { extractable: true });
  env = {
    FIREBASE_PROJECT_ID: "p",
    GOOGLE_SERVICE_ACCOUNT_JSON: JSON.stringify({ client_email: "sa@p", private_key: await exportPKCS8(privateKey) }),
    BREVO_API_KEY: "k",
    RESET_EMAIL_FROM: "noreply@example.com",
  };
});

beforeEach(() => {
  docs = new Map();
  sentCodes = [];
  passwords = [];
  vi.useFakeTimers({ toFake: ["Date"], now: Date.parse("2026-12-22T12:00:00Z") });
  vi.stubGlobal("fetch", fakeFetch);
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe("password reset", () => {
  it("emails a code that sets the new password exactly once", async () => {
    expect((await request(" Alice@Example.com ")).status).toBe(202);
    expect((await confirm(sentCodes[0]!)).status).toBe(200);
    expect(passwords).toEqual([{ localId: "uid1", password: PASSWORD, validSince: String(Date.now() / 1000) }]);
    expect((await confirm(sentCodes[0]!)).body.error).toBe("invalid_code");
    expect(passwords).toHaveLength(1);
  });

  it("answers the same for unknown accounts, and sends nothing", async () => {
    expect(await request("nobody@example.com")).toEqual(await request());
    expect(sentCodes).toHaveLength(1);
  });

  it("never stores the code or the email", async () => {
    await request();
    const stored = JSON.stringify([...docs]);
    expect(stored).not.toContain(`"${sentCodes[0]}"`);
    expect(stored).not.toContain(EMAIL);
  });

  it("locks the code after too many wrong guesses", async () => {
    await request();
    for (let i = 0; i < MAX_ATTEMPTS; i++) expect((await confirm(wrong(sentCodes[0]!))).body.error).toBe("invalid_code");
    expect((await confirm(sentCodes[0]!)).body.error).toBe("invalid_code");
    expect(passwords).toHaveLength(0);
  });

  it("does not let parallel guesses bypass the counter", async () => {
    await request();
    const results = await Promise.all(Array.from({ length: 20 }, () => confirm(wrong(sentCodes[0]!))));
    const evaluated = results.filter((r) => r.body.error === "invalid_code").length;
    const [doc] = [...docs.values()];
    expect((doc!.fields["attempts"] as { stringValue: string }).stringValue).toBe(String(Math.min(evaluated, MAX_ATTEMPTS)));
    expect(results.some((r) => r.status === 429)).toBe(true);
  });

  it("rejects an expired code", async () => {
    await request();
    vi.setSystemTime(Date.now() + CODE_TTL_MS);
    expect((await confirm(sentCodes[0]!)).body.error).toBe("invalid_code");
  });

  it("a new code replaces the old one, after the cooldown", async () => {
    await request();
    await request();
    expect(sentCodes).toHaveLength(1);
    vi.setSystemTime(Date.now() + 61_000);
    await request();
    expect(sentCodes).toHaveLength(2);
    if (sentCodes[0] !== sentCodes[1]) expect((await confirm(sentCodes[0]!)).body.error).toBe("invalid_code");
    expect((await confirm(sentCodes[1]!)).status).toBe(200);
  });

  it("rejects a short password without using up the code", async () => {
    await request();
    expect((await confirm(sentCodes[0]!, "short")).body.error).toBe("weak_password");
    expect((await confirm(sentCodes[0]!)).status).toBe(200);
  });

  it("rejects bad input, IP floods and missing configuration", async () => {
    expect((await request("nope")).body.error).toBe("bad_email");
    expect((await post("request", { email: EMAIL }, { RESET_LIMITER: { limit: async () => ({ success: false }) } })).status).toBe(429);
    expect((await post("request", { email: EMAIL }, { BREVO_API_KEY: undefined })).status).toBe(503);
  });

  it("limits codes per day", () => {
    const now = Date.now();
    const at = (ms: number) => new Date(ms).toISOString();
    const full = { windowStart: at(now - 3_600_000), sentAt: at(now - 120_000), sends: String(MAX_SENDS_PER_WINDOW) };
    expect(nextSend(full, now)).toBeNull();
    expect(nextSend({ ...full, sends: "1" }, now)?.sends).toBe("2");
    expect(nextSend({ ...full, windowStart: at(now - SEND_WINDOW_MS) }, now)?.sends).toBe("1");
  });

  it("generates 6-digit codes", () => {
    for (let i = 0; i < 200; i++) expect(generateCode()).toMatch(/^\d{6}$/);
  });
});

describe("other endpoints", () => {
  it("still require a Firebase ID token", async () => {
    const ctx = {} as ExecutionContext;
    const response = await worker.fetch(new Request("https://relay/v1/ice-servers", { method: "POST" }), env, ctx);
    expect(response.status).toBe(401);
  });
});
