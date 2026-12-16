const rings = [
    {y: 0.94, r: 0.60, n: 15, size: 0.115, secs: 150},
    {y: 1.22, r: 0.55, n: 14, size: 0.1, secs: 122},
    {y: 1.48, r: 0.50, n: 13, size: 0.085, secs: 98}
];

function buildrings() {
    const host = document.querySelector(".bigstars");
    if (!host) return;
    rings.forEach(function(spec, index) {
        const clip = document.createElement("div");
        clip.className = "ringclip";
        clip.style.top = "calc(var(--u) * " + spec.y + ")";
        clip.style.width = "calc(var(--u) * " + (spec.r * 2 + spec.size) + ")";
        clip.style.height = "calc(var(--u) * " + (spec.r * 2 + spec.size) + ")";
        const ring = document.createElement("div");
        ring.className = "ring";
        ring.style.animationDuration = spec.secs + "s";
        if (index % 2) ring.style.animationDirection = "reverse";
        for (let i = 0; i < spec.n; i++) {
            const angle = (i / spec.n) * Math.PI * 2;
            const star = document.createElement("img");
            star.src = "assets/images/star.png";
            star.alt = "";
            star.style.left = "calc(var(--u) * " + (Math.sin(angle) * spec.r).toFixed(4) + ")";
            star.style.top = "calc(var(--u) * " + (-Math.cos(angle) * spec.r).toFixed(4) + ")";
            star.style.width = "calc(var(--u) * " + spec.size + ")";
            star.style.transform = "translate(-50%, -50%) rotate("
                + (angle * 180 / Math.PI).toFixed(1) + "deg)";
            ring.appendChild(star);
        }
        clip.appendChild(ring);
        host.appendChild(clip);
    });
}

buildrings();
