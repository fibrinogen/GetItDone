(() => {
  const TOKEN_KEY = "getitdone_token";
  const THEME_KEY = "getitdone_theme";
  const PRIORITY_LABELS = {
    urgent: "Dringend",
    high: "Hoch",
    medium: "Mittel",
    low: "Niedrig",
  };
  const EFFORT_LABELS = {
    quick: "< 5 Min",
    deep: "Fokus nötig",
  };
  const URL_RE = /(https?:\/\/[^\s<>"']+)/gi;

  const state = {
    token: localStorage.getItem(TOKEN_KEY) || "",
    user: null,
    activeTab: "today",
    singleFocus: false,
    todayFiltersVisible: false,
    items: [],
    categories: [],
    users: [],
    adminUsers: [],
    editingItem: null,
    pendingFiles: [],
    pendingObjectUrls: [],
  };

  const el = (id) => document.getElementById(id);

  function applyTheme(mode) {
    const resolved =
      mode ||
      localStorage.getItem(THEME_KEY) ||
      (window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches
        ? "dark"
        : "light");
    document.documentElement.dataset.theme = resolved;
    const btn = el("theme-toggle-btn");
    if (btn) btn.textContent = resolved === "dark" ? "Hell" : "Dunkel";
  }

  function showToast(msg, actionLabel = "", onAction = null) {
    const box = el("global-toast");
    box.innerHTML = "";
    const txt = document.createElement("span");
    txt.textContent = msg;
    box.appendChild(txt);
    if (actionLabel && typeof onAction === "function") {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "toast-action";
      btn.textContent = actionLabel;
      btn.addEventListener("click", () => {
        box.classList.add("hidden");
        onAction();
      });
      box.appendChild(btn);
    }
    box.classList.remove("hidden");
    clearTimeout(showToast._timer);
    showToast._timer = setTimeout(() => box.classList.add("hidden"), actionLabel ? 5000 : 3500);
  }

  function isSameLocalDay(iso) {
    if (!iso) return false;
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return false;
    const now = new Date();
    return (
      d.getFullYear() === now.getFullYear() &&
      d.getMonth() === now.getMonth() &&
      d.getDate() === now.getDate()
    );
  }

  function buildDefaultPhotoTitle() {
    const now = new Date();
    const pad = (n) => String(n).padStart(2, "0");
    return `Foto ${pad(now.getDate())}.${pad(now.getMonth() + 1)}. ${pad(now.getHours())}:${pad(now.getMinutes())}`;
  }

  async function copyText(text) {
    const value = String(text ?? "");
    if (!value) return false;
    try {
      if (navigator.clipboard && window.isSecureContext) {
        await navigator.clipboard.writeText(value);
        return true;
      }
    } catch {
      // Fallback below (e.g. HTTP on LAN)
    }
    const ta = document.createElement("textarea");
    ta.value = value;
    ta.setAttribute("readonly", "");
    ta.style.cssText = "position:fixed;top:-9999px;left:-9999px;opacity:0;";
    document.body.appendChild(ta);
    ta.select();
    let ok = false;
    try {
      ok = document.execCommand("copy");
    } catch {
      ok = false;
    }
    ta.remove();
    return ok;
  }

  function renderEditorCalculations() {
    const box = el("item-calc-box");
    const list = el("item-calc-list");
    const applyBtn = el("item-calc-apply-btn");
    const math = window.GetItDoneMath;
    if (!math) {
      box.classList.add("hidden");
      return;
    }
    const entries = math.evaluateLines(el("item-body").value || "");
    const evalEntries = entries.filter((e) => e.kind === "eval");
    list.innerHTML = "";
    if (evalEntries.length === 0) {
      box.classList.add("hidden");
      return;
    }
    box.classList.remove("hidden");
    const hasUpdates = evalEntries.some((e) => e.needsUpdate);
    applyBtn.classList.toggle("hidden", !hasUpdates);

    for (const entry of evalEntries) {
      const row = document.createElement("div");
      row.className = "calc-row";
      const expr = document.createElement("span");
      expr.className = "calc-expr";
      expr.textContent = `${entry.expression} =`;
      const right = document.createElement("div");
      right.className = "calc-val-wrap";
      const val = document.createElement("strong");
      val.textContent = entry.formatted;
      const copyBtn = document.createElement("button");
      copyBtn.type = "button";
      copyBtn.className = "btn btn-sm";
      copyBtn.textContent = "Kopieren";
      copyBtn.addEventListener("click", async () => {
        const ok = await copyText(entry.formatted);
        showToast(ok ? `Ergebnis kopiert: ${entry.formatted}` : "Kopieren fehlgeschlagen.");
      });
      right.append(val, copyBtn);
      row.append(expr, right);
      list.appendChild(row);
    }
  }

  async function api(path, options = {}) {
    const headers = new Headers(options.headers || {});
    if (state.token) {
      headers.set("Authorization", `Bearer ${state.token}`);
    }
    if (options.body && !(options.body instanceof FormData) && !headers.has("Content-Type")) {
      headers.set("Content-Type", "application/json");
    }

    const res = await fetch(path, { ...options, headers });
    if (res.status === 401) {
      clearSession();
      throw new Error("Sitzung abgelaufen. Bitte neu anmelden.");
    }
    if (res.status === 204) {
      return null;
    }
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(data.detail || `Fehler (${res.status})`);
    }
    return data;
  }

  function clearSession() {
    state.token = "";
    state.user = null;
    localStorage.removeItem(TOKEN_KEY);
    el("main-view").classList.add("hidden");
    el("login-view").classList.remove("hidden");
  }

  function formatDueLocalInput(iso) {
    if (!iso) return "";
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return "";
    const pad = (n) => String(n).padStart(2, "0");
    return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
  }

  function formatDueDisplay(iso) {
    if (!iso) return "";
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return "";
    return d.toLocaleString("de-DE", {
      day: "2-digit",
      month: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
    });
  }

  function appendPlainTextWithLinks(container, text) {
    if (!text) return;
    let lastIndex = 0;
    URL_RE.lastIndex = 0;
    let match;
    while ((match = URL_RE.exec(text)) !== null) {
      if (match.index > lastIndex) {
        container.appendChild(document.createTextNode(text.slice(lastIndex, match.index)));
      }
      const rawUrl = match[0];
      const cleaned = rawUrl.replace(/[.,);:!?]+$/, "");
      const trailing = rawUrl.slice(cleaned.length);
      const a = document.createElement("a");
      a.href = cleaned;
      a.target = "_blank";
      a.rel = "noopener noreferrer";
      a.textContent = cleaned;
      container.appendChild(a);
      if (trailing) {
        container.appendChild(document.createTextNode(trailing));
      }
      lastIndex = match.index + rawUrl.length;
    }
    if (lastIndex < text.length) {
      container.appendChild(document.createTextNode(text.slice(lastIndex)));
    }
  }

  async function bootstrapSession() {
    if (!state.token) {
      clearSession();
      return;
    }
    try {
      const refreshed = await api("/api/auth/refresh", { method: "POST" });
      state.token = refreshed.token;
      state.user = refreshed.user;
      localStorage.setItem(TOKEN_KEY, refreshed.token);
      await enterMainView();
    } catch {
      clearSession();
    }
  }

  async function enterMainView() {
    el("login-view").classList.add("hidden");
    el("main-view").classList.remove("hidden");
    el("user-badge").textContent = `${state.user.display_name} (@${state.user.username})`;
    el("admin-tab-btn").classList.toggle("hidden", !state.user.is_admin);

    await Promise.all([loadCategories(), loadUsers()]);
    switchTab(state.activeTab);
  }

  async function loadCategories() {
    state.categories = await api("/api/categories");
    const select = el("filter-category");
    const prev = select.value;
    select.innerHTML = '<option value="">Alle Kategorien</option>';
    for (const cat of state.categories) {
      const opt = document.createElement("option");
      opt.value = String(cat.id);
      opt.textContent = cat.name;
      select.appendChild(opt);
    }
    select.value = prev;
    renderCategoriesTab();
  }

  async function loadUsers() {
    state.users = await api("/api/users");
  }

  async function loadAdminUsers() {
    if (!state.user?.is_admin) return;
    state.adminUsers = await api("/api/admin/users");
    renderAdminUsers();
  }

  async function loadItems() {
    const isToday = state.activeTab === "today";
    const isTodos = state.activeTab === "todos" || isToday;
    const params = new URLSearchParams();
    params.set("kind", isTodos ? "todo" : "note");
    params.set("scope", el("filter-scope").value);
    params.set("sort", el("filter-sort").value);

    const catId = el("filter-category").value;
    if (catId) params.set("category_id", catId);

    const prio = el("filter-priority").value;
    if (prio) params.set("priority", prio);

    const statusVal = el("filter-status").value;
    if (isTodos && statusVal && !isToday) params.set("status", statusVal);

    const effort = el("filter-effort").value;
    if (effort) params.set("effort", effort);

    const q = el("filter-query").value.trim();
    if (q) params.set("q", q);

    if (isToday) {
      params.set("focus", "true");
      params.set("parked", "false");
    } else if (isTodos) {
      const parkedMode = el("filter-parked").value;
      if (parkedMode === "active") params.set("parked", "false");
      else if (parkedMode === "parked") params.set("parked", "true");
      if (!el("filter-show-done").checked) {
        params.set("done", "false");
      }
    }

    state.items = await api(`/api/items?${params.toString()}`);
    renderItems();
  }

  function switchTab(tab) {
    state.activeTab = tab;
    document.querySelectorAll(".tab-btn").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.tab === tab);
    });

    const isItemTab = tab === "today" || tab === "todos" || tab === "notes";
    el("tab-items").classList.toggle("hidden", !isItemTab);
    el("tab-categories").classList.toggle("hidden", tab !== "categories");
    el("tab-admin").classList.toggle("hidden", tab !== "admin");
    el("tab-account").classList.toggle("hidden", tab !== "account");

    if (isItemTab) {
      const isToday = tab === "today";
      const isTodoKind = tab === "todos" || isToday;
      el("today-header-row").classList.toggle("hidden", !isToday);
      el("items-toolbar").classList.toggle("hidden", isToday && !state.todayFiltersVisible);
      el("show-done-wrap").classList.toggle("hidden", tab !== "todos");
      el("filter-status").classList.toggle("hidden", tab !== "todos");
      el("filter-parked").classList.toggle("hidden", tab !== "todos");
      el("filter-effort").classList.toggle("hidden", !isTodoKind);
      el("filter-sort").value = isTodoKind ? "priority" : "updated";
      el("quick-capture-input").placeholder =
        tab === "notes"
          ? "Schnell-Notiz festhalten (Enter speichert sofort)..."
          : tab === "today"
          ? "Schnell-Todo für Heute festhalten (Enter speichert sofort)..."
          : "Brain Dump: Todo sofort festhalten (Enter speichert sofort)...";
      loadItems().catch((err) => showToast(err.message));
    } else if (tab === "categories") {
      loadCategories().catch((err) => showToast(err.message));
    } else if (tab === "admin") {
      loadAdminUsers().catch((err) => showToast(err.message));
    }
  }

  function renderCard(item) {
    const card = document.createElement("article");
    card.className = `item-card prio-${item.priority}${item.done ? " is-done" : ""}`;

    const header = document.createElement("div");
    header.className = "item-header";

    if (item.kind === "todo") {
      const cb = document.createElement("input");
      cb.type = "checkbox";
      cb.checked = item.done;
      cb.title = "Erledigt umschalten";
      cb.addEventListener("change", async () => {
        const prevDone = item.done;
        const prevStatus = item.status || (prevDone ? "done" : "open");
        try {
          await api(`/api/items/${item.id}`, {
            method: "PATCH",
            body: JSON.stringify({ done: cb.checked }),
          });
          await loadItems();
          if (cb.checked) {
            showToast("Als erledigt markiert", "Rückgängig", async () => {
              await api(`/api/items/${item.id}`, {
                method: "PATCH",
                body: JSON.stringify({ status: prevStatus, done: false }),
              });
              await loadItems();
            });
          }
        } catch (err) {
          cb.checked = !cb.checked;
          showToast(err.message);
        }
      });
      header.appendChild(cb);
    }

    const titleWrap = document.createElement("div");
    titleWrap.className = "item-title-wrap";
    const titleEl = document.createElement("div");
    titleEl.className = "item-title";
    appendPlainTextWithLinks(titleEl, item.title);
    titleWrap.appendChild(titleEl);
    header.appendChild(titleWrap);

    const menu = document.createElement("details");
    menu.className = "card-menu";
    const summary = document.createElement("summary");
    summary.textContent = "⋮";
    summary.title = "Aktionen";
    const panel = document.createElement("div");
    panel.className = "card-menu-panel";

    const addMenuAction = (label, handler, isDanger = false) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = `card-menu-item${isDanger ? " is-danger" : ""}`;
      btn.textContent = label;
      btn.addEventListener("click", async () => {
        menu.open = false;
        await handler();
      });
      panel.appendChild(btn);
    };

    addMenuAction("Bearbeiten", () => openItemModal(item));
    if (item.kind === "todo") {
      const isInProgress = item.status === "in_progress";
      addMenuAction(
        isInProgress ? "Status: Offen" : "Status: In Arbeit",
        async () => {
          await api(`/api/items/${item.id}`, {
            method: "PATCH",
            body: JSON.stringify({ status: isInProgress ? "open" : "in_progress" }),
          });
          await loadItems();
        }
      );
      addMenuAction(
        item.is_focus ? "Aus Heute entfernen" : "Für Heute einplanen",
        async () => {
          await api(`/api/items/${item.id}`, {
            method: "PATCH",
            body: JSON.stringify({ is_focus: !item.is_focus }),
          });
          await loadItems();
        }
      );
      addMenuAction(
        item.is_parked ? "Aus Parkplatz holen" : "Auf Parkplatz schieben",
        async () => {
          await api(`/api/items/${item.id}`, {
            method: "PATCH",
            body: JSON.stringify({ is_parked: !item.is_parked }),
          });
          await loadItems();
        }
      );
    }
    if (item.can_manage_sharing) {
      addMenuAction(
        "Löschen",
        async () => {
          if (!confirm(`„${item.title}“ wirklich löschen?`)) return;
          await api(`/api/items/${item.id}`, { method: "DELETE" });
          await loadItems();
          showToast("Eintrag gelöscht.");
        },
        true
      );
    }

    menu.append(summary, panel);
    menu.addEventListener("toggle", () => {
      if (menu.open) {
        document.querySelectorAll("details.card-menu[open]").forEach((other) => {
          if (other !== menu) other.open = false;
        });
      }
      card.classList.toggle("is-menu-open", menu.open);
    });
    header.appendChild(menu);
    card.appendChild(header);

    if (item.body) {
      const bodyEl = document.createElement("div");
      bodyEl.className = "item-body is-collapsed";
      appendPlainTextWithLinks(bodyEl, item.body);
      card.appendChild(bodyEl);

      const toggleBtn = document.createElement("button");
      toggleBtn.type = "button";
      toggleBtn.className = "link-toggle-btn hidden";
      toggleBtn.textContent = "Mehr anzeigen";

      const toggleExpand = () => {
        const collapsed = bodyEl.classList.toggle("is-collapsed");
        toggleBtn.textContent = collapsed ? "Mehr anzeigen" : "Weniger anzeigen";
      };
      toggleBtn.addEventListener("click", toggleExpand);
      bodyEl.addEventListener("click", (e) => {
        if (e.target.closest("a") || toggleBtn.classList.contains("hidden")) return;
        toggleExpand();
      });
      card.appendChild(toggleBtn);

      requestAnimationFrame(() => {
        if (bodyEl.scrollHeight > bodyEl.clientHeight + 2) {
          toggleBtn.classList.remove("hidden");
        } else {
          bodyEl.classList.remove("is-collapsed");
        }
      });
    }

    const math = window.GetItDoneMath;
    if (math) {
      const calcText = [item.title, item.body].filter(Boolean).join("\n");
      const calcResults = math.evaluateLines(calcText).filter((e) => e.kind === "eval");
      if (calcResults.length > 0) {
        const calcRow = document.createElement("div");
        calcRow.className = "calc-badge-row";
        for (const entry of calcResults) {
          const btn = document.createElement("button");
          btn.type = "button";
          btn.className = "badge badge-calc";
          btn.title = "Ergebnis in Zwischenablage kopieren";
          btn.textContent =
            calcResults.length === 1
              ? `= ${entry.formatted} (Kopieren)`
              : `${entry.expression} = ${entry.formatted}`;
          btn.addEventListener("click", async (e) => {
            e.stopPropagation();
            const ok = await copyText(entry.formatted);
            showToast(ok ? `Ergebnis kopiert: ${entry.formatted}` : "Kopieren fehlgeschlagen.");
          });
          calcRow.appendChild(btn);
        }
        card.appendChild(calcRow);
      }
    }

    if (item.kind === "todo" && item.subtasks && item.subtasks.length > 0) {
      const subBox = document.createElement("div");
      subBox.className = "subtasks-box";
      item.subtasks.forEach((sub, idx) => {
        const row = document.createElement("label");
        row.className = `subtask-row${sub.done ? " is-done" : ""}`;
        const scb = document.createElement("input");
        scb.type = "checkbox";
        scb.checked = sub.done;
        scb.addEventListener("change", async () => {
          const nextSubtasks = item.subtasks.map((s, i) => ({
            title: s.title,
            done: i === idx ? scb.checked : s.done,
          }));
          try {
            await api(`/api/items/${item.id}`, {
              method: "PATCH",
              body: JSON.stringify({ subtasks: nextSubtasks }),
            });
            await loadItems();
            if (!item.done && nextSubtasks.every((s) => s.done)) {
              showToast("Alle Schritte erledigt!", "Todo abschließen", async () => {
                await api(`/api/items/${item.id}`, {
                  method: "PATCH",
                  body: JSON.stringify({ done: true }),
                });
                await loadItems();
              });
            }
          } catch (err) {
            scb.checked = !scb.checked;
            showToast(err.message);
          }
        });
        const stxt = document.createElement("span");
        stxt.textContent = sub.title;
        row.append(scb, stxt);
        subBox.appendChild(row);
      });
      card.appendChild(subBox);
    }

    const badges = document.createElement("div");
    badges.className = "badges-row";

    if (item.kind === "todo" && item.status === "in_progress") {
      const sp = document.createElement("span");
      sp.className = "badge badge-in-progress";
      sp.textContent = "In Arbeit";
      badges.appendChild(sp);
    }

    if (item.is_parked) {
      const pb = document.createElement("span");
      pb.className = "badge badge-parked";
      pb.textContent = "Parkplatz";
      badges.appendChild(pb);
    }

    if (item.due_at) {
      const dueDate = new Date(item.due_at);
      const overdue = !item.done && !Number.isNaN(dueDate.getTime()) && dueDate.getTime() < Date.now();
      const db = document.createElement("span");
      db.className = `badge ${overdue ? "badge-overdue" : "badge-due"}`;
      db.textContent = `${overdue ? "Überfällig: " : "Fällig: "}${formatDueDisplay(item.due_at)}`;
      badges.appendChild(db);
    }

    if (item.effort === "quick") {
      const eb = document.createElement("span");
      eb.className = "badge badge-quick";
      eb.textContent = "< 5 Min";
      badges.appendChild(eb);
    }

    if (item.subtasks && item.subtasks.length > 0) {
      const doneCount = item.subtasks.filter((s) => s.done).length;
      const sb = document.createElement("span");
      sb.className = "badge badge-neutral";
      sb.textContent = `${doneCount}/${item.subtasks.length}`;
      badges.appendChild(sb);
    }

    const visibleCats = item.categories.slice(0, 2);
    for (const cat of visibleCats) {
      const cb = document.createElement("span");
      cb.className = "badge badge-cat";
      cb.style.backgroundColor = cat.color;
      cb.textContent = cat.name;
      badges.appendChild(cb);
    }
    if (item.categories.length > 2) {
      const more = document.createElement("span");
      more.className = "badge badge-neutral";
      more.textContent = `+${item.categories.length - 2}`;
      badges.appendChild(more);
    }

    if (item.assignee) {
      const ab = document.createElement("span");
      ab.className = "badge badge-neutral";
      ab.textContent = `→ ${item.assignee.display_name}`;
      badges.appendChild(ab);
    }

    if (badges.childElementCount > 0) {
      card.appendChild(badges);
    }

    if (item.attachments.length > 0) {
      const thumbs = document.createElement("div");
      thumbs.className = "thumbs-row";
      for (const att of item.attachments) {
        const wrap = document.createElement("div");
        wrap.className = "thumb-wrap";
        const img = document.createElement("img");
        img.src = att.url;
        img.alt = att.original_name;
        img.loading = "lazy";
        img.addEventListener("click", () => openImagePreview(att));
        wrap.appendChild(img);
        thumbs.appendChild(wrap);
      }
      card.appendChild(thumbs);
    }

    return card;
  }

  function renderItems() {
    const list = el("items-list");
    const doneSection = el("today-done-section");
    const doneList = el("today-done-list");
    const empty = el("items-empty");
    list.innerHTML = "";
    doneList.innerHTML = "";

    const isToday = state.activeTab === "today";
    let primaryItems = state.items;
    let doneTodayItems = [];

    if (isToday) {
      primaryItems = state.items.filter((i) => !i.done);
      doneTodayItems = state.items.filter((i) => i.done && isSameLocalDay(i.updated_at));
      const count = primaryItems.length;
      el("today-banner-text").textContent = count > 3
        ? `Fokus heute: ${count} offen (Tipp: max. 3 halten den Kopf frei)`
        : `Fokus heute: ${count} / 3 Aufgaben${doneTodayItems.length ? ` • ${doneTodayItems.length} heute geschafft` : ""}`;
      el("single-focus-btn").textContent = state.singleFocus ? "Alle 3 zeigen" : "Einzel-Fokus";
      if (state.singleFocus && primaryItems.length > 1) {
        primaryItems = [primaryItems[0]];
      }
    }

    for (const item of primaryItems) {
      list.appendChild(renderCard(item));
    }

    if (isToday && doneTodayItems.length > 0) {
      doneSection.classList.remove("hidden");
      el("today-done-heading").textContent = `Heute geschafft (${doneTodayItems.length})`;
      for (const item of doneTodayItems) {
        doneList.appendChild(renderCard(item));
      }
    } else {
      doneSection.classList.add("hidden");
    }

    empty.classList.toggle("hidden", primaryItems.length > 0 || doneTodayItems.length > 0);
  }

  function openImagePreview(att) {
    el("image-modal-name").textContent = att.original_name;
    el("image-modal-img").src = att.url;
    el("image-modal").showModal();
  }

  function addSubtaskEditorRow(title = "", done = false) {
    const list = el("item-subtasks-list");
    const row = document.createElement("div");
    row.className = "subtask-edit-row";

    const cb = document.createElement("input");
    cb.type = "checkbox";
    cb.checked = done;

    const input = document.createElement("input");
    input.type = "text";
    input.maxLength = 200;
    input.placeholder = "Kleiner nächster Schritt...";
    input.value = title;

    const rm = document.createElement("button");
    rm.type = "button";
    rm.className = "btn btn-sm";
    rm.textContent = "×";
    rm.addEventListener("click", () => row.remove());

    row.append(cb, input, rm);
    list.appendChild(row);
  }

  function openItemModal(item = null) {
    state.editingItem = item;
    clearPendingFiles();
    el("item-form-error").classList.add("hidden");
    el("item-image-files").value = "";

    const isNew = !item;
    el("item-modal-title").textContent = isNew ? "Neuer Eintrag" : "Eintrag bearbeiten";
    el("item-kind").value = item ? item.kind : (state.activeTab === "notes" ? "note" : "todo");
    el("item-priority").value = item ? item.priority : "medium";
    el("item-title").value = item ? item.title : "";
    el("item-body").value = item ? item.body : "";
    const resolvedStatus = item
      ? item.is_parked
        ? "parked"
        : (item.status || (item.done ? "done" : "open"))
      : "open";
    el("item-status").value = resolvedStatus;
    el("item-is-shared").checked = item ? item.is_shared : false;
    el("item-effort").value = item?.effort || "";
    el("item-is-focus").checked = item ? item.is_focus : (isNew && state.activeTab === "today");
    el("item-due-at").value = item?.due_at ? formatDueLocalInput(item.due_at) : "";
    el("item-advanced-details").open = false;

    el("item-subtasks-list").innerHTML = "";
    if (item && item.subtasks) {
      for (const sub of item.subtasks) {
        addSubtaskEditorRow(sub.title, sub.done);
      }
    }

    const canShare = !item || item.can_manage_sharing;
    el("item-sharing-section").classList.toggle("hidden", !canShare);
    el("item-delete-btn").classList.toggle("hidden", isNew || !canShare);

    // Categories chips
    const selectedCats = new Set(item ? item.categories.map((c) => c.id) : []);
    const catPicker = el("item-categories-picker");
    catPicker.innerHTML = "";
    for (const cat of state.categories) {
      const lbl = document.createElement("label");
      lbl.className = "chip-check";
      const cb = document.createElement("input");
      cb.type = "checkbox";
      cb.value = String(cat.id);
      cb.checked = selectedCats.has(cat.id);
      const applyChipColor = () => {
        lbl.style.borderColor = cat.color;
        lbl.style.backgroundColor = cb.checked ? `${cat.color}22` : "#f8fafc";
      };
      applyChipColor();
      cb.addEventListener("change", applyChipColor);
      const dot = document.createElement("span");
      dot.style.cssText = `width:12px;height:12px;border-radius:50%;background:${cat.color};display:inline-block;flex-shrink:0;`;
      lbl.append(cb, dot, document.createTextNode(cat.name));
      catPicker.appendChild(lbl);
    }

    // Assignee dropdown
    const assigneeSelect = el("item-assignee");
    assigneeSelect.innerHTML = '<option value="">Niemand</option>';
    for (const u of state.users) {
      const opt = document.createElement("option");
      opt.value = String(u.id);
      opt.textContent = `${u.display_name} (@${u.username})`;
      assigneeSelect.appendChild(opt);
    }
    assigneeSelect.value = item?.assignee ? String(item.assignee.id) : "";

    // Specific shared users chips
    const selectedShares = new Set(item ? item.shared_users.map((u) => u.id) : []);
    const ownerId = item ? item.owner.id : state.user.id;
    const sharePicker = el("item-share-users-picker");
    sharePicker.innerHTML = "";
    for (const u of state.users) {
      if (u.id === ownerId) continue;
      const lbl = document.createElement("label");
      lbl.className = "chip-check";
      const cb = document.createElement("input");
      cb.type = "checkbox";
      cb.value = String(u.id);
      cb.checked = selectedShares.has(u.id);
      lbl.append(cb, document.createTextNode(u.display_name));
      sharePicker.appendChild(lbl);
    }

    renderModalImages(item ? item.attachments : []);
    renderEditorCalculations();
    updateKindVisibility();
    el("item-modal").showModal();
  }

  function updateKindVisibility() {
    const isTodo = el("item-kind").value === "todo";
    el("item-done-wrap").classList.toggle("hidden", !isTodo);
    el("item-focus-wrap").classList.toggle("hidden", !isTodo);
    el("item-effort-wrap").classList.toggle("hidden", !isTodo);
    el("item-due-wrap").classList.toggle("hidden", !isTodo);
    el("item-subtasks-section").classList.toggle("hidden", !isTodo);
  }

  function setPasteStatus(msg, isError = false) {
    const box = el("item-paste-status");
    if (!msg) {
      box.textContent = "";
      box.classList.add("hidden");
      box.style.color = "";
      return;
    }
    box.textContent = msg;
    box.classList.remove("hidden");
    box.style.color = isError ? "var(--danger)" : "var(--primary)";
  }

  function clearPendingFiles() {
    for (const url of state.pendingObjectUrls) {
      URL.revokeObjectURL(url);
    }
    state.pendingFiles = [];
    state.pendingObjectUrls = [];
    setPasteStatus("");
    renderPendingImages();
  }

  async function isSupportedImageFile(file) {
    if (!file) return false;
    if (file.type && file.type.startsWith("image/")) return true;
    if (/\.(png|jpe?g|gif|webp)$/i.test(file.name || "")) return true;
    try {
      const buf = new Uint8Array(await file.slice(0, 12).arrayBuffer());
      if (buf.length >= 8 && buf[0] === 0x89 && buf[1] === 0x50 && buf[2] === 0x4e && buf[3] === 0x47) return true; // PNG
      if (buf.length >= 3 && buf[0] === 0xff && buf[1] === 0xd8 && buf[2] === 0xff) return true; // JPEG
      if (buf.length >= 6 && buf[0] === 0x47 && buf[1] === 0x49 && buf[2] === 0x46) return true; // GIF
      if (buf.length >= 12 && buf[0] === 0x52 && buf[1] === 0x49 && buf[8] === 0x57 && buf[9] === 0x45) return true; // WEBP
    } catch {
      // ignore
    }
    return false;
  }

  function dataUrlToFile(dataUrl, index) {
    const cleaned = dataUrl.trim();
    const commaIdx = cleaned.indexOf(",");
    if (commaIdx === -1) return null;
    const header = cleaned.slice(0, commaIdx);
    const body = cleaned.slice(commaIdx + 1).replace(/\s+/g, "");
    const match = /^data:(image\/(?:png|jpeg|jpg|gif|webp))(?:;[^;]*)?;base64$/i.exec(header);
    if (!match) return null;
    const mime = match[1].toLowerCase() === "image/jpg" ? "image/jpeg" : match[1].toLowerCase();
    const bin = atob(body);
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i += 1) bytes[i] = bin.charCodeAt(i);
    const ext = mime.split("/")[1] || "png";
    return new File([bytes], `pasted-${Date.now()}-${index}.${ext}`, { type: mime });
  }

  async function addImageFiles(fileList) {
    let added = 0;
    for (const rawFile of fileList) {
      if (!(await isSupportedImageFile(rawFile))) continue;
      const ext = (rawFile.type && rawFile.type.split("/")[1]) || "png";
      const file = rawFile.name
        ? rawFile
        : new File([rawFile], `pasted-${Date.now()}.${ext}`, {
            type: rawFile.type || "image/png",
          });
      state.pendingFiles.push(file);
      state.pendingObjectUrls.push(URL.createObjectURL(file));
      added += 1;
    }
    if (added > 0) {
      renderPendingImages();
    }
    return added;
  }

  function renderPendingImages() {
    const container = el("item-pending-images");
    container.innerHTML = "";
    state.pendingFiles.forEach((file, idx) => {
      const wrap = document.createElement("div");
      wrap.className = "thumb-wrap";
      const img = document.createElement("img");
      img.src = state.pendingObjectUrls[idx];
      img.alt = file.name || "Eingefügtes Bild";
      img.title = `${file.name} (noch nicht hochgeladen)`;

      const delBtn = document.createElement("button");
      delBtn.type = "button";
      delBtn.className = "thumb-del";
      delBtn.textContent = "×";
      delBtn.title = "Auswahl entfernen";
      delBtn.addEventListener("click", () => {
        URL.revokeObjectURL(state.pendingObjectUrls[idx]);
        state.pendingFiles.splice(idx, 1);
        state.pendingObjectUrls.splice(idx, 1);
        renderPendingImages();
      });

      wrap.append(img, delBtn);
      container.appendChild(wrap);
    });
  }

  function renderModalImages(attachments) {
    const container = el("item-existing-images");
    container.innerHTML = "";
    for (const att of attachments) {
      const wrap = document.createElement("div");
      wrap.className = "thumb-wrap";
      const img = document.createElement("img");
      img.src = att.url;
      img.alt = att.original_name;
      img.addEventListener("click", () => openImagePreview(att));

      const delBtn = document.createElement("button");
      delBtn.type = "button";
      delBtn.className = "thumb-del";
      delBtn.textContent = "×";
      delBtn.title = "Bild entfernen";
      delBtn.addEventListener("click", async () => {
        try {
          await api(`/api/images/${att.id}`, { method: "DELETE" });
          if (state.editingItem) {
            state.editingItem.attachments = state.editingItem.attachments.filter(
              (a) => a.id !== att.id
            );
            renderModalImages(state.editingItem.attachments);
          }
          await loadItems();
        } catch (err) {
          showToast(err.message);
        }
      });

      wrap.append(img, delBtn);
      container.appendChild(wrap);
    }
  }

  function renderCategoriesTab() {
    const list = el("categories-list");
    list.innerHTML = "";
    if (state.categories.length === 0) {
      list.innerHTML = '<div class="muted">Noch keine Kategorien vorhanden.</div>';
      return;
    }
    for (const cat of state.categories) {
      const row = document.createElement("div");
      row.className = "list-row";
      const left = document.createElement("div");
      left.className = "badges-row";
      const badge = document.createElement("span");
      badge.className = "badge badge-cat";
      badge.style.backgroundColor = cat.color;
      badge.textContent = cat.name;
      left.appendChild(badge);

      const actions = document.createElement("div");
      actions.className = "badges-row";
      const del = document.createElement("button");
      del.type = "button";
      del.className = "btn btn-sm";
      del.textContent = "Löschen";
      del.addEventListener("click", async () => {
        try {
          await api(`/api/categories/${cat.id}`, { method: "DELETE" });
          await loadCategories();
          showToast("Kategorie gelöscht.");
        } catch (err) {
          showToast(err.message);
        }
      });
      actions.appendChild(del);
      row.append(left, actions);
      list.appendChild(row);
    }
  }

  function renderAdminUsers() {
    const list = el("admin-users-list");
    list.innerHTML = "";
    for (const u of state.adminUsers) {
      const row = document.createElement("div");
      row.className = "list-row";

      const info = document.createElement("div");
      info.innerHTML = "";
      const nameStrong = document.createElement("strong");
      nameStrong.textContent = `${u.display_name} (@${u.username})`;
      const meta = document.createElement("div");
      meta.className = "muted";
      meta.textContent = `${u.is_admin ? "Admin" : "Benutzer"} • ${u.is_active ? "Aktiv" : "Deaktiviert"}`;
      info.append(nameStrong, meta);

      const actions = document.createElement("div");
      actions.className = "badges-row";

      const toggleActive = document.createElement("button");
      toggleActive.type = "button";
      toggleActive.className = "btn btn-sm";
      toggleActive.textContent = u.is_active ? "Deaktivieren" : "Aktivieren";
      toggleActive.addEventListener("click", async () => {
        try {
          await api(`/api/admin/users/${u.id}`, {
            method: "PATCH",
            body: JSON.stringify({ is_active: !u.is_active }),
          });
          await Promise.all([loadAdminUsers(), loadUsers()]);
        } catch (err) {
          showToast(err.message);
        }
      });

      const resetPw = document.createElement("button");
      resetPw.type = "button";
      resetPw.className = "btn btn-sm";
      resetPw.textContent = "Passwort setzen";
      resetPw.addEventListener("click", async () => {
        const newPw = prompt(`Neues Passwort für ${u.username} (mind. 6 Zeichen):`);
        if (!newPw) return;
        try {
          await api(`/api/admin/users/${u.id}`, {
            method: "PATCH",
            body: JSON.stringify({ password: newPw }),
          });
          showToast(`Passwort für ${u.username} aktualisiert.`);
        } catch (err) {
          showToast(err.message);
        }
      });

      actions.append(toggleActive, resetPw);
      row.append(info, actions);
      list.appendChild(row);
    }
  }

  // Event wiring
  el("login-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    el("login-error").classList.add("hidden");
    try {
      const res = await api("/api/auth/login", {
        method: "POST",
        body: JSON.stringify({
          username: el("login-username").value.trim(),
          password: el("login-password").value,
        }),
      });
      state.token = res.token;
      state.user = res.user;
      localStorage.setItem(TOKEN_KEY, res.token);
      el("login-password").value = "";
      await enterMainView();
    } catch (err) {
      el("login-error").textContent = err.message;
      el("login-error").classList.remove("hidden");
    }
  });

  el("logout-btn").addEventListener("click", async () => {
    try {
      await api("/api/auth/logout", { method: "POST" });
    } catch {
      // ignore
    }
    clearSession();
  });

  document.querySelectorAll(".tab-btn").forEach((btn) => {
    btn.addEventListener("click", () => switchTab(btn.dataset.tab));
  });

  ["filter-scope", "filter-category", "filter-priority", "filter-status", "filter-effort", "filter-parked", "filter-sort", "filter-show-done"].forEach(
    (id) => el(id).addEventListener("change", () => loadItems().catch((e) => showToast(e.message)))
  );

  let searchTimer;
  el("filter-query").addEventListener("input", () => {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => loadItems().catch((e) => showToast(e.message)), 220);
  });

  el("quick-capture-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const input = el("quick-capture-input");
    const title = input.value.trim();
    if (!title) return;
    const isNote = state.activeTab === "notes";
    try {
      await api("/api/items", {
        method: "POST",
        body: JSON.stringify({
          kind: isNote ? "note" : "todo",
          title,
          is_focus: state.activeTab === "today",
          priority: "medium",
        }),
      });
      input.value = "";
      await loadItems();
      showToast(isNote ? "Notiz gespeichert." : "Todo gespeichert.");
    } catch (err) {
      showToast(err.message);
    }
  });

  el("theme-toggle-btn").addEventListener("click", () => {
    const current = document.documentElement.dataset.theme === "dark" ? "dark" : "light";
    const next = current === "dark" ? "light" : "dark";
    localStorage.setItem(THEME_KEY, next);
    applyTheme(next);
  });

  el("single-focus-btn").addEventListener("click", () => {
    state.singleFocus = !state.singleFocus;
    renderItems();
  });

  el("today-filters-toggle").addEventListener("click", () => {
    state.todayFiltersVisible = !state.todayFiltersVisible;
    el("items-toolbar").classList.toggle("hidden", !state.todayFiltersVisible);
  });

  el("new-item-btn").addEventListener("click", () => openItemModal(null));
  el("item-clear-due-btn").addEventListener("click", () => {
    el("item-due-at").value = "";
  });
  el("item-add-subtask-btn").addEventListener("click", () => addSubtaskEditorRow("", false));
  el("item-is-focus").addEventListener("change", () => {
    if (el("item-is-focus").checked && el("item-status").value === "parked") {
      el("item-status").value = "open";
    }
  });
  el("item-status").addEventListener("change", () => {
    if (el("item-status").value === "parked") {
      el("item-is-focus").checked = false;
    }
  });
  el("item-kind").addEventListener("change", updateKindVisibility);
  el("item-modal-close").addEventListener("click", () => {
    clearPendingFiles();
    el("item-modal").close();
  });
  el("item-cancel-btn").addEventListener("click", () => {
    clearPendingFiles();
    el("item-modal").close();
  });
  el("image-modal-close").addEventListener("click", () => el("image-modal").close());

  el("item-image-files").addEventListener("change", async (e) => {
    const added = await addImageFiles(Array.from(e.target.files || []));
    if (added > 0) setPasteStatus(`${added} Bild(er) ausgewählt.`);
    el("item-image-files").value = "";
  });

  async function handleClipboardDataTransfer(dt, reportIfEmpty = false) {
    if (!dt) return false;
    // Read all clipboardData entries synchronously before any await (browsers clear DataTransfer afterward)
    const types = Array.from(dt.types || []);
    const candidateFiles = [];
    if (dt.items) {
      for (const item of dt.items) {
        if (item.kind === "file") {
          const f = item.getAsFile();
          if (f) candidateFiles.push(f);
        }
      }
    }
    if (candidateFiles.length === 0 && dt.files) {
      for (const f of dt.files) candidateFiles.push(f);
    }
    const html = types.includes("text/html") ? dt.getData("text/html") || "" : "";

    let added = await addImageFiles(candidateFiles);
    let sawLocalFileRef = false;
    let sawRemoteImgUrl = "";

    if (added === 0 && html) {
      const doc = new DOMParser().parseFromString(html, "text/html");
      const imgs = Array.from(doc.querySelectorAll("img"));
      const dataFiles = [];
      imgs.forEach((img, idx) => {
        const src = img.getAttribute("src") || "";
        if (src.startsWith("data:image/")) {
          const f = dataUrlToFile(src, idx);
          if (f) dataFiles.push(f);
        } else if (src.startsWith("file://")) {
          sawLocalFileRef = true;
        } else if (/^https?:\/\//i.test(src)) {
          sawRemoteImgUrl = src;
        }
      });
      if (dataFiles.length > 0) {
        added += await addImageFiles(dataFiles);
      }
    }

    if (added > 0) {
      setPasteStatus(`${added} Bild(er) aus Zwischenablage übernommen.`);
      return true;
    }

    if (sawLocalFileRef) {
      setPasteStatus(
        "Quell-App hat nur einen lokalen Dateipfad (file://) kopiert – Browser blockieren den Zugriff. Bitte Drag & Drop oder Dateiauswahl nutzen.",
        true
      );
      return false;
    }

    if (sawRemoteImgUrl) {
      try {
        const resp = await fetch(sawRemoteImgUrl);
        if (resp.ok) {
          const blob = await resp.blob();
          const f = new File([blob], `pasted-${Date.now()}.png`, { type: blob.type || "image/png" });
          const fetchedAdded = await addImageFiles([f]);
          if (fetchedAdded > 0) {
            setPasteStatus(`${fetchedAdded} Bild(er) aus URL geladen.`);
            return true;
          }
        }
      } catch {
        setPasteStatus(
          "Zwischenablage enthält nur eine Bild-URL ohne Bilddaten (CORS blockiert direkten Abruf). Bitte Bild lokal speichern oder Drag & Drop nutzen.",
          true
        );
        return false;
      }
    }

    if (reportIfEmpty) {
      const typeInfo = types.length ? types.join(", ") : "keine";
      setPasteStatus(
        `Kein Bild in der Zwischenablage erkannt (Typen: ${typeInfo}). Tipp: In Joplin/Immich ggf. 'Bild speichern' oder Screenshot-Tool nutzen.`,
        true
      );
    }
    return false;
  }

  const pasteBox = el("item-paste-box");

  pasteBox.addEventListener("paste", async (e) => {
    e.preventDefault();
    await handleClipboardDataTransfer(e.clipboardData, true);
    pasteBox.innerHTML = "";
  });

  pasteBox.addEventListener("input", () => {
    // Prevent accidental text entry in the image paste box
    pasteBox.innerHTML = "";
  });

  document.addEventListener("paste", async (e) => {
    if (!el("item-modal").open) return;
    if (e.target === pasteBox || pasteBox.contains(e.target)) return;
    const dt = e.clipboardData;
    if (!dt) return;
    const hasNonText =
      (dt.files && dt.files.length > 0) ||
      (dt.items && Array.from(dt.items).some((it) => it.kind === "file"));
    const hasPlainText = Boolean(dt.getData("text/plain"));
    if (hasNonText && !hasPlainText) {
      e.preventDefault();
    }
    const isTextInput =
      e.target && (e.target.tagName === "TEXTAREA" || e.target.tagName === "INPUT");
    await handleClipboardDataTransfer(dt, !isTextInput);
  });

  el("item-paste-btn").addEventListener("click", async () => {
    if (!navigator.clipboard || !navigator.clipboard.read) {
      setPasteStatus(
        "Über HTTP blockiert der Browser den Button-Zugriff – bitte in das Feld darunter klicken und Strg+V (oder Rechtsklick → Einfügen) nutzen.",
        true
      );
      pasteBox.focus();
      return;
    }
    try {
      const clipItems = await navigator.clipboard.read();
      const files = [];
      let idx = 0;
      for (const item of clipItems) {
        const imgType = item.types.find((t) => t.startsWith("image/"));
        if (imgType) {
          const blob = await item.getType(imgType);
          const ext = imgType.split("/")[1] || "png";
          files.push(new File([blob], `clipboard-${Date.now()}-${idx++}.${ext}`, { type: imgType }));
        } else if (item.types.includes("text/html")) {
          const htmlBlob = await item.getType("text/html");
          const html = await htmlBlob.text();
          const doc = new DOMParser().parseFromString(html, "text/html");
          doc.querySelectorAll("img").forEach((img) => {
            const src = img.getAttribute("src") || "";
            if (src.startsWith("data:image/")) {
              const f = dataUrlToFile(src, idx++);
              if (f) files.push(f);
            }
          });
        }
      }
      if (files.length === 0) {
        setPasteStatus("Kein unterstütztes Bild in der Zwischenablage gefunden.", true);
        return;
      }
      const added = await addImageFiles(files);
      if (added > 0) {
        setPasteStatus(`${added} Bild(er) aus Zwischenablage übernommen.`);
      } else {
        setPasteStatus("Bildformat nicht unterstützt (erlaubt: PNG, JPEG, GIF, WebP).", true);
      }
    } catch {
      setPasteStatus(
        "Zugriff auf Zwischenablage verweigert – bitte direkt Strg+V im Dialog drücken.",
        true
      );
    }
  });

  const dropzone = el("item-image-dropzone");
  dropzone.addEventListener("dragover", (e) => {
    e.preventDefault();
    dropzone.classList.add("is-dragover");
  });
  dropzone.addEventListener("dragleave", () => {
    dropzone.classList.remove("is-dragover");
  });
  dropzone.addEventListener("drop", async (e) => {
    e.preventDefault();
    dropzone.classList.remove("is-dragover");
    if (e.dataTransfer?.files?.length) {
      const added = await addImageFiles(Array.from(e.dataTransfer.files));
      if (added > 0) setPasteStatus(`${added} Bild(er) übernommen.`);
    }
  });

  el("item-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    el("item-form-error").classList.add("hidden");

    const categoryIds = Array.from(
      el("item-categories-picker").querySelectorAll("input:checked")
    ).map((cb) => Number(cb.value));

    const assigneeVal = el("item-assignee").value;
    const assigneeId = assigneeVal ? Number(assigneeVal) : null;

    const effortVal = el("item-effort").value || null;
    const dueInput = el("item-due-at").value;
    const dueAtIso = dueInput ? new Date(dueInput).toISOString() : null;
    const subtasks = Array.from(el("item-subtasks-list").querySelectorAll(".subtask-edit-row"))
      .map((row) => ({
        done: row.querySelector('input[type="checkbox"]').checked,
        title: row.querySelector('input[type="text"]').value.trim(),
      }))
      .filter((s) => s.title.length > 0);

    const rawStatus = el("item-status").value;
    const isParked = rawStatus === "parked";
    const itemStatus = isParked ? "open" : rawStatus;
    let title = el("item-title").value.trim();
    const hasImages =
      state.pendingFiles.length > 0 ||
      Boolean(state.editingItem && state.editingItem.attachments && state.editingItem.attachments.length > 0);
    if (!title) {
      if (hasImages) {
        title = buildDefaultPhotoTitle();
      } else {
        el("item-form-error").textContent = "Bitte einen Titel eingeben oder ein Bild anhängen.";
        el("item-form-error").classList.remove("hidden");
        return;
      }
    }

    const payload = {
      kind: el("item-kind").value,
      title,
      body: el("item-body").value,
      priority: el("item-priority").value,
      status: itemStatus,
      done: itemStatus === "done",
      is_focus: isParked ? false : el("item-is-focus").checked,
      is_parked: isParked,
      effort: effortVal,
      due_at: dueAtIso,
      subtasks,
      category_ids: categoryIds,
      assignee_id: assigneeId,
    };

    if (state.editingItem) {
      payload.clear_assignee = assigneeId === null;
      payload.clear_effort = effortVal === null;
      payload.clear_due_at = dueAtIso === null;
      if (state.editingItem.can_manage_sharing) {
        payload.is_shared = el("item-is-shared").checked;
        payload.shared_user_ids = Array.from(
          el("item-share-users-picker").querySelectorAll("input:checked")
        ).map((cb) => Number(cb.value));
      }
    } else {
      payload.is_shared = el("item-is-shared").checked;
      payload.shared_user_ids = Array.from(
        el("item-share-users-picker").querySelectorAll("input:checked")
      ).map((cb) => Number(cb.value));
    }

    try {
      const saved = state.editingItem
        ? await api(`/api/items/${state.editingItem.id}`, {
            method: "PATCH",
            body: JSON.stringify(payload),
          })
        : await api("/api/items", {
            method: "POST",
            body: JSON.stringify(payload),
          });

      for (const file of state.pendingFiles) {
        const fd = new FormData();
        fd.append("file", file, file.name || "pasted-image.png");
        await api(`/api/items/${saved.id}/images`, {
          method: "POST",
          body: fd,
        });
      }

      clearPendingFiles();
      el("item-modal").close();
      await loadItems();
      showToast("Gespeichert.");
    } catch (err) {
      el("item-form-error").textContent = err.message;
      el("item-form-error").classList.remove("hidden");
    }
  });

  el("item-delete-btn").addEventListener("click", async () => {
    if (!state.editingItem) return;
    if (!confirm("Diesen Eintrag wirklich löschen?")) return;
    try {
      await api(`/api/items/${state.editingItem.id}`, { method: "DELETE" });
      el("item-modal").close();
      await loadItems();
      showToast("Eintrag gelöscht.");
    } catch (err) {
      showToast(err.message);
    }
  });

  el("category-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
      await api("/api/categories", {
        method: "POST",
        body: JSON.stringify({
          name: el("category-name").value.trim(),
          color: el("category-color").value,
        }),
      });
      el("category-name").value = "";
      await loadCategories();
      showToast("Kategorie angelegt.");
    } catch (err) {
      showToast(err.message);
    }
  });

  el("admin-user-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
      await api("/api/admin/users", {
        method: "POST",
        body: JSON.stringify({
          username: el("admin-new-username").value.trim(),
          display_name: el("admin-new-display").value.trim(),
          password: el("admin-new-password").value,
          is_admin: el("admin-new-is-admin").checked,
        }),
      });
      el("admin-user-form").reset();
      await Promise.all([loadAdminUsers(), loadUsers()]);
      showToast("Benutzer erstellt.");
    } catch (err) {
      showToast(err.message);
    }
  });

  el("password-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    try {
      await api("/api/auth/password", {
        method: "POST",
        body: JSON.stringify({
          current_password: el("pw-current").value,
          new_password: el("pw-new").value,
        }),
      });
      el("password-form").reset();
      showToast("Passwort geändert.");
    } catch (err) {
      showToast(err.message);
    }
  });

  el("item-body").addEventListener("input", renderEditorCalculations);
  el("item-calc-apply-btn").addEventListener("click", () => {
    if (!window.GetItDoneMath) return;
    el("item-body").value = window.GetItDoneMath.applyLineResults(el("item-body").value);
    renderEditorCalculations();
  });

  function updateQuickCalculator() {
    const input = el("calc-input").value;
    const valEl = el("calc-result-value");
    const errEl = el("calc-error");
    const copyBtn = el("calc-copy-btn");
    const insertBtn = el("calc-insert-btn");
    const canInsert = el("item-modal").open;
    insertBtn.classList.toggle("hidden", !canInsert);
    errEl.classList.add("hidden");

    if (!input.trim()) {
      valEl.textContent = "—";
      copyBtn.disabled = true;
      copyBtn.dataset.value = "";
      return;
    }
    try {
      const res = window.GetItDoneMath.evaluateQuickInput(input);
      if (!res) {
        valEl.textContent = "—";
        copyBtn.disabled = true;
        copyBtn.dataset.value = "";
        return;
      }
      valEl.textContent = res.formatted;
      copyBtn.disabled = false;
      copyBtn.dataset.value = res.formatted;
    } catch (err) {
      valEl.textContent = "—";
      copyBtn.disabled = true;
      copyBtn.dataset.value = "";
      errEl.textContent = err.message;
      errEl.classList.remove("hidden");
    }
  }

  function openQuickCalculator() {
    updateQuickCalculator();
    el("calc-modal").showModal();
    el("calc-input").focus();
  }

  el("open-calc-btn").addEventListener("click", openQuickCalculator);
  el("item-open-calc-btn").addEventListener("click", openQuickCalculator);
  el("calc-modal-close").addEventListener("click", () => el("calc-modal").close());
  el("calc-input").addEventListener("input", updateQuickCalculator);
  el("calc-clear-btn").addEventListener("click", () => {
    el("calc-input").value = "";
    updateQuickCalculator();
    el("calc-input").focus();
  });
  el("calc-copy-btn").addEventListener("click", async () => {
    const val = el("calc-copy-btn").dataset.value || "";
    if (!val) return;
    const ok = await copyText(val);
    showToast(ok ? `Ergebnis kopiert: ${val}` : "Kopieren fehlgeschlagen.");
  });
  el("calc-insert-btn").addEventListener("click", () => {
    const formatted = el("calc-copy-btn").dataset.value || "";
    const raw = el("calc-input").value.trim();
    if (!raw || !formatted) return;
    const lines = raw.split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
    const snippet =
      lines.length === 1 && !lines[0].includes("=")
        ? `${lines[0]} = ${formatted}`
        : window.GetItDoneMath.applyLineResults(
            lines.map((l, idx) => (idx === lines.length - 1 && !l.includes("=") ? `${l} =` : l)).join("\n")
          );
    const bodyEl = el("item-body");
    bodyEl.value = bodyEl.value.trimEnd() ? `${bodyEl.value.trimEnd()}\n${snippet}` : snippet;
    renderEditorCalculations();
    el("calc-modal").close();
  });

  document.addEventListener("click", (e) => {
    document.querySelectorAll("details.card-menu[open]").forEach((d) => {
      if (!d.contains(e.target)) d.open = false;
    });
  });

  applyTheme();
  bootstrapSession();
})();
