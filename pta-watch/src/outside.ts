/**
 * The check from the outside (.github/workflows/watch.yml): the public addresses answer, their certificates last, and
 * the watcher in the cluster is alive. No dependency: Node runs it as it is.
 *
 * What the operator already knows is what ntfy still has (12 hours): so it rings when something changes, and again
 * after 12 hours. Fails when something does not answer.
 */
import { connect } from 'node:tls';

const DAY = 86_400_000;
const addresses = (process.env.PTA_WATCH_ADDRESSES ?? '').split(/[\s,]+/).filter(Boolean);
const { PTA_NTFY_TOPIC: topic = '', PTA_NTFY_URL: ntfy = 'https://ntfy.sh' } = process.env;
if (!addresses.length || !topic) {
  console.error('PTA_WATCH_ADDRESSES (a variable) and PTA_NTFY_TOPIC (a secret) are to be set: deploy/PLAYBOOK.md, section 14');
  process.exit(2);
}

/** What is wrong with an address; undefined: nothing. */
async function wrong(address: string): Promise<string | undefined> {
  const name = address.replace(/^https?:\/\//, '');
  try {
    const { status } = await fetch(address, { redirect: 'manual', signal: AbortSignal.timeout(15_000) });
    // a redirection to the sign-in is an answer
    return status < 400 ? undefined : `${name} does not answer as it should (${status})`;
  } catch (e) {
    const cause = (e as { cause?: { code?: string } }).cause?.code ?? (e as Error).name;
    return `${name} does not answer (${cause})`;
  }
}

/** The certificate's end, when it is near. */
function certificate(address: string): Promise<string | undefined> {
  const { protocol, hostname, port, host } = new URL(address);
  if (protocol !== 'https:') return Promise.resolve(undefined);
  return new Promise((done) => {
    const socket = connect({ host: hostname, port: Number(port || 443), servername: hostname, timeout: 15_000 }, () => {
      const end = new Date(socket.getPeerCertificate().valid_to);
      socket.destroy();
      done(end.getTime() - Date.now() < 14 * DAY ? `the certificate of ${host} ends on ${end.toISOString().slice(0, 10)}` : undefined);
    });
    // no answer: wrong() says so
    socket.on('timeout', () => { socket.destroy(); done(undefined); }).on('error', () => done(undefined));
  });
}

async function known(): Promise<string[]> {
  const response = await fetch(`${ntfy}/${topic}/json?poll=1&since=12h`, { signal: AbortSignal.timeout(15_000) });
  if (!response.ok) throw new Error(`ntfy answers ${response.status}`);
  const messages = (await response.text()).split('\n').filter(Boolean).map((line) => JSON.parse(line)).filter((m) => m.tags?.includes('outside'));
  const last = messages.at(-1);
  return last?.tags.includes('wrong') ? last.message.split('\n').filter((line: string) => line.startsWith('- ')).map((line: string) => line.slice(2)) : [];
}

async function ring(title: string, lines: string[], tags: string[]): Promise<void> {
  const response = await fetch(ntfy, { method: 'POST', signal: AbortSignal.timeout(15_000),
    body: JSON.stringify({ topic, title, message: lines.join('\n'), priority: tags.includes('wrong') ? 5 : 3, tags: ['outside', ...tags],
      click: 'https://github.com/vondacho/pt-agency/blob/main/deploy/PLAYBOOK.md#14-an-alert-came' }) });
  if (!response.ok) throw new Error(`ntfy answers ${response.status}`);
}

let failing = (await Promise.all(addresses.map(async (a) => (await wrong(a)) && a))).filter((a) => a !== undefined && a !== '') as string[];
if (failing.length) {
  // once more, a little later: the Internet stumbles
  await new Promise((later) => setTimeout(later, Number(process.env.PTA_WATCH_AGAIN_AFTER || 60) * 1000));
}
const down = (await Promise.all(failing.map(wrong))).filter((line) => line !== undefined) as string[];
const ending = (await Promise.all([...new Set(addresses.map((a) => new URL(a).origin))].map(certificate))).filter((line) => line !== undefined) as string[];
const now = [...down, ...ending].sort();
// the reason in brackets may change while it is the same thing
const same = (line: string) => line.replace(/ \(.*\)$/, '').replace(' as it should', '');

let code = down.length ? 1 : 0;
console.log(now.length ? now.join('\n') : `${addresses.length} addresses answer`);
try {
  const before = await known();
  const news = now.filter((line) => !before.some((b) => same(b) === same(line)));
  const over = before.filter((line) => !now.some((n) => same(n) === same(line)));
  if (news.length || (over.length && now.length)) await ring('Operhythm, seen from the outside', now.map((line) => `- ${line}`), ['wrong', 'rotating_light']);
  else if (over.length) await ring('Operhythm answers again', ['All the addresses answer again.'], ['over', 'white_check_mark']);
} catch (e) {
  console.error(`the phone could not be told: ${(e as Error).message}`);
  code = 1;
}
process.exitCode = code;
