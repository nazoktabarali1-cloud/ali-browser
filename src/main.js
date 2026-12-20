const {
  app,
  BrowserWindow,
  ipcMain,
  shell,
  dialog,
  webContents,
  session,
  safeStorage
} = require("electron");
const path = require("path");
const fs = require("fs");
const crypto = require("crypto");
const { CloudSyncManager } = require("./cloudSync");

let mainWindow = null;
let cloudSync = null;
const activeDownloads = new Map();

const BLOCKED_HOSTS = [
  "doubleclick.net",
  "googlesyndication.com",
  "googleadservices.com",
  "google-analytics.com",
  "adservice.google.com",
  "ads.yahoo.com",
  "adnxs.com",
  "taboola.com",
  "outbrain.com",
  "scorecardresearch.com",
  "hotjar.com",
  "criteo.com"
];

let adBlockEnabled = true;

function getDataFile(name) {
  return path.join(app.getPath("userData"), name);
}

function readJson(name, fallback) {
  try {
    const p = getDataFile(name);
    if (!fs.existsSync(p)) return fallback;
    return JSON.parse(fs.readFileSync(p, "utf-8"));
  } catch {
    return fallback;
  }
}

function writeJson(name, data) {
  try {
    fs.writeFileSync(getDataFile(name), JSON.stringify(data, null, 2), "utf-8");
  } catch {}
}

let sitePermissions = {};

function setupSecurityAndPrivacy(targetSession) {
  targetSession.webRequest.onBeforeRequest((details, callback) => {
    if (!adBlockEnabled) return callback({ cancel: false });
    try {
      const host = new URL(details.url).hostname.toLowerCase();
      const blocked = BLOCKED_HOSTS.some((b) => host === b || host.endsWith("." + b));
      return callback({ cancel: blocked });
    } catch {
      return callback({ cancel: false });
    }
  });

  targetSession.setPermissionRequestHandler((wc, permission, callback, details) => {
    try {
      const originUrl = details.requestingUrl || wc.getURL();
      const host = new URL(originUrl).hostname.toLowerCase();
      const rules = sitePermissions[host] || {};
      if (rules[permission] === "allow") return callback(true);
      if (rules[permission] === "deny") return callback(false);
    } catch {}
    return callback(false);
  });
}

function bindDownloadItem(item, id) {
  activeDownloads.set(id, item);
  let lastBytes = item.getReceivedBytes();
  let lastTime = Date.now();
  let speedBps = 0;

  const sendProgress = (state) => {
    if (!mainWindow || mainWindow.isDestroyed()) return;
    const now = Date.now();
    const received = item.getReceivedBytes();
    const total = item.getTotalBytes();
    const dt = (now - lastTime) / 1000;
    if (dt >= 0.35) {
      speedBps = Math.max(0, (received - lastBytes) / dt);
      lastBytes = received;
      lastTime = now;
    }
    const etaSec = state === "progressing" && speedBps > 0 && total > received
      ? Math.round((total - received) / speedBps)
      : null;

    mainWindow.webContents.send("download-progress", {
      id,
      filename: item.getFilename(),
      url: item.getURL(),
      receivedBytes: received,
      totalBytes: total,
      speedBps,
      etaSec,
      isPaused: item.isPaused(),
      state,
      savePath: item.getSavePath()
    });
  };

  sendProgress("progressing");
  item.on("updated", (_e, state) => sendProgress(state));
  item.once("done", (_e, state) => {
    speedBps = 0;
    sendProgress(state);
    activeDownloads.delete(id);
  });
}

function createWindow() {
  cloudSync = new CloudSyncManager(app.getPath("userData"));
  sitePermissions = readJson("site_permissions.json", {});
  const secCfg = readJson("security_config.json", { adBlockEnabled: true });
  adBlockEnabled = secCfg.adBlockEnabled !== false;

  setupSecurityAndPrivacy(session.defaultSession);

  mainWindow = new BrowserWindow({
    width: 1280,
    height: 820,
    minWidth: 800,
    minHeight: 540,
    title: "Ali Browser",
    backgroundColor: "#202124",
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false,
      webviewTag: true,
      sandbox: false
    }
  });

  mainWindow.loadFile(path.join(__dirname, "index.html"));

  const attachDownloadListener = (ses) => {
    ses.on("will-download", (_event, item) => {
      const id = `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
      bindDownloadItem(item, id);
    });
  };

  attachDownloadListener(mainWindow.webContents.session);
  attachDownloadListener(session.defaultSession);

  mainWindow.on("closed", () => {
    mainWindow = null;
  });
}

// Cloud Sync IPC (v0.6.2)
ipcMain.handle("cloud-sync-get-config", () => cloudSync.loadConfig());
ipcMain.handle("cloud-sync-save-config", (_e, cfg) => cloudSync.saveConfig(cfg));
ipcMain.handle("cloud-sync-push", (_e, localData, cfg) => cloudSync.push(localData, cfg));
ipcMain.handle("cloud-sync-pull", (_e, cfg) => cloudSync.pull(cfg));

// Download controls
ipcMain.handle("download-pause", (_e, id) => {
  const item = activeDownloads.get(id);
  if (item && item.canResume()) { item.pause(); return true; }
  return false;
});
ipcMain.handle("download-resume", (_e, id) => {
  const item = activeDownloads.get(id);
  if (item && item.canResume()) { item.resume(); return true; }
  return false;
});
ipcMain.handle("download-cancel", (_e, id) => {
  const item = activeDownloads.get(id);
  if (item) { item.cancel(); activeDownloads.delete(id); return true; }
  return false;
});

ipcMain.handle("open-path", async (_e, targetPath) => {
  if (!targetPath) return false;
  return (await shell.openPath(targetPath)) === "";
});
ipcMain.handle("show-in-folder", async (_e, targetPath) => {
  if (!targetPath) return false;
  shell.showItemInFolder(targetPath);
  return true;
});
ipcMain.handle("clear-browser-data", async () => {
  const ses = session.defaultSession;
  await ses.clearCache();
  await ses.clearStorageData({ storages: ["cookies", "localstorage", "cachestorage"] });
  return true;
});
ipcMain.handle("set-proxy", async (_e, proxyRules) => {
  const ses = session.defaultSession;
  if (!proxyRules || !proxyRules.trim()) await ses.setProxy({ mode: "direct" });
  else await ses.setProxy({ proxyRules: proxyRules.trim() });
  return true;
});
ipcMain.handle("toggle-fullscreen", () => {
  if (!mainWindow) return false;
  const next = !mainWindow.isFullScreen();
  mainWindow.setFullScreen(next);
  return next;
});
ipcMain.handle("save-pdf", async (_e, wcId, suggestedName) => {
  try {
    const wc = webContents.fromId(wcId);
    if (!wc) return { ok: false, error: "Active tab not found" };
    const { canceled, filePath } = await dialog.showSaveDialog(mainWindow, {
      title: "Save Page as PDF",
      defaultPath: `${(suggestedName || "page").replace(/[\\/:*?"<>|]/g, "_")}.pdf`,
      filters: [{ name: "PDF Document", extensions: ["pdf"] }]
    });
    if (canceled || !filePath) return { ok: false, canceled: true };
    const data = await wc.printToPDF({ printBackground: true });
    fs.writeFileSync(filePath, data);
    return { ok: true, filePath };
  } catch (err) {
    return { ok: false, error: err.message };
  }
});

// Phase 4 IPC
ipcMain.handle("get-security-config", () => ({ adBlockEnabled }));
ipcMain.handle("set-adblock", (_e, enabled) => {
  adBlockEnabled = !!enabled;
  writeJson("security_config.json", { adBlockEnabled });
  return adBlockEnabled;
});
ipcMain.handle("get-site-permissions", () => sitePermissions);
ipcMain.handle("set-site-permission", (_e, host, perm, decision) => {
  const cleanHost = (host || "").trim().toLowerCase();
  if (!cleanHost) return sitePermissions;
  if (!sitePermissions[cleanHost]) sitePermissions[cleanHost] = {};
  if (decision === "ask") delete sitePermissions[cleanHost][perm];
  else sitePermissions[cleanHost][perm] = decision;
  if (Object.keys(sitePermissions[cleanHost]).length === 0) delete sitePermissions[cleanHost];
  writeJson("site_permissions.json", sitePermissions);
  return sitePermissions;
});

function encryptPassword(plain) {
  if (safeStorage.isEncryptionAvailable()) {
    return { enc: safeStorage.encryptString(plain).toString("base64"), dpapi: true };
  }
  return { enc: Buffer.from(plain, "utf-8").toString("base64"), dpapi: false };
}
function decryptPassword(obj) {
  try {
    const buf = Buffer.from(obj.enc, "base64");
    if (obj.dpapi && safeStorage.isEncryptionAvailable()) return safeStorage.decryptString(buf);
    return buf.toString("utf-8");
  } catch {
    return "";
  }
}
ipcMain.handle("pw-list", () => {
  return readJson("passwords.json", []).map((item) => ({
    id: item.id, site: item.site, username: item.username,
    password: decryptPassword(item), updatedAt: item.updatedAt
  }));
});
ipcMain.handle("pw-save", (_e, entry) => {
  const raw = readJson("passwords.json", []);
  const encObj = encryptPassword(entry.password || "");
  if (entry.id) {
    const idx = raw.findIndex((x) => x.id === entry.id);
    if (idx >= 0) raw[idx] = { id: entry.id, site: entry.site, username: entry.username, ...encObj, updatedAt: Date.now() };
  } else {
    raw.unshift({ id: `pw-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`, site: entry.site, username: entry.username, ...encObj, updatedAt: Date.now() });
  }
  writeJson("passwords.json", raw);
  return true;
});
ipcMain.handle("pw-delete", (_e, id) => {
  writeJson("passwords.json", readJson("passwords.json", []).filter((x) => x.id !== id));
  return true;
});
ipcMain.handle("ext-list", () => {
  return session.defaultSession.getAllExtensions().map((ext) => ({
    id: ext.id, name: ext.name, version: ext.version, path: ext.path
  }));
});
ipcMain.handle("ext-load-dialog", async () => {
  const { canceled, filePaths } = await dialog.showOpenDialog(mainWindow, {
    title: "Select Unpacked Chrome Extension Folder",
    properties: ["openDirectory"]
  });
  if (canceled || !filePaths?.[0]) return { ok: false, canceled: true };
  try {
    const ext = await session.defaultSession.loadExtension(filePaths[0], { allowFileAccess: true });
    return { ok: true, extension: { id: ext.id, name: ext.name, version: ext.version } };
  } catch (err) {
    return { ok: false, error: err.message };
  }
});
ipcMain.handle("ext-remove", (_e, id) => {
  try { session.defaultSession.removeExtension(id); return true; } catch { return false; }
});

// Phase 5 IPC
ipcMain.handle("ai-get-config", () => {
  const raw = readJson("ai_config.json", {
    endpoint: "https://api.deepseek.com/v1/chat/completions",
    model: "deepseek-chat", apiKeyEnc: "", dpapi: false
  });
  return {
    endpoint: raw.endpoint || "https://api.deepseek.com/v1/chat/completions",
    model: raw.model || "deepseek-chat",
    apiKey: raw.apiKeyEnc ? decryptPassword({ enc: raw.apiKeyEnc, dpapi: !!raw.dpapi }) : ""
  };
});
ipcMain.handle("ai-save-config", (_e, cfg) => {
  const enc = encryptPassword((cfg?.apiKey || "").trim());
  writeJson("ai_config.json", {
    endpoint: (cfg?.endpoint || "https://api.deepseek.com/v1/chat/completions").trim(),
    model: (cfg?.model || "deepseek-chat").trim(),
    apiKeyEnc: enc.enc, dpapi: enc.dpapi
  });
  return true;
});
ipcMain.handle("ai-ask", async (_e, { endpoint, model, apiKey, systemPrompt, userPrompt }) => {
  try {
    if (!apiKey || !apiKey.trim()) return { ok: false, error: "API key is empty" };
    const resp = await fetch((endpoint || "https://api.deepseek.com/v1/chat/completions").trim(), {
      method: "POST",
      headers: { "Authorization": `Bearer ${apiKey.trim()}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        model: (model || "deepseek-chat").trim(),
        temperature: 0.3,
        messages: [{ role: "system", content: systemPrompt }, { role: "user", content: userPrompt }]
      })
    });
    const text = await resp.text();
    if (!resp.ok) return { ok: false, error: `HTTP ${resp.status}: ${text.slice(0, 200)}` };
    const json = JSON.parse(text);
    return { ok: true, reply: json?.choices?.[0]?.message?.content?.trim() || "" };
  } catch (err) {
    return { ok: false, error: err.message };
  }
});

// Phase 6 IPC
ipcMain.handle("get-app-metrics", () => {
  return app.getAppMetrics().map((m) => ({
    pid: m.pid, type: m.type, name: m.name || m.type,
    cpuPercent: Number((m.cpu?.percentCPUUsage || 0).toFixed(1)),
    memoryMb: Number(((m.memory?.workingSetSize || 0) / 1024).toFixed(1))
  }));
});
ipcMain.handle("e2ee-export", async (_e, payloadObj, passphrase) => {
  try {
    if (!passphrase || passphrase.length < 4) return { ok: false, error: "Passphrase must be at least 4 characters" };
    const { canceled, filePath } = await dialog.showSaveDialog(mainWindow, {
      title: "Save Encrypted E2EE Backup",
      defaultPath: "ali-browser-backup.alie2ee",
      filters: [{ name: "Ali E2EE Backup", extensions: ["alie2ee", "json"] }]
    });
    if (canceled || !filePath) return { ok: false, canceled: true };
    const salt = crypto.randomBytes(16);
    const iv = crypto.randomBytes(12);
    const key = crypto.pbkdf2Sync(passphrase, salt, 100000, 32, "sha256");
    const cipher = crypto.createCipheriv("aes-256-gcm", key, iv);
    const enc = Buffer.concat([cipher.update(Buffer.from(JSON.stringify(payloadObj), "utf-8")), cipher.final()]);
    fs.writeFileSync(filePath, JSON.stringify({
      format: "ALI_BROWSER_E2EE_V1",
      salt: salt.toString("base64"), iv: iv.toString("base64"),
      tag: cipher.getAuthTag().toString("base64"), data: enc.toString("base64")
    }, null, 2), "utf-8");
    return { ok: true, filePath };
  } catch (err) { return { ok: false, error: err.message }; }
});
ipcMain.handle("e2ee-import", async (_e, passphrase) => {
  try {
    const { canceled, filePaths } = await dialog.showOpenDialog(mainWindow, {
      title: "Open Encrypted E2EE Backup",
      filters: [{ name: "Ali E2EE Backup", extensions: ["alie2ee", "json"] }],
      properties: ["openFile"]
    });
    if (canceled || !filePaths?.[0]) return { ok: false, canceled: true };
    const env = JSON.parse(fs.readFileSync(filePaths[0], "utf-8"));
    if (env.format !== "ALI_BROWSER_E2EE_V1") return { ok: false, error: "Invalid E2EE backup format" };
    const key = crypto.pbkdf2Sync(passphrase, Buffer.from(env.salt, "base64"), 100000, 32, "sha256");
    const decipher = crypto.createDecipheriv("aes-256-gcm", key, Buffer.from(env.iv, "base64"));
    decipher.setAuthTag(Buffer.from(env.tag, "base64"));
    const plain = Buffer.concat([decipher.update(Buffer.from(env.data, "base64")), decipher.final()]);
    return { ok: true, data: JSON.parse(plain.toString("utf-8")) };
  } catch (err) { return { ok: false, error: err.message }; }
});
ipcMain.handle("check-update", async () => {
  try {
    const currentVersion = app.getVersion();
    const url = "https://api.github.com/repos/nazoktabarali1-cloud/ali-browser-windows/releases/latest";
    const resp = await fetch(url, { headers: { "Accept": "application/vnd.github+json", "User-Agent": `AliBrowser-Win/${currentVersion}` } });
    if (!resp.ok) return { ok: false, error: `HTTP ${resp.status}` };
    const json = await resp.json();
    const latestTag = String(json.tag_name || currentVersion);
    const cleanLatest = latestTag.replace(/^v/i, "").split(".").map((n) => parseInt(n, 10) || 0);
    const cleanCur = currentVersion.split(".").map((n) => parseInt(n, 10) || 0);
    let isUpdateAvailable = false;
    for (let i = 0; i < Math.max(cleanLatest.length, cleanCur.length); i++) {
      if ((cleanLatest[i] || 0) > (cleanCur[i] || 0)) { isUpdateAvailable = true; break; }
      if ((cleanLatest[i] || 0) < (cleanCur[i] || 0)) break;
    }
    const exeAsset = (json.assets || []).find((a) => /\.exe$/i.test(a.name || ""));
    return {
      ok: true, currentVersion, latestTag, isUpdateAvailable,
      releaseNotes: json.body || "",
      htmlUrl: json.html_url || "https://github.com/nazoktabarali1-cloud/ali-browser-windows/releases",
      downloadUrl: exeAsset?.browser_download_url || null
    };
  } catch (err) { return { ok: false, error: err.message }; }
});
ipcMain.handle("open-external", async (_e, url) => { if (url) await shell.openExternal(url); return true; });
ipcMain.handle("get-version", () => app.getVersion());

app.whenReady().then(() => { createWindow(); app.on("activate", () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); }); });
app.on("window-all-closed", () => { if (process.platform !== "darwin") app.quit(); });
