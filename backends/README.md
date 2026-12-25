# 备用后端

App 的评论、私信、计数都走同一套 `POST {action:…}` 协议，所以换后端只是换地址。
「站点设置 · 后端与仪表盘」里点一下哪个，就切到哪套；一套停服（比如 CloudBase 额度超了）
会按顺序自动试下一套。

| 后端 | 要不要服务器 | 默认状态 |
| --- | --- | --- |
| CloudBase | 云函数，编译进包 | 已在用，体验版额度超了会停 |
| supabase | 边缘函数，地址填进仪表盘 | 待你注册后填 |
| Cloudflare Worker | 本目录 worker.js | 待部署后填 |
| abacus | 纯计数，无服务器 | 已在用，用不完 |

## Cloudflare Worker

```bash
npm i -g wrangler
wrangler login
wrangler d1 create yunshangyi
# 把 database_id 填进 wrangler.toml
wrangler d1 execute yunshangyi --file=schema.sql
wrangler deploy
```

然后把 `https://<worker 域名>/comments` 填进 App 的仪表盘。

注意：`*.workers.dev` 在国内时好时坏，长期用最好在 Cloudflare 上绑一个自己的域名。

## Supabase

免费版 500MB 库、5GB 流量、无限接口调用，但 **7 天没有活动会自动暂停**。
建个边缘函数（`supabase functions new comments`），把同样的 action 分发写进去，
地址填 `https://<项目>.supabase.co/functions/v1/comments` 即可。
只要 App 或网页每天有几次请求，就不会被暂停。
