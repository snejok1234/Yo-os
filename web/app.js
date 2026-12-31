(() => {
  "use strict";
  const CONFIG_KEY = "yoai.web.config.v1";
  const HISTORY_KEY = "yoai.web.history.v1";
  const defaults = { endpoint: "https://api.openai.com/v1", model: "", apiKey: "", nickname: "", tone: "Естественный", verbosity: "Сбалансированно", temperature: 0.7, systemPrompt: "" };
  const $ = (id) => document.getElementById(id);
  const read = (key, fallback) => { try { const value = localStorage.getItem(key); return value ? JSON.parse(value) : fallback; } catch { return fallback; } };
  let config = { ...defaults, ...read(CONFIG_KEY, {}) };
  let history = read(HISTORY_KEY, []);
  let busy = false;
  let previousFocus = null;

  const save = () => { localStorage.setItem(CONFIG_KEY, JSON.stringify(config)); localStorage.setItem(HISTORY_KEY, JSON.stringify(history.slice(-100))); };
  const endpointUrl = () => {
    const raw = config.endpoint.trim().replace(/\/+$/, "");
    const url = new URL(raw);
    if (url.protocol !== "https:" && !["localhost", "127.0.0.1"].includes(url.hostname)) throw new Error("Адрес API должен использовать HTTPS.");
    if (url.username || url.password || url.search || url.hash) throw new Error("Убери логин, пароль и параметры из адреса API.");
    return raw.endsWith("/chat/completions") ? raw : raw + "/chat/completions";
  };
  const systemMessage = () => [
    "Ты YO! AI — кроссплатформенный помощник YO! OS. Отвечай естественно, по-русски и по делу. Учитывай историю диалога. Если запрос неоднозначен, задай один короткий уточняющий вопрос.",
    "Стиль общения: " + config.tone + ". Подробность ответов: " + config.verbosity + ".",
    config.nickname ? "Обращайся к пользователю: " + config.nickname + "." : "",
    config.systemPrompt ? "Дополнительная системная инструкция:\n" + config.systemPrompt : ""
  ].filter(Boolean).join("\n\n");

  function addMessage(role, content, isError = false) {
    history.push({ role, content: String(content) });
    history = history.slice(-100);
    save();
    renderMessage(role, content, isError);
  }
  function renderMessage(role, content, isError = false) {
    $("welcome").hidden = true;
    const item = document.createElement("article");
    item.className = "message " + (role === "user" ? "user" : "assistant") + (isError ? " error" : "");
    const avatar = document.createElement("div");
    avatar.className = "avatar";
    avatar.textContent = role === "user" ? "Я" : "YO!";
    const bubble = document.createElement("div");
    bubble.className = "bubble";
    bubble.textContent = content;
    item.append(avatar, bubble);
    $("messages").append(item);
    $("conversation").scrollTop = $("conversation").scrollHeight;
  }
  function renderHistory() {
    $("messages").replaceChildren();
    if (!history.length) { $("welcome").hidden = false; return; }
    $("welcome").hidden = true;
    history.forEach((m) => renderMessage(m.role, m.content));
  }
  function setStatus(text, ready = false) {
    $("connection-state").lastChild?.remove();
    $("connection-state").classList.toggle("ready", ready);
    $("connection-state").append(document.createTextNode(text));
  }
  function updateStatus() {
    const ready = Boolean(config.endpoint && config.model && config.apiKey);
    setStatus(ready ? "Подключение настроено" : "Не настроен", ready);
  }
  function openSettings() {
    previousFocus = document.activeElement;
    $("endpoint").value = config.endpoint;
    $("model").value = config.model;
    $("api-key").value = config.apiKey;
    $("nickname").value = config.nickname;
    $("tone").value = config.tone;
    $("verbosity").value = config.verbosity;
    $("temperature").value = config.temperature;
    $("temperature-value").value = Number(config.temperature).toFixed(1);
    $("system-prompt").value = config.systemPrompt;
    $("test-result").textContent = "";
    $("settings-modal").hidden = false;
    $("close-settings").focus();
  }
  function closeSettings() {
    $("settings-modal").hidden = true;
    previousFocus?.focus?.();
  }
  function readForm() {
    return {
      endpoint: $("endpoint").value.trim(),
      model: $("model").value.trim(),
      apiKey: $("api-key").value.trim(),
      nickname: $("nickname").value.trim(),
      tone: $("tone").value,
      verbosity: $("verbosity").value,
      temperature: Math.min(2, Math.max(0, Number($("temperature").value))),
      systemPrompt: $("system-prompt").value.trim()
    };
  }
  async function request(messages, signal) {
    const url = endpointUrl();
    if (!config.model || !config.apiKey) throw new Error("Сначала укажи модель и API-ключ в настройках.");
    const response = await fetch(url, {
      method: "POST",
      headers: { "Authorization": "Bearer " + config.apiKey, "Content-Type": "application/json", "Accept": "application/json" },
      body: JSON.stringify({ model: config.model, messages, temperature: Number(config.temperature) }),
      signal
    });
    const raw = await response.text();
    let data;
    try { data = JSON.parse(raw); } catch { throw new Error("API вернул некорректный ответ (HTTP " + response.status + ")."); }
    if (!response.ok) throw new Error(data?.error?.message || "Ошибка API: HTTP " + response.status);
    const content = data?.choices?.[0]?.message?.content;
    if (typeof content === "string" && content.trim()) return content.trim();
    if (Array.isArray(content)) return content.map((part) => part.text || "").join("\n").trim() || "Модель вернула пустой ответ.";
    throw new Error("API вернул ответ без текста. Проверь модель и совместимость endpoint.");
  }
  async function send() {
    if (busy) return;
    const text = $("prompt").value.trim();
    if (!text) return;
    if (!config.model || !config.apiKey) { openSettings(); $("test-result").textContent = "Для начала укажи модель и API-ключ."; return; }
    $("prompt").value = "";
    addMessage("user", text);
    busy = true;
    $("send").disabled = true;
    $("send").textContent = "…";
    const pending = document.createElement("div");
    pending.className = "message";
    pending.id = "pending";
    const bubble = document.createElement("div");
    bubble.className = "bubble";
    bubble.textContent = "YO! AI формирует ответ…";
    pending.append(bubble);
    $("messages").append(pending);
    try {
      const answer = await request([{ role: "system", content: systemMessage() }, ...history.filter((m) => m.role === "user" || m.role === "assistant").slice(-30)], undefined);
      pending.remove();
      addMessage("assistant", answer);
    } catch (error) {
      pending.remove();
      const message = error instanceof TypeError
        ? "Не удалось выполнить сетевой запрос. Проверь интернет, адрес API и поддержку CORS провайдером."
        : (error.message || "Неизвестная ошибка подключения.");
      renderMessage("assistant", "Ошибка: " + message, true);
    } finally {
      busy = false;
      $("send").disabled = false;
      $("send").textContent = "↑";
      $("prompt").focus();
    }
  }
  async function testConnection() {
    const before = config;
    config = { ...config, ...readForm() };
    $("test-result").textContent = "Проверяю соединение…";
    $("test-connection").disabled = true;
    try {
      await request([{ role: "user", content: "Ответь одним словом: подключение работает." }]);
      $("test-result").textContent = "Подключение работает. Проверь ответ в диалоге.";
    } catch (error) {
      $("test-result").textContent = error instanceof TypeError
        ? "Браузер не получил ответ. Проверь CORS, HTTPS и интернет."
        : (error.message || "Не удалось подключиться.");
    } finally {
      config = before;
      $("test-connection").disabled = false;
    }
  }

  $("new-chat").addEventListener("click", () => { history = []; save(); renderHistory(); });
  $("open-settings").addEventListener("click", openSettings);
  $("mobile-settings").addEventListener("click", openSettings);
  $("welcome-settings").addEventListener("click", openSettings);
  $("close-settings").addEventListener("click", closeSettings);
  $("cancel-settings").addEventListener("click", closeSettings);
  $("settings-modal").addEventListener("click", (event) => { if (event.target === $("settings-modal")) closeSettings(); });
  document.addEventListener("keydown", (event) => { if (event.key === "Escape" && !$("settings-modal").hidden) closeSettings(); });
  document.querySelectorAll(".tab").forEach((tab) => tab.addEventListener("click", () => {
    document.querySelectorAll(".tab").forEach((item) => item.classList.toggle("active", item === tab));
    document.querySelectorAll(".tab-panel").forEach((panel) => { panel.hidden = panel.dataset.panel !== tab.dataset.tab; panel.classList.toggle("active", !panel.hidden); });
  }));
  $("temperature").addEventListener("input", () => { $("temperature-value").value = Number($("temperature").value).toFixed(1); });
  $("save-settings").addEventListener("click", () => {
    const next = readForm();
    if (!next.endpoint || !next.model || !next.apiKey) { $("test-result").textContent = "Заполни адрес API, модель и API-ключ."; document.querySelector('[data-tab="connection"]').click(); return; }
    try { const url = new URL(next.endpoint); if (url.protocol !== "https:" && !["localhost", "127.0.0.1"].includes(url.hostname)) throw new Error("Используй HTTPS-адрес API."); }
    catch (error) { $("test-result").textContent = error.message || "Проверь адрес API."; document.querySelector('[data-tab="connection"]').click(); return; }
    config = { ...defaults, ...next };
    save(); updateStatus(); closeSettings();
  });
  $("test-connection").addEventListener("click", testConnection);
  $("clear-data").addEventListener("click", () => {
    if (!confirm("Удалить сохранённые настройки и все диалоги в этом браузере?")) return;
    localStorage.removeItem(CONFIG_KEY); localStorage.removeItem(HISTORY_KEY);
    config = { ...defaults }; history = []; renderHistory(); updateStatus(); openSettings();
  });
  $("send").addEventListener("click", send);
  $("prompt").addEventListener("keydown", (event) => { if (event.key === "Enter" && !event.shiftKey) { event.preventDefault(); send(); } });
  updateStatus();
  renderHistory();
  if ("serviceWorker" in navigator && location.protocol.startsWith("http")) navigator.serviceWorker.register("./sw.js").catch(() => {});
})();