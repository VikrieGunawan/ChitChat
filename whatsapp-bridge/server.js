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
  downloadMediaMessage,
  fetchLatestBaileysVersion,
  fetchLatestWaWebVersion,
  useMultiFileAuthState,
} from "@whiskeysockets/baileys";

const PORT = Number(process.env.PORT || 3000);
const BRIDGE_API_KEY = (process.env.BRIDGE_API_KEY || "").trim();
const AUTH_DIR = path.resolve(process.env.AUTH_DIR || "./auth_info");
const STORE_FILE = path.resolve(process.env.STORE_FILE || "./bridge-store.json");
const MEDIA_DIR = path.resolve(process.env.MEDIA_DIR || "./media");
const STICKER_DIR = path.join(MEDIA_DIR, "stickers");
const ALLOWED_ORIGINS = (process.env.ALLOWED_ORIGINS || "*").trim();
const MAX_MESSAGES_PER_CHAT = 500;
const MAX_STICKERS = 300;
const MAX_CALLS = 500;

fs.mkdirSync(MEDIA_DIR, { recursive: true });
fs.mkdirSync(STICKER_DIR, { recursive: true });

const logger = pino({ level: "silent" });
const app = express();
app.use(express.json({ limit: "30mb" }));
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

const rawMessages = new Map();
const avatarCache = new Map();

const store = {
  chats: new Map(),
  messages: new Map(),
  statuses: new Map(),
  channels: new Map(),
  calls: [],
  contacts: new Map(),
  phonebookNames: new Map(),
  stickers: new Map(),
  mediaFiles: new Map(),
  typing: new Map(),
};

function stripDevice(jid) {
  if (!jid) return "";
  const raw = String(jid);
  const [userPart, server] = raw.split("@");
  const cleanUser = userPart.split(":")[0];
  return server ? `${cleanUser}@${server}` : cleanUser;
}

function phoneDigits(jidOrPhone) {
  return stripDevice(jidOrPhone).split("@")[0].replace(/[^\d]/g, "");
}

function normalizePhoneVariants(phoneRaw) {
  const digits = String(phoneRaw || "").replace(/[^\d]/g, "");
  if (digits.length < 7) return [];
  const variants = new Set([digits]);
  if (digits.startsWith("0") && digits.length >= 9) {
    variants.add(`62${digits.slice(1)}`);
  } else if (digits.startsWith("62") && digits.length >= 10) {
    variants.add(`0${digits.slice(2)}`);
  }
  return Array.from(variants);
}

function normalizePhoneToJid(phoneRaw) {
  const digits = String(phoneRaw || "").replace(/[^\d]/g, "");
  if (digits.length < 7 || digits.length > 15) return null;
  const normalized = digits.startsWith("0") ? `62${digits.slice(1)}` : digits;
  return `${normalized}@s.whatsapp.net`;
}

function avatarEndpoint(jid) {
  return `/api/avatar/${encodeURIComponent(jid)}`;
}

function loadStore() {
  try {
    if (!fs.existsSync(STORE_FILE)) return;
    const raw = JSON.parse(fs.readFileSync(STORE_FILE, "utf8"));
    for (const item of raw.chats || []) store.chats.set(item.jid, item);
    for (const [jid, list] of Object.entries(raw.messages || {})) {
      store.messages.set(jid, Array.isArray(list) ? list.slice(-MAX_MESSAGES_PER_CHAT) : []);
    }
    for (const item of raw.statuses || []) store.statuses.set(item.id, item);
    for (const item of raw.channels || []) store.channels.set(item.jid, item);
    for (const item of raw.contacts || []) store.contacts.set(item.id, item);
    for (const [digits, name] of Object.entries(raw.phonebookNames || {})) {
      if (digits && name) store.phonebookNames.set(digits, name);
    }
    for (const item of raw.stickers || []) {
      if (item?.id) store.stickers.set(item.id, item);
    }
    for (const [id, info] of Object.entries(raw.mediaFiles || {})) {
      if (id && info?.path && fs.existsSync(info.path)) store.mediaFiles.set(id, info);
    }
    if (Array.isArray(raw.calls)) store.calls = raw.calls.slice(0, MAX_CALLS);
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
        messagesObj[jid] = list.slice(-MAX_MESSAGES_PER_CHAT);
      }
      const phonebookObj = {};
      for (const [digits, name] of store.phonebookNames.entries()) {
        phonebookObj[digits] = name;
      }
      const mediaObj = {};
      for (const [id, info] of store.mediaFiles.entries()) {
        mediaObj[id] = info;
      }
      const payload = {
        chats: Array.from(store.chats.values()),
        messages: messagesObj,
        statuses: Array.from(store.statuses.values()).slice(0, 150),
        channels: Array.from(store.channels.values()),
        contacts: Array.from(store.contacts.values()),
        phonebookNames: phonebookObj,
        stickers: Array.from(store.stickers.values())
          .sort((a, b) => (b.timestamp || 0) - (a.timestamp || 0))
          .slice(0, MAX_STICKERS),
        mediaFiles: mediaObj,
        calls: store.calls.slice(0, MAX_CALLS),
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
    contactsCount: Math.max(store.contacts.size, store.phonebookNames.size),
    stickersCount: store.stickers.size,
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

function lookupPhonebookName(jid) {
  const digits = phoneDigits(jid);
  if (!digits) return "";
  for (const variant of normalizePhoneVariants(digits)) {
    const saved = store.phonebookNames.get(variant);
    if (saved) return saved;
  }
  return "";
}

function isOwnNameCandidate(candidate) {
  if (!candidate) return false;
  const ownName = String(connectedUser?.name || "").trim().toLowerCase();
  if (!ownName) return false;
  return String(candidate).trim().toLowerCase() === ownName;
}

function displayNameForJid(jid, fallbackName = "", { allowFallback = true } = {}) {
  const cleanJid = stripDevice(jid);
  if (!cleanJid) return "Contact";

  if (cleanJid.endsWith("@newsletter")) {
    const ch = store.channels.get(cleanJid);
    if (ch?.name && ch.name !== "Channel") return ch.name;
    if (allowFallback && fallbackName && fallbackName !== "Channel") return fallbackName;
    return ch?.name || cleanJid.split("@")[0];
  }

  if (cleanJid.endsWith("@g.us")) {
    const chat = store.chats.get(cleanJid);
    if (chat?.name && chat.name !== phoneDigits(cleanJid)) return chat.name;
    if (allowFallback && fallbackName) return fallbackName;
    return chat?.name || "WhatsApp Group";
  }

  const savedPhoneName = lookupPhonebookName(cleanJid);
  if (savedPhoneName) return savedPhoneName;

  const contact = store.contacts.get(cleanJid) || store.contacts.get(jid);
  if (contact?.name && !isOwnNameCandidate(contact.name)) return contact.name;

  if (contact?.notify && !isOwnNameCandidate(contact.notify)) return contact.notify;

  const chat = store.chats.get(cleanJid);
  if (chat?.name && !isOwnNameCandidate(chat.name) && chat.name !== phoneDigits(cleanJid)) {
    return chat.name;
  }

  if (allowFallback && fallbackName && !isOwnNameCandidate(fallbackName)) {
    return fallbackName;
  }

  return phoneDigits(cleanJid) || "Contact";
}

function extForMime(mimetype, mediaType) {
  const mime = String(mimetype || "").toLowerCase();
  if (mediaType === "sticker" || mime.includes("webp")) return "webp";
  if (mime.includes("png")) return "png";
  if (mime.includes("jpeg") || mime.includes("jpg")) return "jpg";
  if (mime.includes("gif")) return "gif";
  if (mime.includes("mp4")) return mediaType === "audio" ? "m4a" : "mp4";
  if (mime.includes("webm")) return mediaType === "audio" ? "webm" : "webm";
  if (mime.includes("ogg") || mime.includes("opus")) return "ogg";
  if (mime.includes("mpeg") || mime.includes("mp3")) return "mp3";
  if (mime.includes("pdf")) return "pdf";
  return mediaType === "image" ? "jpg"
    : mediaType === "video" ? "mp4"
    : mediaType === "audio" ? "ogg"
    : "bin";
}

function safeId(input) {
  return String(input || "").replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 96);
}

function extractMediaAndText(message) {
  if (!message) {
    return {
      text: "",
      mediaType: "text",
      mimetype: null,
      fileName: null,
      ptt: false,
      seconds: 0,
      hasMedia: false,
      sha256: null,
    };
  }
  const inner =
    message.ephemeralMessage?.message ||
    message.viewOnceMessage?.message ||
    message.viewOnceMessageV2?.message ||
    message.viewOnceMessageV2Extension?.message ||
    message;

  if (inner.conversation) {
    return { text: inner.conversation, mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, hasMedia: false, sha256: null };
  }
  if (inner.extendedTextMessage?.text) {
    return { text: inner.extendedTextMessage.text, mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, hasMedia: false, sha256: null };
  }
  if (inner.imageMessage) {
    return {
      text: inner.imageMessage.caption || "Photo",
      mediaType: "image",
      mimetype: inner.imageMessage.mimetype || "image/jpeg",
      fileName: null,
      ptt: false,
      seconds: 0,
      hasMedia: true,
      sha256: inner.imageMessage.fileSha256 ? Buffer.from(inner.imageMessage.fileSha256).toString("hex") : null,
    };
  }
  if (inner.videoMessage) {
    return {
      text: inner.videoMessage.caption || "Video",
      mediaType: "video",
      mimetype: inner.videoMessage.mimetype || "video/mp4",
      fileName: null,
      ptt: false,
      seconds: Number(inner.videoMessage.seconds || 0),
      hasMedia: true,
      sha256: inner.videoMessage.fileSha256 ? Buffer.from(inner.videoMessage.fileSha256).toString("hex") : null,
    };
  }
  if (inner.audioMessage) {
    const isPtt = Boolean(inner.audioMessage.ptt);
    return {
      text: isPtt ? "Voice note" : "Audio",
      mediaType: isPtt ? "voice" : "audio",
      mimetype: inner.audioMessage.mimetype || (isPtt ? "audio/ogg; codecs=opus" : "audio/mpeg"),
      fileName: null,
      ptt: isPtt,
      seconds: Number(inner.audioMessage.seconds || 0),
      hasMedia: true,
      sha256: inner.audioMessage.fileSha256 ? Buffer.from(inner.audioMessage.fileSha256).toString("hex") : null,
    };
  }
  if (inner.stickerMessage) {
    return {
      text: "Sticker",
      mediaType: "sticker",
      mimetype: inner.stickerMessage.mimetype || "image/webp",
      fileName: null,
      ptt: false,
      seconds: 0,
      hasMedia: true,
      sha256: inner.stickerMessage.fileSha256 ? Buffer.from(inner.stickerMessage.fileSha256).toString("hex") : null,
    };
  }
  if (inner.documentMessage || inner.documentWithCaptionMessage?.message?.documentMessage) {
    const doc = inner.documentMessage || inner.documentWithCaptionMessage.message.documentMessage;
    return {
      text: doc.caption || doc.fileName || "Document",
      mediaType: "document",
      mimetype: doc.mimetype || "application/octet-stream",
      fileName: doc.fileName || "document",
      ptt: false,
      seconds: 0,
      hasMedia: true,
      sha256: doc.fileSha256 ? Buffer.from(doc.fileSha256).toString("hex") : null,
    };
  }
  if (inner.locationMessage) {
    return { text: inner.locationMessage.name || "Location", mediaType: "location", mimetype: null, fileName: null, ptt: false, seconds: 0, hasMedia: false, sha256: null };
  }
  if (inner.contactMessage) {
    return { text: inner.contactMessage.displayName || "Contact", mediaType: "contact", mimetype: null, fileName: null, ptt: false, seconds: 0, hasMedia: false, sha256: null };
  }
  if (inner.reactionMessage?.text) {
    return { text: inner.reactionMessage.text, mediaType: "reaction", mimetype: null, fileName: null, ptt: false, seconds: 0, hasMedia: false, sha256: null };
  }
  return { text: "", mediaType: "unknown", mimetype: null, fileName: null, ptt: false, seconds: 0, hasMedia: false, sha256: null };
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
    message?.videoMessage?.contextInfo ||
    message?.audioMessage?.contextInfo ||
    message?.stickerMessage?.contextInfo;
  if (!ctx?.stanzaId) return { replyToId: null, replyToText: null, replyToSender: null };
  const quoted = extractMediaAndText(ctx.quotedMessage);
  return {
    replyToId: ctx.stanzaId,
    replyToText: quoted.text || null,
    replyToSender: ctx.participant ? displayNameForJid(ctx.participant, "", { allowFallback: false }) : null,
  };
}

async function cacheStickerMessage(msg, parsed, timestamp) {
  if (!msg || parsed.mediaType !== "sticker") return null;
  const stickerKey = parsed.sha256 ? `stk_${parsed.sha256.slice(0, 24)}` : `stk_${safeId(msg.key?.id)}`;
  const existing = store.stickers.get(stickerKey);
  if (existing && store.mediaFiles.has(stickerKey)) return existing;

  try {
    const buffer = await downloadMediaMessage(
      msg,
      "buffer",
      {},
      { logger, reuploadRequest: sock?.updateMediaMessage },
    );
    if (!buffer || buffer.length === 0) return null;
    const filePath = path.join(STICKER_DIR, `${stickerKey}.webp`);
    fs.writeFileSync(filePath, buffer);
    const meta = { path: filePath, mimetype: parsed.mimetype || "image/webp" };
    store.mediaFiles.set(stickerKey, meta);
    const entry = {
      id: stickerKey,
      url: `/api/media/${encodeURIComponent(stickerKey)}`,
      mimetype: meta.mimetype,
      timestamp,
      fromMe: Boolean(msg.key?.fromMe),
    };
    store.stickers.set(stickerKey, entry);
    if (store.stickers.size > MAX_STICKERS) {
      const sorted = Array.from(store.stickers.values()).sort((a, b) => (a.timestamp || 0) - (b.timestamp || 0));
      while (store.stickers.size > MAX_STICKERS && sorted.length > 0) {
        const drop = sorted.shift();
        store.stickers.delete(drop.id);
      }
    }
    scheduleSave();
    broadcast("sticker_added", entry);
    return entry;
  } catch {
    return null;
  }
}

async function saveBufferMedia(id, buffer, mimetype, mediaType) {
  const ext = extForMime(mimetype, mediaType);
  const targetDir = mediaType === "sticker" ? STICKER_DIR : MEDIA_DIR;
  const filePath = path.join(targetDir, `${safeId(id)}.${ext}`);
  fs.writeFileSync(filePath, buffer);
  const info = { path: filePath, mimetype: mimetype || "application/octet-stream" };
  store.mediaFiles.set(id, info);
  scheduleSave();
  return info;
}

async function ensureMediaFile(mediaId, jidHint) {
  const cached = store.mediaFiles.get(mediaId);
  if (cached?.path && fs.existsSync(cached.path)) return cached;

  const rawMsg = rawMessages.get(mediaId) || (jidHint ? rawMessages.get(`${jidHint}:${mediaId}`) : null);
  if (!rawMsg || !sock) return null;
  const parsed = extractMediaAndText(rawMsg.message);
  if (!parsed.hasMedia) return null;

  try {
    const buffer = await downloadMediaMessage(
      rawMsg,
      "buffer",
      {},
      { logger, reuploadRequest: sock.updateMediaMessage },
    );
    if (!buffer || buffer.length === 0) return null;
    const saveId = parsed.mediaType === "sticker" && parsed.sha256
      ? `stk_${parsed.sha256.slice(0, 24)}`
      : mediaId;
    const info = await saveBufferMedia(saveId, buffer, parsed.mimetype, parsed.mediaType);
    if (saveId !== mediaId) {
      store.mediaFiles.set(mediaId, info);
    }
    return info;
  } catch {
    return null;
  }
}

async function hydrateChannelMetadata(jid) {
  if (!sock || !jid || !jid.endsWith("@newsletter")) return store.channels.get(jid) || null;
  if (typeof sock.newsletterMetadata !== "function") return store.channels.get(jid) || null;
  try {
    const meta = await sock.newsletterMetadata("jid", jid);
    if (!meta) return store.channels.get(jid) || null;
    const prev = store.channels.get(jid) || {
      jid,
      name: jid.split("@")[0],
      description: "",
      subscribers: 0,
      following: true,
      lastPost: "",
      lastPostAt: 0,
      avatarUrl: avatarEndpoint(jid),
      role: "SUBSCRIBER",
      isAdmin: false,
    };
    const metaName = meta.thread_metadata?.name?.text || meta.name || prev.name;
    const metaDesc = meta.thread_metadata?.description?.text || meta.description || prev.description;
    const subs = Number(meta.thread_metadata?.subscribers_count ?? meta.subscribers ?? prev.subscribers ?? 0);
    const role = String(meta.viewer_metadata?.role || meta.role || prev.role || "SUBSCRIBER").toUpperCase();
    const isAdmin = role === "ADMIN" || role === "OWNER";
    const picUrl = meta.thread_metadata?.picture?.url || meta.thread_metadata?.preview?.url || null;
    if (picUrl) {
      avatarCache.set(jid, { url: picUrl, expiresAt: Date.now() + 60 * 60 * 1000 });
    }
    const updated = {
      ...prev,
      name: metaName && metaName.trim() ? metaName.trim() : prev.name,
      description: metaDesc || "",
      subscribers: Number.isFinite(subs) ? subs : prev.subscribers,
      role,
      isAdmin,
      avatarUrl: avatarEndpoint(jid),
    };
    store.channels.set(jid, updated);
    scheduleSave();
    broadcast("channel_update", updated);
    return updated;
  } catch {
    return store.channels.get(jid) || null;
  }
}

async function hydrateAllGroupsAndChannels() {
  if (!sock || connectionState !== "connected") return;
  try {
    if (typeof sock.groupFetchAllParticipating === "function") {
      const groups = await sock.groupFetchAllParticipating();
      for (const [jid, meta] of Object.entries(groups || {})) {
        if (!jid.endsWith("@g.us")) continue;
        const prev = store.chats.get(jid) || {
          jid,
          name: meta.subject || "WhatsApp Group",
          phone: phoneDigits(jid),
          isGroup: true,
          unreadCount: 0,
          lastMessage: "",
          lastSenderName: "",
          lastFromMe: false,
          lastMessageAt: toTimestampMs(meta.creation),
          pinned: false,
          archived: false,
          muted: false,
          avatarUrl: avatarEndpoint(jid),
        };
        if (meta.subject) prev.name = meta.subject;
        prev.isGroup = true;
        prev.avatarUrl = avatarEndpoint(jid);
        store.chats.set(jid, prev);
      }
      scheduleSave();
      broadcast("chats_synced", Array.from(store.chats.values()));
    }
  } catch (err) {
    console.warn("Group metadata sync skipped:", err?.message || err);
  }

  for (const jid of Array.from(store.channels.keys())) {
    await hydrateChannelMetadata(jid);
  }
}

function refreshAllResolvedNames() {
  for (const [jid, chat] of store.chats.entries()) {
    if (!chat.isGroup) {
      chat.name = displayNameForJid(jid, "", { allowFallback: false });
      chat.avatarUrl = avatarEndpoint(jid);
      store.chats.set(jid, chat);
    }
  }
  for (const call of store.calls) {
    if (call.jid) {
      call.name = displayNameForJid(call.jid, "", { allowFallback: false });
    }
  }
  for (const [id, st] of store.statuses.entries()) {
    if (!st.fromMe && st.senderJid) {
      st.senderName = displayNameForJid(st.senderJid, "", { allowFallback: false });
      store.statuses.set(id, st);
    }
  }
  scheduleSave();
  broadcast("chats_synced", Array.from(store.chats.values()));
}

function recordMessage(msg, { isHistory = false } = {}) {
  const key = msg?.key || {};
  const jid = stripDevice(key.remoteJid || "");
  if (!jid) return null;

  if (msg.message?.reactionMessage) {
    const reactKey = msg.message.reactionMessage.key;
    const emoji = msg.message.reactionMessage.text || "";
    const targetJid = stripDevice(reactKey?.remoteJid || jid);
    const targetId = reactKey?.id;
    const actor = key.fromMe ? (connectedUser?.id || "me") : stripDevice(key.participant || jid);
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

  const parsed = extractMediaAndText(msg.message);
  if (!parsed.text && parsed.mediaType === "unknown") return null;

  const timestamp = toTimestampMs(msg.messageTimestamp);
  const fromMe = Boolean(key.fromMe);
  const senderJid = fromMe ? (connectedUser?.id || "me") : stripDevice(key.participant || jid);
  const incomingPushName = !fromMe && msg.pushName && !isOwnNameCandidate(msg.pushName) ? msg.pushName : "";

  if (!fromMe && incomingPushName && !jid.endsWith("@g.us") && !jid.endsWith("@newsletter")) {
    const prevContact = store.contacts.get(senderJid) || { id: senderJid };
    if (!prevContact.notify) {
      prevContact.notify = incomingPushName;
      store.contacts.set(senderJid, prevContact);
    }
  }

  const senderName = fromMe ? "You" : displayNameForJid(senderJid, incomingPushName, { allowFallback: true });
  const msgId = key.id || `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;

  if (parsed.hasMedia) {
    rawMessages.set(msgId, msg);
    rawMessages.set(`${jid}:${msgId}`, msg);
  }

  const mediaUrl = parsed.hasMedia
    ? (parsed.mediaType === "sticker" && parsed.sha256
      ? `/api/media/${encodeURIComponent(`stk_${parsed.sha256.slice(0, 24)}`)}?jid=${encodeURIComponent(jid)}`
      : `/api/media/${encodeURIComponent(msgId)}?jid=${encodeURIComponent(jid)}`)
    : null;

  if (parsed.mediaType === "sticker") {
    void cacheStickerMessage(msg, parsed, timestamp);
  }

  if (jid === "status@broadcast") {
    const bgInt = msg.message?.extendedTextMessage?.backgroundArgb;
    const statusItem = {
      id: msgId,
      senderJid,
      senderName,
      text: parsed.text,
      mediaType: parsed.mediaType,
      mediaUrl,
      backgroundColor: typeof bgInt === "number" ? `#${(bgInt >>> 0).toString(16).padStart(8, "0").slice(2)}` : "#006874",
      timestamp,
      fromMe,
    };
    store.statuses.set(msgId, statusItem);
    scheduleSave();
    broadcast("status_item", statusItem);
    return statusItem;
  }

  const reply = extractContextReply(msg.message);
  const normalized = {
    id: msgId,
    jid,
    fromMe,
    senderId: senderJid,
    senderName,
    text: parsed.text,
    mediaType: parsed.mediaType,
    mediaUrl,
    mimeType: parsed.mimetype,
    fileName: parsed.fileName,
    durationSeconds: parsed.seconds,
    timestamp,
    status: fromMe ? "sent" : "delivered",
    replyToId: reply.replyToId,
    replyToText: reply.replyToText,
    replyToSender: reply.replyToSender,
    reactions: {},
  };

  const list = store.messages.get(jid) || [];
  if (!list.some((m) => m.id === normalized.id)) {
    list.push(normalized);
    list.sort((a, b) => a.timestamp - b.timestamp);
    store.messages.set(jid, list.slice(-MAX_MESSAGES_PER_CHAT));
  }

  if (jid.endsWith("@newsletter")) {
    const existing = store.channels.get(jid) || {
      jid,
      name: jid.split("@")[0],
      description: "",
      subscribers: 0,
      following: true,
      lastPost: "",
      lastPostAt: 0,
      avatarUrl: avatarEndpoint(jid),
      role: "SUBSCRIBER",
      isAdmin: false,
    };
    if (timestamp >= (existing.lastPostAt || 0)) {
      existing.lastPost = parsed.text;
      existing.lastPostAt = timestamp;
    }
    store.channels.set(jid, existing);
    scheduleSave();
    if (!isHistory) {
      broadcast("channel_update", existing);
      broadcast("message", normalized);
    }
    if (existing.name === jid.split("@")[0] || existing.name === "Channel") {
      void hydrateChannelMetadata(jid);
    }
    return normalized;
  }

  const existingChat = store.chats.get(jid) || {
    jid,
    name: displayNameForJid(jid, incomingPushName, { allowFallback: !fromMe }),
    phone: phoneDigits(jid),
    isGroup: jid.endsWith("@g.us"),
    unreadCount: 0,
    lastMessage: "",
    lastSenderName: "",
    lastFromMe: false,
    lastMessageAt: 0,
    pinned: false,
    archived: false,
    muted: false,
    avatarUrl: avatarEndpoint(jid),
  };

  if (!existingChat.isGroup) {
    existingChat.name = displayNameForJid(jid, incomingPushName, { allowFallback: !fromMe });
  }
  existingChat.avatarUrl = avatarEndpoint(jid);

  if (timestamp >= (existingChat.lastMessageAt || 0)) {
    existingChat.lastMessage = parsed.text;
    existingChat.lastSenderName = senderName;
    existingChat.lastFromMe = fromMe;
    existingChat.lastMessageAt = timestamp;
  }

  store.chats.set(jid, existingChat);
  scheduleSave();
  if (!isHistory) {
    broadcast("message", normalized);
    broadcast("chat_update", existingChat);
  }
  return normalized;
}

function recordCallEntry(rawCall) {
  if (!rawCall) return null;
  const fromJid = stripDevice(rawCall.from || rawCall.chatId || "");
  const peerJid = stripDevice(rawCall.chatId || rawCall.from || "");
  if (!peerJid && !fromJid) return null;
  const id = rawCall.id || rawCall.callId || `${peerJid}_${toTimestampMs(rawCall.date || rawCall.timestamp)}`;
  const myDigits = phoneDigits(connectedUser?.id || "");
  const fromDigits = phoneDigits(fromJid);
  const isOutgoing = Boolean(rawCall.fromMe) || (myDigits && fromDigits && myDigits === fromDigits);
  const targetJid = isOutgoing ? peerJid : fromJid;
  const statusRaw = String(rawCall.status || rawCall.result || "missed").toLowerCase();
  const status = statusRaw.includes("reject") || statusRaw.includes("timeout") || statusRaw.includes("miss") || statusRaw === "canceled"
    ? "missed"
    : statusRaw;
  const entry = {
    id,
    jid: targetJid,
    name: displayNameForJid(targetJid, "", { allowFallback: false }),
    phone: phoneDigits(targetJid),
    isVideo: Boolean(rawCall.isVideo || rawCall.video),
    direction: isOutgoing ? "outgoing" : "incoming",
    status,
    timestamp: toTimestampMs(rawCall.date || rawCall.timestamp || rawCall.startTime),
    isGroup: Boolean(rawCall.isGroup || targetJid.endsWith("@g.us")),
    avatarUrl: avatarEndpoint(targetJid),
  };
  const existingIdx = store.calls.findIndex((c) => c.id === id);
  if (existingIdx >= 0) {
    const prev = store.calls[existingIdx];
    store.calls[existingIdx] = {
      ...prev,
      ...entry,
      status: entry.status === "missed" || prev.status === "missed" ? "missed" : entry.status,
    };
  } else {
    store.calls.unshift(entry);
  }
  store.calls.sort((a, b) => (b.timestamp || 0) - (a.timestamp || 0));
  store.calls = store.calls.slice(0, MAX_CALLS);
  scheduleSave();
  return store.calls.find((c) => c.id === id) || entry;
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
      syncFullHistory: true,
      shouldSyncHistoryMessage: () => true,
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
          id: stripDevice(rawId),
          name: sock.user?.name || "WhatsApp User",
          phone: phoneDigits(rawId),
        };
        console.log(`WhatsApp connected as ${connectedUser.phone}`);
        resolveSocketReadyWaiters();
        broadcast("status", serverStatusPayload());
        setTimeout(() => {
          void hydrateAllGroupsAndChannels();
        }, 1200);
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
      for (const c of contacts || []) {
        const cid = stripDevice(c?.id || "");
        if (!cid) continue;
        const prev = store.contacts.get(cid) || { id: cid };
        store.contacts.set(cid, { ...prev, ...c, id: cid });
        if (store.chats.has(cid)) {
          const chat = store.chats.get(cid);
          if (!chat.isGroup) chat.name = displayNameForJid(cid, "", { allowFallback: false });
          store.chats.set(cid, chat);
        }
      }
      scheduleSave();
    });

    sock.ev.on("contacts.update", (updates) => {
      for (const c of updates || []) {
        const cid = stripDevice(c?.id || "");
        if (!cid) continue;
        const prev = store.contacts.get(cid) || { id: cid };
        store.contacts.set(cid, { ...prev, ...c, id: cid });
        if (store.chats.has(cid)) {
          const chat = store.chats.get(cid);
          if (!chat.isGroup) {
            chat.name = displayNameForJid(cid, "", { allowFallback: false });
            store.chats.set(cid, chat);
            broadcast("chat_update", chat);
          }
        }
      }
      scheduleSave();
    });

    sock.ev.on("groups.upsert", (groups) => {
      for (const g of groups || []) {
        const jid = stripDevice(g?.id || "");
        if (!jid.endsWith("@g.us")) continue;
        const prev = store.chats.get(jid) || {
          jid,
          name: g.subject || "WhatsApp Group",
          phone: phoneDigits(jid),
          isGroup: true,
          unreadCount: 0,
          lastMessage: "",
          lastSenderName: "",
          lastFromMe: false,
          lastMessageAt: toTimestampMs(g.creation),
          pinned: false,
          archived: false,
          muted: false,
          avatarUrl: avatarEndpoint(jid),
        };
        if (g.subject) prev.name = g.subject;
        prev.isGroup = true;
        store.chats.set(jid, prev);
        broadcast("chat_update", prev);
      }
      scheduleSave();
    });

    sock.ev.on("groups.update", (updates) => {
      for (const g of updates || []) {
        const jid = stripDevice(g?.id || "");
        if (!jid || !store.chats.has(jid)) continue;
        const chat = store.chats.get(jid);
        if (g.subject) chat.name = g.subject;
        store.chats.set(jid, chat);
        broadcast("chat_update", chat);
      }
      scheduleSave();
    });

    sock.ev.on("chats.upsert", (chats) => {
      for (const ch of chats || []) {
        const jid = stripDevice(ch?.id || "");
        if (!jid || jid === "status@broadcast") continue;
        if (jid.endsWith("@newsletter")) {
          const prev = store.channels.get(jid) || {
            jid,
            name: ch.name || jid.split("@")[0],
            description: ch.description || "",
            subscribers: Number(ch.subscribers || 0),
            following: true,
            lastPost: "",
            lastPostAt: toTimestampMs(ch.conversationTimestamp),
            avatarUrl: avatarEndpoint(jid),
            role: "SUBSCRIBER",
            isAdmin: false,
          };
          if (ch.name) prev.name = ch.name;
          store.channels.set(jid, prev);
          void hydrateChannelMetadata(jid);
          continue;
        }
        const prev = store.chats.get(jid) || {
          jid,
          name: displayNameForJid(jid, ch.name || "", { allowFallback: true }),
          phone: phoneDigits(jid),
          isGroup: jid.endsWith("@g.us"),
          unreadCount: 0,
          lastMessage: "",
          lastSenderName: "",
          lastFromMe: false,
          lastMessageAt: 0,
          pinned: false,
          archived: false,
          muted: false,
          avatarUrl: avatarEndpoint(jid),
        };
        if (jid.endsWith("@g.us") && ch.name) prev.name = ch.name;
        else if (!jid.endsWith("@g.us")) prev.name = displayNameForJid(jid, ch.name || "", { allowFallback: true });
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

    sock.ev.on("chats.update", (updates) => {
      for (const ch of updates || []) {
        const jid = stripDevice(ch?.id || "");
        if (!jid || !store.chats.has(jid)) continue;
        const prev = store.chats.get(jid);
        if (typeof ch.unreadCount === "number") prev.unreadCount = Math.max(0, ch.unreadCount);
        if (typeof ch.archived === "boolean") prev.archived = ch.archived;
        if (typeof ch.pinned === "number" || typeof ch.pinned === "boolean") prev.pinned = Boolean(ch.pinned);
        if (ch.name && prev.isGroup) prev.name = ch.name;
        if (ch.conversationTimestamp) {
          prev.lastMessageAt = Math.max(prev.lastMessageAt || 0, toTimestampMs(ch.conversationTimestamp));
        }
        store.chats.set(jid, prev);
        broadcast("chat_update", prev);
      }
      scheduleSave();
    });

    sock.ev.on("messaging-history.set", ({ chats, contacts, messages, callLogRecords }) => {
      console.log(`History sync received: chats=${chats?.length || 0}, contacts=${contacts?.length || 0}, messages=${messages?.length || 0}, calls=${callLogRecords?.length || 0}`);
      for (const c of contacts || []) {
        const cid = stripDevice(c?.id || "");
        if (!cid) continue;
        const prev = store.contacts.get(cid) || { id: cid };
        store.contacts.set(cid, { ...prev, ...c, id: cid });
      }
      for (const ch of chats || []) {
        const jid = stripDevice(ch?.id || "");
        if (!jid || jid === "status@broadcast") continue;
        if (jid.endsWith("@newsletter")) {
          const prev = store.channels.get(jid) || {
            jid,
            name: ch.name || jid.split("@")[0],
            description: ch.description || "",
            subscribers: Number(ch.subscribers || 0),
            following: true,
            lastPost: "",
            lastPostAt: toTimestampMs(ch.conversationTimestamp),
            avatarUrl: avatarEndpoint(jid),
            role: "SUBSCRIBER",
            isAdmin: false,
          };
          if (ch.name) prev.name = ch.name;
          store.channels.set(jid, prev);
          void hydrateChannelMetadata(jid);
          continue;
        }
        const prev = store.chats.get(jid);
        const name = jid.endsWith("@g.us")
          ? (ch.name || prev?.name || "WhatsApp Group")
          : displayNameForJid(jid, ch.name || "", { allowFallback: true });
        store.chats.set(jid, {
          jid,
          name,
          phone: phoneDigits(jid),
          isGroup: jid.endsWith("@g.us"),
          unreadCount: Math.max(0, Number(ch.unreadCount ?? prev?.unreadCount ?? 0)),
          lastMessage: prev?.lastMessage || "",
          lastSenderName: prev?.lastSenderName || "",
          lastFromMe: Boolean(prev?.lastFromMe),
          lastMessageAt: Math.max(prev?.lastMessageAt || 0, toTimestampMs(ch.conversationTimestamp)),
          pinned: Boolean(ch.pinned ?? prev?.pinned),
          archived: Boolean(ch.archived ?? prev?.archived),
          muted: Boolean((ch.muteEndTime && ch.muteEndTime > Date.now() / 1000) || prev?.muted),
          avatarUrl: avatarEndpoint(jid),
        });
      }
      for (const m of messages || []) {
        recordMessage(m, { isHistory: true });
      }
      for (const rec of callLogRecords || []) {
        recordCallEntry({
          id: rec.callId || rec.id,
          from: rec.callCreatorJid || rec.from,
          chatId: rec.groupJid || rec.participants?.[0]?.userJid || rec.callCreatorJid,
          fromMe: Boolean(rec.isIncoming === false),
          isVideo: Boolean(rec.isVideo),
          status: rec.callResult || (rec.duration ? "accept" : "missed"),
          date: rec.startTime,
          isGroup: Boolean(rec.groupJid),
        });
      }
      scheduleSave();
      broadcast("chats_synced", Array.from(store.chats.values()));
    });

    sock.ev.on("messages.upsert", ({ messages, type }) => {
      for (const m of messages || []) {
        const saved = recordMessage(m, { isHistory: false });
        const jid = stripDevice(m.key?.remoteJid || "");
        if (saved && type === "notify" && !m.key?.fromMe && jid && jid !== "status@broadcast" && !jid.endsWith("@newsletter")) {
          const chat = store.chats.get(jid);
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
        const jid = stripDevice(item.key?.remoteJid || "");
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
      const cleanId = stripDevice(id);
      const anyTyping = Object.values(presences || {}).some(
        (p) => p?.lastKnownPresence === "composing" || p?.lastKnownPresence === "recording",
      );
      if (anyTyping) store.typing.set(cleanId, Date.now());
      else store.typing.delete(cleanId);
      broadcast("typing", { jid: cleanId, typing: anyTyping });
    });

    sock.ev.on("call", (calls) => {
      for (const call of calls || []) {
        const entry = recordCallEntry(call);
        if (entry) {
          console.log(`Call logged: ${entry.direction} ${entry.isVideo ? "video" : "voice"} (${entry.status}) ${entry.name}`);
          broadcast("call", entry);
        }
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
  closeCurrentSocket();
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
  store.stickers.clear();
  store.mediaFiles.clear();
  store.typing.clear();
  avatarCache.clear();
  rawMessages.clear();
  try {
    fs.rmSync(AUTH_DIR, { recursive: true, force: true });
    if (fs.existsSync(STORE_FILE)) fs.unlinkSync(STORE_FILE);
  } catch {
  }
  broadcast("status", serverStatusPayload());
  res.json({ ok: true });
});

app.get("/api/avatar/:jid", requireAuth, async (req, res) => {
  const jid = stripDevice(decodeURIComponent(req.params.jid));
  const cached = avatarCache.get(jid);
  if (cached && cached.expiresAt > Date.now()) {
    if (!cached.url) return res.status(404).end();
    return res.redirect(302, cached.url);
  }
  if (!sock || connectionState !== "connected") return res.status(404).end();
  try {
    const url = await sock.profilePictureUrl(jid, "image");
    if (url) {
      avatarCache.set(jid, { url, expiresAt: Date.now() + 60 * 60 * 1000 });
      return res.redirect(302, url);
    }
  } catch {
  }
  avatarCache.set(jid, { url: null, expiresAt: Date.now() + 10 * 60 * 1000 });
  return res.status(404).end();
});

app.get("/api/media/:id", requireAuth, async (req, res) => {
  const id = decodeURIComponent(req.params.id);
  const jidHint = req.query.jid ? stripDevice(String(req.query.jid)) : null;
  const info = await ensureMediaFile(id, jidHint);
  if (!info?.path || !fs.existsSync(info.path)) {
    return res.status(404).json({ error: "Media unavailable." });
  }
  res.setHeader("Content-Type", info.mimetype || "application/octet-stream");
  res.setHeader("Cache-Control", "public, max-age=86400");
  fs.createReadStream(info.path).pipe(res);
});

app.get("/api/stickers", requireAuth, (_req, res) => {
  const list = Array.from(store.stickers.values())
    .sort((a, b) => (b.timestamp || 0) - (a.timestamp || 0));
  res.json({ stickers: list });
});

app.post("/api/stickers", requireAuth, async (req, res) => {
  const base64 = String(req.body?.base64 || "").trim();
  if (!base64) return res.status(400).json({ error: "Missing sticker image data." });
  try {
    const buffer = Buffer.from(base64, "base64");
    const hash = crypto.createHash("sha256").update(buffer).digest("hex").slice(0, 24);
    const id = `stk_${hash}`;
    const info = await saveBufferMedia(id, buffer, "image/webp", "sticker");
    const entry = {
      id,
      url: `/api/media/${encodeURIComponent(id)}`,
      mimetype: info.mimetype,
      timestamp: Date.now(),
      fromMe: true,
    };
    store.stickers.set(id, entry);
    scheduleSave();
    broadcast("sticker_added", entry);
    res.json({ ok: true, sticker: entry });
  } catch (err) {
    res.status(500).json({ error: err?.message || "Failed to save sticker." });
  }
});

app.get("/api/contacts", requireAuth, (_req, res) => {
  const merged = new Map();
  for (const [jid, c] of store.contacts.entries()) {
    if (!jid || jid.endsWith("@g.us") || jid.endsWith("@newsletter") || jid === "status@broadcast") continue;
    const digits = phoneDigits(jid);
    if (!digits) continue;
    merged.set(digits, {
      jid: stripDevice(jid),
      phone: digits,
      name: displayNameForJid(jid, c?.notify || "", { allowFallback: true }),
      saved: Boolean(lookupPhonebookName(jid) || c?.name),
      avatarUrl: avatarEndpoint(stripDevice(jid)),
    });
  }
  for (const [digits, name] of store.phonebookNames.entries()) {
    if (digits.startsWith("0")) continue;
    if (!merged.has(digits)) {
      const jid = `${digits}@s.whatsapp.net`;
      merged.set(digits, {
        jid,
        phone: digits,
        name,
        saved: true,
        avatarUrl: avatarEndpoint(jid),
      });
    } else {
      const item = merged.get(digits);
      item.name = name;
      item.saved = true;
    }
  }
  const list = Array.from(merged.values()).sort((a, b) => a.name.localeCompare(b.name));
  res.json({ contacts: list });
});

app.post("/api/contacts/sync", requireAuth, (req, res) => {
  const incoming = Array.isArray(req.body?.contacts) ? req.body.contacts : [];
  let updated = 0;
  for (const item of incoming.slice(0, 5000)) {
    const name = String(item?.name || "").trim().slice(0, 120);
    const rawPhone = String(item?.phoneNumber || "").trim();
    if (!name || !rawPhone) continue;
    for (const variant of normalizePhoneVariants(rawPhone)) {
      store.phonebookNames.set(variant, name);
      updated += 1;
    }
  }
  refreshAllResolvedNames();
  res.json({ ok: true, synced: incoming.length, mapped: updated });
});

app.get("/api/chats", requireAuth, (_req, res) => {
  const now = Date.now();
  const list = Array.from(store.chats.values())
    .map((chat) => ({
      ...chat,
      name: chat.isGroup ? chat.name : displayNameForJid(chat.jid, "", { allowFallback: false }),
      avatarUrl: avatarEndpoint(chat.jid),
      typing: now - (store.typing.get(chat.jid) || 0) < 12000,
    }))
    .sort((a, b) => {
      if (Boolean(a.pinned) !== Boolean(b.pinned)) return a.pinned ? -1 : 1;
      return (b.lastMessageAt || 0) - (a.lastMessageAt || 0);
    });
  res.json({ chats: list });
});

app.post("/api/chats/start", requireAuth, async (req, res) => {
  const providedName = String(req.body?.name || "").trim().slice(0, 120);
  let jid = normalizePhoneToJid(req.body?.phoneNumber);
  if (!jid) return res.status(400).json({ error: "Invalid phone number." });
  const digits = phoneDigits(jid);
  if (providedName) {
    for (const variant of normalizePhoneVariants(digits)) {
      store.phonebookNames.set(variant, providedName);
    }
  }
  if (sock && connectionState === "connected" && typeof sock.onWhatsApp === "function") {
    try {
      const checked = await sock.onWhatsApp(digits);
      if (Array.isArray(checked) && checked[0]?.exists && checked[0]?.jid) {
        jid = stripDevice(checked[0].jid);
      }
    } catch {
    }
  }
  const existing = store.chats.get(jid) || {
    jid,
    name: displayNameForJid(jid, providedName, { allowFallback: true }),
    phone: phoneDigits(jid),
    isGroup: false,
    unreadCount: 0,
    lastMessage: "",
    lastSenderName: "",
    lastFromMe: false,
    lastMessageAt: Date.now(),
    pinned: false,
    archived: false,
    muted: false,
    avatarUrl: avatarEndpoint(jid),
  };
  if (!existing.isGroup) {
    existing.name = displayNameForJid(jid, providedName, { allowFallback: true });
  }
  store.chats.set(jid, existing);
  scheduleSave();
  broadcast("chat_update", existing);
  res.json({ chat: existing });
});

app.get("/api/chats/:jid/messages", requireAuth, async (req, res) => {
  const jid = stripDevice(decodeURIComponent(req.params.jid));
  const limit = Math.min(Math.max(Number(req.query.limit || 200), 1), MAX_MESSAGES_PER_CHAT);
  if (jid.endsWith("@newsletter") && sock && connectionState === "connected" && typeof sock.newsletterFetchMessages === "function") {
    try {
      const fetched = await sock.newsletterFetchMessages("jid", jid, 80);
      for (const m of fetched || []) {
        recordMessage(m, { isHistory: true });
      }
    } catch {
    }
  }
  const list = (store.messages.get(jid) || []).slice(-limit);
  res.json({ messages: list });
});

app.post("/api/chats/:jid/messages", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const jid = stripDevice(decodeURIComponent(req.params.jid));
  if (jid.endsWith("@newsletter")) {
    const ch = store.channels.get(jid) || (await hydrateChannelMetadata(jid));
    if (!ch?.isAdmin) {
      return res.status(403).json({ error: "Only channel admins can send messages to this channel." });
    }
  }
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

app.post("/api/chats/:jid/media", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const jid = stripDevice(decodeURIComponent(req.params.jid));
  if (jid.endsWith("@newsletter")) {
    const ch = store.channels.get(jid) || (await hydrateChannelMetadata(jid));
    if (!ch?.isAdmin) {
      return res.status(403).json({ error: "Only channel admins can send media to this channel." });
    }
  }
  const mediaType = String(req.body?.mediaType || "").toLowerCase();
  const base64 = String(req.body?.base64 || "").trim();
  const stickerId = req.body?.stickerId ? String(req.body.stickerId) : null;
  const mimetype = String(req.body?.mimetype || "").trim();
  const caption = String(req.body?.caption || "").trim().slice(0, 1024);
  const fileName = String(req.body?.fileName || "file").trim().slice(0, 120);
  const ptt = Boolean(req.body?.ptt);
  const replyToId = req.body?.replyToId ? String(req.body.replyToId) : null;

  let buffer = null;
  if (stickerId && store.mediaFiles.has(stickerId)) {
    const info = store.mediaFiles.get(stickerId);
    if (info?.path && fs.existsSync(info.path)) {
      buffer = fs.readFileSync(info.path);
    }
  } else if (base64) {
    buffer = Buffer.from(base64, "base64");
  }
  if (!buffer || buffer.length === 0) {
    return res.status(400).json({ error: "Missing media payload." });
  }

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
    let content;
    if (mediaType === "image") {
      content = { image: buffer, caption: caption || undefined, mimetype: mimetype || "image/jpeg" };
    } else if (mediaType === "video") {
      content = { video: buffer, caption: caption || undefined, mimetype: mimetype || "video/mp4" };
    } else if (mediaType === "voice" || mediaType === "audio") {
      content = { audio: buffer, ptt: mediaType === "voice" || ptt, mimetype: mimetype || (ptt || mediaType === "voice" ? "audio/ogg; codecs=opus" : "audio/mp4") };
    } else if (mediaType === "sticker") {
      content = { sticker: buffer, mimetype: mimetype || "image/webp" };
    } else {
      content = { document: buffer, mimetype: mimetype || "application/octet-stream", fileName, caption: caption || undefined };
    }
    const sent = await sock.sendMessage(jid, content, options);
    const saved = recordMessage(sent);
    if (saved?.id) {
      await saveBufferMedia(saved.id, buffer, mimetype || content.mimetype, mediaType);
    }
    res.json({ ok: true, message: saved });
  } catch (err) {
    res.status(500).json({ error: err?.message || "Failed to send media." });
  }
});

app.post("/api/chats/:jid/read", requireAuth, async (req, res) => {
  const jid = stripDevice(decodeURIComponent(req.params.jid));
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
      .slice(-15)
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
  const jid = stripDevice(decodeURIComponent(req.params.jid));
  if (sock && connectionState === "connected") {
    try {
      await sock.sendPresenceUpdate(req.body?.typing ? "composing" : "paused", jid);
    } catch {
    }
  }
  res.json({ ok: true });
});

app.patch("/api/chats/:jid", requireAuth, async (req, res) => {
  const jid = stripDevice(decodeURIComponent(req.params.jid));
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
  const jid = stripDevice(String(req.body?.jid || ""));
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
  const jid = stripDevice(String(req.query?.jid || req.body?.jid || ""));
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

app.get("/api/channels", requireAuth, async (_req, res) => {
  if (sock && connectionState === "connected") {
    for (const ch of store.channels.values()) {
      if (!ch.name || ch.name === "Channel" || ch.name === ch.jid.split("@")[0]) {
        await hydrateChannelMetadata(ch.jid);
      }
    }
  }
  const list = Array.from(store.channels.values())
    .sort((a, b) => (b.lastPostAt || 0) - (a.lastPostAt || 0));
  res.json({ channels: list });
});

app.get("/api/channels/:jid/messages", requireAuth, async (req, res) => {
  const jid = stripDevice(decodeURIComponent(req.params.jid));
  const channel = await hydrateChannelMetadata(jid);
  if (sock && connectionState === "connected" && typeof sock.newsletterFetchMessages === "function") {
    try {
      const fetched = await sock.newsletterFetchMessages("jid", jid, 100);
      for (const m of fetched || []) {
        recordMessage(m, { isHistory: true });
      }
    } catch {
    }
  }
  const messages = (store.messages.get(jid) || []).slice(-MAX_MESSAGES_PER_CHAT);
  res.json({ channel, messages });
});

app.post("/api/channels/:jid/follow", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const jid = stripDevice(decodeURIComponent(req.params.jid));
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
  const calls = store.calls.map((c) => ({
    ...c,
    name: c.jid ? displayNameForJid(c.jid, "", { allowFallback: false }) : c.name,
    avatarUrl: c.jid ? avatarEndpoint(c.jid) : null,
  }));
  res.json({ calls });
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`ChitChat WhatsApp Bridge listening on port ${PORT}`);
  if (fs.existsSync(AUTH_DIR)) {
    startSocket();
  }
});
