const STORAGE_KEYS = {
  folders: "ali_win_bm_folders_v2",
  bookmarks: "ali_win_bookmarks_v2",
  history: "ali_win_history_v2",
  groups: "ali_win_tab_groups_v2",
  session: "ali_win_session_v2",
  settings: "ali_win_settings_v2"
};

const SEARCH_ENGINES = {
  google: "https://www.google.com/search?q=",
  duck: "https://duckduckgo.com/?q=",
  bing: "https://www.bing.com/search?q="
};

const GROUP_COLORS = ["#4285F4", "#EA4335", "#FBBC04", "#34A853", "#A142F4", "#24C1E0"];

const DEFAULT_SHORTCUTS = [
  { title: "Google", url: "https://www.google.com", color: "#4285F4" },
  { title: "YouTube", url: "https://www.youtube.com", color: "#EA4335" },
  { title: "GitHub", url: "https://github.com", color: "#24292E" },
  { title: "Wikipedia", url: "https://fa.wikipedia.org", color: "#546E7A" }
];

const state = {
  tabs: [], closedTabs: [], activeTabId: null, secondaryTabId: null, splitScreen: false,
  tabGroups: JSON.parse(localStorage.getItem(STORAGE_KEYS.groups) || "[]"),
  folders: JSON.parse(localStorage.getItem(STORAGE_KEYS.folders) || "[]"),
  bookmarks: JSON.parse(localStorage.getItem(STORAGE_KEYS.bookmarks) || "[]"),
  history: JSON.parse(localStorage.getItem(STORAGE_KEYS.history) || "[]"),
  downloads: [],
  settings: { theme: "dark", lang: "fa", searchEngine: "google", proxy: "", verticalTabs: false, ...JSON.parse(localStorage.getItem(STORAGE_KEYS.settings) || "{}") },
  activePanel: null, currentBmFolderId: null, tabSearch: "", bmSearch: "", historySearch: "", pwSearch: "", dlCategory: "ALL",
  activeGroupFilter: null, readerFontSize: 18, readerThemeIndex: 0, aiMessages: [], aiBusy: false, ttsRate: 1.0, updateInfo: null
};

const tabsContainer = document.getElementById("tabs-container");
const verticalTabsContainer = document.getElementById("vertical-tabs-container");
const verticalTabSidebar = document.getElementById("vertical-tab-sidebar");
const webviewsContainer = document.getElementById("webviews-container");
const newTabPage = document.getElementById("new-tab-page");
const omnibox = document.getElementById("omnibox");
const omniboxDropdown = document.getElementById("omnibox-dropdown");
const securityBadge = document.getElementById("security-badge");
const bookmarkBtn = document.getElementById("btn-bookmark");
const bookmarkBar = document.getElementById("bookmark-bar");
const sidePanel = document.getElementById("side-panel");
const panelTitle = document.getElementById("panel-title");
const panelContent = document.getElementById("panel-content");
const importInput = document.getElementById("bookmark-import-input");
const findBar = document.getElementById("find-bar");
const findInput = document.getElementById("find-input");
const findCount = document.getElementById("find-count");
const readerOverlay = document.getElementById("reader-overlay");
const readerTitle = document.getElementById("reader-title");
const readerUrl = document.getElementById("reader-url");
const readerBody = document.getElementById("reader-body");

function uid(prefix = "id") { return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`; }
function isFa() { return state.settings.lang === "fa"; }

function formatBytes(b) {
  if (!b || b <= 0) return "0 B";
  const u = ["B", "KB", "MB", "GB"];
  let v = b, i = 0;
  while (v >= 1024 && i < u.length - 1) { v /= 1024; i++; }
  return `${v.toFixed(1)} ${u[i]}`;
}

function formatEta(sec) {
  if (sec === null || sec === undefined || sec < 0) return "--";
  if (sec < 60) return `${sec}s`;
  return `${Math.floor(sec / 60)}m ${sec % 60}s`;
}

function detectDlCategory(name) {
  const ext = (name || "").split(".").pop().toLowerCase();
  if (["pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt", "pptx"].includes(ext)) return "DOCS";
  if (["mp4", "mkv", "mp3", "wav", "jpg", "jpeg", "png", "webp"].includes(ext)) return "MEDIA";
  if (["zip", "rar", "7z", "tar", "gz"].includes(ext)) return "ARCHIVES";
  if (["exe", "msi", "apk"].includes(ext)) return "APPS";
  return "OTHER";
}

function saveData() {
  localStorage.setItem(STORAGE_KEYS.groups, JSON.stringify(state.tabGroups));
  localStorage.setItem(STORAGE_KEYS.folders, JSON.stringify(state.folders));
  localStorage.setItem(STORAGE_KEYS.bookmarks, JSON.stringify(state.bookmarks));
  localStorage.setItem(STORAGE_KEYS.history, JSON.stringify(state.history.slice(0, 600)));
  localStorage.setItem(STORAGE_KEYS.settings, JSON.stringify(state.settings));
}

function persistSession() {
  localStorage.setItem(STORAGE_KEYS.session, JSON.stringify({
    activeTabId: state.activeTabId,
    tabs: state.tabs.filter((t) => !t.incognito).map((t) => ({ id: t.id, title: t.title, url: t.url, pinned: !!t.pinned, muted: !!t.muted, groupId: t.groupId || null }))
  }));
}

function applyThemeAndLang() {
  document.body.classList.toggle("theme-light", state.settings.theme === "light");
  document.body.classList.toggle("theme-dark", state.settings.theme !== "light");
  document.body.classList.toggle("vertical-tabs", !!state.settings.verticalTabs);
  verticalTabSidebar.classList.toggle("hidden", !state.settings.verticalTabs);
  document.documentElement.lang = isFa() ? "fa" : "en";
  document.documentElement.dir = isFa() ? "rtl" : "ltr";
  document.getElementById("vtab-title").textContent = isFa() ? "تب‌های باز" : "Open Tabs";
  omnibox.placeholder = isFa() ? "جستجو یا وارد کردن آدرس وب..." : "Search or enter web address...";
  findInput.placeholder = isFa() ? "جستجو در صفحه..." : "Find in page...";
}

function updateClockAndWeather() {
  const now = new Date();
  const clockEl = document.getElementById("ntp-clock");
  const dateEl = document.getElementById("ntp-date");
  if (clockEl) clockEl.textContent = now.toLocaleTimeString(isFa() ? "fa-IR" : "en-US", { hour: "2-digit", minute: "2-digit" });
  if (dateEl) dateEl.textContent = now.toLocaleDateString(isFa() ? "fa-IR" : "en-US", { weekday: "long", year: "numeric", month: "long", day: "numeric" });
}

async function fetchWeather() {
  try {
    const r = await fetch("https://api.open-meteo.com/v1/forecast?latitude=35.6892&longitude=51.3890&current_weather=true");
    const j = await r.json();
    const cw = j.current_weather;
    if (cw) {
      const el = document.getElementById("ntp-weather");
      if (el) el.textContent = `${isFa() ? "تهران" : "Tehran"} • ${Math.round(cw.temperature)}°C`;
    }
  } catch {}
}

function normalizeUrl(raw) {
  const t = raw.trim(); if (!t) return "";
  if (/^https?:\/\//i.test(t) || t.startsWith("view-source:")) return t;
  if (!t.includes(" ") && t.includes(".")) return `https://${t}`;
  return (SEARCH_ENGINES[state.settings.searchEngine] || SEARCH_ENGINES.google) + encodeURIComponent(t);
}

function getActiveTab() { return state.tabs.find((t) => t.id === state.activeTabId) || null; }
function getCurrentHost() { try { const u = getActiveTab()?.url; return u ? new URL(u).hostname.toLowerCase() : ""; } catch { return ""; } }
function getGroup(groupId) { return state.tabGroups.find((g) => g.id === groupId) || null; }

function renderBookmarkBar() {
  bookmarkBar.innerHTML = "";
  state.bookmarks.slice(0, 12).forEach((bm) => {
    const btn = document.createElement("button"); btn.className = "bm-chip"; btn.textContent = bm.title || bm.url; btn.title = bm.url;
    btn.onclick = () => navigateActiveTab(bm.url); bookmarkBar.appendChild(btn);
  });
}

function renderShortcuts() {
  const box = document.getElementById("ntp-shortcuts"); box.innerHTML = "";
  DEFAULT_SHORTCUTS.forEach((sc) => {
    const card = document.createElement("div"); card.className = "shortcut-card";
    card.innerHTML = `<div class="shortcut-avatar" style="background:${sc.color}">${sc.title[0].toUpperCase()}</div><div style="font-size:12px">${sc.title}</div>`;
    card.onclick = () => navigateActiveTab(sc.url); box.appendChild(card);
  });
}

function updateToolbarForActiveTab() {
  const tab = getActiveTab();
  if (!tab || !tab.url) {
    omnibox.value = ""; securityBadge.textContent = tab?.incognito ? "🕶" : "○";
    securityBadge.classList.remove("secure"); bookmarkBtn.textContent = "☆"; newTabPage.classList.remove("hidden"); return;
  }
  newTabPage.classList.add("hidden"); omnibox.value = tab.url;
  const isHttps = tab.url.startsWith("https://");
  securityBadge.textContent = tab.incognito ? "🕶" : (isHttps ? "🔒" : "ⓘ");
  securityBadge.classList.toggle("secure", isHttps && !tab.incognito);
  bookmarkBtn.textContent = state.bookmarks.some((b) => b.url === tab.url) ? "★" : "☆";
}

function buildTabElement(tab) {
  const grp = getGroup(tab.groupId); const el = document.createElement("div");
  el.className = "tab-item" + (tab.id === state.activeTabId ? " active" : "") + (tab.pinned ? " pinned" : "") + (tab.incognito ? " incognito" : "");
  if (grp) {
    if (state.settings.verticalTabs) el.style.borderInlineStartColor = grp.color; else el.style.borderTopColor = grp.color;
    const dot = document.createElement("span"); dot.className = "tab-group-dot"; dot.style.background = grp.color; el.appendChild(dot);
  }
  const title = document.createElement("span"); title.className = "tab-title";
  title.textContent = `${tab.incognito ? "🕶 " : ""}${tab.pinned ? "📌 " : ""}${tab.muted ? "🔇 " : ""}` + (tab.title || (isFa() ? "تب جدید" : "New Tab"));
  el.appendChild(title);
  if (!tab.pinned) {
    const closeBtn = document.createElement("button"); closeBtn.className = "tab-close"; closeBtn.textContent = "✕";
    closeBtn.onclick = (e) => { e.stopPropagation(); closeTab(tab.id); }; el.appendChild(closeBtn);
  }
  el.onclick = () => selectTab(tab.id); return el;
}

function renderTabs() {
  const sorted = [...state.tabs].sort((a, b) => (b.pinned ? 1 : 0) - (a.pinned ? 1 : 0));
  tabsContainer.innerHTML = ""; verticalTabsContainer.innerHTML = "";
  sorted.forEach((tab) => { tabsContainer.appendChild(buildTabElement(tab)); verticalTabsContainer.appendChild(buildTabElement(tab)); });
}

function applyWebviewVisibility() {
  webviewsContainer.classList.toggle("split", state.splitScreen && !!state.secondaryTabId);
  state.tabs.forEach((t) => {
    if (!t.webview) return;
    t.webview.classList.toggle("active", t.id === state.activeTabId && !!t.url);
    t.webview.classList.toggle("secondary", state.splitScreen && t.id === state.secondaryTabId && t.id !== state.activeTabId);
  });
}

function recordHistory(title, url, isIncognito) {
  if (isIncognito || !url || url.startsWith("about:") || url.startsWith("view-source:")) return;
  const existing = state.history.find((h) => h.url === url);
  if (existing) { existing.title = title || existing.title; existing.visits = (existing.visits || 1) + 1; existing.ts = Date.now(); }
  else state.history.unshift({ id: uid("h"), title: title || url, url, visits: 1, ts: Date.now() });
  saveData();
}

function createTab(opts = {}) {
  const id = opts.id || uid("tab");
  const tab = { id, title: opts.title || (opts.incognito ? (isFa() ? "تب ناشناس" : "Incognito") : (isFa() ? "تب جدید" : "New Tab")), url: opts.url || "", pinned: !!opts.pinned, muted: !!opts.muted, incognito: !!opts.incognito, groupId: opts.groupId || null, webview: null };
  const wv = document.createElement("webview"); wv.setAttribute("allowpopups", "");
  if (tab.incognito) wv.setAttribute("partition", "temp:incognito");
  if (tab.url) wv.src = tab.url;
  wv.addEventListener("dom-ready", () => { try { wv.setAudioMuted(tab.muted); } catch (_) {} });
  wv.addEventListener("found-in-page", (e) => { if (tab.id === state.activeTabId) { const r = e.result || {}; findCount.textContent = `${r.activeMatchOrdinal || 0}/${r.matches || 0}`; } });
  wv.addEventListener("page-title-updated", (e) => { tab.title = e.title || tab.title; renderTabs(); if (tab.url) recordHistory(tab.title, tab.url, tab.incognito); persistSession(); });
  wv.addEventListener("did-navigate", (e) => { tab.url = e.url; recordHistory(tab.title, tab.url, tab.incognito); if (tab.id === state.activeTabId) updateToolbarForActiveTab(); persistSession(); });
  wv.addEventListener("did-navigate-in-page", (e) => { if (e.isMainFrame) { tab.url = e.url; if (tab.id === state.activeTabId) updateToolbarForActiveTab(); } });
  tab.webview = wv; webviewsContainer.appendChild(wv); state.tabs.push(tab);
  if (opts.makeActive !== false) selectTab(id); else { renderTabs(); persistSession(); }
  return tab;
}

function selectTab(id) { state.activeTabId = id; readerOverlay.classList.add("hidden"); applyWebviewVisibility(); renderTabs(); updateToolbarForActiveTab(); persistSession(); }
function closeTab(id) {
  const idx = state.tabs.findIndex((t) => t.id === id); if (idx < 0) return;
  const [removed] = state.tabs.splice(idx, 1);
  if (!removed.incognito && removed.url) { state.closedTabs.unshift({ title: removed.title, url: removed.url, groupId: removed.groupId }); state.closedTabs = state.closedTabs.slice(0, 15); }
  if (removed.webview) removed.webview.remove();
  if (state.secondaryTabId === id) { state.secondaryTabId = null; state.splitScreen = false; }
  if (state.tabs.length === 0) createTab({ url: "" });
  else if (state.activeTabId === id) selectTab(state.tabs[Math.max(0, idx - 1)].id);
  else { renderTabs(); persistSession(); }
}
function restoreClosedTab() { const last = state.closedTabs.shift(); if (last) createTab({ title: last.title, url: last.url, groupId: last.groupId, makeActive: true }); }
function toggleSplitScreen(targetId = null) {
  if (state.splitScreen && !targetId) { state.splitScreen = false; state.secondaryTabId = null; }
  else { let sec = targetId || state.tabs.find((t) => t.id !== state.activeTabId)?.id; if (!sec) sec = createTab({ url: "https://www.google.com", makeActive: false }).id; state.secondaryTabId = sec; state.splitScreen = true; }
  applyWebviewVisibility();
}
function navigateActiveTab(rawInput) {
  const target = normalizeUrl(rawInput); if (!target) return; const tab = getActiveTab(); if (!tab) return;
  readerOverlay.classList.add("hidden"); tab.url = target; tab.webview.src = target;
  applyWebviewVisibility(); newTabPage.classList.add("hidden"); updateToolbarForActiveTab(); persistSession();
}

function openFindBar() { findBar.classList.remove("hidden"); findInput.focus(); findInput.select(); }
function closeFindBar() { findBar.classList.add("hidden"); findCount.textContent = "0/0"; try { getActiveTab()?.webview?.stopFindInPage("clearSelection"); } catch (_) {} }
function runFind(forward = true, findNext = false) {
  const q = findInput.value; const wv = getActiveTab()?.webview;
  if (!wv || !q) { findCount.textContent = "0/0"; try { wv?.stopFindInPage("clearSelection"); } catch (_) {} return; }
  try { wv.findInPage(q, { forward, findNext }); } catch (_) {}
}
async function extractPageText() {
  const tab = getActiveTab(); if (!tab?.url || !tab?.webview) return "";
  try {
    const txt = await tab.webview.executeJavaScript(`(function(){const r=document.querySelector('article')||document.querySelector('main')||document.body;const c=r.cloneNode(true);c.querySelectorAll('script,style,nav,footer,aside,noscript').forEach(e=>e.remove());return (c.innerText||'').replace(/\\n{3,}/g,'\\n\\n').trim();})();`);
    return String(txt || "").slice(0, 12000);
  } catch { return ""; }
}
async function openReaderMode() {
  const tab = getActiveTab(); if (!tab?.url || !tab?.webview) return;
  readerTitle.textContent = tab.title || ""; readerUrl.textContent = tab.url;
  readerBody.textContent = isFa() ? "در حال استخراج متن صفحه..." : "Extracting article text...";
  readerOverlay.classList.remove("hidden");
  readerBody.textContent = (await extractPageText()) || (isFa() ? "متن قابل مطالعه‌ای پیدا نشد." : "No readable text found.");
}
function cycleReaderTheme() {
  const modes = ["reader-dark", "reader-light", "reader-sepia"];
  state.readerThemeIndex = (state.readerThemeIndex + 1) % modes.length;
  readerOverlay.classList.remove(...modes); readerOverlay.classList.add(modes[state.readerThemeIndex]);
}
async function saveActivePageAsPdf() {
  const tab = getActiveTab(); if (!tab?.url || !tab?.webview) return;
  const res = await window.aliApi.savePdf(tab.webview.getWebContentsId(), tab.title || "page");
  if (res?.ok) alert(isFa() ? `فایل PDF ذخیره شد:\n${res.filePath}` : `Saved PDF:\n${res.filePath}`);
}
function printActivePage() { try { getActiveTab()?.webview?.print(); } catch (_) {} }
function openViewSource() { const tab = getActiveTab(); if (tab?.url && !tab.url.startsWith("view-source:")) createTab({ title: `Source: ${tab.title}`, url: `view-source:${tab.url}` }); }
function toggleDevTools() { const wv = getActiveTab()?.webview; if (!wv) return; try { wv.isDevToolsOpened() ? wv.closeDevTools() : wv.openDevTools(); } catch (_) {} }
function adjustZoom(delta) { const wv = getActiveTab()?.webview; if (!wv) return; try { if (delta === 0) wv.setZoomFactor(1.0); else wv.setZoomFactor(Math.min(2.5, Math.max(0.5, wv.getZoomFactor() + delta))); } catch (_) {} }

function speakText(text) {
  if (!("speechSynthesis" in window)) return;
  window.speechSynthesis.cancel();
  const clean = String(text || "").trim().slice(0, 5000); if (!clean) return;
  const utter = new SpeechSynthesisUtterance(clean);
  const persianCount = (clean.match(/[\u0600-\u06FF]/g) || []).length;
  utter.lang = persianCount > clean.length / 8 ? "fa-IR" : "en-US";
  utter.rate = state.ttsRate; window.speechSynthesis.speak(utter);
}
function stopSpeaking() { if ("speechSynthesis" in window) window.speechSynthesis.cancel(); }

let suggestTimer = null;
async function renderOmniboxSuggestions() {
  const q = omnibox.value.trim(); if (!q) { omniboxDropdown.classList.add("hidden"); return; }
  const ql = q.toLowerCase(); const rows = [];
  state.tabs.filter((t) => (t.title || "").toLowerCase().includes(ql) || (t.url || "").toLowerCase().includes(ql)).slice(0, 3).forEach((t) => rows.push({ type: isFa() ? "تب باز" : "Tab", label: t.title || t.url, action: () => selectTab(t.id) }));
  state.bookmarks.filter((b) => (b.title || "").toLowerCase().includes(ql) || (b.url || "").toLowerCase().includes(ql)).slice(0, 3).forEach((b) => rows.push({ type: isFa() ? "بوکمارک" : "Bookmark", label: b.title || b.url, action: () => navigateActiveTab(b.url) }));
  state.history.filter((h) => (h.title || "").toLowerCase().includes(ql) || (h.url || "").toLowerCase().includes(ql)).slice(0, 3).forEach((h) => rows.push({ type: isFa() ? "تاریخچه" : "History", label: h.title || h.url, action: () => navigateActiveTab(h.url) }));
  rows.push({ type: isFa() ? "جستجو" : "Search", label: q, action: () => navigateActiveTab(q) });

  const draw = (list) => {
    omniboxDropdown.innerHTML = "";
    list.forEach((r) => { const item = document.createElement("div"); item.className = "omni-item"; item.innerHTML = `<span class="omni-tag">${r.type}</span><span class="omni-text">${escapeHtml(r.label)}</span>`; item.onmousedown = (e) => { e.preventDefault(); r.action(); omniboxDropdown.classList.add("hidden"); omnibox.blur(); }; omniboxDropdown.appendChild(item); });
    omniboxDropdown.classList.remove("hidden");
  };
  draw(rows);

  clearTimeout(suggestTimer);
  suggestTimer = setTimeout(async () => {
    try {
      const resp = await fetch(`https://suggestqueries.google.com/complete/search?client=firefox&q=${encodeURIComponent(q)}`);
      const data = await resp.json();
      const webList = Array.isArray(data?.[1]) ? data[1].slice(0, 5) : [];
      const merged = [...rows];
      webList.forEach((s) => { if (!merged.some((x) => x.label === s)) merged.push({ type: isFa() ? "پیشنهاد وب" : "Web", label: s, action: () => navigateActiveTab(s) }); });
      if (omnibox.value.trim() === q) draw(merged);
    } catch {}
  }, 180);
}

function escapeHtml(s) { return String(s || "").replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;"); }
function exportBookmarksHtml() {
  const lines = ["<!DOCTYPE NETSCAPE-Bookmark-file-1>", '<META HTTP-EQUIV="Content-Type" CONTENT="text/html; charset=UTF-8">', "<TITLE>Bookmarks</TITLE>", "<H1>Bookmarks</H1>", "<DL><p>"];
  function writeFolder(parentId, indent) {
    state.folders.filter((f) => (f.parentId || null) === parentId).forEach((f) => { lines.push(`${indent}<DT><H3>${escapeHtml(f.name)}</H3>`, `${indent}<DL><p>`); writeFolder(f.id, indent + "    "); lines.push(`${indent}</DL><p>`); });
    state.bookmarks.filter((b) => (b.folderId || null) === parentId).forEach((b) => { lines.push(`${indent}<DT><A HREF="${escapeHtml(b.url)}">${escapeHtml(b.title)}</A>`); });
  }
  writeFolder(null, "    "); lines.push("</DL><p>");
  const blob = new Blob([lines.join("\n")], { type: "text/html;charset=utf-8" });
  const a = document.createElement("a"); a.href = URL.createObjectURL(blob); a.download = "ali-browser-bookmarks.html"; a.click(); URL.revokeObjectURL(a.href);
}
function importBookmarksHtml(htmlText) {
  const doc = new DOMParser().parseFromString(htmlText, "text/html"); let imported = 0;
  function walkDl(dlEl, parentFolderId) {
    Array.from(dlEl.children).forEach((child) => {
      const h3 = child.querySelector(":scope > h3, :scope > H3"); const a = child.querySelector(":scope > a, :scope > A"); const nestedDl = child.querySelector(":scope > dl, :scope > DL");
      if (h3 && nestedDl) {
        const name = h3.textContent.trim(); let folder = state.folders.find((f) => f.name.toLowerCase() === name.toLowerCase() && (f.parentId || null) === parentFolderId);
        if (!folder) { folder = { id: uid("fld"), name, parentId: parentFolderId }; state.folders.push(folder); } walkDl(nestedDl, folder.id);
      } else if (a) {
        const url = a.getAttribute("href") || ""; const title = a.textContent.trim() || url;
        if (/^https?:\/\//i.test(url) && !state.bookmarks.some((b) => b.url === url)) { state.bookmarks.push({ id: uid("bm"), title, url, folderId: parentFolderId }); imported++; }
      }
    });
  }
  const rootDl = doc.querySelector("dl, DL"); if (rootDl) walkDl(rootDl, null);
  saveData(); renderBookmarkBar(); renderPanel(); alert(isFa() ? `${imported} بوکمارک وارد شد.` : `Imported ${imported} bookmarks.`);
}

function openPanel(type) { state.activePanel = type; sidePanel.classList.remove("hidden"); renderPanel(); }
function closePanel() { state.activePanel = null; sidePanel.classList.add("hidden"); }

async function renderPanel() {
  if (!state.activePanel) return;
  panelContent.innerHTML = "";

  if (state.activePanel === "cloudsync") {
    panelTitle.textContent = isFa() ? "همگام‌سازی ابری (Cloud Sync)" : "Cloud Sync";
    const cfg = await window.aliApi.cloudSyncGetConfig();
    const lastSyncText = cfg.lastSyncAt > 0
      ? new Date(cfg.lastSyncAt).toLocaleString(isFa() ? "fa-IR" : "en-US")
      : (isFa() ? "هنوز همگام‌سازی نشده" : "Never synced");

    const card = document.createElement("div");
    card.className = "list-card";
    card.innerHTML = `
      <div class="list-card-title">☁ Render + PostgreSQL Sync</div>
      <div style="font-size:11px;color:var(--text-muted)">${isFa() ? "آخرین همگام‌سازی:" : "Last sync:"} ${escapeHtml(lastSyncText)}</div>
      <input class="field-input" id="cs-url" dir="ltr" value="${escapeHtml(cfg.serverUrl)}" placeholder="https://ali-office.onrender.com" />
      <input class="field-input" id="cs-app" dir="ltr" value="${escapeHtml(cfg.appName)}" placeholder="browser (or office / vpn / weather)" />
      <input class="field-input" id="cs-user" dir="ltr" value="${escapeHtml(cfg.userId)}" placeholder="ali" />
      <input class="field-input" id="cs-key" dir="ltr" type="password" value="${escapeHtml(cfg.apiKey)}" placeholder="API Key (optional)" />
      <div class="list-card-actions">
        <button class="btn primary" id="cs-push">${isFa() ? "آپلود (Push)" : "Upload (Push)"}</button>
        <button class="btn" id="cs-pull">${isFa() ? "دریافت (Pull)" : "Download (Pull)"}</button>
        <button class="btn" id="cs-save">${isFa() ? "ذخیره تنظیمات" : "Save Config"}</button>
      </div>
      <div id="cs-status" style="font-size:12px;margin-top:4px;color:var(--accent)"></div>
    `;

    const statusEl = card.querySelector("#cs-status");
    const pushBtn = card.querySelector("#cs-push");
    const pullBtn = card.querySelector("#cs-pull");

    const readCfg = () => ({
      serverUrl: card.querySelector("#cs-url").value.trim(),
      appName: card.querySelector("#cs-app").value.trim() || "browser",
      userId: card.querySelector("#cs-user").value.trim() || "ali",
      apiKey: card.querySelector("#cs-key").value.trim()
    });

    const setBusy = (busy, msg) => {
      pushBtn.disabled = busy;
      pullBtn.disabled = busy;
      statusEl.textContent = msg;
    };

    card.querySelector("#cs-save").onclick = async () => {
      await window.aliApi.cloudSyncSaveConfig(readCfg());
      setBusy(false, isFa() ? "تنظیمات ذخیره شد." : "Config saved.");
    };

    pushBtn.onclick = async () => {
      setBusy(true, isFa() ? "در حال آپلود روی سرور..." : "Uploading to cloud...");
      const localData = {
        folders: state.folders,
        bookmarks: state.bookmarks,
        tabGroups: state.tabGroups,
        tabs: state.tabs.filter((t) => !t.incognito).map((t) => ({
          title: t.title, url: t.url, pinned: !!t.pinned, muted: !!t.muted, groupId: t.groupId || null
        })),
        history: state.history.slice(0, 200),
        settings: state.settings
      };
      const res = await window.aliApi.cloudSyncPush(localData, readCfg());
      if (res?.ok) {
        setBusy(false, isFa() ? "آپلود با موفقیت انجام شد." : "Upload completed successfully.");
      } else {
        setBusy(false, (isFa() ? "خطا: " : "Error: ") + (res?.error || "Unknown"));
      }
    };

    pullBtn.onclick = async () => {
      setBusy(true, isFa() ? "در حال دریافت از سرور..." : "Downloading from cloud...");
      const res = await window.aliApi.cloudSyncPull(readCfg());
      if (!res?.ok) {
        setBusy(false, (isFa() ? "خطا: " : "Error: ") + (res?.error || "Unknown"));
        return;
      }
      const d = res.data;
      if (!d) {
        setBusy(false, isFa() ? "داده‌ای روی سرور یافت نشد." : "No data found on server.");
        return;
      }
      const localTs = Number(localStorage.getItem("ali_win_local_updated_at") || 0);
      const remoteTs = Number(res.updatedAt || 0);
      if (remoteTs >= localTs || localTs === 0) {
        if (Array.isArray(d.folders)) state.folders = d.folders;
        if (Array.isArray(d.bookmarks)) state.bookmarks = d.bookmarks;
        if (Array.isArray(d.tabGroups)) state.tabGroups = d.tabGroups;
        if (Array.isArray(d.history)) state.history = d.history;
        if (d.settings && typeof d.settings === "object") state.settings = { ...state.settings, ...d.settings };
        if (Array.isArray(d.tabs)) {
          d.tabs.forEach((t) => {
            if (t.url && !state.tabs.some((x) => x.url === t.url)) {
              createTab({ ...t, makeActive: false });
            }
          });
        }
        localStorage.setItem("ali_win_local_updated_at", String(remoteTs || Date.now()));
        saveData();
        applyThemeAndLang();
        renderBookmarkBar();
        renderTabs();
        setBusy(false, isFa() ? "دریافت و ادغام با موفقیت انجام شد." : "Pulled and merged successfully.");
      } else {
        setBusy(false, isFa() ? "نسخه محلی جدیدتر از سرور است." : "Local data is newer than server.");
      }
    };

    panelContent.appendChild(card);
    return;
  }

  if (state.activePanel === "downloads") {
    panelTitle.textContent = isFa() ? "دانلود منیجر پیشرفته" : "Advanced Downloads";
    const catRow = document.createElement("div"); catRow.className = "list-card-actions";
    [["ALL", isFa() ? "همه" : "All"], ["DOCS", isFa() ? "اسناد" : "Docs"], ["MEDIA", isFa() ? "رسانه" : "Media"], ["ARCHIVES", isFa() ? "فشرده" : "Zip"], ["APPS", isFa() ? "برنامه" : "Apps"]].forEach(([k, lbl]) => {
      const b = document.createElement("button"); b.className = "btn" + (state.dlCategory === k ? " primary" : ""); b.textContent = lbl;
      b.onclick = () => { state.dlCategory = k; renderPanel(); }; catRow.appendChild(b);
    });
    const clearInc = document.createElement("button"); clearInc.className = "btn danger"; clearInc.textContent = isFa() ? "پاک‌سازی ناقص‌ها" : "Clear Incomplete";
    clearInc.onclick = () => { state.downloads = state.downloads.filter((d) => d.state === "completed"); renderPanel(); };
    catRow.appendChild(clearInc); panelContent.appendChild(catRow);

    const list = state.downloads.filter((d) => state.dlCategory === "ALL" || detectDlCategory(d.filename) === state.dlCategory);
    if (!list.length) { panelContent.innerHTML += `<div style="color:var(--text-muted);font-size:12px">${isFa() ? "دانلودی در این دسته نیست." : "No downloads."}</div>`; return; }
    list.forEach((d) => {
      const pct = d.totalBytes > 0 ? Math.min(100, Math.round((d.receivedBytes / d.totalBytes) * 100)) : 0;
      const card = document.createElement("div"); card.className = "list-card";
      card.innerHTML = `
        <div class="list-card-title">${escapeHtml(d.filename)}</div>
        <div style="font-size:11px;color:var(--text-muted)">${formatBytes(d.receivedBytes)} / ${d.totalBytes > 0 ? formatBytes(d.totalBytes) : "?"} (${pct}%) • ${d.state}</div>
        ${d.state === "progressing" ? `<div style="font-size:11px;color:var(--accent)">${formatBytes(d.speedBps || 0)}/s • ETA ${formatEta(d.etaSec)}</div>` : ""}
        <div class="list-card-actions">
          ${d.state === "progressing" && !d.isPaused ? `<button class="btn" data-act="pause">${isFa() ? "مکث" : "Pause"}</button>` : ""}
          ${d.isPaused ? `<button class="btn primary" data-act="resume">${isFa() ? "ادامه" : "Resume"}</button>` : ""}
          ${d.state === "progressing" ? `<button class="btn danger" data-act="cancel">${isFa() ? "لغو" : "Cancel"}</button>` : ""}
          ${d.state === "completed" ? `<button class="btn" data-act="folder">${isFa() ? "پوشه" : "Folder"}</button>` : ""}
        </div>
      `;
      card.querySelector('[data-act="pause"]')?.addEventListener("click", () => window.aliApi.downloadPause(d.id));
      card.querySelector('[data-act="resume"]')?.addEventListener("click", () => window.aliApi.downloadResume(d.id));
      card.querySelector('[data-act="cancel"]')?.addEventListener("click", () => window.aliApi.downloadCancel(d.id));
      card.querySelector('[data-act="folder"]')?.addEventListener("click", () => window.aliApi.showInFolder(d.savePath));
      panelContent.appendChild(card);
    });
  } else if (state.activePanel === "sync") {
    panelTitle.textContent = isFa() ? "همگام‌سازی E2EE، منابع و آپدیت" : "E2EE Sync, Metrics & Updates";
    const metrics = await window.aliApi.getAppMetrics();
    const totalMem = metrics.reduce((acc, m) => acc + (m.memoryMb || 0), 0).toFixed(1);
    const totalCpu = metrics.reduce((acc, m) => acc + (m.cpuPercent || 0), 0).toFixed(1);
    const memCard = document.createElement("div"); memCard.className = "list-card";
    memCard.innerHTML = `<div class="list-card-title">📊 ${totalMem} MB • CPU ${totalCpu}%</div><div class="list-card-actions"><button class="btn" id="btn-ref-m">Refresh</button><button class="btn primary" id="btn-gc-m">Free RAM</button></div>${metrics.slice(0, 8).map((m) => `<div style="font-size:11px;color:var(--text-muted)">PID ${m.pid} (${m.type}) — ${m.memoryMb} MB • ${m.cpuPercent}%</div>`).join("")}`;
    memCard.querySelector("#btn-ref-m").onclick = renderPanel;
    memCard.querySelector("#btn-gc-m").onclick = async () => { await window.aliApi.clearBrowserData(); renderPanel(); };
    panelContent.appendChild(memCard);

    const syncCard = document.createElement("div"); syncCard.className = "list-card";
    syncCard.innerHTML = `<div class="list-card-title">🔐 E2EE Backup (AES-256-GCM)</div><input class="field-input" id="e2ee-pass" type="password" placeholder="Passphrase (min 4)" /><div class="list-card-actions"><button class="btn primary" id="btn-e2ee-exp">Export</button><button class="btn" id="btn-e2ee-imp">Import</button></div>`;
    syncCard.querySelector("#btn-e2ee-exp").onclick = async () => {
      const res = await window.aliApi.e2eeExport({ folders: state.folders, bookmarks: state.bookmarks, history: state.history, tabGroups: state.tabGroups, settings: state.settings }, syncCard.querySelector("#e2ee-pass").value);
      if (res?.ok) alert(`Saved: ${res.filePath}`); else if (!res?.canceled && res?.error) alert(res.error);
    };
    syncCard.querySelector("#btn-e2ee-imp").onclick = async () => {
      const res = await window.aliApi.e2eeImport(syncCard.querySelector("#e2ee-pass").value);
      if (!res?.ok) { if (!res?.canceled && res?.error) alert(res.error); return; }
      const d = res.data || {};
      if (Array.isArray(d.folders)) state.folders = d.folders; if (Array.isArray(d.bookmarks)) state.bookmarks = d.bookmarks;
      if (Array.isArray(d.history)) state.history = d.history; if (Array.isArray(d.tabGroups)) state.tabGroups = d.tabGroups;
      if (d.settings) state.settings = { ...state.settings, ...d.settings };
      saveData(); applyThemeAndLang(); renderBookmarkBar(); renderTabs(); renderPanel();
    };
    panelContent.appendChild(syncCard);

    const ver = await window.aliApi.getVersion();
    const updCard = document.createElement("div"); updCard.className = "list-card";
    updCard.innerHTML = `<div class="list-card-title">⬆ Update (v${ver})</div><div class="list-card-actions"><button class="btn primary" id="btn-upd">Check Update</button></div><div id="upd-box" style="font-size:12px"></div>`;
    updCard.querySelector("#btn-upd").onclick = async () => {
      const r = await window.aliApi.checkUpdate();
      const box = updCard.querySelector("#upd-box");
      if (r?.ok) { state.updateInfo = r; box.innerHTML = r.isUpdateAvailable ? `New: ${r.latestTag} <button class="btn primary" id="btn-dl-upd">Download</button>` : `Up to date (${r.latestTag})`; updCard.querySelector("#btn-dl-upd")?.addEventListener("click", () => window.aliApi.openExternal(r.downloadUrl || r.htmlUrl)); }
      else box.textContent = r?.error || "Error";
    };
    panelContent.appendChild(updCard);
  } else if (state.activePanel === "ai") {
    panelTitle.textContent = isFa() ? "دستیار هوشمند AI و TTS" : "AI Assistant & TTS";
    const cfg = await window.aliApi.aiGetConfig();
    const qRow = document.createElement("div"); qRow.className = "list-card-actions";
    const sumB = document.createElement("button"); sumB.className = "btn primary"; sumB.textContent = "Summarize";
    const faB = document.createElement("button"); faB.className = "btn"; faB.textContent = "To Persian";
    const enB = document.createElement("button"); enB.className = "btn"; enB.textContent = "To English";
    const rdB = document.createElement("button"); rdB.className = "btn"; rdB.textContent = "TTS";
    const stB = document.createElement("button"); stB.className = "btn danger"; stB.textContent = "Stop";
    const runAi = async (lbl, sys, pre = "") => {
      if (state.aiBusy || !cfg.apiKey) return;
      state.aiMessages.push({ role: "user", text: lbl }); state.aiBusy = true; renderPanel();
      const r = await window.aliApi.aiAsk({ endpoint: cfg.endpoint, model: cfg.model, apiKey: cfg.apiKey, systemPrompt: sys, userPrompt: `${pre}\n\n${(await extractPageText()).slice(0, 8000)}` });
      state.aiBusy = false; state.aiMessages.push({ role: "ai", text: r.ok ? r.reply : `Error: ${r.error}` }); renderPanel();
    };
    sumB.onclick = () => runAi("Summarize", "Summarize concisely."); faB.onclick = () => runAi("To Persian", "Translate to Persian."); enB.onclick = () => runAi("To English", "Translate to English.");
    rdB.onclick = async () => speakText(await extractPageText()); stB.onclick = stopSpeaking;
    qRow.append(sumB, faB, enB, rdB, stB); panelContent.appendChild(qRow);
    state.aiMessages.forEach((m) => { const c = document.createElement("div"); c.className = "list-card"; c.innerHTML = `<div style="font-size:12px;white-space:pre-wrap">${escapeHtml(m.text)}</div>`; panelContent.appendChild(c); });
    const ask = document.createElement("div"); ask.className = "list-card"; ask.innerHTML = `<input class="field-input" id="ai-q" placeholder="Ask..." /><button class="btn primary" id="ai-s">Send</button>`;
    ask.querySelector("#ai-s").onclick = async () => { const q = ask.querySelector("#ai-q").value.trim(); if (q) await runAi(q, "Answer using page context.", `Q: ${q}`); }; panelContent.appendChild(ask);
    const cfgC = document.createElement("div"); cfgC.className = "list-card"; cfgC.innerHTML = `<input class="field-input" id="ai-ep" dir="ltr" value="${escapeHtml(cfg.endpoint)}" /><input class="field-input" id="ai-mdl" dir="ltr" value="${escapeHtml(cfg.model)}" /><input class="field-input" id="ai-key" dir="ltr" type="password" value="${escapeHtml(cfg.apiKey)}" /><button class="btn" id="ai-save">Save AI</button>`;
    cfgC.querySelector("#ai-save").onclick = async () => { await window.aliApi.aiSaveConfig({ endpoint: cfgC.querySelector("#ai-ep").value, model: cfgC.querySelector("#ai-mdl").value, apiKey: cfgC.querySelector("#ai-key").value }); }; panelContent.appendChild(cfgC);
  } else if (state.activePanel === "privacy") {
    panelTitle.textContent = "Privacy"; const sec = await window.aliApi.getSecurityConfig(); const perms = await window.aliApi.getSitePermissions(); const host = getCurrentHost();
    const c = document.createElement("div"); c.className = "list-card"; c.innerHTML = `<button class="btn ${sec.adBlockEnabled ? "primary" : ""}" id="adb">AdBlock: ${sec.adBlockEnabled ? "ON" : "OFF"}</button>`;
    c.querySelector("#adb").onclick = async () => { await window.aliApi.setAdblock(!sec.adBlockEnabled); renderPanel(); }; panelContent.appendChild(c);
    if (host) { const hc = document.createElement("div"); hc.className = "list-card"; hc.innerHTML = `<div class="list-card-title">${host}</div>`; ["media", "geolocation", "notifications"].forEach((p) => { const r = document.createElement("div"); r.className = "list-card-actions"; r.innerHTML = `<span style="flex:1;font-size:12px">${p}</span>`; ["ask", "allow", "deny"].forEach((d) => { const b = document.createElement("button"); b.className = "btn" + (((perms[host] || {})[p] || "ask") === d ? " primary" : ""); b.textContent = d; b.onclick = async () => { await window.aliApi.setSitePermission(host, p, d); renderPanel(); }; r.appendChild(b); }); hc.appendChild(r); }); panelContent.appendChild(hc); }
  } else if (state.activePanel === "passwords") {
    panelTitle.textContent = "Passwords (DPAPI)"; const add = document.createElement("div"); add.className = "list-card"; add.innerHTML = `<input class="field-input" id="ps" dir="ltr" placeholder="Site" value="${getCurrentHost()}" /><input class="field-input" id="pu" dir="ltr" placeholder="User" /><input class="field-input" id="pp" dir="ltr" type="password" placeholder="Pass" /><button class="btn primary" id="pb">Save</button>`;
    add.querySelector("#pb").onclick = async () => { const s = add.querySelector("#ps").value.trim(), u = add.querySelector("#pu").value.trim(), p = add.querySelector("#pp").value; if (s && p) { await window.aliApi.pwSave({ site: s, username: u, password: p }); renderPanel(); } }; panelContent.appendChild(add);
    (await window.aliApi.pwList()).forEach((it) => { const c = document.createElement("div"); c.className = "list-card"; c.innerHTML = `<div class="list-card-title">${it.site}</div><div class="list-card-url">${it.username}</div><button class="btn danger">Delete</button>`; c.querySelector("button").onclick = async () => { await window.aliApi.pwDelete(it.id); renderPanel(); }; panelContent.appendChild(c); });
  } else if (state.activePanel === "extensions") {
    panelTitle.textContent = "Extensions"; const b = document.createElement("button"); b.className = "btn primary"; b.textContent = "+ Load Unpacked"; b.onclick = async () => { await window.aliApi.extLoadDialog(); renderPanel(); }; panelContent.appendChild(b);
    (await window.aliApi.extList()).forEach((e) => { const c = document.createElement("div"); c.className = "list-card"; c.innerHTML = `<div class="list-card-title">${e.name}</div><button class="btn danger">Remove</button>`; c.querySelector("button").onclick = async () => { await window.aliApi.extRemove(e.id); renderPanel(); }; panelContent.appendChild(c); });
  } else if (state.activePanel === "tabs") {
    panelTitle.textContent = `Tabs (${state.tabs.length})`;
    state.tabs.forEach((t) => { const c = document.createElement("div"); c.className = "list-card"; c.innerHTML = `<div class="list-card-title">${t.title || "New Tab"}</div><div class="list-card-actions"><button class="btn primary">${t.pinned ? "Unpin" : "Pin"}</button><button class="btn">${t.muted ? "Unmute" : "Mute"}</button><button class="btn">Split</button><button class="btn danger">Close</button></div>`; c.querySelector(".list-card-title").onclick = () => { selectTab(t.id); closePanel(); }; const [p, m, s, cl] = c.querySelectorAll("button"); p.onclick = () => { t.pinned = !t.pinned; renderTabs(); persistSession(); renderPanel(); }; m.onclick = () => { t.muted = !t.muted; try { t.webview?.setAudioMuted(t.muted); } catch (_) {} renderTabs(); persistSession(); renderPanel(); }; s.onclick = () => { toggleSplitScreen(t.id); closePanel(); }; cl.onclick = () => { closeTab(t.id); renderPanel(); }; panelContent.appendChild(c); });
  } else if (state.activePanel === "bookmarks") {
    panelTitle.textContent = "Bookmarks"; const row = document.createElement("div"); row.className = "list-card-actions";
    const ex = document.createElement("button"); ex.className = "btn"; ex.textContent = "Export HTML"; ex.onclick = exportBookmarksHtml; const im = document.createElement("button"); im.className = "btn"; im.textContent = "Import HTML"; im.onclick = () => importInput.click(); row.append(ex, im); panelContent.appendChild(row);
    state.bookmarks.forEach((bm) => { const c = document.createElement("div"); c.className = "list-card"; c.innerHTML = `<div class="list-card-title">★ ${bm.title}</div><div class="list-card-url">${bm.url}</div><button class="btn danger">Delete</button>`; c.querySelector(".list-card-title").onclick = () => navigateActiveTab(bm.url); c.querySelector("button").onclick = () => { state.bookmarks = state.bookmarks.filter((x) => x.id !== bm.id); saveData(); renderBookmarkBar(); renderPanel(); }; panelContent.appendChild(c); });
  } else if (state.activePanel === "history") {
    panelTitle.textContent = "History";
    state.history.slice(0, 100).forEach((h) => { const c = document.createElement("div"); c.className = "list-card"; c.innerHTML = `<div class="list-card-title">${h.title}</div><div class="list-card-url">${h.url}</div><div style="font-size:11px;color:var(--accent)">${h.visits} visits</div>`; c.querySelector(".list-card-title").onclick = () => navigateActiveTab(h.url); panelContent.appendChild(c); });
  } else if (state.activePanel === "settings") {
    panelTitle.textContent = "Settings (v0.6.2)";
    panelContent.innerHTML = `<div class="list-card"><div class="list-card-actions"><button class="btn" id="sd">Dark</button><button class="btn" id="sl">Light</button><button class="btn" id="sf">فارسی</button><button class="btn" id="se">EN</button></div></div><div class="list-card"><input class="field-input" dir="ltr" id="pr" value="${state.settings.proxy || ""}" /><button class="btn primary" id="ps">Apply Proxy</button></div><div class="list-card"><button class="btn danger" id="cd">Clear Cache & Cookies</button></div>`;
    panelContent.querySelector("#sd").onclick = () => { state.settings.theme = "dark"; saveData(); applyThemeAndLang(); updateClockAndWeather(); };
    panelContent.querySelector("#sl").onclick = () => { state.settings.theme = "light"; saveData(); applyThemeAndLang(); updateClockAndWeather(); };
    panelContent.querySelector("#sf").onclick = () => { state.settings.lang = "fa"; saveData(); applyThemeAndLang(); updateClockAndWeather(); renderPanel(); };
    panelContent.querySelector("#se").onclick = () => { state.settings.lang = "en"; saveData(); applyThemeAndLang(); updateClockAndWeather(); renderPanel(); };
    panelContent.querySelector("#ps").onclick = async () => { state.settings.proxy = panelContent.querySelector("#pr").value.trim(); saveData(); await window.aliApi.setProxy(state.settings.proxy); };
    panelContent.querySelector("#cd").onclick = async () => { await window.aliApi.clearBrowserData(); };
  }
}

document.getElementById("btn-cloud-sync").onclick = () => openPanel("cloudsync");
document.getElementById("btn-sync").onclick = () => openPanel("sync");
document.getElementById("btn-ai").onclick = () => openPanel("ai");
document.getElementById("btn-new-tab").onclick = () => createTab({ url: "" });
document.getElementById("btn-new-incognito").onclick = () => createTab({ url: "", incognito: true });
document.getElementById("btn-vtab-new").onclick = () => createTab({ url: "" });
document.getElementById("btn-vertical-tabs").onclick = () => { state.settings.verticalTabs = !state.settings.verticalTabs; saveData(); applyThemeAndLang(); renderTabs(); };
document.getElementById("btn-vtab-exit").onclick = () => { state.settings.verticalTabs = false; saveData(); applyThemeAndLang(); renderTabs(); };
document.getElementById("btn-split-screen").onclick = () => toggleSplitScreen();
document.getElementById("btn-tabs-panel").onclick = () => openPanel("tabs");
document.getElementById("btn-restore-tab").onclick = restoreClosedTab;
document.getElementById("btn-back").onclick = () => getActiveTab()?.webview?.goBack();
document.getElementById("btn-forward").onclick = () => getActiveTab()?.webview?.goForward();
document.getElementById("btn-reload").onclick = () => getActiveTab()?.webview?.reload();
document.getElementById("btn-home").onclick = () => { const t = getActiveTab(); if (!t) return; readerOverlay.classList.add("hidden"); t.url = ""; applyWebviewVisibility(); updateToolbarForActiveTab(); persistSession(); };
document.getElementById("btn-find").onclick = openFindBar; document.getElementById("btn-find-close").onclick = closeFindBar;
document.getElementById("btn-find-prev").onclick = () => runFind(false, true); document.getElementById("btn-find-next").onclick = () => runFind(true, true);
findInput.addEventListener("input", () => runFind(true, false)); findInput.addEventListener("keydown", (e) => { if (e.key === "Enter") runFind(!e.shiftKey, true); if (e.key === "Escape") closeFindBar(); });
document.getElementById("btn-reader").onclick = openReaderMode; document.getElementById("btn-reader-close").onclick = () => readerOverlay.classList.add("hidden");
document.getElementById("btn-reader-theme").onclick = cycleReaderTheme;
document.getElementById("btn-reader-minus").onclick = () => { state.readerFontSize = Math.max(13, state.readerFontSize - 2); readerBody.style.fontSize = `${state.readerFontSize}px`; };
document.getElementById("btn-reader-plus").onclick = () => { state.readerFontSize = Math.min(30, state.readerFontSize + 2); readerBody.style.fontSize = `${state.readerFontSize}px`; };
document.getElementById("btn-pdf").onclick = saveActivePageAsPdf; document.getElementById("btn-print").onclick = printActivePage;
document.getElementById("btn-source").onclick = openViewSource; document.getElementById("btn-devtools").onclick = toggleDevTools;
document.getElementById("btn-fullscreen").onclick = () => window.aliApi.toggleFullscreen();
document.getElementById("btn-privacy").onclick = () => openPanel("privacy"); document.getElementById("btn-passwords").onclick = () => openPanel("passwords"); document.getElementById("btn-extensions").onclick = () => openPanel("extensions");
document.getElementById("btn-bookmark").onclick = () => { const t = getActiveTab(); if (!t?.url) return; const i = state.bookmarks.findIndex((b) => b.url === t.url); if (i >= 0) state.bookmarks.splice(i, 1); else state.bookmarks.unshift({ id: uid("bm"), title: t.title || t.url, url: t.url, folderId: state.currentBmFolderId }); saveData(); renderBookmarkBar(); updateToolbarForActiveTab(); if (state.activePanel === "bookmarks") renderPanel(); };
document.getElementById("btn-bookmarks").onclick = () => openPanel("bookmarks"); document.getElementById("btn-history").onclick = () => openPanel("history"); document.getElementById("btn-downloads").onclick = () => openPanel("downloads"); document.getElementById("btn-settings").onclick = () => openPanel("settings"); document.getElementById("btn-close-panel").onclick = closePanel;

importInput.addEventListener("change", (e) => { const f = e.target.files?.[0]; if (!f) return; const r = new FileReader(); r.onload = () => importBookmarksHtml(String(r.result || "")); r.readAsText(f, "utf-8"); importInput.value = ""; });
omnibox.addEventListener("input", renderOmniboxSuggestions); omnibox.addEventListener("focus", renderOmniboxSuggestions);
omnibox.addEventListener("blur", () => setTimeout(() => omniboxDropdown.classList.add("hidden"), 180));
omnibox.addEventListener("keydown", (e) => { if (e.key === "Enter") { navigateActiveTab(omnibox.value); omniboxDropdown.classList.add("hidden"); omnibox.blur(); } });
document.getElementById("ntp-search-form").addEventListener("submit", (e) => { e.preventDefault(); const i = document.getElementById("ntp-search-input"); navigateActiveTab(i.value); i.value = ""; });

window.addEventListener("keydown", (e) => {
  if (e.key === "F11") { e.preventDefault(); window.aliApi.toggleFullscreen(); }
  else if (e.key === "F12") { e.preventDefault(); toggleDevTools(); }
  else if (e.ctrlKey && e.key.toLowerCase() === "f") { e.preventDefault(); openFindBar(); }
  else if (e.ctrlKey && e.key.toLowerCase() === "p") { e.preventDefault(); printActivePage(); }
  else if (e.ctrlKey && e.key.toLowerCase() === "u") { e.preventDefault(); openViewSource(); }
  else if (e.ctrlKey && !e.shiftKey && e.key.toLowerCase() === "t") { e.preventDefault(); createTab({ url: "" }); }
  else if (e.ctrlKey && e.shiftKey && e.key.toLowerCase() === "t") { e.preventDefault(); restoreClosedTab(); }
  else if (e.ctrlKey && e.shiftKey && e.key.toLowerCase() === "n") { e.preventDefault(); createTab({ url: "", incognito: true }); }
  else if (e.ctrlKey && e.key.toLowerCase() === "w") { e.preventDefault(); if (state.activeTabId) closeTab(state.activeTabId); }
  else if (e.ctrlKey && e.key.toLowerCase() === "l") { e.preventDefault(); omnibox.focus(); omnibox.select(); }
  else if (e.ctrlKey && (e.key === "=" || e.key === "+")) { e.preventDefault(); adjustZoom(0.15); }
  else if (e.ctrlKey && e.key === "-") { e.preventDefault(); adjustZoom(-0.15); }
  else if (e.ctrlKey && e.key === "0") { e.preventDefault(); adjustZoom(0); }
});

if (window.aliApi) {
  window.aliApi.onDownloadProgress((info) => {
    const i = state.downloads.findIndex((d) => d.id === info.id);
    if (i >= 0) state.downloads[i] = info; else state.downloads.unshift(info);
    if (state.activePanel === "downloads") renderPanel();
  });
}

function restoreSessionOrInit() {
  const raw = localStorage.getItem(STORAGE_KEYS.session);
  if (raw) { try { const snap = JSON.parse(raw); if (Array.isArray(snap.tabs) && snap.tabs.length > 0) { snap.tabs.forEach((t) => createTab({ ...t, makeActive: false })); selectTab(snap.activeTabId || state.tabs[0].id); return; } } catch (_) {} }
  createTab({ url: "" });
}

applyThemeAndLang(); renderShortcuts(); renderBookmarkBar(); restoreSessionOrInit();
updateClockAndWeather(); setInterval(updateClockAndWeather, 30000); fetchWeather();
if (state.settings.proxy && window.aliApi) window.aliApi.setProxy(state.settings.proxy);
