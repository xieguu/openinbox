import { useState } from 'react';
import { Check, Code2, Copy, Mail, Play, UserPlus } from 'lucide-react';
import { Button } from '../../components/ui/button';
import { Field, Input } from '../../components/ui/form';
import { Card, CardHeader, PageHeader } from '../../components/ui/misc';

function CopyUrlRow({ label, url }: { label: string; url: string }) {
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    await navigator.clipboard.writeText(url);
    setCopied(true);
    setTimeout(() => setCopied(false), 1800);
  };
  return (
    <div className="flex flex-col gap-1.5">
      <div className="text-[12px] font-medium text-muted">{label}</div>
      <div className="flex items-center gap-2 rounded-[8px] border border-border bg-surface-2 px-3 py-2 font-mono text-[12px] text-fg">
        <span className="min-w-0 flex-1 overflow-x-auto whitespace-nowrap">{url}</span>
        <Button size="sm" variant="ghost" onClick={copy} title="复制链接">
          {copied ? <Check className="h-3.5 w-3.5 text-success" /> : <Copy className="h-3.5 w-3.5" />}
          {copied ? '已复制' : '复制'}
        </Button>
      </div>
    </div>
  );
}

export function OpenApiPage() {
  const origin = window.location.origin;

  const [apiKey, setApiKey] = useState('');
  const [regEmail, setRegEmail] = useState('');
  const [regPassword, setRegPassword] = useState('');
  const [regLoading, setRegLoading] = useState(false);
  const [regResult, setRegResult] = useState<string>('');

  const [msgEmail, setMsgEmail] = useState('');
  const [msgLimit, setMsgLimit] = useState('3');
  const [msgLoading, setMsgLoading] = useState(false);
  const [msgResult, setMsgResult] = useState<string>('');

  const keySuffix = apiKey.trim() ? `key=${encodeURIComponent(apiKey.trim())}` : '';
  const withKey = (base: string, hasQuery: boolean) => (keySuffix ? `${base}${hasQuery ? '&' : '?'}${keySuffix}` : base);

  const randomRegisterUrl = withKey(`${origin}/api/open/register`, false);
  const customRegisterUrl = withKey(
    `${origin}/api/open/register?email=${encodeURIComponent(regEmail.trim() || 'test@yourdomain.com')}${regPassword.trim() ? `&password=${encodeURIComponent(regPassword.trim())}` : ''}`,
    true,
  );
  const messagesUrl = withKey(
    `${origin}/api/open/messages?email=${encodeURIComponent(msgEmail.trim() || 'test@yourdomain.com')}&limit=${encodeURIComponent(msgLimit.trim() || '3')}`,
    true,
  );

  const testRegister = async () => {
    setRegLoading(true);
    setRegResult('');
    try {
      const params = new URLSearchParams();
      if (regEmail.trim()) params.set('email', regEmail.trim());
      if (regPassword.trim()) params.set('password', regPassword.trim());
      if (apiKey.trim()) params.set('key', apiKey.trim());
      const qs = params.toString();
      const res = await fetch(`${origin}/api/open/register${qs ? `?${qs}` : ''}`);
      const data = await res.json();
      setRegResult(JSON.stringify(data, null, 2));
      if (data?.ok && data?.email && !msgEmail.trim()) {
        setMsgEmail(data.email);
      }
    } catch (e) {
      setRegResult(String(e));
    } finally {
      setRegLoading(false);
    }
  };

  const testMessages = async () => {
    if (!msgEmail.trim()) {
      setMsgResult('请先输入要查询的邮箱地址。');
      return;
    }
    setMsgLoading(true);
    setMsgResult('');
    try {
      const params = new URLSearchParams({
        email: msgEmail.trim(),
        limit: msgLimit.trim() || '3',
      });
      if (apiKey.trim()) params.set('key', apiKey.trim());
      const res = await fetch(`${origin}/api/open/messages?${params.toString()}`);
      const data = await res.json();
      setMsgResult(JSON.stringify(data, null, 2));
    } catch (e) {
      setMsgResult(String(e));
    } finally {
      setMsgLoading(false);
    }
  };

  return (
    <div className="flex flex-col gap-5">
      <PageHeader
        title="Open API 使用说明"
        description="无需登录态，直接通过链接调用的外部注册与查收最新邮件接口。"
      />

      <Card>
        <CardHeader icon={<Code2 />} title="可选密钥（OPEN_API_KEY）" />
        <div className="flex flex-col gap-3 px-5 py-4 text-[13px] text-muted">
          <p>
            默认未配置环境变量 <code className="rounded bg-surface-2 px-1.5 py-0.5 font-mono text-fg">OPEN_API_KEY</code> 时，所有接口直接访问链接即可使用。
            如果你在 Cloudflare Worker 中配置了 <code className="rounded bg-surface-2 px-1.5 py-0.5 font-mono text-fg">OPEN_API_KEY</code>，可在下方填入以自动拼接到示例链接中（也支持请求头 <code className="rounded bg-surface-2 px-1.5 py-0.5 font-mono text-fg">Authorization: Bearer 密钥</code>）。
          </p>
          <div className="max-w-md">
            <Field label="API Key（可选，仅用于生成下方链接与在线测试）">
              <Input value={apiKey} onChange={(e) => setApiKey(e.target.value)} placeholder="未设置 OPEN_API_KEY 时留空即可" />
            </Field>
          </div>
        </div>
      </Card>

      <Card>
        <CardHeader icon={<UserPlus />} title="1. 注册接口（创建账号与个人邮箱）" />
        <div className="flex flex-col gap-4 px-5 py-4">
          <p className="text-[13px] text-muted">
            支持 <b>GET</b> 和 <b>POST</b>。不传参数时会自动生成随机邮箱前缀和 16 位强密码；也可指定 <code className="font-mono text-fg">email</code>、<code className="font-mono text-fg">prefix</code>、<code className="font-mono text-fg">domain</code>、<code className="font-mono text-fg">password</code>、<code className="font-mono text-fg">name</code>。
          </p>
          <CopyUrlRow label="随机注册链接（打开即创建一个新邮箱）" url={randomRegisterUrl} />
          <CopyUrlRow label="自定义注册链接" url={customRegisterUrl} />

          <div className="grid gap-3 pt-1 md:grid-cols-2">
            <Field label="自定义邮箱（可选，留空则随机生成）">
              <Input value={regEmail} onChange={(e) => setRegEmail(e.target.value)} placeholder="例如: alice@yourdomain.com" />
            </Field>
            <Field label="自定义密码（可选，留空则自动生成）">
              <Input value={regPassword} onChange={(e) => setRegPassword(e.target.value)} placeholder="至少 10 位强密码" />
            </Field>
          </div>
          <div>
            <Button onClick={testRegister} disabled={regLoading}>
              <Play className="h-3.5 w-3.5" />
              {regLoading ? '请求中...' : '在线测试注册'}
            </Button>
          </div>
          {regResult && (
            <pre className="max-h-64 overflow-auto rounded-[8px] border border-border bg-surface-2 p-3 font-mono text-[12px] text-fg">
              {regResult}
            </pre>
          )}
        </div>
      </Card>

      <Card>
        <CardHeader icon={<Mail />} title="2. 获取最新邮件接口（默认最新 3 条）" />
        <div className="flex flex-col gap-4 px-5 py-4">
          <p className="text-[13px] text-muted">
            支持 <b>GET</b>。必填参数 <code className="font-mono text-fg">email</code>；可选参数 <code className="font-mono text-fg">limit</code>（默认 3，最大 50）、<code className="font-mono text-fg">full=1</code>（返回完整字段）和 <code className="font-mono text-fg">html=1</code>（附带 HTML）。默认只返回核心内容：<code className="font-mono text-fg">from</code>、<code className="font-mono text-fg">subject</code>、<code className="font-mono text-fg">time</code>、<code className="font-mono text-fg">code</code>（验证码）、<code className="font-mono text-fg">link</code>（主验证链接）和清理后的 <code className="font-mono text-fg">text</code>。
          </p>
          <CopyUrlRow label="查询最新邮件链接" url={messagesUrl} />

          <div className="grid gap-3 pt-1 md:grid-cols-2">
            <Field label="要查询的邮箱地址（必填）">
              <Input value={msgEmail} onChange={(e) => setMsgEmail(e.target.value)} placeholder="例如: alice@yourdomain.com" />
            </Field>
            <Field label="返回条数（limit，默认 3）">
              <Input value={msgLimit} onChange={(e) => setMsgLimit(e.target.value)} placeholder="3" />
            </Field>
          </div>
          <div>
            <Button onClick={testMessages} disabled={msgLoading}>
              <Play className="h-3.5 w-3.5" />
              {msgLoading ? '查询中...' : '在线测试查邮件'}
            </Button>
          </div>
          {msgResult && (
            <pre className="max-h-80 overflow-auto rounded-[8px] border border-border bg-surface-2 p-3 font-mono text-[12px] text-fg">
              {msgResult}
            </pre>
          )}
        </div>
      </Card>
    </div>
  );
}
