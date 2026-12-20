const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("aliApi", {
  onDownloadProgress: (callback) => {
    ipcRenderer.on("download-progress", (_event, data) => callback(data));
  },
  downloadPause: (id) => ipcRenderer.invoke("download-pause", id),
  downloadResume: (id) => ipcRenderer.invoke("download-resume", id),
  downloadCancel: (id) => ipcRenderer.invoke("download-cancel", id),

  openPath: (targetPath) => ipcRenderer.invoke("open-path", targetPath),
  showInFolder: (targetPath) => ipcRenderer.invoke("show-in-folder", targetPath),
  clearBrowserData: () => ipcRenderer.invoke("clear-browser-data"),
  setProxy: (proxyRules) => ipcRenderer.invoke("set-proxy", proxyRules),
  toggleFullscreen: () => ipcRenderer.invoke("toggle-fullscreen"),
  savePdf: (wcId, suggestedName) => ipcRenderer.invoke("save-pdf", wcId, suggestedName),
  getVersion: () => ipcRenderer.invoke("get-version"),

  // Phase 4
  getSecurityConfig: () => ipcRenderer.invoke("get-security-config"),
  setAdblock: (enabled) => ipcRenderer.invoke("set-adblock", enabled),
  getSitePermissions: () => ipcRenderer.invoke("get-site-permissions"),
  setSitePermission: (host, perm, decision) => ipcRenderer.invoke("set-site-permission", host, perm, decision),
  pwList: () => ipcRenderer.invoke("pw-list"),
  pwSave: (entry) => ipcRenderer.invoke("pw-save", entry),
  pwDelete: (id) => ipcRenderer.invoke("pw-delete", id),
  extList: () => ipcRenderer.invoke("ext-list"),
  extLoadDialog: () => ipcRenderer.invoke("ext-load-dialog"),
  extRemove: (id) => ipcRenderer.invoke("ext-remove", id),

  // Phase 5
  aiGetConfig: () => ipcRenderer.invoke("ai-get-config"),
  aiSaveConfig: (cfg) => ipcRenderer.invoke("ai-save-config", cfg),
  aiAsk: (payload) => ipcRenderer.invoke("ai-ask", payload),

  // Phase 6
  getAppMetrics: () => ipcRenderer.invoke("get-app-metrics"),
  e2eeExport: (payloadObj, passphrase) => ipcRenderer.invoke("e2ee-export", payloadObj, passphrase),
  e2eeImport: (passphrase) => ipcRenderer.invoke("e2ee-import", passphrase),
  checkUpdate: () => ipcRenderer.invoke("check-update"),
  openExternal: (url) => ipcRenderer.invoke("open-external", url),

  // Cloud Sync (v0.6.2)
  cloudSyncGetConfig: () => ipcRenderer.invoke("cloud-sync-get-config"),
  cloudSyncSaveConfig: (cfg) => ipcRenderer.invoke("cloud-sync-save-config", cfg),
  cloudSyncPush: (localData, cfg) => ipcRenderer.invoke("cloud-sync-push", localData, cfg),
  cloudSyncPull: (cfg) => ipcRenderer.invoke("cloud-sync-pull", cfg)
});
