// Open in Photoshop — หน้าต่างเมื่อกดไอคอนส่วนเสริม
import { t, CHANGELOG } from './i18n.js';

const $ = (id) => document.getElementById(id);
const VERSION = chrome.runtime.getManifest().version;
const SITE = 'https://arak99.github.io/kumremote/photoshop/';
let S = { lang: 'th', theme: 'auto', drag: true, scope: 'all', byDate: true, folder: '' };
let host = null, defaultFolder = '', recent = [], exists = {}, updateAvail = null;
const send = (m) => chrome.runtime.sendMessage(m);
const L = (k, v) => t(S.lang, k, v);

const ICON = {
  open: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 4h6v6"/><path d="M20 4l-9 9"/><path d="M19 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1h5"/></svg>',
  folder: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/></svg>'
};

async function load() {
  const st = await chrome.storage.local.get({ lang: '', theme: 'auto', drag: true, scope: 'all', byDate: true, folder: '', recent: [], updateAvail: null });
  if (!st.lang) st.lang = (chrome.i18n.getUILanguage() || '').toLowerCase().startsWith('th') ? 'th' : 'en';
  S = st; recent = st.recent || []; updateAvail = st.updateAvail;
}

function applyTheme() {
  const dark = S.theme === 'dark' || (S.theme === 'auto' && matchMedia('(prefers-color-scheme: dark)').matches);
  document.documentElement.dataset.theme = dark ? 'dark' : 'light';
}

// เปลี่ยนข้อความในที่เดิม (ไม่สร้างหน้าใหม่ → ไม่กระพริบ ไม่เด้งขึ้นบน)
function texts() {
  // จำว่าส่วนไหนอยู่บนสุดของจอ แล้วให้อยู่ตรงเดิมหลังเปลี่ยนข้อความ
  const secs = [...document.querySelectorAll('body > section, body > footer')];
  const anchor = secs.find((el) => el.getBoundingClientRect().bottom > 0);
  const before = anchor ? anchor.getBoundingClientRect().top : 0;
  texts2();
  if (anchor && scrollY > 0) window.scrollBy(0, anchor.getBoundingClientRect().top - before);
}
function texts2() {
  document.documentElement.lang = S.lang;
  for (const el of document.querySelectorAll('[data-i]')) el.textContent = L(el.dataset.i);
  $('ver').textContent = L('p_tag');
  $('bLang').textContent = L('p_langBtn');
  $('fVer').textContent = L('p_version', { v: VERSION }) + (host && host.ok ? ' · ' + L('p_hostVer', { v: host.version }) : '');
  for (const b of $('sTheme').children) b.classList.toggle('on', b.dataset.v === S.theme);
  for (const b of $('sLang').children) b.classList.toggle('on', b.dataset.v === S.lang);
  for (const b of $('sScope').children) { b.classList.toggle('on', b.dataset.v === S.scope); b.disabled = S.drag === false; }
  $('sDrag').checked = S.drag !== false;
  $('sByDate').checked = S.byDate !== false;
  const f = S.folder || defaultFolder || 'Downloads\\รูปต้นฉบับจากเว็บ';
  $('sFolder').textContent = f; $('sFolder').title = f;
  $('bReset').classList.toggle('hide', !S.folder);
  $('recentHint').textContent = recent.length ? (S.lang === 'en' ? 'double-click = open in Photoshop' : 'ดับเบิลคลิก = เปิดใน Photoshop') : '';
  status(); updBox(); renderRecent();
  if (!$('log').classList.contains('hide')) renderLog();
}

function status() {
  const box = $('status'), b = $('stBtn');
  box.className = 'card st';
  b.classList.add('hide'); b.onclick = null;
  if (!host) { box.classList.add('busy'); $('stH').textContent = L('p_checking'); $('stD').textContent = ''; return; }
  if (!host.ok) {
    box.classList.add('bad');
    $('stH').textContent = L('p_noHost'); $('stD').textContent = L('p_noHostD'); $('stD').title = L('p_noHostD');
    b.textContent = L('p_getHost'); b.classList.remove('hide'); b.onclick = () => chrome.tabs.create({ url: SITE });
    return;
  }
  if (host.version && host.version !== VERSION && newer(VERSION, host.version)) {
    box.classList.add('warn');
    $('stH').textContent = L('p_hostOld', { v: host.version }); $('stD').textContent = L('p_hostOldD');
    b.textContent = L('p_updateNow', { v: VERSION }); b.classList.remove('hide'); b.onclick = () => doUpdate(null);
    return;
  }
  if (!host.ps || !host.ps.found) { box.classList.add('warn'); $('stH').textContent = L('p_noPs'); $('stD').textContent = L('p_noPsD'); return; }
  box.classList.add('ok');
  $('stH').textContent = L('p_ready');
  $('stD').textContent = L('p_readyD', { ps: host.ps.name || 'Photoshop' }); $('stD').title = host.ps.path || '';
}
function newer(a, b) {
  const x = String(a).split('.').map(Number), y = String(b).split('.').map(Number);
  for (let i = 0; i < Math.max(x.length, y.length); i++) if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) > (y[i] || 0);
  return false;
}

function updBox() {
  const has = updateAvail && newer(updateAvail.version, VERSION);
  $('upd').classList.toggle('hide', !has);
  if (!has) return;
  $('updH').textContent = L('p_newVer', { v: updateAvail.version });
  const notes = updateAvail.notes && (updateAvail.notes[S.lang] || updateAvail.notes.en) || '';
  $('updD').textContent = notes; $('updD').title = notes;
  $('updBtn').textContent = L('p_updateNow', { v: updateAvail.version });
  $('updBtn').disabled = !(host && host.ok);
  $('updBtn').onclick = () => doUpdate(updateAvail);
}

async function doUpdate(info) {
  $('checkMsg').textContent = L('p_updating');
  for (const b of [$('updBtn'), $('stBtn')]) b.disabled = true;
  const r = await send({ type: 'update', info });
  if (!r || !r.ok) { $('checkMsg').textContent = L('p_updateFail', { why: (r && (r.message || r.error)) || '?' }); for (const b of [$('updBtn'), $('stBtn')]) b.disabled = false; }
}

function ago(ts) {
  const m = Math.floor((Date.now() - ts) / 60000);
  if (m < 1) return L('ago_now'); if (m < 60) return L('ago_m', { n: m });
  const h = Math.floor(m / 60); if (h < 24) return L('ago_h', { n: h });
  return L('ago_d', { n: Math.floor(h / 24) });
}
function human(n) { return n >= 1048576 ? (n / 1048576).toFixed(1) + ' MB' : Math.max(1, Math.round(n / 1024)) + ' KB'; }
const esc = (s) => String(s || '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

function renderRecent() {
  const box = $('recent');
  if (!recent.length) { box.innerHTML = `<div class="empty">${esc(L('p_recentEmpty'))}</div>`; return; }
  const top = box.scrollTop;
  box.innerHTML = recent.map((r, i) => {
    const name = r.name || (r.path || '').split(/[\\/]/).pop();
    const gone = !!r.path && exists[r.path] === false;
    const noFile = !r.path;
    const how = r.target === 'web' ? '→ ' + L('to_web') : r.target ? '→ ' + r.target : (r.how === 'drag' ? L('how_drag') : L('how_menu'));
    const meta = gone ? L('p_missing') : [r.w ? `${r.w}×${r.h}` : '', r.size ? human(r.size) : '', how, ago(r.time)].filter(Boolean).join(' · ');
    return `<div class="it${gone ? ' gone' : ''}${i === 0 && Date.now() - r.time < 120000 ? ' new' : ''}" data-i="${i}" title="${esc(r.path)}">
      ${r.thumb ? `<img src="${esc(r.thumb)}" alt="">` : '<span class="ph"></span>'}
      <div class="m"><div class="n">${esc(name)}</div><div class="s">${esc(meta)}</div></div>
      <button class="ib" data-a="open" title="${esc(L('p_openAgain'))}" ${gone || noFile ? 'disabled' : ''}>${ICON.open}</button>
      <button class="ib" data-a="show" title="${esc(L('p_showFile'))}" ${gone || noFile ? 'disabled' : ''}>${ICON.folder}</button>
    </div>`;
  }).join('');
  box.scrollTop = top;
}
$('recent').addEventListener('click', (e) => {
  const b = e.target.closest('button[data-a]'); if (!b) return;
  const r = recent[+b.closest('.it').dataset.i]; if (!r) return;
  if (b.dataset.a === 'open') send({ type: 'openAgain', path: r.path }).then(afterOpen);
  else send({ type: 'reveal', path: r.path }).then(afterOpen);
});
$('recent').addEventListener('dblclick', (e) => {
  const it = e.target.closest('.it'); if (!it || e.target.closest('button')) return;
  const r = recent[+it.dataset.i]; if (r && r.path) send({ type: 'openAgain', path: r.path }).then(afterOpen);
});
function afterOpen(r) { if (r && r.error === 'missing') refreshExists(); }

async function refreshExists() {
  if (!recent.length || !(host && host.ok)) return;
  const r = await send({ type: 'exists', paths: recent.map((x) => x.path).filter(Boolean) });
  if (r && r.exists) { exists = r.exists; renderRecent(); }
}

function renderLog() {
  $('log').innerHTML = CHANGELOG.map((c) => `<b>v${esc(c.v)} · ${esc(c.date)}</b><ul>${(c[S.lang] || c.en).map((x) => `<li>${esc(x)}</li>`).join('')}</ul>`).join('');
}

async function set(k, v) { S[k] = v; await chrome.storage.local.set({ [k]: v }); }

// ---------- ปุ่ม ----------
$('bLang').onclick = async () => { await set('lang', S.lang === 'en' ? 'th' : 'en'); texts(); };
for (const b of $('sLang').children) b.onclick = async () => { await set('lang', b.dataset.v); texts(); };
for (const b of $('sTheme').children) b.onclick = async () => { await set('theme', b.dataset.v); applyTheme(); texts(); };
$('sDrag').onchange = async (e) => { await set('drag', e.target.checked); texts(); };
for (const b of $('sScope').children) b.onclick = async () => { await set('scope', b.dataset.v); texts(); };
$('sByDate').onchange = (e) => set('byDate', e.target.checked);
$('bPick').onclick = async () => { const r = await send({ type: 'pickFolder' }); if (r && r.ok && r.path) { S.folder = r.path; texts(); } };
$('bOpenF').onclick = () => send({ type: 'openFolder' });
$('bReset').onclick = async () => { await set('folder', ''); texts(); };
$('bHelp').onclick = () => chrome.tabs.create({ url: SITE });
$('bLog').onclick = () => { const l = $('log'); l.classList.toggle('hide'); if (!l.classList.contains('hide')) renderLog(); };
$('bUn').onclick = () => $('unBox').classList.toggle('hide');
$('bUnNo').onclick = () => $('unBox').classList.add('hide');
$('bUnYes').onclick = () => send({ type: 'uninstall' });
$('bCheck').onclick = async () => {
  $('checkMsg').textContent = L('p_checking2');
  const r = await send({ type: 'checkUpdate' });
  if (!r || !r.ok) { $('checkMsg').textContent = L('p_checkFail'); return; }
  updateAvail = r.avail;
  $('checkMsg').textContent = r.avail ? L('p_newVer', { v: r.avail.version }) : L('p_latest');
  updBox();
};
addEventListener('keydown', (e) => {
  if (e.key === 'Escape') window.close();
  if (e.key === 'F5') { e.preventDefault(); refresh(); }
});
matchMedia('(prefers-color-scheme: dark)').addEventListener('change', applyTheme);
chrome.storage.onChanged.addListener((c) => {
  if (c.recent) { recent = c.recent.newValue || []; renderRecent(); $('recentHint').textContent = recent.length ? (S.lang === 'en' ? 'double-click = open in Photoshop' : 'ดับเบิลคลิก = เปิดใน Photoshop') : ''; }
  if (c.updateAvail) { updateAvail = c.updateAvail.newValue; updBox(); }
});

async function refresh() {
  host = await send({ type: 'status' });
  if (host && host.ok) defaultFolder = host.defaultFolder || '';
  texts();
  refreshExists();
}

(async () => {
  await load();
  applyTheme();
  texts();
  refresh();
})();
