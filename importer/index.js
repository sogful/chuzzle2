const state = new URLSearchParams(location.search);
const ready = state.has("ready");
const busy = state.has("busy");
const statusline = document.querySelector(".status");

const message = state.get("status");
const error = message && !busy;
statusline.textContent = error ? message.trimEnd().replace(/[.!?]+$/, "") + "!" : message ||
    (busy ? "Preparing game files" : ready ? "" : "Choose SetupChuzzle2.exe or the folder containing Chuzzle2.exe.");
statusline.classList.toggle("loading", busy);
statusline.hidden = !statusline.textContent;
document.querySelector(".setup").hidden = ready || busy;
document.querySelector(".folder").hidden = ready || busy;
document.querySelector(".play").hidden = !ready || busy;
