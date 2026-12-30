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

process.on("unhandledRejection", (reason) => {
  const msg = reason?.message || String(reason || "unknown");
  console.warn("Ignored unhandledRejection:", msg);
});

process.on("uncaughtException", (err) => {
  const msg = err?.message || String(err || "unknown");
  console.warn("Ignored uncaughtException:", msg);
});

const PORT = Number(process.env.PORT || 3000);
const BRIDGE_API_KEY = (process.env.BRIDGE_API_KEY || "").trim();
const AUTH_DIR = path.resolve(process.env.AUTH_DIR || "./auth_info");
const STORE_FILE = path.resolve(process.env.STORE_FILE || "./bridge-store.json");
const MEDIA_DIR = path.resolve(process.env.MEDIA_DIR || "./media");
const STICKER_DIR = path.join(MEDIA_DIR, "stickers");
const ALLOWED_ORIGINS = (process.env.ALLOWED_ORIGINS || "*").trim();
const MAX_MESSAGES_PER_CHAT = 200;
const MAX_STICKERS = 200;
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

const retryCounterMap = new Map();
const msgRetryCounterCache = {
  get: (key) => retryCounterMap.get(key),
  set: (key, value) => {
    if (retryCounterMap.size > 4000) retryCounterMap.clear();
    retryCounterMap.set(key, value);
  },
  del: (key) => retryCounterMap.delete(key),
  flushAll: () => retryCounterMap.clear(),
};

const store = {
  chats: new Map(),
  messages: new Map(),
  statuses: new Map(),
  channels: new Map(),
  calls: [],
  contacts: new Map(),
  phonebookNames: new Map(),
  lidToPhone: new Map(),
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

function isLidJid(jid) {
  return String(jid || "").endsWith("@lid");
}

function isGroupJid(jid) {
  return String(jid || "").endsWith("@g.us");
}

function isChannelJid(jid) {
  return String(jid || "").endsWith("@newsletter");
}

function phoneDigits(jidOrPhone) {
  return stripDevice(jidOrPhone).split("@")[0].replace(/[^\d]/g, "");
}

function canonicalDigits(raw) {
  const d = String(raw || "").replace(/[^\d]/g, "");
  if (d.startsWith("0") && d.length >= 9) return `62${d.slice(1)}`;
  return d;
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
  const digits = canonicalDigits(phoneRaw);
  if (digits.length < 7 || digits.length > 15) return null;
  return `${digits}@s.whatsapp.net`;
}

function registerLidMapping(lidRaw, phoneRaw) {
  const lid = stripDevice(lidRaw);
  const phone = stripDevice(phoneRaw);
  if (!lid || !phone) return;
  if (isLidJid(lid) && phone.endsWith("@s.whatsapp.net")) {
    store.lidToPhone.set(lid, phone);
  } else if (isLidJid(phone) && lid.endsWith("@s.whatsapp.net")) {
    store.lidToPhone.set(phone, lid);
  }
}

function resolveCanonicalJid(jidRaw) {
  const clean = stripDevice(jidRaw);
  if (!clean) return "";
  if (isLidJid(clean)) {
    const mapped = store.lidToPhone.get(clean);
    return mapped || clean;
  }
  if (clean.endsWith("@s.whatsapp.net")) {
    const digits = canonicalDigits(clean.split("@")[0]);
    if (digits) return `${digits}@s.whatsapp.net`;
  }
  return clean;
}

function avatarEndpoint(jid) {
  return `/api/avatar/${encodeURIComponent(jid)}`;
}

function pruneUnmappedLidData() {
  for (const [jid] of Array.from(store.chats.entries())) {
    if (isLidJid(jid)) {
      const mapped = store.lidToPhone.get(jid);
      if (mapped && !store.chats.has(mapped)) {
        const old = store.chats.get(jid);
        old.jid = mapped;
        old.phone = phoneDigits(mapped);
        old.avatarUrl = avatarEndpoint(mapped);
        store.chats.set(mapped, old);
      }
      store.chats.delete(jid);
    }
  }
  for (const [id, c] of Array.from(store.contacts.entries())) {
    if (isLidJid(id)) {
      if (c?.phoneNumber) registerLidMapping(id, c.phoneNumber.includes("@") ? c.phoneNumber : `${canonicalDigits(c.phoneNumber)}@s.whatsapp.net`);
      store.contacts.delete(id);
    }
  }
}

function loadStore() {
  try {
    if (!fs.existsSync(STORE_FILE)) return;
    const raw = JSON.parse(fs.readFileSync(STORE_FILE, "utf8"));
    for (const [lid, phone] of Object.entries(raw.lidToPhone || {})) {
      if (lid && phone) store.lidToPhone.set(lid, phone);
    }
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
      if (item?.id && item.savedByUser) store.stickers.set(item.id, item);
    }
    for (const [id, info] of Object.entries(raw.mediaFiles || {})) {
      if (id && info?.path && fs.existsSync(info.path)) store.mediaFiles.set(id, info);
    }
    if (Array.isArray(raw.calls)) store.calls = raw.calls.slice(0, MAX_CALLS);
    pruneUnmappedLidData();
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
        if (!isLidJid(jid)) {
          messagesObj[jid] = list.slice(-MAX_MESSAGES_PER_CHAT);
        }
      }
      const phonebookObj = {};
      for (const [digits, name] of store.phonebookNames.entries()) {
        phonebookObj[digits] = name;
      }
      const lidObj = {};
      for (const [lid, phone] of store.lidToPhone.entries()) {
        lidObj[lid] = phone;
      }
      const mediaObj = {};
      for (const [id, info] of store.mediaFiles.entries()) {
        mediaObj[id] = info;
      }
      const payload = {
        chats: Array.from(store.chats.values()).filter((c) => !isLidJid(c.jid)),
        messages: messagesObj,
        statuses: Array.from(store.statuses.values()).slice(0, 150),
        channels: Array.from(store.channels.values()),
        contacts: Array.from(store.contacts.values()).filter((c) => !isLidJid(c.id)),
        phonebookNames: phonebookObj,
        lidToPhone: lidObj,
        stickers: Array.from(store.stickers.values())
          .filter((s) => s.savedByUser)
          .sort((a, b) => (b.timestamp || 0) - (a.timestamp || 0))
          .slice(0, MAX_STICKERS),
        mediaFiles: mediaObj,
        calls: store.calls.slice(0, MAX_CALLS),
      };
      fs.writeFileSync(STORE_FILE, JSON.stringify(payload));
    } catch {
    }
  }, 1500);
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
  const visibleChatsCount = buildDeduplicatedChats().length;
  return {
    state: connectionState,
    qrRaw,
    qrDataUrl,
    pairingCode,
    lastError,
    user: connectedUser,
    chatsCount: visibleChatsCount,
    statusesCount: store.statuses.size,
    channelsCount: store.channels.size,
    callsCount: store.calls.length,
    contactsCount: buildDeduplicatedContacts().length,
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
  const digits = phoneDigits(resolveCanonicalJid(jid));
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
  const cleanJid = resolveCanonicalJid(jid);
  if (!cleanJid) return "Contact";

  if (isChannelJid(cleanJid)) {
    const ch = store.channels.get(cleanJid);
    if (ch?.name && ch.name !== "Channel") return ch.name;
    if (allowFallback && fallbackName && fallbackName !== "Channel") return fallbackName;
    return ch?.name || cleanJid.split("@")[0];
  }

  if (isGroupJid(cleanJid)) {
    const chat = store.chats.get(cleanJid);
    if (chat?.name && chat.name !== phoneDigits(cleanJid)) return chat.name;
    if (allowFallback && fallbackName) return fallbackName;
    return chat?.name || "WhatsApp Group";
  }

  const savedPhoneName = lookupPhonebookName(cleanJid);
  if (savedPhoneName) return savedPhoneName;

  const contact = store.contacts.get(cleanJid) || store.contacts.get(stripDevice(jid));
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
  if (mime.includes("ogg") || mime.includes("opus")) return "ogg";
  if (mime.includes("mp4")) return mediaType === "audio" || mediaType === "voice" ? "m4a" : "mp4";
  if (mime.includes("webm")) return "webm";
  if (mime.includes("mpeg") || mime.includes("mp3")) return "mp3";
  if (mime.includes("pdf")) return "pdf";
  return mediaType === "image" ? "jpg"
    : mediaType === "video" ? "mp4"
    : mediaType === "voice" || mediaType === "audio" ? "ogg"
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
    message.documentWithCaptionMessage?.message ||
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
  if (inner.documentMessage) {
    const doc = inner.documentMessage;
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
    const info = await saveBufferMedia(mediaId, buffer, parsed.mimetype, parsed.mediaType);
    return info;
  } catch {
    return null;
  }
}

function buildPictureUrl(picObj) {
  if (!picObj) return null;
  if (typeof picObj === "string" && picObj.startsWith("http")) return picObj;
  if (typeof picObj.url === "string" && picObj.url.startsWith("http")) return picObj.url;
  if (typeof picObj.direct_path === "string" && picObj.direct_path.startsWith("/")) {
    return `https://pps.whatsapp.net${picObj.direct_path}`;
  }
  return null;
}

async function hydrateChannelMetadata(jid) {
  if (!sock || !isChannelJid(jid)) return store.channels.get(jid) || null;
  if (typeof sock.newsletterMetadata !== "function") return store.channels.get(jid) || null;
  let meta = null;
  try {
    meta = await sock.newsletterMetadata("jid", jid);
  } catch {
    try {
      meta = await sock.newsletterMetadata("direct", jid);
    } catch {
      meta = null;
    }
  }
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
  const picUrl = buildPictureUrl(meta.thread_metadata?.picture) || buildPictureUrl(meta.thread_metadata?.preview);
  if (picUrl) {
    avatarCache.set(jid, { url: picUrl, expiresAt: Date.now() + 60 * 60 * 1000 });
  }
  const updated = {
    ...prev,
    name: metaName && String(metaName).trim() ? String(metaName).trim() : prev.name,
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
}

async function fetchChannelHistory(jid, count = 80) {
  if (!sock || connectionState !== "connected" || !isChannelJid(jid)) return [];
  if (typeof sock.newsletterFetchMessages !== "function") return [];
  let raw = null;
  try {
    raw = await sock.newsletterFetchMessages(jid, count);
  } catch {
    try {
      raw = await sock.newsletterFetchMessages("jid", jid, count);
    } catch {
      return [];
    }
  }
  const list = Array.isArray(raw)
    ? raw
    : Array.isArray(raw?.messages)
      ? raw.messages
      : Array.isArray(raw?.newsletter_messages)
        ? raw.newsletter_messages
        : [];
  const saved = [];
  for (const item of list) {
    const normalizedMsg = item?.key
      ? item
      : {
        key: {
          remoteJid: jid,
          id: String(item?.server_id || item?.id || `${Date.now()}_${Math.random().toString(36).slice(2, 6)}`),
          fromMe: false,
        },
        message: item?.message || item?.content || null,
        messageTimestamp: item?.timestamp || item?.creation_time || item?.t || Date.now(),
      };
    if (normalizedMsg.message) {
      const rec = recordMessage(normalizedMsg, { isHistory: true });
      if (rec) saved.push(rec);
    }
  }
  return saved;
}

async function hydrateAllGroupsAndChannels() {
  if (!sock || connectionState !== "connected") return;
  try {
    if (typeof sock.groupFetchAllParticipating === "function") {
      const groups = await sock.groupFetchAllParticipating();
      for (const [jid, meta] of Object.entries(groups || {})) {
        if (!isGroupJid(jid)) continue;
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
      broadcast("chats_synced", buildDeduplicatedChats());
    }
  } catch (err) {
    console.warn("Group metadata sync skipped:", err?.message || err);
  }

  for (const jid of Array.from(store.channels.keys())) {
    await hydrateChannelMetadata(jid);
    await fetchChannelHistory(jid, 40);
  }
}

function buildDeduplicatedChats() {
  const now = Date.now();
  const merged = new Map();
  for (const chat of store.chats.values()) {
    const canonJid = resolveCanonicalJid(chat.jid);
    if (!canonJid || isLidJid(canonJid) || isChannelJid(canonJid) || canonJid === "status@broadcast") {
      continue;
    }
    const key = isGroupJid(canonJid) ? canonJid : canonicalDigits(phoneDigits(canonJid));
    if (!key) continue;
    const resolvedName = isGroupJid(canonJid)
      ? chat.name
      : displayNameForJid(canonJid, "", { allowFallback: false });
    const existing = merged.get(key);
    const normalized = {
      ...chat,
      jid: canonJid,
      phone: isGroupJid(canonJid) ? phoneDigits(canonJid) : key,
      name: resolvedName,
      avatarUrl: avatarEndpoint(canonJid),
      typing: now - (store.typing.get(canonJid) || 0) < 12000,
    };
    if (!existing) {
      merged.set(key, normalized);
    } else {
      merged.set(key, {
        ...existing,
        unreadCount: Math.max(existing.unreadCount || 0, normalized.unreadCount || 0),
        pinned: Boolean(existing.pinned || normalized.pinned),
        archived: Boolean(existing.archived && normalized.archived),
        muted: Boolean(existing.muted || normalized.muted),
        typing: Boolean(existing.typing || normalized.typing),
        lastMessage: (normalized.lastMessageAt || 0) >= (existing.lastMessageAt || 0) ? normalized.lastMessage : existing.lastMessage,
        lastSenderName: (normalized.lastMessageAt || 0) >= (existing.lastMessageAt || 0) ? normalized.lastSenderName : existing.lastSenderName,
        lastFromMe: (normalized.lastMessageAt || 0) >= (existing.lastMessageAt || 0) ? normalized.lastFromMe : existing.lastFromMe,
        lastMessageAt: Math.max(existing.lastMessageAt || 0, normalized.lastMessageAt || 0),
        name: existing.name !== existing.phone ? existing.name : normalized.name,
      });
    }
  }
  return Array.from(merged.values()).sort((a, b) => {
    if (Boolean(a.pinned) !== Boolean(b.pinned)) return a.pinned ? -1 : 1;
    return (b.lastMessageAt || 0) - (a.lastMessageAt || 0);
  });
}

function buildDeduplicatedContacts() {
  const byDigits = new Map();
  for (const [rawJid, c] of store.contacts.entries()) {
    const canonJid = resolveCanonicalJid(rawJid);
    if (!canonJid || isLidJid(canonJid) || isGroupJid(canonJid) || isChannelJid(canonJid) || canonJid === "status@broadcast") {
      continue;
    }
    const digits = canonicalDigits(phoneDigits(canonJid));
    if (!digits || digits.length < 7) continue;
    const savedName = lookupPhonebookName(canonJid);
    const waName = c?.name && !isOwnNameCandidate(c.name) ? c.name : "";
    const waNotify = c?.notify && !isOwnNameCandidate(c.notify) ? c.notify : "";
    const bestName = savedName || waName || waNotify || digits;
    const isSaved = Boolean(savedName || waName);
    const prev = byDigits.get(digits);
    if (!prev || (isSaved && !prev.saved) || (prev.name === digits && bestName !== digits)) {
      byDigits.set(digits, {
        jid: `${digits}@s.whatsapp.net`,
        phone: digits,
        name: bestName,
        saved: isSaved,
        avatarUrl: avatarEndpoint(`${digits}@s.whatsapp.net`),
      });
    }
  }
  for (const [rawDigits, name] of store.phonebookNames.entries()) {
    const digits = canonicalDigits(rawDigits);
    if (!digits || digits.length < 7 || !name) continue;
    const jid = `${digits}@s.whatsapp.net`;
    byDigits.set(digits, {
      jid,
      phone: digits,
      name,
      saved: true,
      avatarUrl: avatarEndpoint(jid),
    });
  }
  return Array.from(byDigits.values()).sort((a, b) => a.name.localeCompare(b.name));
}

function refreshAllResolvedNames() {
  pruneUnmappedLidData();
  for (const [jid, chat] of store.chats.entries()) {
    if (!chat.isGroup) {
      chat.name = displayNameForJid(jid, "", { allowFallback: false });
      chat.avatarUrl = avatarEndpoint(jid);
      store.chats.set(jid, chat);
    }
  }
  for (const call of store.calls) {
    if (call.jid) {
      const canon = resolveCanonicalJid(call.jid);
      call.jid = canon;
      call.name = displayNameForJid(canon, "", { allowFallback: false });
      call.avatarUrl = avatarEndpoint(canon);
    }
  }
  for (const [id, st] of store.statuses.entries()) {
    if (!st.fromMe && st.senderJid) {
      const canon = resolveCanonicalJid(st.senderJid);
      st.senderJid = canon;
      st.senderName = displayNameForJid(canon, "", { allowFallback: false });
      st.avatarUrl = avatarEndpoint(canon);
      store.statuses.set(id, st);
    }
  }
  scheduleSave();
  broadcast("chats_synced", buildDeduplicatedChats());
}

function recordContactObject(c) {
  if (!c?.id) return;
  const rawId = stripDevice(c.id);
  const rawLid = c.lid ? stripDevice(c.lid) : (isLidJid(rawId) ? rawId : "");
  const rawPhone = c.phoneNumber
    ? (String(c.phoneNumber).includes("@") ? stripDevice(c.phoneNumber) : `${canonicalDigits(c.phoneNumber)}@s.whatsapp.net`)
    : (rawId.endsWith("@s.whatsapp.net") ? rawId : "");
  if (rawLid && rawPhone) registerLidMapping(rawLid, rawPhone);
  const canonId = resolveCanonicalJid(rawPhone || rawId);
  if (!canonId || isLidJid(canonId) || isGroupJid(canonId) || isChannelJid(canonId)) return;
  const prev = store.contacts.get(canonId) || { id: canonId };
  const merged = { ...prev, ...c, id: canonId };
  if (isOwnNameCandidate(merged.name)) delete merged.name;
  if (isOwnNameCandidate(merged.notify)) delete merged.notify;
  store.contacts.set(canonId, merged);
}

function recordMessage(msg, { isHistory = false } = {}) {
  const key = msg?.key || {};
  if (key.remoteJid && key.remoteJidAlt) registerLidMapping(key.remoteJid, key.remoteJidAlt);
  if (key.participant && key.participantAlt) registerLidMapping(key.participant, key.participantAlt);

  const rawRemote = stripDevice(key.remoteJid || "");
  if (!rawRemote) return null;

  const jid = rawRemote === "status@broadcast" ? rawRemote : resolveCanonicalJid(rawRemote);
  if (!jid || (isLidJid(jid) && jid !== "status@broadcast")) return null;

  if (msg.message?.reactionMessage) {
    const reactKey = msg.message.reactionMessage.key;
    const emoji = msg.message.reactionMessage.text || "";
    const targetJid = resolveCanonicalJid(reactKey?.remoteJid || jid);
    const targetId = reactKey?.id;
    const actor = key.fromMe ? (connectedUser?.id || "me") : resolveCanonicalJid(key.participant || jid);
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
  const senderJid = fromMe
    ? (connectedUser?.id || "me")
    : resolveCanonicalJid(key.participant || jid);
  const incomingPushName = !fromMe && msg.pushName && !isOwnNameCandidate(msg.pushName) ? msg.pushName : "";

  if (!fromMe && incomingPushName && senderJid.endsWith("@s.whatsapp.net")) {
    const prevContact = store.contacts.get(senderJid) || { id: senderJid };
    if (!prevContact.notify) {
      prevContact.notify = incomingPushName;
      store.contacts.set(senderJid, prevContact);
    }
  }

  const senderName = fromMe ? "You" : displayNameForJid(senderJid, incomingPushName, { allowFallback: true });
  const msgId = key.id || `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;

  if (parsed.hasMedia) {
    if (rawMessages.size > 3000) rawMessages.clear();
    rawMessages.set(msgId, msg);
    rawMessages.set(`${jid}:${msgId}`, msg);
  }

  const mediaUrl = parsed.hasMedia
    ? `/api/media/${encodeURIComponent(msgId)}?jid=${encodeURIComponent(jid)}`
    : null;

  if (jid === "status@broadcast") {
    const bgInt = msg.message?.extendedTextMessage?.backgroundArgb;
    const statusItem = {
      id: msgId,
      senderJid,
      senderName: fromMe ? (connectedUser?.name || "You") : senderName,
      text: parsed.text,
      mediaType: parsed.mediaType,
      mediaUrl,
      avatarUrl: fromMe ? (connectedUser?.id ? avatarEndpoint(connectedUser.id) : null) : avatarEndpoint(senderJid),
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

  if (isChannelJid(jid)) {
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
    isGroup: isGroupJid(jid),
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
  const fromJid = resolveCanonicalJid(rawCall.from || rawCall.chatId || "");
  const peerJid = resolveCanonicalJid(rawCall.chatId || rawCall.from || "");
  if (!peerJid && !fromJid) return null;
  const id = rawCall.id || rawCall.callId || `${peerJid}_${toTimestampMs(rawCall.date || rawCall.timestamp)}`;
  const myDigits = phoneDigits(connectedUser?.id || "");
  const fromDigits = phoneDigits(fromJid);
  const isOutgoing = Boolean(rawCall.fromMe) || (myDigits && fromDigits && myDigits === fromDigits);
  const targetJid = isOutgoing ? peerJid : fromJid;
  if (isLidJid(targetJid)) return null;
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
    isGroup: Boolean(rawCall.isGroup || isGroupJid(targetJid)),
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
      shouldIgnoreJid: (jid) => !jid || jid === "broadcast",
      msgRetryCounterCache,
      getMessage: async (key) => {
        const list = store.messages.get(resolveCanonicalJid(key?.remoteJid || "")) || [];
        const match = list.find((m) => m.id === key?.id);
        return match?.text ? { conversation: match.text } : undefined;
      },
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
        }, 1500);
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
      for (const c of contacts || []) recordContactObject(c);
      refreshAllResolvedNames();
    });

    sock.ev.on("contacts.update", (updates) => {
      for (const c of updates || []) recordContactObject(c);
      refreshAllResolvedNames();
    });

    sock.ev.on("groups.upsert", (groups) => {
      for (const g of groups || []) {
        const jid = stripDevice(g?.id || "");
        if (!isGroupJid(jid)) continue;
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
      }
      scheduleSave();
      broadcast("chats_synced", buildDeduplicatedChats());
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
        if (ch?.lidJid && ch?.pnJid) registerLidMapping(ch.lidJid, ch.pnJid);
        const jid = resolveCanonicalJid(ch?.id || "");
        if (!jid || jid === "status@broadcast" || isLidJid(jid)) continue;
        if (isChannelJid(jid)) {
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
          isGroup: isGroupJid(jid),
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
        if (isGroupJid(jid) && ch.name) prev.name = ch.name;
        else if (!isGroupJid(jid)) prev.name = displayNameForJid(jid, ch.name || "", { allowFallback: true });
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
      broadcast("chats_synced", buildDeduplicatedChats());
    });

    sock.ev.on("chats.update", (updates) => {
      for (const ch of updates || []) {
        const jid = resolveCanonicalJid(ch?.id || "");
        if (!jid || isLidJid(jid) || !store.chats.has(jid)) continue;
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
      for (const c of contacts || []) recordContactObject(c);
      for (const ch of chats || []) {
        if (ch?.lidJid && ch?.pnJid) registerLidMapping(ch.lidJid, ch.pnJid);
        const jid = resolveCanonicalJid(ch?.id || "");
        if (!jid || jid === "status@broadcast" || isLidJid(jid)) continue;
        if (isChannelJid(jid)) {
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
        const name = isGroupJid(jid)
          ? (ch.name || prev?.name || "WhatsApp Group")
          : displayNameForJid(jid, ch.name || "", { allowFallback: true });
        store.chats.set(jid, {
          jid,
          name,
          phone: phoneDigits(jid),
          isGroup: isGroupJid(jid),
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
      pruneUnmappedLidData();
      scheduleSave();
      broadcast("chats_synced", buildDeduplicatedChats());
    });

    sock.ev.on("messages.upsert", ({ messages, type }) => {
      for (const m of messages || []) {
        const saved = recordMessage(m, { isHistory: false });
        const rawJid = stripDevice(m.key?.remoteJid || "");
        const jid = rawJid === "status@broadcast" ? rawJid : resolveCanonicalJid(rawJid);
        if (saved && type === "notify" && !m.key?.fromMe && jid && jid !== "status@broadcast" && !isChannelJid(jid) && !isLidJid(jid)) {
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
        const jid = resolveCanonicalJid(item.key?.remoteJid || "");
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
      const cleanId = resolveCanonicalJid(id);
      if (isLidJid(cleanId)) return;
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
  store.lidToPhone.clear();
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
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  const cached = avatarCache.get(jid);
  if (cached && cached.expiresAt > Date.now()) {
    if (!cached.url) return res.status(404).end();
    return res.redirect(302, cached.url);
  }
  if (!sock || connectionState !== "connected") return res.status(404).end();
  if (isChannelJid(jid)) {
    await hydrateChannelMetadata(jid);
    const chCached = avatarCache.get(jid);
    if (chCached?.url) return res.redirect(302, chCached.url);
  }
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
  const jidHint = req.query.jid ? resolveCanonicalJid(String(req.query.jid)) : null;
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
    .filter((s) => s.savedByUser)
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
      savedByUser: true,
    };
    store.stickers.set(id, entry);
    scheduleSave();
    broadcast("sticker_added", entry);
    res.json({ ok: true, sticker: entry });
  } catch (err) {
    res.status(500).json({ error: err?.message || "Failed to save sticker." });
  }
});

app.delete("/api/stickers/:id", requireAuth, (req, res) => {
  const id = decodeURIComponent(req.params.id);
  store.stickers.delete(id);
  scheduleSave();
  res.json({ ok: true });
});

app.get("/api/contacts", requireAuth, (_req, res) => {
  res.json({ contacts: buildDeduplicatedContacts() });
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
  res.json({ chats: buildDeduplicatedChats() });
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
        jid = resolveCanonicalJid(checked[0].jid);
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
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  const limit = Math.min(Math.max(Number(req.query.limit || 200), 1), MAX_MESSAGES_PER_CHAT);
  if (isChannelJid(jid)) {
    await fetchChannelHistory(jid, 80);
  }
  const list = (store.messages.get(jid) || []).slice(-limit);
  res.json({ messages: list });
});

app.post("/api/chats/:jid/messages", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  if (isChannelJid(jid)) {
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
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  if (isChannelJid(jid)) {
    const ch = store.channels.get(jid) || (await hydrateChannelMetadata(jid));
    if (!ch?.isAdmin) {
      return res.status(403).json({ error: "Only channel admins can send media to this channel." });
    }
  }
  const mediaType = String(req.body?.mediaType || "").toLowerCase();
  const base64 = String(req.body?.base64 || "").trim();
  const stickerId = req.body?.stickerId ? String(req.body.stickerId) : null;
  const rawMime = String(req.body?.mimetype || "").trim().toLowerCase();
  const caption = String(req.body?.caption || "").trim().slice(0, 1024);
  const fileName = String(req.body?.fileName || "file").trim().slice(0, 120);
  const requestedPtt = Boolean(req.body?.ptt);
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
    let savedMime = rawMime;
    if (mediaType === "image") {
      savedMime = rawMime || "image/jpeg";
      content = { image: buffer, caption: caption || undefined, mimetype: savedMime };
    } else if (mediaType === "video") {
      savedMime = rawMime || "video/mp4";
      content = { video: buffer, caption: caption || undefined, mimetype: savedMime };
    } else if (mediaType === "voice" || mediaType === "audio") {
      const isOggOpus = rawMime.includes("ogg") || rawMime.includes("opus");
      if (mediaType === "voice" && isOggOpus) {
        savedMime = "audio/ogg; codecs=opus";
        content = { audio: buffer, ptt: true, mimetype: savedMime };
      } else {
        savedMime = rawMime || "audio/mp4";
        content = { audio: buffer, ptt: requestedPtt && isOggOpus, mimetype: savedMime };
      }
    } else if (mediaType === "sticker") {
      savedMime = "image/webp";
      content = { sticker: buffer, mimetype: savedMime };
    } else {
      savedMime = rawMime || "application/octet-stream";
      content = { document: buffer, mimetype: savedMime, fileName, caption: caption || undefined };
    }
    const sent = await sock.sendMessage(jid, content, options);
    const saved = recordMessage(sent);
    if (saved?.id) {
      await saveBufferMedia(saved.id, buffer, savedMime, mediaType);
    }
    res.json({ ok: true, message: saved });
  } catch (err) {
    res.status(500).json({ error: err?.message || "Failed to send media." });
  }
});

app.post("/api/chats/:jid/read", requireAuth, async (req, res) => {
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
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
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  if (sock && connectionState === "connected") {
    try {
      await sock.sendPresenceUpdate(req.body?.typing ? "composing" : "paused", jid);
    } catch {
    }
  }
  res.json({ ok: true });
});

app.patch("/api/chats/:jid", requireAuth, async (req, res) => {
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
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
  const jid = resolveCanonicalJid(String(req.body?.jid || ""));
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
  const jid = resolveCanonicalJid(String(req.query?.jid || req.body?.jid || ""));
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
  const cutoff = Date.now() - 48 * 60 * 60 * 1000;
  const list = Array.from(store.statuses.values())
    .filter((s) => (s.timestamp || 0) >= cutoff)
    .map((s) => {
      const canon = s.senderJid ? resolveCanonicalJid(s.senderJid) : s.senderJid;
      return {
        ...s,
        senderJid: canon,
        senderName: s.fromMe ? (connectedUser?.name || "You") : displayNameForJid(canon, s.senderName || "", { allowFallback: true }),
        avatarUrl: canon && !isLidJid(canon) ? avatarEndpoint(canon) : null,
      };
    })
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
    .map((ch) => ({ ...ch, avatarUrl: avatarEndpoint(ch.jid) }))
    .sort((a, b) => (b.lastPostAt || 0) - (a.lastPostAt || 0));
  res.json({ channels: list });
});

app.get("/api/channels/:jid/messages", requireAuth, async (req, res) => {
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  const channel = await hydrateChannelMetadata(jid);
  await fetchChannelHistory(jid, 100);
  const messages = (store.messages.get(jid) || []).slice(-MAX_MESSAGES_PER_CHAT);
  res.json({ channel, messages });
});

app.post("/api/channels/:jid/follow", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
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
  const calls = store.calls
    .filter((c) => !isLidJid(c.jid))
    .map((c) => {
      const canon = resolveCanonicalJid(c.jid);
      return {
        ...c,
        jid: canon,
        name: canon ? displayNameForJid(canon, "", { allowFallback: false }) : c.name,
        avatarUrl: canon ? avatarEndpoint(canon) : null,
      };
    });
  res.json({ calls });
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`ChitChat WhatsApp Bridge listening on port ${PORT}`);
  if (fs.existsSync(AUTH_DIR)) {
    startSocket();
  }
});
