// Haushalts-App als Web-App (PWA) fürs iPhone: Einkaufsliste gegen dieselbe Supabase-Datenbank wie die Android-App.
// Zugriffsregeln (RLS) liegen in der Datenbank; der Schlüssel unten ist öffentlich.
import { createClient } from 'https://cdn.jsdelivr.net/npm/@supabase/supabase-js@2/+esm';
import { parseQuickAdd, formatQty } from './quickadd.js';

const SUPABASE_URL = 'https://iunurbwyekxpcekstzxx.supabase.co';
const SUPABASE_KEY = 'sb_publishable__s8y3WTZHJ166jLVBz19tQ_eo56eED6';
const sb = createClient(SUPABASE_URL, SUPABASE_KEY);

// ---------------- Texte ----------------

const TEXT = {
  de: {
    appName: 'Haushalts-App',
    login: 'Anmelden', register: 'Konto erstellen', email: 'E-Mail', password: 'Passwort',
    toRegister: 'Neu hier? Konto erstellen', toLogin: 'Schon ein Konto? Anmelden',
    setupTitle: 'Haushalt anlegen oder beitreten',
    create: 'Neuen Haushalt anlegen', householdName: 'Name des Haushalts', yourName: 'Dein Name im Haushalt',
    join: 'Mit Einladungscode beitreten', inviteCode: 'Einladungscode',
    addPlaceholder: 'z. B. 2 l Milch', add: 'Hinzufügen',
    emptyList: 'Die Liste ist leer.', done: 'Erledigt', clearDone: 'Erledigte entfernen',
    settings: 'Einstellungen', language: 'Sprache', members: 'Bewohner', noApp: 'ohne App', owner: 'Besitzer',
    telegram: 'Telegram', logout: 'Abmelden', back: 'Zurück', addHousehold: 'Weiteren Haushalt anlegen oder beitreten',
    copy: 'Kopieren', copied: 'Code kopiert', inviteHint: 'Mit diesem Code treten deine Mitbewohner bei.',
    src_bot: 'Bot', src_auto: 'automatisch', src_scan: 'Scan',
    loading: 'Lädt …', offline: 'Keine Verbindung zum Server', badLogin: 'E-Mail oder Passwort falsch',
    exists: 'Zu dieser E-Mail gibt es schon ein Konto', badCode: 'Ungültiger Einladungscode',
    pwShort: 'Das Passwort braucht mindestens 6 Zeichen', notAllowed: 'Nicht erlaubt', duplicate: 'Gibt es schon',
    confirmMail: 'Bitte bestätige zuerst deine E-Mail-Adresse.',
    autoAdded: '{n} fixe Artikel automatisch ergänzt', installHint: 'Tipp: In Safari auf Teilen tippen, dann „Zum Home-Bildschirm“.',
    footer: 'Studienprojekt Mobile Computing, HAW Landshut',
  },
  ar: {
    appName: 'تطبيق المنزل',
    login: 'تسجيل الدخول', register: 'إنشاء حساب', email: 'البريد الإلكتروني', password: 'كلمة المرور',
    toRegister: 'جديد هنا؟ أنشئ حسابًا', toLogin: 'لديك حساب؟ سجّل الدخول',
    setupTitle: 'أنشئ منزلًا أو انضم إلى منزل',
    create: 'إنشاء منزل جديد', householdName: 'اسم المنزل', yourName: 'اسمك في المنزل',
    join: 'الانضمام برمز الدعوة', inviteCode: 'رمز الدعوة',
    addPlaceholder: 'مثلًا: ٢ حليب', add: 'إضافة',
    emptyList: 'القائمة فارغة.', done: 'تم', clearDone: 'حذف ما تم',
    settings: 'الإعدادات', language: 'اللغة', members: 'السكان', noApp: 'بدون تطبيق', owner: 'المالك',
    telegram: 'تيليجرام', logout: 'تسجيل الخروج', back: 'رجوع', addHousehold: 'إنشاء منزل آخر أو الانضمام إليه',
    copy: 'نسخ', copied: 'تم نسخ الرمز', inviteHint: 'بهذا الرمز ينضم سكان المنزل.',
    src_bot: 'بوت', src_auto: 'تلقائي', src_scan: 'مسح',
    loading: 'جارٍ التحميل…', offline: 'لا يوجد اتصال بالخادم', badLogin: 'البريد الإلكتروني أو كلمة المرور غير صحيحة',
    exists: 'يوجد حساب بهذا البريد الإلكتروني', badCode: 'رمز الدعوة غير صالح',
    pwShort: 'كلمة المرور ٦ أحرف على الأقل', notAllowed: 'غير مسموح', duplicate: 'موجود بالفعل',
    confirmMail: 'يرجى تأكيد بريدك الإلكتروني أولًا.',
    autoAdded: 'تمت إضافة {n} من المواد الثابتة تلقائيًا', installHint: 'نصيحة: في سفاري اضغط «مشاركة» ثم «إضافة إلى الشاشة الرئيسية».',
    footer: 'مشروع دراسي – الحوسبة المتنقلة، جامعة لاندسهوت',
  },
};

const state = {
  lang: localStorage.getItem('lang') || ((navigator.language || '').startsWith('ar') ? 'ar' : 'de'),
  userId: null,
  households: [],
  hid: null,
  myMemberId: null,
  entries: [],
  showDone: false,
  authMode: 'login',
  view: 'loading',
};
if (!TEXT[state.lang]) state.lang = 'de';

let channel = null;
let reloadTimer = null;
const app = document.getElementById('app');

function t(key, vars = {}) {
  let s = TEXT[state.lang][key] ?? TEXT.de[key] ?? key;
  for (const [k, v] of Object.entries(vars)) s = s.replace(`{${k}}`, v);
  return s;
}

// ---------------- DOM-Helfer ----------------

function h(tag, props, ...children) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props || {})) {
    if (v == null || v === false) continue;
    if (k.startsWith('on') && typeof v === 'function') el.addEventListener(k.slice(2).toLowerCase(), v);
    else if (k === 'class') el.className = v;
    else if (k === 'text') el.textContent = v;
    else if (['value', 'checked', 'disabled', 'type', 'placeholder', 'required', 'autocomplete', 'inputMode', 'minLength', 'maxLength', 'name'].includes(k)) el[k] = v;
    else el.setAttribute(k, v === true ? '' : String(v));
  }
  for (const c of children.flat()) {
    if (c == null || c === false) continue;
    el.append(c instanceof Node ? c : String(c));
  }
  return el;
}

function toast(msg) {
  const el = h('div', { class: 'toast', role: 'status' }, msg);
  document.body.append(el);
  setTimeout(() => el.remove(), 3000);
}

function errMsg(e) {
  const raw = String(e?.message || e?.error_description || e || '');
  const m = raw.toLowerCase();
  if (m.includes('invalid login credentials')) return t('badLogin');
  if (m.includes('already registered') || m.includes('already been registered')) return t('exists');
  if (m.includes('invalid invite code')) return t('badCode');
  if (m.includes('password should be at least') || m.includes('weak password')) return t('pwShort');
  if (m.includes('email not confirmed')) return t('confirmMail');
  if (m.includes('not allowed')) return t('notAllowed');
  if (m.includes('duplicate key')) return t('duplicate');
  if (m.includes('failed to fetch') || m.includes('network') || m.includes('load failed')) return t('offline');
  return raw || t('offline');
}

/** Führt eine Supabase-Anfrage aus und wirft bei Fehlern. */
async function run(promise) {
  const { data, error } = await promise;
  if (error) throw error;
  return data;
}

function setLang(lang) {
  state.lang = lang;
  localStorage.setItem('lang', lang);
  document.documentElement.lang = lang;
  document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr';
  document.title = t('appName');
  if (state.userId) {
    // Sprache je Bewohner speichern, damit auch der Bot in ihr antwortet
    sb.from('members').update({ language: lang }).eq('user_id', state.userId).then(() => {});
  }
  show(state.view);
}

function langSwitch() {
  return h('div', { class: 'seg', role: 'group', 'aria-label': t('language') },
    h('button', { type: 'button', class: state.lang === 'de' ? 'on' : '', onclick: () => setLang('de') }, 'Deutsch'),
    h('button', { type: 'button', class: state.lang === 'ar' ? 'on' : '', lang: 'ar', onclick: () => setLang('ar') }, 'العربية'),
  );
}

function brand() {
  return h('header', { class: 'brand' },
    h('img', { src: 'icon.svg', alt: '', width: 48, height: 48 }),
    h('h1', {}, t('appName')),
  );
}

// ---------------- Ansichten ----------------

function show(view) {
  state.view = view;
  if (view === 'loading') app.replaceChildren(h('p', { class: 'center muted' }, t('loading')));
  if (view === 'auth') app.replaceChildren(authView());
  if (view === 'setup') app.replaceChildren(setupView());
  if (view === 'list') { app.replaceChildren(listView()); renderEntries(); }
  if (view === 'settings') app.replaceChildren(settingsView());
}

function authView() {
  const isLogin = state.authMode === 'login';
  const err = h('p', { class: 'error', role: 'alert' });
  const email = h('input', { type: 'email', required: true, autocomplete: 'email', placeholder: t('email'), 'aria-label': t('email') });
  const pw = h('input', { type: 'password', required: true, minLength: 6, autocomplete: isLogin ? 'current-password' : 'new-password', placeholder: t('password'), 'aria-label': t('password') });
  const btn = h('button', { type: 'submit', class: 'primary' }, isLogin ? t('login') : t('register'));
  const form = h('form', { class: 'card stack', onsubmit: async (ev) => {
    ev.preventDefault();
    err.textContent = '';
    btn.disabled = true;
    try {
      const creds = { email: email.value.trim(), password: pw.value };
      if (isLogin) {
        await run(sb.auth.signInWithPassword(creds));
      } else {
        const data = await run(sb.auth.signUp(creds));
        if (!data.session) err.textContent = t('confirmMail');
      }
    } catch (e) {
      err.textContent = errMsg(e);
    } finally {
      btn.disabled = false;
    }
  } }, email, pw, btn, err);
  return h('main', { class: 'stack' },
    brand(),
    langSwitch(),
    h('h2', {}, isLogin ? t('login') : t('register')),
    form,
    h('button', { type: 'button', class: 'link', onclick: () => { state.authMode = isLogin ? 'register' : 'login'; show('auth'); } },
      isLogin ? t('toRegister') : t('toLogin')),
    h('p', { class: 'muted small' }, t('installHint')),
  );
}

function setupView() {
  const back = state.households.length
    ? h('button', { type: 'button', class: 'link', onclick: () => show('list') }, '‹ ' + t('back'))
    : null;

  const cErr = h('p', { class: 'error', role: 'alert' });
  const cName = h('input', { required: true, maxLength: 60, placeholder: t('householdName'), 'aria-label': t('householdName') });
  const cMe = h('input', { required: true, maxLength: 40, placeholder: t('yourName'), 'aria-label': t('yourName') });
  const cBtn = h('button', { type: 'submit', class: 'primary' }, t('create'));
  const create = h('form', { class: 'card stack', onsubmit: async (ev) => {
    ev.preventDefault();
    cErr.textContent = '';
    cBtn.disabled = true;
    try {
      const hh = await run(sb.rpc('create_household', { p_name: cName.value.trim(), p_display_name: cMe.value.trim(), p_language: state.lang }));
      await loadHouseholds(hh.id);
    } catch (e) { cErr.textContent = errMsg(e); } finally { cBtn.disabled = false; }
  } }, h('h3', {}, t('create')), cName, cMe, cBtn, cErr);

  const jErr = h('p', { class: 'error', role: 'alert' });
  const jCode = h('input', { required: true, maxLength: 12, autocomplete: 'off', placeholder: t('inviteCode'), 'aria-label': t('inviteCode'), class: 'code' });
  const jMe = h('input', { required: true, maxLength: 40, placeholder: t('yourName'), 'aria-label': t('yourName') });
  const jBtn = h('button', { type: 'submit', class: 'primary' }, t('join'));
  const join = h('form', { class: 'card stack', onsubmit: async (ev) => {
    ev.preventDefault();
    jErr.textContent = '';
    jBtn.disabled = true;
    try {
      const hh = await run(sb.rpc('join_household', { p_code: jCode.value.trim().toUpperCase(), p_display_name: jMe.value.trim(), p_language: state.lang }));
      await loadHouseholds(hh.id);
    } catch (e) { jErr.textContent = errMsg(e); } finally { jBtn.disabled = false; }
  } }, h('h3', {}, t('join')), jCode, jMe, jBtn, jErr);

  return h('main', { class: 'stack' }, back, brand(), h('h2', {}, t('setupTitle')), create, join);
}

function topBar() {
  const current = state.households.find((x) => x.id === state.hid);
  const title = state.households.length > 1
    ? h('select', { class: 'hh', 'aria-label': t('householdName'), onchange: (ev) => openHousehold(ev.target.value) },
        state.households.map((x) => h('option', { value: x.id, selected: x.id === state.hid ? true : null }, x.name)))
    : h('h1', { class: 'hh' }, current?.name || t('appName'));
  return h('header', { class: 'top' }, title,
    h('button', { type: 'button', class: 'icon', 'aria-label': t('settings'), onclick: () => show('settings') }, '⚙'));
}

function listView() {
  const input = h('input', { id: 'add', autocomplete: 'off', enterkeyhint: 'done', placeholder: t('addPlaceholder'), 'aria-label': t('addPlaceholder') });
  const err = h('p', { id: 'listErr', class: 'error', role: 'alert' });
  const form = h('form', { class: 'add', onsubmit: async (ev) => {
    ev.preventDefault();
    const parsed = parseQuickAdd(input.value);
    if (!parsed) return;
    input.value = '';
    err.textContent = '';
    try {
      await run(sb.from('list_entries').insert({
        household_id: state.hid, name: parsed.name, qty: parsed.qty, unit: parsed.unit, source: 'app', added_by: state.myMemberId,
      }));
      await loadEntries();
    } catch (e) { err.textContent = errMsg(e); input.value = [parsed.qty !== 1 ? formatQty(parsed.qty) : '', parsed.unit || '', parsed.name].filter(Boolean).join(' '); }
  } }, input, h('button', { type: 'submit', class: 'primary' }, t('add')));
  return h('main', { class: 'stack' },
    topBar(),
    form,
    err,
    h('ul', { id: 'open', class: 'list' }),
    h('div', { id: 'doneBox' }),
    h('p', { class: 'muted small center' }, t('footer')),
  );
}

function entryRow(e) {
  const isDone = e.status === 'done';
  const amount = (Number(e.qty) !== 1 || e.unit) ? [formatQty(e.qty), e.unit].filter(Boolean).join(' ') : '';
  return h('li', { class: 'row' + (isDone ? ' done' : '') },
    h('button', { type: 'button', class: 'check', 'aria-pressed': isDone ? 'true' : 'false', 'aria-label': e.name, onclick: () => toggleEntry(e) }, isDone ? '✓' : ''),
    h('span', { class: 'name', onclick: () => toggleEntry(e) },
      e.name,
      amount ? h('span', { class: 'qty' }, amount) : null,
      e.source && e.source !== 'app' ? h('span', { class: 'badge' }, t('src_' + e.source)) : null,
    ),
    h('button', { type: 'button', class: 'del', 'aria-label': '×', onclick: () => deleteEntry(e) }, '×'),
  );
}

function renderEntries() {
  const openEl = document.getElementById('open');
  const doneBox = document.getElementById('doneBox');
  if (!openEl || !doneBox) return;
  const open = state.entries.filter((e) => e.status !== 'done');
  const done = state.entries.filter((e) => e.status === 'done')
    .sort((a, b) => String(b.done_at || '').localeCompare(String(a.done_at || '')));
  openEl.replaceChildren(...(open.length ? open.map(entryRow) : [h('li', { class: 'empty muted' }, t('emptyList'))]));
  if (!done.length) { doneBox.replaceChildren(); return; }
  doneBox.replaceChildren(
    h('button', { type: 'button', class: 'link', onclick: () => { state.showDone = !state.showDone; renderEntries(); } },
      (state.showDone ? '▾ ' : '▸ ') + `${t('done')} (${done.length})`),
    state.showDone ? h('ul', { class: 'list' }, done.map(entryRow)) : null,
    state.showDone ? h('button', { type: 'button', class: 'link danger', onclick: clearDone }, t('clearDone')) : null,
  );
}

function settingsView() {
  const current = state.households.find((x) => x.id === state.hid);
  const membersEl = h('ul', { class: 'list' }, h('li', { class: 'empty muted' }, t('loading')));
  run(sb.from('members').select('id,display_name,role,user_id,telegram_user_id,language').eq('household_id', state.hid).order('created_at'))
    .then((rows) => membersEl.replaceChildren(...rows.map((m) => h('li', { class: 'row' },
      h('span', { class: 'name' }, m.display_name,
        m.role === 'owner' ? h('span', { class: 'badge' }, t('owner')) : null,
        !m.user_id ? h('span', { class: 'badge' }, t('noApp')) : null,
        m.telegram_user_id ? h('span', { class: 'badge' }, t('telegram')) : null),
    ))))
    .catch((e) => membersEl.replaceChildren(h('li', { class: 'error' }, errMsg(e))));
  return h('main', { class: 'stack' },
    h('button', { type: 'button', class: 'link', onclick: () => show('list') }, '‹ ' + t('back')),
    h('h2', {}, t('settings')),
    h('section', { class: 'card stack' }, h('h3', {}, t('language')), langSwitch()),
    current ? h('section', { class: 'card stack' },
      h('h3', {}, current.name),
      h('div', { class: 'invite' },
        h('span', { class: 'code' }, current.invite_code),
        h('button', { type: 'button', onclick: async () => {
          try { await navigator.clipboard.writeText(current.invite_code); toast(t('copied')); } catch { /* kein Zugriff */ }
        } }, t('copy'))),
      h('p', { class: 'muted small' }, t('inviteHint')),
      h('h3', {}, t('members')),
      membersEl,
    ) : null,
    h('button', { type: 'button', onclick: () => show('setup') }, t('addHousehold')),
    h('button', { type: 'button', class: 'danger', onclick: () => sb.auth.signOut() }, t('logout')),
  );
}

// ---------------- Daten ----------------

async function loadHouseholds(preferId) {
  const rows = await run(sb.from('households').select('id,name,invite_code').order('name'));
  state.households = rows;
  if (!rows.length) { state.hid = null; show('setup'); return; }
  const saved = preferId || localStorage.getItem('hid');
  await openHousehold(rows.some((x) => x.id === saved) ? saved : rows[0].id);
}

async function openHousehold(hid) {
  state.hid = hid;
  state.entries = [];
  localStorage.setItem('hid', hid);
  show('list');
  try {
    const me = await run(sb.from('members').select('id').eq('household_id', hid).eq('user_id', state.userId).maybeSingle());
    state.myMemberId = me?.id || null;
    subscribe(hid);
    const added = await run(sb.rpc('refresh_auto_list', { p_household: hid }));
    if (added > 0) toast(t('autoAdded', { n: added }));
    await loadEntries();
  } catch (e) {
    const err = document.getElementById('listErr');
    if (err) err.textContent = errMsg(e);
  }
}

async function loadEntries() {
  if (!state.hid) return;
  const hid = state.hid;
  const rows = await run(sb.from('list_entries')
    .select('id,name,qty,unit,status,source,created_at,done_at')
    .eq('household_id', hid).order('created_at', { ascending: false }).limit(300));
  if (hid !== state.hid) return;
  state.entries = rows;
  renderEntries();
}

function scheduleReload() {
  clearTimeout(reloadTimer);
  reloadTimer = setTimeout(() => loadEntries().catch(() => {}), 150);
}

function subscribe(hid) {
  if (channel) sb.removeChannel(channel);
  // wie in der Android-App: Änderungen gefiltert nach Haushalt, Löschungen ungefiltert (Supabase filtert sie nicht)
  channel = sb.channel(`list-${hid}-${Date.now()}`)
    .on('postgres_changes', { event: '*', schema: 'public', table: 'list_entries', filter: `household_id=eq.${hid}` }, scheduleReload)
    .on('postgres_changes', { event: 'DELETE', schema: 'public', table: 'list_entries' }, scheduleReload)
    .subscribe();
}

async function toggleEntry(e) {
  const done = e.status !== 'done';
  e.status = done ? 'done' : 'open';
  e.done_at = done ? new Date().toISOString() : null;
  renderEntries();
  try {
    await run(sb.from('list_entries').update(done ? { status: 'done', done_by: state.myMemberId } : { status: 'open' }).eq('id', e.id));
  } catch (err) { toast(errMsg(err)); }
  scheduleReload();
}

async function deleteEntry(e) {
  state.entries = state.entries.filter((x) => x.id !== e.id);
  renderEntries();
  try { await run(sb.from('list_entries').delete().eq('id', e.id)); } catch (err) { toast(errMsg(err)); }
  scheduleReload();
}

async function clearDone() {
  state.entries = state.entries.filter((x) => x.status !== 'done');
  renderEntries();
  try { await run(sb.from('list_entries').delete().eq('household_id', state.hid).eq('status', 'done')); } catch (err) { toast(errMsg(err)); }
  scheduleReload();
}

// ---------------- Start ----------------

async function onSession(session) {
  const uid = session?.user?.id || null;
  if (uid === state.userId && state.view !== 'loading' && state.view !== 'auth') return; // nur Token erneuert
  state.userId = uid;
  if (!uid) {
    if (channel) { sb.removeChannel(channel); channel = null; }
    state.households = []; state.hid = null; state.entries = [];
    show('auth');
    return;
  }
  show('loading');
  try { await loadHouseholds(); } catch (e) { app.replaceChildren(h('p', { class: 'error center' }, errMsg(e))); }
}

document.addEventListener('visibilitychange', () => {
  // iOS trennt WebSockets im Hintergrund: beim Zurückkommen neu abonnieren und neu laden
  if (document.visibilityState === 'visible' && state.view === 'list' && state.hid) {
    subscribe(state.hid);
    scheduleReload();
  }
});

setLang(state.lang);
show('loading');
sb.auth.onAuthStateChange((_event, session) => {
  setTimeout(() => onSession(session), 0); // laut supabase-js keine weiteren Aufrufe direkt im Callback
});

if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js');
