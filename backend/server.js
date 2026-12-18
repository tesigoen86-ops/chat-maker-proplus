import http from "node:http";

const API = "https://api.elevenlabs.io/v1";
const KEY = process.env.ELEVENLABS_API_KEY;
const APP_TOKEN = process.env.APP_TOKEN;
const PORT = Number(process.env.PORT || 8787);
const LIMIT = Number(process.env.RATE_LIMIT_PER_MIN || 30);

if (!KEY || !APP_TOKEN) {
  console.error("Faltan ELEVENLABS_API_KEY o APP_TOKEN en el entorno.");
  process.exit(1);
}

const hits = new Map();
function rateLimited(ip) {
  const now = Date.now();
  const arr = (hits.get(ip) || []).filter((t) => now - t < 60000);
  arr.push(now);
  hits.set(ip, arr);
  return arr.length > LIMIT;
}

function send(res, status, body, type = "application/json") {
  res.writeHead(status, { "Content-Type": type });
  res.end(type === "application/json" ? JSON.stringify(body) : body);
}

async function readJson(req) {
  let raw = "";
  for await (const c of req) {
    raw += c;
    if (raw.length > 100_000) throw new Error("payload_too_large");
  }
  return raw ? JSON.parse(raw) : {};
}

async function eleven(path, options = {}) {
  const r = await fetch(API + path, {
    ...options,
    headers: { "xi-api-key": KEY, "Content-Type": "application/json", ...(options.headers || {}) },
  });
  if (!r.ok) {
    console.error("ElevenLabs respondio", r.status, path);
    const map = { 401: "Clave de ElevenLabs invalida", 429: "Limite de ElevenLabs alcanzado", 422: "Parametros no validos" };
    const e = new Error(map[r.status] || "Error del servicio de voz");
    e.status = r.status === 401 ? 502 : r.status;
    throw e;
  }
  return r;
}

function ttsBody(p) {
  const s = p.settings || {};
  return JSON.stringify({
    text: String(p.text || "").slice(0, 2500),
    model_id: p.modelId || "eleven_multilingual_v2",
    voice_settings: {
      stability: s.stability ?? 0.5,
      similarity_boost: s.similarityBoost ?? 0.75,
      style: s.style ?? 0,
      use_speaker_boost: s.speakerBoost ?? true,
      speed: Math.min(1.2, Math.max(0.7, s.speed ?? 1.0)),
    },
  });
}

const server = http.createServer(async (req, res) => {
  try {
    const ip = req.socket.remoteAddress || "?";
    if (req.url === "/health") return send(res, 200, { ok: true });
    if (req.headers["x-app-token"] !== APP_TOKEN) return send(res, 401, { error: "No autorizado" });
    if (rateLimited(ip)) return send(res, 429, { error: "Demasiadas peticiones" });

    if (req.method === "GET" && req.url === "/voices") {
      const data = await (await eleven("/voices")).json();
      const voices = (data.voices || []).map((v) => ({
        id: v.voice_id, name: v.name, category: v.category, previewUrl: v.preview_url, labels: v.labels || {},
      }));
      return send(res, 200, { voices });
    }

    if (req.method === "POST" && req.url === "/tts") {
      const p = await readJson(req);
      if (!p.voiceId || !p.text) return send(res, 400, { error: "voiceId y text son obligatorios" });
      const r = await eleven(`/text-to-speech/${encodeURIComponent(p.voiceId)}?output_format=mp3_44100_128`, {
        method: "POST", body: ttsBody(p), headers: { Accept: "audio/mpeg" },
      });
      return send(res, 200, Buffer.from(await r.arrayBuffer()), "audio/mpeg");
    }

    if (req.method === "GET" && req.url === "/subscription") {
      const d = await (await eleven("/user/subscription")).json();
      return send(res, 200, { used: d.character_count, limit: d.character_limit });
    }

    send(res, 404, { error: "No encontrado" });
  } catch (e) {
    const status = e.status || (e.message === "payload_too_large" ? 413 : 500);
    send(res, status, { error: status === 500 ? "Error interno" : e.message });
  }
});

server.listen(PORT, () => console.log(`Backend escuchando en :${PORT}`));
