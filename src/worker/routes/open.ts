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

  return c.json({
    ok: true,
    id: userId,
    email: address,
    password,
    name: displayName,
    mailboxId: mb.mailboxId,
    messagesUrl,
  });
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

open.get('/messages', async (c) => {
  const email = (c.req.query('email') ?? '').trim().toLowerCase();
  if (!email) throw badRequest('Missing required query parameter: email');

  const rawLimit = Number(c.req.query('limit') ?? '3');
  const limit = Number.isFinite(rawLimit) ? Math.min(Math.max(Math.trunc(rawLimit), 1), 50) : 3;
  const direction = (c.req.query('direction') ?? 'in').toLowerCase();
  if (!['in', 'out', 'all'].includes(direction)) {
    throw badRequest('Invalid direction. Use "in", "out", or "all".');
  }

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

  return c.json({
    ok: true,
    email: addrRow.address,
    count: rows.length,
    messages: rows.map((r) => ({
      id: r.id,
      threadId: r.thread_id,
      direction: r.direction,
      status: r.status,
      from: { name: r.from_name, address: r.from_addr },
      to: parseJson<Address[]>(r.to_addrs, []),
      subject: r.subject,
      snippet: r.snippet,
      text: r.text ?? '',
      html: r.html ?? null,
      sentAt: r.sent_at,
      createdAt: r.created_at,
      isRead: !!r.is_read,
      hasAttachments: !!r.has_attachments,
    })),
  });
});
