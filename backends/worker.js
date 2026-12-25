/**
 * 评论 / 浏览量后端的 Cloudflare Worker 起步版。
 *
 * App 里「站点设置 · 后端与仪表盘」把这一套的地址填成
 *   https://<你的 worker 域名>/comments
 * 就行，协议和 CloudBase 云函数完全一样：POST 一个 {action:...} 的 JSON。
 *
 * 部署：
 *   npm i -g wrangler
 *   wrangler d1 create yunshangyi          # 把输出的 database_id 填到 wrangler.toml
 *   wrangler d1 execute yunshangyi --file=schema.sql
 *   wrangler deploy
 *
 * 已经实现的 action：ping / viewstat / view / list / add / del / pin
 * 账号、私信、投稿还没搬过来，App 会继续用当前那套。
 */

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'content-type',
  'Access-Control-Allow-Methods': 'POST, GET, OPTIONS',
  'Content-Type': 'application/json; charset=utf-8',
};

const ok = (data = {}) => new Response(JSON.stringify({ ok: true, ...data }), { headers: CORS });
const bad = (error, message) =>
  new Response(JSON.stringify({ ok: false, error, message: message || error }), { headers: CORS });

export default {
  async fetch(req, env) {
    if (req.method === 'OPTIONS') return new Response(null, { headers: CORS });
    let body = {};
    try {
      body = req.method === 'POST' ? await req.json() : {};
    } catch (e) {
      return bad('bad_json');
    }
    const action = body.action || new URL(req.url).searchParams.get('action') || '';

    try {
      switch (action) {
        case 'ping':
          return ok({ pong: Date.now() });
        case 'viewstat': {
          const page = String(body.page || '');
          const row = await env.DB.prepare('SELECT views FROM views WHERE page = ?').bind(page).first();
          return ok({ data: { page, views: row ? row.views : 0 } });
        }
        case 'view': {
          const page = String(body.page || '');
          await env.DB.prepare(
            'INSERT INTO views (page, views) VALUES (?, 1) ON CONFLICT(page) DO UPDATE SET views = views + 1'
          ).bind(page).run();
          const row = await env.DB.prepare('SELECT views FROM views WHERE page = ?').bind(page).first();
          return ok({ data: { page, views: row ? row.views : 1 } });
        }
        case 'list': {
          const page = String(body.page || '');
          const rs = await env.DB.prepare(
            'SELECT id, page, name, content, createdAt, pinned FROM comments WHERE page = ? ORDER BY pinned DESC, createdAt DESC LIMIT 200'
          ).bind(page).all();
          return ok({ data: rs.results || [] });
        }
        case 'add': {
          const name = String(body.name || '').trim();
          const content = String(body.content || '').trim();
          const page = String(body.page || '');
          if (!name) return bad('missing_name', '昵称不能为空');
          if (!content) return bad('missing_content', '内容不能为空');
          const id = crypto.randomUUID();
          const createdAt = Date.now();
          await env.DB.prepare(
            'INSERT INTO comments (id, page, name, email, content, createdAt, pinned) VALUES (?, ?, ?, ?, ?, ?, 0)'
          ).bind(id, page, name, String(body.email || ''), content, createdAt).run();
          return ok({ data: { id, page, name, content, createdAt, pinned: false } });
        }
        case 'del': {
          if (!env.ADMIN_TOKEN || body.token !== env.ADMIN_TOKEN) return bad('forbidden');
          await env.DB.prepare('DELETE FROM comments WHERE id = ?').bind(String(body.id || '')).run();
          return ok({});
        }
        case 'pin': {
          if (!env.ADMIN_TOKEN || body.token !== env.ADMIN_TOKEN) return bad('forbidden');
          await env.DB.prepare('UPDATE comments SET pinned = ? WHERE id = ?')
            .bind(body.pinned ? 1 : 0, String(body.id || '')).run();
          return ok({});
        }
        default:
          return bad('unknown_action', '这套后端还没实现 ' + action);
      }
    } catch (e) {
      return bad('server_error', String(e && e.message ? e.message : e));
    }
  },
};
