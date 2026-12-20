# CuberChat push relay

A Cloudflare Worker (free plan) that does what a Cloud Function would, so the
Firebase project can stay on the free **Spark** plan. Deployment steps are in
the main [README](../README.md#deploy-the-push-relay-free).

| Endpoint | Body | What it does |
|---|---|---|
| `POST /v1/notify/message` | `{ conversationId, messageId }` | Checks the caller sent that message, then sends the recipient a data-only `new_message` push |
| `POST /v1/notify/call` | `{ callId }` | Checks the caller placed that call and it is still ringing (< 60 s), then sends the callee a data-only `incoming_call` push |
| `POST /v1/ice-servers` | `{}` | Public STUN servers, plus short-lived Cloudflare TURN credentials if configured |
| cron (every 15 min) | | Deletes `messages`, `calls` and `candidates` whose `expireAt` has passed (replaces the Firestore TTL policy) |

Every request needs `Authorization: Bearer <Firebase ID token>`. The relay
only reads routing fields (sender, recipient, status, timestamps) and never
sees message or call content, which is end-to-end encrypted. It logs error
codes only.

## Secrets

| Name | Required | Value |
|---|---|---|
| `GOOGLE_SERVICE_ACCOUNT_JSON` | yes | The service-account key JSON (Firebase console → Project settings → Service accounts) |
| `TURN_KEY_ID`, `TURN_KEY_API_TOKEN` | no | A Cloudflare Realtime TURN key |

`FIREBASE_PROJECT_ID` is a plain variable in `wrangler.toml`.

## Develop

```bash
npm install
npm run typecheck
npm test            # authorization rules
npx wrangler dev    # local server; put secrets in .dev.vars (git-ignored)
```
