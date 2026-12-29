/** The e-mails the platform sent, read from GreenMail, which scripts/dev-all.sh starts: none leaves the machine. */
const GREENMAIL = 'http://localhost:8090/api/user';

interface Mail {
  subject: string;
  /** as sent, headers included */
  mimeMessage: string;
}

/**
 * The last e-mail to an address whose text matches, as soon as it is there: what the expression's first group holds.
 * A mail tells a code or a link in its text, its HTML or both, encoded each their way.
 */
export async function readInTheMail(address: string, wanted: RegExp, seconds = 30): Promise<string> {
  const until = Date.now() + seconds * 1000;
  let seen: Mail[] = [];
  while (Date.now() < until) {
    seen = await mails(address);
    for (const mail of [...seen].reverse()) {
      const found = wanted.exec(textOf(mail.mimeMessage));
      if (found) return found[1] ?? found[0];
    }
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
  throw new Error(`No e-mail to ${address} says ${wanted}; it received: ${seen.map((m) => m.subject).join(', ') || 'none'}`);
}

/** The code to confirm an address with, from Zitadel's e-mail. */
export const codeSentTo = (address: string) => readInTheMail(address, /[Cc]ode[^<]*?\b([A-Z0-9]{6})\b/);

async function mails(address: string): Promise<Mail[]> {
  const answer = await fetch(`${GREENMAIL}/${encodeURIComponent(address)}/messages/INBOX/`);
  // nobody has written to them yet
  if (!answer.ok) return [];
  return await answer.json() as Mail[];
}

/** A message's parts, decoded, tags and entities out of the way except the links' addresses. */
function textOf(mime: string): string {
  return mime.split(/\r?\n--/).map((part) => {
    const cut = part.search(/\r?\n\r?\n/);
    const head = part.slice(0, cut);
    const body = part.slice(cut).trim();
    if (/base64/i.test(head)) return Buffer.from(body, 'base64').toString('utf8');
    if (!/quoted-printable/i.test(head)) return body;
    return Buffer.from(body.replace(/=\r?\n/g, '').replace(/=([0-9A-F]{2})/gi, (_, hex: string) => String.fromCharCode(parseInt(hex, 16))), 'latin1')
      .toString('utf8');
  }).join('\n').replaceAll('&amp;', '&').replaceAll('&#x3D;', '=').replaceAll('&#61;', '=');
}
