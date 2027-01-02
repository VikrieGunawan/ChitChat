import "dotenv/config";
import { execFile, execFileSync } from "child_process";
import cors from "cors";
import crypto from "crypto";
import express from "express";
import fs from "fs";
import http from "http";
import os from "os";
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
  getContentType,
  normalizeMessageContent,
  useMultiFileAuthState,
} from "@whiskeysockets/baileys";

const recentLogs = [];
const MAX_LOGS = 250;
function pushLog(level, args) {
  const text = args
    .map((a) => {
      if (typeof a === "string") return a;
      try { return JSON.stringify(a); } catch { return String(a); }
    })
    .join(" ");
  recentLogs.push({ ts: Date.now(), level, text: text.slice(0, 600) });
  if (recentLogs.length > MAX_LOGS) recentLogs.splice(0, recentLogs.length - MAX_LOGS);
}
const origLog = console.log.bind(console);
const origWarn = console.warn.bind(console);
const origError = console.error.bind(console);
console.log = (...args) => { pushLog("info", args); origLog(...args); };
console.warn = (...args) => { pushLog("warn", args); origWarn(...args); };
console.error = (...args) => { pushLog("error", args); origError(...args); };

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
const stickerRawMessages = new Map();
const transcodeAttemptedIds = new Set();
const typingClearTimers = new Map();
const TYPING_TTL_MS = 4000;
const avatarCache = new Map();
const avatarVersions = new Map();
const lastContactImgUrl = new Map();
const channelFetchCooldown = new Map();
const channelLastError = new Map();
const lastServerUnreadAt = new Map();
const blocklistCache = { set: new Set(), expiresAt: 0 };
const businessProfileCache = new Map();
const stickerDownloadsInFlight = new Set();
const mediaDownloadsInFlight = new Map();
const seenMessageIds = new Set();
const lastLocalReadAt = new Map();
const unreadNotifyIdsByChat = new Map();
const channelPreviewCache = new Map();
const mediaReuploadCooldown = new Map();
let stickerSyncInFlight = false;

let hasFfmpeg = false;
try {
  execFileSync("ffmpeg", ["-version"], { stdio: "ignore", timeout: 3000 });
  hasFfmpeg = true;
} catch {
  hasFfmpeg = false;
}

function bytesToBase64(val) {
  if (!val) return null;
  if (typeof val === "string") return val;
  if (Buffer.isBuffer(val)) return val.toString("base64");
  if (val instanceof Uint8Array) return Buffer.from(val).toString("base64");
  if (Array.isArray(val)) return Buffer.from(val).toString("base64");
  if (typeof val === "object" && val.type === "Buffer" && Array.isArray(val.data)) {
    return Buffer.from(val.data).toString("base64");
  }
  if (typeof val === "object") {
    const keys = Object.keys(val);
    if (keys.length > 0 && keys.every((k) => /^\d+$/.test(k))) {
      const sorted = keys.map(Number).sort((a, b) => a - b);
      return Buffer.from(sorted.map((i) => val[i])).toString("base64");
    }
  }
  return null;
}

function toBufferStrict(val) {
  if (!val) return null;
  if (Buffer.isBuffer(val)) return val;
  if (val instanceof Uint8Array) return Buffer.from(val);
  if (Array.isArray(val)) return Buffer.from(val);
  if (typeof val === "string") {
    try {
      return Buffer.from(val, "base64");
    } catch {
      return null;
    }
  }
  if (typeof val === "object" && val.type === "Buffer" && Array.isArray(val.data)) {
    return Buffer.from(val.data);
  }
  if (typeof val === "object") {
    const keys = Object.keys(val);
    if (keys.length > 0 && keys.every((k) => /^\d+$/.test(k))) {
      const sorted = keys.map(Number).sort((a, b) => a - b);
      return Buffer.from(sorted.map((i) => val[i]));
    }
  }
  return null;
}

function extractDownloadMediaNode(rawMsg) {
  if (!rawMsg?.message) return { node: null, isLottie: false, kind: "unknown" };
  const unwrapped = unwrapStatusMessage(rawMsg.message);
  const normalized = normalizeMessageContent(rawMsg.message) || unwrapped || rawMsg.message;
  const lottieStk = unwrapped?.lottieStickerMessage?.message?.stickerMessage || normalized?.lottieStickerMessage?.message?.stickerMessage;
  if (lottieStk) return { node: lottieStk, isLottie: true, kind: "sticker" };
  if (unwrapped?.stickerMessage || normalized?.stickerMessage) {
    return { node: unwrapped?.stickerMessage || normalized?.stickerMessage, isLottie: false, kind: "sticker" };
  }
  if (unwrapped?.imageMessage || normalized?.imageMessage) {
    return { node: unwrapped?.imageMessage || normalized?.imageMessage, isLottie: false, kind: "image" };
  }
  if (unwrapped?.videoMessage || normalized?.videoMessage) {
    return { node: unwrapped?.videoMessage || normalized?.videoMessage, isLottie: false, kind: "video" };
  }
  if (unwrapped?.audioMessage || normalized?.audioMessage) {
    return { node: unwrapped?.audioMessage || normalized?.audioMessage, isLottie: false, kind: "audio" };
  }
  if (unwrapped?.documentMessage || normalized?.documentMessage) {
    return { node: unwrapped?.documentMessage || normalized?.documentMessage, isLottie: false, kind: "document" };
  }
  return { node: null, isLottie: false, kind: "unknown" };
}

function waHkdfInfo(mediaType) {
  switch (mediaType) {
    case "video":
      return "WhatsApp Video Keys";
    case "audio":
    case "voice":
      return "WhatsApp Audio Keys";
    case "document":
      return "WhatsApp Document Keys";
    case "sticker":
    case "image":
    default:
      return "WhatsApp Image Keys";
  }
}

async function downloadWhatsAppMediaVerified(mediaId, rawMsg, mediaType, label = "fallback") {
  const { node, isLottie } = extractDownloadMediaNode(rawMsg);
  if (!node) return null;
  const mediaKey = toBufferStrict(node.mediaKey);
  const encShaExpected = toBufferStrict(node.fileEncSha256);
  const fileShaExpected = toBufferStrict(node.fileSha256);
  const directPath = typeof node.directPath === "string" && node.directPath.startsWith("/") ? node.directPath : "";
  const directUrl = directPath ? `https://mmg.whatsapp.net${directPath}` : "";
  const rawUrl = typeof node.url === "string" && node.url.startsWith("http") ? node.url : "";
  const candidates = [];
  if (directUrl) candidates.push({ source: "directPath", url: directUrl });
  if (rawUrl && rawUrl !== directUrl) candidates.push({ source: "url", url: rawUrl });

  let urlHost = "none";
  if (rawUrl) {
    try { urlHost = new URL(rawUrl).host; } catch { urlHost = "invalid"; }
  }
  const dpPrefix = directPath ? directPath.slice(0, 24) : "none";
  const expEncHex = encShaExpected && encShaExpected.length >= 6 ? encShaExpected.subarray(0, 6).toString("hex") : "none";
  const mkt = toNumericLong(node.mediaKeyTimestamp) || 0;
  const msgTs = toTimestampMs(rawMsg.messageTimestamp, 0);
  let oeHex = "none";
  const sampleUrl = directUrl || rawUrl;
  if (sampleUrl) {
    try { oeHex = new URL(sampleUrl).searchParams.get("oe") || "none"; } catch { oeHex = "none"; }
  }
  console.warn(
    `Media diag ${mediaId} (${label}): type=${mediaType} isLottie=${isLottie} isAnim=${Boolean(node.isAnimated)} mime=${node.mimetype || "none"} expectedLen=${toNumericLong(node.fileLength) || 0} keyLen=${mediaKey?.length || 0} encShaLen=${encShaExpected?.length || 0} shaLen=${fileShaExpected?.length || 0} expEnc=${expEncHex} urlHost=${urlHost} dpPrefix=${dpPrefix} oe=${oeHex} mkt=${mkt} msgTs=${msgTs} hasThumb=${Boolean(node.pngThumbnail)} participant=${rawMsg.key?.participant || "none"} fromMe=${Boolean(rawMsg.key?.fromMe)}`,
  );

  if (!mediaKey || mediaKey.length !== 32 || candidates.length === 0) {
    return null;
  }

  const expanded = Buffer.from(
    crypto.hkdfSync("sha256", mediaKey, Buffer.alloc(32), Buffer.from(waHkdfInfo(mediaType), "utf8"), 112),
  );
  const iv = expanded.subarray(0, 16);
  const cipherKey = expanded.subarray(16, 48);
  const macKey = expanded.subarray(48, 80);

  for (const cand of candidates) {
    try {
      const resp = await withTimeout(
        fetch(cand.url, {
          headers: {
            Origin: "https://web.whatsapp.com",
            "User-Agent": "WhatsApp/2.2412.54 Mozilla/5.0",
            "Accept-Encoding": "identity",
          },
        }),
        20_000,
        `fetch-${cand.source}`,
      );
      const ct = resp.headers.get("content-type") || "none";
      const ce = resp.headers.get("content-encoding") || "none";
      const cl = resp.headers.get("content-length") || "none";
      const arr = await resp.arrayBuffer();
      const body = Buffer.from(arr);
      if (!resp.ok || body.length <= 10) {
        console.warn(`Media fetch ${mediaId} [${cand.source}]: status=${resp.status} bytes=${body.length} ct=${ct} ce=${ce} cl=${cl}`);
        continue;
      }
      const actualEncSha = crypto.createHash("sha256").update(body).digest();
      const actEncHex = actualEncSha.subarray(0, 6).toString("hex");
      const headHex = body.subarray(0, 8).toString("hex");
      const encShaMatch = encShaExpected && encShaExpected.length === 32
        ? crypto.timingSafeEqual(actualEncSha, encShaExpected)
        : null;
      const fileBytes = body.subarray(0, body.length - 10);
      const expectedMac = body.subarray(body.length - 10);
      const actualMac = crypto.createHmac("sha256", macKey).update(Buffer.concat([iv, fileBytes])).digest().subarray(0, 10);
      const macMatch = crypto.timingSafeEqual(actualMac, expectedMac);
      const lm = !macMatch ? (resp.headers.get("last-modified") || "none") : "";
      const xMedia = !macMatch ? (resp.headers.get("x-fb-trip-id") || resp.headers.get("x-cache") || "") : "";
      console.warn(
        `Media fetch ${mediaId} [${cand.source}]: status=${resp.status} bytes=${body.length} ct=${ct} ce=${ce} cl=${cl} head=${headHex} actEnc=${actEncHex} expEnc=${expEncHex} encShaMatch=${encShaMatch} macMatch=${macMatch}${!macMatch ? ` lm=${lm}${xMedia ? ` cache=${xMedia}` : ""}` : ""}`,
      );
      if (!macMatch) continue;
      const decipher = crypto.createDecipheriv("aes-256-cbc", cipherKey, iv);
      const plain = Buffer.concat([decipher.update(fileBytes), decipher.final()]);
      if (fileShaExpected && fileShaExpected.length === 32) {
        const plainSha = crypto.createHash("sha256").update(plain).digest();
        if (!crypto.timingSafeEqual(plainSha, fileShaExpected)) {
          console.warn(`Media plain SHA mismatch ${mediaId} [${cand.source}]`);
          continue;
        }
      }
      return plain;
    } catch (err) {
      console.warn(`Media fetch ${mediaId} [${cand.source}] error:`, err?.message || err);
    }
  }
  return null;
}

function shouldRetryMediaReupload(err) {
  const msg = String(err?.message || err || "").toLowerCase();
  return (
    msg.includes("mac mismatch") ||
    msg.includes("truncated") ||
    msg.includes("malformed") ||
    msg.includes("404") ||
    msg.includes("410") ||
    msg.includes("403") ||
    msg.includes("empty")
  );
}

function serializeStickerMeta(rawMsg, jid) {
  if (!rawMsg?.message) return null;
  const unwrapped = unwrapStatusMessage(rawMsg.message);
  const content = normalizeMessageContent(rawMsg.message) || unwrapped || rawMsg.message;
  const lottieStk = unwrapped?.lottieStickerMessage?.message?.stickerMessage || content?.lottieStickerMessage?.message?.stickerMessage;
  const stk = unwrapped?.stickerMessage || content?.stickerMessage || lottieStk;
  if (!stk || (!stk.url && !stk.directPath)) return null;
  const mediaKey = bytesToBase64(stk.mediaKey);
  if (!mediaKey) return null;
  const id = rawMsg.key?.id || "";
  if (!id) return null;
  return {
    id,
    jid: jid || resolveCanonicalJid(rawMsg.key?.remoteJid || ""),
    key: {
      remoteJid: rawMsg.key?.remoteJid || jid || "",
      id,
      fromMe: Boolean(rawMsg.key?.fromMe),
      ...(rawMsg.key?.participant ? { participant: rawMsg.key.participant } : {}),
    },
    messageTimestamp: toTimestampMs(rawMsg.messageTimestamp, Date.now()),
    isLottie: Boolean(lottieStk),
    stickerMessage: {
      url: stk.url || undefined,
      directPath: stk.directPath || undefined,
      mediaKey,
      fileSha256: bytesToBase64(stk.fileSha256) || undefined,
      fileEncSha256: bytesToBase64(stk.fileEncSha256) || undefined,
      mimetype: stk.mimetype || "image/webp",
      fileLength: toNumericLong(stk.fileLength) || undefined,
      height: Number(stk.height || 0) || undefined,
      width: Number(stk.width || 0) || undefined,
      isAnimated: Boolean(stk.isAnimated),
      mediaKeyTimestamp: toNumericLong(stk.mediaKeyTimestamp) || undefined,
    },
  };
}

function deserializeStickerMeta(meta) {
  if (!meta?.stickerMessage?.mediaKey || !meta?.id) return null;
  const stk = meta.stickerMessage;
  const mediaKey = Buffer.from(stk.mediaKey, "base64");
  const stickerPayload = {
    ...(stk.url ? { url: stk.url } : {}),
    ...(stk.directPath ? { directPath: stk.directPath } : {}),
    mediaKey,
    ...(stk.fileSha256 ? { fileSha256: Buffer.from(stk.fileSha256, "base64") } : {}),
    ...(stk.fileEncSha256 ? { fileEncSha256: Buffer.from(stk.fileEncSha256, "base64") } : {}),
    mimetype: stk.mimetype || "image/webp",
    ...(stk.fileLength ? { fileLength: stk.fileLength } : {}),
    ...(stk.height ? { height: stk.height } : {}),
    ...(stk.width ? { width: stk.width } : {}),
    isAnimated: Boolean(stk.isAnimated),
    ...(stk.mediaKeyTimestamp ? { mediaKeyTimestamp: stk.mediaKeyTimestamp } : {}),
  };
  return {
    key: {
      remoteJid: meta.key?.remoteJid || meta.jid || "",
      id: meta.id,
      fromMe: Boolean(meta.key?.fromMe),
      ...(meta.key?.participant ? { participant: meta.key.participant } : {}),
    },
    messageTimestamp: Math.floor(toTimestampMs(meta.messageTimestamp, Date.now()) / 1000),
    message: meta.isLottie
      ? { lottieStickerMessage: { message: { stickerMessage: stickerPayload } } }
      : { stickerMessage: stickerPayload },
  };
}

function saveStickerMetaEntry(msgId, jid, msg) {
  const meta = serializeStickerMeta(msg, jid);
  if (!meta) return;
  store.stickerMeta.set(msgId, meta);
  if (store.stickerMeta.size > 3000) {
    for (const [k, v] of store.stickerMeta.entries()) {
      const sk = `${v?.jid || ""}:${k}`;
      if (!store.starredMessageIds.has(sk) && !store.starredStickers.has(k)) {
        store.stickerMeta.delete(k);
        if (store.stickerMeta.size <= 2400) break;
      }
    }
  }
}

function storeRawMessage(msgId, jid, msg, isSticker = false) {
  if (!msgId || !msg) return;
  if (isSticker) {
    stickerRawMessages.set(msgId, msg);
    if (jid) stickerRawMessages.set(`${jid}:${msgId}`, msg);
    saveStickerMetaEntry(msgId, jid, msg);
    if (stickerRawMessages.size > 2000) {
      let removed = 0;
      for (const k of stickerRawMessages.keys()) {
        const bareId = k.includes(":") ? k.slice(k.lastIndexOf(":") + 1) : k;
        const sk = k.includes(":") ? k : `${jid || ""}:${bareId}`;
        if (!store.starredMessageIds.has(sk) && !store.starredStickers.has(bareId)) {
          stickerRawMessages.delete(k);
          removed += 1;
          if (removed >= 300) break;
        }
      }
    }
  }
  if (rawMessages.size > 4000) {
    let removed = 0;
    for (const k of rawMessages.keys()) {
      rawMessages.delete(k);
      removed += 1;
      if (removed >= 800) break;
    }
  }
  rawMessages.set(msgId, msg);
  if (jid) rawMessages.set(`${jid}:${msgId}`, msg);
}

function findRawMessage(msgId, jidHint) {
  if (!msgId) return null;
  const direct =
    (jidHint ? stickerRawMessages.get(`${jidHint}:${msgId}`) : null) ||
    stickerRawMessages.get(msgId) ||
    (jidHint ? rawMessages.get(`${jidHint}:${msgId}`) : null) ||
    rawMessages.get(`status@broadcast:${msgId}`) ||
    rawMessages.get(msgId);
  if (direct) return direct;
  const persistedMeta = store.stickerMeta.get(msgId);
  if (persistedMeta) {
    const rebuilt = deserializeStickerMeta(persistedMeta);
    if (rebuilt) return rebuilt;
  }
  const suffix = `:${msgId}`;
  for (const [k, v] of stickerRawMessages.entries()) {
    if (k.endsWith(suffix)) return v;
  }
  for (const [k, v] of rawMessages.entries()) {
    if (k.endsWith(suffix)) return v;
  }
  return null;
}

function setTypingState(jid, isTyping) {
  if (!jid || isLidJid(jid)) return;
  const prevTimer = typingClearTimers.get(jid);
  if (prevTimer) {
    clearTimeout(prevTimer);
    typingClearTimers.delete(jid);
  }
  if (isTyping) {
    store.typing.set(jid, Date.now());
    const timer = setTimeout(() => {
      typingClearTimers.delete(jid);
      if (store.typing.has(jid)) {
        store.typing.delete(jid);
        broadcast("typing", { jid, typing: false });
      }
    }, TYPING_TTL_MS);
    typingClearTimers.set(jid, timer);
  } else {
    store.typing.delete(jid);
  }
}

function isDefaultWhatsAppBio(raw) {
  const normalized = String(raw || "").trim().toLowerCase().replace(/\u2019/g, "'");
  return (
    !normalized ||
    normalized === "hey there! i am using whatsapp." ||
    normalized === "hey there! i'm using whatsapp." ||
    normalized === "hey there! i am using whatsapp" ||
    normalized === "hey there! i'm using whatsapp"
  );
}

function runFfmpeg(args, timeoutMs = 45_000) {
  return new Promise((resolve, reject) => {
    execFile("ffmpeg", args, { timeout: timeoutMs }, (err) => {
      if (err) reject(err);
      else resolve();
    });
  });
}

function toNumericLong(val) {
  if (val === null || val === undefined) return null;
  if (typeof val === "number") return Number.isFinite(val) ? val : null;
  if (typeof val === "string") {
    const n = Number(val);
    return Number.isFinite(n) ? n : null;
  }
  if (typeof val === "object") {
    if (typeof val.toNumber === "function") {
      try {
        const n = val.toNumber();
        return Number.isFinite(n) ? n : null;
      } catch {
        return null;
      }
    }
    if (typeof val.low === "number") return val.low;
  }
  return null;
}

function parseMuteState(rawMute) {
  if (rawMute === undefined) return undefined;
  if (rawMute === null || rawMute === false) return false;
  if (rawMute === true) return true;
  const n = toNumericLong(rawMute);
  if (n === null) return undefined;
  if (n === -1) return true;
  if (n === 0) return false;
  const endMs = n > 1e11 ? n : n * 1000;
  return endMs > Date.now();
}

async function ensureAndroidPlayableMp4(filePath, mediaId) {
  if (!filePath || !fs.existsSync(filePath)) return filePath;
  if (!hasFfmpeg) {
    console.warn(`ffmpeg not installed — serving raw video for ${mediaId}`);
    return filePath;
  }
  const dir = path.dirname(filePath);
  const targetPath = path.join(dir, `${safeId(mediaId)}_playable.mp4`);
  const tmpPath = path.join(dir, `${safeId(mediaId)}_playable.tmp.mp4`);
  if (fs.existsSync(targetPath) && fs.statSync(targetPath).size > 1024) {
    return targetPath;
  }
  try { fs.rmSync(tmpPath, { force: true }); } catch {}
  try {
    console.log(`Transcoding video ${mediaId} for Android playback...`);
    await runFfmpeg([
      "-y",
      "-i", filePath,
      "-c:v", "libx264",
      "-preset", "ultrafast",
      "-crf", "27",
      "-pix_fmt", "yuv420p",
      "-vf", "scale='min(720,iw)':-2",
      "-c:a", "aac",
      "-b:a", "96k",
      "-ac", "2",
      "-movflags", "+faststart",
      tmpPath,
    ], 120_000);
    if (fs.existsSync(tmpPath) && fs.statSync(tmpPath).size > 1024) {
      fs.renameSync(tmpPath, targetPath);
      console.log(`Transcoded video ${mediaId}: ${fs.statSync(targetPath).size} bytes`);
      return targetPath;
    }
  } catch (err) {
    console.warn(`Video transcode fallback for ${mediaId}:`, err?.message || err);
    try { fs.rmSync(tmpPath, { force: true }); } catch {}
    try {
      await runFfmpeg([
        "-y",
        "-i", filePath,
        "-c", "copy",
        "-movflags", "+faststart",
        tmpPath,
      ], 30_000);
      if (fs.existsSync(tmpPath) && fs.statSync(tmpPath).size > 1024) {
        fs.renameSync(tmpPath, targetPath);
        console.log(`Faststart copy video ${mediaId}: ${fs.statSync(targetPath).size} bytes`);
        return targetPath;
      }
    } catch (copyErr) {
      console.warn(`Video faststart copy failed for ${mediaId}:`, copyErr?.message || copyErr);
      try { fs.rmSync(tmpPath, { force: true }); } catch {}
    }
  }
  return filePath;
}

async function prepareWhatsAppVoiceBuffer(inputBuffer, rawMime) {
  const isOgg = String(rawMime || "").toLowerCase().includes("ogg") || String(rawMime || "").toLowerCase().includes("opus");
  if (!hasFfmpeg) {
    return {
      buffer: inputBuffer,
      mimetype: isOgg ? "audio/ogg; codecs=opus" : (rawMime || "audio/mp4"),
      isOggOpus: isOgg,
    };
  }
  const stamp = `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
  const inExt = isOgg ? "ogg" : (String(rawMime || "").includes("webm") ? "webm" : (String(rawMime || "").includes("mp3") || String(rawMime || "").includes("mpeg") ? "mp3" : "m4a"));
  const inFile = path.join(os.tmpdir(), `cc_vn_in_${stamp}.${inExt}`);
  const outFile = path.join(os.tmpdir(), `cc_vn_out_${stamp}.ogg`);
  try {
    fs.writeFileSync(inFile, inputBuffer);
    await runFfmpeg([
      "-y",
      "-i", inFile,
      "-vn",
      "-c:a", "libopus",
      "-ar", "16000",
      "-ac", "1",
      "-b:a", "24k",
      "-vbr", "on",
      "-compression_level", "10",
      "-application", "voip",
      "-avoid_negative_ts", "make_zero",
      "-f", "ogg",
      outFile,
    ]);
    if (fs.existsSync(outFile) && fs.statSync(outFile).size > 256) {
      return {
        buffer: fs.readFileSync(outFile),
        mimetype: "audio/ogg; codecs=opus",
        isOggOpus: true,
      };
    }
  } catch (err) {
    console.warn("ffmpeg voice transcode failed, using raw buffer:", err?.message || err);
  } finally {
    try { fs.rmSync(inFile, { force: true }); } catch {}
    try { fs.rmSync(outFile, { force: true }); } catch {}
  }
  return {
    buffer: inputBuffer,
    mimetype: isOgg ? "audio/ogg; codecs=opus" : (rawMime || "audio/mp4"),
    isOggOpus: isOgg,
  };
}

function buildVoiceWaveform(buffer, sampleCount = 64) {
  const wave = new Uint8Array(sampleCount);
  if (!buffer || buffer.length === 0) {
    for (let i = 0; i < sampleCount; i += 1) {
      wave[i] = 20 + Math.round(Math.abs(Math.sin(i * 0.45)) * 55);
    }
    return wave;
  }
  const chunkSize = Math.max(1, Math.floor(buffer.length / sampleCount));
  let maxEnergy = 1;
  const energies = new Array(sampleCount).fill(0);
  for (let i = 0; i < sampleCount; i += 1) {
    const start = i * chunkSize;
    const end = Math.min(buffer.length, start + chunkSize);
    let sum = 0;
    for (let j = start; j < end; j += 1) {
      sum += Math.abs(buffer[j] - 128);
    }
    const avg = sum / Math.max(1, end - start);
    energies[i] = avg;
    if (avg > maxEnergy) maxEnergy = avg;
  }
  for (let i = 0; i < sampleCount; i += 1) {
    wave[i] = Math.min(100, Math.max(8, Math.round((energies[i] / maxEnergy) * 95)));
  }
  return wave;
}

function withTimeout(promise, ms, label = "Operation") {
  let timer;
  const timeout = new Promise((_, reject) => {
    timer = setTimeout(() => reject(new Error(`${label} timed out after ${ms}ms`)), ms);
  });
  return Promise.race([promise, timeout]).finally(() => clearTimeout(timer));
}

function getStatusJidList(maxCount = 400) {
  const jids = new Set();
  if (connectedUser?.id) {
    const own = resolveCanonicalJid(connectedUser.id);
    if (own && own.endsWith("@s.whatsapp.net")) jids.add(own);
  }
  for (const [jid] of store.chats.entries()) {
    const canon = resolveCanonicalJid(jid);
    if (canon && canon.endsWith("@s.whatsapp.net") && !isLidJid(canon)) {
      jids.add(canon);
      if (jids.size >= maxCount) break;
    }
  }
  if (jids.size < maxCount) {
    for (const [rawId] of store.contacts.entries()) {
      const canon = resolveCanonicalJid(rawId);
      if (canon && canon.endsWith("@s.whatsapp.net") && !isLidJid(canon)) {
        jids.add(canon);
        if (jids.size >= maxCount) break;
      }
    }
  }
  if (jids.size < maxCount) {
    for (const [rawDigits] of store.phonebookNames.entries()) {
      const d = canonicalDigits(rawDigits);
      if (d && d.length >= 9 && d.length <= 15) {
        jids.add(`${d}@s.whatsapp.net`);
        if (jids.size >= maxCount) break;
      }
    }
  }
  return Array.from(jids);
}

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
  stickerMeta: new Map(),
  starredStickers: new Map(),
  mediaFiles: new Map(),
  typing: new Map(),
  presence: new Map(),
  starredMessageIds: new Set(),
  statusRecipients: new Map(),
  mutedStatusSenders: new Set(),
};
const countedUnreadMessageIds = new Set();
const linkPreviewCache = new Map();

function normalizeCaptionKey(text, mediaType) {
  const clean = String(text || "").trim().toLowerCase();
  if (!clean) return "";
  if (mediaType === "image" && clean === "photo") return "";
  if (mediaType === "video" && clean === "video") return "";
  return clean;
}

function statusQualityScore(s) {
  const area = Number(s?.width || 0) * Number(s?.height || 0);
  const size = Number(s?.mediaSize || 0);
  return area > 0 ? area * 1000 + size : size;
}

function isSameStatusUpload(a, b) {
  if (!a || !b) return false;
  const senderA = a.senderJid ? resolveCanonicalJid(a.senderJid) : "";
  const senderB = b.senderJid ? resolveCanonicalJid(b.senderJid) : "";
  if (!senderA || senderA !== senderB) return false;
  if (a.mediaType !== b.mediaType) return false;
  const dt = Math.abs(Number(a.timestamp || 0) - Number(b.timestamp || 0));
  if (dt > 120_000) return false;
  if (a.sha256 && b.sha256 && a.sha256 === b.sha256) return true;
  if (a.mediaType === "video") {
    const durA = Number(a.durationSeconds || 0);
    const durB = Number(b.durationSeconds || 0);
    if (durA > 0 && durB > 0 && Math.abs(durA - durB) <= 1) {
      const capA = normalizeCaptionKey(a.text, "video");
      const capB = normalizeCaptionKey(b.text, "video");
      if (capA !== capB) return false;
      const wA = Number(a.width || 0);
      const hA = Number(a.height || 0);
      const wB = Number(b.width || 0);
      const hB = Number(b.height || 0);
      if (wA > 0 && hA > 0 && wB > 0 && hB > 0) {
        const ratioA = wA / hA;
        const ratioB = wB / hB;
        return Math.abs(ratioA - ratioB) <= 0.12;
      }
      return dt <= 60_000;
    }
    return false;
  }
  if (a.mediaType === "image") {
    if (dt > 60_000) return false;
    const capA = normalizeCaptionKey(a.text, "image");
    const capB = normalizeCaptionKey(b.text, "image");
    if (capA !== capB) return false;
    const wA = Number(a.width || 0);
    const hA = Number(a.height || 0);
    const wB = Number(b.width || 0);
    const hB = Number(b.height || 0);
    if (wA > 0 && hA > 0 && wB > 0 && hB > 0) {
      const ratioA = wA / hA;
      const ratioB = wB / hB;
      if (Math.abs(ratioA - ratioB) > 0.08) return false;
      const areaDiff = Math.abs(wA * hA - wB * hB);
      const sizeDiff = Math.abs(Number(a.mediaSize || 0) - Number(b.mediaSize || 0));
      return areaDiff > 100_000 || sizeDiff > 20_000;
    }
    return false;
  }
  return false;
}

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

function stableAvatarKey(url) {
  if (!url) return "";
  try {
    const parsed = new URL(url);
    return `${parsed.origin}${parsed.pathname}`;
  } catch {
    return String(url).split("?")[0];
  }
}

function avatarEndpoint(jid) {
  const canon = resolveCanonicalJid(jid);
  const ver = avatarVersions.get(canon);
  const base = `/api/avatar/${encodeURIComponent(canon)}`;
  return ver ? `${base}?v=${ver}` : base;
}

function invalidateAvatar(jid, broadcastChange = false) {
  const canon = resolveCanonicalJid(jid);
  if (!canon) return;
  avatarCache.delete(canon);
  const ver = Date.now();
  avatarVersions.set(canon, ver);
  const chat = store.chats.get(canon);
  if (chat) {
    chat.avatarUrl = avatarEndpoint(canon);
    store.chats.set(canon, chat);
    if (broadcastChange) broadcast("chat_update", chat);
  }
  for (const [sid, st] of store.statuses.entries()) {
    if (resolveCanonicalJid(st.senderJid) === canon) {
      st.avatarUrl = avatarEndpoint(canon);
      store.statuses.set(sid, st);
    }
  }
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
    for (const [id, meta] of Object.entries(raw.stickerMeta || {})) {
      if (id && meta?.stickerMessage?.mediaKey) store.stickerMeta.set(id, meta);
    }
    for (const item of raw.starredStickers || []) {
      if (item?.id && item?.jid) store.starredStickers.set(item.id, item);
    }
    for (const [id, info] of Object.entries(raw.mediaFiles || {})) {
      if (id && info?.path && fs.existsSync(info.path)) store.mediaFiles.set(id, info);
    }
    for (const key of raw.starredMessageIds || []) {
      if (key) store.starredMessageIds.add(key);
    }
    for (const [statusId, list] of Object.entries(raw.statusRecipients || {})) {
      if (statusId && Array.isArray(list)) store.statusRecipients.set(statusId, list);
    }
    for (const sender of raw.mutedStatusSenders || []) {
      if (sender) store.mutedStatusSenders.add(resolveCanonicalJid(sender));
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
      const statusRecipientsObj = {};
      for (const [sid, list] of store.statusRecipients.entries()) {
        if (store.statuses.has(sid)) statusRecipientsObj[sid] = list;
      }
      const stickerMetaObj = {};
      for (const [id, meta] of store.stickerMeta.entries()) {
        stickerMetaObj[id] = meta;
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
        stickerMeta: stickerMetaObj,
        starredStickers: Array.from(store.starredStickers.values()).slice(-1000),
        mediaFiles: mediaObj,
        starredMessageIds: Array.from(store.starredMessageIds),
        statusRecipients: statusRecipientsObj,
        mutedStatusSenders: Array.from(store.mutedStatusSenders),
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
    hasFfmpeg,
  };
}

app.get("/api/logs", requireAuth, (_req, res) => {
  res.json({ hasFfmpeg, logs: recentLogs });
});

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

function toTimestampMs(value, fallback = 0) {
  if (value === undefined || value === null || value === 0 || value === "") return fallback;
  if (typeof value === "number") {
    if (!Number.isFinite(value) || value <= 0) return fallback;
    return value > 1e12 ? value : value * 1000;
  }
  if (typeof value === "object" && typeof value.toNumber === "function") {
    const n = value.toNumber();
    if (!Number.isFinite(n) || n <= 0) return fallback;
    return n > 1e12 ? n : n * 1000;
  }
  const n = Number(value);
  if (!Number.isFinite(n) || n <= 0) return fallback;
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

function extractEmbeddedStatusMeta(rawMessage, inner) {
  const ctx =
    inner?.imageMessage?.contextInfo ||
    inner?.videoMessage?.contextInfo ||
    inner?.extendedTextMessage?.contextInfo ||
    inner?.audioMessage?.contextInfo ||
    inner?.contextInfo ||
    rawMessage?.extendedTextMessage?.contextInfo ||
    rawMessage?.imageMessage?.contextInfo ||
    rawMessage?.videoMessage?.contextInfo ||
    rawMessage?.messageContextInfo ||
    null;

  const musicCandidates = [
    inner?.embeddedMusic,
    ctx?.embeddedMusic,
    ctx?.pairedMediaType === 2 ? ctx?.embeddedContent?.embeddedMusic : null,
    ctx?.embeddedContent?.embeddedMusic,
    rawMessage?.messageContextInfo?.embeddedMusic,
    rawMessage?.imageMessage?.annotations?.find?.((a) => a?.embeddedMusic)?.embeddedMusic,
    rawMessage?.videoMessage?.annotations?.find?.((a) => a?.embeddedMusic)?.embeddedMusic,
    inner?.imageMessage?.annotations?.find?.((a) => a?.embeddedMusic)?.embeddedMusic,
    inner?.videoMessage?.annotations?.find?.((a) => a?.embeddedMusic)?.embeddedMusic,
    Array.isArray(inner?.annotations) ? inner.annotations.find((a) => a?.embeddedMusic)?.embeddedMusic : null,
  ].filter(Boolean);

  let music = null;
  if (musicCandidates.length > 0) {
    const m = musicCandidates[0];
    music = {
      title: String(m.title || m.songTitle || m.name || "").trim(),
      artist: String(m.author || m.artist || m.artistName || "").trim(),
      artworkUrl: String(m.artworkDirectPath || m.artworkUrl || m.thumbnailUrl || "").trim() || null,
      audioUrl: String(m.audioUrl || m.directPath || m.musicUrl || m.previewUrl || "").trim() || null,
      durationSeconds: Number(m.musicContentMediaLength || m.durationSeconds || m.duration || 0),
    };
  }

  if (music && !music.artworkUrl && musicCandidates[0]) {
    console.log("Status music missing artworkUrl:", Object.keys(musicCandidates[0]));
  }

  return {
    musicTitle: music?.title || null,
    musicArtist: music?.artist || null,
    musicArtworkUrl: music?.artworkUrl || null,
    musicAudioUrl: music?.audioUrl || null,
    musicDurationSeconds: music?.durationSeconds || 0,
    isCustomAudience: false,
    audienceName: null,
    audienceEmoji: null,
  };
}

function hasViewOnceWrapper(message) {
  let current = message;
  for (let i = 0; i < 8 && current && typeof current === "object"; i += 1) {
    if (
      current.viewOnceMessage ||
      current.viewOnceMessageV2 ||
      current.viewOnceMessageV2Extension ||
      current.imageMessage?.viewOnce ||
      current.videoMessage?.viewOnce ||
      current.audioMessage?.viewOnce
    ) {
      return true;
    }
    const next =
      current.deviceSentMessage?.message ||
      current.ephemeralMessage?.message ||
      current.documentWithCaptionMessage?.message ||
      current.editedMessage?.message?.protocolMessage?.editedMessage ||
      current.associatedChildMessage?.message ||
      current.statusMentionMessage?.message ||
      current.groupStatusMessage?.message ||
      current.groupStatusMessageV2?.message ||
      current.groupStatusMentionMessage?.message ||
      null;
    if (!next) break;
    current = next;
  }
  return false;
}

function unwrapStatusMessage(message) {
  let current = typeof normalizeMessageContent === "function"
    ? (normalizeMessageContent(message) || message)
    : message;
  for (let i = 0; i < 8 && current; i += 1) {
    const next =
      current.deviceSentMessage?.message ||
      current.ephemeralMessage?.message ||
      current.viewOnceMessage?.message ||
      current.viewOnceMessageV2?.message ||
      current.viewOnceMessageV2Extension?.message ||
      current.documentWithCaptionMessage?.message ||
      current.editedMessage?.message?.protocolMessage?.editedMessage ||
      current.editedMessage?.message ||
      current.associatedChildMessage?.message ||
      current.statusMentionMessage?.message ||
      current.groupStatusMessage?.message ||
      current.groupStatusMessageV2?.message ||
      current.groupStatusMentionMessage?.message ||
      current.botInvokeMessage?.message ||
      current.commentMessage?.message ||
      null;
    if (!next) break;
    current = next;
  }
  return current || message;
}

function extractRichTextFragments(node, depth = 0, out = []) {
  if (!node || typeof node !== "object" || depth > 5 || out.length > 24) return out;
  if (typeof node.text === "string" && node.text.trim()) out.push(node.text.trim());
  if (typeof node.unifiedResponse?.data === "string" && node.unifiedResponse.data.trim()) {
    try {
      const decoded = JSON.parse(Buffer.from(node.unifiedResponse.data, "base64").toString("utf8"));
      extractRichTextFragments(decoded, depth + 1, out);
    } catch {
    }
  }
  for (const key of ["title", "subtitle", "description", "caption", "contentText", "headerText", "footerText", "hydratedContentText", "hydratedTitleText", "hydratedFooterText", "selectedDisplayText", "displayName", "name", "markdown"]) {
    if (typeof node[key] === "string" && node[key].trim()) out.push(node[key].trim());
  }
  if (node.body?.text && typeof node.body.text === "string" && node.body.text.trim()) out.push(node.body.text.trim());
  if (node.header?.title && typeof node.header.title === "string" && node.header.title.trim()) out.push(node.header.title.trim());
  if (node.header?.subtitle && typeof node.header.subtitle === "string" && node.header.subtitle.trim()) out.push(node.header.subtitle.trim());
  if (node.footer?.text && typeof node.footer.text === "string" && node.footer.text.trim()) out.push(node.footer.text.trim());
  if (Array.isArray(node.submessages)) {
    for (const sub of node.submessages) {
      extractRichTextFragments(sub?.messageText ? { text: sub.messageText } : sub, depth + 1, out);
    }
  }
  if (Array.isArray(node.options)) {
    for (const opt of node.options) {
      if (opt?.optionName) out.push(`• ${opt.optionName}`);
    }
  }
  if (Array.isArray(node.sections)) {
    for (const sec of node.sections) {
      if (sec?.title) out.push(sec.title);
      if (Array.isArray(sec?.rows)) {
        for (const r of sec.rows) {
          if (r?.title) out.push(`• ${r.title}${r.description ? ` — ${r.description}` : ""}`);
        }
      }
    }
  }
  for (const nestedKey of ["messageText", "message", "content", "richResponseMessage", "aiRichResponseMessage", "textMessage", "hydratedTemplate", "hydratedFourRowTemplate"]) {
    if (node[nestedKey] && typeof node[nestedKey] === "object") {
      extractRichTextFragments(node[nestedKey], depth + 1, out);
    } else if (typeof node[nestedKey] === "string" && node[nestedKey].trim()) {
      out.push(node[nestedKey].trim());
    }
  }
  return out;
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
  const inner = unwrapStatusMessage(message);

  if (inner.conversation) {
    return { text: inner.conversation, mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, hasMedia: false, sha256: null };
  }
  if (inner.extendedTextMessage?.text) {
    return { text: inner.extendedTextMessage.text, mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, hasMedia: false, sha256: null };
  }
  const isViewOnceWrapped = Boolean(
    hasViewOnceWrapper(message) ||
    inner?.imageMessage?.viewOnce ||
    inner?.videoMessage?.viewOnce ||
    inner?.audioMessage?.viewOnce,
  );
  if (inner.imageMessage) {
    if (isViewOnceWrapped) {
      return {
        text: "View once photo — open WhatsApp to view",
        mediaType: "encrypted_notice",
        noticeKind: "view_once_photo",
        mimetype: null,
        fileName: null,
        ptt: false,
        seconds: 0,
        width: 0,
        height: 0,
        fileSize: 0,
        hasMedia: false,
        isViewOnce: true,
        isEncryptedNotice: true,
        sha256: null,
      };
    }
    const imgW = Number(inner.imageMessage.width || 0);
    const imgH = Number(inner.imageMessage.height || 0);
    const imgLen = Number(inner.imageMessage.fileLength || 0);
    return {
      text: inner.imageMessage.caption || "Photo",
      mediaType: "image",
      mimetype: inner.imageMessage.mimetype || "image/jpeg",
      fileName: null,
      ptt: false,
      seconds: 0,
      width: imgW,
      height: imgH,
      fileSize: imgLen,
      hasMedia: true,
      isHd: imgW >= 1600 || imgH >= 1600 || imgLen >= 1_200_000,
      isViewOnce: false,
      sha256: inner.imageMessage.fileSha256 ? Buffer.from(inner.imageMessage.fileSha256).toString("hex") : null,
    };
  }
  if (inner.videoMessage) {
    if (isViewOnceWrapped) {
      return {
        text: "View once video — open WhatsApp to view",
        mediaType: "encrypted_notice",
        noticeKind: "view_once_video",
        mimetype: null,
        fileName: null,
        ptt: false,
        seconds: 0,
        width: 0,
        height: 0,
        fileSize: 0,
        hasMedia: false,
        isViewOnce: true,
        isEncryptedNotice: true,
        sha256: null,
      };
    }
    const vidW = Number(inner.videoMessage.width || 0);
    const vidH = Number(inner.videoMessage.height || 0);
    const vidLen = Number(inner.videoMessage.fileLength || 0);
    return {
      text: inner.videoMessage.caption || "Video",
      mediaType: "video",
      mimetype: inner.videoMessage.mimetype || "video/mp4",
      fileName: null,
      ptt: false,
      seconds: Number(inner.videoMessage.seconds || 0),
      width: vidW,
      height: vidH,
      fileSize: vidLen,
      hasMedia: true,
      isHd: vidW >= 1280 || vidH >= 1280 || vidLen >= 8_000_000,
      sha256: inner.videoMessage.fileSha256 ? Buffer.from(inner.videoMessage.fileSha256).toString("hex") : null,
    };
  }
  if (inner.audioMessage) {
    const isPtt = Boolean(inner.audioMessage.ptt);
    if (isViewOnceWrapped) {
      return {
        text: "View once voice message — open WhatsApp to listen",
        mediaType: "encrypted_notice",
        noticeKind: "view_once_voice",
        mimetype: null,
        fileName: null,
        ptt: isPtt,
        seconds: Number(inner.audioMessage.seconds || 0),
        width: 0,
        height: 0,
        fileSize: 0,
        hasMedia: false,
        isViewOnce: true,
        isEncryptedNotice: true,
        sha256: null,
      };
    }
    return {
      text: isPtt ? "Voice note" : "Audio",
      mediaType: isPtt ? "voice" : "audio",
      mimetype: inner.audioMessage.mimetype || (isPtt ? "audio/ogg; codecs=opus" : "audio/mpeg"),
      fileName: null,
      ptt: isPtt,
      seconds: Number(inner.audioMessage.seconds || 0),
      width: 0,
      height: 0,
      fileSize: Number(inner.audioMessage.fileLength || 0),
      hasMedia: true,
      sha256: inner.audioMessage.fileSha256 ? Buffer.from(inner.audioMessage.fileSha256).toString("hex") : null,
    };
  }
  if (inner.stickerMessage || inner.lottieStickerMessage?.message?.stickerMessage) {
    const stk = inner.stickerMessage || inner.lottieStickerMessage.message.stickerMessage;
    return {
      text: "Sticker",
      mediaType: "sticker",
      mimetype: stk.mimetype || "image/webp",
      fileName: null,
      ptt: false,
      seconds: 0,
      width: Number(stk.width || 0),
      height: Number(stk.height || 0),
      fileSize: Number(stk.fileLength || 0),
      hasMedia: true,
      sha256: stk.fileSha256 ? Buffer.from(stk.fileSha256).toString("hex") : null,
      isAnimated: Boolean(stk.isAnimated),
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
      width: 0,
      height: 0,
      fileSize: Number(doc.fileLength || 0),
      hasMedia: true,
      sha256: doc.fileSha256 ? Buffer.from(doc.fileSha256).toString("hex") : null,
    };
  }
  if (inner.locationMessage) {
    return { text: inner.locationMessage.name || "Location", mediaType: "location", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
  }
  if (inner.contactMessage) {
    return { text: inner.contactMessage.displayName || "Contact", mediaType: "contact", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
  }
  if (inner.reactionMessage?.text) {
    return { text: inner.reactionMessage.text, mediaType: "reaction", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
  }
  if (isViewOnceWrapped) {
    return {
      text: "View once media — open WhatsApp to view",
      mediaType: "encrypted_notice",
      noticeKind: "view_once_media",
      mimetype: null,
      fileName: null,
      ptt: false,
      seconds: 0,
      width: 0,
      height: 0,
      fileSize: 0,
      hasMedia: false,
      isViewOnce: true,
      isEncryptedNotice: true,
      sha256: null,
    };
  }
  if (inner.aiRichResponseMessage || inner.richResponseMessage || inner.botInvokeMessage) {
    const target = inner.aiRichResponseMessage || inner.richResponseMessage || inner.botInvokeMessage;
    const parts = Array.from(new Set(extractRichTextFragments(target)));
    if (parts.length > 0) {
      return { text: parts.join("\n"), mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
    }
  }
  if (inner.pollCreationMessage || inner.pollCreationMessageV2 || inner.pollCreationMessageV3) {
    const poll = inner.pollCreationMessage || inner.pollCreationMessageV2 || inner.pollCreationMessageV3;
    const opts = Array.isArray(poll.options) ? poll.options.map((o) => `• ${o.optionName || ""}`).filter((s) => s.length > 2) : [];
    const text = [`Poll: ${poll.name || "Untitled poll"}`, ...opts].join("\n");
    return { text, mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
  }
  if (inner.eventMessage) {
    const ev = inner.eventMessage;
    const text = [`Event: ${ev.name || "Event"}`, ev.description || ""].filter(Boolean).join("\n");
    return { text, mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
  }
  if (inner.groupInviteMessage) {
    const inv = inner.groupInviteMessage;
    const text = [`Group invite: ${inv.groupName || "Group"}`, inv.caption || ""].filter(Boolean).join("\n");
    return { text, mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
  }
  if (inner.newsletterAdminInviteMessage) {
    const inv = inner.newsletterAdminInviteMessage;
    const text = [`Channel admin invite: ${inv.newsletterName || "Channel"}`, inv.caption || ""].filter(Boolean).join("\n");
    return { text, mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
  }
  if (inner.listResponseMessage?.title || inner.buttonsResponseMessage?.selectedDisplayText || inner.templateButtonReplyMessage?.selectedDisplayText || inner.interactiveResponseMessage?.body?.text) {
    const txt =
      inner.listResponseMessage?.title ||
      inner.buttonsResponseMessage?.selectedDisplayText ||
      inner.templateButtonReplyMessage?.selectedDisplayText ||
      inner.interactiveResponseMessage?.body?.text ||
      "";
    if (txt) {
      return { text: txt, mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
    }
  }
  if (
    inner.templateMessage ||
    inner.interactiveMessage ||
    inner.buttonsMessage ||
    inner.listMessage ||
    inner.hydratedFourRowTemplate ||
    inner.highlyStructuredMessage ||
    inner.secretEncryptedMessage ||
    inner.requestPaymentMessage ||
    inner.sendPaymentMessage ||
    inner.orderMessage ||
    inner.productMessage ||
    inner.callLogMesssage
  ) {
    const richNode =
      inner.interactiveMessage ||
      inner.buttonsMessage ||
      inner.listMessage ||
      inner.templateMessage ||
      inner.hydratedFourRowTemplate ||
      inner.orderMessage ||
      inner.productMessage ||
      inner.callLogMesssage;
    if (richNode && !inner.secretEncryptedMessage) {
      const parts = Array.from(new Set(extractRichTextFragments(richNode)));
      if (parts.length > 0) {
        return { text: parts.join("\n"), mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
      }
    }
    const isOtpLike = Boolean(
      inner.templateMessage ||
      inner.interactiveMessage ||
      inner.highlyStructuredMessage ||
      inner.secretEncryptedMessage,
    );
    return {
      text: isOtpLike
        ? "Protected / OTP message — open WhatsApp to view"
        : "This message can only be viewed in WhatsApp",
      mediaType: "encrypted_notice",
      noticeKind: isOtpLike ? "otp_or_encrypted" : "whatsapp_only",
      mimetype: null,
      fileName: null,
      ptt: false,
      seconds: 0,
      width: 0,
      height: 0,
      fileSize: 0,
      hasMedia: false,
      isEncryptedNotice: true,
      sha256: null,
    };
  }
  if (typeof inner === "object" && !inner.protocolMessage && !inner.senderKeyDistributionMessage && !inner.fastRatchetKeySenderKeyDistributionMessage) {
    const fallbackParts = Array.from(new Set(extractRichTextFragments(inner))).filter((s) => s.length > 0);
    if (fallbackParts.length > 0) {
      return { text: fallbackParts.join("\n"), mediaType: "text", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
    }
  }
  return { text: "", mediaType: "unknown", mimetype: null, fileName: null, ptt: false, seconds: 0, width: 0, height: 0, fileSize: 0, hasMedia: false, sha256: null };
}

function extractContextInfo(message) {
  const inner = unwrapStatusMessage(message);
  return (
    inner?.extendedTextMessage?.contextInfo ||
    inner?.imageMessage?.contextInfo ||
    inner?.videoMessage?.contextInfo ||
    inner?.audioMessage?.contextInfo ||
    inner?.documentMessage?.contextInfo ||
    inner?.stickerMessage?.contextInfo ||
    inner?.contextInfo ||
    message?.extendedTextMessage?.contextInfo ||
    message?.imageMessage?.contextInfo ||
    message?.videoMessage?.contextInfo ||
    message?.audioMessage?.contextInfo ||
    message?.stickerMessage?.contextInfo ||
    null
  );
}

function extractContextMentions(message, text, jid) {
  const ctx = extractContextInfo(message);
  const rawList = Array.isArray(ctx?.mentionedJid) ? ctx.mentionedJid : [];
  const mentionedJids = Array.from(new Set(rawList.map((j) => resolveCanonicalJid(String(j || ""))).filter(Boolean)));
  const ownPhone = phoneDigits(connectedUser?.id || "");
  const ownJid = connectedUser?.id ? resolveCanonicalJid(connectedUser.id) : "";
  const mentionsMe = Boolean(
    mentionedJids.some((mj) => {
      if (ownJid && mj === ownJid) return true;
      if (ownPhone && phoneDigits(mj) === ownPhone) return true;
      return false;
    }),
  );
  const isGroup = isGroupJid(jid);
  const mentionsAll = Boolean(
    isGroup &&
    /(?:^|\s)@(all|everyone|semua|here)\b/i.test(String(text || "")),
  );
  return { mentionedJids, mentionsMe, mentionsAll };
}

function extractContextReply(message) {
  const ctx = extractContextInfo(message);
  if (!ctx?.stanzaId) return { replyToId: null, replyToText: null, replyToSender: null };
  const quoted = extractMediaAndText(ctx.quotedMessage);
  return {
    replyToId: ctx.stanzaId,
    replyToText: quoted.text || null,
    replyToSender: ctx.participant ? displayNameForJid(ctx.participant, "", { allowFallback: false }) : null,
  };
}

function cleanMimeForHttp(rawMime, mediaType) {
  const lower = String(rawMime || "").trim().toLowerCase();
  const base = lower.split(";")[0].trim();
  if (mediaType === "video") return base.startsWith("video/") ? base : "video/mp4";
  if (mediaType === "image") return base.startsWith("image/") ? base : "image/jpeg";
  if (mediaType === "sticker") return "image/webp";
  if (base) return base;
  return "application/octet-stream";
}

function isMediaCached(mediaId) {
  if (!mediaId) return false;
  const cached = store.mediaFiles.get(mediaId);
  return Boolean(cached?.path && fs.existsSync(cached.path) && fs.statSync(cached.path).size > 0);
}

function removeMediaById(mediaId) {
  if (!mediaId) return;
  const cached = store.mediaFiles.get(mediaId);
  if (cached?.path && fs.existsSync(cached.path)) {
    try {
      fs.unlinkSync(cached.path);
    } catch {
    }
  }
  store.mediaFiles.delete(mediaId);
}

async function saveBufferMedia(id, buffer, mimetype, mediaType) {
  const ext = extForMime(mimetype, mediaType);
  const targetDir = mediaType === "sticker" ? STICKER_DIR : MEDIA_DIR;
  const filePath = path.join(targetDir, `${safeId(id)}.${ext}`);
  fs.writeFileSync(filePath, buffer);
  const info = { path: filePath, mimetype: cleanMimeForHttp(mimetype, mediaType), size: buffer.length };
  store.mediaFiles.set(id, info);
  scheduleSave();
  return info;
}

async function ensureMediaFile(mediaId, jidHint, { force = false } = {}) {
  const cached = store.mediaFiles.get(mediaId);
  if (!force && cached?.path && fs.existsSync(cached.path) && fs.statSync(cached.path).size > 0) {
    const isVideo = String(cached.mimetype || "").startsWith("video/") || store.statuses.get(mediaId)?.mediaType === "video";
    if (isVideo && hasFfmpeg && !cached.path.endsWith("_playable.mp4") && !transcodeAttemptedIds.has(mediaId)) {
      transcodeAttemptedIds.add(mediaId);
      const playablePath = await ensureAndroidPlayableMp4(cached.path, mediaId);
      if (playablePath !== cached.path && fs.existsSync(playablePath)) {
        const stat = fs.statSync(playablePath);
        const updated = { path: playablePath, mimetype: "video/mp4", size: stat.size };
        store.mediaFiles.set(mediaId, updated);
        scheduleSave();
        return updated;
      }
    }
    return cached;
  }

  const flightKey = mediaId;
  if (mediaDownloadsInFlight.has(flightKey)) {
    return mediaDownloadsInFlight.get(flightKey);
  }

  const rawMsg = findRawMessage(mediaId, jidHint);
  if (!rawMsg || !sock) {
    console.warn(`ensureMediaFile miss for ${mediaId} (jid=${jidHint || "none"}): hasRaw=${Boolean(rawMsg)} hasSock=${Boolean(sock)}`);
    return null;
  }
  const parsed = extractMediaAndText(rawMsg.message);
  if (!parsed.hasMedia) return null;

  const task = (async () => {
    try {
      let buffer = null;
      let primaryErr = null;
      try {
        buffer = await withTimeout(
          downloadMediaMessage(rawMsg, "buffer", {}, { logger }),
          parsed.mediaType === "sticker" ? 12_000 : 30_000,
          "downloadMediaMessage",
        );
      } catch (err) {
        primaryErr = err;
        console.warn(`downloadMediaMessage failed for ${mediaId} (${parsed.mediaType}):`, err?.message || err);
      }

      if (!buffer || buffer.length === 0) {
        buffer = await downloadWhatsAppMediaVerified(mediaId, rawMsg, parsed.mediaType, "initial");
      }

      if ((!buffer || buffer.length === 0) && (!primaryErr || shouldRetryMediaReupload(primaryErr)) && typeof sock.updateMediaMessage === "function") {
        const lastAttempt = mediaReuploadCooldown.get(mediaId) || 0;
        if (Date.now() - lastAttempt < 60_000) {
          console.log(`Skipping WA media reupload for ${mediaId} (cooldown)`);
        } else {
          mediaReuploadCooldown.set(mediaId, Date.now());
          const targetJid = resolveCanonicalJid(jidHint || rawMsg.key?.remoteJid || "");
          let resolvedParticipant = rawMsg.key?.participant || "";
          if (!resolvedParticipant && isGroupJid(targetJid) && !rawMsg.key?.fromMe) {
            const msgHit = (store.messages.get(targetJid) || []).find((m) => m.id === mediaId);
            const archiveHit = store.starredStickers.get(mediaId);
            const candidate = msgHit?.senderId || archiveHit?.senderId || "";
            if (candidate && !isGroupJid(candidate)) {
              resolvedParticipant = candidate;
            }
          }
          const reuploadMsg = resolvedParticipant && !rawMsg.key?.participant
            ? { ...rawMsg, key: { ...rawMsg.key, participant: resolvedParticipant } }
            : rawMsg;
          try {
            console.log(
              `Requesting WA media reupload for ${mediaId} (${parsed.mediaType}) remoteJid=${reuploadMsg.key?.remoteJid || "none"} participant=${reuploadMsg.key?.participant || "none"} fromMe=${Boolean(reuploadMsg.key?.fromMe)}...`,
            );
            const refreshed = await withTimeout(sock.updateMediaMessage(reuploadMsg), 15_000, "updateMediaMessage");
            if (refreshed?.message) {
              storeRawMessage(mediaId, jidHint, refreshed, parsed.mediaType === "sticker");
              try {
                buffer = await withTimeout(
                  downloadMediaMessage(refreshed, "buffer", {}, { logger }),
                  30_000,
                  "downloadMediaMessage-reupload",
                );
              } catch (reErr) {
                console.warn(`downloadMediaMessage after reupload failed for ${mediaId}:`, reErr?.message || reErr);
                buffer = await downloadWhatsAppMediaVerified(mediaId, refreshed, parsed.mediaType, "reupload");
              }
            } else {
              console.warn(`WA media reupload returned empty message for ${mediaId}`);
            }
          } catch (upErr) {
            console.warn(`WA media reupload failed for ${mediaId}:`, upErr?.message || upErr);
          }
        }
      }

      if (!buffer || buffer.length === 0) return null;
      let info = await saveBufferMedia(mediaId, buffer, parsed.mimetype, parsed.mediaType);
      if (parsed.mediaType === "video") {
        transcodeAttemptedIds.add(mediaId);
        const playablePath = await ensureAndroidPlayableMp4(info.path, mediaId);
        if (playablePath !== info.path && fs.existsSync(playablePath)) {
          const stat = fs.statSync(playablePath);
          info = { path: playablePath, mimetype: "video/mp4", size: stat.size };
          store.mediaFiles.set(mediaId, info);
          scheduleSave();
        }
      }
      const st = store.statuses.get(mediaId);
      if (st) {
        st.mediaDownloaded = true;
        st.mediaSize = info.size;
        broadcast("status_item", st);
      } else if (jidHint && store.messages.has(jidHint)) {
        const list = store.messages.get(jidHint);
        const m = list.find((item) => item.id === mediaId);
        if (m) {
          m.mediaDownloaded = true;
          m.mediaSize = info.size;
          scheduleSave();
          broadcast("message_update", m);
        } else {
          const parent = list.find((item) => item.hdMediaId === mediaId);
          if (parent) {
            parent.hdMediaDownloaded = true;
            parent.hdMediaSize = info.size;
            scheduleSave();
            broadcast("message_update", parent);
          }
        }
      }
      return info;
    } catch (err) {
      console.warn(`ensureMediaFile failed for ${mediaId} (${parsed.mediaType}):`, err?.message || err);
      return null;
    } finally {
      mediaDownloadsInFlight.delete(flightKey);
    }
  })();

  mediaDownloadsInFlight.set(flightKey, task);
  return task;
}

async function cacheStickerFromMessage(msgId, jid, rawMsg, parsed, fromMe) {
  if (!msgId || stickerDownloadsInFlight.has(msgId)) return false;
  stickerDownloadsInFlight.add(msgId);
  try {
    const existingCache = store.mediaFiles.get(msgId);
    let info = existingCache?.path && fs.existsSync(existingCache.path) ? existingCache : null;
    if (!info) {
      info = await ensureMediaFile(msgId, jid);
    }
    if (!info?.path || !fs.existsSync(info.path)) {
      console.warn(`cacheStickerFromMessage skipped (media unavailable): jid=${jid} id=${msgId}`);
      return false;
    }
    const buffer = fs.readFileSync(info.path);
    if (!buffer.length) {
      console.warn(`cacheStickerFromMessage skipped (empty buffer): jid=${jid} id=${msgId}`);
      return false;
    }
    const hash = parsed?.sha256 || crypto.createHash("sha256").update(buffer).digest("hex").slice(0, 24);
    const id = `stk_${safeId(hash).slice(0, 28)}`;
    await saveBufferMedia(id, buffer, info.mimetype || "image/webp", "sticker");
    const prev = store.stickers.get(id);
    if (!prev || !prev.savedByUser) {
      const entry = {
        id,
        url: `/api/media/${encodeURIComponent(id)}`,
        mimetype: info.mimetype || "image/webp",
        timestamp: toTimestampMs(rawMsg?.messageTimestamp, Date.now()),
        fromMe: Boolean(fromMe),
        savedByUser: true,
      };
      store.stickers.set(id, entry);
      scheduleSave();
      broadcast("sticker_added", entry);
      console.log(`Sticker cached: id=${id} msg=${msgId} jid=${jid} size=${buffer.length}`);
    }
    return true;
  } catch (err) {
    console.warn(`cacheStickerFromMessage failed for ${msgId}:`, err?.message || err);
    return false;
  } finally {
    stickerDownloadsInFlight.delete(msgId);
  }
}

function pickStickerRefetchAnchor(jid, targetMsg) {
  const list = store.messages.get(jid) || [];
  const targetIdx = list.findIndex((m) => m.id === targetMsg.id);
  let anchor = null;
  if (targetIdx >= 0) {
    const preferredLimit = Math.min(list.length - 1, targetIdx + 35);
    for (let i = preferredLimit; i > targetIdx; i -= 1) {
      const candidate = list[i];
      if (candidate?.id && !candidate.id.startsWith("pending_") && candidate.timestamp) {
        anchor = candidate;
        break;
      }
    }
  }
  if (!anchor) {
    const targetTs = toTimestampMs(targetMsg.timestamp, 0);
    if (targetTs > 0) {
      const newer = list.filter((m) => m?.id && !m.id.startsWith("pending_") && (m.timestamp || 0) > targetTs);
      if (newer.length > 0) {
        anchor = newer[Math.min(newer.length - 1, 25)];
      }
    }
  }
  return anchor || targetMsg;
}

async function requestStickerHistoryRefetch(jid, targetMsg) {
  if (!sock || connectionState !== "connected" || typeof sock.fetchMessageHistory !== "function") {
    return null;
  }
  if (!jid || !targetMsg?.id) return null;
  const anchor = pickStickerRefetchAnchor(jid, targetMsg);
  const anchorFromMe = Boolean(anchor.fromMe);
  const anchorTs = Math.floor(toTimestampMs(anchor.timestamp, Date.now()));
  const key = { remoteJid: jid, id: anchor.id, fromMe: anchorFromMe };
  if (isGroupJid(jid) && !anchorFromMe && anchor.senderId) {
    key.participant = anchor.senderId;
  }
  try {
    await withTimeout(
      sock.fetchMessageHistory(50, key, anchorTs),
      6000,
      "fetchMessageHistory",
    );
    console.log(
      `Requested WA history refetch for missing sticker: target=${targetMsg.id} anchor=${anchor.id} newer=${anchor.id !== targetMsg.id} jid=${jid} participant=${key.participant || "none"} ts=${anchorTs}`,
    );
    return anchor.id;
  } catch (err) {
    console.warn(`fetchMessageHistory failed for target=${targetMsg.id} anchor=${anchor.id} jid=${jid}:`, err?.message || err);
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
    meta = await withTimeout(sock.newsletterMetadata("jid", jid), 8000, "newsletterMetadata");
  } catch {
    try {
      meta = await withTimeout(sock.newsletterMetadata("direct", jid), 6000, "newsletterMetadata direct");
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

function extractMessagesFromNewsletterRaw(raw, jid) {
  if (!raw) return [];
  if (Array.isArray(raw)) return raw;
  if (Array.isArray(raw?.messages)) return raw.messages;
  if (Array.isArray(raw?.newsletter_messages)) return raw.newsletter_messages;
  if (raw?.tag && Array.isArray(raw?.content)) {
    const out = [];
    const visit = (node) => {
      if (!node || typeof node !== "object") return;
      if (node.tag === "message") {
        const attrs = node.attrs || {};
        const plaintextNode = Array.isArray(node.content)
          ? node.content.find((c) => c?.tag === "plaintext")
          : null;
        if (plaintextNode?.content) {
          out.push({
            key: {
              remoteJid: jid,
              id: String(attrs.server_id || attrs.id || `${Date.now()}_${out.length}`),
              fromMe: false,
            },
            message: plaintextNode.content,
            messageTimestamp: Number(attrs.t || 0) || Math.floor(Date.now() / 1000),
          });
        }
        return;
      }
      if (Array.isArray(node.content)) {
        for (const child of node.content) visit(child);
      }
    };
    visit(raw);
    return out;
  }
  return [];
}

async function fetchChannelHistory(jid, count = 30, { force = false } = {}) {
  if (!sock || connectionState !== "connected" || !isChannelJid(jid)) return [];
  if (typeof sock.newsletterFetchMessages !== "function") return [];
  const now = Date.now();
  const lastFetched = channelFetchCooldown.get(jid) || 0;
  if (!force && now - lastFetched < 25_000) {
    return store.messages.get(jid) || [];
  }
  channelFetchCooldown.set(jid, now);
  const safeCount = Math.min(Math.max(Number(count) || 30, 5), 50);
  let raw = null;
  let lastErr = null;
  const attempts = [
    () => sock.newsletterFetchMessages(jid, safeCount, 0, 0),
    () => sock.newsletterFetchMessages(jid, safeCount),
    () => sock.newsletterFetchMessages("jid", jid, safeCount),
  ];
  for (const run of attempts) {
    try {
      raw = await withTimeout(run(), 8000, "newsletterFetchMessages");
      if (raw) {
        lastErr = null;
        break;
      }
    } catch (err) {
      lastErr = err;
    }
  }
  if (lastErr && !raw) {
    const msg = lastErr?.message || String(lastErr);
    channelLastError.set(jid, msg);
    console.warn(`Channel fetch failed for ${jid}: ${msg}`);
    return store.messages.get(jid) || [];
  }
  channelLastError.delete(jid);
  const list = extractMessagesFromNewsletterRaw(raw, jid);
  const saved = [];
  for (const item of list) {
    const msgContent = item?.message || item?.content || null;
    if (!msgContent) continue;
    let normalizedContent = msgContent;
    if (typeof normalizeMessageContent === "function" && !(msgContent instanceof Uint8Array) && !Buffer.isBuffer(msgContent)) {
      try {
        normalizedContent = normalizeMessageContent(msgContent) || msgContent;
      } catch {
        normalizedContent = msgContent;
      }
    }
    if (typeof normalizedContent === "object" && !Buffer.isBuffer(normalizedContent) && !(normalizedContent instanceof Uint8Array)) {
      if (typeof getContentType === "function") {
        const type = getContentType(normalizedContent);
        if (!type && !normalizedContent.conversation) continue;
      }
    } else {
      continue;
    }
    const normalizedMsg = item?.key
      ? { ...item, message: normalizedContent }
      : {
        key: {
          remoteJid: jid,
          id: String(item?.server_id || item?.id || `${Date.now()}_${Math.random().toString(36).slice(2, 6)}`),
          fromMe: false,
        },
        message: normalizedContent,
        messageTimestamp: item?.timestamp || item?.creation_time || item?.t || Math.floor(Date.now() / 1000),
      };
    const rec = recordMessage(normalizedMsg, { isHistory: true });
    if (rec) saved.push(rec);
  }
  if (saved.length > 0) {
    broadcast("chats_synced", buildDeduplicatedChats());
  }
  return saved;
}

async function hydrateAllGroupsAndChannels() {
  if (!sock || connectionState !== "connected") return;
  try {
    if (typeof sock.groupFetchAllParticipating === "function") {
      const groups = await withTimeout(sock.groupFetchAllParticipating(), 15_000, "groupFetchAllParticipating");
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
          lastMessageAt: toTimestampMs(meta.creation, 0),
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

  for (const jid of Array.from(store.channels.keys()).slice(0, 20)) {
    try {
      await hydrateChannelMetadata(jid);
    } catch {
    }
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
    const msgs = store.messages.get(canonJid) || [];
    const onlyTechnicalStub = msgs.length > 0 && msgs.every((m) => m.isEncryptedNotice && !m.isViewOnce && m.noticeKind === "encrypted_message");
    const hasHistory = Boolean(
      (!onlyTechnicalStub && ((chat.lastMessage && String(chat.lastMessage).trim().length > 0) || msgs.length > 0)) ||
      chat.startedByUser === true ||
      chat.pinned === true ||
      chat.unreadCount > 0,
    );
    if (!chat.isGroup && !hasHistory) {
      continue;
    }
    if (chat.isGroup && !hasHistory && !(chat.lastMessageAt > 0)) {
      continue;
    }
    const key = isGroupJid(canonJid) ? canonJid : canonicalDigits(phoneDigits(canonJid));
    if (!key) continue;
    const resolvedName = isGroupJid(canonJid)
      ? chat.name
      : displayNameForJid(canonJid, "", { allowFallback: false });
    const latestMsg = msgs.length > 0 ? msgs[msgs.length - 1] : null;
    const effectiveTs = Math.max(Number(chat.lastMessageAt || 0), Number(latestMsg?.timestamp || 0));
    const existing = merged.get(key);
    const pres = store.presence.get(canonJid);
    const isTyping = now - (store.typing.get(canonJid) || 0) < TYPING_TTL_MS;
    const isOnline = Boolean(pres?.online && now - (pres?.updatedAt || 0) < 180_000);
    const normalized = {
      ...chat,
      jid: canonJid,
      phone: isGroupJid(canonJid) ? phoneDigits(canonJid) : key,
      name: resolvedName,
      lastMessage: (chat.lastMessage || latestMsg?.text || ""),
      lastMessageStatus: chat.lastMessageStatus || latestMsg?.status || "sent",
      lastMessageAt: effectiveTs,
      avatarUrl: avatarEndpoint(canonJid),
      typing: isTyping,
      online: isOnline,
      lastSeen: Number(pres?.lastSeen || 0),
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
        startedByUser: Boolean(existing.startedByUser || normalized.startedByUser),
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

function removeStatusById(statusId) {
  if (!statusId) return false;
  const existed = store.statuses.delete(statusId);
  store.statusRecipients.delete(statusId);
  removeMediaById(statusId);
  if (existed) {
    scheduleSave();
    broadcast("status_delete", { id: statusId });
  }
  return existed;
}

function recordMessage(msg, { isHistory = false } = {}) {
  const key = msg?.key || {};
  if (key.remoteJid && key.remoteJidAlt) registerLidMapping(key.remoteJid, key.remoteJidAlt);
  if (key.participant && key.participantAlt) registerLidMapping(key.participant, key.participantAlt);

  const rawRemote = stripDevice(key.remoteJid || "");
  if (!rawRemote) return null;

  const jid = rawRemote === "status@broadcast" ? rawRemote : resolveCanonicalJid(rawRemote);
  if (!jid || (isLidJid(jid) && jid !== "status@broadcast")) return null;

  const normalizedContent = typeof normalizeMessageContent === "function"
    ? (normalizeMessageContent(msg.message) || msg.message)
    : msg.message;
  const proto = normalizedContent?.protocolMessage || msg.message?.protocolMessage;
  if (proto && (proto.type === 0 || proto.type === "REVOKE") && proto.key?.id) {
    const targetId = proto.key.id;
    const protoRemote = stripDevice(proto.key.remoteJid || rawRemote);
    if (protoRemote === "status@broadcast" || jid === "status@broadcast") {
      removeStatusById(targetId);
      return null;
    }
    const targetJid = resolveCanonicalJid(protoRemote);
    const list = store.messages.get(targetJid);
    if (list) {
      const idx = list.findIndex((m) => m.id === targetId);
      if (idx >= 0) {
        list.splice(idx, 1);
        store.messages.set(targetJid, list);
        removeMediaById(targetId);
        scheduleSave();
        broadcast("message_delete", { jid: targetJid, id: targetId });
      }
    }
    return null;
  }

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

  if (proto && proto.type !== 0 && proto.type !== "REVOKE") {
    if (proto.editedMessage && proto.key?.id) {
      const targetJid = resolveCanonicalJid(stripDevice(proto.key.remoteJid || rawRemote));
      const editedParsed = extractMediaAndText(proto.editedMessage);
      if (editedParsed.text && store.messages.has(targetJid)) {
        const list = store.messages.get(targetJid);
        const found = list.find((m) => m.id === proto.key.id);
        if (found) {
          found.text = editedParsed.text;
          scheduleSave();
          broadcast("message_update", found);
        }
      }
    }
    return null;
  }

  let parsed = extractMediaAndText(msg.message);
  if (!parsed.text && parsed.mediaType === "unknown") {
    const stubType = Number(msg.messageStubType || 0);
    if (jid === "status@broadcast") return null;
    const msgKeys = msg.message ? Object.keys(msg.message) : [];
    const onlySignalKeys = msgKeys.length > 0 && msgKeys.every((k) =>
      k === "senderKeyDistributionMessage" ||
      k === "fastRatchetKeySenderKeyDistributionMessage" ||
      k === "protocolMessage" ||
      k === "messageContextInfo" ||
      k === "keepInChatMessage" ||
      k === "encReactionMessage",
    );
    if (onlySignalKeys) return null;
    if (!store.chats.has(jid) && !isGroupJid(jid) && !isChannelJid(jid) && (stubType === 2 || stubType === 1 || msg.message?.ciphertext)) {
      return null;
    }
    const hasEncryptedPayload = Boolean(
      msg.message?.ciphertext ||
      stubType === 2 ||
      stubType === 1 ||
      (msgKeys.length > 0 && !msg.message?.protocolMessage && !msg.message?.reactionMessage),
    );
    if (!hasEncryptedPayload) return null;
    parsed = {
      text: "This message can only be viewed in WhatsApp",
      mediaType: "encrypted_notice",
      noticeKind: "encrypted_message",
      mimetype: null,
      fileName: null,
      ptt: false,
      seconds: 0,
      width: 0,
      height: 0,
      fileSize: 0,
      hasMedia: false,
      isEncryptedNotice: true,
      sha256: null,
    };
  }

  const timestamp = toTimestampMs(msg.messageTimestamp, Date.now());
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
  const starKey = `${jid}:${msgId}`;
  const isStarred = Boolean(msg.starred || store.starredMessageIds.has(starKey) || store.starredStickers.has(msgId));
  if (isStarred) store.starredMessageIds.add(starKey);

  if (parsed.hasMedia) {
    storeRawMessage(msgId, jid, msg, parsed.mediaType === "sticker");
    if (parsed.mediaType === "sticker" && jid !== "status@broadcast") {
      if (isStarred) {
        const hadArchive = store.starredStickers.has(msgId);
        store.starredStickers.set(msgId, {
          id: msgId,
          jid,
          senderId: senderJid,
          fromMe,
          timestamp,
          sha256: parsed.sha256 || null,
        });
        console.log(`Sticker captured (starred${hadArchive ? ", refetched" : ""}): jid=${jid} id=${msgId} fromMe=${fromMe}`);
        void cacheStickerFromMessage(msgId, jid, msg, parsed, fromMe);
      } else if (!isHistory) {
        void ensureMediaFile(msgId, jid);
      }
    }
  }

  const mediaUrl = parsed.hasMedia
    ? `/api/media/${encodeURIComponent(msgId)}?jid=${encodeURIComponent(jid)}`
    : null;
  const cachedNow = parsed.hasMedia && isMediaCached(msgId);
  const cachedSize = cachedNow ? (store.mediaFiles.get(msgId)?.size || parsed.fileSize || 0) : (parsed.fileSize || 0);

  if (jid === "status@broadcast") {
    storeRawMessage(msgId, jid, msg);
    const unwrapped = unwrapStatusMessage(msg.message);
    const statusMeta = extractEmbeddedStatusMeta(msg.message, unwrapped);
    if (parsed.mediaType === "unknown") {
      console.log(`Status unknown payload keys id=${msgId}:`, Object.keys(msg.message || {}), Object.keys(unwrapped || {}));
    }
    const bgInt = unwrapped?.extendedTextMessage?.backgroundArgb ?? msg.message?.extendedTextMessage?.backgroundArgb;
    const prevStatus = store.statuses.get(msgId);
    const isStatusPlaceholder =
      (parsed.mediaType === "image" && String(parsed.text || "").trim().toLowerCase() === "photo") ||
      (parsed.mediaType === "video" && String(parsed.text || "").trim().toLowerCase() === "video");
    const cleanStatusText = isStatusPlaceholder ? "" : parsed.text;
    const candidateStatus = {
      id: msgId,
      senderJid,
      senderName: fromMe ? (connectedUser?.name || "You") : senderName,
      text: cleanStatusText,
      mediaType: parsed.mediaType,
      mediaUrl,
      avatarUrl: fromMe ? (connectedUser?.id ? avatarEndpoint(connectedUser.id) : null) : avatarEndpoint(senderJid),
      backgroundColor: typeof bgInt === "number" ? `#${(bgInt >>> 0).toString(16).padStart(8, "0").slice(2)}` : (prevStatus?.backgroundColor || "#006874"),
      timestamp,
      fromMe,
      font: Number(unwrapped?.extendedTextMessage?.font || msg.message?.extendedTextMessage?.font || prevStatus?.font || 1),
      durationSeconds: parsed.seconds || 0,
      width: parsed.width || 0,
      height: parsed.height || 0,
      sha256: parsed.sha256 || null,
      mediaDownloaded: cachedNow,
      mediaSize: cachedSize,
      viewed: fromMe ? true : Boolean(prevStatus?.viewed),
      likedByMe: Boolean(prevStatus?.likedByMe),
      muted: store.mutedStatusSenders.has(senderJid),
      isCustomAudience: Boolean(statusMeta.isCustomAudience || prevStatus?.isCustomAudience),
      audienceName: statusMeta.audienceName || prevStatus?.audienceName || null,
      audienceEmoji: statusMeta.audienceEmoji || prevStatus?.audienceEmoji || null,
      musicTitle: statusMeta.musicTitle || prevStatus?.musicTitle || null,
      musicArtist: statusMeta.musicArtist || prevStatus?.musicArtist || null,
      musicArtworkUrl: statusMeta.musicArtworkUrl || prevStatus?.musicArtworkUrl || null,
      musicAudioUrl: statusMeta.musicAudioUrl || prevStatus?.musicAudioUrl || null,
      musicDurationSeconds: statusMeta.musicDurationSeconds || prevStatus?.musicDurationSeconds || 0,
    };
    const duplicateStatus = Array.from(store.statuses.values()).find((s) =>
      s.id !== msgId && isSameStatusUpload(s, candidateStatus),
    );
    if (duplicateStatus) {
      const incomingBetter = statusQualityScore(candidateStatus) > statusQualityScore(duplicateStatus);
      const mergedCaption = duplicateStatus.text || candidateStatus.text || "";
      if (incomingBetter) {
        const oldId = duplicateStatus.id;
        const upgraded = {
          ...candidateStatus,
          text: mergedCaption,
          timestamp: Math.max(duplicateStatus.timestamp || 0, candidateStatus.timestamp || 0),
          viewed: Boolean(duplicateStatus.viewed || candidateStatus.viewed),
          likedByMe: Boolean(duplicateStatus.likedByMe || candidateStatus.likedByMe),
          isCustomAudience: Boolean(duplicateStatus.isCustomAudience || candidateStatus.isCustomAudience),
          audienceName: candidateStatus.audienceName || duplicateStatus.audienceName || null,
          audienceEmoji: candidateStatus.audienceEmoji || duplicateStatus.audienceEmoji || null,
          musicTitle: candidateStatus.musicTitle || duplicateStatus.musicTitle || null,
          musicArtist: candidateStatus.musicArtist || duplicateStatus.musicArtist || null,
          musicArtworkUrl: candidateStatus.musicArtworkUrl || duplicateStatus.musicArtworkUrl || null,
          musicAudioUrl: candidateStatus.musicAudioUrl || duplicateStatus.musicAudioUrl || null,
          musicDurationSeconds: candidateStatus.musicDurationSeconds || duplicateStatus.musicDurationSeconds || 0,
        };
        store.statuses.delete(oldId);
        store.statuses.set(msgId, upgraded);
        scheduleSave();
        broadcast("status_delete", { id: oldId });
        broadcast("status_item", upgraded);
        if (parsed.hasMedia && !cachedNow && !isHistory) {
          void ensureMediaFile(msgId, "status@broadcast");
        }
        return upgraded;
      }
      let patched = false;
      if (!duplicateStatus.text && candidateStatus.text) {
        duplicateStatus.text = candidateStatus.text;
        patched = true;
      }
      if (!duplicateStatus.musicTitle && candidateStatus.musicTitle) {
        duplicateStatus.musicTitle = candidateStatus.musicTitle;
        duplicateStatus.musicArtist = candidateStatus.musicArtist || duplicateStatus.musicArtist || null;
        duplicateStatus.musicArtworkUrl = candidateStatus.musicArtworkUrl || duplicateStatus.musicArtworkUrl || null;
        duplicateStatus.musicAudioUrl = candidateStatus.musicAudioUrl || duplicateStatus.musicAudioUrl || null;
        duplicateStatus.musicDurationSeconds = candidateStatus.musicDurationSeconds || duplicateStatus.musicDurationSeconds || 0;
        patched = true;
      }
      if (!duplicateStatus.isCustomAudience && candidateStatus.isCustomAudience) {
        duplicateStatus.isCustomAudience = true;
        duplicateStatus.audienceName = candidateStatus.audienceName || duplicateStatus.audienceName || null;
        duplicateStatus.audienceEmoji = candidateStatus.audienceEmoji || duplicateStatus.audienceEmoji || null;
        patched = true;
      }
      if (patched) {
        store.statuses.set(duplicateStatus.id, duplicateStatus);
        scheduleSave();
        broadcast("status_item", duplicateStatus);
      }
      return duplicateStatus;
    }
    store.statuses.set(msgId, candidateStatus);
    scheduleSave();
    broadcast("status_item", candidateStatus);
    if (parsed.hasMedia && !cachedNow && !isHistory) {
      void ensureMediaFile(msgId, "status@broadcast");
    }
    return candidateStatus;
  }

  const reply = extractContextReply(msg.message);
  const mentions = extractContextMentions(msg.message, parsed.text, jid);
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
    width: parsed.width || 0,
    height: parsed.height || 0,
    mediaDownloaded: cachedNow,
    mediaSize: cachedSize,
    starred: isStarred,
    sha256: parsed.sha256 || null,
    timestamp,
    status: fromMe ? "sent" : "delivered",
    replyToId: reply.replyToId,
    replyToText: reply.replyToText,
    replyToSender: reply.replyToSender,
    isViewOnce: Boolean(parsed.isViewOnce),
    viewOnceOpened: false,
    isEncryptedNotice: Boolean(parsed.isEncryptedNotice),
    noticeKind: parsed.noticeKind || null,
    mentionedJids: mentions.mentionedJids,
    mentionsMe: mentions.mentionsMe,
    mentionsAll: mentions.mentionsAll,
    senderAvatarUrl: fromMe ? (connectedUser?.id ? avatarEndpoint(connectedUser.id) : null) : avatarEndpoint(senderJid),
    channelAvatarUrl: isChannelJid(jid) ? avatarEndpoint(jid) : null,
    reactions: {},
  };

  const list = store.messages.get(jid) || [];
  const existingById = list.find((m) => m.id === normalized.id);
  const isMediaEcho = Boolean(
    !existingById &&
    parsed.hasMedia &&
    parsed.sha256 &&
    list.some((m) =>
      m.fromMe === normalized.fromMe &&
      m.mediaType === normalized.mediaType &&
      m.sha256 === parsed.sha256 &&
      Math.abs((m.timestamp || 0) - normalized.timestamp) < 12_000,
    ),
  );
  let mergedIntoHdPair = false;
  if (!existingById && !isMediaEcho && (parsed.mediaType === "image" || parsed.mediaType === "video") && !parsed.isViewOnce) {
    const isVideo = normalized.mediaType === "video";
    const placeholder = isVideo ? "video" : "photo";
    const newRatio = normalized.width > 0 && normalized.height > 0 ? normalized.width / normalized.height : 0;
    const newCap = (normalized.text || "").trim().toLowerCase();
    const pair = list.find((m) => {
      if (m.mediaType !== normalized.mediaType || m.fromMe !== normalized.fromMe || m.senderId !== normalized.senderId) return false;
      if (Math.abs((m.timestamp || 0) - normalized.timestamp) > (isVideo ? 30_000 : 20_000)) return false;
      const existingCap = (m.text || "").trim().toLowerCase();
      if (newCap !== existingCap && !(newCap === placeholder || existingCap === placeholder)) return false;
      if (m.sha256 && normalized.sha256 && m.sha256 === normalized.sha256) return false;
      if (isVideo && m.durationSeconds > 0 && normalized.durationSeconds > 0) {
        if (Math.abs(m.durationSeconds - normalized.durationSeconds) > 1) return false;
      }
      const oldRatio = m.width > 0 && m.height > 0 ? m.width / m.height : 0;
      if (newRatio > 0 && oldRatio > 0 && Math.abs(newRatio - oldRatio) > (isVideo ? 0.12 : 0.08)) return false;
      const oldArea = (m.width || 0) * (m.height || 0);
      const newArea = (normalized.width || 0) * (normalized.height || 0);
      const oldSize = m.mediaSize || 0;
      const newSize = normalized.mediaSize || 0;
      const minSizeDiff = isVideo ? 80_000 : 20_000;
      const sizeDiffers = (oldSize > 0 && newSize > 0 && Math.abs(oldSize - newSize) > minSizeDiff) ||
        (oldArea > 0 && newArea > 0 && Math.abs(oldArea - newArea) > 100_000);
      return sizeDiffers;
    });
    if (pair) {
      mergedIntoHdPair = true;
      const oldScore = ((pair.width || 0) * (pair.height || 0)) * 1000 + (pair.mediaSize || 0);
      const newScore = ((normalized.width || 0) * (normalized.height || 0)) * 1000 + (normalized.mediaSize || 0);
      const hdVersion = newScore >= oldScore ? normalized : pair;
      const stdVersion = newScore >= oldScore ? pair : normalized;
      const hdId = hdVersion.hdMediaId || hdVersion.id;
      const hdUrl = hdVersion.hdMediaUrl || hdVersion.mediaUrl;
      const hdSize = hdVersion.hdMediaSize || hdVersion.mediaSize || 0;
      const hdDownloaded = Boolean(hdVersion.hdMediaDownloaded || isMediaCached(hdId));
      const hdW = hdVersion.width || 0;
      const hdH = hdVersion.height || 0;
      pair.id = stdVersion.id;
      pair.mediaUrl = stdVersion.mediaUrl;
      pair.mediaSize = stdVersion.mediaSize;
      pair.width = stdVersion.width;
      pair.height = stdVersion.height;
      pair.mediaDownloaded = stdVersion.mediaDownloaded;
      pair.sha256 = stdVersion.sha256;
      pair.hasHd = true;
      pair.hdMediaId = hdId;
      pair.hdMediaUrl = hdUrl;
      pair.hdMediaSize = hdSize;
      pair.hdMediaDownloaded = hdDownloaded;
      pair.hdWidth = hdW;
      pair.hdHeight = hdH;
      const pairCapLower = (pair.text || "").trim().toLowerCase();
      if ((pairCapLower === "photo" || pairCapLower === "video") && normalized.text && normalized.text.trim().toLowerCase() !== placeholder) {
        pair.text = normalized.text;
      }
      scheduleSave();
      broadcast("message_update", pair);
      console.log(`Merged HD/non-HD ${normalized.mediaType} pair in ${jid}: std=${pair.id} (${pair.width}x${pair.height}) hd=${pair.hdMediaId} (${pair.hdWidth}x${pair.hdHeight})`);
    }
  }
  const isDuplicate = Boolean(existingById || isMediaEcho || mergedIntoHdPair);
  const seenKey = `${jid}:${normalized.id}`;
  const wasAlreadySeen = isDuplicate || seenMessageIds.has(seenKey);
  if (!isDuplicate) {
    list.push(normalized);
    list.sort((a, b) => a.timestamp - b.timestamp);
    store.messages.set(jid, list.slice(-MAX_MESSAGES_PER_CHAT));
  } else if (existingById && isStarred && !existingById.starred) {
    existingById.starred = true;
    scheduleSave();
    broadcast("message_update", existingById);
  }
  if (seenMessageIds.size > 20_000) seenMessageIds.clear();
  seenMessageIds.add(seenKey);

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
    if (!isHistory && !wasAlreadySeen) {
      broadcast("channel_update", existing);
      broadcast("message", normalized);
    }
    if (existing.name === jid.split("@")[0] || existing.name === "Channel") {
      void hydrateChannelMetadata(jid);
    }
    return { ...normalized, __isNew: !wasAlreadySeen };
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
    lastMessageStatus: "sent",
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

  if (!isDuplicate && timestamp >= (existingChat.lastMessageAt || 0)) {
    existingChat.lastMessage = parsed.text;
    existingChat.lastSenderName = senderName;
    existingChat.lastFromMe = fromMe;
    existingChat.lastMessageStatus = normalized.status;
    existingChat.lastMessageAt = timestamp;
  }

  store.chats.set(jid, existingChat);
  scheduleSave();
  if (!isHistory && !wasAlreadySeen) {
    broadcast("message", normalized);
    broadcast("chat_update", enrichChatSnapshot(existingChat));
  }
  return { ...normalized, __isNew: !wasAlreadySeen };
}

function enrichChatSnapshot(chat) {
  const canonJid = resolveCanonicalJid(chat.jid);
  const pres = store.presence.get(canonJid);
  const now = Date.now();
  return {
    ...chat,
    jid: canonJid,
    avatarUrl: avatarEndpoint(canonJid),
    typing: now - (store.typing.get(canonJid) || 0) < TYPING_TTL_MS,
    online: Boolean(pres?.online && now - (pres?.updatedAt || 0) < 180_000),
    lastSeen: Number(pres?.lastSeen || 0),
  };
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
  if (process.env.USE_LIVE_WA_VERSION === "1" && typeof fetchLatestWaWebVersion === "function") {
    try {
      const live = await withTimeout(fetchLatestWaWebVersion({}), 8000, "fetchLatestWaWebVersion");
      if (Array.isArray(live?.version) && live.version.length === 3) {
        return { version: live.version, source: "wa-web" };
      }
    } catch (err) {
      console.warn("fetchLatestWaWebVersion failed, falling back:", err?.message || err);
    }
  }
  try {
    if (typeof fetchLatestBaileysVersion === "function") {
      const info = await withTimeout(fetchLatestBaileysVersion(), 8000, "fetchLatestBaileysVersion");
      if (Array.isArray(info?.version) && info.version.length === 3) {
        return { version: info.version, source: "baileys" };
      }
    }
  } catch (err) {
    console.warn("fetchLatestBaileysVersion failed, using bundled version:", err?.message || err);
  }
  return { version: null, source: "bundled" };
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
    console.log(
      version
        ? `Starting WhatsApp socket with WA v${version.join(".")} (${source})`
        : "Starting WhatsApp socket with bundled WA version",
    );

    connectionState = "connecting";
    lastError = "";
    broadcast("status", serverStatusPayload());

    sock = makeWASocket({
      ...(version ? { version } : {}),
      auth: {
        creds: state.creds,
        keys: state.keys,
      },
      logger,
      markOnlineOnConnect: false,
      syncFullHistory: false,
      shouldSyncHistoryMessage: (msg) => msg?.syncType !== 4,
      shouldIgnoreJid: (jid) => !jid || jid === "broadcast",
      defaultQueryTimeoutMs: 25_000,
      connectTimeoutMs: 30_000,
      keepAliveIntervalMs: 25_000,
      retryRequestDelayMs: 1_500,
      maxMsgRetryCount: 2,
      msgRetryCounterCache,
      getMessage: async (key) => {
        const msgId = key?.id;
        if (!msgId) return undefined;
        const canonJid = resolveCanonicalJid(key?.remoteJid || "");
        const raw = rawMessages.get(`${canonJid}:${msgId}`) || rawMessages.get(msgId);
        if (!raw?.message) return undefined;
        if (typeof key?.fromMe === "boolean" && typeof raw.key?.fromMe === "boolean" && key.fromMe !== raw.key.fromMe) {
          return undefined;
        }
        return raw.message;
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
      for (const c of updates || []) {
        recordContactObject(c);
        const rawId = stripDevice(c?.id || "");
        if (rawId && c?.imgUrl !== undefined) {
          const nextImg = String(c.imgUrl || "");
          if (lastContactImgUrl.get(rawId) !== nextImg) {
            lastContactImgUrl.set(rawId, nextImg);
            invalidateAvatar(rawId, true);
          }
        }
      }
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
        const incomingUnread = toNumericLong(ch.unreadCount);
        if (incomingUnread !== null && incomingUnread >= 0) {
          const prevUnread = Number(prev.unreadCount || 0);
          const localSet = unreadNotifyIdsByChat.get(jid);
          const localCount = localSet ? localSet.size : 0;
          if (incomingUnread === 0) {
            if (prevUnread > 0 && Date.now() - (lastLocalReadAt.get(jid) || 0) < 30_000) {
              prev.unreadCount = 0;
              unreadNotifyIdsByChat.delete(jid);
            } else if (!lastServerUnreadAt.has(jid)) {
              prev.unreadCount = 0;
              unreadNotifyIdsByChat.delete(jid);
            } else if (!prev.isGroup) {
              prev.unreadCount = 0;
              unreadNotifyIdsByChat.delete(jid);
            }
          } else {
            prev.unreadCount = prev.isGroup ? Math.max(incomingUnread, localCount) : Math.max(incomingUnread, localCount > 1 ? localCount : incomingUnread);
          }
          if (prev.unreadCount !== prevUnread) {
            console.log(`Unread upsert ${jid}: ${prevUnread} -> ${prev.unreadCount} (raw=${incomingUnread} local=${localCount})`);
          }
          lastServerUnreadAt.set(jid, Date.now());
        }
        prev.archived = Boolean(ch.archived ?? prev.archived);
        prev.pinned = Boolean(ch.pinned || prev.pinned);
        const parsedMute = parseMuteState(ch.muteEndTime ?? ch.mute);
        if (parsedMute !== undefined) prev.muted = parsedMute;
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
        const incomingUnread = toNumericLong(ch.unreadCount);
        if (incomingUnread !== null && incomingUnread >= 0) {
          const prevUnread = Number(prev.unreadCount || 0);
          const localSet = unreadNotifyIdsByChat.get(jid);
          const localCount = localSet ? localSet.size : 0;
          if (incomingUnread === 0) {
            prev.unreadCount = 0;
            unreadNotifyIdsByChat.delete(jid);
            lastServerUnreadAt.delete(jid);
          } else {
            prev.unreadCount = prev.isGroup
              ? Math.max(incomingUnread, localCount)
              : Math.max(incomingUnread, localCount);
            lastServerUnreadAt.set(jid, Date.now());
          }
          if (prev.unreadCount !== prevUnread) {
            console.log(`Unread update ${jid}: ${prevUnread} -> ${prev.unreadCount} (raw=${incomingUnread} local=${localCount})`);
          }
        }
        if (typeof ch.archived === "boolean") prev.archived = ch.archived;
        if (typeof ch.pinned === "number" || typeof ch.pinned === "boolean") prev.pinned = Boolean(ch.pinned);
        const parsedMute = parseMuteState(ch.muteEndTime ?? ch.mute);
        if (parsedMute !== undefined) prev.muted = parsedMute;
        if (ch.name && prev.isGroup) prev.name = ch.name;
        if (ch.conversationTimestamp) {
          prev.lastMessageAt = Math.max(prev.lastMessageAt || 0, toTimestampMs(ch.conversationTimestamp));
        }
        store.chats.set(jid, prev);
        broadcast("chat_update", enrichChatSnapshot(prev));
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
        const parsedUnread = toNumericLong(ch.unreadCount);
        const incomingUnread = parsedUnread !== null && parsedUnread >= 0 ? parsedUnread : null;
        const prevUnread = Number(prev?.unreadCount || 0);
        const resolvedUnread = incomingUnread === null
          ? prevUnread
          : (incomingUnread > 0 ? Math.max(prevUnread, incomingUnread) : prevUnread);
        if (incomingUnread !== null) {
          if (resolvedUnread !== prevUnread) {
            console.log(`Unread history ${jid}: ${prevUnread} -> ${resolvedUnread} (raw=${incomingUnread})`);
          }
          lastServerUnreadAt.set(jid, Date.now());
        }
        const parsedMute = parseMuteState(ch.muteEndTime ?? ch.mute);
        store.chats.set(jid, {
          jid,
          name,
          phone: phoneDigits(jid),
          isGroup: isGroupJid(jid),
          unreadCount: resolvedUnread,
          lastMessage: prev?.lastMessage || "",
          lastSenderName: prev?.lastSenderName || "",
          lastFromMe: Boolean(prev?.lastFromMe),
          lastMessageStatus: prev?.lastMessageStatus || "sent",
          lastMessageAt: Math.max(prev?.lastMessageAt || 0, toTimestampMs(ch.conversationTimestamp)),
          pinned: Boolean(ch.pinned ?? prev?.pinned),
          archived: Boolean(ch.archived ?? prev?.archived),
          muted: parsedMute !== undefined ? parsedMute : Boolean(prev?.muted),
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
      const incrementedChats = new Set();
      for (const m of messages || []) {
        const saved = recordMessage(m, { isHistory: false });
        const rawJid = stripDevice(m.key?.remoteJid || "");
        const jid = rawJid === "status@broadcast" ? rawJid : resolveCanonicalJid(rawJid);
        if (!m.key?.fromMe && jid && jid !== "status@broadcast" && !isLidJid(jid) && store.typing.has(jid)) {
          setTypingState(jid, false);
          broadcast("typing", { jid, typing: false });
        }
        if (
          saved &&
          saved.__isNew &&
          type === "notify" &&
          !m.key?.fromMe &&
          jid &&
          jid !== "status@broadcast" &&
          !isChannelJid(jid) &&
          !isLidJid(jid)
        ) {
          const countKey = `${jid}:${saved.id}`;
          const msgTs = toTimestampMs(m.messageTimestamp, Date.now());
          const readAt = lastLocalReadAt.get(jid) || 0;
          if (!countedUnreadMessageIds.has(countKey) && msgTs > readAt) {
            if (countedUnreadMessageIds.size > 10_000) countedUnreadMessageIds.clear();
            countedUnreadMessageIds.add(countKey);
            let localSet = unreadNotifyIdsByChat.get(jid);
            if (!localSet) {
              localSet = new Set();
              unreadNotifyIdsByChat.set(jid, localSet);
            }
            localSet.add(saved.id);
            const chat = store.chats.get(jid);
            if (chat) {
              const prevUnread = Number(chat.unreadCount || 0);
              const serverRecent = Date.now() - (lastServerUnreadAt.get(jid) || 0) < 2500;
              const nextUnread = serverRecent && prevUnread >= localSet.size
                ? Math.max(prevUnread, localSet.size)
                : Math.max(prevUnread + 1, localSet.size);
              if (nextUnread !== prevUnread) {
                chat.unreadCount = nextUnread;
                store.chats.set(chat.jid, chat);
                incrementedChats.add(chat.jid);
              }
            }
          }
        }
      }
      if (incrementedChats.size > 0) {
        scheduleSave();
        for (const cj of incrementedChats) {
          const chat = store.chats.get(cj);
          if (chat) broadcast("chat_update", enrichChatSnapshot(chat));
        }
      }
    });

    sock.ev.on("messages.delete", (payload) => {
      const keys = payload?.keys || [];
      for (const k of keys) {
        const rawRemote = stripDevice(k?.remoteJid || "");
        const targetId = k?.id;
        if (!targetId) continue;
        if (rawRemote === "status@broadcast") {
          removeStatusById(targetId);
          continue;
        }
        const targetJid = resolveCanonicalJid(rawRemote);
        const list = store.messages.get(targetJid);
        if (list) {
          const idx = list.findIndex((m) => m.id === targetId);
          if (idx >= 0) {
            list.splice(idx, 1);
            store.messages.set(targetJid, list);
            removeMediaById(targetId);
            scheduleSave();
            broadcast("message_delete", { jid: targetJid, id: targetId });
          }
        }
      }
    });

    sock.ev.on("messages.media-update", (updates) => {
      for (const item of updates || []) {
        const id = item?.key?.id || "unknown";
        const jid = item?.key?.remoteJid || "none";
        const errCode = item?.error?.output?.statusCode || item?.error?.code || "";
        const errMsg = item?.error?.message || "";
        const updateKeys = item?.update && typeof item.update === "object" ? Object.keys(item.update).join(",") : "";
        console.log(`WA media-update event: jid=${jid} id=${id} hasUpdate=${Boolean(item?.update)}${updateKeys ? ` keys=${updateKeys}` : ""} err=${errCode ? `${errCode} ` : ""}${errMsg || "none"}`);
      }
    });

    sock.ev.on("messages.update", (updates) => {
      for (const item of updates || []) {
        const rawRemote = stripDevice(item.key?.remoteJid || "");
        const id = item.key?.id;
        if (!id) continue;
        if (rawRemote === "status@broadcast") {
          const st = store.statuses.get(id);
          if (st && item.update?.status >= 4 && !st.fromMe && !st.viewed) {
            st.viewed = true;
            scheduleSave();
            broadcast("status_viewed", { id, senderJid: st.senderJid });
          }
          continue;
        }
        const jid = resolveCanonicalJid(rawRemote);
        if (!jid) continue;
        const list = store.messages.has(jid) ? store.messages.get(jid) : [];
        const found = list.find((m) => m.id === id);
        if (typeof item.update?.starred === "boolean") {
          const sk = `${jid}:${id}`;
          console.log(
            `Star update received from WA: jid=${jid} id=${id} starred=${item.update.starred} found=${Boolean(found)} mediaType=${found?.mediaType || "unknown"}`,
          );
          if (item.update.starred) {
            store.starredMessageIds.add(sk);
          } else {
            store.starredMessageIds.delete(sk);
            store.starredStickers.delete(id);
          }
          if (!found && item.update.starred) {
            console.warn(`Star update for message not in local history: jid=${jid} id=${id}`);
          }
        }
        if (!found) {
          scheduleSave();
          continue;
        }
        if (item.update?.status === 3 && found.status !== "read") found.status = "delivered";
        if (item.update?.status >= 4) {
          found.status = "read";
          if (found.isViewOnce && !found.fromMe && !found.viewOnceOpened) {
            found.viewOnceOpened = true;
            found.mediaUrl = null;
            found.mediaDownloaded = false;
            removeMediaById(found.id);
          }
        }
        if (typeof item.update?.starred === "boolean") {
          found.starred = item.update.starred;
          if (item.update.starred && found.mediaType === "sticker") {
            store.starredStickers.set(id, {
              id,
              jid,
              senderId: found.senderId || null,
              fromMe: Boolean(found.fromMe),
              timestamp: found.timestamp || 0,
              sha256: found.sha256 || null,
            });
            const raw = findRawMessage(id, jid);
            if (raw || isMediaCached(id)) {
              const parsed = raw ? extractMediaAndText(raw.message) : { sha256: found.sha256 || null };
              void cacheStickerFromMessage(id, jid, raw || { messageTimestamp: found.timestamp }, parsed, found.fromMe);
            } else {
              console.warn(`Starred sticker missing raw meta on update: jid=${jid} id=${id} fromMe=${Boolean(found.fromMe)} ts=${found.timestamp}`);
              void requestStickerHistoryRefetch(jid, found);
            }
          }
        }
        const chat = store.chats.get(jid);
        if (chat && found.fromMe && list[list.length - 1]?.id === id) {
          chat.lastMessageStatus = found.status;
          store.chats.set(jid, chat);
          broadcast("chat_update", enrichChatSnapshot(chat));
        }
        scheduleSave();
        broadcast("message_update", found);
      }
    });

    sock.ev.on("message-receipt.update", (updates) => {
      for (const item of updates || []) {
        const rawRemote = stripDevice(item.key?.remoteJid || "");
        const id = item.key?.id;
        if (!id) continue;
        const receipt = item.receipt || {};
        if (rawRemote === "status@broadcast") {
          const st = store.statuses.get(id);
          if (st && (receipt.readTimestamp || receipt.playedTimestamp) && !st.fromMe && !st.viewed) {
            st.viewed = true;
            scheduleSave();
            broadcast("status_viewed", { id, senderJid: st.senderJid });
          }
          continue;
        }
        const jid = resolveCanonicalJid(rawRemote);
        if (!jid || !store.messages.has(jid)) continue;
        const list = store.messages.get(jid);
        const found = list.find((m) => m.id === id);
        if (!found) continue;
        if (receipt.readTimestamp || receipt.playedTimestamp) {
          found.status = "read";
          if (found.isViewOnce && !found.fromMe && !found.viewOnceOpened) {
            found.viewOnceOpened = true;
            found.mediaUrl = null;
            found.mediaDownloaded = false;
            removeMediaById(found.id);
          }
        } else if (receipt.receiptTimestamp && found.status !== "read") found.status = "delivered";
        const chat = store.chats.get(jid);
        if (chat && found.fromMe && list[list.length - 1]?.id === id) {
          chat.lastMessageStatus = found.status;
          store.chats.set(jid, chat);
          broadcast("chat_update", enrichChatSnapshot(chat));
        }
        scheduleSave();
        broadcast("message_update", found);
      }
    });

    sock.ev.on("presence.update", ({ id, presences }) => {
      const cleanId = resolveCanonicalJid(id);
      if (isLidJid(cleanId)) return;
      const entries = Object.values(presences || {});
      const anyTyping = entries.some(
        (p) => p?.lastKnownPresence === "composing" || p?.lastKnownPresence === "recording",
      );
      const anyAvailable = entries.some(
        (p) => p?.lastKnownPresence === "available" || p?.lastKnownPresence === "composing" || p?.lastKnownPresence === "recording",
      );
      const lastSeenSec = entries.reduce((max, p) => {
        const n = Number(p?.lastSeen || 0);
        return Number.isFinite(n) && n > max ? n : max;
      }, 0);
      const prevPres = store.presence.get(cleanId) || {};
      const nextPres = {
        online: anyAvailable,
        lastSeen: lastSeenSec > 0 ? (lastSeenSec > 1e12 ? lastSeenSec : lastSeenSec * 1000) : (prevPres.lastSeen || 0),
        updatedAt: Date.now(),
      };
      store.presence.set(cleanId, nextPres);
      setTypingState(cleanId, anyTyping);
      broadcast("presence", {
        jid: cleanId,
        typing: anyTyping,
        online: nextPres.online,
        lastSeen: nextPres.lastSeen,
      });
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
  const forceRefresh = req.query.refresh === "1";
  const cached = avatarCache.get(jid);
  if (!forceRefresh && cached && cached.expiresAt > Date.now()) {
    res.set("Cache-Control", "public, max-age=300");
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
      const prevKey = stableAvatarKey(cached?.url);
      const nextKey = stableAvatarKey(url);
      const changed = Boolean(prevKey && nextKey && prevKey !== nextKey);
      avatarCache.set(jid, { url, expiresAt: Date.now() + 6 * 60 * 60 * 1000 });
      if (changed) {
        avatarVersions.set(jid, Date.now());
        const chat = store.chats.get(jid);
        if (chat) {
          chat.avatarUrl = avatarEndpoint(jid);
          store.chats.set(jid, chat);
          broadcast("chat_update", enrichChatSnapshot(chat));
        }
      }
      res.set("Cache-Control", "public, max-age=3600");
      return res.redirect(302, url);
    }
  } catch {
  }
  avatarCache.set(jid, { url: null, expiresAt: Date.now() + 5 * 60 * 1000 });
  return res.status(404).end();
});

app.get("/api/media/:id", requireAuth, async (req, res) => {
  const id = decodeURIComponent(req.params.id);
  const rawJid = req.query.jid ? String(req.query.jid) : "";
  const force = req.query.force === "1" || req.query.r !== undefined;
  const jidHint = rawJid === "status@broadcast" ? "status@broadcast" : (rawJid ? resolveCanonicalJid(rawJid) : null);
  const info = await ensureMediaFile(id, jidHint, { force });
  if (!info?.path || !fs.existsSync(info.path)) {
    console.warn(`GET /api/media/${id} -> 404 (jid=${jidHint || "none"}, force=${force})`);
    return res.status(404).json({ error: "Media unavailable." });
  }
  const stat = fs.statSync(info.path);
  const total = stat.size;
  const mediaType = store.statuses.get(id)?.mediaType || "";
  const mime = cleanMimeForHttp(info.mimetype, mediaType);
  if (mediaType === "video" || mime.startsWith("video/")) {
    console.log(`GET /api/media/${id} -> 200 mime=${mime} size=${total} path=${path.basename(info.path)} range=${req.headers.range || "none"}`);
  }
  res.setHeader("Content-Type", mime);
  res.setHeader("Accept-Ranges", "bytes");
  res.setHeader(
    "Cache-Control",
    mime.includes("webp") ? "public, max-age=604800, immutable" : "public, max-age=86400",
  );

  const range = req.headers.range;
  if (range) {
    const match = /bytes=(\d*)-(\d*)/.exec(range);
    const start = match && match[1] ? Number(match[1]) : 0;
    const end = match && match[2] ? Number(match[2]) : total - 1;
    if (!Number.isFinite(start) || !Number.isFinite(end) || start >= total || start > end) {
      res.setHeader("Content-Range", `bytes */${total}`);
      return res.status(416).end();
    }
    const clampedEnd = Math.min(end, total - 1);
    res.status(206);
    res.setHeader("Content-Range", `bytes ${start}-${clampedEnd}/${total}`);
    res.setHeader("Content-Length", clampedEnd - start + 1);
    return fs.createReadStream(info.path, { start, end: clampedEnd }).pipe(res);
  }
  res.setHeader("Content-Length", total);
  fs.createReadStream(info.path).pipe(res);
});

app.post("/api/media/:id/download", requireAuth, async (req, res) => {
  const id = decodeURIComponent(req.params.id);
  const rawJid = String(req.body?.jid || req.query?.jid || "");
  const jidHint = rawJid === "status@broadcast" ? "status@broadcast" : (rawJid ? resolveCanonicalJid(rawJid) : null);
  const info = await ensureMediaFile(id, jidHint);
  if (!info?.path || !fs.existsSync(info.path)) {
    return res.status(404).json({ error: "Media unavailable or expired on WhatsApp." });
  }
  const size = fs.statSync(info.path).size;
  res.json({
    ok: true,
    mediaDownloaded: true,
    mediaSize: size,
    mediaUrl: `/api/media/${encodeURIComponent(id)}${jidHint ? `?jid=${encodeURIComponent(jidHint)}` : ""}`,
  });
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

app.post("/api/stickers/save-from-message", requireAuth, async (req, res) => {
  const jid = resolveCanonicalJid(String(req.body?.jid || ""));
  const messageId = String(req.body?.id || "").trim();
  if (!jid || !messageId) {
    return res.status(400).json({ error: "Missing chat jid or message id." });
  }
  const list = store.messages.get(jid) || [];
  const target = list.find((m) => m.id === messageId);
  if (!target || target.mediaType !== "sticker") {
    return res.status(404).json({ error: "Sticker message not found." });
  }
  store.starredStickers.set(messageId, {
    id: messageId,
    jid,
    senderId: target.senderId || null,
    fromMe: Boolean(target.fromMe),
    timestamp: target.timestamp || 0,
    sha256: target.sha256 || null,
  });
  scheduleSave();
  const raw = findRawMessage(messageId, jid);
  const cached = isMediaCached(messageId);
  if (!raw && !cached) {
    const anchorId = await requestStickerHistoryRefetch(jid, target);
    return res.status(404).json({
      error: anchorId
        ? "Old sticker media data missing; requested refetch from WhatsApp."
        : "Old sticker media data missing and unavailable from WhatsApp.",
      refetchRequested: Boolean(anchorId),
    });
  }
  const parsed = raw ? extractMediaAndText(raw.message) : { sha256: target.sha256 || null };
  const ok = await cacheStickerFromMessage(
    messageId,
    jid,
    raw || { messageTimestamp: target.timestamp },
    parsed,
    Boolean(target.fromMe),
  );
  if (!ok) {
    return res.status(502).json({ error: "Failed to download sticker from WhatsApp." });
  }
  const stickers = Array.from(store.stickers.values())
    .filter((s) => s.savedByUser)
    .sort((a, b) => (b.timestamp || 0) - (a.timestamp || 0));
  res.json({ ok: true, stickers });
});

app.post("/api/stickers/sync", requireAuth, async (_req, res) => {
  if (stickerSyncInFlight) {
    const stickers = Array.from(store.stickers.values())
      .filter((s) => s.savedByUser)
      .sort((a, b) => (b.timestamp || 0) - (a.timestamp || 0));
    return res.json({
      ok: true,
      syncInProgress: true,
      totalStickersInHistory: 0,
      stickerMetaCount: store.stickerMeta.size,
      starredFound: store.starredStickers.size,
      rawAvailable: 0,
      cachedStickersOnDisk: 0,
      queued: 0,
      downloaded: 0,
      downloadErrors: 0,
      refetchRequested: 0,
      appStateResynced: false,
      stickers,
    });
  }
  stickerSyncInFlight = true;
  try {
  let appStateResynced = false;
  if (sock && connectionState === "connected" && typeof sock.resyncAppState === "function") {
    try {
      await withTimeout(sock.resyncAppState(["regular_low", "regular_high", "regular"], false), 7000, "resyncAppState");
      appStateResynced = true;
      console.log("Sticker sync: app-state resynced (regular_low, regular_high, regular)");
    } catch (err) {
      console.warn("Sticker sync: app-state resync skipped:", err?.message || err);
    }
  }

  let totalMessages = 0;
  let totalStickersInHistory = 0;
  let cachedAnyStickers = 0;
  let starredFound = 0;
  let rawAvailable = 0;
  let cachedStickersOnDisk = 0;
  let queued = 0;
  let downloaded = 0;
  let downloadErrors = 0;
  let refetchRequested = 0;
  const tasks = [];
  const missingRefetches = [];
  const seenStarredIds = new Set();

  for (const [jid, list] of store.messages.entries()) {
    for (const msg of list) {
      totalMessages += 1;
      if (msg.mediaType === "sticker") {
        totalStickersInHistory += 1;
        if (findRawMessage(msg.id, jid) || isMediaCached(msg.id)) {
          cachedAnyStickers += 1;
        }
      }
      const sk = `${jid}:${msg.id}`;
      const isStarred = Boolean(msg.starred || store.starredMessageIds.has(sk) || store.starredStickers.has(msg.id));
      if (msg.mediaType === "sticker" && isStarred) {
        seenStarredIds.add(msg.id);
        store.starredStickers.set(msg.id, {
          id: msg.id,
          jid,
          senderId: msg.senderId || null,
          fromMe: Boolean(msg.fromMe),
          timestamp: msg.timestamp || 0,
          sha256: msg.sha256 || null,
        });
        starredFound += 1;
        const raw = findRawMessage(msg.id, jid);
        const cached = isMediaCached(msg.id);
        if (raw) rawAvailable += 1;
        if (cached) cachedStickersOnDisk += 1;
        if (raw || cached) {
          queued += 1;
          const parsed = raw ? extractMediaAndText(raw.message) : { sha256: msg.sha256 || null };
          tasks.push(() => cacheStickerFromMessage(msg.id, jid, raw || { messageTimestamp: msg.timestamp }, parsed, msg.fromMe));
        } else {
          console.warn(`Starred sticker missing raw meta: jid=${jid} id=${msg.id} fromMe=${Boolean(msg.fromMe)} sender=${msg.senderId || "unknown"} ts=${msg.timestamp}`);
          missingRefetches.push({ jid, id: msg.id, fromMe: Boolean(msg.fromMe), senderId: msg.senderId || null, timestamp: msg.timestamp });
        }
      }
    }
  }

  for (const item of store.starredStickers.values()) {
    if (!item?.id || !item?.jid || seenStarredIds.has(item.id)) continue;
    starredFound += 1;
    const raw = findRawMessage(item.id, item.jid);
    const cached = isMediaCached(item.id);
    if (raw) rawAvailable += 1;
    if (cached) cachedStickersOnDisk += 1;
    if (raw || cached) {
      queued += 1;
      const parsed = raw ? extractMediaAndText(raw.message) : { sha256: item.sha256 || null };
      tasks.push(() => cacheStickerFromMessage(item.id, item.jid, raw || { messageTimestamp: item.timestamp }, parsed, Boolean(item.fromMe)));
    } else {
      missingRefetches.push({ jid: item.jid, id: item.id, fromMe: Boolean(item.fromMe), senderId: item.senderId || null, timestamp: item.timestamp });
    }
  }

  for (let i = 0; i < tasks.length; i += 4) {
    const batch = tasks.slice(i, i + 4).map((fn) => fn());
    const results = await Promise.allSettled(batch);
    for (const r of results) {
      if (r.status === "fulfilled" && r.value) downloaded += 1;
      else downloadErrors += 1;
    }
  }

  if (missingRefetches.length > 0 && sock && connectionState === "connected" && typeof sock.fetchMessageHistory === "function") {
    const usedAnchors = new Set();
    for (const reqItem of missingRefetches) {
      if (refetchRequested >= 12) break;
      const anchor = pickStickerRefetchAnchor(reqItem.jid, reqItem);
      const anchorKey = `${reqItem.jid}:${anchor.id}`;
      if (usedAnchors.has(anchorKey)) continue;
      usedAnchors.add(anchorKey);
      const requestedId = await requestStickerHistoryRefetch(reqItem.jid, reqItem);
      if (requestedId) refetchRequested += 1;
    }
  }

  if (downloaded === 0 && downloadErrors > 0) {
    const probeCandidates = Array.from(store.stickerMeta.values())
      .filter((m) => m?.id && !store.starredStickers.has(m.id) && !isMediaCached(m.id))
      .sort((a, b) => (b.messageTimestamp || 0) - (a.messageTimestamp || 0))
      .slice(0, 2);
    for (const meta of probeCandidates) {
      const rebuilt = deserializeStickerMeta(meta);
      if (!rebuilt) continue;
      const buf = await downloadWhatsAppMediaVerified(meta.id, rebuilt, "sticker", "probe");
      console.log(`Sticker probe ${meta.id}: ok=${Boolean(buf?.length)} bytes=${buf?.length || 0} jid=${meta.jid} ts=${meta.messageTimestamp}`);
    }
  }

  console.log(
    `Starred sticker sync: totalMessages=${totalMessages}, totalStickers=${totalStickersInHistory}, cachedAnyStickers=${cachedAnyStickers}, stickerMeta=${store.stickerMeta.size}, starredArchive=${store.starredStickers.size}, starredSet=${store.starredMessageIds.size}, starredStickers=${starredFound}, rawAvailable=${rawAvailable}, cached=${cachedStickersOnDisk}, queued=${queued}, downloaded=${downloaded}, errors=${downloadErrors}, refetchRequested=${refetchRequested}, appStateResynced=${appStateResynced}`,
  );
  const stickers = Array.from(store.stickers.values())
    .filter((s) => s.savedByUser)
    .sort((a, b) => (b.timestamp || 0) - (a.timestamp || 0));
  res.json({
    ok: true,
    totalMessages,
    totalStickersInHistory,
    cachedAnyStickers,
    stickerMetaCount: store.stickerMeta.size,
    starredMessagesTotal: store.starredMessageIds.size,
    starredFound,
    rawAvailable,
    cachedStickersOnDisk,
    queued,
    downloaded,
    downloadErrors,
    refetchRequested,
    appStateResynced,
    hasFfmpeg,
    stickers,
  });
  } finally {
    stickerSyncInFlight = false;
  }
});

app.get("/api/contacts", requireAuth, (_req, res) => {
  res.json({ contacts: buildDeduplicatedContacts() });
});

app.post("/api/chats/:jid/subscribe-presence", requireAuth, async (req, res) => {
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  if (sock && connectionState === "connected" && !isChannelJid(jid) && typeof sock.presenceSubscribe === "function") {
    try {
      await withTimeout(sock.presenceSubscribe(jid), 5000, "presenceSubscribe");
    } catch {
    }
  }
  const pres = store.presence.get(jid);
  res.json({
    ok: true,
    online: Boolean(pres?.online && Date.now() - (pres?.updatedAt || 0) < 180_000),
    lastSeen: Number(pres?.lastSeen || 0),
  });
});

app.get("/api/contacts/:jid/info", requireAuth, async (req, res) => {
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  const isGroup = isGroupJid(jid);
  const isChannel = isChannelJid(jid);
  const chat = store.chats.get(jid);
  const channel = isChannel ? store.channels.get(jid) : null;
  const pres = store.presence.get(jid);
  const messages = store.messages.get(jid) || [];

  let about = "";
  let aboutUpdatedAt = 0;
  let groupDescription = "";
  let groupParticipantsCount = 0;
  let isBlocked = false;
  let isBusiness = false;
  let businessCategory = "";
  let businessDescription = "";
  let businessWebsite = "";
  let businessEmail = "";
  let businessAddress = "";
  let commonGroups = [];

  if (sock && connectionState === "connected") {
    if (!isGroup && !isChannel) {
      const candidateJids = [jid];
      const altLid = findMappedLidForPhone(jid);
      if (altLid) candidateJids.push(altLid);

      if (typeof sock.fetchStatus === "function") {
        for (const targetJid of candidateJids) {
          if (about) break;
          try {
            const st = await withTimeout(sock.fetchStatus(targetJid), 6000, "fetchStatus");
            const arr = Array.isArray(st) ? st : (st ? [st] : []);
            for (const entry of arr) {
              const rawVal =
                typeof entry?.status?.status === "string"
                  ? entry.status.status
                  : (typeof entry?.status === "string"
                    ? entry.status
                    : (typeof entry?.about === "string" ? entry.about : ""));
              if (rawVal.trim()) {
                about = rawVal.trim();
                const setAt = entry?.setAt ?? entry?.status?.setAt;
                if (setAt) aboutUpdatedAt = toTimestampMs(setAt, 0);
                break;
              }
            }
          } catch (err) {
            console.warn(`fetchStatus failed for ${targetJid}:`, err?.message || err);
          }
        }
      }

      const cachedBiz = businessProfileCache.get(jid);
      if (cachedBiz && cachedBiz.expiresAt > Date.now()) {
        isBusiness = cachedBiz.isBusiness;
        businessCategory = cachedBiz.businessCategory;
        businessDescription = cachedBiz.businessDescription;
        businessWebsite = cachedBiz.businessWebsite;
        businessEmail = cachedBiz.businessEmail;
        businessAddress = cachedBiz.businessAddress;
      } else if (typeof sock.getBusinessProfile === "function") {
        try {
          const bp = await withTimeout(sock.getBusinessProfile(jid), 5000, "getBusinessProfile");
          if (bp && (bp.wid || bp.description || bp.category || bp.email || bp.address)) {
            isBusiness = true;
            businessCategory = String(bp.category || "").trim();
            businessDescription = String(bp.description || "").trim();
            businessEmail = String(bp.email || "").trim();
            businessAddress = String(bp.address || "").trim();
            const sites = Array.isArray(bp.website) ? bp.website : [];
            businessWebsite = String(sites[0] || "").trim();
          }
          businessProfileCache.set(jid, {
            isBusiness,
            businessCategory,
            businessDescription,
            businessWebsite,
            businessEmail,
            businessAddress,
            expiresAt: Date.now() + 10 * 60 * 1000,
          });
        } catch {
          businessProfileCache.set(jid, {
            isBusiness: false,
            businessCategory: "",
            businessDescription: "",
            businessWebsite: "",
            businessEmail: "",
            businessAddress: "",
            expiresAt: Date.now() + 10 * 60 * 1000,
          });
        }
      }
      if (!about && businessDescription) about = businessDescription;
      if (isDefaultWhatsAppBio(about)) about = "";

      if (blocklistCache.expiresAt < Date.now() && typeof sock.fetchBlocklist === "function") {
        try {
          const list = await withTimeout(sock.fetchBlocklist(), 5000, "fetchBlocklist");
          blocklistCache.set = new Set((list || []).map((b) => resolveCanonicalJid(b)));
          blocklistCache.expiresAt = Date.now() + 5 * 60 * 1000;
        } catch {
        }
      }
      isBlocked = blocklistCache.set.has(jid);
    } else if (isGroup && typeof sock.groupMetadata === "function") {
      try {
        const meta = await withTimeout(sock.groupMetadata(jid), 8000, "groupMetadata");
        groupDescription = meta?.desc || "";
        groupParticipantsCount = Array.isArray(meta?.participants) ? meta.participants.length : 0;
        if (meta?.subject && chat) {
          chat.name = meta.subject;
          store.chats.set(jid, chat);
        }
      } catch {
      }
    }
  }

  if (!isGroup && !isChannel) {
    for (const [gjid, gchat] of store.chats.entries()) {
      if (!isGroupJid(gjid)) continue;
      const gmsgs = store.messages.get(gjid) || [];
      if (gmsgs.some((m) => m.senderId === jid)) {
        commonGroups.push({
          jid: gjid,
          name: gchat.name || "WhatsApp Group",
          avatarUrl: avatarEndpoint(gjid),
        });
      }
    }
  }

  const sharedMedia = messages
    .filter((m) => m.mediaType === "image" || m.mediaType === "video" || m.mediaType === "sticker" || m.mediaType === "document")
    .slice(-30)
    .reverse()
    .map((m) => ({
      id: m.id,
      mediaType: m.mediaType,
      mediaUrl: m.mediaUrl,
      text: m.text,
      timestamp: m.timestamp,
    }));

  const freshAvatarUrl = avatarEndpoint(jid);
  res.json({
    jid,
    name: isChannel ? (channel?.name || jid.split("@")[0]) : (chat?.name || displayNameForJid(jid, "", { allowFallback: true })),
    phone: isGroup || isChannel ? "" : phoneDigits(jid),
    about: isChannel ? (channel?.description || "") : (isGroup ? groupDescription : about),
    aboutUpdatedAt,
    avatarUrl: freshAvatarUrl,
    isGroup,
    isChannel,
    isBusiness,
    businessCategory,
    businessDescription,
    businessWebsite,
    businessEmail,
    businessAddress,
    groupParticipantsCount,
    channelSubscribers: Number(channel?.subscribers || 0),
    channelIsAdmin: Boolean(channel?.isAdmin),
    channelFollowing: Boolean(channel?.following ?? true),
    online: Boolean(pres?.online && Date.now() - (pres?.updatedAt || 0) < 180_000),
    lastSeen: Number(pres?.lastSeen || 0),
    isBlocked,
    pinned: Boolean(chat?.pinned),
    muted: Boolean(chat?.muted),
    archived: Boolean(chat?.archived),
    mediaCount: sharedMedia.length,
    sharedMedia,
    commonGroups: commonGroups.slice(0, 12),
  });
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
    startedByUser: true,
    avatarUrl: avatarEndpoint(jid),
  };
  existing.startedByUser = true;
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
  const list = (store.messages.get(jid) || []).slice(-limit);
  res.json({ messages: list });
});

function isBadRequestError(err) {
  const code = err?.output?.statusCode ?? err?.data;
  const msg = String(err?.message || "").toLowerCase();
  return code === 400 || code === 406 || msg.includes("bad-request") || msg.includes("not-acceptable");
}

function formatSendError(err) {
  const status = err?.output?.statusCode;
  const data = err?.data;
  const msg = err?.message || String(err || "Unknown error");
  const details = [];
  if (status) details.push(`status=${status}`);
  if (data !== undefined && data !== null && typeof data !== "object") details.push(`data=${data}`);
  return details.length ? `${msg} (${details.join(", ")})` : msg;
}

function logSendFailure(stage, jid, err) {
  const stackLine = String(err?.stack || "").split("\n").slice(0, 3).join(" | ");
  console.warn(`sendMessage [${stage}] failed for ${jid}: ${formatSendError(err)}${stackLine ? ` :: ${stackLine}` : ""}`);
}

function findMappedLidForPhone(phoneJid) {
  const target = stripDevice(phoneJid);
  if (!target || isLidJid(target)) return null;
  for (const [lid, phone] of store.lidToPhone.entries()) {
    if (stripDevice(phone) === target && isLidJid(lid)) {
      return lid;
    }
  }
  return null;
}

function clearPeerSessionFiles(jid) {
  const digits = phoneDigits(jid);
  if (!digits || digits.length < 5) return 0;
  let removed = 0;
  try {
    const pattern = new RegExp(`^session-${digits}([._:-].*)?\\.json$`);
    const files = fs.readdirSync(AUTH_DIR);
    for (const file of files) {
      if (pattern.test(file)) {
        fs.rmSync(path.join(AUTH_DIR, file), { force: true });
        removed += 1;
      }
    }
  } catch {
  }
  return removed;
}

async function resolveSendJid(jid) {
  let target = resolveCanonicalJid(jid);
  if (!isGroupJid(target) && !isChannelJid(target) && target !== "status@broadcast" && sock && typeof sock.onWhatsApp === "function") {
    try {
      const checked = await withTimeout(sock.onWhatsApp(phoneDigits(target)), 5000, "onWhatsApp");
      if (Array.isArray(checked) && checked[0]?.exists && checked[0]?.jid) {
        target = resolveCanonicalJid(checked[0].jid);
      }
    } catch {
    }
  }
  return target;
}

async function sendMessageSafe(jid, content, options = {}) {
  try {
    return await withTimeout(sock.sendMessage(jid, content, options), 20_000, "sendMessage");
  } catch (err) {
    if (!isBadRequestError(err)) throw err;
    logSendFailure("initial", jid, err);

    const retryJid = await resolveSendJid(jid);
    const cleanOpts = { ...options };
    delete cleanOpts.quoted;

    try {
      console.warn(`sendMessage bad-request for ${jid}, retrying cleanly without quote -> ${retryJid}...`);
      return await withTimeout(sock.sendMessage(retryJid, content, cleanOpts), 20_000, "sendMessage retry");
    } catch (retryErr) {
      if (!isBadRequestError(retryErr)) throw retryErr;
      logSendFailure("clean-retry", retryJid, retryErr);

      const isDirect = !isGroupJid(retryJid) && !isChannelJid(retryJid) && retryJid !== "status@broadcast";
      if (!isDirect) throw retryErr;

      const removed = clearPeerSessionFiles(retryJid);
      console.warn(`Cleared ${removed} stale session file(s) for ${retryJid}, asserting fresh session...`);
      if (typeof sock.assertSessions === "function") {
        try {
          await withTimeout(sock.assertSessions([retryJid], true), 10_000, "assertSessions");
        } catch (sessErr) {
          console.warn(`assertSessions failed for ${retryJid}:`, sessErr?.message || sessErr);
        }
      }

      try {
        return await withTimeout(sock.sendMessage(retryJid, content, cleanOpts), 20_000, "sendMessage fresh-session retry");
      } catch (freshErr) {
        if (!isBadRequestError(freshErr)) throw freshErr;
        logSendFailure("fresh-session-retry", retryJid, freshErr);

        const mappedLid = findMappedLidForPhone(retryJid);
        if (!mappedLid) {
          throw new Error(`WhatsApp rejected send (${formatSendError(freshErr)}). Try unlinking and re-pairing in Termux if this happens for all contacts.`);
        }

        clearPeerSessionFiles(mappedLid);
        if (typeof sock.assertSessions === "function") {
          try {
            await withTimeout(sock.assertSessions([mappedLid], true), 10_000, "assertSessions lid");
          } catch {
          }
        }
        console.warn(`Retrying send via mapped LID ${mappedLid} for ${retryJid}...`);
        return await withTimeout(sock.sendMessage(mappedLid, content, cleanOpts), 20_000, "sendMessage lid retry");
      }
    }
  }
}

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
      const rawQuoted = rawMessages.get(`${jid}:${replyToId}`) || rawMessages.get(replyToId);
      const target = (store.messages.get(jid) || []).find((m) => m.id === replyToId);
      if (rawQuoted?.key) {
        options = { quoted: rawQuoted };
      } else if (target) {
        options = {
          quoted: {
            key: {
              remoteJid: jid,
              id: target.id,
              fromMe: target.fromMe,
              ...(isGroupJid(jid) && !target.fromMe && target.senderId ? { participant: target.senderId } : {}),
            },
            message: { conversation: target.text },
          },
        };
      }
    }
    const sent = await sendMessageSafe(jid, { text }, options);
    const saved = recordMessage(sent);
    res.json({ ok: true, message: saved });
  } catch (err) {
    console.error("Failed to send message:", err?.message || err);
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
    const requestedDuration = Number(req.body?.durationSeconds || 0);
    const requestedWidth = Number(req.body?.width || 0);
    const requestedHeight = Number(req.body?.height || 0);
    const thumbB64 = String(req.body?.thumbnailBase64 || "").trim();
    const jpegThumbnail = thumbB64 ? Buffer.from(thumbB64, "base64") : undefined;
    let content;
    let savedMime = rawMime;
    if (mediaType === "image") {
      savedMime = rawMime || "image/jpeg";
      content = {
        image: buffer,
        caption: caption || undefined,
        mimetype: savedMime,
        width: requestedWidth > 0 ? requestedWidth : undefined,
        height: requestedHeight > 0 ? requestedHeight : undefined,
        jpegThumbnail,
      };
    } else if (mediaType === "video") {
      savedMime = rawMime || "video/mp4";
      content = {
        video: buffer,
        caption: caption || undefined,
        mimetype: savedMime,
        width: requestedWidth > 0 ? requestedWidth : undefined,
        height: requestedHeight > 0 ? requestedHeight : undefined,
        seconds: requestedDuration > 0 ? requestedDuration : undefined,
        jpegThumbnail,
      };
    } else if (mediaType === "voice" || mediaType === "audio") {
      if (mediaType === "voice") {
        const prepared = await prepareWhatsAppVoiceBuffer(buffer, rawMime);
        buffer = prepared.buffer;
        savedMime = prepared.mimetype;
        content = {
          audio: buffer,
          ptt: prepared.isOggOpus,
          mimetype: savedMime,
          seconds: requestedDuration > 0 ? requestedDuration : undefined,
          waveform: prepared.isOggOpus ? buildVoiceWaveform(buffer, 64) : undefined,
        };
      } else {
        const isOggOpus = rawMime.includes("ogg") || rawMime.includes("opus");
        savedMime = rawMime || "audio/mp4";
        content = {
          audio: buffer,
          ptt: requestedPtt && isOggOpus,
          mimetype: savedMime,
          seconds: requestedDuration > 0 ? requestedDuration : undefined,
        };
      }
    } else if (mediaType === "sticker") {
      savedMime = "image/webp";
      content = { sticker: buffer, mimetype: savedMime };
    } else {
      savedMime = rawMime || "application/octet-stream";
      content = { document: buffer, mimetype: savedMime, fileName, caption: caption || undefined };
    }
    const sent = await sendMessageSafe(jid, content, options);
    const saved = recordMessage(sent);
    if (saved?.id) {
      const info = await saveBufferMedia(saved.id, buffer, savedMime, mediaType);
      saved.mediaDownloaded = true;
      saved.mediaSize = info.size || buffer.length;
      if (requestedWidth > 0 && !saved.width) saved.width = requestedWidth;
      if (requestedHeight > 0 && !saved.height) saved.height = requestedHeight;
    }
    res.json({ ok: true, message: saved });
  } catch (err) {
    console.error("Failed to send media:", err?.message || err);
    res.status(500).json({ error: err?.message || "Failed to send media." });
  }
});

app.post("/api/chats/:jid/read", requireAuth, async (req, res) => {
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  lastLocalReadAt.set(jid, Date.now());
  lastServerUnreadAt.delete(jid);
  unreadNotifyIdsByChat.delete(jid);
  const chat = store.chats.get(jid);
  if (chat) {
    chat.unreadCount = 0;
    store.chats.set(jid, chat);
    scheduleSave();
    broadcast("chat_update", enrichChatSnapshot(chat));
  }
  if (sock && connectionState === "connected") {
    const group = isGroupJid(jid);
    const unreadKeys = (store.messages.get(jid) || [])
      .filter((m) => !m.fromMe)
      .slice(-15)
      .map((m) => {
        const key = { remoteJid: jid, id: m.id, fromMe: false };
        if (group && m.senderId) key.participant = resolveCanonicalJid(m.senderId);
        return key;
      });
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
  const enriched = enrichChatSnapshot(chat);
  broadcast("chat_update", enriched);
  res.json({ chat: enriched });
});

app.delete("/api/chats/:jid", requireAuth, async (req, res) => {
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  const deleteOnWhatsApp = req.query.deleteOnWhatsApp === "1" || req.body?.deleteOnWhatsApp === true;
  const msgs = store.messages.get(jid) || [];
  const lastMsg = msgs.length > 0 ? msgs[msgs.length - 1] : null;
  if (deleteOnWhatsApp && sock && connectionState === "connected" && typeof sock.chatModify === "function") {
    try {
      await sock.chatModify(
        {
          delete: true,
          lastMessages: lastMsg
            ? [{ key: { remoteJid: jid, fromMe: Boolean(lastMsg.fromMe), id: lastMsg.id }, messageTimestamp: Math.floor((lastMsg.timestamp || Date.now()) / 1000) }]
            : [],
        },
        jid,
      );
    } catch (err) {
      console.warn("chatModify delete skipped:", err?.message || err);
    }
  }
  store.chats.delete(jid);
  store.messages.delete(jid);
  unreadNotifyIdsByChat.delete(jid);
  lastServerUnreadAt.delete(jid);
  scheduleSave();
  broadcast("chat_delete", { jid });
  res.json({ ok: true, deletedOnWhatsApp: deleteOnWhatsApp });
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

app.post("/api/messages/:id/star", requireAuth, async (req, res) => {
  const messageId = decodeURIComponent(req.params.id);
  const jid = resolveCanonicalJid(String(req.body?.jid || ""));
  const star = Boolean(req.body?.star);
  const list = store.messages.get(jid) || [];
  const target = list.find((m) => m.id === messageId);
  if (!target) return res.status(404).json({ error: "Message not found." });

  const sk = `${jid}:${messageId}`;
  target.starred = star;
  if (star) {
    store.starredMessageIds.add(sk);
    if (target.mediaType === "sticker") {
      store.starredStickers.set(messageId, {
        id: messageId,
        jid,
        senderId: target.senderId || null,
        fromMe: Boolean(target.fromMe),
        timestamp: target.timestamp || 0,
        sha256: target.sha256 || null,
      });
      const raw = findRawMessage(messageId, jid);
      if (raw || isMediaCached(messageId)) {
        const parsed = raw ? extractMediaAndText(raw.message) : { sha256: target.sha256 || null };
        void cacheStickerFromMessage(messageId, jid, raw || { messageTimestamp: target.timestamp }, parsed, target.fromMe);
      } else {
        void requestStickerHistoryRefetch(jid, target);
      }
    }
  } else {
    store.starredMessageIds.delete(sk);
    store.starredStickers.delete(messageId);
  }
  scheduleSave();
  broadcast("message_update", target);

  if (sock && connectionState === "connected" && typeof sock.chatModify === "function") {
    try {
      await sock.chatModify(
        { star: { messages: [{ id: target.id, fromMe: target.fromMe }], star } },
        jid,
      );
    } catch (err) {
      console.warn("chatModify star skipped:", err?.message || err);
    }
  }
  res.json({ ok: true, starred: star });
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
  const deduped = [];
  const rawList = Array.from(store.statuses.values())
    .filter((s) => (s.timestamp || 0) >= cutoff)
    .sort((a, b) => (b.timestamp || 0) - (a.timestamp || 0));
  for (const s of rawList) {
    const canon = s.senderJid ? resolveCanonicalJid(s.senderJid) : s.senderJid;
    const normalizedItem = {
      ...s,
      senderJid: canon,
      senderName: s.fromMe ? (connectedUser?.name || "You") : displayNameForJid(canon, s.senderName || "", { allowFallback: true }),
      avatarUrl: canon && !isLidJid(canon) ? avatarEndpoint(canon) : null,
      muted: store.mutedStatusSenders.has(canon),
    };
    const dupIdx = deduped.findIndex((d) => isSameStatusUpload(d, normalizedItem));
    if (dupIdx >= 0) {
      const existing = deduped[dupIdx];
      const keepNew = statusQualityScore(normalizedItem) > statusQualityScore(existing);
      const winner = keepNew ? normalizedItem : existing;
      const loser = keepNew ? existing : normalizedItem;
      deduped[dupIdx] = {
        ...winner,
        text: winner.text || loser.text || "",
        timestamp: Math.max(winner.timestamp || 0, loser.timestamp || 0),
        viewed: Boolean(winner.viewed || loser.viewed),
        likedByMe: Boolean(winner.likedByMe || loser.likedByMe),
        isCustomAudience: Boolean(winner.isCustomAudience || loser.isCustomAudience),
        audienceName: winner.audienceName || loser.audienceName || null,
        audienceEmoji: winner.audienceEmoji || loser.audienceEmoji || null,
        musicTitle: winner.musicTitle || loser.musicTitle || null,
        musicArtist: winner.musicArtist || loser.musicArtist || null,
        musicArtworkUrl: winner.musicArtworkUrl || loser.musicArtworkUrl || null,
        musicAudioUrl: winner.musicAudioUrl || loser.musicAudioUrl || null,
        musicDurationSeconds: winner.musicDurationSeconds || loser.musicDurationSeconds || 0,
      };
      continue;
    }
    deduped.push(normalizedItem);
  }
  res.json({ statuses: deduped });
});

app.post("/api/statuses/mute", requireAuth, async (req, res) => {
  const rawJid = String(req.body?.senderJid || "").trim();
  const muted = Boolean(req.body?.muted ?? true);
  if (!rawJid) return res.status(400).json({ error: "Missing senderJid." });
  const targetJid = resolveCanonicalJid(rawJid);
  if (muted) store.mutedStatusSenders.add(targetJid);
  else store.mutedStatusSenders.delete(targetJid);
  for (const [id, st] of store.statuses.entries()) {
    if (resolveCanonicalJid(st.senderJid) === targetJid) {
      st.muted = muted;
      store.statuses.set(id, st);
      broadcast("status_item", st);
    }
  }
  if (sock && connectionState === "connected" && typeof sock.chatModify === "function") {
    try {
      await sock.chatModify({ mute: muted ? -1 : null }, targetJid);
    } catch (err) {
      console.warn("status mute sync skipped:", err?.message || err);
    }
  }
  scheduleSave();
  res.json({ ok: true, senderJid: targetJid, muted });
});

function isBlockedPreviewHost(hostname) {
  const host = String(hostname || "").toLowerCase();
  return (
    !host ||
    host === "localhost" ||
    host === "127.0.0.1" ||
    host === "::1" ||
    host.endsWith(".local") ||
    /^10\./.test(host) ||
    /^192\.168\./.test(host) ||
    /^172\.(1[6-9]|2\d|3[01])\./.test(host) ||
    /^169\.254\./.test(host)
  );
}

function decodeHtmlEntities(str) {
  return String(str || "")
    .replace(/&#x([0-9a-f]+);/gi, (_m, hex) => {
      const cp = parseInt(hex, 16);
      return Number.isFinite(cp) ? String.fromCodePoint(cp) : "";
    })
    .replace(/&#(\d+);/g, (_m, dec) => {
      const cp = parseInt(dec, 10);
      return Number.isFinite(cp) ? String.fromCodePoint(cp) : "";
    })
    .replace(/&amp;/g, "&")
    .replace(/&quot;/g, '"')
    .replace(/&apos;|&#39;/g, "'")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&nbsp;/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function extractYouTubeVideoId(urlObj) {
  const host = urlObj.hostname.toLowerCase().replace(/^(www|m|music)\./, "");
  if (host === "youtu.be") {
    const id = urlObj.pathname.split("/").filter(Boolean)[0] || "";
    return /^[A-Za-z0-9_-]{11}$/.test(id) ? id : null;
  }
  if (host === "youtube.com" || host === "youtube-nocookie.com") {
    const v = urlObj.searchParams.get("v");
    if (v && /^[A-Za-z0-9_-]{11}$/.test(v)) return v;
    const parts = urlObj.pathname.split("/").filter(Boolean);
    if (parts.length >= 2 && ["shorts", "embed", "live", "v"].includes(parts[0])) {
      return /^[A-Za-z0-9_-]{11}$/.test(parts[1]) ? parts[1] : null;
    }
  }
  return null;
}

async function fetchJsonWithTimeout(url, timeoutMs = 6000) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const resp = await fetch(url, {
      redirect: "follow",
      signal: controller.signal,
      headers: {
        "User-Agent": "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
        "Accept": "application/json,text/plain,*/*",
      },
    });
    if (!resp.ok) return null;
    return await resp.json();
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function resolveFinalUrl(url, timeoutMs = 5000) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const resp = await fetch(url, {
      method: "HEAD",
      redirect: "follow",
      signal: controller.signal,
      headers: {
        "User-Agent": "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
      },
    });
    return resp.url || url;
  } catch {
    return url;
  } finally {
    clearTimeout(timer);
  }
}

function stripHtmlTags(html) {
  return decodeHtmlEntities(String(html || "").replace(/<[^>]+>/g, " "));
}

async function tryPlatformOEmbed(parsed) {
  const rawUrl = parsed.toString();
  const host = parsed.hostname.toLowerCase().replace(/^(www|m)\./, "");
  const ytId = extractYouTubeVideoId(parsed);
  if (ytId) {
    const canonicalWatch = `https://www.youtube.com/watch?v=${ytId}`;
    const isMusic = parsed.hostname.toLowerCase().startsWith("music.");
    const isShort = parsed.pathname.includes("/shorts/");
    const siteName = isMusic ? "YouTube Music" : (isShort ? "YouTube Shorts" : "YouTube");
    const fallbackThumb = `https://i.ytimg.com/vi/${ytId}/hqdefault.jpg`;
    const oembed = await fetchJsonWithTimeout(`https://www.youtube.com/oembed?url=${encodeURIComponent(canonicalWatch)}&format=json`, 7000);
    if (oembed?.title) {
      return {
        url: rawUrl,
        title: String(oembed.title).trim().slice(0, 140),
        description: oembed.author_name ? String(oembed.author_name).trim().slice(0, 200) : siteName,
        imageUrl: oembed.thumbnail_url || fallbackThumb,
        siteName,
      };
    }
    return {
      url: rawUrl,
      title: "",
      description: "",
      imageUrl: fallbackThumb,
      siteName,
    };
  }
  if (host === "tiktok.com" || host === "vm.tiktok.com" || host === "vt.tiktok.com") {
    const resolved = host === "tiktok.com" ? rawUrl : await resolveFinalUrl(rawUrl, 5000);
    const oembed = await fetchJsonWithTimeout(`https://www.tiktok.com/oembed?url=${encodeURIComponent(resolved)}`, 6500);
    if (oembed?.title || oembed?.author_name) {
      return {
        url: rawUrl,
        title: String(oembed.title || `${oembed.author_name} on TikTok`).trim().slice(0, 140),
        description: oembed.author_name ? `@${String(oembed.author_name).replace(/^@/, "")}` : "TikTok",
        imageUrl: oembed.thumbnail_url || null,
        siteName: "TikTok",
      };
    }
  }
  if (host === "x.com" || host === "twitter.com") {
    const oembed = await fetchJsonWithTimeout(`https://publish.twitter.com/oembed?omit_script=1&url=${encodeURIComponent(rawUrl)}`, 6500);
    if (oembed?.author_name) {
      const tweetText = stripHtmlTags(oembed.html || "").slice(0, 200);
      return {
        url: rawUrl,
        title: `${oembed.author_name} on X`.slice(0, 140),
        description: tweetText,
        imageUrl: null,
        siteName: "X",
      };
    }
  }
  if (host === "open.spotify.com") {
    const oembed = await fetchJsonWithTimeout(`https://open.spotify.com/oembed?url=${encodeURIComponent(rawUrl)}`, 6500);
    if (oembed?.title) {
      return {
        url: rawUrl,
        title: String(oembed.title).trim().slice(0, 140),
        description: oembed.provider_name || "Spotify",
        imageUrl: oembed.thumbnail_url || null,
        siteName: "Spotify",
      };
    }
  }
  if (host === "soundcloud.com") {
    const oembed = await fetchJsonWithTimeout(`https://soundcloud.com/oembed?format=json&url=${encodeURIComponent(rawUrl)}`, 6500);
    if (oembed?.title) {
      return {
        url: rawUrl,
        title: String(oembed.title).trim().slice(0, 140),
        description: oembed.author_name || "SoundCloud",
        imageUrl: oembed.thumbnail_url || null,
        siteName: "SoundCloud",
      };
    }
  }
  if (host === "reddit.com" || host === "old.reddit.com" || host === "redd.it") {
    const oembed = await fetchJsonWithTimeout(`https://www.reddit.com/oembed?url=${encodeURIComponent(rawUrl)}`, 6500);
    if (oembed?.title) {
      return {
        url: rawUrl,
        title: String(oembed.title).trim().slice(0, 140),
        description: oembed.author_name ? `u/${oembed.author_name}` : "Reddit",
        imageUrl: oembed.thumbnail_url || null,
        siteName: "Reddit",
      };
    }
  }
  if (host === "vimeo.com") {
    const oembed = await fetchJsonWithTimeout(`https://vimeo.com/api/oembed.json?url=${encodeURIComponent(rawUrl)}`, 6500);
    if (oembed?.title) {
      return {
        url: rawUrl,
        title: String(oembed.title).trim().slice(0, 140),
        description: oembed.author_name || "Vimeo",
        imageUrl: oembed.thumbnail_url || null,
        siteName: "Vimeo",
      };
    }
  }
  if (host === "dailymotion.com" || host === "dai.ly") {
    const oembed = await fetchJsonWithTimeout(`https://www.dailymotion.com/services/oembed?url=${encodeURIComponent(rawUrl)}`, 6500);
    if (oembed?.title) {
      return {
        url: rawUrl,
        title: String(oembed.title).trim().slice(0, 140),
        description: oembed.author_name || "Dailymotion",
        imageUrl: oembed.thumbnail_url || null,
        siteName: "Dailymotion",
      };
    }
  }
  if (host === "github.com") {
    const parts = parsed.pathname.split("/").filter(Boolean);
    if (parts.length >= 2 && !["topics", "orgs", "features", "settings", "explore"].includes(parts[0].toLowerCase())) {
      const owner = parts[0];
      const repo = parts[1].replace(/\.git$/, "");
      const gh = await fetchJsonWithTimeout(`https://api.github.com/repos/${encodeURIComponent(owner)}/${encodeURIComponent(repo)}`, 6000);
      if (gh?.full_name) {
        return {
          url: rawUrl,
          title: String(gh.full_name).slice(0, 140),
          description: String(gh.description || `${gh.stargazers_count || 0} stars`).slice(0, 200),
          imageUrl: `https://opengraph.githubassets.com/1/${owner}/${repo}`,
          siteName: "GitHub",
        };
      }
    }
  }
  return null;
}

function extractMetaMap(html) {
  const map = new Map();
  const tagRegex = /<meta\s+([^>]*?)>/gi;
  let m;
  while ((m = tagRegex.exec(html)) !== null) {
    const attrs = m[1];
    const keyMatch = attrs.match(/(?:property|name|itemprop)\s*=\s*(?:"([^"]+)"|'([^']+)'|([^\s"'>]+))/i);
    const valMatch = attrs.match(/content\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))/i);
    if (!keyMatch || !valMatch) continue;
    const key = String(keyMatch[1] || keyMatch[2] || keyMatch[3] || "").toLowerCase().trim();
    const val = decodeHtmlEntities(valMatch[1] ?? valMatch[2] ?? valMatch[3] ?? "");
    if (key && val && !map.has(key)) {
      map.set(key, val);
    }
  }
  return map;
}

app.get("/api/link-preview", requireAuth, async (req, res) => {
  const rawUrl = String(req.query?.url || "").trim();
  if (!rawUrl) return res.status(400).json({ error: "Missing url." });
  let parsed;
  try {
    parsed = new URL(rawUrl);
  } catch {
    return res.status(400).json({ error: "Invalid url." });
  }
  if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
    return res.status(400).json({ error: "Unsupported protocol." });
  }
  if (isBlockedPreviewHost(parsed.hostname)) {
    return res.status(400).json({ error: "Blocked host." });
  }
  const cacheKey = parsed.toString();
  const cleanHost = parsed.hostname.replace(/^www\./, "");
  const cached = linkPreviewCache.get(cacheKey);
  if (cached) {
    const ttl = cached.rich ? 30 * 60_000 : 2 * 60_000;
    if (Date.now() - cached.at < ttl) {
      return res.json(cached.data);
    }
  }

  let platformData = null;
  try {
    platformData = await tryPlatformOEmbed(parsed);
    if (platformData && platformData.title && platformData.imageUrl) {
      if (linkPreviewCache.size > 300) linkPreviewCache.clear();
      linkPreviewCache.set(cacheKey, { at: Date.now(), rich: true, data: platformData });
      return res.json(platformData);
    }
  } catch {
  }

  try {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 8000);
    const resp = await fetch(cacheKey, {
      redirect: "follow",
      signal: controller.signal,
      headers: {
        "User-Agent": "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
        "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language": "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7",
      },
    });
    clearTimeout(timer);
    if (resp.url) {
      try {
        const finalParsed = new URL(resp.url);
        if (isBlockedPreviewHost(finalParsed.hostname)) {
          return res.status(400).json({ error: "Blocked host." });
        }
      } catch {
      }
    }
    const ct = String(resp.headers.get("content-type") || "").toLowerCase();
    if (!resp.ok || !ct.includes("text/html")) {
      const fallback = platformData && (platformData.title || platformData.imageUrl)
        ? {
            url: cacheKey,
            title: (platformData.title || cleanHost).slice(0, 140),
            description: (platformData.description || "").slice(0, 200),
            imageUrl: platformData.imageUrl || null,
            siteName: platformData.siteName || cleanHost,
          }
        : { url: cacheKey, title: cleanHost, description: "", imageUrl: null, siteName: cleanHost };
      if (linkPreviewCache.size > 300) linkPreviewCache.clear();
      linkPreviewCache.set(cacheKey, { at: Date.now(), rich: Boolean(fallback.imageUrl), data: fallback });
      return res.json(fallback);
    }
    const finalUrl = resp.url || cacheKey;
    const html = (await resp.text()).slice(0, 350_000);
    const meta = extractMetaMap(html);
    const titleMatch = html.match(/<title[^>]*>([\s\S]*?)<\/title>/i);
    const titleTag = titleMatch ? decodeHtmlEntities(titleMatch[1]) : "";
    const imageSrcMatch = html.match(/<link[^>]+rel\s*=\s*["']image_src["'][^>]+href\s*=\s*["']([^"']+)["']/i) ||
      html.match(/<link[^>]+href\s*=\s*["']([^"']+)["'][^>]+rel\s*=\s*["']image_src["']/i);
    const faviconMatch = html.match(/<link[^>]+rel\s*=\s*["'](?:apple-touch-icon|shortcut icon|icon)["'][^>]+href\s*=\s*["']([^"']+)["']/i) ||
      html.match(/<link[^>]+href\s*=\s*["']([^"']+)["'][^>]+rel\s*=\s*["'](?:apple-touch-icon|shortcut icon|icon)["']/i);

    const pickedTitle =
      platformData?.title ||
      meta.get("og:title") ||
      meta.get("twitter:title") ||
      meta.get("name") ||
      titleTag ||
      cleanHost;
    const pickedDesc =
      platformData?.description ||
      meta.get("og:description") ||
      meta.get("twitter:description") ||
      meta.get("description") ||
      "";
    const rawImg =
      platformData?.imageUrl ||
      meta.get("og:image:secure_url") ||
      meta.get("og:image") ||
      meta.get("og:image:url") ||
      meta.get("twitter:image") ||
      meta.get("twitter:image:src") ||
      meta.get("image") ||
      (imageSrcMatch ? decodeHtmlEntities(imageSrcMatch[1]) : "") ||
      (faviconMatch ? decodeHtmlEntities(faviconMatch[1]) : "");
    const siteName = platformData?.siteName || meta.get("og:site_name") || cleanHost;
    const resolvedImg = rawImg
      ? (() => { try { return new URL(rawImg, finalUrl).toString(); } catch { return null; } })()
      : null;

    const data = {
      url: cacheKey,
      title: String(pickedTitle || siteName).slice(0, 140),
      description: String(pickedDesc || "").slice(0, 220),
      imageUrl: resolvedImg,
      siteName: String(siteName).slice(0, 60),
    };
    const isRich = Boolean(data.imageUrl || (data.title && data.title !== cleanHost) || data.description);
    if (linkPreviewCache.size > 300) linkPreviewCache.clear();
    linkPreviewCache.set(cacheKey, { at: Date.now(), rich: isRich, data });
    res.json(data);
  } catch {
    const fallback = platformData && (platformData.title || platformData.imageUrl)
      ? {
          url: cacheKey,
          title: (platformData.title || cleanHost).slice(0, 140),
          description: (platformData.description || "").slice(0, 200),
          imageUrl: platformData.imageUrl || null,
          siteName: platformData.siteName || cleanHost,
        }
      : { url: cacheKey, title: cleanHost, description: "", imageUrl: null, siteName: cleanHost };
    if (linkPreviewCache.size > 300) linkPreviewCache.clear();
    linkPreviewCache.set(cacheKey, { at: Date.now(), rich: Boolean(fallback.imageUrl), data: fallback });
    res.json(fallback);
  }
});

app.get("/api/channel-preview", requireAuth, async (req, res) => {
  const code = String(req.query?.code || "").trim().replace(/[^A-Za-z0-9_-]/g, "");
  if (!code) return res.status(400).json({ error: "Missing invite code." });
  const cached = channelPreviewCache.get(code);
  if (cached && Date.now() - cached.at < 30 * 60_000) {
    return res.json(cached.data);
  }
  if (!sock || connectionState !== "connected" || typeof sock.newsletterMetadata !== "function") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  try {
    const meta = await withTimeout(sock.newsletterMetadata("invite", code), 8000, "newsletter invite");
    const tm = meta?.thread_metadata || meta || {};
    const jid = resolveCanonicalJid(meta?.id || tm?.id || "");
    const name = String(tm?.name?.text || meta?.name || "WhatsApp Channel").trim();
    const description = String(tm?.description?.text || meta?.description || "").trim();
    const subscribers = Number(tm?.subscribers_count || meta?.subscribers || 0);
    const rawPic = tm?.picture?.direct_path || tm?.preview?.direct_path || "";
    const picUrl = rawPic
      ? (String(rawPic).startsWith("http") ? String(rawPic) : `https://pps.whatsapp.net${rawPic}`)
      : (jid ? avatarEndpoint(jid) : null);
    const existing = jid ? store.channels.get(jid) : null;
    if (jid) {
      store.channels.set(jid, {
        jid,
        name: name || existing?.name || jid.split("@")[0],
        description: description || existing?.description || "",
        subscribers: subscribers || existing?.subscribers || 0,
        following: existing ? Boolean(existing.following) : false,
        lastPost: existing?.lastPost || "",
        lastPostAt: existing?.lastPostAt || 0,
        avatarUrl: existing?.avatarUrl || picUrl || avatarEndpoint(jid),
        role: existing?.role || "SUBSCRIBER",
        isAdmin: Boolean(existing?.isAdmin),
      });
      scheduleSave();
    }
    const data = {
      code,
      jid,
      name,
      description,
      subscribers,
      avatarUrl: existing?.avatarUrl || picUrl,
      following: Boolean(existing?.following),
    };
    if (channelPreviewCache.size > 100) channelPreviewCache.clear();
    channelPreviewCache.set(code, { at: Date.now(), data });
    res.json(data);
  } catch (err) {
    console.warn("channel-preview error:", code, err?.message || err);
    res.status(404).json({ error: "Channel preview unavailable." });
  }
});

app.post("/api/avatars/refresh", requireAuth, (_req, res) => {
  avatarCache.clear();
  const ver = Date.now();
  for (const [jid, chat] of store.chats.entries()) {
    avatarVersions.set(jid, ver);
    chat.avatarUrl = avatarEndpoint(jid);
    store.chats.set(jid, chat);
  }
  for (const [sid, st] of store.statuses.entries()) {
    const canon = resolveCanonicalJid(st.senderJid);
    if (canon) {
      avatarVersions.set(canon, ver);
      st.avatarUrl = avatarEndpoint(canon);
      store.statuses.set(sid, st);
    }
  }
  scheduleSave();
  broadcast("chats_synced", buildDeduplicatedChats());
  res.json({ ok: true, version: ver });
});

app.post("/api/statuses", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const mediaType = String(req.body?.mediaType || "text").trim().toLowerCase();
  const text = String(req.body?.text || "").trim().slice(0, 700);
  const rawHex = String(req.body?.backgroundColor || "#006874").replace("#", "").slice(0, 6);
  const bgColor = `#${/^[0-9a-fA-F]{6}$/.test(rawHex) ? rawHex : "006874"}`;
  const font = Math.min(Math.max(Number(req.body?.font || 1), 0), 5);
  const base64 = String(req.body?.base64 || "").trim();
  const rawMime = String(req.body?.mimetype || "").trim().toLowerCase();

  const statusJidList = getStatusJidList(400);
  if (statusJidList.length === 0) {
    return res.status(400).json({ error: "No synced contacts available to receive status updates. Sync contacts first." });
  }

  try {
    let content;
    let buffer = null;
    let savedMime = rawMime;

    if (mediaType === "image") {
      if (!base64) return res.status(400).json({ error: "Missing image data." });
      buffer = Buffer.from(base64, "base64");
      savedMime = rawMime || "image/jpeg";
      content = { image: buffer, caption: text || undefined, mimetype: savedMime };
    } else if (mediaType === "video") {
      if (!base64) return res.status(400).json({ error: "Missing video data." });
      buffer = Buffer.from(base64, "base64");
      savedMime = rawMime || "video/mp4";
      content = { video: buffer, caption: text || undefined, mimetype: savedMime };
    } else if (mediaType === "voice" || mediaType === "audio") {
      if (!base64) return res.status(400).json({ error: "Missing audio data." });
      buffer = Buffer.from(base64, "base64");
      const reqDur = Number(req.body?.durationSeconds || 0);
      if (mediaType === "voice") {
        const prepared = await prepareWhatsAppVoiceBuffer(buffer, rawMime);
        buffer = prepared.buffer;
        savedMime = prepared.mimetype;
        content = {
          audio: buffer,
          ptt: prepared.isOggOpus,
          mimetype: savedMime,
          seconds: reqDur > 0 ? reqDur : undefined,
          waveform: prepared.isOggOpus ? buildVoiceWaveform(buffer, 64) : undefined,
        };
      } else {
        savedMime = rawMime || "audio/mp4";
        content = { audio: buffer, ptt: false, mimetype: savedMime, seconds: reqDur > 0 ? reqDur : undefined };
      }
    } else {
      if (!text) return res.status(400).json({ error: "Status text cannot be empty." });
      content = { text };
    }

    const sendOptions = {
      broadcast: true,
      statusJidList,
      backgroundColor: bgColor,
      font,
    };
    const sent = await withTimeout(sock.sendMessage("status@broadcast", content, sendOptions), 25_000, "postStatus");
    const saved = recordMessage(sent);
    if (saved) {
      saved.backgroundColor = bgColor;
      saved.font = font;
      saved.viewed = true;
      if (mediaType === "audio" && text && !saved.text) saved.text = text;
      if (buffer && saved.id) {
        const info = await saveBufferMedia(saved.id, buffer, savedMime, mediaType);
        saved.mediaDownloaded = true;
        saved.mediaSize = info.size || buffer.length;
      }
      store.statusRecipients.set(saved.id, statusJidList);
      store.statuses.set(saved.id, saved);
      scheduleSave();
      broadcast("status_item", saved);
    }
    res.json({ ok: true, status: saved, recipients: statusJidList.length });
  } catch (err) {
    console.error("Failed to post status:", err?.message || err);
    res.status(500).json({ error: err?.message || "Failed to post status." });
  }
});

app.delete("/api/statuses/:id", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const statusId = decodeURIComponent(req.params.id);
  const existing = store.statuses.get(statusId);
  if (!existing) {
    return res.status(404).json({ error: "Status not found." });
  }
  const storedList = store.statusRecipients.get(statusId);
  const statusJidList = Array.isArray(storedList) && storedList.length > 0 ? storedList : getStatusJidList(400);
  const revokeKey = {
    remoteJid: "status@broadcast",
    fromMe: true,
    id: statusId,
    ...(connectedUser?.id ? { participant: connectedUser.id } : {}),
  };
  try {
    await withTimeout(
      sock.sendMessage("status@broadcast", { delete: revokeKey }, { statusJidList }),
      20_000,
      "deleteStatus",
    );
    removeStatusById(statusId);
    res.json({ ok: true, id: statusId });
  } catch (err) {
    console.error("Failed to delete status:", err?.message || err);
    res.status(500).json({ error: err?.message || "Failed to delete status on WhatsApp." });
  }
});

app.post("/api/statuses/:id/view", requireAuth, async (req, res) => {
  const statusId = decodeURIComponent(req.params.id);
  const st = store.statuses.get(statusId);
  if (!st) return res.status(404).json({ error: "Status not found." });
  if (!st.viewed) {
    st.viewed = true;
    scheduleSave();
    broadcast("status_viewed", { id: statusId, senderJid: st.senderJid });
  }
  if (sock && connectionState === "connected" && !st.fromMe && st.senderJid) {
    try {
      await sock.readMessages([
        {
          remoteJid: "status@broadcast",
          id: statusId,
          participant: resolveCanonicalJid(st.senderJid),
          fromMe: false,
        },
      ]);
    } catch (err) {
      console.warn("status readMessages skipped:", err?.message || err);
    }
  }
  res.json({ ok: true, id: statusId, viewed: true });
});

app.post("/api/statuses/:id/reply", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const statusId = decodeURIComponent(req.params.id);
  const text = String(req.body?.text || "").trim().slice(0, 4000);
  if (!text) return res.status(400).json({ error: "Reply text cannot be empty." });
  const status = store.statuses.get(statusId);
  if (!status || !status.senderJid) {
    return res.status(404).json({ error: "Status not found." });
  }
  const targetJid = resolveCanonicalJid(status.senderJid);
  const rawQuoted = rawMessages.get(`status@broadcast:${statusId}`) || rawMessages.get(statusId);
  const quoted = rawQuoted?.key
    ? rawQuoted
    : {
      key: {
        remoteJid: "status@broadcast",
        participant: targetJid,
        id: statusId,
        fromMe: false,
      },
      message: { conversation: status.text || status.mediaType || "Status" },
    };
  try {
    const sent = await sendMessageSafe(targetJid, { text }, { quoted });
    const saved = recordMessage(sent);
    res.json({ ok: true, message: saved, jid: targetJid });
  } catch (err) {
    console.error("Failed to reply to status:", err?.message || err);
    res.status(500).json({ error: err?.message || "Failed to reply to status." });
  }
});

app.post("/api/statuses/:id/react", requireAuth, async (req, res) => {
  if (!sock || connectionState !== "connected") {
    return res.status(503).json({ error: "WhatsApp device is not linked." });
  }
  const statusId = decodeURIComponent(req.params.id);
  const emoji = String(req.body?.emoji ?? "").trim();
  const status = store.statuses.get(statusId);
  if (!status || !status.senderJid) {
    return res.status(404).json({ error: "Status not found." });
  }
  const targetJid = resolveCanonicalJid(status.senderJid);
  const key = {
    remoteJid: "status@broadcast",
    participant: targetJid,
    id: statusId,
    fromMe: false,
  };
  try {
    await sendMessageSafe(
      "status@broadcast",
      { react: { text: emoji, key } },
      { statusJidList: [targetJid] },
    );
    status.likedByMe = Boolean(emoji);
    store.statuses.set(statusId, status);
    scheduleSave();
    broadcast("status_item", status);
    res.json({ ok: true, id: statusId, emoji, likedByMe: status.likedByMe });
  } catch (err) {
    console.error("Failed to react to status:", err?.message || err);
    res.status(500).json({ error: err?.message || "Failed to react to status." });
  }
});

app.get("/api/channels", requireAuth, async (_req, res) => {
  const list = Array.from(store.channels.values())
    .map((ch) => ({ ...ch, avatarUrl: avatarEndpoint(ch.jid) }))
    .sort((a, b) => (b.lastPostAt || 0) - (a.lastPostAt || 0));
  res.json({ channels: list });
  if (sock && connectionState === "connected") {
    for (const ch of store.channels.values()) {
      if (!ch.name || ch.name === "Channel" || ch.name === ch.jid.split("@")[0]) {
        void hydrateChannelMetadata(ch.jid);
      }
    }
  }
});

app.get("/api/channels/:jid/messages", requireAuth, async (req, res) => {
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  const cachedMessages = (store.messages.get(jid) || []).slice(-MAX_MESSAGES_PER_CHAT);
  const cachedChannel = store.channels.get(jid) || null;
  const force = req.query.force === "1";

  let channel = cachedChannel;
  if (sock && connectionState === "connected") {
    try {
      const [meta] = await Promise.all([
        hydrateChannelMetadata(jid),
        fetchChannelHistory(jid, 30, { force }),
      ]);
      if (meta) channel = meta;
    } catch {
    }
  }
  const messages = (store.messages.get(jid) || []).slice(-MAX_MESSAGES_PER_CHAT);
  res.json({
    channel: channel || cachedChannel,
    messages,
    error: channelLastError.get(jid) || "",
  });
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

app.post("/api/channels/:jid/mute", requireAuth, async (req, res) => {
  const jid = resolveCanonicalJid(decodeURIComponent(req.params.jid));
  const muted = Boolean(req.body?.muted);
  const existing = store.channels.get(jid);
  if (existing) {
    existing.muted = muted;
    store.channels.set(jid, existing);
    scheduleSave();
    broadcast("channel_update", existing);
  }
  if (sock && connectionState === "connected" && typeof sock.chatModify === "function") {
    try {
      await sock.chatModify({ mute: muted ? Date.now() + 365 * 86400 * 1000 : null }, jid);
    } catch {
    }
  }
  res.json({ ok: true, muted });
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
  if (!BRIDGE_API_KEY) {
    console.log("Auth mode: OPEN (no BRIDGE_API_KEY set). Anyone with this URL can connect without a token.");
  } else {
    console.log("Auth mode: TOKEN protected (BRIDGE_API_KEY is set).");
  }
  if (fs.existsSync(AUTH_DIR)) {
    startSocket();
  }
});
