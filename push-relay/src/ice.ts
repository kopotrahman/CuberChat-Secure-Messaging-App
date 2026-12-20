import type { Env } from "./env";

export interface IceServer {
  urls: string[];
  username?: string;
  credential?: string;
}

/** Always offered: free public STUN. Enough for most home/office networks. */
const PUBLIC_STUN: IceServer[] = [
  { urls: ["stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"] },
  { urls: ["stun:stun.cloudflare.com:3478"] },
];

/** TURN credentials live for one day; the app fetches fresh ones per call. */
const TURN_TTL_SECONDS = 24 * 60 * 60;

/**
 * ICE servers for a call. With a Cloudflare Realtime TURN key configured,
 * adds short-lived TURN credentials so calls also connect behind strict NATs
 * (mobile carriers, corporate Wi-Fi). The TURN key itself never leaves the Worker.
 */
export async function iceServers(env: Env): Promise<IceServer[]> {
  if (!env.TURN_KEY_ID || !env.TURN_KEY_API_TOKEN) return PUBLIC_STUN;

  const response = await fetch(
    `https://rtc.live.cloudflare.com/v1/turn/keys/${env.TURN_KEY_ID}/credentials/generate-ice-servers`,
    {
      method: "POST",
      headers: {
        authorization: `Bearer ${env.TURN_KEY_API_TOKEN}`,
        "content-type": "application/json",
      },
      body: JSON.stringify({ ttl: TURN_TTL_SECONDS }),
    },
  );
  if (!response.ok) return PUBLIC_STUN;

  const body = (await response.json()) as { iceServers?: unknown };
  // The API returns either one server object or a list of them.
  const raw = Array.isArray(body.iceServers) ? body.iceServers : [body.iceServers];
  const turn = raw.flatMap((entry): IceServer[] => {
    const server = entry as { urls?: string | string[]; username?: string; credential?: string };
    if (!server?.urls) return [];
    const urls = Array.isArray(server.urls) ? server.urls : [server.urls];
    return [{ urls, username: server.username, credential: server.credential }];
  });
  return [...PUBLIC_STUN, ...turn];
}
