const state = new URLSearchParams(location.search);
const ready = state.has("ready");
const busy = state.has("busy");
const statusline = document.querySelector(".status");

statusline.textContent = state.get("status") ||
    (busy ? "preparing game files" : ready ? "" : "choose SetupChuzzle2.exe or the folder containing Chuzzle2.exe");
statusline.hidden = !statusline.textContent;
document.querySelector(".setup").hidden = ready || busy;
document.querySelector(".folder").hidden = ready || busy;
document.querySelector(".play").hidden = !ready || busy;
document.querySelector(".progress").hidden = !busy;
