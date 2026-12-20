const fs = require("fs");
const path = require("path");

class CloudSyncManager {
  constructor(userDataPath) {
    this.configPath = path.join(userDataPath, "cloud_sync_config.json");
  }

  getDefaultConfig() {
    return {
      serverUrl: "https://ali-office.onrender.com",
      appName: "browser",
      userId: "ali",
      apiKey: "",
      lastSyncAt: 0
    };
  }

  loadConfig() {
    try {
      if (!fs.existsSync(this.configPath)) return this.getDefaultConfig();
      const raw = JSON.parse(fs.readFileSync(this.configPath, "utf-8"));
      return { ...this.getDefaultConfig(), ...raw };
    } catch {
      return this.getDefaultConfig();
    }
  }

  saveConfig(partial) {
    const current = this.loadConfig();
    const next = {
      serverUrl: String(partial.serverUrl ?? current.serverUrl).trim().replace(/\/+$/, ""),
      appName: String(partial.appName ?? current.appName).trim().toLowerCase() || "browser",
      userId: String(partial.userId ?? current.userId).trim() || "ali",
      apiKey: String(partial.apiKey ?? current.apiKey).trim(),
      lastSyncAt: Number(partial.lastSyncAt ?? current.lastSyncAt) || 0
    };
    fs.writeFileSync(this.configPath, JSON.stringify(next, null, 2), "utf-8");
    return next;
  }

  buildUrl(cfg) {
    const base = cfg.serverUrl.replace(/\/+$/, "");
    return `${base}/api/v1/${encodeURIComponent(cfg.appName)}?userId=${encodeURIComponent(cfg.userId)}`;
  }

  buildHeaders(cfg) {
    const headers = {
      "Content-Type": "application/json; charset=UTF-8",
      "Accept": "application/json",
      "X-App-Name": `ali-${cfg.appName}`,
      "X-User-Id": cfg.userId
    };
    if (cfg.apiKey) {
      headers["Authorization"] = `Bearer ${cfg.apiKey}`;
    }
    return headers;
  }

  async push(localData, customConfig = null) {
    const cfg = customConfig ? this.saveConfig(customConfig) : this.loadConfig();
    const now = Date.now();
    const payload = {
      app: cfg.appName,
      userId: cfg.userId,
      updatedAt: now,
      data: [
        {
          type: "browser_state",
          updatedAt: now,
          ...localData
        }
      ]
    };

    try {
      const resp = await fetch(this.buildUrl(cfg), {
        method: "POST",
        headers: this.buildHeaders(cfg),
        body: JSON.stringify(payload)
      });
      const text = await resp.text();
      if (!resp.ok) {
        return { ok: false, error: `HTTP ${resp.status}: ${text.slice(0, 200)}` };
      }
      const savedCfg = this.saveConfig({ lastSyncAt: now });
      return { ok: true, updatedAt: now, config: savedCfg };
    } catch (err) {
      return { ok: false, error: err.message || "Network error" };
    }
  }

  async pull(customConfig = null) {
    const cfg = customConfig ? this.saveConfig(customConfig) : this.loadConfig();
    try {
      const resp = await fetch(this.buildUrl(cfg), {
        method: "GET",
        headers: this.buildHeaders(cfg)
      });
      const text = await resp.text();
      if (!resp.ok) {
        return { ok: false, error: `HTTP ${resp.status}: ${text.slice(0, 200)}` };
      }
      const json = JSON.parse(text);
      const rawData = json[cfg.appName] !== undefined ? json[cfg.appName] : json.data;
      let record = null;
      if (Array.isArray(rawData)) {
        record = rawData.find((item) => item && item.type === "browser_state") || rawData[0] || null;
      } else if (rawData && typeof rawData === "object") {
        record = rawData;
      }
      const remoteUpdatedAt = Number(record?.updatedAt || json.updatedAt || 0);
      const savedCfg = this.saveConfig({ lastSyncAt: Date.now() });
      return {
        ok: true,
        updatedAt: remoteUpdatedAt,
        data: record,
        config: savedCfg
      };
    } catch (err) {
      return { ok: false, error: err.message || "Network error" };
    }
  }
}

module.exports = { CloudSyncManager };
