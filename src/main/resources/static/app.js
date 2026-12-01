(() => {
  const API_BASE = "/api/v1";
  const AUTH = `${API_BASE}/auth`;
  const SESSION_KEY = "qurbaniconnect.session";
  const $ = (selector, root = document) => root.querySelector(selector);
  const $$ = (selector, root = document) => [...root.querySelectorAll(selector)];
  const viewNames = ["login", "register", "forgot", "reset", "dashboard"];
  let accountRole = "customer";
  let session = readSession();
  let currentUser = null;
  let currentRole = "ROLE_CUSTOMER";
  let dashboardTab = "overview";
  let dashboardCatalog = null;
  let browseCityId = "";
  let browseAreaId = "";
  let selectedQasai = null;

  function readSession() {
    try { return JSON.parse(sessionStorage.getItem(SESSION_KEY) || "null"); }
    catch { return null; }
  }

  function saveSession(data) {
    session = { accessToken: data.accessToken, refreshToken: data.refreshToken, user: data.user };
    sessionStorage.setItem(SESSION_KEY, JSON.stringify(session));
  }

  function clearSession() {
    session = null;
    sessionStorage.removeItem(SESSION_KEY);
  }

  function setNotice(message = "", type = "success") {
    const notice = $("#notice");
    notice.textContent = message;
    notice.className = `notice${type === "error" ? " is-error" : type === "info" ? " is-info" : ""}`;
    notice.hidden = !message;
  }

  function setView(name, { clearNotice = true } = {}) {
    if (!viewNames.includes(name)) return;
    $$(".auth-view").forEach((view) => { view.hidden = view.id !== `${name}-view`; });
    $("#auth-layout").classList.toggle("is-dashboard", name === "dashboard");
    $(".page-shell").classList.toggle("is-dashboard-shell", name === "dashboard");
    $("#mode-switch").hidden = name === "forgot" || name === "reset" || name === "dashboard";
    $$(".mode-button").forEach((button) => {
      const active = button.dataset.view === (name === "register" ? "register" : "login");
      button.classList.toggle("is-active", active);
      button.setAttribute("aria-selected", String(active));
    });
    const headings = {
      login: ["YOUR ACCOUNT, YOUR WAY", "Welcome back", "Sign in to continue to your account."],
      register: ["JOIN THE COMMUNITY", "Create your account", "Choose how you’d like to get started."],
      forgot: ["ACCOUNT RECOVERY", "Forgot your password?", "We’ll help you get back into your account."],
      reset: ["ACCOUNT RECOVERY", "Choose a new password", "Use your one-time reset token to continue."],
      dashboard: ["YOUR ACCOUNT, YOUR WAY", "Your account", "Your QurbaniConnect profile at a glance."]
    }[name];
    $("#panel-eyebrow").textContent = headings[0];
    $("#panel-title").textContent = headings[1];
    $("#panel-description").textContent = headings[2];
    if (clearNotice) setNotice();
    if (name === "login") $("#login-form [name=identifier]").focus({ preventScroll: true });
  }

  function errorMessage(payload, fallback) {
    if (payload && typeof payload.message === "string" && payload.message.trim()) return payload.message;
    if (payload && payload.errors && typeof payload.errors === "object") {
      const errors = Object.values(payload.errors).flat().filter(Boolean);
      if (errors.length) return errors.join(" · ");
    }
    return fallback;
  }

  async function request(path, { method = "GET", body, authenticated = false } = {}, retry = true) {
    const headers = { Accept: "application/json" };
    if (body !== undefined) headers["Content-Type"] = "application/json";
    if (authenticated && session?.accessToken) headers.Authorization = `Bearer ${session.accessToken}`;
    let response;
    try {
      const url = path.startsWith(`${API_BASE}/`) ? path : `${AUTH}${path}`;
      response = await fetch(url, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body)
      });
    } catch {
      throw new Error("Could not reach the server. Check that QurbaniConnect is running and try again.");
    }
    let payload = null;
    try { payload = await response.json(); } catch { /* The server may return an empty response. */ }
    if (response.status === 401 && authenticated && retry && session?.refreshToken) {
      try {
        await refreshTokens();
        return request(path, { method, body, authenticated }, false);
      } catch { /* Fall through and let the caller handle the expired session. */ }
    }
    if (!response.ok || payload?.success === false) {
      const fallback = response.status === 401 ? "Your session or credentials are not valid. Please try again." : `The request could not be completed (${response.status}).`;
      const error = new Error(errorMessage(payload, fallback));
      error.status = response.status;
      throw error;
    }
    return payload?.data ?? null;
  }

  async function refreshTokens() {
    if (!session?.refreshToken) throw new Error("Your session has expired. Please sign in again.");
    const data = await request("/refresh-token", { method: "POST", body: { refreshToken: session.refreshToken } });
    if (!data?.accessToken || !data?.refreshToken) throw new Error("The server returned an invalid session. Please sign in again.");
    saveSession(data);
    return data;
  }

  async function loadProfile() {
    try {
      return await request("/me", { authenticated: true });
    } catch (error) {
      if (error.status !== 401 || !session?.refreshToken) throw error;
      await refreshTokens();
      return request("/me", { authenticated: true });
    }
  }

  function setBusy(form, busy, busyText = "Please wait…") {
    const button = $("button[type=submit]", form);
    if (!button) return () => {};
    const label = $("span", button);
    const original = label?.textContent || button.textContent;
    button.disabled = busy;
    if (label) label.textContent = busy ? busyText : original;
    return () => { button.disabled = false; if (label) label.textContent = original; };
  }

  function normalizeOptionalId(value) {
    return value.trim() ? Number(value) : null;
  }

  function updateRole(role) {
    accountRole = role;
    $$("[data-role]").forEach((button) => {
      const selected = button.dataset.role === role;
      button.classList.toggle("is-selected", selected);
      button.setAttribute("aria-pressed", String(selected));
    });
    const isQasai = role === "qasai";
    $$("[data-qasai-only]").forEach((element) => { element.hidden = !isQasai; });
    $$("[data-customer-only]").forEach((element) => { element.hidden = isQasai; });
    $("[data-city-id]").required = isQasai;
    $$("[data-qasai-required]").forEach((element) => { element.required = isQasai; });
  }

  function setProfile(user) {
    if (!user) return;
    currentUser = user;
    if (session) {
      session.user = user;
      sessionStorage.setItem(SESSION_KEY, JSON.stringify(session));
    }
    const roles = Array.isArray(user.roles) ? user.roles : [];
    const qasai = roles.includes("ROLE_QASAI") || user.qasaiProfileId != null;
    const customer = roles.includes("ROLE_CUSTOMER") || user.customerProfileId != null;
    currentRole = qasai ? "ROLE_QASAI" : customer ? "ROLE_CUSTOMER" : roles.includes("ROLE_ADMIN") ? "ROLE_ADMIN" : roles[0] || "ROLE_CUSTOMER";
    const roleLabel = currentRole === "ROLE_QASAI" ? "QASAI WORKSPACE" : currentRole === "ROLE_ADMIN" ? "ADMIN WORKSPACE" : "CUSTOMER WORKSPACE";
    $("#profile-name").textContent = user.fullName || "Welcome";
    $("#profile-email").textContent = user.email || user.phoneNumber || "QurbaniConnect member";
    $("#profile-avatar").textContent = (user.fullName || "Q").trim().charAt(0).toUpperCase();
    $("#profile-role").textContent = roleLabel;
  }

  async function showDashboard(user, message = "") {
    setProfile(user);
    setView("dashboard");
    dashboardTab = "overview";
    renderDashboardNavigation();
    let dashboardError = null;
    try { await renderDashboardTab(dashboardTab); }
    catch (error) {
      dashboardError = error;
      $("#dashboard-content").innerHTML = `<div class="empty-state">${escapeHtml(error.message)}</div>`;
      setNotice(error.message, "error");
    }
    if (message && !dashboardError) setNotice(message, "success");
  }

  function escapeHtml(value) {
    return String(value ?? "").replace(/[&<>"']/g, (character) => ({
      "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
    })[character]);
  }

  function money(value) {
    return new Intl.NumberFormat("en-PK", { style: "currency", currency: "PKR", maximumFractionDigits: 0 }).format(Number(value || 0));
  }

  function formatDate(value) {
    if (!value) return "Date to be confirmed";
    return new Intl.DateTimeFormat("en-PK", { day: "numeric", month: "short", year: "numeric" }).format(new Date(`${value}T00:00:00`));
  }

  function formatTime(value) {
    if (!value) return "Time unavailable";
    const [hour, minute] = value.split(":").map(Number);
    return new Intl.DateTimeFormat("en-PK", { hour: "numeric", minute: "2-digit" }).format(new Date(2000, 0, 1, hour, minute));
  }

  function statusChip(value) {
    const status = String(value || "UNKNOWN").toUpperCase();
    return `<span class="status-chip is-${escapeHtml(status.toLowerCase())}">${escapeHtml(status.replaceAll("_", " "))}</span>`;
  }

  function renderDashboardNavigation() {
    const tabs = currentRole === "ROLE_ADMIN"
      ? [["overview", "Overview"], ["verification", "Qasai verification"], ["bookings", "Bookings"], ["limits", "Price rules"], ["profile", "Profile"]]
      : currentRole === "ROLE_QASAI"
        ? [["overview", "Overview"], ["bookings", "Bookings"], ["manage", "Schedule & rates"], ["profile", "Profile"]]
        : [["overview", "Overview"], ["find", "Find a Qasai"], ["bookings", "My bookings"], ["profile", "Profile"]];
    $("#dashboard-nav").innerHTML = tabs.map(([id, label]) =>
      `<button class="dashboard-tab${dashboardTab === id ? " is-active" : ""}" type="button" data-dashboard-tab="${id}" aria-current="${dashboardTab === id ? "page" : "false"}">${label}</button>`).join("");
  }

  async function loadCatalog() {
    if (!dashboardCatalog) dashboardCatalog = await request(`${API_BASE}/public/catalog`);
    return dashboardCatalog;
  }

  async function hydrateRegistrationLocation() {
    const catalog = await loadCatalog();
    const citySelect = $('#register-form [name="cityId"]');
    citySelect.innerHTML = '<option value="">Choose a city</option>' + catalog.cities
      .map((city) => `<option value="${city.id}">${escapeHtml(city.name)}, ${escapeHtml(city.province)}</option>`).join("");
  }

  async function handleRegistrationChange(event) {
    if (!event.target.matches('#register-form [name="cityId"]')) return;
    const areaSelect = $('#register-form [name="areaId"]');
    areaSelect.disabled = true;
    areaSelect.innerHTML = '<option value="">Loading areas…</option>';
    if (!event.target.value) {
      areaSelect.innerHTML = '<option value="">Choose a city first</option>';
      return;
    }
    try {
      const areas = await request(`${API_BASE}/public/areas?cityId=${encodeURIComponent(event.target.value)}`);
      areaSelect.innerHTML = '<option value="">Choose an area (optional)</option>'
        + areas.map((area) => `<option value="${area.id}">${escapeHtml(area.name)}</option>`).join("");
      areaSelect.disabled = false;
    } catch (error) {
      areaSelect.innerHTML = '<option value="">Could not load areas</option>';
      setNotice(error.message, "error");
    }
  }

  async function renderDashboardTab(tab) {
    dashboardTab = tab;
    renderDashboardNavigation();
    setNotice();
    const host = $("#dashboard-content");
    host.innerHTML = '<div class="empty-state">Loading your workspace…</div>';
    if (currentRole === "ROLE_ADMIN") {
      if (tab === "overview") return renderAdminOverview(host);
      if (tab === "verification") return renderAdminVerification(host);
      if (tab === "bookings") return renderAdminBookings(host);
      if (tab === "limits") return renderAdminLimits(host);
      return renderProfile(host);
    }
    if (currentRole === "ROLE_QASAI") {
      if (tab === "overview") return renderQasaiOverview(host);
      if (tab === "bookings") return renderQasaiBookings(host);
      if (tab === "manage") return renderQasaiManagement(host);
      return renderProfile(host);
    }
    if (tab === "overview") return renderCustomerOverview(host);
    if (tab === "find") return renderCustomerBrowse(host);
    if (tab === "bookings") return renderCustomerBookings(host);
    return renderProfile(host);
  }

  function metricCards(items) {
    return `<div class="metric-grid">${items.map(([label, value]) =>
      `<article class="metric-card"><span>${escapeHtml(label)}</span><strong>${escapeHtml(value)}</strong></article>`).join("")}</div>`;
  }

  async function renderCustomerOverview(host) {
    const dashboard = await request(`${API_BASE}/customers/dashboard`, { authenticated: true });
    host.innerHTML = `
      <div class="dashboard-title-row"><div><h3>Your Qurbani plans</h3><p>Find a verified local Qasai, choose a time, and follow every booking here.</p></div><button class="primary-button" type="button" data-dashboard-tab="find"><span>Find a Qasai</span><span class="button-arrow">↗</span></button></div>
      ${metricCards([["Total bookings", dashboard.totalBookings], ["In progress", dashboard.activeBookings], ["Completed", dashboard.completedBookings], ["Account", "Active"]])}
      <div class="workspace-grid"><section class="panel-card"><div class="panel-card-header"><h3>Recent bookings</h3><button class="card-link" type="button" data-dashboard-tab="bookings">View all →</button></div>${renderBookingList(dashboard.recentBookings, "customer")}</section>
      <section class="panel-card"><div class="panel-card-header"><h3>Getting started</h3></div><p>Browse verified Qasai profiles in your city, compare their service rates and available times, then send a direct booking request.</p><div class="workspace-alert is-good" style="margin-top:14px">Your final total is calculated from the selected Qasai’s current published rates before you confirm the request.</div></section></div>`;
  }

  function renderBookingList(bookings, role) {
    if (!bookings?.length) return '<div class="empty-state">No bookings yet. When you make one, it will appear here.</div>';
    return `<div class="booking-list">${bookings.map((booking) => renderBookingCard(booking, role)).join("")}</div>`;
  }

  function renderBookingCard(booking, role) {
    const actions = [];
    if (role === "customer" && ["PENDING", "CONFIRMED"].includes(booking.status)) {
      actions.push(`<button class="small-button is-danger" type="button" data-cancel-booking="${booking.id}">Cancel booking</button>`);
    }
    if (role === "customer" && booking.status === "COMPLETED" && !booking.reviewSubmitted) {
      actions.push(`<button class="small-button" type="button" data-toggle-review="${booking.id}">Leave a review</button>`);
    }
    if (role === "qasai" && booking.status === "PENDING") {
      actions.push(`<button class="small-button is-primary" type="button" data-booking-action="ACCEPT" data-booking-id="${booking.id}">Accept</button>`);
      actions.push(`<button class="small-button is-danger" type="button" data-booking-action="REJECT" data-booking-id="${booking.id}">Decline</button>`);
    }
    if (role === "qasai" && booking.status === "CONFIRMED") {
      actions.push(`<button class="small-button is-primary" type="button" data-booking-action="COMPLETE" data-booking-id="${booking.id}">Mark complete</button>`);
    }
    const person = role === "customer" ? booking.qasaiName : booking.customerName;
    const details = (booking.items || []).map((item) => `${escapeHtml(item.quantity)} × ${escapeHtml(item.animalName)}`).join(" · ");
    const reviewForm = role === "customer" && booking.status === "COMPLETED" && !booking.reviewSubmitted
      ? `<form class="review-form" data-review-form="${booking.id}" hidden><label class="field"><span>Rating</span><select name="rating" required><option value="">Choose a rating</option><option value="5">5 — Excellent</option><option value="4">4 — Good</option><option value="3">3 — Okay</option><option value="2">2 — Poor</option><option value="1">1 — Very poor</option></select></label><label class="field"><span>Your review (optional)</span><textarea name="reviewText" maxlength="1000" rows="2" placeholder="Share your experience"></textarea></label><button class="small-button is-primary" type="submit">Submit review</button></form>`
      : booking.reviewSubmitted ? '<p class="booking-items">Review submitted — thank you for sharing your experience.</p>' : "";
    return `<article class="booking-card"><div class="booking-card-top"><div><h4>${escapeHtml(booking.reference)} ${person ? `· ${escapeHtml(person)}` : ""}</h4><div class="booking-meta"><span>${formatDate(booking.preferredDate)}${booking.startTime ? ` · ${formatTime(booking.startTime)}` : ""}</span><span>${escapeHtml(booking.city || "")} · ${escapeHtml(booking.area || "")}</span></div></div>${statusChip(booking.status)}</div>
      <div class="booking-items">${details || "Service details unavailable"}<br>${escapeHtml(booking.serviceAddress || "")}</div>
      <div class="booking-card-bottom"><strong class="booking-total">${money(booking.totalAmount)}</strong><div class="action-row">${actions.join("")}</div></div>${reviewForm}</article>`;
  }

  async function renderCustomerBookings(host) {
    const bookings = await request(`${API_BASE}/bookings/my-bookings`, { authenticated: true });
    host.innerHTML = `<div class="dashboard-title-row"><div><h3>My bookings</h3><p>Track status, service details, and your final quoted total.</p></div></div>${renderBookingList(bookings, "customer")}`;
  }

  async function renderCustomerBrowse(host) {
    const catalog = await loadCatalog();
    selectedQasai = null;
    const cityOptions = catalog.cities.map((city) => `<option value="${city.id}">${escapeHtml(city.name)}, ${escapeHtml(city.province)}</option>`).join("");
    host.innerHTML = `<div class="dashboard-title-row"><div><h3>Find your Qasai</h3><p>Search verified service providers by city and area.</p></div></div>
      <section class="panel-card"><form class="filter-row" id="qasai-search-form"><label class="field"><span>City</span><select name="cityId" required><option value="">Choose a city</option>${cityOptions}</select></label><label class="field"><span>Area</span><select name="areaId" required disabled><option value="">Choose a city first</option></select></label><button class="primary-button" type="submit"><span>Find providers</span><span class="button-arrow">⌕</span></button></form></section>
      <div class="qasai-results" id="qasai-results"><div class="empty-state">Choose a city and area to see verified providers.</div></div>
      <div id="booking-selection"></div>`;
  }

  function renderQasaiCards(profiles) {
    if (!profiles?.length) return '<div class="empty-state">No approved Qasai profiles were found in this area yet. Please try another area.</div>';
    return profiles.map((qasai) => {
      const prices = (qasai.prices || []).filter((price) => price.available);
      const priceHtml = prices.length
        ? prices.slice(0, 3).map((price) => `<div class="price-line"><span>${escapeHtml(price.urduName || price.animalName)}</span><strong>${money(price.servicePrice)}</strong></div>`).join("")
        : '<p>No service rates published yet.</p>';
      const firstSlot = qasai.availability?.[0];
      return `<article class="qasai-card"><div class="qasai-card-top"><div><h4>${escapeHtml(qasai.name)}</h4><div class="qasai-meta"><span>${escapeHtml(qasai.city)}${qasai.area ? ` · ${escapeHtml(qasai.area)}` : ""}</span><span>${escapeHtml(qasai.yearsOfExperience)} years experience</span></div></div>${qasai.averageRating == null ? '<span class="status-chip">New</span>' : `<span class="status-chip">★ ${Number(qasai.averageRating).toFixed(1)} (${qasai.reviewCount})</span>`}</div>
        <p>${escapeHtml(qasai.description || "Verified Qurbani service provider")}</p><div class="price-list" style="margin:12px 0">${priceHtml}</div><p>${firstSlot ? `Next available: ${formatDate(firstSlot.date)}, ${formatTime(firstSlot.startTime)}` : "No future time slots listed"}</p>
        <button class="primary-button" type="button" data-select-qasai="${qasai.id}"><span>View availability & book</span><span class="button-arrow">↗</span></button></article>`;
    }).join("");
  }

  function renderBookingSelection(detail) {
    const profile = detail.profile;
    selectedQasai = profile;
    const slots = (profile.availability || []).filter((slot) => slot.status === "AVAILABLE");
    const prices = (profile.prices || []).filter((price) => price.available);
    const slotOptions = slots.map((slot) => `<option value="${slot.id}" data-date="${escapeHtml(slot.date)}">${formatDate(slot.date)} · ${formatTime(slot.startTime)}–${formatTime(slot.endTime)}</option>`).join("");
    const animalOptions = prices.map((price) => `<label class="animal-choice"><span>${escapeHtml(price.urduName || price.animalName)}<br><small>${money(price.servicePrice)} each</small></span><input type="number" min="0" max="20" step="1" value="0" data-booking-category="${price.animalCategoryId}" aria-label="Quantity of ${escapeHtml(price.animalName)}"></label>`).join("");
    const canBook = slots.length && prices.length;
    $("#booking-selection").innerHTML = `<section class="panel-card booking-form" id="booking-card-form"><div class="panel-card-header"><div><h3>Book ${escapeHtml(profile.name)}</h3><p>${escapeHtml(profile.city)}${profile.area ? ` · ${escapeHtml(profile.area)}` : ""}</p></div><button type="button" class="card-link" data-close-booking>Close</button></div>
      ${canBook ? `<form id="create-booking-form" class="form-stack"><label class="field"><span>Available time</span><select name="availabilityId" required>${slotOptions}</select></label><div><div class="field"><span>Select service and quantity</span></div><div class="animal-choice-list">${animalOptions}</div></div>
      <label class="field"><span>Service address</span><input name="serviceAddress" maxlength="300" required placeholder="House, street, neighbourhood"></label><label class="field"><span>Contact mobile</span><input name="customerPhone" type="tel" required pattern="(03[0-9]{9}|\\+923[0-9]{9})" value="${escapeHtml(currentUser?.phoneNumber || "")}" placeholder="03XXXXXXXXX"></label><p class="field-hint">Your total is calculated from the Qasai’s displayed rates. The booking will hold the selected slot while awaiting confirmation.</p><button class="primary-button" type="submit"><span>Send booking request</span><span class="button-arrow">↗</span></button></form>` : '<div class="empty-state">This provider needs to publish available time slots and service rates before you can book.</div>'}</section>`;
  }

  async function renderQasaiOverview(host) {
    const dashboard = await request(`${API_BASE}/qasai/dashboard`, { authenticated: true });
    const pending = dashboard.verificationStatus !== "APPROVED";
    host.innerHTML = `<div class="dashboard-title-row"><div><h3>Service overview</h3><p>Manage your booking requests, rates, and upcoming availability.</p></div></div>
      ${pending ? `<div class="workspace-alert">Your profile is ${escapeHtml(dashboard.verificationStatus)}. Admin verification is required before you can publish rates, manage availability, or accept bookings.</div>` : '<div class="workspace-alert is-good">Your profile is verified and visible to customers in your service area.</div>'}
      ${metricCards([["Awaiting response", dashboard.pendingBookings], ["Confirmed", dashboard.confirmedBookings], ["Completed", dashboard.completedBookings], ["Verification", dashboard.verificationStatus]])}
      <div class="workspace-grid"><section class="panel-card"><div class="panel-card-header"><h3>Upcoming availability</h3><button type="button" class="card-link" data-dashboard-tab="manage">Manage →</button></div>${renderAvailabilityRows(dashboard.upcomingAvailability, false)}</section><section class="panel-card"><div class="panel-card-header"><h3>Your service</h3></div><p>${escapeHtml(dashboard.yearsOfExperience)} years of experience</p><p style="margin-top:10px">${escapeHtml(currentUser?.phoneNumber || "")}</p><div style="margin-top:14px">${(dashboard.prices || []).filter((price) => price.available).slice(0, 4).map((price) => `<div class="price-line" style="padding:8px 0;border-bottom:1px solid #edf0eb"><span>${escapeHtml(price.urduName || price.animalName)}</span><strong>${money(price.servicePrice)}</strong></div>`).join("") || '<div class="empty-state">No rates have been published yet.</div>'}</div></section></div>`;
  }

  function renderAvailabilityRows(slots, canEdit) {
    if (!slots?.length) return '<div class="empty-state">No upcoming slots yet.</div>';
    return `<div class="availability-list">${slots.map((slot) => `<div class="availability-row"><span>${formatDate(slot.date)} · ${formatTime(slot.startTime)}–${formatTime(slot.endTime)} ${statusChip(slot.status)}</span>${canEdit && slot.status !== "RESERVED" ? `<button class="small-button" type="button" data-slot-status="${slot.id}" data-next-status="${slot.status === "BLOCKED" ? "AVAILABLE" : "BLOCKED"}">${slot.status === "BLOCKED" ? "Reopen" : "Block"}</button>` : ""}</div>`).join("")}</div>`;
  }

  async function renderQasaiBookings(host) {
    const bookings = await request(`${API_BASE}/qasai/bookings`, { authenticated: true });
    host.innerHTML = `<div class="dashboard-title-row"><div><h3>Booking requests</h3><p>Accept incoming requests, decline when unavailable, and mark finished work complete.</p></div></div>${renderBookingList(bookings, "qasai")}`;
  }

  async function renderQasaiManagement(host) {
    const dashboard = await request(`${API_BASE}/qasai/dashboard`, { authenticated: true });
    if (dashboard.verificationStatus !== "APPROVED") {
      host.innerHTML = `<div class="workspace-alert">Your profile is ${escapeHtml(dashboard.verificationStatus)}. Availability and rate management unlock after admin approval.</div>`;
      return;
    }
    const [catalog, allSlots] = await Promise.all([
      loadCatalog(),
      request(`${API_BASE}/qasai/availability`, { authenticated: true })
    ]);
    const knownPrices = new Map((dashboard.prices || []).map((price) => [price.animalCategoryId, price]));
    const prices = catalog.animals.map((animal) => {
      const current = knownPrices.get(animal.id);
      const floor = current?.minimumPrice ?? "";
      const ceiling = current?.maximumPrice ?? "";
      return `<form class="price-edit-row" data-qasai-price-form="${animal.id}"><strong>${escapeHtml(animal.urduName || animal.name)}<small style="display:block;color:#929b93;margin-top:3px">${floor && ceiling ? `Allowed ${money(floor)}–${money(ceiling)}` : "Set your service rate"}</small></strong><input type="number" name="servicePrice" min="0.01" step="0.01" value="${current ? escapeHtml(current.servicePrice) : ""}" placeholder="PKR" required><label class="checkbox-label"><input type="checkbox" name="available" ${current?.available ? "checked" : ""}> Active</label><button class="small-button is-primary" type="submit">Save</button></form>`;
    }).join("");
    host.innerHTML = `<div class="dashboard-title-row"><div><h3>Schedule & service rates</h3><p>Publish times customers can book and keep your rates within platform price rules.</p></div></div>
      <div class="management-grid"><section class="panel-card"><div class="panel-card-header"><h3>Animal service rates</h3></div><div class="price-list">${prices}</div></section>
      <section class="panel-card"><div class="panel-card-header"><h3>Availability</h3></div><p>Slots cannot overlap. A slot with an active booking cannot be blocked.</p><form id="availability-form" class="inline-form"><label class="field"><span>Date</span><input name="availableDate" type="date" min="${new Date().toISOString().slice(0, 10)}" required></label><label class="field"><span>Start</span><input name="startTime" type="time" required></label><label class="field"><span>End</span><input name="endTime" type="time" required></label><button class="primary-button" type="submit"><span>Add slot</span></button></form><div style="margin-top:16px">${renderAvailabilityRows(allSlots, true)}</div></section></div>`;
  }

  async function renderAdminOverview(host) {
    const dashboard = await request(`${API_BASE}/admin/dashboard`, { authenticated: true });
    host.innerHTML = `<div class="dashboard-title-row"><div><h3>Platform overview</h3><p>Monitor registrations, provider verification, and service bookings.</p></div></div>
      ${metricCards([["Registered users", dashboard.users], ["Qasai awaiting review", dashboard.pendingQasai], ["Active bookings", dashboard.activeBookings], ["Completed bookings", dashboard.completedBookings]])}
      <div class="workspace-grid"><section class="panel-card"><div class="panel-card-header"><h3>Marketplace totals</h3></div><div class="profile-grid"><div class="profile-fact"><span>All bookings</span><strong>${dashboard.totalBookings}</strong></div><div class="profile-fact"><span>Customer reviews</span><strong>${dashboard.reviews}</strong></div></div></section><section class="panel-card"><div class="panel-card-header"><h3>Admin actions</h3></div><p>Review new Qasai profiles, audit booking status, and maintain per-animal service price boundaries.</p><div class="action-row" style="margin-top:14px"><button class="small-button is-primary" type="button" data-dashboard-tab="verification">Review providers</button><button class="small-button" type="button" data-dashboard-tab="limits">Price rules</button></div></section></div>`;
  }

  async function renderAdminVerification(host) {
    const profiles = await request(`${API_BASE}/admin/qasai/pending`, { authenticated: true });
    const list = profiles.length ? profiles.map((qasai) => `<article class="qasai-card"><div class="qasai-card-top"><div><h4>${escapeHtml(qasai.name)}</h4><div class="qasai-meta"><span>${escapeHtml(qasai.city)}${qasai.area ? ` · ${escapeHtml(qasai.area)}` : ""}</span><span>${escapeHtml(qasai.phoneNumber)}</span><span>${escapeHtml(qasai.yearsOfExperience)} years experience</span></div></div>${statusChip(qasai.verificationStatus)}</div><p>${escapeHtml(qasai.description || "No service description supplied.")}</p><form class="verify-form" data-verify-form="${qasai.id}"><input name="reason" maxlength="500" placeholder="Rejection reason (required to reject)"><button class="small-button is-primary" type="button" data-verify-qasai="APPROVED" data-qasai-id="${qasai.id}">Approve</button><button class="small-button is-danger" type="button" data-verify-qasai="REJECTED" data-qasai-id="${qasai.id}">Reject</button></form></article>`).join("") : '<div class="empty-state">No Qasai profiles are waiting for review.</div>';
    host.innerHTML = `<div class="dashboard-title-row"><div><h3>Qasai verification</h3><p>Review registration details before providers appear in public search.</p></div></div><div class="qasai-list">${list}</div>`;
  }

  async function renderAdminBookings(host) {
    const bookings = await request(`${API_BASE}/admin/bookings`, { authenticated: true });
    host.innerHTML = `<div class="dashboard-title-row"><div><h3>All bookings</h3><p>Read-only booking audit for marketplace support.</p></div></div>${renderBookingList(bookings, "admin")}`;
  }

  async function renderAdminLimits(host) {
    const limits = await request(`${API_BASE}/admin/price-limits`, { authenticated: true });
    host.innerHTML = `<div class="dashboard-title-row"><div><h3>Platform price rules</h3><p>Active minimum and maximum rates are enforced when Qasai prices are saved and customer bookings are submitted.</p></div></div><section class="panel-card"><div class="price-list">${limits.map((limit) => `<form class="price-edit-row" data-admin-limit-form="${limit.animalCategoryId}"><strong>${escapeHtml(limit.urduName || limit.animalName)}</strong><input type="number" name="minimumPrice" min="0.01" step="0.01" value="${escapeHtml(limit.minimumPrice)}" aria-label="Minimum price" required><input type="number" name="maximumPrice" min="0.01" step="0.01" value="${escapeHtml(limit.maximumPrice)}" aria-label="Maximum price" required><label class="checkbox-label"><input type="checkbox" name="active" ${limit.active ? "checked" : ""}> Active</label><button class="small-button is-primary" type="submit">Save</button></form>`).join("")}</div></section>`;
  }

  function renderProfile(host) {
    const role = currentRole.replace("ROLE_", "");
    host.innerHTML = `<div class="dashboard-title-row"><div><h3>Account profile</h3><p>Your account identity and access role.</p></div></div><section class="panel-card"><div class="profile-grid"><div class="profile-fact"><span>Full name</span><strong>${escapeHtml(currentUser?.fullName || "—")}</strong></div><div class="profile-fact"><span>Account type</span><strong>${escapeHtml(role)}</strong></div><div class="profile-fact"><span>Email address</span><strong>${escapeHtml(currentUser?.email || "Not provided")}</strong></div><div class="profile-fact"><span>Mobile number</span><strong>${escapeHtml(currentUser?.phoneNumber || "Not provided")}</strong></div><div class="profile-fact"><span>Account status</span><strong>${escapeHtml(currentUser?.accountStatus || "—")}</strong></div><div class="profile-fact"><span>Account ID</span><strong>${currentUser?.id == null ? "—" : `#${escapeHtml(currentUser.id)}`}</strong></div>${currentRole === "ROLE_QASAI" ? `<div class="profile-fact"><span>Verification</span><strong>${escapeHtml(currentUser?.verificationStatus || "PENDING")}</strong></div>` : ""}</div></section>`;
  }

  async function handleDashboardClick(event) {
    const tab = event.target.closest("[data-dashboard-tab]");
    if (tab) {
      try { await renderDashboardTab(tab.dataset.dashboardTab); }
      catch (error) { setNotice(error.message, "error"); }
      return;
    }
    const selectQasai = event.target.closest("[data-select-qasai]");
    if (selectQasai) {
      try {
        const detail = await request(`${API_BASE}/public/qasai/${selectQasai.dataset.selectQasai}`);
        renderBookingSelection(detail);
        $("#booking-card-form").scrollIntoView({ behavior: "smooth", block: "start" });
      } catch (error) { setNotice(error.message, "error"); }
      return;
    }
    if (event.target.closest("[data-close-booking]")) {
      $("#booking-selection").innerHTML = "";
      return;
    }
    const cancel = event.target.closest("[data-cancel-booking]");
    if (cancel) {
      if (!window.confirm("Cancel this booking request?")) return;
      cancel.disabled = true;
      try {
        await request(`${API_BASE}/bookings/${cancel.dataset.cancelBooking}/cancel`, {
          method: "PATCH", body: { reason: "Cancelled by customer" }, authenticated: true
        });
        await renderDashboardTab(dashboardTab);
        setNotice("Booking cancelled and the time slot released.");
      } catch (error) { setNotice(error.message, "error"); cancel.disabled = false; }
      return;
    }
    const reviewToggle = event.target.closest("[data-toggle-review]");
    if (reviewToggle) {
      const form = $(`[data-review-form="${reviewToggle.dataset.toggleReview}"]`);
      if (form) form.hidden = !form.hidden;
      return;
    }
    const bookingAction = event.target.closest("[data-booking-action]");
    if (bookingAction) {
      const action = bookingAction.dataset.bookingAction;
      const reason = action === "REJECT" ? window.prompt("Please enter a reason for declining this request:") : "";
      if (action === "REJECT" && !reason?.trim()) return;
      bookingAction.disabled = true;
      try {
        await request(`${API_BASE}/qasai/bookings/${bookingAction.dataset.bookingId}/status`, {
          method: "PATCH", body: { action, reason: reason?.trim() || null }, authenticated: true
        });
        await renderDashboardTab("bookings");
        setNotice(action === "ACCEPT" ? "Booking confirmed." : action === "REJECT" ? "Booking declined and time slot released." : "Booking marked complete.");
      } catch (error) { setNotice(error.message, "error"); bookingAction.disabled = false; }
      return;
    }
    const slotButton = event.target.closest("[data-slot-status]");
    if (slotButton) {
      slotButton.disabled = true;
      try {
        await request(`${API_BASE}/qasai/availability/${slotButton.dataset.slotStatus}/status`, {
          method: "PATCH", body: { status: slotButton.dataset.nextStatus }, authenticated: true
        });
        await renderDashboardTab("manage");
        setNotice(`Availability ${slotButton.dataset.nextStatus === "BLOCKED" ? "blocked" : "reopened"}.`);
      } catch (error) { setNotice(error.message, "error"); slotButton.disabled = false; }
      return;
    }
    const verify = event.target.closest("[data-verify-qasai]");
    if (verify) {
      const form = verify.closest("[data-verify-form]");
      const reason = $("[name=reason]", form)?.value.trim() || "";
      if (verify.dataset.verifyQasai === "REJECTED" && !reason) {
        setNotice("Enter a rejection reason before declining a profile.", "error");
        return;
      }
      verify.disabled = true;
      try {
        await request(`${API_BASE}/admin/qasai/${verify.dataset.qasaiId}/verification`, {
          method: "PATCH", body: { status: verify.dataset.verifyQasai, reason: reason || null }, authenticated: true
        });
        await renderDashboardTab("verification");
        setNotice(`Qasai profile ${verify.dataset.verifyQasai.toLowerCase()}.`);
      } catch (error) { setNotice(error.message, "error"); verify.disabled = false; }
    }
  }

  async function handleDashboardSubmit(event) {
    const form = event.target;
    if (!(form instanceof HTMLFormElement)) return;
    event.preventDefault();
    const values = new FormData(form);
    const restore = setBusy(form, true, "Saving…");
    setNotice();
    try {
      if (form.id === "qasai-search-form") {
        browseCityId = values.get("cityId");
        browseAreaId = values.get("areaId");
        const profiles = await request(`${API_BASE}/public/qasai?cityId=${encodeURIComponent(browseCityId)}&areaId=${encodeURIComponent(browseAreaId)}`);
        $("#qasai-results").innerHTML = renderQasaiCards(profiles);
        $("#booking-selection").innerHTML = "";
        if (!profiles.length) setNotice("No approved providers found for that area.", "info");
        return;
      }
      if (form.id === "create-booking-form") {
        const availabilityId = Number(values.get("availabilityId"));
        const slot = selectedQasai?.availability?.find((item) => item.id === availabilityId);
        const items = $$('[data-booking-category]', form).map((input) => ({
          animalCategoryId: Number(input.dataset.bookingCategory), quantity: Number(input.value)
        })).filter((item) => item.quantity > 0);
        if (!browseCityId || !browseAreaId || !slot || !items.length) {
          setNotice("Choose a location, time slot, and at least one service quantity.", "error");
          return;
        }
        const booking = await request(`${API_BASE}/bookings/direct`, {
          method: "POST",
          authenticated: true,
          body: {
            qasaiId: selectedQasai.id,
            availabilityId,
            cityId: Number(browseCityId),
            areaId: Number(browseAreaId),
            serviceAddress: values.get("serviceAddress").trim(),
            customerPhone: values.get("customerPhone").trim(),
            preferredDate: slot.date,
            items,
            customerNotes: null
          }
        });
        await renderDashboardTab("bookings");
        setNotice(`Booking ${booking.reference} was sent. The selected slot is held while the Qasai responds.`);
        return;
      }
      if (form.matches("[data-review-form]")) {
        await request(`${API_BASE}/reviews`, {
          method: "POST", authenticated: true,
          body: { bookingId: Number(form.dataset.reviewForm), rating: Number(values.get("rating")), reviewText: values.get("reviewText").trim() || null }
        });
        await renderDashboardTab("bookings");
        setNotice("Thank you. Your review has been published.");
        return;
      }
      if (form.id === "availability-form") {
        await request(`${API_BASE}/qasai/availability`, {
          method: "POST", authenticated: true,
          body: { availableDate: values.get("availableDate"), startTime: values.get("startTime"), endTime: values.get("endTime") }
        });
        await renderDashboardTab("manage");
        setNotice("Availability slot added.");
        return;
      }
      if (form.matches("[data-qasai-price-form]")) {
        await request(`${API_BASE}/qasai/prices/${form.dataset.qasaiPriceForm}`, {
          method: "PUT", authenticated: true,
          body: { servicePrice: Number(values.get("servicePrice")), available: values.has("available") }
        });
        await renderDashboardTab("manage");
        setNotice("Service rate saved.");
        return;
      }
      if (form.matches("[data-admin-limit-form]")) {
        await request(`${API_BASE}/admin/price-limits/${form.dataset.adminLimitForm}`, {
          method: "PUT", authenticated: true,
          body: { minimumPrice: Number(values.get("minimumPrice")), maximumPrice: Number(values.get("maximumPrice")), active: values.has("active") }
        });
        await renderDashboardTab("limits");
        setNotice("Platform price rule saved.");
      }
    } catch (error) { setNotice(error.message, "error"); }
    finally { restore(); }
  }

  async function handleDashboardChange(event) {
    if (event.target.matches('#qasai-search-form [name="cityId"]')) {
      browseCityId = event.target.value;
      browseAreaId = "";
      const areaSelect = $('#qasai-search-form [name="areaId"]');
      areaSelect.disabled = true;
      areaSelect.innerHTML = '<option value="">Loading areas…</option>';
      if (!browseCityId) {
        areaSelect.innerHTML = '<option value="">Choose a city first</option>';
        return;
      }
      try {
        const areas = await request(`${API_BASE}/public/areas?cityId=${encodeURIComponent(browseCityId)}`);
        areaSelect.innerHTML = '<option value="">Choose an area</option>' + areas.map((area) => `<option value="${area.id}">${escapeHtml(area.name)}</option>`).join("");
        areaSelect.disabled = false;
      } catch (error) {
        areaSelect.innerHTML = '<option value="">Could not load areas</option>';
        setNotice(error.message, "error");
      }
    }
    if (event.target.matches('#qasai-search-form [name="areaId"]')) browseAreaId = event.target.value;
  }

  function showConnection() {
    const dot = $("#connection-dot");
    const label = $("#connection-label");
    fetch("/actuator/health", { headers: { Accept: "application/json" } })
      .then((response) => {
        if (!response.ok) throw new Error("offline");
        dot.className = "status-dot is-online";
        label.textContent = "Service available";
      })
      .catch(() => {
        dot.className = "status-dot is-offline";
        label.textContent = "Service unavailable";
      });
  }

  $("#dashboard-nav").addEventListener("click", handleDashboardClick);
  $("#dashboard-content").addEventListener("click", handleDashboardClick);
  $("#dashboard-content").addEventListener("submit", handleDashboardSubmit);
  $("#dashboard-content").addEventListener("change", handleDashboardChange);
  $("#register-form").addEventListener("change", handleRegistrationChange);

  $$("[data-view]").forEach((button) => button.addEventListener("click", () => setView(button.dataset.view)));
  $$("[data-role]").forEach((button) => button.addEventListener("click", () => updateRole(button.dataset.role)));
  $$('[data-toggle-password]').forEach((button) => button.addEventListener("click", () => {
    const input = button.parentElement.querySelector("input");
    const visible = input.type === "password";
    input.type = visible ? "text" : "password";
    button.textContent = visible ? "Hide" : "Show";
    button.setAttribute("aria-label", `${visible ? "Hide" : "Show"} password`);
  }));

  $("#login-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    if (!event.currentTarget.reportValidity()) return;
    const form = event.currentTarget;
    const values = new FormData(form);
    const restore = setBusy(form, true, "Signing in…");
    setNotice();
    try {
      const data = await request("/login", { method: "POST", body: { identifier: values.get("identifier").trim(), password: values.get("password") } });
      if (!data?.accessToken || !data?.refreshToken) throw new Error("The server returned an incomplete sign-in response.");
      saveSession(data);
      await showDashboard(data.user, "You’re signed in. Welcome back.");
      form.reset();
    } catch (error) { setNotice(error.message, "error"); }
    finally { restore(); }
  });

  $("#register-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    if (!event.currentTarget.reportValidity()) return;
    const form = event.currentTarget;
    const values = new FormData(form);
    const payload = {
      fullName: values.get("fullName").trim(),
      email: values.get("email").trim() || null,
      phoneNumber: values.get("phoneNumber").trim(),
      password: values.get("password"),
      cityId: normalizeOptionalId(values.get("cityId")),
      areaId: normalizeOptionalId(values.get("areaId"))
    };
    if (accountRole === "customer") payload.completeAddress = values.get("completeAddress").trim() || null;
    else {
      payload.cnicNumber = values.get("cnicNumber").trim();
      payload.yearsOfExperience = Number(values.get("yearsOfExperience"));
      payload.professionalDescription = values.get("professionalDescription").trim() || null;
    }
    const submittingRole = accountRole;
    const restore = setBusy(form, true, "Creating account…");
    setNotice();
    try {
      const path = submittingRole === "customer" ? "/register/customer" : "/register/qasai";
      const data = await request(path, { method: "POST", body: payload });
      const identifier = data?.email || data?.phoneNumber || payload.email || payload.phoneNumber;
      $("#login-form [name=identifier]").value = identifier;
      form.reset();
      updateRole("customer");
      setView("login");
      setNotice(submittingRole === "qasai"
        ? "Your Qasai account has been created and is awaiting admin verification. You can now sign in."
        : "Your customer account has been created. You can now sign in.");
    } catch (error) { setNotice(error.message, "error"); }
    finally { restore(); }
  });

  $("#forgot-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    if (!event.currentTarget.reportValidity()) return;
    const form = event.currentTarget;
    const values = new FormData(form);
    const restore = setBusy(form, true, "Sending request…");
    setNotice();
    try {
      await request("/forgot-password", { method: "POST", body: { identifier: values.get("identifier").trim() } });
      setNotice("If the account exists, reset instructions have been issued. In this setup, ask your administrator for the reset token if no email is configured.", "info");
      form.reset();
    } catch (error) { setNotice(error.message, "error"); }
    finally { restore(); }
  });

  $("#reset-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    if (!event.currentTarget.reportValidity()) return;
    const form = event.currentTarget;
    const values = new FormData(form);
    if (values.get("newPassword") !== values.get("confirmPassword")) {
      setNotice("The passwords do not match. Please check and try again.", "error");
      return;
    }
    const restore = setBusy(form, true, "Updating password…");
    setNotice();
    try {
      await request("/reset-password", { method: "POST", body: { token: values.get("token").trim(), newPassword: values.get("newPassword") } });
      form.reset();
      setView("login");
      setNotice("Your password has been updated. Sign in with your new password.");
    } catch (error) { setNotice(error.message, "error"); }
    finally { restore(); }
  });

  $("#refresh-session").addEventListener("click", async (event) => {
    const button = event.currentTarget;
    button.disabled = true;
    setNotice();
    try {
      const data = await refreshTokens();
      await showDashboard(data.user || session.user, "Your session has been refreshed.");
    } catch (error) {
      clearSession();
      currentUser = null;
      setView("login");
      setNotice(`${error.message} Please sign in again.`, "error");
    } finally { button.disabled = false; }
  });

  $("#logout-button").addEventListener("click", async () => {
    const refreshToken = session?.refreshToken;
    try {
      if (refreshToken) await request("/logout", { method: "POST", body: { refreshToken }, authenticated: true });
    } catch { /* Clear this browser session even if the server is unreachable. */ }
    clearSession();
    currentUser = null;
    setView("login");
    setNotice("You’ve been signed out.");
  });

  async function initialize() {
    showConnection();
    updateRole("customer");
    try { await hydrateRegistrationLocation(); } catch { /* Registration remains usable if the public catalog is temporarily offline. */ }
    if (!session?.accessToken) return setView("login");
    setView("dashboard");
    $("#profile-name").textContent = "Loading your profile…";
    try {
      const user = await loadProfile();
      await showDashboard(user);
    } catch (error) {
      clearSession();
      setView("login");
      setNotice(`${error.message} Please sign in again.`, "info");
    }
  }

  initialize();
})();