// In-memory stand-in for the parts of Google Drive the mod uses. Usage: node fake-drive.mjs <port>
import http from 'node:http';
import crypto from 'node:crypto';

const files = new Map();
const sessions = new Map();
let next = 1;

function create(meta, content = Buffer.alloc(0), fixedId) {
  const now = new Date().toISOString();
  const id = fixedId ?? `file${String(next++).padStart(5, '0')}`;
  files.set(id, { content, meta: { id, name: meta.name, createdTime: now, modifiedTime: now, size: String(content.length),
    md5Checksum: crypto.createHash('md5').update(content).digest('hex'), ownedByMe: true, properties: meta.properties ?? {}, parents: meta.parents ?? [] } });
  return files.get(id).meta;
}

http.createServer(async (req, res) => {
  const chunks = [];
  for await (const c of req) chunks.push(c);
  const body = Buffer.concat(chunks);
  const url = new URL(req.url, 'http://x');
  const id = url.pathname.split('/')[3];
  const json = (value) => { res.setHeader('Content-Type', 'application/json'); res.end(JSON.stringify(value)); };

  if (url.pathname === '/api/about') return json({ user: { emailAddress: 'teste@example.com' } });
  if (url.pathname.startsWith('/up/files/')) {
    files.get(id).content = body;
    return json(files.get(id).meta);
  }
  if (url.pathname === '/up/files') {
    const session = crypto.randomUUID();
    sessions.set(session, { meta: JSON.parse(body), parts: [] });
    res.setHeader('Location', `http://127.0.0.1:${process.argv[2]}/session/${session}`);
    return res.end();
  }
  if (url.pathname.startsWith('/session/')) {
    const session = sessions.get(url.pathname.split('/')[2]);
    session.parts.push(body);
    const content = Buffer.concat(session.parts);
    if (content.length === Number(req.headers['content-range'].split('/')[1])) return json(create(session.meta, content));
    res.setHeader('Range', `bytes=0-${content.length - 1}`);
    res.statusCode = 308;
    return res.end();
  }
  if (!id && req.method === 'POST') {
    const meta = JSON.parse(body);
    // The shared world gets a fixed id, so Bia's test setup can already point at it.
    return json(create(meta, undefined, meta.properties?.shw === 'folder' ? 'folder-e2e-0001' : undefined));
  }
  if (!id) {
    const q = url.searchParams.get('q') ?? '';
    const parent = q.match(/^'([^']+)' in parents/)?.[1];
    const kind = q.match(/value='([^']+)'/)?.[1];
    return json({ files: [...files.values()].map((f) => f.meta)
      .filter((m) => (!parent || m.parents.includes(parent)) && (!kind || m.properties.shw === kind)) });
  }
  const file = files.get(id);
  if (!file) { res.statusCode = 404; return res.end(); }
  if (req.method === 'DELETE') { files.delete(id); res.statusCode = 204; return res.end(); }
  if (req.method === 'PATCH') {
    const change = JSON.parse(body);
    Object.assign(file.meta.properties, change.properties);
    if (change.name) file.meta.name = change.name;
    const removed = (url.searchParams.get('removeParents') ?? '').split(',');
    const added = url.searchParams.get('addParents');
    file.meta.parents = file.meta.parents.filter((p) => !removed.includes(p)).concat(added ? [added] : []);
    file.meta.modifiedTime = new Date().toISOString();
    return json(file.meta);
  }
  if (url.searchParams.get('alt') !== 'media') return json(file.meta);
  res.end(file.content);
}).listen(Number(process.argv[2]), '127.0.0.1');
