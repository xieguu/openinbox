// Open URL-friendly API for external integrations:
// - GET/POST /api/open/register : create a user and personal mailbox (custom or random)
// - GET      /api/open/messages : fetch latest N (default 3) messages for an email address
import { Hono, type Context } from 'hono';
import type { AppBindings } from '../types';
import { all, first, isUniqueViolation } from '../db/db';
import { badRequest, conflict, notFound, unauthorized } from '../lib/errors';
import { newId } from '../lib/ids';
import { parseJson } from '../lib/json';
import { safeEqual } from '../lib/crypto';
import { hashPassword, passwordProblem } from '../lib/password';
import { generatePassword } from '../services/users';
import { assertAddressFree, mailboxStatements, memberStatement, validateNewAddress } from '../services/mailboxes';
import { auditStmt } from '../services/audit';
import { clientIp } from '../auth/middleware';
import type { Address } from '../mail/address';

export const open = new Hono<AppBindings>();

// Optional API key protection: if OPEN_API_KEY is configured in Worker env/secrets,
// require it via ?key=..., X-API-Key, or Authorization: Bearer ...
open.use('*', async (c, next) => {
  const expected = c.env.OPEN_API_KEY?.trim();
  if (!expected) return next();
  const authHeader = c.req.header('authorization') ?? '';
  const bearer = authHeader.toLowerCase().startsWith('bearer ') ? authHeader.slice(7).trim() : '';
  const provided = c.req.query('key') ?? c.req.header('x-api-key') ?? bearer;
  if (!provided || !safeEqual(provided, expected)) {
    throw unauthorized('Invalid or missing API key.');
  }
  return next();
});

function randomLocalPart(length = 10): string {
  const alphabet = 'abcdefghjkmnpqrstuvwxyz23456789';
  const bytes = crypto.getRandomValues(new Uint8Array(length));
  return [...bytes].map((b) => alphabet[b % alphabet.length]).join('');
}

interface RegisterParams {
  email?: string;
  prefix?: string;
  localPart?: string;
  domain?: string;
  password?: string;
  name?: string;
}

async function readRegisterParams(c: Context<AppBindings>): Promise<RegisterParams> {
  const q = c.req.query();
  let jsonBody: Record<string, unknown> = {};
  if (c.req.method === 'POST') {
    const ct = c.req.header('content-type') ?? '';
    if (ct.includes('application/json')) {
      jsonBody = (await c.req.json().catch(() => ({}))) as Record<string, unknown>;
    }
  }
  const pick = (key: string): string | undefined => {
    const v = jsonBody[key] ?? q[key];
    return typeof v === 'string' && v.trim() ? v.trim() : undefined;
  };
  return {
    email: pick('email'),
    prefix: pick('prefix'),
    localPart: pick('localPart'),
    domain: pick('domain'),
    password: pick('password'),
    name: pick('name'),
  };
}

async function handleRegister(c: Context<AppBindings>) {
  const params = await readRegisterParams(c);
  let localPart = params.localPart ?? params.prefix;
  let domainName = params.domain?.toLowerCase();

  if (params.email) {
    const trimmed = params.email.trim().toLowerCase();
    const at = trimmed.lastIndexOf('@');
    if (at <= 0 || at === trimmed.length - 1) {
      throw badRequest('Invalid email format.');
    }
    localPart = trimmed.slice(0, at);
    domainName = trimmed.slice(at + 1);
  }

  const domain = domainName
    ? await first<{ id: number; name: string }>(c.env.DB, 'SELECT id, name FROM domains WHERE lower(name) = ?', domainName)
    : await first<{ id: number; name: string }>(c.env.DB, 'SELECT id, name FROM domains ORDER BY id ASC LIMIT 1');

  if (!domain) {
    throw notFound(domainName ? `Domain not found: ${domainName}` : 'No domain configured in this instance.');
  }

  const finalLocal = (localPart || randomLocalPart()).toLowerCase();
  const address = validateNewAddress(finalLocal, domain.name);
  await assertAddressFree(c.env.DB, address);

  const password = params.password || generatePassword();
  const problem = passwordProblem(password);
  if (problem) throw badRequest(problem, 'weak_password');

  const displayName = (params.name || finalLocal).trim();
  const userId = newId();
  const now = Date.now();
  const mb = mailboxStatements(c.env.DB, {
    domainId: domain.id,
    address,
    displayName,
  });

  try {
    await c.env.DB.batch([
      c.env.DB.prepare(
        "INSERT INTO users (id, email, name, password_hash, role, must_change_password, created_at) VALUES (?, ?, ?, ?, 'member', 0, ?)",
      ).bind(userId, address, displayName, await hashPassword(password), now),
      ...mb.statements,
      memberStatement(c.env.DB, mb.mailboxId, userId, true),
      auditStmt(c.env.DB, {
        userId,
        action: 'open.register',
        target: address,
        ip: clientIp(c),
      }),
    ]);
  } catch (e) {
    if (isUniqueViolation(e)) throw conflict(`${address} already has an account or is in use.`);
    throw e;
  }

  const origin = new URL(c.req.url).origin;
  const msgParams = new URLSearchParams({ email: address });
  const key = c.req.query('key');
  if (key) msgParams.set('key', key);
  const messagesUrl = `${origin}/api/open/messages?${msgParams.toString()}`;

  return new Response(
    JSON.stringify(
      {
        ok: true,
        id: userId,
        email: address,
        password,
        name: displayName,
        mailboxId: mb.mailboxId,
        messagesUrl,
      },
      null,
      2,
    ),
    {
      status: 200,
      headers: { 'Content-Type': 'application/json; charset=utf-8' },
    },
  );
}

open.get('/register', handleRegister);
open.post('/register', handleRegister);

interface MessageRow {
  id: number;
  thread_id: number;
  direction: string;
  status: string;
  from_addr: string;
  from_name: string;
  to_addrs: string;
  subject: string;
  snippet: string;
  sent_at: number;
  created_at: number;
  is_read: number;
  has_attachments: number;
  text: string | null;
  html: string | null;
}

function extractLinks(text: string, html: string | null): string[] {
  const seen = new Set<string>();
  const links: string[] = [];
  const skipPattern = /\.(?:png|jpe?g|gif|svg|webp|ico|woff2?|otf|ttf|css)(?:$|[?#])|fonts\.googleapis\.com|\/wf\/open\?/i;

  const add = (raw: string) => {
    const cleaned = raw.replace(/&amp;/gi, '&').replace(/[.,;:!?)]+$/, '').trim();
    if (!/^https?:\/\//i.test(cleaned)) return;
    if (skipPattern.test(cleaned)) return;
    if (!seen.has(cleaned)) {
      seen.add(cleaned);
      links.push(cleaned);
    }
  };

  if (html) {
    for (const m of html.matchAll(/href\s*=\s*["'](https?:\/\/[^"']+)["']/gi)) {
      if (m[1]) add(m[1]);
    }
  }
  for (const m of text.matchAll(/https?:\/\/[^\s<>"'`)\]]+/gi)) {
    add(m[0]);
  }
  return links;
}

function extractCode(subject: string, text: string): string | null {
  const combined = `${subject}\n${text}`;
  // 1. Keyword-anchored 4-8 digit code (Chinese & English)
  const anchored = combined.match(/(?:验证码|校验码|动态码|安全码|临时码|verification\s*code|security\s*code|passcode|otp|code|pin)[^\n\d]{0,20}\b(\d{4,8})\b/i);
  if (anchored?.[1]) return anchored[1];
  // 2. Standalone 4-8 digit line (e.g. "\n781700\n")
  const standaloneLine = text.match(/^\s*(\d{4,8})\s*$/m);
  if (standaloneLine?.[1]) return standaloneLine[1];
  // 3. Standalone 6-digit number (avoids 4-digit years and 5-digit zip codes)
  const sixDigit = combined.match(/\b(\d{6})\b/);
  if (sixDigit?.[1]) return sixDigit[1];
  return null;
}

function cleanText(raw: string): string {
  return raw
    // Strip invisible email preheader padding chars (e.g. U+034F, U+2007, U+200B-U+200D, U+FEFF, U+00AD)
    .replace(/[\u034f\u2007\u200b-\u200f\ufeff\u00ad\u2060]+/g, '')
    .replace(/\r\n/g, '\n')
    .replace(/[ \t]+\n/g, '\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
}

function pickPrimaryLink(links: string[]): string | null {
  if (!links.length) return null;
  const priority = /(?:magic-link|verify|confirm|activate|reset|login|signin|sign-in|auth|token=|code=)/i;
  const ignored = /(?:unsubscribe|footerUnsub|privacy|terms|twitter\.com|x\.com|linkedin\.com|youtube\.com|instagram\.com|facebook\.com)/i;
  return links.find((u) => priority.test(u)) ?? links.find((u) => !ignored.test(u)) ?? links[0] ?? null;
}

function formatTimeBj(ms: number): string {
  // Format as YYYY-MM-DD HH:mm:ss (UTC+8)
  const d = new Date(ms + 8 * 3600 * 1000);
  return d.toISOString().replace('T', ' ').slice(0, 19);
}

open.get('/messages', async (c) => {
  const email = (c.req.query('email') ?? '').trim().toLowerCase();
  if (!email) throw badRequest('Missing required query parameter: email');

  const rawLimit = Number(c.req.query('limit') ?? '3');
  const limit = Number.isFinite(rawLimit) ? Math.min(Math.max(Math.trunc(rawLimit), 1), 50) : 3;
  const direction = (c.req.query('direction') ?? 'in').toLowerCase();
  if (!['in', 'out', 'all'].includes(direction)) {
    throw badRequest('Invalid direction. Use "in", "out", or "all".');
  }
  const full = c.req.query('full') === '1' || c.req.query('full') === 'true';
  const includeText = c.req.query('text') === '1' || c.req.query('text') === 'true';
  const includeHtml = c.req.query('html') === '1' || c.req.query('html') === 'true';
  const format = (c.req.query('format') ?? 'text').toLowerCase();

  const addrRow = await first<{ mailbox_id: number; address: string }>(
    c.env.DB,
    'SELECT mailbox_id, address FROM addresses WHERE lower(address) = ?',
    email,
  );
  if (!addrRow) throw notFound(`Mailbox not found for ${email}`);

  const dirClause = direction === 'all' ? '' : 'AND m.direction = ?';
  const bindings: unknown[] = direction === 'all' ? [addrRow.mailbox_id, limit] : [addrRow.mailbox_id, direction, limit];

  const rows = await all<MessageRow>(
    c.env.DB,
    `SELECT m.id, m.thread_id, m.direction, m.status, m.from_addr, m.from_name, m.to_addrs,
            m.subject, m.snippet, m.sent_at, m.created_at, m.is_read, m.has_attachments,
            mb.text, mb.html
     FROM messages m
     LEFT JOIN message_bodies mb ON mb.message_id = m.id
     WHERE m.mailbox_id = ? ${dirClause}
     ORDER BY m.sent_at DESC, m.id DESC
     LIMIT ?`,
    ...bindings,
  );

  if (format !== 'json' && !full && !includeHtml) {
    const header = `邮箱: ${addrRow.address} (共 ${rows.length} 封)`;
    if (!rows.length) {
      return new Response(`${header}\n\n暂无邮件\n`, {
        status: 200,
        headers: { 'Content-Type': 'text/plain; charset=utf-8' },
      });
    }
    const blocks = rows.map((r, i) => {
      const text = cleanText(r.text ?? '');
      const links = extractLinks(text, r.html);
      const code = extractCode(r.subject, text);
      const link = pickPrimaryLink(links);
      const fromStr = r.from_name ? `${r.from_name} <${r.from_addr}>` : r.from_addr;
      const parts = [
        `[${i + 1}] ${r.subject || '(无主题)'}\n发件人: ${fromStr}\n时间: ${formatTimeBj(r.sent_at)}`,
      ];
      if (code) {
        parts.push(code);
      }
      if (link) {
        parts.push(link);
      }
      if (!code && !link) {
        parts.push('(无验证码或链接)');
      }
      if (includeText && text) {
        parts.push(text);
      }
      return parts.join('\n\n');
    });

    return new Response(`${header}\n\n\n${blocks.join('\n\n\n')}\n`, {
      status: 200,
      headers: { 'Content-Type': 'text/plain; charset=utf-8' },
    });
  }

  const payload = {
    ok: true,
    email: addrRow.address,
    count: rows.length,
    messages: rows.map((r) => {
      const text = cleanText(r.text ?? '');
      const links = extractLinks(text, r.html);
      const code = extractCode(r.subject, text);
      const link = pickPrimaryLink(links);
      const fromStr = r.from_name ? `${r.from_name} <${r.from_addr}>` : r.from_addr;

      if (!full && !includeHtml) {
        return {
          from: fromStr,
          subject: r.subject,
          time: new Date(r.sent_at).toISOString(),
          code,
          link,
          ...(includeText ? { text } : {}),
        };
      }

      return {
        id: r.id,
        threadId: r.thread_id,
        direction: r.direction,
        status: r.status,
        from: { name: r.from_name, address: r.from_addr },
        to: parseJson<Address[]>(r.to_addrs, []),
        subject: r.subject,
        snippet: r.snippet,
        code,
        link,
        links,
        text,
        ...(includeHtml ? { html: r.html ?? null } : {}),
        sentAt: r.sent_at,
        createdAt: r.created_at,
        isRead: !!r.is_read,
        hasAttachments: !!r.has_attachments,
      };
    }),
  };

  return new Response(JSON.stringify(payload, null, 2), {
    status: 200,
    headers: { 'Content-Type': 'application/json; charset=utf-8' },
  });
});
