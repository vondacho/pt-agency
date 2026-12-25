/**
 * A demo business's brand files, drawn from its colours and its motif: no photos, so no licences. The portals take
 * them as an owner's would be: logo.svg, favicon.svg, banner-1.svg, banner-2.svg, theme.css, messages.json.
 */

export interface Look {
  /** what the pictures show: mountains, ribbons, stones, plates, chevrons or leaves */
  motif: string;
  /** buttons and links by day (white text on it stays readable) */
  accent: string;
  /** buttons and links by night */
  accentDark: string;
  /** the header under the banner */
  header: string;
  /** the page's pale background */
  tint: string;
}

export interface BrandFile {
  name: string;
  contentType: string;
  data: Buffer;
}

const W = 2400;
const H = 900;

/** The motif's shapes in a box of the given size; variant: another arrangement of the same shapes. */
function motif(look: Look, w: number, h: number, variant: number, light: string): string {
  const a = look.accent;
  switch (look.motif) {
    case 'mountains': {
      const peaks = variant === 0
        ? [[0.05, 0.45], [0.28, 0.2], [0.5, 0.5], [0.72, 0.15], [0.95, 0.4]]
        : [[0.0, 0.5], [0.2, 0.3], [0.42, 0.12], [0.66, 0.42], [0.86, 0.22], [1, 0.45]];
      const ridge = peaks.map(([x, y]) => `${x * w},${y * h + h * 0.25}`).join(' ');
      const far = peaks.map(([x, y]) => `${x * w + w * 0.08},${y * h * 0.8 + h * 0.18}`).join(' ');
      return `<polygon points="0,${h} ${far} ${w},${h}" fill="${light}" opacity="0.18"/>`
        + `<polygon points="0,${h} ${ridge} ${w},${h}" fill="${a}" opacity="0.55"/>`
        + peaks.slice(1, -1).map(([x, y]) => {
          const px = x * w; const py = y * h + h * 0.25;
          return `<polygon points="${px},${py} ${px - w * 0.04},${py + h * 0.1} ${px + w * 0.04},${py + h * 0.1}" fill="#ffffff" opacity="0.85"/>`;
        }).join('');
    }
    case 'ribbons': {
      let out = '';
      for (let i = 0; i < 5; i++) {
        const y = h * (0.2 + i * 0.15) + (variant ? h * 0.05 : 0);
        const amp = h * (0.12 + 0.03 * i);
        out += `<path d="M0,${y} C${w * 0.25},${y - amp} ${w * 0.45},${y + amp} ${w * 0.7},${y} S${w * 0.95},${y - amp} ${w},${y}" `
          + `stroke="${i % 2 ? light : a}" stroke-width="${h * 0.035}" fill="none" opacity="${0.35 + 0.1 * i}" stroke-linecap="round"/>`;
      }
      return out;
    }
    case 'stones': {
      const stones = variant === 0 ? [[0.62, 0.78, 0.2, 0.09], [0.66, 0.6, 0.15, 0.07], [0.69, 0.46, 0.1, 0.055], [0.71, 0.36, 0.06, 0.04]]
        : [[0.3, 0.8, 0.18, 0.08], [0.33, 0.64, 0.13, 0.065], [0.8, 0.78, 0.16, 0.075], [0.82, 0.62, 0.1, 0.05]];
      return `<circle cx="${w * 0.15}" cy="${h * 0.2}" r="${h * 0.5}" fill="${light}" opacity="0.08"/>`
        + stones.map(([x, y, rx, ry], i) => `<ellipse cx="${x * w}" cy="${y * h}" rx="${rx * w}" ry="${ry * h * 2}" fill="${i % 2 ? light : a}" opacity="${0.5 + i * 0.1}"/>`).join('');
    }
    case 'plates': {
      const y = h * 0.55;
      const plate = (x: number, r: number, o: number) => `<circle cx="${x}" cy="${y}" r="${r}" fill="none" stroke="${a}" stroke-width="${r * 0.35}" opacity="${o}"/>`
        + `<circle cx="${x}" cy="${y}" r="${r * 0.15}" fill="${light}" opacity="${o}"/>`;
      const x0 = variant ? w * 0.3 : w * 0.55;
      return `<rect x="${x0 - w * 0.02}" y="${y - h * 0.02}" width="${w * 0.42}" height="${h * 0.04}" rx="${h * 0.02}" fill="${light}" opacity="0.6"/>`
        + plate(x0 + w * 0.03, h * 0.28, 0.8) + plate(x0 + w * 0.09, h * 0.22, 0.6)
        + plate(x0 + w * 0.37, h * 0.28, 0.8) + plate(x0 + w * 0.31, h * 0.22, 0.6);
    }
    case 'chevrons': {
      let out = '';
      for (let i = 0; i < 6; i++) {
        const x = w * (variant ? 0.25 : 0.45) + i * w * 0.08;
        out += `<polyline points="${x},${h * 0.2} ${x + w * 0.06},${h * 0.5} ${x},${h * 0.8}" fill="none" stroke="${i % 2 ? light : a}" `
          + `stroke-width="${h * 0.05}" stroke-linecap="round" stroke-linejoin="round" opacity="${0.25 + i * 0.12}"/>`;
      }
      return out;
    }
    default: { // leaves
      const leaf = (x: number, y: number, s: number, r: number, c: string, o: number) =>
        `<path transform="translate(${x},${y}) rotate(${r}) scale(${s})" d="M0,0 C40,-60 120,-60 160,0 C120,60 40,60 0,0 Z M0,0 L160,0" `
        + `fill="${c}" stroke="${light}" stroke-width="3" opacity="${o}"/>`;
      const spots = variant === 0 ? [[0.6, 0.5, 3.2, -25], [0.74, 0.35, 2.4, 20], [0.8, 0.7, 2.8, -60], [0.5, 0.75, 2, 35]]
        : [[0.35, 0.55, 3, 15], [0.5, 0.3, 2.2, -35], [0.82, 0.55, 3.4, 160], [0.68, 0.78, 2, 70]];
      return spots.map(([x, y, s, r], i) => leaf(x * w, y * h, s, r, i % 2 ? light : a, 0.55 + i * 0.1)).join('');
    }
  }
}

function banner(look: Look, variant: number): string {
  const light = mix(look.accent, '#ffffff', 0.55);
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${W}" height="${H}" viewBox="0 0 ${W} ${H}">`
    + `<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="${variant ? 1 : 0.4}">`
    + `<stop offset="0" stop-color="${look.header}"/><stop offset="1" stop-color="${mix(look.header, look.accent, 0.55)}"/></linearGradient></defs>`
    + `<rect width="${W}" height="${H}" fill="url(#g)"/>${motif(look, W, H, variant, light)}</svg>`;
}

/** The part of the banner's width the motif spans: the logo is that part, square (padded above and below). */
const SPAN: Record<string, [number, number]> = {
  mountains: [0.16, 0.84], ribbons: [0.3, 0.7], stones: [0.38, 0.88], plates: [0.42, 1.08], chevrons: [0.39, 0.97], leaves: [0.4, 0.96],
};

function logo(look: Look): string {
  const s = 512;
  const light = mix(look.accent, '#ffffff', 0.6);
  const [from, to] = SPAN[look.motif] ?? [0.3, 0.7];
  const side = Math.round((to - from) * W);
  const x = Math.round(from * W);
  // mountains stand on the logo's bottom edge; the other motifs are in its middle
  const y = look.motif === 'mountains' ? H - side : Math.round((H - side) / 2);
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${s}" height="${s}" viewBox="${x} ${y} ${side} ${side}">`
    + `<defs><clipPath id="c"><rect x="${x}" y="${y}" width="${side}" height="${side}" rx="${side * 0.22}"/></clipPath></defs>`
    + `<g clip-path="url(#c)"><rect x="${x}" y="${y}" width="${side}" height="${side}" fill="${look.header}"/>${motif(look, W, H, 0, light)}</g></svg>`;
}

function theme(look: Look, name: string): string {
  const dark = mix(look.header, '#000000', 0.45);
  const night = (indent: string) => [
    `--bg: ${dark};`, `--surface: ${mix(dark, '#ffffff', 0.05)};`, `--border: ${mix(dark, '#ffffff', 0.14)};`,
    `--track: ${mix(dark, '#ffffff', 0.09)};`, '--text: #f3f3f1;', '--text-secondary: #b9b9b3;',
    `--accent: ${look.accentDark};`, `--on-accent: ${dark};`, '--muted: #b9b9b3;', `--muted-tint: ${mix(dark, '#ffffff', 0.07)};`,
  ].map((l) => indent + l).join('\n');
  return `/* ${name} (a demo business): its colours, made up for the demonstration. */
:root {
  --bg: ${look.tint};
  --surface: #ffffff;
  --border: ${mix(look.tint, look.header, 0.12)};
  --track: ${mix(look.tint, look.header, 0.06)};
  --text: ${mix(look.header, '#000000', 0.2)};
  --text-secondary: ${mix(look.header, '#808080', 0.5)};
  --accent: ${look.accent};
  --on-accent: #ffffff;
  --muted: #5a5a5a;
  --muted-tint: ${mix(look.tint, look.accent, 0.06)};
  --header-bg: ${look.header};
  --header-overlay: linear-gradient(90deg, ${rgba(look.header, 0.92)} 0%, ${rgba(look.header, 0.55)} 45%, ${rgba(look.header, 0)} 80%);
}

@media (prefers-color-scheme: dark) {
  :root:not([data-theme='light']) {
${night('    ')}
  }
}

:root[data-theme='dark'] {
${night('  ')}
}

/* the logo is a square picture with its own background */
.logo.is-image {
  background: transparent;
}
`;
}

/** The brand files of a business: its pictures, theme and site texts ({@code texts}: language → key → text). */
export function brandFiles(name: string, look: Look, texts: Record<string, Record<string, string>>): BrandFile[] {
  const svg = (n: string, s: string): BrandFile => ({ name: n, contentType: 'image/svg+xml', data: Buffer.from(s) });
  const messages: Record<string, Record<string, Record<string, string>>> = {};
  for (const [language, entries] of Object.entries(texts)) {
    for (const [key, text] of Object.entries(entries)) {
      const [group, item] = key.split('.');
      ((messages[language] ??= {})[group] ??= {})[item] = text;
    }
  }
  return [
    svg('logo.svg', logo(look)),
    svg('favicon.svg', logo(look)),
    svg('banner-1.svg', banner(look, 0)),
    svg('banner-2.svg', banner(look, 1)),
    { name: 'theme.css', contentType: 'text/css; charset=utf-8', data: Buffer.from(theme(look, name)) },
    { name: 'messages.json', contentType: 'application/json', data: Buffer.from(`${JSON.stringify(messages, null, 2)}\n`) },
  ];
}

function rgb(hex: string): [number, number, number] {
  const h = hex.replace('#', '');
  return [0, 2, 4].map((i) => parseInt(h.substring(i, i + 2), 16)) as [number, number, number];
}

/** {@code a} moved towards {@code b} by {@code t} (0..1). */
function mix(a: string, b: string, t: number): string {
  const [x, y] = [rgb(a), rgb(b)];
  return `#${x.map((v, i) => Math.round(v + (y[i] - v) * t).toString(16).padStart(2, '0')).join('')}`;
}

function rgba(hex: string, alpha: number): string {
  const [r, g, b] = rgb(hex);
  return `rgb(${r} ${g} ${b} / ${alpha})`;
}
