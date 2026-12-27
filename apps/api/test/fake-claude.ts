/** A pretend Claude for tests: answers each reading with `next` and keeps what was sent. No real call, no cost. */
import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';

export const ANSWER = {
  isBill: true,
  supplier: { name: 'Verma Traders', gstin: '09AAACV1234F1Z5', phone: '+91 98390 11111' },
  billNo: 'VT/2026/118', billDate: '2026-09-28', ratesIncludeGst: false,
  lines: [
    { name: 'LED Bulb 9W', hsn: '8539', qty: '10', unit: 'Pcs', rate: '80.00', discPercent: '', discAmount: '', gstPercent: '18', amount: '800.00', unsure: [] as string[] },
    { name: 'Copper Wire 1.5 sq mm', hsn: '8544', qty: '2', unit: 'Coil', rate: '1,450.00', discPercent: '10', discAmount: '', gstPercent: '18', amount: '2,610.00', unsure: ['rate'] },
  ],
  billDiscount: '', transport: '100', labour: '', total: '4,142.00', unsure: [] as string[],
};

interface Reply { status?: number; stop?: string; answer?: unknown; usage?: { input_tokens: number; output_tokens: number }; drop?: boolean; wait?: number }
export interface FakeClaude { base: string; calls: { path: string; key: string; body: Record<string, any> }[]; next: Reply; pdfTokens: number; close(): Promise<void> }

export async function startFakeClaude(port = 0): Promise<FakeClaude> {
  const f: FakeClaude = { base: '', calls: [], next: {}, pdfTokens: 5000, close: async () => undefined };
  const server = createServer((req, res) => {
    const parts: Buffer[] = [];
    req.on('data', (c: Buffer) => parts.push(c));
    req.on('end', () => {
      const body = JSON.parse(Buffer.concat(parts).toString() || '{}');
      const path = req.url!.split('?')[0]!;
      f.calls.push({ path, key: String(req.headers['x-api-key'] ?? req.headers.authorization ?? '').replace(/^Bearer /, ''), body });
      const send = (code: number, v: unknown) => { res.writeHead(code, { 'content-type': 'application/json' }); res.end(JSON.stringify(v)); };
      if (path === '/v1/messages/count_tokens') return send(200, { input_tokens: f.pdfTokens });
      const n = f.next;
      if (n.drop) return req.socket.destroy();
      if (n.status) return send(n.status, { type: 'error', error: { type: 'api_error', message: 'pretend failure' } });
      setTimeout(() => send(200, {
        id: 'msg_test', type: 'message', role: 'assistant', model: body.model, stop_reason: n.stop ?? 'end_turn', stop_sequence: null,
        content: [{ type: 'thinking', thinking: '', signature: 'x' }, { type: 'text', text: JSON.stringify(n.answer ?? ANSWER) }],
        usage: n.usage ?? { input_tokens: 7000, output_tokens: 2500 },
      }), n.wait ?? 0);
    });
  });
  await new Promise<void>((ok) => server.listen(port, '127.0.0.1', ok));
  f.base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
  f.close = () => new Promise<void>((ok) => { server.closeAllConnections(); server.close(() => ok()); });
  return f;
}
