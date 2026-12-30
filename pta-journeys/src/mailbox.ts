/** The e-mails the platform sent, read from GreenMail, which scripts/dev-all.sh starts: none leaves the machine. */
const GREENMAIL = 'http://localhost:8090/api/user';

export interface Mail {
  subject: string;
  /** as sent, headers included */
  mimeMessage: string;
}

/**
 * The last e-mail to an address whose text matches, as soon as it is there: what the expression's first group holds.
 * A mail tells a code or a link in its text, its HTML or both, encoded each their way.
 */
export async function readInTheMail(address: string, wanted: RegExp, seconds = 30): Promise<string> {
  const { found } = await theMail(address, wanted, seconds);
  return found;
}

/** The same, with the e-mail itself, to be shown. */
export async function theMail(address: string, wanted: RegExp, seconds = 30): Promise<{ found: string; mail: Mail }> {
  const until = Date.now() + seconds * 1000;
  let seen: Mail[] = [];
  while (Date.now() < until) {
    seen = await mails(address);
    for (const mail of [...seen].reverse()) {
      const found = wanted.exec(textOf(mail.mimeMessage));
      if (found) return { found: found[1] ?? found[0], mail };
    }
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
  throw new Error(`No e-mail to ${address} says ${wanted}; it received: ${seen.map((m) => m.subject).join(', ') || 'none'}`);
}

/** The code to confirm an address with, from Zitadel's e-mail. */
export const CODE = /[Cc]ode[^<]*?\b([A-Z0-9]{6})\b/;

async function mails(address: string): Promise<Mail[]> {
  const answer = await fetch(`${GREENMAIL}/${encodeURIComponent(address)}/messages/INBOX/`);
  // nobody has written to them yet
  if (!answer.ok) return [];
  return await answer.json() as Mail[];
}

interface Part { type: string; body: string }

/** A message's parts, decoded. */
function partsOf(mime: string): Part[] {
  return mime.split(/\r?\n--/).map((part) => {
    const cut = part.search(/\r?\n\r?\n/);
    const head = part.slice(0, cut);
    const body = part.slice(cut).trim();
    const type = /^content-type:\s*([\w/]+)/im.exec(head)?.[1].toLowerCase() ?? '';
    if (/base64/i.test(head)) return { type, body: Buffer.from(body, 'base64').toString('utf8') };
    if (!/quoted-printable/i.test(head)) return { type, body };
    return { type, body: unquoted(body.replace(/=\r?\n/g, '')) };
  });
}

const unquoted = (text: string) => Buffer.from(text.replace(/=([0-9A-F]{2})/gi, (_, hex: string) => String.fromCharCode(parseInt(hex, 16))), 'latin1').toString('utf8');

/** All a message says, tags and entities out of the way except the links' addresses. */
function textOf(mime: string): string {
  return partsOf(mime).map(({ body }) => body).join('\n').replaceAll('&amp;', '&').replaceAll('&#x3D;', '=').replaceAll('&#61;', '=');
}

/** A header's words: =?UTF-8?Q?s=C3=A9ance?= */
const words = (header: string) => header.replace(/\?=\s+=\?/g, '?==?').replace(/=\?utf-8\?([qb])\?(.*?)\?=/gi, (_, how: string, said: string) =>
  (how.toLowerCase() === 'b' ? Buffer.from(said, 'base64').toString('utf8') : unquoted(said.replaceAll('_', ' '))));
const plain = (text: string) => text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('"', '&quot;');

export const subjectOf = (mail: Mail) => words(mail.subject);

/** An e-mail as a page, as a mail program shows it: its HTML if it has some, else its text. */
export function drawn(mail: Mail): string {
  const from = /^from:\s*(.*(?:\r?\n[ \t].*)*)/im.exec(mail.mimeMessage)?.[1].replace(/\r?\n\s+/g, ' ') ?? '';
  // Name <address>, or address (Name)
  const name = (/^"?(.*?)"?\s*<.*>$/.exec(words(from)) ?? /\((.*)\)$/.exec(words(from)))?.[1] || words(from);
  const parts = partsOf(mail.mimeMessage);
  const html = parts.find((part) => part.type === 'text/html')?.body;
  const text = parts.find((part) => part.type === 'text/plain')?.body ?? '';
  const inside = html ? /<body[^>]*>([^]*)<\/body>/i.exec(html)?.[1] ?? html : `<pre>${plain(text)}</pre>`;
  const styles = html ? [...html.matchAll(/<style[^>]*>[^]*?<\/style>/gi)].map(([style]) => style).join('') : '';
  return `<!doctype html><html><head><meta charset="utf-8">${styles}<style>
    html { background: #e9ecf1; } body { margin: 0; font: 16px/1.55 system-ui, sans-serif; color: #17191d; }
    body { zoom: 1.2; } .mail { max-width: 860px; margin: 48px auto; background: #fff; border-radius: 14px; box-shadow: 0 8px 30px #1c23401f; overflow: hidden; }
    .mail > header { display: flex; gap: 16px; align-items: center; padding: 24px 32px; border-bottom: 1px solid #e2e5ea; }
    .mail > header i { flex: none; width: 48px; height: 48px; border-radius: 50%; background: #2f5bd3; color: #fff; display: grid; place-items: center; font: 600 20px system-ui; }
    .mail > header h1 { margin: 0; font: 650 22px/1.3 system-ui, sans-serif; } .mail > header p { margin: 2px 0 0; color: #5c6370; }
    .mail > div { padding: 28px 32px 36px; overflow-wrap: anywhere; } .mail pre { font: inherit; white-space: pre-wrap; margin: 0; }
  </style></head><body><article class="mail"><header><i>${plain(name.trim()[0]?.toUpperCase() ?? '')}</i><div>
    <h1>${plain(subjectOf(mail))}</h1><p>${plain(name)}</p></div></header><div>${inside}</div></article></body></html>`;
}
