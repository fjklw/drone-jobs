"use strict";
/* 드론·방산 채용 — 휴대폰 웹앱
 * 데이터: jobs.json (GitHub Actions 가 매일 갱신)
 * ☆·알림 조건: 이 폰(localStorage) + GitHub 저장소 prefs.json (알림 서버가 읽음) — 박람회 일정 앱과 같은 방식 */

const $ = s => document.querySelector(s);
const pad = n => String(n).padStart(2, "0");
const iso = x => `${x.getFullYear()}-${pad(x.getMonth() + 1)}-${pad(x.getDate())}`;
const TODAY = iso(new Date());
const WEEK = "일월화수목금토";
const PAGE = 60;                 // 한 번에 그리는 카드 수 (더 보기)

let DATA = { jobs: [], groups: [], roles: [], status: {}, updated: "" };
let ALL = new Map();
let ADVICE = {};                  // advice.json: 공고별 AI 준비 포인트 (없어도 됨)
const ADV_PARTS = [["must", "필수 스펙"], ["plus", "우대 사항"], ["pitch", "강조할 경험"],
  ["portfolio", "경력기술서·포트폴리오"], ["interview", "예상 면접 질문"], ["caution", "지원 전 확인"]];
const state = { view: "list", q: "", groups: new Set(), roles: new Set(), nw: false, junior: false, shown: PAGE };

const d = s => { const [y, m, dd] = s.split("-").map(Number); return new Date(y, m - 1, dd); };
const days = (a, b) => Math.round((d(b) - d(a)) / 86400000);
const md = s => { const x = d(s); return `${x.getMonth() + 1}.${x.getDate()}(${WEEK[x.getDay()]})`; };
const esc = s => String(s ?? "").replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));
const timeStr = () => { const x = new Date(); return `${pad(x.getHours())}:${pad(x.getMinutes())}`; };
const left = j => j.end ? days(TODAY, j.end) : null;
const isJunior = j => /신입|경력무관|무관|인턴/.test(j.career || "");

/* ================= ☆·알림 조건 저장 ================= */
const LS = { prefs: "jobs.prefs", dirty: "jobs.dirty", token: "jobs.token", repo: "jobs.repo" };
let prefs = loadLocal();
let sync = { msg: "", cls: "" };

function loadLocal() {
  try {
    const p = JSON.parse(localStorage.getItem(LS.prefs));
    if (p && typeof p === "object") return { starred: p.starred || {}, groups: p.groups || [], roles: p.roles || [], words: p.words || [] };
  } catch { /* 손상된 값은 무시 */ }
  return { starred: {}, groups: [], roles: [], words: [] };
}
const saveLocal = () => localStorage.setItem(LS.prefs, JSON.stringify(prefs));
const token = () => localStorage.getItem(LS.token) || "";
function guessRepo() {   // https://<owner>.github.io/<repo>/
  const h = location.hostname;
  if (!h.endsWith(".github.io")) return "";
  const seg = location.pathname.split("/").filter(Boolean)[0];
  return `${h.split(".")[0]}/${seg || h}`;
}
const repo = () => localStorage.getItem(LS.repo) || guessRepo();
const connected = () => !!(token() && repo());

const b64enc = s => { let t = ""; for (const x of new TextEncoder().encode(s)) t += String.fromCharCode(x); return btoa(t); };
const b64dec = s => new TextDecoder().decode(Uint8Array.from(atob(s.replace(/\s/g, "")), c => c.charCodeAt(0)));
const httpMsg = st => ({ 401: "토큰이 틀렸거나 만료됨", 403: "토큰 권한 부족 (Contents 읽기·쓰기 필요)",
                         404: "저장소를 찾을 수 없음 (이름·토큰 권한 확인)" }[st] || `GitHub 오류 ${st}`);

function gh(method, body) {
  return fetch(`https://api.github.com/repos/${repo()}/contents/prefs.json`, {
    method, cache: "no-store", body: body && JSON.stringify(body),
    headers: { Authorization: `Bearer ${token()}`, Accept: "application/vnd.github+json",
               "X-GitHub-Api-Version": "2022-11-28", ...(body ? { "Content-Type": "application/json" } : {}) },
  });
}
function setSync(msg, cls = "") { sync = { msg, cls }; renderBanner(); }

async function pull() {
  if (!connected()) return;
  try {
    const r = await gh("GET");
    if (r.ok && !localStorage.getItem(LS.dirty)) {
      const p = JSON.parse(b64dec((await r.json()).content));
      prefs = { starred: p.starred || {}, groups: p.groups || [], roles: p.roles || [], words: p.words || [] };
      saveLocal();
    } else if (!r.ok && r.status !== 404) throw new Error(httpMsg(r.status));
    if (localStorage.getItem(LS.dirty) || r.status === 404) await push();
    else setSync("연결됨", "ok");
  } catch (e) { setSync(`불러오기 실패: ${e.message}`, "err"); }
  renderAll();
}

let pushTimer = null, pushing = false;
function markDirty() {
  saveLocal();
  localStorage.setItem(LS.dirty, "1");
  if (!connected()) { renderBanner(); return; }
  clearTimeout(pushTimer);
  pushTimer = setTimeout(push, 1000);
}
async function push() {
  if (!connected()) return;
  if (pushing) { clearTimeout(pushTimer); pushTimer = setTimeout(push, 800); return; }
  pushing = true;
  setSync("저장 중…");
  try {
    for (let attempt = 0; attempt < 3; attempt++) {
      const g = await gh("GET");
      if (!g.ok && g.status !== 404) throw new Error(httpMsg(g.status));
      const sha = g.ok ? (await g.json()).sha : undefined;
      localStorage.removeItem(LS.dirty);
      const content = b64enc(JSON.stringify(prefs, null, 1) + "\n");
      const r = await gh("PUT", { message: "앱: ☆·알림 조건 변경", content, ...(sha ? { sha } : {}) });
      if (r.ok) { setSync(`저장됨 ${timeStr()}`, "ok"); return; }
      localStorage.setItem(LS.dirty, "1");
      if (r.status !== 409 && r.status !== 422) throw new Error(httpMsg(r.status));
    }
    throw new Error("저장 충돌, 잠시 후 다시 시도하세요");
  } catch (e) {
    localStorage.setItem(LS.dirty, "1");
    setSync(`저장 실패: ${e.message}`, "err");
  } finally { pushing = false; }
}

const snap = j => ({ title: j.title, company: j.company, end: j.end || "", endText: j.endText || "", url: j.url || "" });
function toggleStar(key) {
  if (prefs.starred[key]) delete prefs.starred[key];
  else { const j = ALL.get(key); if (!j) return; prefs.starred[key] = snap(j); }
  markDirty();
  renderStats(); render();
}

/* ================= 화면 ================= */
function filtered() {
  const q = state.q.trim().toLowerCase();
  return DATA.jobs.filter(j =>
    (!state.groups.size || j.groups.some(g => state.groups.has(g))) &&
    (!state.roles.size || j.roles.some(r => state.roles.has(r))) &&
    (!state.nw || j.isNew) && (!state.junior || isJunior(j)) &&
    (!q || `${j.title} ${j.company} ${j.location} ${j.career} ${j.empType} ${j.groups.join(" ")} ${j.roles.join(" ")}`
      .toLowerCase().includes(q)));
}

function deadlineBadge(j) {
  const n = left(j);
  if (n === null) return `<span class="badge">${esc(j.endText || "상시")}</span>`;
  if (n < 0) return `<span class="badge">마감</span>`;
  if (n === 0) return `<span class="badge hot">오늘 마감</span>`;
  return `<span class="badge ${n <= 3 ? "hot" : n <= 7 ? "soon" : ""}">D-${n}</span>`;
}

function advice(j) {
  const a = ADVICE[j.key];
  if (!a) return "";
  if (a.note) return `<div class="adv note">${esc(a.note)}</div>`;
  const parts = ADV_PARTS.filter(([k]) => (a[k] || []).length)
    .map(([k, t]) => `<b>${t}</b><ul>${a[k].map(x => `<li>${esc(x)}</li>`).join("")}</ul>`).join("");
  return `<details class="adv"><summary>준비 포인트 (AI)</summary><p>${esc(a.summary)}</p>${parts}
    <small>AI가 공고를 요약한 것이라 틀릴 수 있습니다 · ${esc(a.date)}</small></details>`;
}

function card(j) {
  const key = j.key, starred = !!prefs.starred[key];
  const past = j.end && j.end < TODAY, gone = !ALL.has(key);
  const meta = [j.location, j.career, j.edu, j.empType, j.end ? `~${md(j.end)}` : ""].filter(Boolean).map(esc).join(" · ");
  const alt = (j.alt || []).map(a => `<a class="alt" href="${esc(a.url)}" target="_blank" rel="noopener">${esc(a.source)}</a>`).join("");
  const tags = (j.groups || []).map(g => `<span class="tag g">${esc(g)}</span>`).join("") +
               (j.roles || []).filter(r => r !== "기타").map(r => `<span class="tag">${esc(r)}</span>`).join("");
  return `<div class="job${gone ? " gone" : ""}${past ? " past" : ""}">
    <div>
      <div class="co">${esc(j.company)}</div>
      <div class="ti"><a href="${esc(j.url)}" target="_blank" rel="noopener">${esc(j.title)}</a></div>
      <div class="meta">${meta}${meta ? " · " : ""}${esc(j.source || "")}${alt}</div>
      ${tags ? `<div class="tags">${tags}</div>` : ""}
      ${advice(j)}
    </div>
    <div class="badges">${gone ? '<span class="badge soon">목록에서 사라짐</span>' : ""}${j.isNew ? '<span class="badge new">신규</span>' : ""}${deadlineBadge(j)}</div>
    <button class="star" data-k="${esc(key)}" aria-pressed="${starred}" aria-label="${starred ? "관심 해제" : "관심 등록"}">${starred ? "★" : "☆"}</button>
  </div>`;
}

function more(n) {
  return n > state.shown ? `<button class="more" data-more="1">${n - state.shown}건 더 보기</button>` : "";
}

function renderList(rows) {
  if (!rows.length) return `<div class="empty">조건에 맞는 공고가 없습니다.</div>`;
  const s = [...rows].sort((a, b) => (b.isNew - a.isNew) || (b.posted || "").localeCompare(a.posted || ""));
  return s.slice(0, state.shown).map(card).join("") + more(s.length);
}

function renderEnd(rows) {
  if (!rows.length) return `<div class="empty">조건에 맞는 공고가 없습니다.</div>`;
  const dated = rows.filter(j => j.end).sort((a, b) => a.end.localeCompare(b.end));
  const open = rows.filter(j => !j.end);
  const sec = [["이번 주 마감", j => left(j) <= 7], ["2주 안에 마감", j => left(j) <= 14], ["그 뒤 마감", () => true]];
  let html = "", used = new Set(), count = 0;
  for (const [title, f] of sec) {
    const part = dated.filter(j => !used.has(j.key) && f(j));
    part.forEach(j => used.add(j.key));
    if (!part.length) continue;
    html += `<h2 class="sec"><b>${title}</b>${part.length}건</h2>`;
    for (const j of part) { if (count++ < state.shown) html += card(j); }
  }
  if (open.length) {
    html += `<h2 class="sec"><b>상시·채용 시 마감</b>${open.length}건</h2>`;
    for (const j of open) { if (count++ < state.shown) html += card(j); }
  }
  return html + more(rows.length);
}

function renderGrp(rows) {
  if (!rows.length) return `<div class="empty">조건에 맞는 공고가 없습니다.</div>`;
  const groups = state.groups.size ? DATA.groups.filter(g => state.groups.has(g)) : DATA.groups;
  return groups.map(g => {
    const js = rows.filter(j => j.groups.includes(g)).sort((a, b) => (b.posted || "").localeCompare(a.posted || ""));
    if (!js.length) return "";
    const nw = js.filter(j => j.isNew).length;
    return `<details class="grpsec"><summary><b>${esc(g)}</b><span>${js.length}건${nw ? ` · 신규 ${nw}` : ""}</span></summary>
      ${js.map(card).join("")}</details>`;
  }).join("");
}

function renderStar() {
  const items = Object.entries(prefs.starred)
    .map(([key, s]) => ({ groups: [], roles: [], ...s, ...(ALL.get(key) || {}), key }))
    .sort((a, b) => (a.end || "9999").localeCompare(b.end || "9999"));
  if (!items.length) return `<div class="empty">아직 ☆ 표시한 공고가 없습니다.<br>목록에서 ☆을 누르면 여기에 모이고, 마감 3일 전에 알림이 옵니다.</div>`;
  return items.map(card).join("");
}

function render() {
  const rows = state.view === "star" ? null : filtered();
  $("#main").innerHTML = state.view === "star" ? renderStar()
    : state.view === "end" ? renderEnd(rows) : state.view === "grp" ? renderGrp(rows) : renderList(rows);
}

function renderStats() {
  const items = [
    [DATA.jobs.length, "전체 공고", "list"],
    [DATA.jobs.filter(j => j.isNew).length, "오늘 신규", "new"],
    [DATA.jobs.filter(j => left(j) !== null && left(j) <= 7).length, "7일 안 마감", "end"],
    [Object.keys(prefs.starred).length, "★ 관심", "star"],
  ];
  $("#stats").innerHTML = items.map(([n, l, a]) => `<button class="stat" data-go="${a}"><b>${n}</b><span>${l}</span></button>`).join("");
}

function chips(el, names, counts, set) {
  el.innerHTML = names.filter(c => counts[c]).map(c =>
    `<button class="chip sm" data-c="${esc(c)}" aria-pressed="${set.has(c)}">${esc(c)}<span class="n">${counts[c]}</span></button>`).join("");
  el.querySelectorAll(".chip").forEach(b => b.onclick = () => {
    const c = b.dataset.c;
    set.has(c) ? set.delete(c) : set.add(c);
    b.setAttribute("aria-pressed", set.has(c));
    state.shown = PAGE; render();
  });
}
const countBy = f => { const c = {}; DATA.jobs.forEach(j => f(j).forEach(t => c[t] = (c[t] || 0) + 1)); return c; };

function renderBanner() {
  const n = Object.keys(prefs.starred).length;
  let html = "";
  if (!connected() && n) {
    html = `<div class="banner"><span>☆이 이 폰에만 저장돼 있어 <b>마감 알림이 오지 않습니다.</b></span><button data-act="settings">알림 설정</button></div>`;
  } else if (connected() && sync.cls === "err") {
    html = `<div class="banner"><span>${esc(sync.msg)}</span><button data-act="retry">다시 시도</button></div>`;
  }
  $("#banner").innerHTML = html;
  $("#settingsWarn").hidden = !(n && !connected()) && sync.cls !== "err";
  const m = $("#syncMsg");
  if (m) { m.textContent = connected() ? sync.msg : "연결 안 됨"; m.className = `sync ${sync.cls}`; }
}
function renderAll() { renderStats(); renderBanner(); render(); }

/* ================= 이벤트 ================= */
$("#main").addEventListener("click", ev => {
  const st = ev.target.closest(".star");
  if (st) { toggleStar(st.dataset.k); return; }
  if (ev.target.closest("[data-more]")) { state.shown += PAGE * 2; render(); }
});
$("#stats").addEventListener("click", ev => {
  const b = ev.target.closest("[data-go]");
  if (!b) return;
  const go = b.dataset.go;
  if (go === "new") { state.nw = true; $("#onlyNew").setAttribute("aria-pressed", true); setView("list"); }
  else setView(go);
  render();
});
$("#banner").addEventListener("click", ev => {
  const b = ev.target.closest("[data-act]");
  if (!b) return;
  if (b.dataset.act === "settings") openSettings(); else push();
});

const VIEWS = [["#vList", "list"], ["#vEnd", "end"], ["#vGrp", "grp"], ["#vStar", "star"]];
function setView(view) {
  state.view = view; state.shown = PAGE;
  for (const [i, v] of VIEWS) $(i).setAttribute("aria-pressed", v === view);
  history.replaceState(null, "", "#" + view);
}
for (const [id, view] of VIEWS) $(id).onclick = () => { setView(view); render(); };
$("#q").oninput = e => { state.q = e.target.value; state.shown = PAGE; if (state.view === "star") setView("list"); render(); };
for (const [id, key] of [["#onlyNew", "nw"], ["#onlyJunior", "junior"]]) {
  $(id).onclick = ev => { state[key] = !state[key]; state.shown = PAGE; ev.currentTarget.setAttribute("aria-pressed", state[key]); render(); };
}
$("#toggleFilt").onclick = ev => {
  const open = $("#controls").classList.toggle("expanded");
  ev.currentTarget.setAttribute("aria-pressed", open);
};

/* ---------- 설정 창 ---------- */
const dlg = $("#settings");
function checks(el, names, counts, chosen) {
  el.innerHTML = names.filter(c => c !== "기타").map(c =>
    `<label><input type="checkbox" value="${esc(c)}" ${chosen.includes(c) ? "checked" : ""}>${esc(c)}<span class="n">${counts[c] || 0}</span></label>`).join("");
}
function openSettings() {
  checks($("#grpChecks"), DATA.groups, countBy(j => j.groups), prefs.groups);
  checks($("#roleChecks"), DATA.roles, countBy(j => j.roles), prefs.roles);
  $("#words").value = prefs.words.join(", ");
  $("#repo").value = repo();
  $("#token").value = token();
  renderBanner();
  dlg.showModal();
}
$("#openSettings").onclick = openSettings;
$("#settingsForm").addEventListener("submit", ev => {
  if (ev.submitter?.value !== "save") return;
  const picked = el => [...el.querySelectorAll("input:checked")].map(i => i.value);
  const next = { groups: picked($("#grpChecks")), roles: picked($("#roleChecks")),
                 words: $("#words").value.split(",").map(s => s.trim()).filter(Boolean) };
  const changed = ["groups", "roles", "words"].some(k => next[k].join("|") !== prefs[k].join("|"));
  const r = $("#repo").value.trim().replace(/^https?:\/\/github\.com\//, "").replace(/\/+$/, "");
  const t = $("#token").value.trim();
  const connChanged = r !== repo() || t !== token();
  r && r !== guessRepo() ? localStorage.setItem(LS.repo, r) : localStorage.removeItem(LS.repo);
  t ? localStorage.setItem(LS.token, t) : localStorage.removeItem(LS.token);
  if (changed) { Object.assign(prefs, next); markDirty(); }
  if (connChanged) pull();
  renderAll();
});

/* ================= 시작 ================= */
async function start() {
  try {
    const r = await fetch("jobs.json", { cache: "no-cache" });
    if (!r.ok) throw new Error(r.status);
    const data = await r.json();
    data.jobs.forEach(j => ALL.set(j.key, j));
    DATA = { ...data, jobs: data.jobs.filter(j => !j.end || j.end >= TODAY) };
  } catch (e) {
    $("#meta").textContent = "공고 데이터를 불러오지 못했습니다. 인터넷 연결을 확인하세요.";
    return;
  }
  $("#meta").textContent = `마지막 갱신 ${DATA.updated} · 드론·방산·항공우주·국방 연구기관`;
  $("#status").innerHTML = Object.entries(DATA.status).map(([k, v]) => `<li>${esc(k)}: ${esc(v)}</li>`).join("");
  const initView = location.hash.slice(1);
  setView(VIEWS.some(([, v]) => v === initView) ? initView : "list");
  chips($("#groups"), DATA.groups, countBy(j => j.groups), state.groups);
  chips($("#roles"), DATA.roles, countBy(j => j.roles), state.roles);
  renderAll();
  pull();
  fetch("advice.json", { cache: "no-cache" }).then(r => r.ok ? r.json() : {})
    .then(a => { ADVICE = a || {}; renderAll(); }).catch(() => {});
}
start();

if ("serviceWorker" in navigator) navigator.serviceWorker.register("sw.js").catch(() => {});
