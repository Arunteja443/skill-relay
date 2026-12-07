"use strict";

const orbitColors = {
  active: ["#f2ffd5", "#cef99a", "#73aa65", "#192a38", "#ccfc97"],
  done: ["#d4ffed", "#7ce8c9", "#427487", "#171f38", "#a0ffe0"],
  upcoming: ["#eee1ff", "#a490fc", "#5f4fab", "#1c173c", "#ad96fa"],
  blocked: ["#ffe6df", "#e3a8b5", "#966177", "#302135", "#ffbacc"]
};

class RelayOrbit {
  constructor(canvas, {hero = false, select} = {}) {
    this.canvas = canvas;
    this.context = canvas.getContext("2d");
    this.hero = hero;
    this.select = select;
    this.nodes = [];
    this.pointer = {x: 0, y: 0};
    this.tilt = {x: 0, y: 0};
    this.screenNodes = [];
    this.enabled = false;
    this.visible = true;
    this.frame = 0;
    this.elapsed = 0;
    this.lastFrame = 0;
    if (!this.context) return;

    const resize = () => {
      this.width = canvas.clientWidth;
      this.height = canvas.clientHeight;
      const density = Math.min(window.devicePixelRatio || 1, 2);
      canvas.width = Math.max(1, Math.round(this.width * density));
      canvas.height = Math.max(1, Math.round(this.height * density));
      this.context.setTransform(density, 0, 0, density, 0, 0);
      this.refresh();
    };
    new ResizeObserver(resize).observe(canvas);
    new IntersectionObserver(([entry]) => {
      this.visible = entry.isIntersecting;
      this.refresh();
    }).observe(canvas);
    document.addEventListener("visibilitychange", () => this.refresh());
    canvas.addEventListener("pointermove", event => {
      if (!this.enabled || event.pointerType === "touch") return;
      const rect = canvas.getBoundingClientRect();
      this.pointer = {
        x: (event.clientY - rect.top) / rect.height - .5,
        y: (event.clientX - rect.left) / rect.width - .5
      };
    });
    canvas.addEventListener("pointerleave", () => { this.pointer = {x: 0, y: 0}; });
    if (this.select) canvas.addEventListener("click", event => this.pick(event));
    resize();
  }

  setMotion(enabled) {
    this.enabled = enabled;
    if (!enabled) {
      this.pointer = {x: 0, y: 0};
      this.tilt = {x: 0, y: 0};
    }
    this.refresh();
  }

  setPath(nodes, selected) {
    this.nodes = nodes;
    this.selected = selected;
    this.refresh();
  }

  refresh() {
    if (!this.context || !this.width || !this.height) return;
    this.draw();
    if (!this.enabled || !this.visible || document.hidden) {
      cancelAnimationFrame(this.frame);
      this.frame = 0;
      this.lastFrame = 0;
      return;
    }
    if (!this.frame) this.frame = requestAnimationFrame(time => this.tick(time));
  }

  tick(time) {
    this.frame = 0;
    if (!this.enabled || !this.visible || document.hidden) {
      this.lastFrame = 0;
      return;
    }
    if (this.lastFrame) this.elapsed += Math.min(time - this.lastFrame, 50) / 1000;
    this.lastFrame = time;
    this.tilt.x += (this.pointer.x - this.tilt.x) * .07;
    this.tilt.y += (this.pointer.y - this.tilt.y) * .07;
    this.draw();
    this.frame = requestAnimationFrame(next => this.tick(next));
  }

  pick(event) {
    const rect = this.canvas.getBoundingClientRect();
    const x = event.clientX - rect.left;
    const y = event.clientY - rect.top;
    for (const point of [...this.screenNodes].reverse()) {
      if (Math.hypot(x - point.x, y - point.y) <= Math.max(15, point.radius)) {
        this.select(point.index);
        return;
      }
    }
  }

  draw() {
    const ctx = this.context;
    const {width, height, hero} = this;
    const scale = Math.min(width / (hero ? 6.0 : 5.9), height / (hero ? 3.75 : 3.2));
    const angleY = -.37 + Math.sin(this.elapsed * .32) * .24 + this.tilt.y * .6;
    const angleX = .23 + Math.sin(this.elapsed * .21) * .11 + this.tilt.x * .42;
    const angleZ = -.20;
    const project = ([x, y, z]) => {
      const x1 = x * Math.cos(angleY) + z * Math.sin(angleY);
      const z1 = z * Math.cos(angleY) - x * Math.sin(angleY);
      const y1 = y * Math.cos(angleX) - z1 * Math.sin(angleX);
      const depth = y * Math.sin(angleX) + z1 * Math.cos(angleX);
      const layer = 6.8 / (6.8 - depth);
      return {
        x: width * .51 + (x1 * Math.cos(angleZ) - y1 * Math.sin(angleZ)) * layer * scale,
        y: height * .50 + (x1 * Math.sin(angleZ) + y1 * Math.cos(angleZ)) * layer * scale,
        layer, depth
      };
    };
    const path = t => {
      const phase = (t - .48) * Math.PI * 2.18;
      return [(t * 2 - 1) * 2.31, -.49 * Math.sin(phase) + .24 * Math.sin(phase * 2), .71 * Math.cos(phase)];
    };

    ctx.clearRect(0, 0, width, height);
    this.drawOrbits(ctx, project);
    this.trace(ctx, project, path, 44, "#7a70b8", hero ? 1.4 : 1.1);
    const nodes = this.nodes.map((node, index) => {
      const t = this.nodes.length === 1 ? .5 : .055 + .89 * index / (this.nodes.length - 1);
      return {...project(path(t)), index, tone: node.tone};
    }).sort((a, b) => a.depth - b.depth);
    for (const node of nodes) {
      const dominant = node.index === this.selected && hero;
      const selected = node.index === this.selected;
      node.radius = scale * (dominant ? .58 : selected ? .23 : hero ? .21 : .13) * node.layer;
      this.orb(ctx, node, selected);
    }
    this.screenNodes = nodes;
  }

  drawOrbits(ctx, project) {
    for (let i = 0; i < 4; i++) {
      const radius = 1.3 + .24 * i;
      const inclination = -.8 + .48 * i;
      this.trace(ctx, project, t => {
        const angle = t * 2 * Math.PI;
        const minor = .72 * Math.sin(angle);
        return [radius * Math.cos(angle), minor * Math.cos(inclination), minor * Math.sin(inclination) + .22];
      }, 56, i % 2 ? "rgba(198,155,255,.31)" : "rgba(130,144,254,.30)", 1);
    }
    for (let i = 0; i < (this.hero ? 50 : 25); i++) {
      const x = Math.sin(i * 4.17 + 1) * 2.95;
      const y = Math.cos(i * 5.32) * 1.65;
      const z = Math.sin(i * 2.13) * 1.45;
      const point = project([x, y, z]);
      ctx.fillStyle = i % 5 === 0 ? "#ac9ae2" : "#4b416d";
      ctx.fillRect(point.x, point.y, point.layer, point.layer);
    }
  }

  trace(ctx, project, points, count, color, width) {
    ctx.beginPath();
    for (let i = 0; i <= count; i++) {
      const p = project(points(i / count));
      if (i === 0) ctx.moveTo(p.x, p.y);
      else ctx.lineTo(p.x, p.y);
    }
    ctx.strokeStyle = color;
    ctx.lineWidth = width;
    ctx.stroke();
  }

  orb(ctx, {x, y, radius, tone}, selected) {
    const colors = orbitColors[tone];
    const glow = ctx.createRadialGradient(x, y, radius * .65, x, y, radius * 2.4);
    glow.addColorStop(0, colors[4] + "5e");
    glow.addColorStop(1, colors[4] + "00");
    ctx.fillStyle = glow;
    ctx.fillRect(x - radius * 2.4, y - radius * 2.4, radius * 4.8, radius * 4.8);
    const surface = ctx.createRadialGradient(x - radius * .36, y - radius * .42, radius * .04, x, y, radius * 1.12);
    colors.slice(0, 4).forEach((color, i) => surface.addColorStop([0, .32, .66, 1][i], color));
    ctx.beginPath();
    ctx.arc(x, y, radius, 0, Math.PI * 2);
    ctx.fillStyle = surface;
    ctx.fill();
    ctx.strokeStyle = colors[4] + "b0";
    ctx.lineWidth = 1;
    ctx.stroke();
    if (selected) {
      ctx.beginPath();
      ctx.arc(x, y, radius * 1.21 + 2, 0, Math.PI * 2);
      ctx.strokeStyle = colors[4] + "c8";
      ctx.stroke();
    }
  }
}
