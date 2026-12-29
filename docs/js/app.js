(() => {
  'use strict';

  const SUPABASE_URL = 'https://hkxiqznelunsjmruvexe.supabase.co';
  const SUPABASE_KEY = 'sb_publishable_DcTEA7TZGkTEhYeeFgyBCA_ciquHzrb';

  const ALLOWED_ROLES = new Set(['manager', 'distributor', 'accountant', 'warehouse']);
  const ALLOWED_SALE_STATUSES = new Set(['paid', 'partial', 'pending', 'completed']);
  const ALLOWED_MOVEMENT_TYPES = new Set(['addition', 'withdrawal', 'in', 'out', 'adjustment']);
  const MAX_FINANCIAL = 1_000_000_000;
  const MAX_QUANTITY = 1_000_000;
  const SESSION_STORAGE_KEY = 'maealdawas_pwa_session_v1';

  const PAGES_BY_ROLE = {
    manager: [
      'الرئيسية', 'المنتجات', 'المبيعات', 'البقالات', 'الموزعين',
      'التحصيلات', 'العهدة', 'المصروفات', 'التقارير', 'المخزون',
      'الفروع', 'الموظفون', 'سجل التدقيق'
    ],
    distributor: ['الرئيسية', 'المبيعات', 'البقالات', 'التحصيلات', 'العهدة'],
    accountant: ['الرئيسية', 'المبيعات', 'البقالات', 'التحصيلات', 'العهدة', 'المصروفات', 'التقارير'],
    warehouse: ['الرئيسية', 'المنتجات', 'المخزون', 'العهدة']
  };

  const ROLE_TITLES = {
    manager: 'مركز تحكم المدير',
    distributor: 'لوحة الموزع',
    accountant: 'لوحة المحاسب',
    warehouse: 'إدارة المستودع'
  };

  const state = {
    session: null, // { access_token, refresh_token, expires_at, user: { id, email } }
    role: '',
    selectedPage: 'الرئيسية',
    isRegister: false,
    isSyncing: false
  };

  // Register Service Worker
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('./sw.js', { scope: './' }).catch(() => {});
  }

  // ===== Validation & Sanitization Utilities =====
  function generateUuid() {
    if (window.crypto && typeof window.crypto.randomUUID === 'function') {
      return window.crypto.randomUUID();
    }
    const bytes = new Uint8Array(16);
    window.crypto.getRandomValues(bytes);
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
    return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
  }

  function isValidUuid(value) {
    return typeof value === 'string' &&
      /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value.trim());
  }

  function isValidEmail(email) {
    const clean = String(email || '').trim();
    return clean.length >= 5 && clean.length <= 254 &&
      /^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/.test(clean);
  }

  function sanitizeText(value, maxLen = 200) {
    const cleaned = String(value == null ? '' : value).replace(/\u0000/g, '').trim();
    return cleaned.length > maxLen ? cleaned.slice(0, maxLen) : cleaned;
  }

  function parseFinite(raw) {
    if (raw === '' || raw === null || raw === undefined) return null;
    const num = Number(String(raw).trim());
    return Number.isFinite(num) ? num : null;
  }

  function parsePositiveFinite(raw, max = MAX_FINANCIAL) {
    const num = parseFinite(raw);
    return num !== null && num > 0 && num <= max ? num : null;
  }

  function parseNonNegativeFinite(raw, max = MAX_FINANCIAL) {
    const num = parseFinite(raw);
    return num !== null && num >= 0 && num <= max ? num : null;
  }

  function normalizePaymentMethod(val) {
    switch (String(val || '').trim().toLowerCase()) {
      case 'نقدي':
      case 'نقد':
      case 'cash':
        return 'cash';
      case 'تحويل':
      case 'تحويل بنكي':
      case 'حوالة':
      case 'transfer':
        return 'transfer';
      case 'محفظة':
      case 'محفظة جيب':
      case 'wallet':
        return 'wallet';
      case 'آجل':
      case 'اجل':
      case 'credit':
        return 'credit';
      default:
        return 'cash';
    }
  }

  function toIsoTimestamp(raw) {
    if (typeof raw === 'number' && Number.isFinite(raw) && raw > 0) {
      return new Date(raw).toISOString();
    }
    if (typeof raw === 'string' && raw.trim()) {
      const parsed = Date.parse(raw.trim());
      if (Number.isFinite(parsed)) {
        return new Date(parsed).toISOString();
      }
    }
    return new Date().toISOString();
  }

  function sanitizeError(err, fallback = 'تعذر إكمال العملية، يرجى المحاولة لاحقاً.') {
    if (err && err.isAccountAccess) {
      return err.message || fallback;
    }
    const msg = String((err && err.message) || '').toLowerCase();
    if (msg.includes('failed to fetch') || msg.includes('network') || msg.includes('offline')) {
      return 'تعذر الاتصال بالخادم. تحقق من اتصال الإنترنت.';
    }
    if (msg.includes('invalid login credentials') || msg.includes('invalid_grant')) {
      return 'البريد الإلكتروني أو كلمة المرور غير صحيحة.';
    }
    if (msg.includes('email not confirmed')) {
      return 'يرجى تأكيد البريد الإلكتروني أولاً.';
    }
    if (msg.includes('jwt') || msg.includes('401') || msg.includes('unauthorized')) {
      return 'انتهت الجلسة أو ليس لديك صلاحية. يرجى تسجيل الدخول مجدداً.';
    }
    if (msg.includes('403') || msg.includes('row-level security') || msg.includes('permission denied')) {
      return 'ليست لديك صلاحية لتنفيذ هذه العملية.';
    }
    if (msg.includes('429') || msg.includes('rate limit')) {
      return 'تم تجاوز عدد المحاولات المسموح بها. يرجى الانتظار قليلاً.';
    }
    return fallback;
  }

  function el(tag, attrs, children) {
    const node = document.createElement(tag);
    if (attrs) {
      Object.entries(attrs).forEach(([k, v]) => {
        if (k === 'className') node.className = v;
        else if (k === 'textContent') node.textContent = v;
        else if (k.startsWith('on') && typeof v === 'function') {
          node.addEventListener(k.slice(2).toLowerCase(), v);
        } else if (v !== null && v !== undefined) {
          node.setAttribute(k, String(v));
        }
      });
    }
    if (Array.isArray(children)) {
      children.forEach((child) => {
        if (child === null || child === undefined) return;
        if (typeof child === 'string') node.appendChild(document.createTextNode(child));
        else node.appendChild(child);
      });
    }
    return node;
  }

  // ===== Isolated Local Store (per-user namespace) =====
  const store = {
    scopedKey(key) {
      const userId = state.session && state.session.user && state.session.user.id;
      if (!userId) return null;
      const safeUser = String(userId).replace(/[^A-Za-z0-9_-]/g, '_');
      const safeKey = String(key).replace(/[^A-Za-z0-9_-]/g, '_');
      return `maealdawas_u_${safeUser}__${safeKey}`;
    },
    getRecords(key) {
      const k = this.scopedKey(key);
      if (!k) return [];
      try {
        const raw = localStorage.getItem(k);
        if (!raw) return [];
        const parsed = JSON.parse(raw);
        return Array.isArray(parsed) ? parsed : [];
      } catch (_) {
        return [];
      }
    },
    saveData(key, records) {
      const k = this.scopedKey(key);
      if (!k || !Array.isArray(records)) return false;
      try {
        localStorage.setItem(k, JSON.stringify(records));
        return true;
      } catch (_) {
        return false;
      }
    },
    saveRecord(key, record) {
      const list = this.getRecords(key);
      list.push(record);
      return this.saveData(key, list);
    }
  };

  function recordAudit(action, details, userOverride) {
    const userLabel = userOverride || state.role ||
      (state.session && state.session.user && state.session.user.id) || 'غير معروف';
    return store.saveRecord('audit_logs', {
      id: generateUuid(),
      action: sanitizeText(action, 100),
      details: sanitizeText(details, 1000),
      user: sanitizeText(userLabel, 100),
      createdAt: Date.now()
    });
  }

  // ===== Supabase REST + Auth Client =====
  function saveSession(session) {
    state.session = session;
    try {
      if (session) localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(session));
      else localStorage.removeItem(SESSION_STORAGE_KEY);
    } catch (_) {}
  }

  function loadSession() {
    try {
      const raw = localStorage.getItem(SESSION_STORAGE_KEY);
      if (!raw) return null;
      const parsed = JSON.parse(raw);
      if (!parsed || !parsed.access_token || !parsed.user || !parsed.user.id) return null;
      return parsed;
    } catch (_) {
      return null;
    }
  }

  async function refreshSessionIfNeeded() {
    if (!state.session) throw new Error('401 Unauthorized');
    const nowSec = Math.floor(Date.now() / 1000);
    if (!state.session.expires_at || state.session.expires_at - nowSec > 60) {
      return state.session;
    }
    if (!state.session.refresh_token) {
      throw new Error('401 Unauthorized');
    }
    const res = await fetch(`${SUPABASE_URL}/auth/v1/token?grant_type=refresh_token`, {
      method: 'POST',
      headers: {
        apikey: SUPABASE_KEY,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({ refresh_token: state.session.refresh_token })
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data.access_token) {
      throw new Error(data.error_description || data.msg || '401 Unauthorized');
    }
    const updated = {
      access_token: data.access_token,
      refresh_token: data.refresh_token || state.session.refresh_token,
      expires_at: Math.floor(Date.now() / 1000) + Number(data.expires_in || 3600),
      user: data.user || state.session.user
    };
    saveSession(updated);
    return updated;
  }

  async function signInWithPassword(email, password) {
    const res = await fetch(`${SUPABASE_URL}/auth/v1/token?grant_type=password`, {
      method: 'POST',
      headers: {
        apikey: SUPABASE_KEY,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({ email, password })
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data.access_token || !data.user) {
      throw new Error(data.error_description || data.msg || 'Invalid login credentials');
    }
    const session = {
      access_token: data.access_token,
      refresh_token: data.refresh_token,
      expires_at: Math.floor(Date.now() / 1000) + Number(data.expires_in || 3600),
      user: data.user
    };
    saveSession(session);
    return session;
  }

  async function signUpWithEmail(email, password) {
    const res = await fetch(`${SUPABASE_URL}/auth/v1/signup`, {
      method: 'POST',
      headers: {
        apikey: SUPABASE_KEY,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({ email, password })
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(data.error_description || data.msg || 'Sign up failed');
    }
    return data;
  }

  async function safeSignOut() {
    const token = state.session && state.session.access_token;
    if (token && navigator.onLine) {
      try {
        await fetch(`${SUPABASE_URL}/auth/v1/logout`, {
          method: 'POST',
          headers: {
            apikey: SUPABASE_KEY,
            Authorization: `Bearer ${token}`
          }
        });
      } catch (_) {}
    }
    saveSession(null);
    state.role = '';
    state.selectedPage = 'الرئيسية';
  }

  async function requireActiveRole(allowedRoles = ALLOWED_ROLES) {
    const session = await refreshSessionIfNeeded();
    const userId = session.user.id;
    const url = `${SUPABASE_URL}/rest/v1/profiles?id=eq.${encodeURIComponent(userId)}&select=id,role,status`;
    const res = await fetch(url, {
      headers: {
        apikey: SUPABASE_KEY,
        Authorization: `Bearer ${session.access_token}`,
        Accept: 'application/json'
      }
    });
    if (!res.ok) {
      const errData = await res.json().catch(() => ({}));
      throw new Error(errData.message || `HTTP ${res.status}`);
    }
    const rows = await res.json();
    const profile = Array.isArray(rows) ? rows[0] : null;
    if (!profile) {
      const err = new Error('تعذر العثور على ملف المستخدم.');
      err.isAccountAccess = true;
      throw err;
    }
    if (profile.status !== 'active') {
      const err = new Error('حسابك غير مفعل.');
      err.isAccountAccess = true;
      throw err;
    }
    if (!ALLOWED_ROLES.has(profile.role)) {
      const err = new Error('صلاحية الحساب غير صحيحة.');
      err.isAccountAccess = true;
      throw err;
    }
    if (!allowedRoles.has(profile.role)) {
      const err = new Error('ليست لديك صلاحية لتنفيذ هذه العملية.');
      err.isAccountAccess = true;
      throw err;
    }
    return { userId, role: profile.role, accessToken: session.access_token };
  }

  async function upsertTable(table, payload, accessToken) {
    const res = await fetch(`${SUPABASE_URL}/rest/v1/${encodeURIComponent(table)}`, {
      method: 'POST',
      headers: {
        apikey: SUPABASE_KEY,
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': 'application/json',
        Prefer: 'resolution=merge-duplicates,return=minimal'
      },
      body: JSON.stringify(payload)
    });
    if (!res.ok) {
      const errData = await res.json().catch(() => ({}));
      throw new Error(errData.message || `HTTP ${res.status}`);
    }
  }

  // ===== Sync Engines (matching Android app rules) =====
  async function syncLocalSales() {
    try {
      const { userId, accessToken } = await requireActiveRole(new Set(['manager', 'distributor']));
      const sales = store.getRecords('sales');
      const items = store.getRecords('sale_items');
      let syncedCount = 0;
      let saveWarning = false;

      for (const sale of sales) {
        if (!sale || sale.synced === true) continue;
        const saleId = sale.id;
        const invoiceNumber = sanitizeText(sale.invoice_number, 64);
        if (!isValidUuid(saleId) || !invoiceNumber) continue;
        if (sale.distributor_id !== userId) continue;

        const totalAmount = Number(sale.total_amount);
        const paidAmount = Number(sale.paid_amount);
        if (
          !Number.isFinite(totalAmount) || totalAmount <= 0 || totalAmount > MAX_FINANCIAL ||
          !Number.isFinite(paidAmount) || paidAmount < 0 || paidAmount > totalAmount
        ) {
          continue;
        }
        const remainingAmount = Math.max(0, totalAmount - paidAmount);
        const rawStatus = String(sale.status || 'completed').trim().toLowerCase();
        const status = ALLOWED_SALE_STATUSES.has(rawStatus)
          ? rawStatus
          : (remainingAmount === 0 ? 'paid' : 'partial');

        const invoiceItems = [];
        const matchedItems = [];
        for (const item of items) {
          if (!item || item.sale_id !== saleId || !isValidUuid(item.id)) continue;
          const qty = Number(item.quantity);
          const unitPrice = Number(item.unit_price);
          const totalPrice = Number(item.total_price);
          if (
            !Number.isFinite(qty) || qty <= 0 || qty > MAX_QUANTITY ||
            !Number.isFinite(unitPrice) || unitPrice < 0 ||
            !Number.isFinite(totalPrice) || totalPrice < 0 || totalPrice > MAX_FINANCIAL
          ) {
            continue;
          }
          const itemPayload = {
            id: item.id,
            sale_id: saleId,
            product_name: sanitizeText(item.product_name || 'منتج'),
            quantity: qty,
            unit_price: unitPrice,
            total_price: totalPrice
          };
          if (isValidUuid(item.product_id)) itemPayload.product_id = item.product_id;
          invoiceItems.push(itemPayload);
          matchedItems.push(item);
        }

        const salePayload = {
          id: saleId,
          invoice_number: invoiceNumber,
          distributor_id: userId,
          user_id: userId,
          total_amount: totalAmount,
          paid_amount: paidAmount,
          remaining_amount: remainingAmount,
          payment_method: normalizePaymentMethod(sale.payment_method || 'cash'),
          status,
          notes: sanitizeText(sale.notes || '', 1000),
          created_at: toIsoTimestamp(sale.created_at)
        };
        if (isValidUuid(sale.customer_id)) salePayload.customer_id = sale.customer_id;

        await upsertTable('sales', salePayload, accessToken);
        if (invoiceItems.length > 0) {
          await upsertTable('sale_items', invoiceItems, accessToken);
        }

        sale.synced = true;
        matchedItems.forEach((m) => { m.synced = true; });
        if (!store.saveData('sales', sales) || !store.saveData('sale_items', items)) {
          saveWarning = true;
        }
        syncedCount++;
      }

      if (saveWarning) return { success: false, message: 'تم رفع البيانات، لكن تعذر حفظ حالة المزامنة محلياً' };
      if (syncedCount === 0) return { success: true, message: 'لا توجد فواتير جديدة صالحة للمزامنة' };
      return { success: true, message: `تمت مزامنة ${syncedCount} فاتورة بنجاح` };
    } catch (e) {
      return { success: false, message: sanitizeError(e, 'فشلت مزامنة الفواتير.') };
    }
  }

  async function syncLocalProducts() {
    try {
      const { accessToken } = await requireActiveRole(new Set(['manager']));
      const products = store.getRecords('products');
      const payloads = [];
      for (const p of products) {
        if (!p || !isValidUuid(p.id)) continue;
        const name = sanitizeText(p.name);
        if (!name) continue;
        const wholesale = Number(p.wholesale_price);
        const retail = Number(p.retail_price);
        const stock = Number(p.stock_quantity ?? p.stock);
        const rawMin = Number(p.min_price ?? 0);
        const minPrice = Number.isFinite(rawMin) && rawMin >= 0 ? rawMin : 0;
        if (
          !Number.isFinite(wholesale) || wholesale < 0 || wholesale > MAX_FINANCIAL ||
          !Number.isFinite(retail) || retail < 0 || retail > MAX_FINANCIAL ||
          !Number.isFinite(stock) || stock < 0 || stock > MAX_QUANTITY ||
          minPrice > wholesale || minPrice > retail
        ) {
          continue;
        }
        payloads.push({
          id: p.id,
          name,
          size: sanitizeText(p.size || '', 50),
          unit: sanitizeText(p.unit || 'عبوة', 50),
          wholesale_price: wholesale,
          retail_price: retail,
          min_price: minPrice,
          stock_quantity: stock,
          is_active: p.is_active !== false
        });
      }
      if (payloads.length === 0) {
        return { success: true, message: 'لا توجد منتجات صالحة للمزامنة' };
      }
      await upsertTable('products', payloads, accessToken);
      return { success: true, message: `تمت مزامنة ${payloads.length} منتجات بنجاح` };
    } catch (e) {
      return { success: false, message: sanitizeError(e, 'فشلت مزامنة المنتجات.') };
    }
  }

  async function syncLocalInventory() {
    try {
      const { userId, accessToken } = await requireActiveRole(new Set(['manager', 'warehouse']));
      const records = store.getRecords('inventory_movements');
      const payloads = [];
      const syncedItems = [];

      for (const r of records) {
        if (!r || r.synced === true) continue;
        if (!isValidUuid(r.id) || !isValidUuid(r.product_id)) continue;
        const movementType = String(r.movement_type || '').trim().toLowerCase();
        if (!ALLOWED_MOVEMENT_TYPES.has(movementType)) continue;
        if (r.created_by !== userId) continue;
        const qty = Number(r.quantity);
        if (!Number.isFinite(qty) || qty <= 0 || qty > MAX_QUANTITY) continue;

        payloads.push({
          id: r.id,
          product_id: r.product_id,
          quantity: qty,
          movement_type: movementType,
          notes: sanitizeText(r.notes || '', 1000),
          created_by: userId,
          created_at: toIsoTimestamp(r.created_at)
        });
        syncedItems.push(r);
      }

      if (payloads.length === 0) {
        return { success: true, message: 'لا توجد حركات مخزون جديدة صالحة للمزامنة' };
      }
      await upsertTable('inventory_movements', payloads, accessToken);
      syncedItems.forEach((m) => { m.synced = true; });
      if (!store.saveData('inventory_movements', records)) {
        return { success: false, message: 'تم الرفع لكن تعذر حفظ حالة المزامنة محلياً' };
      }
      return { success: true, message: `تمت مزامنة ${payloads.length} حركة مخزون` };
    } catch (e) {
      return { success: false, message: sanitizeError(e, 'فشلت مزامنة المخزون.') };
    }
  }

  // ===== UI Elements & Views =====
  const authView = document.getElementById('auth-view');
  const appView = document.getElementById('app-view');
  const authForm = document.getElementById('auth-form');
  const authEmail = document.getElementById('auth-email');
  const authPassword = document.getElementById('auth-password');
  const togglePassBtn = document.getElementById('toggle-password-btn');
  const authSubmitBtn = document.getElementById('auth-submit-btn');
  const authSwitchBtn = document.getElementById('auth-switch-btn');
  const authModeTitle = document.getElementById('auth-mode-title');
  const authMessage = document.getElementById('auth-message');

  const headerRole = document.getElementById('header-role');
  const networkPill = document.getElementById('network-pill');
  const logoutBtn = document.getElementById('logout-btn');
  const headerSync = document.getElementById('header-sync');
  const syncBanner = document.getElementById('sync-banner');
  const navTabsInner = document.getElementById('nav-tabs-inner');
  const appContent = document.getElementById('app-content');

  function updateNetworkIndicator() {
    if (!networkPill) return;
    if (navigator.onLine) {
      networkPill.textContent = 'متصل بالإنترنت';
      networkPill.classList.remove('offline');
    } else {
      networkPill.textContent = 'أوفلاين — الحفظ محلي';
      networkPill.classList.add('offline');
    }
  }

  window.addEventListener('online', updateNetworkIndicator);
  window.addEventListener('offline', updateNetworkIndicator);

  function showAuthMessage(text, tone = 'error') {
    authMessage.textContent = text;
    authMessage.className = `notice-box ${tone}`;
  }

  function clearAuthMessage() {
    authMessage.textContent = '';
    authMessage.className = 'notice-box hidden';
  }

  function setAuthMode(isReg) {
    state.isRegister = isReg;
    authPassword.value = '';
    authPassword.type = 'password';
    togglePassBtn.textContent = 'إظهار';
    authModeTitle.textContent = isReg ? 'إنشاء حساب موزع جديد' : 'تسجيل الدخول';
    authSubmitBtn.textContent = isReg ? 'إنشاء حساب موزع' : 'دخول';
    authSwitchBtn.textContent = isReg ? 'لدي حساب بالفعل' : 'إنشاء حساب موزع جديد';
    clearAuthMessage();
  }

  togglePassBtn.addEventListener('click', () => {
    const isHidden = authPassword.type === 'password';
    authPassword.type = isHidden ? 'text' : 'password';
    togglePassBtn.textContent = isHidden ? 'إخفاء' : 'إظهار';
  });

  authSwitchBtn.addEventListener('click', () => {
    setAuthMode(!state.isRegister);
  });

  authForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    const cleanEmail = authEmail.value.trim();
    const pwd = authPassword.value;

    if (!isValidEmail(cleanEmail)) {
      showAuthMessage('أدخل بريداً إلكترونياً صحيحاً.');
      return;
    }

    const minLen = state.isRegister ? 8 : 6;
    if (!pwd || pwd.length < minLen) {
      showAuthMessage(
        state.isRegister
          ? 'كلمة المرور للحساب الجديد يجب ألا تقل عن 8 أحرف.'
          : 'كلمة المرور يجب ألا تقل عن 6 أحرف.'
      );
      return;
    }

    authSubmitBtn.disabled = true;
    authSwitchBtn.disabled = true;
    authSubmitBtn.textContent = 'يرجى الانتظار...';
    clearAuthMessage();

    try {
      if (state.isRegister) {
        await signUpWithEmail(cleanEmail, pwd);
        authPassword.value = '';
        await safeSignOut();
        showAuthMessage(
          'تم إرسال طلب التسجيل. إذا كان البريد صالحاً سيصلك تأكيد لإكمال تفعيل الحساب.',
          'success'
        );
      } else {
        await signInWithPassword(cleanEmail, pwd);
        const { role } = await requireActiveRole();
        authPassword.value = '';
        state.role = role;
        saveSession({ ...state.session, verifiedRole: role });
        state.selectedPage = 'الرئيسية';
        recordAudit('تسجيل دخول (ويب)', `دخول ناجح بصلاحية ${role}`, role);
        renderAuthenticatedShell();
      }
    } catch (err) {
      await safeSignOut();
      showAuthMessage(
        sanitizeError(
          err,
          state.isRegister
            ? 'تعذر إنشاء الحساب. تحقق من البيانات والاتصال.'
            : 'تعذر تسجيل الدخول. تحقق من البيانات والاتصال.'
        ),
        'error'
      );
    } finally {
      authSubmitBtn.disabled = false;
      authSwitchBtn.disabled = false;
      authSubmitBtn.textContent = state.isRegister ? 'إنشاء حساب موزع' : 'دخول';
    }
  });

  logoutBtn.addEventListener('click', async () => {
    logoutBtn.disabled = true;
    recordAudit('تسجيل خروج (ويب)', 'خروج المستخدم من التطبيق', state.role);
    await safeSignOut();
    logoutBtn.disabled = false;
    showLoginScreen();
  });

  function showLoginScreen() {
    appView.classList.add('hidden');
    authView.classList.remove('hidden');
    setAuthMode(false);
  }

  function showSyncBanner(text) {
    if (!text) {
      syncBanner.classList.add('hidden');
      syncBanner.textContent = '';
    } else {
      syncBanner.textContent = text;
      syncBanner.classList.remove('hidden');
    }
  }

  async function runSyncAction(label, fn, auditName) {
    if (state.isSyncing) return;
    state.isSyncing = true;
    renderHeaderSync();
    showSyncBanner(`جاري ${label}...`);
    try {
      const res = await fn();
      showSyncBanner(res.message);
      recordAudit(auditName, res.message, state.role);
    } catch (err) {
      showSyncBanner(sanitizeError(err, `فشلت ${label}.`));
    } finally {
      state.isSyncing = false;
      renderHeaderSync();
      renderPageContent();
    }
  }

  function renderHeaderSync() {
    headerSync.replaceChildren();
    const role = state.role;

    if (role === 'manager' || role === 'distributor') {
      headerSync.appendChild(
        el('button', {
          type: 'button',
          className: 'btn-header',
          disabled: state.isSyncing ? 'disabled' : null,
          textContent: 'مزامنة فواتير المبيعات',
          onClick: () => runSyncAction('مزامنة فواتير المبيعات', syncLocalSales, 'مزامنة المبيعات')
        })
      );
    }

    if (role === 'manager') {
      headerSync.appendChild(
        el('button', {
          type: 'button',
          className: 'btn-header',
          disabled: state.isSyncing ? 'disabled' : null,
          textContent: 'مزامنة المنتجات',
          onClick: () => runSyncAction('مزامنة المنتجات', syncLocalProducts, 'مزامنة المنتجات')
        })
      );
    }

    if (role === 'manager' || role === 'warehouse') {
      headerSync.appendChild(
        el('button', {
          type: 'button',
          className: 'btn-header',
          disabled: state.isSyncing ? 'disabled' : null,
          textContent: 'مزامنة المخزون',
          onClick: () => runSyncAction('مزامنة المخزون', syncLocalInventory, 'مزامنة المخزون')
        })
      );
    }
  }

  function renderNavTabs() {
    const pages = PAGES_BY_ROLE[state.role] || [];
    if (!pages.includes(state.selectedPage)) {
      state.selectedPage = pages[0] || 'الرئيسية';
    }
    navTabsInner.replaceChildren();
    pages.forEach((page) => {
      const btn = el('button', {
        type: 'button',
        className: `nav-tab ${state.selectedPage === page ? 'active' : ''}`,
        textContent: page,
        onClick: () => {
          state.selectedPage = page;
          renderNavTabs();
          renderPageContent();
        }
      });
      navTabsInner.appendChild(btn);
    });
  }

  function renderAuthenticatedShell() {
    if (!ALLOWED_ROLES.has(state.role) || !state.session) {
      showLoginScreen();
      return;
    }
    authView.classList.add('hidden');
    appView.classList.remove('hidden');
    headerRole.textContent = ROLE_TITLES[state.role] || 'النظام';
    updateNetworkIndicator();
    renderHeaderSync();
    renderNavTabs();
    renderPageContent();
  }

  // ===== Individual Screen Renderers (XSS-Safe via DOM textContent) =====
  function renderDashboard(container) {
    const pages = PAGES_BY_ROLE[state.role] || [];
    const sales = store.getRecords('sales');
    const pendingSales = sales.filter((s) => s && !s.synced).length;
    const movements = store.getRecords('inventory_movements');
    const pendingMovements = movements.filter((m) => m && !m.synced).length;

    container.appendChild(el('h2', { className: 'section-title', textContent: 'لوحة التحكم' }));
    container.appendChild(
      el('div', { className: 'item-card' }, [
        el('h4', { textContent: `مرحباً بك في ${ROLE_TITLES[state.role] || 'النظام'}` }),
        el('p', { textContent: 'مياه الدواس لإدارة التوزيع والحسابات (نسخة الويب المتصلة والمحلية)' })
      ])
    );

    const kpis = el('div', { className: 'kpi-grid mt-12' }, [
      el('div', { className: 'kpi-card' }, [
        el('div', { className: 'kpi-label', textContent: 'إجمالي الفواتير المحلية' }),
        el('div', { className: 'kpi-value tabular', textContent: String(sales.length) })
      ]),
      el('div', { className: 'kpi-card' }, [
        el('div', { className: 'kpi-label', textContent: 'فواتير بانتظار المزامنة' }),
        el('div', { className: 'kpi-value tabular', textContent: String(pendingSales) })
      ]),
      el('div', { className: 'kpi-card' }, [
        el('div', { className: 'kpi-label', textContent: 'حركات مخزون بانتظار المزامنة' }),
        el('div', { className: 'kpi-value tabular', textContent: String(pendingMovements) })
      ])
    ]);
    container.appendChild(kpis);

    const shortcuts = el('div', { className: 'form-stack' });
    pages.slice(1).forEach((page) => {
      shortcuts.appendChild(
        el('button', {
          type: 'button',
          className: 'btn btn-outline',
          textContent: page,
          onClick: () => {
            state.selectedPage = page;
            renderNavTabs();
            renderPageContent();
          }
        })
      );
    });
    container.appendChild(shortcuts);
  }

  function renderProducts(container) {
    let selectedSize = '20 لتر';
    const sizes = ['20 لتر', '5 لتر', '2 لتر', '1.5 لتر', '1 لتر'];

    container.appendChild(el('h2', { className: 'section-title', textContent: 'إدارة المنتجات' }));

    const nameIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const wholesaleIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0' });
    const retailIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0' });
    const minIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0' });
    const stockIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0' });
    const msgBox = el('div', { className: 'notice-box hidden' });
    const chipsWrap = el('div', { className: 'chip-row' });
    const listWrap = el('div', { className: 'list-stack' });

    function renderChips() {
      chipsWrap.replaceChildren();
      sizes.forEach((sz) => {
        chipsWrap.appendChild(
          el('button', {
            type: 'button',
            className: `chip ${selectedSize === sz ? 'selected' : ''}`,
            textContent: sz,
            onClick: () => { selectedSize = sz; renderChips(); }
          })
        );
      });
    }

    function renderList() {
      listWrap.replaceChildren();
      const items = store.getRecords('products');
      if (items.length === 0) {
        listWrap.appendChild(el('p', { textContent: 'لا توجد منتجات مسجلة بعد.' }));
        return;
      }
      items.forEach((p) => {
        listWrap.appendChild(
          el('div', { className: 'item-card' }, [
            el('h4', { textContent: sanitizeText(p.name) }),
            el('p', { textContent: `الحجم: ${sanitizeText(p.size)}` }),
            el('p', { className: 'tabular', textContent: `الجملة: ${Number(p.wholesale_price || 0)} ريال` }),
            el('p', { className: 'tabular', textContent: `التجزئة: ${Number(p.retail_price || 0)} ريال` }),
            el('p', { className: 'tabular', textContent: `المخزون: ${Number(p.stock_quantity ?? p.stock ?? 0)}` })
          ])
        );
      });
    }

    const form = el('div', { className: 'card form-stack' }, [
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اسم المنتج' }), nameIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'حجم العبوة' }), chipsWrap]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'سعر الجملة' }), wholesaleIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'سعر التجزئة' }), retailIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'الحد الأدنى للسعر (اختياري)' }), minIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'الكمية المتوفرة' }), stockIn]),
      el('button', {
        type: 'button',
        className: 'btn btn-primary',
        textContent: 'إضافة المنتج',
        onClick: () => {
          const cleanName = sanitizeText(nameIn.value);
          const w = parseNonNegativeFinite(wholesaleIn.value);
          const r = parseNonNegativeFinite(retailIn.value);
          const m = minIn.value.trim() === '' ? null : parseNonNegativeFinite(minIn.value);
          const q = parseNonNegativeFinite(stockIn.value, MAX_QUANTITY);
          if (!cleanName || w === null || r === null || q === null || (minIn.value.trim() !== '' && m === null)) {
            msgBox.textContent = 'تأكد من إدخال البيانات والأسعار بشكل صحيح';
            msgBox.className = 'notice-box error';
            return;
          }
          if (m !== null && (m > w || m > r)) {
            msgBox.textContent = 'الحد الأدنى للسعر يجب ألا يتجاوز سعر الجملة أو التجزئة';
            msgBox.className = 'notice-box error';
            return;
          }
          const ok = store.saveRecord('products', {
            id: generateUuid(),
            name: cleanName,
            size: selectedSize,
            unit: 'عبوة',
            wholesale_price: w,
            retail_price: r,
            min_price: m ?? 0,
            stock_quantity: q,
            is_active: true
          });
          if (ok) {
            recordAudit('إضافة منتج', `${cleanName} - ${selectedSize}`);
            nameIn.value = wholesaleIn.value = retailIn.value = minIn.value = stockIn.value = '';
            msgBox.textContent = 'تم حفظ المنتج محلياً بنجاح';
            msgBox.className = 'notice-box success';
            renderList();
          } else {
            msgBox.textContent = 'تعذر حفظ المنتج محلياً';
            msgBox.className = 'notice-box error';
          }
        }
      }),
      msgBox
    ]);

    renderChips();
    renderList();
    container.append(form, el('hr', { className: 'divider' }), el('h3', { className: 'section-title', textContent: 'المنتجات المسجلة' }), listWrap);
  }

  function renderSales(container) {
    let saleType = 'جملة';
    container.appendChild(el('h2', { className: 'section-title', textContent: 'تسجيل المبيعات' }));

    const typeWrap = el('div', { className: 'chip-row' });
    const productSel = el('select', { className: 'select' });
    const customerSel = el('select', { className: 'select' });
    const qtyIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0.01', value: '1' });
    const paidIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0', value: '0' });
    const summaryBar = el('div', { className: 'summary-bar tabular' });
    const msgBox = el('div', { className: 'notice-box hidden' });
    const listWrap = el('div', { className: 'list-stack' });

    function getActiveProducts() {
      return store.getRecords('products').filter((p) => p && p.is_active !== false);
    }

    function populateSelects() {
      const prevProd = productSel.value;
      const prevCust = customerSel.value;
      productSel.replaceChildren(el('option', { value: '', textContent: '-- اختر المنتج --' }));
      getActiveProducts().forEach((p) => {
        productSel.appendChild(el('option', { value: p.id, textContent: `${sanitizeText(p.name)} - ${sanitizeText(p.size)}` }));
      });
      if (prevProd) productSel.value = prevProd;

      customerSel.replaceChildren(el('option', { value: '', textContent: '-- اختر البقالة --' }));
      store.getRecords('customers').forEach((c) => {
        customerSel.appendChild(el('option', { value: c.id, textContent: sanitizeText(c.name) }));
      });
      if (prevCust) customerSel.value = prevCust;
    }

    function updateSummary() {
      const product = getActiveProducts().find((p) => p.id === productSel.value);
      const unit = product
        ? Number(saleType === 'جملة' ? (product.wholesale_price ?? product.price ?? 0) : (product.retail_price ?? product.price ?? 0))
        : 0;
      const safeUnit = Number.isFinite(unit) && unit >= 0 ? unit : 0;
      const count = parsePositiveFinite(qtyIn.value, MAX_QUANTITY) || 0;
      const total = safeUnit * count;
      const paidVal = parseNonNegativeFinite(paidIn.value) || 0;
      const rem = total - paidVal;

      summaryBar.replaceChildren(
        el('span', { textContent: `سعر الوحدة: ${Math.trunc(safeUnit)} ريال` }),
        el('span', { textContent: `الإجمالي: ${Math.trunc(total)} ريال` }),
        el('span', {
          className: rem > 0 ? 'text-error' : 'text-success',
          textContent: `المتبقي: ${Math.trunc(rem)} ريال`
        })
      );
    }

    function renderChips() {
      typeWrap.replaceChildren();
      ['جملة', 'تجزئة'].forEach((t) => {
        typeWrap.appendChild(
          el('button', {
            type: 'button',
            className: `chip ${saleType === t ? 'selected' : ''}`,
            textContent: t,
            onClick: () => { saleType = t; renderChips(); updateSummary(); }
          })
        );
      });
    }

    function renderList() {
      listWrap.replaceChildren();
      const sales = store.getRecords('sales').slice().reverse();
      if (sales.length === 0) {
        listWrap.appendChild(el('p', { textContent: 'لا توجد فواتير مسجلة حتى الآن.' }));
        return;
      }
      sales.forEach((s) => {
        listWrap.appendChild(
          el('div', { className: 'item-card' }, [
            el('h4', { className: 'tabular', textContent: sanitizeText(s.invoice_number) }),
            el('p', { textContent: `البقالة: ${sanitizeText(s.customer_name)}` }),
            el('p', { textContent: `المنتج: ${sanitizeText(s.product_name)}` }),
            el('p', { className: 'tabular', textContent: `الكمية: ${Number(s.quantity || 0)}` }),
            el('p', { className: 'tabular', textContent: `الإجمالي: ${Math.trunc(Number(s.total_amount || 0))} ريال` }),
            el('p', { className: 'tabular', textContent: `المدفوع: ${Math.trunc(Number(s.paid_amount || 0))} ريال` }),
            el('p', { className: 'tabular', textContent: `المتبقي: ${Math.trunc(Number(s.remaining_amount || 0))} ريال` }),
            el('span', {
              className: `badge ${s.synced ? 'badge-ok' : 'badge-pending'}`,
              textContent: s.synced ? 'حالة المزامنة: تمت' : 'حالة المزامنة: بانتظار الاتصال'
            })
          ])
        );
      });
    }

    productSel.addEventListener('change', updateSummary);
    qtyIn.addEventListener('input', updateSummary);
    paidIn.addEventListener('input', updateSummary);

    const form = el('div', { className: 'card form-stack' }, [
      el('div', { className: 'field-group' }, [el('label', { textContent: 'نوع البيع' }), typeWrap]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اختر المنتج' }), productSel]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اختر البقالة' }), customerSel]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'الكمية' }), qtyIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'المبلغ المدفوع' }), paidIn]),
      summaryBar,
      el('button', {
        type: 'button',
        className: 'btn btn-primary',
        textContent: 'حفظ الفاتورة',
        onClick: () => {
          const userId = state.session && state.session.user && state.session.user.id;
          const products = store.getRecords('products');
          const customers = store.getRecords('customers');
          const sales = store.getRecords('sales');
          const saleItems = store.getRecords('sale_items');

          const product = products.find((p) => p && p.id === productSel.value && p.is_active !== false);
          const customer = customers.find((c) => c && c.id === customerSel.value);
          const qty = parsePositiveFinite(qtyIn.value, MAX_QUANTITY);
          const payment = parseNonNegativeFinite(paidIn.value);

          if (!userId) {
            msgBox.textContent = 'يرجى تسجيل الدخول أولاً.';
            msgBox.className = 'notice-box error';
            return;
          }
          if (!product || !customer) {
            msgBox.textContent = 'اختر المنتج والبقالة.';
            msgBox.className = 'notice-box error';
            return;
          }
          if (qty === null || payment === null) {
            msgBox.textContent = 'تحقق من الكمية والمبلغ المدفوع.';
            msgBox.className = 'notice-box error';
            return;
          }
          const actualUnit = Number(saleType === 'جملة' ? (product.wholesale_price ?? product.price ?? 0) : (product.retail_price ?? product.price ?? 0));
          const actualTotal = actualUnit * qty;
          if (!Number.isFinite(actualUnit) || actualUnit <= 0 || !Number.isFinite(actualTotal) || actualTotal <= 0 || actualTotal > MAX_FINANCIAL || payment > actualTotal) {
            msgBox.textContent = 'المبلغ المدفوع أو الإجمالي غير صحيح.';
            msgBox.className = 'notice-box error';
            return;
          }
          const stock = Number(product.stock_quantity ?? product.stock ?? 0);
          const minPrice = Number(product.min_price ?? 0);
          if (!Number.isFinite(stock) || qty > stock) {
            msgBox.textContent = 'الكمية أكبر من المخزون المتوفر.';
            msgBox.className = 'notice-box error';
            return;
          }
          if (Number.isFinite(minPrice) && actualUnit < minPrice) {
            msgBox.textContent = 'السعر أقل من الحد الأدنى المسموح.';
            msgBox.className = 'notice-box error';
            return;
          }

          const balance = Number(customer.balance ?? customer.debtBalance ?? 0);
          const creditLimit = Number(customer.credit_limit ?? customer.debtLimit ?? 0);
          const remainingAmount = Math.max(0, actualTotal - payment);
          const newDebt = (Number.isFinite(balance) ? balance : 0) + remainingAmount;

          if (Number.isFinite(creditLimit) && creditLimit > 0 && newDebt > creditLimit) {
            msgBox.textContent = 'تنبيه: ستتجاوز البقالة سقف الدين.';
            msgBox.className = 'notice-box error';
            return;
          }
          if (!isValidUuid(product.id) || !isValidUuid(customer.id)) {
            msgBox.textContent = 'معرّف المنتج أو البقالة غير صالح. يلزم تصحيح بياناته.';
            msgBox.className = 'notice-box error';
            return;
          }

          const prevProducts = JSON.parse(JSON.stringify(products));
          const prevCustomers = JSON.parse(JSON.stringify(customers));
          const prevSales = JSON.parse(JSON.stringify(sales));
          const prevItems = JSON.parse(JSON.stringify(saleItems));

          const invoiceId = generateUuid();
          const itemId = generateUuid();
          const invoiceNumber = `DW-${Date.now()}-${invoiceId.slice(0, 4).toUpperCase()}`;

          product.stock_quantity = Math.max(0, stock - qty);
          product.stock = product.stock_quantity;
          customer.balance = newDebt;
          customer.debtBalance = newDebt;

          sales.push({
            id: invoiceId,
            invoice_number: invoiceNumber,
            distributor_id: userId,
            customer_id: customer.id,
            customer_name: customer.name,
            product_id: product.id,
            product_name: product.name,
            quantity: qty,
            unit_price: actualUnit,
            total_amount: actualTotal,
            paid_amount: payment,
            remaining_amount: remainingAmount,
            payment_method: payment === 0 ? 'آجل' : 'نقدي',
            status: remainingAmount === 0 ? 'paid' : 'partial',
            created_at: Date.now(),
            sale_type: saleType,
            synced: false
          });

          saleItems.push({
            id: itemId,
            sale_id: invoiceId,
            product_id: product.id,
            product_name: product.name,
            quantity: qty,
            unit_price: actualUnit,
            total_price: actualTotal,
            synced: false
          });

          const saved =
            store.saveData('products', products) &&
            store.saveData('customers', customers) &&
            store.saveData('sales', sales) &&
            store.saveData('sale_items', saleItems);

          if (saved) {
            recordAudit('إنشاء فاتورة بيع', `فاتورة ${invoiceNumber} بقيمة ${Math.trunc(actualTotal)} ريال`);
            productSel.value = '';
            qtyIn.value = '1';
            paidIn.value = '0';
            msgBox.textContent = `تم حفظ الفاتورة ${invoiceNumber} محلياً.`;
            msgBox.className = 'notice-box success';
            populateSelects();
            updateSummary();
            renderList();
          } else {
            store.saveData('products', prevProducts);
            store.saveData('customers', prevCustomers);
            store.saveData('sales', prevSales);
            store.saveData('sale_items', prevItems);
            msgBox.textContent = 'تعذر حفظ جميع بيانات الفاتورة.';
            msgBox.className = 'notice-box error';
          }
        }
      }),
      msgBox
    ]);

    populateSelects();
    renderChips();
    updateSummary();
    renderList();
    container.append(form, el('hr', { className: 'divider' }), el('h3', { className: 'section-title', textContent: 'الفواتير المسجلة' }), listWrap);
  }

  function renderCustomers(container) {
    let category = 'عادية';
    container.appendChild(el('h2', { className: 'section-title', textContent: 'إدارة البقالات والديون' }));

    const nameIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const phoneIn = el('input', { className: 'input', type: 'tel', maxlength: 30 });
    const addrIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const limitIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0', value: '50000' });
    const chipsWrap = el('div', { className: 'chip-row' });
    const msgBox = el('div', { className: 'notice-box hidden' });
    const listWrap = el('div', { className: 'list-stack' });

    function renderChips() {
      chipsWrap.replaceChildren();
      ['ذهبية', 'فضية', 'عادية'].forEach((c) => {
        chipsWrap.appendChild(
          el('button', {
            type: 'button',
            className: `chip ${category === c ? 'selected' : ''}`,
            textContent: c,
            onClick: () => { category = c; renderChips(); }
          })
        );
      });
    }

    function renderList() {
      listWrap.replaceChildren();
      const items = store.getRecords('customers');
      if (items.length === 0) {
        listWrap.appendChild(el('p', { textContent: 'لا توجد بقالات مسجلة بعد.' }));
        return;
      }
      items.forEach((c) => {
        const debt = Number(c.balance ?? c.debtBalance ?? 0);
        const limit = Number(c.credit_limit ?? c.debtLimit ?? 0);
        const card = el('div', { className: 'item-card' }, [
          el('h4', { textContent: sanitizeText(c.name) }),
          el('p', { textContent: `الهاتف: ${sanitizeText(c.phone)}` }),
          el('p', { textContent: `العنوان: ${sanitizeText(c.address)}` }),
          el('p', { textContent: `التصنيف: ${sanitizeText(c.customer_type || c.category)}` }),
          el('p', { className: 'tabular', textContent: `الدين الحالي: ${Math.trunc(debt)} ريال` }),
          el('p', { className: 'tabular', textContent: `سقف الدين: ${Math.trunc(limit)} ريال` })
        ]);
        if (limit > 0 && debt >= limit) {
          card.appendChild(el('span', { className: 'badge badge-danger', textContent: 'تنبيه: وصلت البقالة إلى سقف الدين!' }));
        }
        listWrap.appendChild(card);
      });
    }

    const form = el('div', { className: 'card form-stack' }, [
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اسم البقالة' }), nameIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'رقم الهاتف' }), phoneIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'العنوان' }), addrIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'تصنيف البقالة' }), chipsWrap]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'سقف الدين بالريال' }), limitIn]),
      el('button', {
        type: 'button',
        className: 'btn btn-primary',
        textContent: 'إضافة البقالة',
        onClick: () => {
          const cleanName = sanitizeText(nameIn.value);
          const limit = parseNonNegativeFinite(limitIn.value);
          if (!cleanName || limit === null) {
            msgBox.textContent = 'أدخل اسم البقالة وسقف دين صحيحاً.';
            msgBox.className = 'notice-box error';
            return;
          }
          const ok = store.saveRecord('customers', {
            id: generateUuid(),
            name: cleanName,
            phone: sanitizeText(phoneIn.value, 30),
            address: sanitizeText(addrIn.value),
            customer_type: category,
            category,
            balance: 0,
            debtBalance: 0,
            credit_limit: limit,
            debtLimit: limit,
            synced: false
          });
          if (ok) {
            recordAudit('إضافة بقالة', `${cleanName} (سقف الدين: ${Math.trunc(limit)} ريال)`);
            nameIn.value = phoneIn.value = addrIn.value = '';
            category = 'عادية';
            limitIn.value = '50000';
            renderChips();
            msgBox.textContent = 'تمت إضافة البقالة بنجاح.';
            msgBox.className = 'notice-box success';
            renderList();
          } else {
            msgBox.textContent = 'تعذر حفظ البقالة.';
            msgBox.className = 'notice-box error';
          }
        }
      }),
      msgBox
    ]);

    renderChips();
    renderList();
    container.append(form, el('hr', { className: 'divider' }), el('h3', { className: 'section-title', textContent: 'قائمة البقالات' }), listWrap);
  }

  function renderDistributors(container) {
    container.appendChild(el('h2', { className: 'section-title', textContent: 'إدارة الموزعين' }));
    const nameIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const phoneIn = el('input', { className: 'input', type: 'tel', maxlength: 30 });
    const emailIn = el('input', { className: 'input', type: 'email', maxlength: 254 });
    const areaIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const msgBox = el('div', { className: 'notice-box hidden' });
    const listWrap = el('div', { className: 'list-stack' });

    function renderList() {
      listWrap.replaceChildren();
      const items = store.getRecords('distributors');
      if (items.length === 0) {
        listWrap.appendChild(el('p', { textContent: 'لا يوجد موزعون مسجلون بعد.' }));
        return;
      }
      items.forEach((d) => {
        listWrap.appendChild(
          el('div', { className: 'item-card' }, [
            el('h4', { textContent: sanitizeText(d.name) }),
            el('p', { textContent: `الهاتف: ${sanitizeText(d.phone)}` }),
            el('p', { textContent: `البريد: ${sanitizeText(d.email)}` }),
            el('p', { textContent: `منطقة التوزيع: ${sanitizeText(d.area)}` }),
            el('p', { className: 'tabular', textContent: `العهدة النقدية: ${Math.trunc(Number(d.cashCustody || 0))} ريال` }),
            el('p', { className: 'tabular', textContent: `عهدة البضاعة: ${Math.trunc(Number(d.goodsCustody || 0))} ريال` })
          ])
        );
      });
    }

    const form = el('div', { className: 'card form-stack' }, [
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اسم الموزع' }), nameIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'رقم الهاتف' }), phoneIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'البريد الإلكتروني' }), emailIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'خط أو منطقة التوزيع' }), areaIn]),
      el('button', {
        type: 'button',
        className: 'btn btn-primary',
        textContent: 'إضافة موزع',
        onClick: () => {
          const cleanName = sanitizeText(nameIn.value);
          const cleanEmail = emailIn.value.trim();
          if (!cleanName) {
            msgBox.textContent = 'أدخل اسم الموزع.';
            msgBox.className = 'notice-box error';
            return;
          }
          if (cleanEmail && !isValidEmail(cleanEmail)) {
            msgBox.textContent = 'أدخل بريداً إلكترونياً صحيحاً أو اتركه فارغاً.';
            msgBox.className = 'notice-box error';
            return;
          }
          const ok = store.saveRecord('distributors', {
            id: generateUuid(),
            name: cleanName,
            phone: sanitizeText(phoneIn.value, 30),
            email: cleanEmail,
            area: sanitizeText(areaIn.value),
            cashCustody: 0,
            goodsCustody: 0,
            active: true
          });
          if (ok) {
            recordAudit('إضافة موزع', cleanName);
            nameIn.value = phoneIn.value = emailIn.value = areaIn.value = '';
            msgBox.textContent = 'تمت إضافة الموزع بنجاح.';
            msgBox.className = 'notice-box success';
            renderList();
          } else {
            msgBox.textContent = 'تعذر حفظ بيانات الموزع.';
            msgBox.className = 'notice-box error';
          }
        }
      }),
      msgBox
    ]);

    renderList();
    container.append(form, el('hr', { className: 'divider' }), el('h3', { className: 'section-title', textContent: 'قائمة الموزعين' }), listWrap);
  }

  function renderCollections(container) {
    let method = 'نقدي';
    container.appendChild(el('h2', { className: 'section-title', textContent: 'التحصيلات' }));

    const distIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const amountIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0.01' });
    const walletIn = el('input', { className: 'input', type: 'text', maxlength: 100 });
    const refIn = el('input', { className: 'input', type: 'text', maxlength: 100 });
    const transferFields = el('div', { className: 'form-stack hidden' }, [
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اسم المحفظة مثل جيب' }), walletIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'رقم مرجع الحوالة' }), refIn])
    ]);
    const chipsWrap = el('div', { className: 'chip-row' });
    const msgBox = el('div', { className: 'notice-box hidden' });
    const listWrap = el('div', { className: 'list-stack' });

    function renderChips() {
      chipsWrap.replaceChildren();
      ['نقدي', 'حوالة'].forEach((m) => {
        chipsWrap.appendChild(
          el('button', {
            type: 'button',
            className: `chip ${method === m ? 'selected' : ''}`,
            textContent: m,
            onClick: () => {
              method = m;
              transferFields.classList.toggle('hidden', method !== 'حوالة');
              renderChips();
            }
          })
        );
      });
    }

    function renderList() {
      listWrap.replaceChildren();
      const items = store.getRecords('payments').slice().reverse();
      if (items.length === 0) {
        listWrap.appendChild(el('p', { textContent: 'لا توجد تحصيلات مسجلة بعد.' }));
        return;
      }
      items.forEach((p) => {
        const nodes = [
          el('h4', { textContent: sanitizeText(p.distributor) }),
          el('p', { className: 'tabular', textContent: `المبلغ: ${Math.trunc(Number(p.amount || 0))} ريال` }),
          el('p', { textContent: `الطريقة: ${sanitizeText(p.method)}` })
        ];
        if (p.method === 'حوالة') {
          nodes.push(el('p', { textContent: `المحفظة: ${sanitizeText(p.wallet)}` }));
          nodes.push(el('p', { textContent: `المرجع: ${sanitizeText(p.reference)}` }));
        }
        nodes.push(
          el('span', {
            className: `badge ${p.status === 'بانتظار مراجعة المدير' || p.status === 'pending' ? 'badge-pending' : 'badge-ok'}`,
            textContent: `الحالة: ${sanitizeText(p.status)}`
          })
        );
        listWrap.appendChild(el('div', { className: 'item-card' }, nodes));
      });
    }

    const form = el('div', { className: 'card form-stack' }, [
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اسم الموزع' }), distIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'المبلغ بالريال اليمني' }), amountIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'طريقة التحصيل' }), chipsWrap]),
      transferFields,
      el('button', {
        type: 'button',
        className: 'btn btn-primary',
        textContent: 'تسجيل التحصيل',
        onClick: () => {
          const cleanDist = sanitizeText(distIn.value);
          const cleanWallet = sanitizeText(walletIn.value, 100);
          const cleanRef = sanitizeText(refIn.value, 100);
          const value = parsePositiveFinite(amountIn.value);
          if (!cleanDist || value === null) {
            msgBox.textContent = 'أدخل اسم الموزع ومبلغاً صحيحاً.';
            msgBox.className = 'notice-box error';
            return;
          }
          if (method === 'حوالة' && (!cleanWallet || !cleanRef)) {
            msgBox.textContent = 'أدخل اسم المحفظة ورقم مرجع الحوالة.';
            msgBox.className = 'notice-box error';
            return;
          }
          const userId = (state.session && state.session.user && state.session.user.id) || '';
          const status = method === 'حوالة' ? 'بانتظار مراجعة المدير' : 'مسجل نقدياً';
          const ok = store.saveRecord('payments', {
            id: generateUuid(),
            distributor_id: userId,
            distributor: cleanDist,
            amount: value,
            method,
            wallet: cleanWallet,
            reference: cleanRef,
            status,
            createdAt: Date.now(),
            synced: false
          });
          if (ok) {
            recordAudit('تسجيل تحصيل', `${cleanDist} - ${Math.trunc(value)} ريال (${method})`);
            distIn.value = amountIn.value = walletIn.value = refIn.value = '';
            msgBox.textContent = 'تم تسجيل التحصيل.';
            msgBox.className = 'notice-box success';
            renderList();
          } else {
            msgBox.textContent = 'تعذر حفظ التحصيل محلياً.';
            msgBox.className = 'notice-box error';
          }
        }
      }),
      msgBox
    ]);

    renderChips();
    renderList();
    container.append(form, el('hr', { className: 'divider' }), el('h3', { className: 'section-title', textContent: 'سجل التحصيلات' }), listWrap);
  }

  function renderCustody(container) {
    container.appendChild(el('h2', { className: 'section-title', textContent: 'العهدة والتسوية اليومية' }));
    const distIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const openIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0', value: '0' });
    const recvIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0', value: '0' });
    const collIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0', value: '0' });
    const transIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0', value: '0' });
    const expIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0', value: '0' });
    const openGoodsIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0', value: '0' });
    const closeGoodsIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0', value: '0' });
    const expectedText = el('div', { className: 'kpi-value tabular', textContent: '0 ريال' });
    const msgBox = el('div', { className: 'notice-box hidden' });
    const listWrap = el('div', { className: 'list-stack' });

    function calcClosing() {
      const val =
        (parseNonNegativeFinite(openIn.value) || 0) +
        (parseNonNegativeFinite(recvIn.value) || 0) -
        (parseNonNegativeFinite(collIn.value) || 0) -
        (parseNonNegativeFinite(transIn.value) || 0) -
        (parseNonNegativeFinite(expIn.value) || 0);
      expectedText.textContent = `${Math.trunc(val)} ريال`;
      return val;
    }

    [openIn, recvIn, collIn, transIn, expIn].forEach((inp) => inp.addEventListener('input', calcClosing));

    function renderList() {
      listWrap.replaceChildren();
      const items = store.getRecords('custody').slice().reverse();
      if (items.length === 0) {
        listWrap.appendChild(el('p', { textContent: 'لا توجد تسويات مسجلة بعد.' }));
        return;
      }
      items.forEach((c) => {
        listWrap.appendChild(
          el('div', { className: 'item-card' }, [
            el('h4', { textContent: sanitizeText(c.distributor) }),
            el('p', { className: 'tabular', textContent: `النقد الختامي: ${Math.trunc(Number(c.closingCash || 0))} ريال` }),
            el('p', { className: 'tabular', textContent: `بضاعة أول اليوم: ${Math.trunc(Number(c.openingGoods || 0))} ريال` }),
            el('p', { className: 'tabular', textContent: `بضاعة آخر اليوم: ${Math.trunc(Number(c.closingGoods || 0))} ريال` })
          ])
        );
      });
    }

    const form = el('div', { className: 'card form-stack' }, [
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اسم الموزع' }), distIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'الرصيد النقدي الافتتاحي' }), openIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'المبالغ المستلمة' }), recvIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'المبالغ المحصلة' }), collIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'المبالغ المسلمة للمدير' }), transIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'المصروفات' }), expIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'قيمة البضاعة أول اليوم' }), openGoodsIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'قيمة البضاعة آخر اليوم' }), closeGoodsIn]),
      el('div', { className: 'kpi-card' }, [
        el('div', { className: 'kpi-label', textContent: 'النقد المتوقع في نهاية اليوم' }),
        expectedText,
        el('p', { className: 'helper-note', textContent: 'المعادلة: الافتتاحي + المستلم - المحصل - المسلم - المصروفات' })
      ]),
      el('button', {
        type: 'button',
        className: 'btn btn-primary',
        textContent: 'حفظ التسوية اليومية',
        onClick: () => {
          const cleanDist = sanitizeText(distIn.value);
          const open = parseNonNegativeFinite(openIn.value);
          const recv = parseNonNegativeFinite(recvIn.value);
          const coll = parseNonNegativeFinite(collIn.value);
          const trans = parseNonNegativeFinite(transIn.value);
          const exp = parseNonNegativeFinite(expIn.value);
          const og = parseNonNegativeFinite(openGoodsIn.value);
          const cg = parseNonNegativeFinite(closeGoodsIn.value);

          if (!cleanDist || [open, recv, coll, trans, exp, og, cg].some((v) => v === null)) {
            msgBox.textContent = 'تأكد من اسم الموزع وصحة جميع المبالغ.';
            msgBox.className = 'notice-box error';
            return;
          }
          const closing = open + recv - coll - trans - exp;
          const userId = (state.session && state.session.user && state.session.user.id) || '';
          const ok = store.saveRecord('custody', {
            id: generateUuid(),
            distributor_id: userId,
            distributor: cleanDist,
            openingCash: open,
            receivedCash: recv,
            collectedCash: coll,
            transferredCash: trans,
            expenses: exp,
            closingCash: closing,
            openingGoods: og,
            closingGoods: cg,
            createdAt: Date.now(),
            synced: false
          });
          if (ok) {
            recordAudit('حفظ تسوية عهدة', `${cleanDist} - النقد الختامي ${Math.trunc(closing)} ريال`);
            distIn.value = '';
            [openIn, recvIn, collIn, transIn, expIn, openGoodsIn, closeGoodsIn].forEach((i) => { i.value = '0'; });
            calcClosing();
            msgBox.textContent = 'تم حفظ التسوية.';
            msgBox.className = 'notice-box success';
            renderList();
          } else {
            msgBox.textContent = 'تعذر حفظ التسوية.';
            msgBox.className = 'notice-box error';
          }
        }
      }),
      msgBox
    ]);

    renderList();
    container.append(form, el('hr', { className: 'divider' }), el('h3', { className: 'section-title', textContent: 'سجل التسويات' }), listWrap);
  }

  function renderExpenses(container) {
    let category = 'مصروف تشغيلي';
    const categories = ['مصروف تشغيلي', 'رواتب', 'وقود', 'صيانة', 'مشتريات', 'أخرى'];
    container.appendChild(el('h2', { className: 'section-title', textContent: 'المصروفات والرواتب' }));

    const totalText = el('div', { className: 'kpi-value tabular' });
    const titleIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const amountIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0.01' });
    const notesIn = el('input', { className: 'input', type: 'text', maxlength: 1000 });
    const chipsWrap = el('div', { className: 'chip-row' });
    const msgBox = el('div', { className: 'notice-box hidden' });
    const listWrap = el('div', { className: 'list-stack' });

    function renderChips() {
      chipsWrap.replaceChildren();
      categories.forEach((c) => {
        chipsWrap.appendChild(
          el('button', {
            type: 'button',
            className: `chip ${category === c ? 'selected' : ''}`,
            textContent: c,
            onClick: () => { category = c; renderChips(); }
          })
        );
      });
    }

    function renderList() {
      const items = store.getRecords('expenses');
      const total = items.reduce((sum, x) => sum + (Number.isFinite(Number(x.amount)) ? Number(x.amount) : 0), 0);
      totalText.textContent = `${Math.trunc(total)} ريال`;
      listWrap.replaceChildren();
      if (items.length === 0) {
        listWrap.appendChild(el('p', { textContent: 'لا توجد مصروفات مسجلة بعد.' }));
        return;
      }
      items.slice().reverse().forEach((e) => {
        listWrap.appendChild(
          el('div', { className: 'item-card' }, [
            el('h4', { textContent: sanitizeText(e.title) }),
            el('p', { textContent: `التصنيف: ${sanitizeText(e.category)}` }),
            el('p', { className: 'tabular', textContent: `المبلغ: ${Math.trunc(Number(e.amount || 0))} ريال` }),
            el('p', { textContent: `ملاحظات: ${sanitizeText(e.notes)}` })
          ])
        );
      });
    }

    renderChips();
    renderList();

    container.append(
      el('div', { className: 'kpi-card mb-12' }, [
        el('div', { className: 'kpi-label', textContent: 'إجمالي المصروفات' }),
        totalText
      ]),
      el('div', { className: 'card form-stack' }, [
        el('div', { className: 'field-group' }, [el('label', { textContent: 'بيان المصروف أو اسم الموظف' }), titleIn]),
        el('div', { className: 'field-group' }, [el('label', { textContent: 'نوع المصروف' }), chipsWrap]),
        el('div', { className: 'field-group' }, [el('label', { textContent: 'المبلغ بالريال اليمني' }), amountIn]),
        el('div', { className: 'field-group' }, [el('label', { textContent: 'ملاحظات' }), notesIn]),
        el('button', {
          type: 'button',
          className: 'btn btn-primary',
          textContent: 'حفظ المصروف',
          onClick: () => {
            const cleanTitle = sanitizeText(titleIn.value);
            const value = parsePositiveFinite(amountIn.value);
            if (!cleanTitle || value === null) {
              msgBox.textContent = 'أدخل البيان والمبلغ بشكل صحيح.';
              msgBox.className = 'notice-box error';
              return;
            }
            const ok = store.saveRecord('expenses', {
              id: generateUuid(),
              title: cleanTitle,
              category,
              amount: value,
              notes: sanitizeText(notesIn.value, 1000),
              createdAt: Date.now()
            });
            if (ok) {
              recordAudit('تسجيل مصروف', `${cleanTitle} - ${Math.trunc(value)} ريال (${category})`);
              titleIn.value = amountIn.value = notesIn.value = '';
              msgBox.textContent = 'تم تسجيل المصروف بنجاح.';
              msgBox.className = 'notice-box success';
              renderList();
            } else {
              msgBox.textContent = 'تعذر حفظ المصروف.';
              msgBox.className = 'notice-box error';
            }
          }
        }),
        msgBox
      ]),
      el('hr', { className: 'divider' }),
      el('h3', { className: 'section-title', textContent: 'سجل المصروفات' }),
      listWrap
    );
  }

  function renderReports(container) {
    const sales = store.getRecords('sales');
    const payments = store.getRecords('payments');
    const expenses = store.getRecords('expenses');

    const salesTotal = sales.reduce((acc, s) => {
      const v = Number(s.total_amount ?? s.total ?? 0);
      return acc + (Number.isFinite(v) ? v : 0);
    }, 0);

    const paymentsTotal = payments.reduce((acc, p) => {
      const st = String(p.status || '').trim().toLowerCase();
      if (st === 'pending' || st === 'بانتظار مراجعة المدير') return acc;
      const v = Number(p.amount || 0);
      return acc + (Number.isFinite(v) ? v : 0);
    }, 0);

    const expensesTotal = expenses.reduce((acc, e) => {
      const v = Number(e.amount || 0);
      return acc + (Number.isFinite(v) ? v : 0);
    }, 0);

    const net = salesTotal - expensesTotal;

    container.appendChild(el('h2', { className: 'section-title', textContent: 'التقارير والإحصائيات' }));
    container.appendChild(
      el('div', { className: 'kpi-grid' }, [
        el('div', { className: 'kpi-card' }, [
          el('div', { className: 'kpi-label', textContent: 'إجمالي المبيعات' }),
          el('div', { className: 'kpi-value tabular', textContent: `${Math.trunc(salesTotal)} ريال` })
        ]),
        el('div', { className: 'kpi-card' }, [
          el('div', { className: 'kpi-label', textContent: 'التحصيلات المعتمدة' }),
          el('div', { className: 'kpi-value tabular', textContent: `${Math.trunc(paymentsTotal)} ريال` })
        ]),
        el('div', { className: 'kpi-card' }, [
          el('div', { className: 'kpi-label', textContent: 'إجمالي المصروفات' }),
          el('div', { className: 'kpi-value tabular', textContent: `${Math.trunc(expensesTotal)} ريال` })
        ]),
        el('div', { className: 'kpi-card' }, [
          el('div', { className: 'kpi-label', textContent: 'صافي المبيعات بعد المصروفات' }),
          el('div', { className: 'kpi-value tabular', textContent: `${Math.trunc(net)} ريال` })
        ]),
        el('div', { className: 'kpi-card' }, [
          el('div', { className: 'kpi-label', textContent: 'عدد الفواتير' }),
          el('div', { className: 'kpi-value tabular', textContent: `${sales.length} فاتورة` })
        ])
      ])
    );
  }

  function renderInventory(container) {
    let isAddition = true;
    container.appendChild(el('h2', { className: 'section-title', textContent: 'إدارة المخزون' }));

    const statsCard = el('div', { className: 'item-card' });
    const productSel = el('select', { className: 'select' });
    const whIn = el('input', { className: 'input', type: 'text', value: 'المستودع الرئيسي', maxlength: 100 });
    const qtyIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0.01' });
    const modeChips = el('div', { className: 'chip-row' });
    const msgBox = el('div', { className: 'notice-box hidden' });
    const balancesWrap = el('div', { className: 'list-stack' });
    const movementsWrap = el('div', { className: 'list-stack' });

    function renderModeChips() {
      modeChips.replaceChildren(
        el('button', {
          type: 'button',
          className: `chip ${isAddition ? 'selected' : ''}`,
          textContent: 'إضافة',
          onClick: () => { isAddition = true; renderModeChips(); }
        }),
        el('button', {
          type: 'button',
          className: `chip ${!isAddition ? 'selected' : ''}`,
          textContent: 'صرف',
          onClick: () => { isAddition = false; renderModeChips(); }
        })
      );
    }

    function refreshAll() {
      const products = store.getRecords('products');
      const movements = store.getRecords('inventory_movements');
      const pending = movements.filter((m) => m && !m.synced).length;

      statsCard.replaceChildren(
        el('h4', { textContent: 'إحصائيات الحركات' }),
        el('p', { className: 'tabular', textContent: `عدد الحركات المحفوظة: ${movements.length}` }),
        el('p', { className: 'tabular', textContent: `حركات بانتظار المزامنة: ${pending}` })
      );

      const prevSel = productSel.value;
      productSel.replaceChildren(el('option', { value: '', textContent: '-- اختر المنتج --' }));
      products.forEach((p) => {
        productSel.appendChild(el('option', { value: p.id, textContent: `${sanitizeText(p.name)} - ${sanitizeText(p.size)}` }));
      });
      if (prevSel) productSel.value = prevSel;

      balancesWrap.replaceChildren();
      products.forEach((p) => {
        balancesWrap.appendChild(
          el('div', { className: 'item-card' }, [
            el('h4', { textContent: `${sanitizeText(p.name)} - ${sanitizeText(p.size)}` }),
            el('p', { className: 'tabular', textContent: `الرصيد الحالي: ${Number(p.stock_quantity ?? p.stock ?? 0)}` })
          ])
        );
      });

      movementsWrap.replaceChildren();
      if (movements.length === 0) {
        movementsWrap.appendChild(el('p', { textContent: 'لا توجد حركات مخزون حتى الآن' }));
      } else {
        movements.slice().reverse().forEach((m) => {
          const p = products.find((x) => x.id === m.product_id);
          const dateStr = m.created_at ? new Date(m.created_at).toLocaleString('ar-YE') : 'غير محدد';
          movementsWrap.appendChild(
            el('div', { className: 'item-card' }, [
              el('h4', { textContent: p ? `${sanitizeText(p.name)} - ${sanitizeText(p.size)}` : 'منتج غير معروف' }),
              el('p', { textContent: `نوع الحركة: ${sanitizeText(m.movement_type)}` }),
              el('p', { className: 'tabular', textContent: `الكمية: ${Number(m.quantity || 0)}` }),
              el('p', { textContent: `المستودع: ${sanitizeText(m.warehouse)}` }),
              el('p', { textContent: `التاريخ: ${dateStr}` }),
              el('span', {
                className: `badge ${m.synced ? 'badge-ok' : 'badge-pending'}`,
                textContent: m.synced ? 'تمت المزامنة' : 'بانتظار المزامنة'
              })
            ])
          );
        });
      }
    }

    const form = el('div', { className: 'card form-stack mt-12' }, [
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اختر المنتج' }), productSel]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'المستودع' }), whIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'الكمية' }), qtyIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'نوع الحركة' }), modeChips]),
      el('button', {
        type: 'button',
        className: 'btn btn-primary',
        textContent: 'حفظ الحركة',
        onClick: () => {
          const userId = state.session && state.session.user && state.session.user.id;
          const amount = parsePositiveFinite(qtyIn.value, MAX_QUANTITY);
          if (!userId) {
            msgBox.textContent = 'يرجى تسجيل الدخول أولاً';
            msgBox.className = 'notice-box error';
            return;
          }
          if (!productSel.value || amount === null) {
            msgBox.textContent = 'اختر المنتج وأدخل كمية صحيحة';
            msgBox.className = 'notice-box error';
            return;
          }

          const products = store.getRecords('products');
          const movements = store.getRecords('inventory_movements');
          const product = products.find((p) => p && p.id === productSel.value);
          if (!product) {
            msgBox.textContent = 'المنتج غير موجود';
            msgBox.className = 'notice-box error';
            return;
          }
          const oldStock = Number(product.stock_quantity ?? product.stock ?? 0);
          const newStock = isAddition ? oldStock + amount : oldStock - amount;
          if (!Number.isFinite(newStock) || newStock < 0 || newStock > MAX_QUANTITY) {
            msgBox.textContent = newStock < 0 ? 'الرصيد غير كافٍ للصرف' : 'الكمية خارج الحد المسموح';
            msgBox.className = 'notice-box error';
            return;
          }

          const prevProducts = JSON.parse(JSON.stringify(products));
          product.stock_quantity = newStock;
          product.stock = newStock;

          const movementType = isAddition ? 'addition' : 'withdrawal';
          const cleanWh = sanitizeText(whIn.value, 100) || 'المستودع الرئيسي';
          movements.push({
            id: generateUuid(),
            product_id: product.id,
            quantity: amount,
            movement_type: movementType,
            type: movementType,
            warehouse: cleanWh,
            old_stock: oldStock,
            new_stock: newStock,
            created_by: userId,
            created_at: Date.now(),
            synced: false
          });

          if (store.saveData('products', products) && store.saveData('inventory_movements', movements)) {
            recordAudit('حركة مخزون', `${isAddition ? 'إضافة' : 'صرف'} ${amount} - ${cleanWh}`);
            qtyIn.value = '';
            msgBox.textContent = 'تم حفظ الحركة محلياً بنجاح';
            msgBox.className = 'notice-box success';
            refreshAll();
          } else {
            store.saveData('products', prevProducts);
            msgBox.textContent = 'تعذر حفظ حركة المخزون';
            msgBox.className = 'notice-box error';
          }
        }
      }),
      msgBox
    ]);

    renderModeChips();
    refreshAll();
    container.append(
      statsCard,
      form,
      el('hr', { className: 'divider' }),
      el('h3', { className: 'section-title', textContent: 'أرصدة المنتجات' }),
      balancesWrap,
      el('hr', { className: 'divider' }),
      el('h3', { className: 'section-title', textContent: 'سجل حركات المخزون' }),
      movementsWrap
    );
  }

  function renderBranches(container) {
    container.appendChild(el('h2', { className: 'section-title', textContent: 'إدارة الفروع وخطوط التوزيع' }));
    const brNameIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const brAddrIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const brSel = el('select', { className: 'select' });
    const lineIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const distIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const msgBox = el('div', { className: 'notice-box hidden' });
    const listWrap = el('div', { className: 'list-stack' });

    function refreshAll() {
      const branches = store.getRecords('branches');
      const prev = brSel.value;
      brSel.replaceChildren(el('option', { value: '', textContent: '-- اختر الفرع --' }));
      branches.forEach((b) => {
        brSel.appendChild(el('option', { value: b.id, textContent: sanitizeText(b.name) }));
      });
      if (prev) brSel.value = prev;

      listWrap.replaceChildren();
      if (branches.length === 0) {
        listWrap.appendChild(el('p', { textContent: 'لا توجد فروع مسجلة بعد.' }));
        return;
      }
      branches.forEach((b) => {
        const lines = Array.isArray(b.lines) ? b.lines : [];
        const nodes = [
          el('h4', { textContent: sanitizeText(b.name) }),
          el('p', { textContent: `العنوان: ${sanitizeText(b.address)}` }),
          el('p', { className: 'tabular', textContent: `خطوط التوزيع: ${lines.length}` })
        ];
        lines.forEach((l) => {
          nodes.push(el('p', { textContent: `• ${sanitizeText(l.name)} — الموزع: ${sanitizeText(l.distributor)}` }));
        });
        listWrap.appendChild(el('div', { className: 'item-card' }, nodes));
      });
    }

    const branchForm = el('div', { className: 'card form-stack' }, [
      el('h3', { textContent: 'إضافة فرع' }),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اسم الفرع' }), brNameIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'عنوان الفرع' }), brAddrIn]),
      el('button', {
        type: 'button',
        className: 'btn btn-primary',
        textContent: 'حفظ الفرع',
        onClick: () => {
          const cleanName = sanitizeText(brNameIn.value);
          if (!cleanName) {
            msgBox.textContent = 'أدخل اسم الفرع.';
            msgBox.className = 'notice-box error';
            return;
          }
          if (store.saveRecord('branches', { id: generateUuid(), name: cleanName, address: sanitizeText(brAddrIn.value), lines: [] })) {
            recordAudit('إضافة فرع', cleanName);
            brNameIn.value = brAddrIn.value = '';
            msgBox.textContent = 'تمت إضافة الفرع.';
            msgBox.className = 'notice-box success';
            refreshAll();
          }
        }
      })
    ]);

    const lineForm = el('div', { className: 'card form-stack mt-12' }, [
      el('h3', { textContent: 'إضافة خط توزيع' }),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'الفرع' }), brSel]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اسم منطقة أو خط التوزيع' }), lineIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اسم الموزع المسؤول' }), distIn]),
      el('button', {
        type: 'button',
        className: 'btn btn-teal',
        textContent: 'حفظ خط التوزيع',
        onClick: () => {
          const cleanLine = sanitizeText(lineIn.value);
          const cleanDist = sanitizeText(distIn.value);
          if (!brSel.value || !cleanLine || !cleanDist) {
            msgBox.textContent = 'اختر الفرع وأدخل اسم الخط واسم الموزع.';
            msgBox.className = 'notice-box error';
            return;
          }
          const branches = store.getRecords('branches');
          const branch = branches.find((b) => b && b.id === brSel.value);
          if (!branch) {
            msgBox.textContent = 'تعذر العثور على الفرع.';
            msgBox.className = 'notice-box error';
            return;
          }
          branch.lines = Array.isArray(branch.lines) ? branch.lines : [];
          branch.lines.push({ name: cleanLine, distributor: cleanDist });
          if (store.saveData('branches', branches)) {
            recordAudit('إضافة خط توزيع', `${cleanLine} - ${cleanDist}`);
            lineIn.value = distIn.value = '';
            msgBox.textContent = 'تمت إضافة خط التوزيع.';
            msgBox.className = 'notice-box success';
            refreshAll();
          }
        }
      }),
      msgBox
    ]);

    refreshAll();
    container.append(branchForm, lineForm, el('hr', { className: 'divider' }), el('h3', { className: 'section-title', textContent: 'الفروع المسجلة' }), listWrap);
  }

  function renderEmployees(container) {
    container.appendChild(el('h2', { className: 'section-title', textContent: 'الموظفون والحضور' }));
    const nameIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const jobIn = el('input', { className: 'input', type: 'text', maxlength: 200 });
    const salIn = el('input', { className: 'input', type: 'number', step: 'any', min: '0.01' });
    const msgBox = el('div', { className: 'notice-box hidden' });
    const listWrap = el('div', { className: 'list-stack' });

    function markAttendance(empId, status) {
      const list = store.getRecords('employees');
      const emp = list.find((e) => e && e.id === empId);
      if (!emp) return;
      emp.attendance = Array.isArray(emp.attendance) ? emp.attendance : [];
      emp.attendance.push({ status, date: Date.now() });
      if (store.saveData('employees', list)) {
        recordAudit(`تسجيل ${status}`, emp.name);
        msgBox.textContent = `تم تسجيل ${status} للموظف ${emp.name}.`;
        msgBox.className = 'notice-box success';
        renderList();
      }
    }

    function renderList() {
      listWrap.replaceChildren();
      const items = store.getRecords('employees');
      if (items.length === 0) {
        listWrap.appendChild(el('p', { textContent: 'لا يوجد موظفون مسجلون بعد.' }));
        return;
      }
      items.forEach((emp) => {
        const count = Array.isArray(emp.attendance) ? emp.attendance.length : 0;
        listWrap.appendChild(
          el('div', { className: 'item-card' }, [
            el('h4', { textContent: sanitizeText(emp.name) }),
            el('p', { textContent: `الوظيفة: ${sanitizeText(emp.job)}` }),
            el('p', { className: 'tabular', textContent: `الراتب: ${Math.trunc(Number(emp.salary || 0))} ريال` }),
            el('p', { className: 'tabular', textContent: `سجلات الحضور: ${count}` }),
            el('div', { className: 'row-actions mt-8' }, [
              el('button', { type: 'button', className: 'btn btn-primary btn-sm', textContent: 'تسجيل حضور', onClick: () => markAttendance(emp.id, 'حاضر') }),
              el('button', { type: 'button', className: 'btn btn-outline btn-sm', textContent: 'إجازة', onClick: () => markAttendance(emp.id, 'إجازة') })
            ])
          ])
        );
      });
    }

    const form = el('div', { className: 'card form-stack' }, [
      el('div', { className: 'field-group' }, [el('label', { textContent: 'اسم الموظف' }), nameIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'الوظيفة' }), jobIn]),
      el('div', { className: 'field-group' }, [el('label', { textContent: 'الراتب الشهري' }), salIn]),
      el('button', {
        type: 'button',
        className: 'btn btn-primary',
        textContent: 'إضافة موظف',
        onClick: () => {
          const cleanName = sanitizeText(nameIn.value);
          const cleanJob = sanitizeText(jobIn.value);
          const sal = parsePositiveFinite(salIn.value);
          if (!cleanName || !cleanJob || sal === null) {
            msgBox.textContent = 'أكمل البيانات بشكل صحيح.';
            msgBox.className = 'notice-box error';
            return;
          }
          if (store.saveRecord('employees', { id: generateUuid(), name: cleanName, job: cleanJob, salary: sal, attendance: [] })) {
            recordAudit('إضافة موظف', `${cleanName} - ${cleanJob}`);
            nameIn.value = jobIn.value = salIn.value = '';
            msgBox.textContent = 'تم تسجيل الموظف.';
            msgBox.className = 'notice-box success';
            renderList();
          }
        }
      }),
      msgBox
    ]);

    renderList();
    container.append(form, el('hr', { className: 'divider' }), el('h3', { className: 'section-title', textContent: 'سجل الموظفين' }), listWrap);
  }

  function renderAudit(container) {
    const logs = store.getRecords('audit_logs');
    container.appendChild(el('h2', { className: 'section-title', textContent: 'سجل التدقيق والعمليات' }));
    container.appendChild(el('p', { className: 'tabular', textContent: `عدد العمليات المسجلة: ${logs.length}` }));

    const listWrap = el('div', { className: 'list-stack' });
    if (logs.length === 0) {
      listWrap.appendChild(el('p', { textContent: 'لا توجد عمليات مسجلة حتى الآن.' }));
    } else {
      logs.slice().reverse().forEach((log) => {
        const dt = log.createdAt ? new Date(log.createdAt).toLocaleString('ar-YE') : 'غير محدد';
        listWrap.appendChild(
          el('div', { className: 'item-card' }, [
            el('h4', { textContent: sanitizeText(log.action) }),
            el('p', { textContent: `المستخدم: ${sanitizeText(log.user)}` }),
            el('p', { textContent: `التفاصيل: ${sanitizeText(log.details, 1000)}` }),
            el('p', { textContent: `التاريخ: ${dt}` })
          ])
        );
      });
    }
    container.appendChild(listWrap);
  }

  function renderPageContent() {
    appContent.replaceChildren();
    const allowed = PAGES_BY_ROLE[state.role] || [];
    if (!allowed.includes(state.selectedPage)) {
      appContent.appendChild(el('p', { textContent: 'القسم غير متاح' }));
      return;
    }

    switch (state.selectedPage) {
      case 'الرئيسية': renderDashboard(appContent); break;
      case 'المنتجات': renderProducts(appContent); break;
      case 'المبيعات': renderSales(appContent); break;
      case 'البقالات': renderCustomers(appContent); break;
      case 'الموزعين': renderDistributors(appContent); break;
      case 'التحصيلات': renderCollections(appContent); break;
      case 'العهدة': renderCustody(appContent); break;
      case 'المصروفات': renderExpenses(appContent); break;
      case 'التقارير': renderReports(appContent); break;
      case 'المخزون': renderInventory(appContent); break;
      case 'الفروع': renderBranches(appContent); break;
      case 'الموظفون': renderEmployees(appContent); break;
      case 'سجل التدقيق': renderAudit(appContent); break;
      default: appContent.appendChild(el('p', { textContent: 'القسم غير متاح' }));
    }
  }

  async function revalidateSessionFromServer() {
    if (!state.session || !state.role || !navigator.onLine) return;
    try {
      const { role } = await requireActiveRole();
      if (role !== state.role) {
        state.role = role;
        saveSession({ ...state.session, verifiedRole: role });
        renderAuthenticatedShell();
      }
    } catch (err) {
      if (err && err.isAccountAccess) {
        await safeSignOut();
        showLoginScreen();
        showAuthMessage(err.message || 'تم إيقاف الجلسة.', 'error');
      }
    }
  }

  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      revalidateSessionFromServer();
    }
  });
  window.addEventListener('online', () => {
    updateNetworkIndicator();
    revalidateSessionFromServer();
  });

  // Restore session on startup if valid
  (async function bootstrap() {
    updateNetworkIndicator();
    const saved = loadSession();
    if (!saved) {
      showLoginScreen();
      return;
    }
    state.session = saved;

    if (!navigator.onLine) {
      if (ALLOWED_ROLES.has(saved.verifiedRole)) {
        state.role = saved.verifiedRole;
        renderAuthenticatedShell();
        return;
      }
      await safeSignOut();
      showLoginScreen();
      return;
    }

    try {
      const { role } = await requireActiveRole();
      state.role = role;
      saveSession({ ...state.session, verifiedRole: role });
      renderAuthenticatedShell();
    } catch (err) {
      if (err && err.isAccountAccess) {
        await safeSignOut();
        showLoginScreen();
      } else if (ALLOWED_ROLES.has(saved.verifiedRole)) {
        state.role = saved.verifiedRole;
        renderAuthenticatedShell();
      } else {
        await safeSignOut();
        showLoginScreen();
      }
    }
  })();
})();
