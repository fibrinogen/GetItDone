(() => {
  const TOKEN_KEY = "getitdone_token";
  const PRIORITY_LABELS = {
    urgent: "Dringend",
    high: "Hoch",
    medium: "Mittel",
    low: "Niedrig",
  };
  const URL_RE = /(https?:\/\/[^\s<>"']+)/gi;

  const state = {
    token: localStorage.getItem(TOKEN_KEY) || "",
    user: null,
    activeTab: "todos",
    items: [],
    categories: [],
    users: [],
    adminUsers: [],
    editingItem: null,
  };

  const el = (id) => document.getElementById(id);

  function showToast(msg) {
    const box = el("global-toast");
    box.textContent = msg;
    box.classList.remove("hidden");
    clearTimeout(showToast._timer);
    showToast._timer = setTimeout(() => box.classList.add("hidden"), 3500);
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
      state.user = await api("/api/auth/me");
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
    const isTodos = state.activeTab === "todos";
    const params = new URLSearchParams();
    params.set("kind", isTodos ? "todo" : "note");
    params.set("scope", el("filter-scope").value);
    params.set("sort", el("filter-sort").value);

    const catId = el("filter-category").value;
    if (catId) params.set("category_id", catId);

    const prio = el("filter-priority").value;
    if (prio) params.set("priority", prio);

    const q = el("filter-query").value.trim();
    if (q) params.set("q", q);

    if (isTodos && !el("filter-show-done").checked) {
      params.set("done", "false");
    }

    state.items = await api(`/api/items?${params.toString()}`);
    renderItems();
  }

  function switchTab(tab) {
    state.activeTab = tab;
    document.querySelectorAll(".tab-btn").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.tab === tab);
    });

    const isItemTab = tab === "todos" || tab === "notes";
    el("tab-items").classList.toggle("hidden", !isItemTab);
    el("tab-categories").classList.toggle("hidden", tab !== "categories");
    el("tab-admin").classList.toggle("hidden", tab !== "admin");
    el("tab-account").classList.toggle("hidden", tab !== "account");

    if (isItemTab) {
      const isTodos = tab === "todos";
      el("show-done-wrap").classList.toggle("hidden", !isTodos);
      el("filter-sort").value = isTodos ? "priority" : "updated";
      loadItems().catch((err) => showToast(err.message));
    } else if (tab === "categories") {
      loadCategories().catch((err) => showToast(err.message));
    } else if (tab === "admin") {
      loadAdminUsers().catch((err) => showToast(err.message));
    }
  }

  function renderItems() {
    const list = el("items-list");
    const empty = el("items-empty");
    list.innerHTML = "";
    empty.classList.toggle("hidden", state.items.length > 0);

    for (const item of state.items) {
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
          try {
            await api(`/api/items/${item.id}`, {
              method: "PATCH",
              body: JSON.stringify({ done: cb.checked }),
            });
            await loadItems();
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

      const editBtn = document.createElement("button");
      editBtn.type = "button";
      editBtn.className = "btn btn-sm";
      editBtn.textContent = "Bearbeiten";
      editBtn.addEventListener("click", () => openItemModal(item));
      header.appendChild(editBtn);
      card.appendChild(header);

      if (item.body) {
        const bodyEl = document.createElement("div");
        bodyEl.className = "item-body";
        appendPlainTextWithLinks(bodyEl, item.body);
        card.appendChild(bodyEl);
      }

      const badges = document.createElement("div");
      badges.className = "badges-row";

      const prioBadge = document.createElement("span");
      prioBadge.className = `badge badge-${item.priority}`;
      prioBadge.textContent = PRIORITY_LABELS[item.priority] || item.priority;
      badges.appendChild(prioBadge);

      for (const cat of item.categories) {
        const cb = document.createElement("span");
        cb.className = "badge badge-cat";
        cb.style.backgroundColor = cat.color;
        cb.textContent = cat.name;
        badges.appendChild(cb);
      }

      if (item.assignee) {
        const ab = document.createElement("span");
        ab.className = "badge badge-neutral";
        ab.textContent = `Zugewiesen: ${item.assignee.display_name}`;
        badges.appendChild(ab);
      }

      if (item.is_shared) {
        const sb = document.createElement("span");
        sb.className = "badge badge-neutral";
        sb.textContent = "Für alle freigegeben";
        badges.appendChild(sb);
      } else if (item.shared_users.length > 0) {
        const sb = document.createElement("span");
        sb.className = "badge badge-neutral";
        sb.textContent = `Geteilt: ${item.shared_users.map((u) => u.display_name).join(", ")}`;
        badges.appendChild(sb);
      }

      const ownerNote = document.createElement("span");
      ownerNote.className = "muted";
      ownerNote.textContent = `Von ${item.owner.display_name}`;
      badges.appendChild(ownerNote);

      card.appendChild(badges);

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

      list.appendChild(card);
    }
  }

  function openImagePreview(att) {
    el("image-modal-name").textContent = att.original_name;
    el("image-modal-img").src = att.url;
    el("image-modal").showModal();
  }

  function openItemModal(item = null) {
    state.editingItem = item;
    el("item-form-error").classList.add("hidden");
    el("item-image-files").value = "";

    const isNew = !item;
    el("item-modal-title").textContent = isNew ? "Neuer Eintrag" : "Eintrag bearbeiten";
    el("item-kind").value = item ? item.kind : (state.activeTab === "notes" ? "note" : "todo");
    el("item-priority").value = item ? item.priority : "medium";
    el("item-title").value = item ? item.title : "";
    el("item-body").value = item ? item.body : "";
    el("item-done").checked = item ? item.done : false;
    el("item-is-shared").checked = item ? item.is_shared : false;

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
      const dot = document.createElement("span");
      dot.style.cssText = `width:10px;height:10px;border-radius:50%;background:${cat.color};display:inline-block;`;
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
    updateKindVisibility();
    el("item-modal").showModal();
  }

  function updateKindVisibility() {
    const isTodo = el("item-kind").value === "todo";
    el("item-done-wrap").classList.toggle("hidden", !isTodo);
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

  ["filter-scope", "filter-category", "filter-priority", "filter-sort", "filter-show-done"].forEach(
    (id) => el(id).addEventListener("change", () => loadItems().catch((e) => showToast(e.message)))
  );

  let searchTimer;
  el("filter-query").addEventListener("input", () => {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => loadItems().catch((e) => showToast(e.message)), 220);
  });

  el("new-item-btn").addEventListener("click", () => openItemModal(null));
  el("item-kind").addEventListener("change", updateKindVisibility);
  el("item-modal-close").addEventListener("click", () => el("item-modal").close());
  el("item-cancel-btn").addEventListener("click", () => el("item-modal").close());
  el("image-modal-close").addEventListener("click", () => el("image-modal").close());

  el("item-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    el("item-form-error").classList.add("hidden");

    const categoryIds = Array.from(
      el("item-categories-picker").querySelectorAll("input:checked")
    ).map((cb) => Number(cb.value));

    const assigneeVal = el("item-assignee").value;
    const assigneeId = assigneeVal ? Number(assigneeVal) : null;

    const payload = {
      kind: el("item-kind").value,
      title: el("item-title").value.trim(),
      body: el("item-body").value,
      priority: el("item-priority").value,
      done: el("item-done").checked,
      category_ids: categoryIds,
      assignee_id: assigneeId,
    };

    if (state.editingItem) {
      payload.clear_assignee = assigneeId === null;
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

      const files = el("item-image-files").files;
      for (const file of files) {
        const fd = new FormData();
        fd.append("file", file);
        await api(`/api/items/${saved.id}/images`, {
          method: "POST",
          body: fd,
        });
      }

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

  bootstrapSession();
})();
