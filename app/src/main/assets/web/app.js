(() => {
  "use strict";

  const CHUNK_SIZE = 1024 * 1024; // 1 MiB slices for streaming PUT resume safety
  const state = {
    isHttps: location.protocol === "https:",
    approved: false,
    serverName: "スマートフォン",
    deviceName: "",
    activeTransferId: null,
    isUploading: false,
    cancelled: false,
    ws: null,
    pendingFiles: [],
    uploadItems: new Map(),
    totalBytes: 0,
    totalTransferred: 0,
    speedSamples: [],
  };

  const els = {
    subtitle: document.getElementById("server-subtitle"),
    securityBadge: document.getElementById("security-badge"),
    httpWarning: document.getElementById("http-warning"),
    connectedBanner: document.getElementById("connected-banner"),
    connectedDeviceTitle: document.getElementById("connected-device-title"),
    connectedDeviceSub: document.getElementById("connected-device-sub"),
    connectedStatePill: document.getElementById("connected-state-pill"),
    authSpinner: document.getElementById("auth-spinner"),
    authStatus: document.getElementById("auth-status-text"),
    deviceInput: document.getElementById("device-name-input"),
    retryAuthBtn: document.getElementById("retry-auth-btn"),
    uploadCardTitle: document.getElementById("upload-card-title"),
    sharesCardTitle: document.getElementById("shares-card-title"),
    spaceCard: document.getElementById("space-card"),
    spaceText: document.getElementById("space-text"),
    fat32Warning: document.getElementById("fat32-warning"),
    uploadCard: document.getElementById("upload-card"),
    dropzone: document.getElementById("dropzone"),
    fileInput: document.getElementById("file-input"),
    folderInput: document.getElementById("folder-input"),
    cancelAllBtn: document.getElementById("cancel-all-btn"),
    overallProgress: document.getElementById("overall-progress"),
    overallLabel: document.getElementById("overall-label"),
    overallStats: document.getElementById("overall-stats"),
    overallFill: document.getElementById("overall-fill"),
    overallBytes: document.getElementById("overall-bytes"),
    overallRemaining: document.getElementById("overall-remaining"),
    uploadList: document.getElementById("upload-list"),
    sharesCard: document.getElementById("shares-card"),
    sharesEmpty: document.getElementById("shares-empty"),
    sharesList: document.getElementById("shares-list"),
    refreshSharesBtn: document.getElementById("refresh-shares-btn"),
    footerStatus: document.getElementById("footer-status"),
  };

  function formatBytes(bytes) {
    if (bytes == null || !Number.isFinite(bytes) || bytes < 0) return "--";
    const units = ["B", "KB", "MB", "GB", "TB"];
    let val = bytes;
    let idx = 0;
    while (val >= 1024 && idx < units.length - 1) {
      val /= 1024;
      idx += 1;
    }
    return idx === 0 ? `${Math.round(val)} ${units[idx]}` : `${val.toFixed(1)} ${units[idx]}`;
  }

  function makeSafeId(index) {
    return `f_${Date.now().toString(36)}_${index}`;
  }

  function extractTokenFromHash() {
    const hash = location.hash || "";
    const match = hash.match(/(?:^#|&)t=([^&]+)/);
    let token = null;
    if (match) {
      try {
        token = decodeURIComponent(match[1]);
      } catch (_e) {
        token = null;
      }
    }
    if (hash) {
      history.replaceState(null, "", location.pathname + location.search);
    }
    return token;
  }

  function detectDefaultDeviceName() {
    const ua = navigator.userAgent || "";
    if (/iPhone/i.test(ua)) return "iPhone";
    if (/iPad/i.test(ua)) return "iPad";
    if (/Macintosh/i.test(ua)) return "Mac ブラウザ";
    if (/Windows/i.test(ua)) return "Windows PC";
    if (/Android/i.test(ua)) return "Android ブラウザ";
    return "ブラウザ端末";
  }

  function applySecurityBanner() {
    if (state.isHttps) {
      els.securityBadge.textContent = "HTTPS 暗号化";
      els.securityBadge.classList.add("secure");
      els.httpWarning.classList.add("hidden");
    } else {
      els.securityBadge.textContent = "HTTP (非暗号化)";
      els.securityBadge.classList.add("insecure");
      els.httpWarning.classList.remove("hidden");
    }
  }

  function updateSpaceDisplay(data) {
    if (data && typeof data.availableBytes === "number") {
      els.spaceCard.classList.remove("hidden");
      els.spaceText.textContent =
        typeof data.totalBytes === "number"
          ? `${formatBytes(data.availableBytes)} / ${formatBytes(data.totalBytes)}`
          : formatBytes(data.availableBytes);
      if (data.isLikelyFat32) {
        els.fat32Warning.classList.remove("hidden");
      } else {
        els.fat32Warning.classList.add("hidden");
      }
    }
  }

  function applyPeerIdentity(data) {
    if (data && typeof data.serverName === "string" && data.serverName.trim()) {
      state.serverName = data.serverName.trim();
    }
    if (data && typeof data.deviceName === "string" && data.deviceName.trim()) {
      state.deviceName = data.deviceName.trim();
      if (els.deviceInput && document.activeElement !== els.deviceInput) {
        els.deviceInput.value = state.deviceName;
      }
    } else if (!state.deviceName) {
      state.deviceName = els.deviceInput.value.trim() || detectDefaultDeviceName();
    }
    els.subtitle.textContent = `${state.serverName} と接続中`;
    if (els.uploadCardTitle) {
      els.uploadCardTitle.textContent = `${state.serverName} へ送信`;
    }
    if (els.sharesCardTitle) {
      els.sharesCardTitle.textContent = `${state.serverName} からダウンロード`;
    }
    if (els.connectedDeviceTitle) {
      els.connectedDeviceTitle.textContent = `${state.serverName} が接続中`;
    }
    if (els.connectedDeviceSub) {
      els.connectedDeviceSub.textContent = `この端末: ${state.deviceName} として接続`;
    }
  }

  function setAuthorizedUI() {
    state.approved = true;
    applyPeerIdentity(null);
    if (els.authSpinner) els.authSpinner.classList.add("hidden");
    if (els.connectedBanner) els.connectedBanner.classList.remove("hidden");
    if (els.connectedStatePill) els.connectedStatePill.textContent = "接続済み";
    els.authStatus.textContent = `${state.serverName} との接続が承認されました。送受信を開始できます。`;
    els.retryAuthBtn.classList.add("hidden");
    els.uploadCard.classList.remove("hidden");
    els.sharesCard.classList.remove("hidden");
    loadShares();
  }

  async function initSession() {
    applySecurityBanner();
    els.deviceInput.value = detectDefaultDeviceName();
    const token = extractTokenFromHash();

    try {
      let res;
      if (token) {
        res = await fetch("/api/v1/session", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          credentials: "same-origin",
          body: JSON.stringify({
            token,
            deviceName: els.deviceInput.value.trim() || detectDefaultDeviceName(),
            clientType: "browser",
          }),
        });
      } else {
        res = await fetch("/api/v1/session", {
          method: "GET",
          credentials: "same-origin",
        });
      }
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        const msg =
          data.error === "token_already_used"
            ? "このQRリンクは既に使用済みです。スマホ側で再発行してください。"
            : data.error === "rate_limited"
            ? "認証の試行回数が上限に達しました。しばらく待って再試行してください。"
            : "接続トークンが無効または期限切れです。QRコードを読み直してください。";
        els.authStatus.textContent = msg;
        return;
      }

      applyPeerIdentity(data);
      updateSpaceDisplay(data);
      connectWebSocket();

      if (data.approvalStatus === "approved") {
        setAuthorizedUI();
      } else {
        if (els.authSpinner) els.authSpinner.classList.remove("hidden");
        els.authStatus.textContent = `${state.serverName} 側で接続を承認してください...`;
        pollSessionUntilApproved();
      }
    } catch (_err) {
      if (els.authSpinner) els.authSpinner.classList.add("hidden");
      els.authStatus.textContent = "スマホと通信できませんでした。同じWi-Fiか確認してください。";
      els.retryAuthBtn.classList.remove("hidden");
    }
  }

  async function pollSessionUntilApproved() {
    for (let i = 0; i < 60 && !state.approved; i++) {
      await new Promise((r) => setTimeout(r, 2000));
      try {
        const res = await fetch("/api/v1/session", { credentials: "same-origin" });
        if (!res.ok) break;
        const data = await res.json();
        applyPeerIdentity(data);
        updateSpaceDisplay(data);
        if (data.approvalStatus === "approved") {
          setAuthorizedUI();
          break;
        }
        if (data.approvalStatus === "denied" || data.approvalStatus === "revoked") {
          if (els.authSpinner) els.authSpinner.classList.add("hidden");
          if (els.connectedBanner) els.connectedBanner.classList.add("hidden");
          els.authStatus.textContent = `${state.serverName} 側で接続が拒否または切断されました。`;
          break;
        }
      } catch (_err) {
        // Ignore transient network hiccups while waiting
      }
    }
  }

  function connectWebSocket() {
    if (state.ws) {
      state.ws.close();
      state.ws = null;
    }
    const proto = state.isHttps ? "wss" : "ws";
    const ws = new WebSocket(`${proto}://${location.host}/api/v1/events`);
    state.ws = ws;

    ws.onmessage = (event) => {
      let msg;
      try {
        msg = JSON.parse(event.data);
      } catch (_e) {
        return;
      }
      if (msg.type === "session_status") {
        applyPeerIdentity(msg);
        if (msg.approvalStatus === "approved") {
          setAuthorizedUI();
        } else if (msg.approvalStatus === "denied" || msg.approvalStatus === "revoked") {
          state.approved = false;
          if (els.authSpinner) els.authSpinner.classList.add("hidden");
          if (els.connectedBanner) els.connectedBanner.classList.add("hidden");
          els.authStatus.textContent = `${state.serverName} 側で接続が拒否または切断されました。`;
          els.uploadCard.classList.add("hidden");
          els.sharesCard.classList.add("hidden");
        }
      } else if (msg.type === "shares_updated") {
        loadShares();
      } else if (msg.type === "transfer_decision") {
        if (msg.transferId === state.activeTransferId) {
          handleDecisionMessage(msg);
        }
      } else if (msg.type === "file_progress") {
        if (msg.transferId === state.activeTransferId) {
          updateUploadRowProgress(msg.fileId, msg.transferredBytes, msg.totalBytes, msg.status, msg.errorMessage);
        }
      } else if (msg.type === "cancelled") {
        if (msg.transferId === state.activeTransferId) {
          if (!msg.fileId) {
            state.cancelled = true;
            els.overallLabel.textContent = `${state.serverName} 側で中止されました`;
          } else {
            const item = state.uploadItems.get(msg.fileId);
            if (item) {
              updateUploadRowProgress(msg.fileId, 0, item.file.size, "cancelled", null);
            }
          }
        }
      } else if (msg.type === "stopped") {
        state.cancelled = true;
        state.approved = false;
        if (els.authSpinner) els.authSpinner.classList.add("hidden");
        if (els.connectedBanner) els.connectedBanner.classList.add("hidden");
        els.footerStatus.textContent = `${state.serverName} 側でサーバーが停止されました。`;
        els.uploadCard.classList.add("hidden");
        els.sharesCard.classList.add("hidden");
      }
    };
  }

  async function loadShares() {
    try {
      const res = await fetch("/api/v1/shares", { credentials: "same-origin" });
      if (!res.ok) return;
      const data = await res.json();
      const files = Array.isArray(data.files) ? data.files : [];
      els.sharesList.textContent = "";
      if (files.length === 0) {
        els.sharesEmpty.classList.remove("hidden");
        return;
      }
      els.sharesEmpty.classList.add("hidden");

      for (const file of files) {
        const li = document.createElement("li");
        li.className = "file-item";

        const top = document.createElement("div");
        top.className = "row-between";

        const info = document.createElement("div");
        const name = document.createElement("div");
        name.className = "file-name";
        name.textContent = file.relativePath || file.displayName || "file";

        const meta = document.createElement("div");
        meta.className = "file-meta";
        meta.textContent = formatBytes(file.sizeBytes);

        info.appendChild(name);
        info.appendChild(meta);

        const dl = document.createElement("a");
        dl.className = "btn btn-secondary";
        dl.textContent = "保存";
        dl.href = `/api/v1/shares/${encodeURIComponent(file.fileId)}`;
        dl.setAttribute("download", file.displayName || "download");

        top.appendChild(info);
        top.appendChild(dl);
        li.appendChild(top);
        els.sharesList.appendChild(li);
      }
    } catch (_err) {
      // Ignore temporary refresh errors
    }
  }

  function renderUploadItem(item) {
    const li = document.createElement("li");
    li.className = "file-item";

    const row = document.createElement("div");
    row.className = "row-between";

    const name = document.createElement("div");
    name.className = "file-name";
    name.textContent = item.relativePath;

    const status = document.createElement("div");
    status.className = "status-pill";
    status.textContent = "承認待ち";

    row.appendChild(name);
    row.appendChild(status);

    const track = document.createElement("div");
    track.className = "progress-track";
    const fill = document.createElement("div");
    fill.className = "progress-fill";
    track.appendChild(fill);

    const meta = document.createElement("div");
    meta.className = "file-meta";
    meta.textContent = `0 B / ${formatBytes(item.file.size)}`;

    const err = document.createElement("div");
    err.className = "file-error hidden";

    li.appendChild(row);
    li.appendChild(track);
    li.appendChild(meta);
    li.appendChild(err);
    els.uploadList.appendChild(li);

    item.dom = { status, fill, meta, err };
  }

  function updateUploadRowProgress(fileId, transferred, total, statusText, errorMessage) {
    const item = state.uploadItems.get(fileId);
    if (!item || !item.dom) return;
    const pct = total > 0 ? Math.min(100, Math.round((transferred / total) * 100)) : statusText === "completed" ? 100 : 0;
    item.dom.fill.style.width = `${pct}%`;
    item.dom.fill.classList.toggle("active", statusText === "transferring");
    item.dom.fill.classList.toggle("done", statusText === "completed");
    item.dom.meta.textContent = `${formatBytes(transferred)} / ${formatBytes(total)}`;

    const labels = {
      pending: "承認待ち",
      approved: "承認済み",
      transferring: "送信中",
      paused: "一時停止",
      completed: "完了",
      rejected: "拒否",
      cancelled: "中止",
      failed: "失敗",
    };
    item.dom.status.textContent = labels[statusText] || statusText;
    item.dom.status.className = `status-pill ${statusText || ""}`;
    if (errorMessage) {
      item.dom.err.textContent = errorMessage;
      item.dom.err.classList.remove("hidden");
    }
  }

  function updateOverallBar(transferred, total, bytesPerSecond) {
    els.overallProgress.classList.remove("hidden");
    const pct = total > 0 ? Math.min(100, Math.round((transferred / total) * 100)) : 0;
    els.overallFill.style.width = `${pct}%`;
    els.overallFill.classList.toggle("active", state.isUploading && pct < 100);
    els.overallFill.classList.toggle("done", !state.isUploading && pct >= 100 && total > 0);
    els.overallLabel.textContent = `${pct}%`;
    els.overallStats.textContent = `${formatBytes(bytesPerSecond)}/s`;
    els.overallBytes.textContent = `${formatBytes(transferred)} / ${formatBytes(total)}`;
    els.overallRemaining.textContent = `残り ${formatBytes(Math.max(0, total - transferred))}`;
  }

  async function queueFiles(fileList) {
    const files = Array.from(fileList || []).filter((f) => f && f.size >= 0);
    if (!files.length || !state.approved) return;
    if (state.isUploading) {
      els.footerStatus.textContent = "現在の送信が完了してから追加してください。";
      return;
    }

    state.isUploading = true;
    state.cancelled = false;
    state.uploadItems.clear();
    state.speedSamples = [];
    els.uploadList.textContent = "";
    els.cancelAllBtn.classList.remove("hidden");

    const manifestFiles = [];
    let totalBytes = 0;

    files.forEach((file, index) => {
      const fileId = makeSafeId(index);
      const rawRel = file.webkitRelativePath && file.webkitRelativePath.length > 0
        ? file.webkitRelativePath.replace(/\\/g, "/")
        : file.name;
      const entry = { fileId, file, relativePath: rawRel, mimeType: file.type || "application/octet-stream" };
      state.uploadItems.set(fileId, entry);
      renderUploadItem(entry);
      manifestFiles.push({
        fileId,
        relativePath: rawRel,
        sizeBytes: file.size,
        mimeType: entry.mimeType,
      });
      totalBytes += file.size;
    });
    state.totalBytes = totalBytes;
    state.totalTransferred = 0;
    updateOverallBar(0, totalBytes, 0);

    try {
      const res = await fetch("/api/v1/transfers", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        body: JSON.stringify({
          senderName: els.deviceInput.value.trim() || detectDefaultDeviceName(),
          files: manifestFiles,
        }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        els.overallLabel.textContent = data.message || "送信を開始できませんでした";
        els.overallFill.classList.remove("active");
        els.cancelAllBtn.classList.add("hidden");
        return;
      }
      state.activeTransferId = data.transferId;
      updateSpaceDisplay(data);
      els.overallLabel.textContent = `${state.serverName} の承認を待っています...`;
      await waitForDecisionAndUpload(data.transferId, manifestFiles);
    } catch (_err) {
      els.overallLabel.textContent = "送信リクエストに失敗しました";
      els.overallFill.classList.remove("active");
      els.cancelAllBtn.classList.add("hidden");
    } finally {
      state.isUploading = false;
    }
  }

  let decisionResolver = null;
  function handleDecisionMessage(msg) {
    if (decisionResolver) {
      const fn = decisionResolver;
      decisionResolver = null;
      fn(msg);
    }
  }

  async function waitForDecisionAndUpload(transferId, manifestFiles) {
    // Poll fallback alongside WebSocket so slow mobile wakeups never stall
    let approvedIds = null;
    while (!state.cancelled && approvedIds === null) {
      try {
        const probe = await fetch(
          `/api/v1/transfers/${encodeURIComponent(transferId)}/files/${encodeURIComponent(manifestFiles[0].fileId)}`,
          { credentials: "same-origin" },
        );
        if (probe.status === 401 || probe.status === 403 || probe.status === 404) {
          state.approved = false;
          if (els.connectedBanner) els.connectedBanner.classList.add("hidden");
          els.uploadCard.classList.add("hidden");
          els.sharesCard.classList.add("hidden");
          els.authStatus.textContent = `${state.serverName} との接続が終了しました。`;
          els.overallLabel.textContent = "接続が終了したため送信を中止しました";
          els.overallFill.classList.remove("active");
          els.cancelAllBtn.classList.add("hidden");
          return;
        }
        if (probe.ok) {
          const info = await probe.json();
          if (info.approvalState === "rejected" || info.approvalState === "cancelled") {
            els.overallLabel.textContent = `${state.serverName} 側で送信が拒否または中止されました`;
            els.overallFill.classList.remove("active");
            els.cancelAllBtn.classList.add("hidden");
            return;
          }
          if (info.approvalState === "approved") {
            if (Array.isArray(info.approvedFileIds)) {
              approvedIds = new Set(info.approvedFileIds);
            } else {
              approvedIds = new Set();
              if (info.approved) approvedIds.add(manifestFiles[0].fileId);
            }
            break;
          }
        }
      } catch (_e) {
        // retry
      }
      await new Promise((r) => {
        decisionResolver = (msg) => {
          if (msg.state === "approved") {
            approvedIds = new Set(msg.approvedFileIds || []);
          } else {
            approvedIds = new Set();
          }
          r();
        };
        setTimeout(() => {
          if (decisionResolver) {
            decisionResolver = null;
            r();
          }
        }, 1500);
      });
    }

    if (state.cancelled || !approvedIds || approvedIds.size === 0) {
      els.overallLabel.textContent = "許可されたファイルがありません";
      els.overallFill.classList.remove("active");
      els.cancelAllBtn.classList.add("hidden");
      return;
    }

    let failedCount = 0;
    for (const f of manifestFiles) {
      if (!approvedIds.has(f.fileId)) {
        updateUploadRowProgress(f.fileId, 0, f.sizeBytes, "rejected", null);
        continue;
      }
      if (state.cancelled) break;
      const ok = await uploadSingleFileWithResume(transferId, f.fileId);
      if (!ok) failedCount += 1;
    }
    els.cancelAllBtn.classList.add("hidden");
    els.overallFill.classList.remove("active");
    if (!state.cancelled) {
      els.overallFill.classList.toggle("done", failedCount === 0 && state.totalBytes > 0);
      els.overallLabel.textContent = failedCount > 0
        ? `送信終了（${failedCount} 件失敗）`
        : `${state.serverName} への送信が完了しました`;
    }
  }

  async function uploadSingleFileWithResume(transferId, fileId) {
    const item = state.uploadItems.get(fileId);
    if (!item) return false;
    const file = item.file;
    const total = file.size;

    // Query existing partial bytes before sending
    let offset = 0;
    try {
      const check = await fetch(
        `/api/v1/transfers/${encodeURIComponent(transferId)}/files/${encodeURIComponent(fileId)}`,
        { credentials: "same-origin" },
      );
      if (check.ok) {
        const st = await check.json();
        offset = typeof st.receivedBytes === "number" ? Math.max(0, Math.min(total, st.receivedBytes)) : 0;
      }
    } catch (_e) {
      offset = 0;
    }
    if (offset > 0) {
      state.totalTransferred += offset;
    }

    while (offset < total || (total === 0 && offset === 0)) {
      if (state.cancelled) {
        updateUploadRowProgress(fileId, offset, total, "cancelled", null);
        return false;
      }
      const end = total === 0 ? 0 : Math.min(total, offset + CHUNK_SIZE);
      const blob = total === 0 ? new Blob([]) : file.slice(offset, end);
      const headers = { "Content-Type": "application/octet-stream" };
      if (total > 0) {
        headers["Content-Range"] = `bytes ${offset}-${end - 1}/${total}`;
      }
      try {
        const res = await fetch(
          `/api/v1/transfers/${encodeURIComponent(transferId)}/files/${encodeURIComponent(fileId)}`,
          { method: "PUT", headers, body: blob, credentials: "same-origin" },
        );
        const data = await res.json().catch(() => ({}));
        if (!res.ok) {
          updateUploadRowProgress(fileId, offset, total, "failed", data.message || data.error || "送信エラー");
          return false;
        }
        const nextOffset = typeof data.receivedBytes === "number" ? data.receivedBytes : end;
        const delta = Math.max(0, nextOffset - offset);
        offset = nextOffset;
        state.totalTransferred += delta;
        recordSpeedAndUpdateBar();
        updateUploadRowProgress(fileId, offset, total, offset >= total ? "completed" : "transferring", null);
        if (total === 0) break;
        if (delta === 0 && offset < total) {
          updateUploadRowProgress(fileId, offset, total, "failed", "送信が進みませんでした");
          return false;
        }
      } catch (_err) {
        updateUploadRowProgress(fileId, offset, total, "failed", "通信が中断されました");
        return false;
      }
    }
    return true;
  }

  function recordSpeedAndUpdateBar() {
    const now = performance.now();
    state.speedSamples.push({ t: now, b: state.totalTransferred });
    const cutoff = now - 3000;
    while (state.speedSamples.length > 2 && state.speedSamples[0].t < cutoff) {
      state.speedSamples.shift();
    }
    let bps = 0;
    if (state.speedSamples.length >= 2) {
      const first = state.speedSamples[0];
      const last = state.speedSamples[state.speedSamples.length - 1];
      const dt = (last.t - first.t) / 1000;
      if (dt > 0) bps = (last.b - first.b) / dt;
    }
    updateOverallBar(state.totalTransferred, state.totalBytes, bps);
  }

  // Event bindings
  els.retryAuthBtn.addEventListener("click", () => initSession());
  els.refreshSharesBtn.addEventListener("click", () => loadShares());
  els.fileInput.addEventListener("change", (e) => {
    const selected = Array.from(e.target.files || []);
    e.target.value = "";
    queueFiles(selected);
  });
  els.folderInput.addEventListener("change", (e) => {
    const selected = Array.from(e.target.files || []);
    e.target.value = "";
    queueFiles(selected);
  });

  els.cancelAllBtn.addEventListener("click", async () => {
    state.cancelled = true;
    if (state.activeTransferId) {
      await fetch(`/api/v1/transfers/${encodeURIComponent(state.activeTransferId)}`, {
        method: "DELETE",
        credentials: "same-origin",
      }).catch(() => {});
    }
    els.overallLabel.textContent = "中止しました";
    els.cancelAllBtn.classList.add("hidden");
  });

  ["dragenter", "dragover"].forEach((evt) => {
    els.dropzone.addEventListener(evt, (e) => {
      e.preventDefault();
      els.dropzone.classList.add("dragover");
    });
  });
  ["dragleave", "drop"].forEach((evt) => {
    els.dropzone.addEventListener(evt, (e) => {
      e.preventDefault();
      els.dropzone.classList.remove("dragover");
    });
  });
  els.dropzone.addEventListener("drop", (e) => {
    if (e.dataTransfer && e.dataTransfer.files) {
      queueFiles(e.dataTransfer.files);
    }
  });

  initSession();
})();
