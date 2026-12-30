import "dotenv/config";
import cors from "cors";
import crypto from "crypto";
import express from "express";
import fs from "fs";
import http from "http";
import path from "path";
import pino from "pino";
import QRCode from "qrcode";
import { WebSocketServer } from "ws";
import makeWASocket, {
  Browsers,
  DisconnectReason,
  fetchLatestBaileysVersion,
  fetchLatestWaWebVersion,
  useMultiFileAuthState,
} from "@whiskeysockets/baileys";

const PORT = Number(process.env.PORT || 3000);
const BRIDGE_API_KEY = (process.env.BRIDGE_API_KEY || "").trim();
const AUTH_DIR = path.resolve(process.env.AUTH_DIR || "./auth_info");
const STORE_FILE = path.resolve(process.env.STORE_FILE || "./bridge-store.json");
const ALLOWED_ORIGINS = (process.env.ALLOWED_ORIGINS || "*").trim();

const logger = pino({ level: "silent" });
const app = express();
app.use(express.json({ limit: "2mb" }));
app.use(
  cors({
    origin: ALLOWED_ORIGINS === "*" ? true : ALLOWED_ORIGINS.split(",").map((s) => s.trim()),
  }),
);

let sock = null;
let connectionState = "disconnected";
let qrRaw = "";
let qrDataUrl = "";
let pairingCode = "";
let lastError = "";
let connectedUser = null;
let reconnectTimer = null;
let startingSocket = false;
let socketReadyWaiters = [];

const store = {
  chats: new Map(),
  messages: new Map(),
  statuses: new Map(),
  channels: new Map(),
  calls: [],
  contacts: new Map(),
  typing: new Map(),
};

function loadStore() {
  try {
    if (!fs.existsSync(STORE_FILE)) return;
    const raw = JSON.parse(fs.readFileSync(STORE_FILE, "utf8"));
    for (const item of raw.chats || []) store.chats.set(item.jid, item);
    for (const [jid, list] of Object.entries(raw.messages || {})) store.messages.set(jid, list);
    for (const item of raw.statuses || []) store.statuses.set(item.id, item);
    for (const item of raw.channels || []) store.channels.set(item.jid, item);
    for (const item of raw.contacts || []) store.contacts.set(item.id, item);
    if (Array.isArray(raw.calls)) store.calls = raw.calls.slice(0, 200);
  } catch {
  }
}

let saveTimer = null;
function scheduleSave() {
  if (saveTimer) return;
  saveTimer = setTimeout(() => {
    saveTimer = null;
    try {
      const messagesObj = {};
      for (const [jid, list] of store.messages.entries()) {
        messagesObj[jid] = list.slice(-150);
      }
      const payload = {
        chats: Array.from(store.chats.values()),
        messages: messagesObj,
        statuses: Array.from(store.statuses.values()).slice(0, 120),
        channels: Array.from(store.channels.values()),
        contacts: Array.from(store.contacts.values()),
        calls: store.calls.slice(0, 200),
      };
      fs.writeFileSync(STORE_FILE, JSON.stringify(payload));
    } catch {
    }
  }, 600);
}

loadStore();

function safeCompare(a, b) {
  const bufA = Buffer.from(a);
  const bufB = Buffer.from(b);
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

function isAuthorizedHeader(authHeader, queryToken) {
  if (!BRIDGE_API_KEY) return true;
  const headerToken = typeof authHeader === "string" && authHeader.startsWith("Bearer ")
    ? authHeader.slice(7).trim()
    : "";
  const candidate = headerToken || (typeof queryToken === "string" ? queryToken.trim() : "");
  if (!candidate) return false;
  return safeCompare(candidate, BRIDGE_API_KEY);
}

function requireAuth(req, res, next) {
  if (!isAuthorizedHeader(req.headers.authorization, req.query.token)) {
    return res.status(401).json({ error: "Unauthorized" });
  }
  next();
}

function serverStatusPayload() {
  return {
    state: connectionState,
    qrRaw,
    qrDataUrl,
    pairingCode,
    lastError,
    user: connectedUser,
    chatsCount: store.chats.size,
    statusesCount: store.statuses.size,
    channelsCount: store.channels.size,
    callsCount: store.calls.length,
  };
}

const server = http.createServer(app);
const wss = new WebSocketServer({ server, path: "/ws" });

wss.on("connection", (ws, req) => {
  const url = new URL(req.url || "/ws", `http://localhost:${PORT}`);
  if (!isAuthorizedHeader(req.headers.authorization, url.searchParams.get("token"))) {
    ws.close(1008, "Unauthorized");
    return;
  }
  ws.send(JSON.stringify({ type: "status", data: serverStatusPayload() }));
});

function broadcast(type, data) {
  const packet = JSON.stringify({ type, data });
  for (const client of wss.clients) {
    if (client.readyState === 1) {
      client.send(packet);
    }
  }
}

function toTimestampMs(value) {
  if (!value) return Date.now();
  if (typeof value === "number") return value > 1e12 ? value : value * 1000;
  if (typeof value === "object" && typeof value.toNumber === "function") {
    const n = value.toNumber();
    return n > 1e12 ? n : n * 1000;
  }
  const n = Number(value);
  if (!Number.isFinite(n)) return Date.now();
  return n > 1e12 ? n : n * 1000;
}

function displayNameForJid(jid, fallbackName = "") {
  const contact = store.contacts.get(jid);
  const chat = store.chats.get(jid);
  const rawPhone = String(jid || "").split("@")[0].split(":")[0];
  return (
    contact?.name ||
    contact?.notify ||
    chat?.name ||
    fallbackName ||
    rawPhone ||
    "Contact"
  );
}

function extractMessageText(message) {
  if (!message) return { text: "", mediaType: "text" };
  const inner =
    message.ephemeralMessage?.message ||
    message.viewOnceMessage?.message ||
    message.viewOnceMessageV2?.message ||
    message;

  if (inner.conversation) return { text: inner.conversation, mediaType: "text" };
  if (inner.extendedTextMessage?.text) {
    return { text: inner.extendedTextMessage.text, mediaType: "text" };
  }
  if (inner.imageMessage) {
    return { text: inner.imageMessage.caption || "Photo", mediaType: "image" };
  }
  if (inner.videoMessage) {
    return { text: inner.videoMessage.caption || "Video", mediaType: "video" };
  }
  if (inner.audioMessage) {
    return { text: inner.audioMessage.ptt ? "Voice message" : "Audio", mediaType: "audio" };
  }
  if (inner.documentMessage) {
    return { text: inner.documentMessage.fileName || "Document", mediaType: "document" };
  }
  if (inner.stickerMessage) return { text: "Sticker", mediaType: "sticker" };
  if (inner.locationMessage) return { text: "Location", mediaType: "location" };
  if (inner.contactMessage) return { text: inner.contactMessage.displayName || "Contact", mediaType: "contact" };
  if (inner.reactionMessage?.text) return { text: inner.reactionMessage.text, mediaType: "reaction" };
  return { text: "", mediaType: "unknown" };
}

function extractContextReply(message) {
  const inner =
    message?.ephemeralMessage?.message ||
    message?.viewOnceMessage?.message ||
    message?.extendedTextMessage ||
    message;
  const ctx =
    inner?.contextInfo ||
    message?.extendedTextMessage?.contextInfo ||
    message?.imageMessage?.contextInfo ||
    message?.videoMessage?.contextInfo;
  if (!ctx?.stanzaId) return { replyToId: null, replyToText: null, replyToSender: null };
  const quoted = extractMessageText(ctx.quotedMessage);
  return {
    replyToId: ctx.stanzaId,
    replyToText: quoted.text || null,
    replyToSender: ctx.participant ? displayNameForJid(ctx.participant) : null,
  };
}

function normalizePhoneToJid(phoneRaw) {
  const digits = String(phoneRaw || "").replace(/[^\d]/g, "");
  if (digits.length < 7 || digits.length > 15) return null;
  return `${digits}@s.whatsapp.net`;
}

function recordMessage(msg) {
  const key = msg.key || {};
  const jid = key.remoteJid || "";
  if (!jid || jid === "status@broadcast" && !msg.message) return null;
  if (msg.message?.reactionMessage) {
    const reactKey = msg.message.reactionMessage.key;
    const emoji = msg.message.reactionMessage.text || "";
    const targetJid = reactKey?.remoteJid || jid;
    const targetId = reactKey?.id;
    const actor = key.fromMe ? (connectedUser?.id || "me") : (key.participant || jid);
    if (targetId && store.messages.has(targetJid)) {
      const list = store.messages.get(targetJid);
      const found = list.find((m) => m.id === targetId);
      if (found) {
        found.reactions = found.reactions || {};
        if (emoji) found.reactions[actor] = emoji;
        else delete found.reactions[actor];
        scheduleSave();
        broadcast("message_update", found);
      }
    }
    return null;
  }

  const parsed = extractMessageText(msg.message);
  if (!parsed.text && parsed.mediaType === "unknown") return null;

  const timestamp = toTimestampMs(msg.messageTimestamp);
  const senderJid = key.fromMe ? (connectedUser?.id || "me") : (key.participant || jid);
  const senderName = key.fromMe ? "You" : (msg.pushName || displayNameForJid(senderJid));

  if (jid === "status@broadcast") {
    const id = key.id || `${senderJid}_${timestamp}`;
    const bgInt = msg.message?.extendedTextMessage?.backgroundArgb;
    const statusItem = {
      id,
      senderJid,
      senderName,
      text: parsed.text,
      mediaType: parsed.mediaType,
      backgroundColor: typeof bgInt === "number" ? `#${(bgInt >>> 0).toString(16).padStart(8, "0").slice(2)}` : "#006874",
      timestamp,
      fromMe: Boolean(key.fromMe),
    };
    store.statuses.set(id, statusItem);
    scheduleSave();
    broadcast("status_item", statusItem);
    return statusItem;
  }

  if (jid.endsWith("@newsletter")) {
    const existing = store.channels.get(jid) || {
      jid,
      name: displayNameForJid(jid, msg.pushName || "Channel"),
      description: "",
      subscribers: 0,
      following: true,
      lastPost: "",
      lastPostAt: 0,
      avatarUrl: null,
    };
    existing.lastPost = parsed.text;
    existing.lastPostAt = Math.max(existing.lastPostAt || 0, timestamp);
    store.channels.set(jid, existing);
    scheduleSave();
    broadcast("channel_update", existing);
    return null;
  }

  const reply = extractContextReply(msg.message);
  const normalized = {
    id: key.id || `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`,
    jid,
    fromMe: Boolean(key.fromMe),
    senderId: senderJid,
    senderName,
    text: parsed.text,
    mediaType: parsed.mediaType,
    timestamp,
    status: key.fromMe ? "sent" : "delivered",
    replyToId: reply.replyToId,
    replyToText: reply.replyToText,
    replyToSender: reply.replyToSender,
    reactions: {},
  };

  const list = store.messages.get(jid) || [];
  if (!list.some((m) => m.id === normalized.id)) {
    list.push(normalized);
    list.sort((a, b) => a.timestamp - b.timestamp);
    store.messages.set(jid, list.slice(-150));
  }

  const existingChat = store.chats.get(jid) || {
    jid,
    name: displayNameForJid(jid, msg.pushName),
    phone: jid.split("@")[0].split(":")[0],
    isGroup: jid.endsWith("@g.us"),
    unreadCount: 0,
    lastMessage: "",
    lastSenderName: "",
    lastFromMe: false,
    lastMessageAt: 0,
    pinned: false,
    archived: false,
    muted: false,
    avatarUrl: null,
  };
  if (timestamp >= (existingChat.lastMessageAt || 0)) {
    existingChat.lastMessage = parsed.text;
    existingChat.lastSenderName = senderName;
    existingChat.lastFromMe = Boolean(key.fromMe);
    existingChat.lastMessageAt = timestamp;
  }
  if (!key.fromMe && msg.pushName && !existingChat.isGroup) {
    existingChat.name = store.contacts.get(jid)?.name || msg.pushName;
  }
  store.chats.set(jid, existingChat);
  scheduleSave();
  broadcast("message", normalized);
  broadcast("chat_update", existingChat);
  return normalized;
}

function resolveSocketReadyWaiters(err = null) {
  const waiters = socketReadyWaiters.splice(0, socketReadyWaiters.length);
  for (const w of waiters) {
    if (err) w.reject(err);
    else w.resolve();
  }
}

function waitForSocketReady(timeoutMs = 15000) {
  if (qrRaw || connectionState === "qr" || connectionState === "pairing_code") {
    return Promise.resolve();
  }
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => {
      socketReadyWaiters = socketReadyWaiters.filter((w) => w !== entry);
      reject(new Error("Timed out waiting for WhatsApp handshake."));
    }, timeoutMs);
    const entry = {
      resolve: () => {
        clearTimeout(timer);
        resolve();
      },
      reject: (err) => {
        clearTimeout(timer);
        reject(err);
      },
    };
    socketReadyWaiters.push(entry);
  });
}

async function resolveWaVersion() {
  try {
    if (typeof fetchLatestWaWebVersion === "function") {
      const live = await fetchLatestWaWebVersion({});
      if (Array.isArray(live?.version) && live.version.length === 3) {
        return { version: live.version, source: "wa-web" };
      }
    }
  } catch (err) {
    console.warn("fetchLatestWaWebVersion failed, falling back:", err?.message || err);
  }
  const fallback = await fetchLatestBaileysVersion();
  return { version: fallback.version, source: "baileys" };
}

function closeCurrentSocket() {
  if (!sock) return;
  try {
    sock.ev.removeAllListeners();
    sock.end(new Error("Socket reset"));
  } catch {
  }
  sock = null;
}

async function startSocket({ resetAuth = false } = {}) {
  if (startingSocket) return;
  startingSocket = true;
  clearTimeout(reconnectTimer);

  try {
    closeCurrentSocket();
    if (resetAuth) {
      qrRaw = "";
      qrDataUrl = "";
      pairingCode = "";
      connectedUser = null;
      try {
        fs.rmSync(AUTH_DIR, { recursive: true, force: true });
      } catch {
      }
    }
    fs.mkdirSync(AUTH_DIR, { recursive: true });
    const { state, saveCreds } = await useMultiFileAuthState(AUTH_DIR);
    const { version, source } = await resolveWaVersion();
    console.log(`Starting WhatsApp socket with WA v${version.join(".")} (${source})`);

    connectionState = "connecting";
    lastError = "";
    broadcast("status", serverStatusPayload());

    sock = makeWASocket({
      version,
      auth: state,
      logger,
      printQRInTerminal: false,
      markOnlineOnConnect: false,
      syncFullHistory: false,
      browser: Browsers.ubuntu("Chrome"),
    });

    sock.ev.on("creds.update", saveCreds);

    sock.ev.on("connection.update", async (update) => {
      const { connection, lastDisconnect, qr } = update;
      if (qr) {
        qrRaw = qr;
        try {
          qrDataUrl = await QRCode.toDataURL(qr, { width: 320, margin: 2 });
        } catch {
          qrDataUrl = "";
        }
        if (connectionState !== "pairing_code") {
          connectionState = "qr";
        }
        resolveSocketReadyWaiters();
        broadcast("status", serverStatusPayload());
      }

      if (connection === "open") {
        connectionState = "connected";
        qrRaw = "";
        qrDataUrl = "";
        pairingCode = "";
        lastError = "";
        const rawId = sock.user?.id || "";
        connectedUser = {
          id: rawId,
          name: sock.user?.name || "WhatsApp User",
          phone: rawId.split(":")[0].split("@")[0],
        };
        console.log(`WhatsApp connected as ${connectedUser.phone}`);
        resolveSocketReadyWaiters();
        broadcast("status", serverStatusPayload());
      }

      if (connection === "close") {
        const statusCode = lastDisconnect?.error?.output?.statusCode;
        const message = lastDisconnect?.error?.message || "Connection closed.";
        const shouldReconnect = statusCode !== DisconnectReason.loggedOut;
        console.warn(`WhatsApp connection closed (code=${statusCode || "unknown"}): ${message}`);
        connectionState = "disconnected";
        connectedUser = null;
        if (!shouldReconnect) {
          qrRaw = "";
          qrDataUrl = "";
          pairingCode = "";
          lastError = "Logged out from WhatsApp.";
          resolveSocketReadyWaiters(new Error(lastError));
          try {
            fs.rmSync(AUTH_DIR, { recursive: true, force: true });
          } catch {
          }
        } else {
          const isRestart = statusCode === DisconnectReason.restartRequired;
          lastError = isRestart ? "Restarting session..." : `${message} Reconnecting...`;
          const delayMs = isRestart ? 500 : 3500;
          if (!isRestart) {
            resolveSocketReadyWaiters(new Error(message));
          }
          reconnectTimer = setTimeout(() => {
            startSocket();
          }, delayMs);
        }
        broadcast("status", serverStatusPayload());
      }
    });

    sock.ev.on("contacts.upsert", (contacts) => {
      for (const c of contacts) {
        if (!c?.id) continue;
        const prev = store.contacts.get(c.id) || {};
        store.contacts.set(c.id, { ...prev, ...c });
        if (store.chats.has(c.id)) {
          const chat = store.chats.get(c.id);
          chat.name = c.name || c.notify || chat.name;
          store.chats.set(c.id, chat);
        }
      }
      scheduleSave();
    });

    sock.ev.on("chats.upsert", (chats) => {
      for (const ch of chats) {
        const jid = ch?.id;
        if (!jid || jid === "status@broadcast") continue;
        if (jid.endsWith("@newsletter")) {
          const prev = store.channels.get(jid) || {
            jid,
            name: ch.name || "Channel",
            description: ch.description || "",
            subscribers: Number(ch.subscribers || 0),
            following: true,
            lastPost: "",
            lastPostAt: toTimestampMs(ch.conversationTimestamp),
            avatarUrl: null,
          };
          prev.name = ch.name || prev.name;
          store.channels.set(jid, prev);
          continue;
        }
        const prev = store.chats.get(jid) || {
          jid,
          name: displayNameForJid(jid, ch.name),
          phone: jid.split("@")[0].split(":")[0],
          isGroup: jid.endsWith("@g.us"),
          unreadCount: 0,
          lastMessage: "",
          lastSenderName: "",
          lastFromMe: false,
          lastMessageAt: 0,
          pinned: false,
          archived: false,
          muted: false,
          avatarUrl: null,
        };
        prev.name = ch.name || prev.name;
        prev.unreadCount = typeof ch.unreadCount === "number" ? Math.max(0, ch.unreadCount) : prev.unreadCount;
        prev.archived = Boolean(ch.archived ?? prev.archived);
        prev.pinned = Boolean(ch.pinned || prev.pinned);
        prev.muted = Boolean((ch.muteEndTime && ch.muteEndTime > Date.now() / 1000) || prev.muted);
        if (ch.conversationTimestamp) {
          prev.lastMessageAt = Math.max(prev.lastMessageAt, toTimestampMs(ch.conversationTimestamp));
        }
        store.chats.set(jid, prev);
      }
      scheduleSave();
      broadcast("chats_synced", Array.from(store.chats.values()));
    });

    sock.ev.on("messaging-history.set", ({ chats, contacts, messages }) => {
      for (const c of contacts || []) {
        if (c?.id) store.contacts.set(c.id, c);
      }
      for (const ch of chats || []) {
        const jid = ch?.id;
        if (!jid || jid === "status@broadcast") continue;
        if (jid.endsWith("@newsletter")) {
          store.channels.set(jid, {
            jid,
            name: ch.name || "Channel",
            description: ch.description || "",
            subscribers: Number(ch.subscribers || 0),
            following: true,
            lastPost: "",
            lastPostAt: toTimestampMs(ch.conversationTimestamp),
            avatarUrl: null,
          });
          continue;
        }
        store.chats.set(jid, {
          jid,
          name: displayNameForJid(jid, ch.name),
          phone: jid.split("@")[0].split(":")[0],
          isGroup: jid.endsWith("@g.us"),
          unreadCount: Math.max(0, Number(ch.unreadCount || 0)),
          lastMessage: "",
          lastSenderName: "",
          lastFromMe: false,
          lastMessageAt: toTimestampMs(ch.conversationTimestamp),
          pinned: Boolean(ch.pinned),
          archived: Boolean(ch.archived),
          muted: Boolean(ch.muteEndTime && ch.muteEndTime > Date.now() / 1000),
          avatarUrl: null,
        });
      }
      for (const m of messages || []) {
        recordMessage(m);
      }
      scheduleSave();
      broadcast("chats_synced", Array.from(store.chats.values()));
    });

    sock.ev.on("messages.upsert", ({ messages, type }) => {
      for (const m of messages || []) {
        const saved = recordMessage(m);
        if (saved && type === "notify" && !m.key?.fromMe && m.key?.remoteJid && m.key.remoteJid !== "status@broadcast" && !m.key.remoteJid.endsWith("@newsletter")) {
          const chat = store.chats.get(m.key.remoteJid);
          if (chat) {
            chat.unreadCount = (chat.unreadCount || 0) + 1;
            store.chats.set(chat.jid, chat);
            broadcast("chat_update", chat);
          }
        }
      }
    });

    sock.ev.on("messages.update", (updates) => {
      for (const item of updates || []) {
        const jid = item.key?.remoteJid;
        const id = item.key?.id;
        if (!jid || !id || !store.messages.has(jid)) continue;
        const list = store.messages.get(jid);
        const found = list.find((m) => m.id === id);
        if (!found) continue;
        if (item.update?.status === 3) found.status = "delivered";
        if (item.update?.status >= 4) found.status = "read";
        scheduleSave();
        broadcast("message_update", found);
      }
    });

    sock.ev.on("presence.update", ({ id, presences }) => {
      const anyTyping = Object.values(presences || {}).some(
        (p) => p?.lastKnownPresence === "composing" || p?.lastKnownPresence === "recording",
      );
      if (anyTyping) store.typing.set(id, Date.now());
      else store.typing.delete(id);
      broadcast("typing", { jid: id, typing: anyTyping });
    });

    sock.ev.on("call", (calls) => {
      for (const call of calls || []) {
        const id = call.id || `${call.from}_${Date.now()}`;
        const existingIdx = store.calls.findIndex((c) => c.id === id);
        const entry = {
          id,
          jid: call.from || call.chatId || "",
          name: displayNameForJid(call.from || call.chatId || ""),
          phone: String(call.from || "").split("@")[0].split(":")[0],
          isVideo: Boolean(call.isVideo),
          direction: call.from === connectedUser?.id ? "outgoing" : "incoming",
          status: call.status === "reject" || call.status === "timeout" ? "missed" : (call.status || "offer"),
          timestamp: toTimestampMs(call.date),
          isGroup: Boolean(call.isGroup),
        };
        if (existingIdx >= 0) store.calls[existingIdx] = entry;
        else store.calls.unshift(entry);
        store.calls = store.calls.slice(0, 200);
        scheduleSave();
        broadcast("call", entry);
      }
    });
  } catch (err) {
    connectionState = "disconnected";
    lastError = err?.message || "Failed to initialize WhatsApp socket.";
    console.error("Failed to initialize WhatsApp socket:", lastError);
    resolveSocketReadyWaiters(err);
    broadcast("status", serverStatusPayload());
  } finally {
    startingSocket = false;
  }
}

app.get("/health", (_req, res) => {
  res.json({ ok: true, state: connectionState });
});

app.get("/api/status", requireAuth, (_req, res) => {
  res.json(serverStatusPayload());
});

app.post("/api/pair/qr", requireAuth, async (_req, res) => {
  pairingCode = "";
  if (sock && connectionState === "connected") {
    return res.json(serverStatusPayload());
  }
  await startSocket({ resetAuth: true });
  try {
    await waitForSocketReady(12000);
  } catch {
  }
  res.json(serverStatusPayload());
});

app.post("/api/pair/code", requireAuth, async (req, res) => {
  const digits = String(req.body?.phoneNumber || "").replace(/[^\d]/g, "");
  if (digits.startsWith("0")) {
    return res.status(400).json({ error: "Include country code without leading 0 (example: 6281234567890)." });
  }
  if (digits.length < 8 || digits.length > 15) {
    return res.status(400).json({ error: "Provide a valid phone number with country code." });
  }
  if (sock && connectionState === "connected") {
    return res.json(serverStatusPayload());
  }
  try {
    await startSocket({ resetAuth: true });
    await waitForSocketReady(15000);
    if (!sock) return res.status(503).json({ error: "Socket unavailable." });
    if (sock.authState?.creds?.registered) {
      return res.json(serverStatusPayload());
    }
    const code = await sock.requestPairingCode(digits);
    pairingCode = code;
    connectionState = "pairing_code";
    console.log(`Pairing code generated for ${digits}`);
    broadcast("status", serverStatusPayload());
    res.json(serverStatusPayload());
  } catch (err) {
    console.error("Failed to request pairing code:", err?.message || err);
    res.status(500).json({ error: err?.message || "Failed to request pairing code." });
  }
});

app.post("/api/session/logout", requireAuth, async (_req, res) => {
  clearTimeout(reconnectTimer);
  try {
    if (sock) await sock.logout();
  } catch {
  }
  sock = null;
  connectionState = "disconnected";
  connectedUser = null;
  qrRaw = "";
  qrDataUrl = "";
  pairingCode = "";
  store.chats.clear();
  store.messages.clear();
  store.statuses.clear();
  store.channels.clear();
  store.calls = [];
  store.typing.clear();
  try {
    fs.rmSync(AUTH_DIR, { recursive: true, force: true });
    if (fs.existsSync(STORE_FILE)) fs.unlinkSync(STORE_FILE);
  } catch {
  }
  broadcast("status", serverStatusPayload());
  res.json({ ok: true });
});

app.get("/api/chats", requireAuth, (_req, res) => {
  const now = Date.now();
  const list = Array.from(store.chats.values())
    .map((chat) => ({
      ...chat,
      typing: now - (store.typing.get(chat.jid) || 0) < 12000,
    }))
    .sort((a, b) => {
      if (Boolean(a.pinned) !== Boolean(b.pinned)) return a.pinned ? -1 : 1;
      return (b.lastMessageAt || 0) - (a.lastMessageAt || 0);
    });
  res.json({ chats: list });
});

app.post("/api/chats/start", requireAuth, (req, res) => {
  const jid = normalizePhoneToJid(req.body?.phoneNumber);
  if (!jid) return res.status(400).json({ error: "Invalid phone number." });
  const existing = store.chats.get(jid) || {
    jid,
    name: displayNameForJid(jid),
    phone: jid.split("@")[0],
    isGroup: false,
    unreadCount: 0,
    lastMessage: "",
    lastSenderName: "",
    lastFromMe: false,
    lastMessageAt: Date.now(),
    pinned: false,
    archived: false,
    muted: false,
    avatarUrl: null,
  };
  store.chats.set(jid, existing);
  scheduleSave();
  res.json({ chat: existing });
});

app.get("/api/chats/:jid/messages", requireAuth, (req, res) => {
  const jid = decodeURIComponent(req.params.jid);
  const limit = Math.min(Math.max(Number(req.query.limit || 100), 1), 200);
  const list = (store.messages.get(jid) || []).slice(-limit);
  res.json({ messages: list });
});

app.post("/api/chats/:jid/messages", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const jid = decodeURIComponent(req.params.jid);
  const text = String(req.body?.text || "").trim().slice(0, 4000);
  const replyToId = req.body?.replyToId ? String(req.body.replyToId) : null;
  if (!text) return res.status(400).json({ error: "Message text cannot be empty." });

  try {
    let options = {};
    if (replyToId) {
      const target = (store.messages.get(jid) || []).find((m) => m.id === replyToId);
      if (target) {
        options = {
          quoted: {
            key: { remoteJid: jid, id: target.id, fromMe: target.fromMe },
            message: { conversation: target.text },
          },
        };
      }
    }
    const sent = await sock.sendMessage(jid, { text }, options);
    const saved = recordMessage(sent);
    res.json({ ok: true, message: saved });
  } catch (err) {
    res.status(500).json({ error: err?.message || "Failed to send message." });
  }
});

app.post("/api/chats/:jid/read", requireAuth, async (req, res) => {
  const jid = decodeURIComponent(req.params.jid);
  const chat = store.chats.get(jid);
  if (chat) {
    chat.unreadCount = 0;
    store.chats.set(jid, chat);
    scheduleSave();
    broadcast("chat_update", chat);
  }
  if (sock && connectionState === "connected") {
    const unreadKeys = (store.messages.get(jid) || [])
      .filter((m) => !m.fromMe)
      .slice(-10)
      .map((m) => ({ remoteJid: jid, id: m.id, fromMe: false }));
    if (unreadKeys.length > 0) {
      try {
        await sock.readMessages(unreadKeys);
      } catch {
      }
    }
  }
  res.json({ ok: true });
});

app.post("/api/chats/:jid/typing", requireAuth, async (req, res) => {
  const jid = decodeURIComponent(req.params.jid);
  if (sock && connectionState === "connected") {
    try {
      await sock.sendPresenceUpdate(req.body?.typing ? "composing" : "paused", jid);
    } catch {
    }
  }
  res.json({ ok: true });
});

app.patch("/api/chats/:jid", requireAuth, async (req, res) => {
  const jid = decodeURIComponent(req.params.jid);
  const chat = store.chats.get(jid);
  if (!chat) return res.status(404).json({ error: "Chat not found." });
  if (typeof req.body?.pinned === "boolean") chat.pinned = req.body.pinned;
  if (typeof req.body?.archived === "boolean") chat.archived = req.body.archived;
  if (typeof req.body?.muted === "boolean") chat.muted = req.body.muted;
  store.chats.set(jid, chat);
  if (sock && connectionState === "connected") {
    try {
      if (typeof req.body?.pinned === "boolean") await sock.chatModify({ pin: req.body.pinned }, jid);
      if (typeof req.body?.archived === "boolean") await sock.chatModify({ archive: req.body.archived, lastMessages: [] }, jid);
      if (typeof req.body?.muted === "boolean") {
        await sock.chatModify({ mute: req.body.muted ? Date.now() + 365 * 86400 * 1000 : null }, jid);
      }
    } catch {
    }
  }
  scheduleSave();
  broadcast("chat_update", chat);
  res.json({ chat });
});

app.post("/api/messages/:id/react", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const messageId = decodeURIComponent(req.params.id);
  const jid = String(req.body?.jid || "");
  const emoji = String(req.body?.emoji || "").slice(0, 16);
  const list = store.messages.get(jid) || [];
  const target = list.find((m) => m.id === messageId);
  if (!target) return res.status(404).json({ error: "Message not found." });

  try {
    await sock.sendMessage(jid, {
      react: {
        text: emoji,
        key: { remoteJid: jid, id: target.id, fromMe: target.fromMe },
      },
    });
    const actor = connectedUser?.id || "me";
    target.reactions = target.reactions || {};
    if (emoji) target.reactions[actor] = emoji;
    else delete target.reactions[actor];
    scheduleSave();
    broadcast("message_update", target);
    res.json({ ok: true });
  } catch (err) {
    res.status(500).json({ error: err?.message || "Failed to react." });
  }
});

app.delete("/api/messages/:id", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const messageId = decodeURIComponent(req.params.id);
  const jid = String(req.query?.jid || req.body?.jid || "");
  const list = store.messages.get(jid) || [];
  const idx = list.findIndex((m) => m.id === messageId);
  if (idx < 0) return res.status(404).json({ error: "Message not found." });
  const target = list[idx];
  try {
    await sock.sendMessage(jid, {
      delete: { remoteJid: jid, id: target.id, fromMe: target.fromMe },
    });
    list.splice(idx, 1);
    store.messages.set(jid, list);
    scheduleSave();
    broadcast("message_delete", { jid, id: messageId });
    res.json({ ok: true });
  } catch (err) {
    res.status(500).json({ error: err?.message || "Failed to delete message." });
  }
});

app.get("/api/statuses", requireAuth, (_req, res) => {
  const cutoff = Date.now() - 24 * 60 * 60 * 1000;
  const list = Array.from(store.statuses.values())
    .filter((s) => (s.timestamp || 0) >= cutoff)
    .sort((a, b) => (b.timestamp || 0) - (a.timestamp || 0));
  res.json({ statuses: list });
});

app.post("/api/statuses", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const text = String(req.body?.text || "").trim().slice(0, 700);
  const colorHex = String(req.body?.backgroundColor || "#006874").replace("#", "").slice(0, 6);
  if (!text) return res.status(400).json({ error: "Status text cannot be empty." });
  try {
    const argb = parseInt(`ff${/^[0-9a-fA-F]{6}$/.test(colorHex) ? colorHex : "006874"}`, 16);
    const sent = await sock.sendMessage(
      "status@broadcast",
      { text },
      { backgroundColor: argb, font: 1 },
    );
    const saved = recordMessage(sent);
    res.json({ ok: true, status: saved });
  } catch (err) {
    res.status(500).json({ error: err?.message || "Failed to post status." });
  }
});

app.get("/api/channels", requireAuth, (_req, res) => {
  const list = Array.from(store.channels.values())
    .sort((a, b) => (b.lastPostAt || 0) - (a.lastPostAt || 0));
  res.json({ channels: list });
});

app.post("/api/channels/:jid/follow", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const jid = decodeURIComponent(req.params.jid);
  const follow = Boolean(req.body?.follow);
  try {
    if (follow && typeof sock.newsletterFollow === "function") {
      await sock.newsletterFollow(jid);
    } else if (!follow && typeof sock.newsletterUnfollow === "function") {
      await sock.newsletterUnfollow(jid);
    }
    const existing = store.channels.get(jid);
    if (existing) {
      existing.following = follow;
      store.channels.set(jid, existing);
      scheduleSave();
      broadcast("channel_update", existing);
    }
    res.json({ ok: true });
  } catch (err) {
    res.status(500).json({ error: err?.message || "Failed to update channel subscription." });
  }
});

app.get("/api/calls", requireAuth, (_req, res) => {
  res.json({ calls: store.calls });
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`ChitChat WhatsApp Bridge listening on port ${PORT}`);
  if (fs.existsSync(AUTH_DIR)) {
    startSocket();
  }
});
