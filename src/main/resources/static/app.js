const statusEl = document.getElementById("status");
const confirmBtn = document.getElementById("confirmBtn");
const pollBtn = document.getElementById("pollBtn");
const eventsEl = document.getElementById("events");

let lastRequestId = null;
let lastHoldId = null;
let pollTimer = null;

function uid(prefix) {
  return `${prefix}-${crypto.randomUUID()}`;
}

function showStatus(data, note = "") {
  const text = note ? `${note}\n\n${JSON.stringify(data, null, 2)}` : JSON.stringify(data, null, 2);
  statusEl.textContent = text;
  statusEl.className = "status";
  if (data && data.status) {
    statusEl.classList.add(String(data.status).toLowerCase());
  }
}

async function loadEvents() {
  const res = await fetch("/api/events");
  const events = await res.json();
  eventsEl.innerHTML = "";
  for (const event of events) {
    const card = document.createElement("article");
    card.className = "event-card";
    card.innerHTML = `
      <div>
        <strong>${event.name}</strong>
        <div class="meta">${event.id}</div>
      </div>
      <div class="meta">
        remaining ${event.remaining} / ${event.capacity}<br/>
        queue ${event.queueDepth}
      </div>`;
    card.addEventListener("click", () => {
      document.getElementById("eventId").value = event.id;
    });
    eventsEl.appendChild(card);
  }
}

async function pollRequest(requestId) {
  const res = await fetch(`/api/requests/${encodeURIComponent(requestId)}`);
  if (!res.ok) {
    showStatus({ error: await res.text() }, "Poll failed");
    return null;
  }
  const data = await res.json();
  showStatus(data, "Request status");
  if (data.status === "HELD") {
    lastHoldId = data.holdId;
    confirmBtn.disabled = false;
    if (pollTimer) {
      clearInterval(pollTimer);
      pollTimer = null;
    }
  }
  if (data.status === "REJECTED" && pollTimer) {
    clearInterval(pollTimer);
    pollTimer = null;
  }
  return data;
}

document.getElementById("refreshEvents").addEventListener("click", () => {
  loadEvents().catch((err) => showStatus({ error: String(err) }));
});

document.getElementById("holdForm").addEventListener("submit", async (event) => {
  event.preventDefault();
  confirmBtn.disabled = true;
  lastHoldId = null;
  lastRequestId = uid("hold");
  pollBtn.disabled = false;

  const body = {
    requestId: lastRequestId,
    eventId: document.getElementById("eventId").value.trim(),
    userId: document.getElementById("userId").value.trim(),
    quantity: Number(document.getElementById("quantity").value),
  };

  const res = await fetch("/api/holds", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  const data = await res.json();
  showStatus(data, res.ok ? "Hold response" : "Hold failed");

  if (data.status === "HELD") {
    lastHoldId = data.holdId;
    confirmBtn.disabled = false;
  }
  if (data.status === "QUEUED") {
    if (pollTimer) clearInterval(pollTimer);
    pollTimer = setInterval(() => {
      pollRequest(lastRequestId).catch((err) => showStatus({ error: String(err) }));
    }, 500);
  }
  loadEvents().catch(() => {});
});

confirmBtn.addEventListener("click", async () => {
  if (!lastHoldId) return;
  const res = await fetch(`/api/holds/${encodeURIComponent(lastHoldId)}/confirm`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ requestId: uid("confirm") }),
  });
  const data = await res.json();
  showStatus(data, res.ok ? "Confirm response" : "Confirm failed");
  confirmBtn.disabled = true;
  loadEvents().catch(() => {});
});

pollBtn.addEventListener("click", () => {
  if (!lastRequestId) return;
  pollRequest(lastRequestId).catch((err) => showStatus({ error: String(err) }));
});

loadEvents().catch((err) => showStatus({ error: String(err) }));
