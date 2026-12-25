'use strict';

// 内置可信上游宿主（QQ 音乐 / 酷狗音乐）。
//
// P0-1 起，用户导入的 LX 音源脚本已全部迁移到 Android 端 QuickJS 独立运行时
// （QuickJsSourceResolver），不再经过 Node 的 vm / worker_threads，也不再由本进程
// 提供 /resolve 接口或读取 node_sources 目录。这里只保留 127.0.0.1 上的内置
// QQ / 酷狗服务与健康状态汇总，任何用户脚本内容都不会进入该进程。

const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const port = Number(process.argv[2] || 32123);
// argv[3] 为历史兼容的脚本同步目录参数，本进程不再读取；argv[4] 才是内置上游根目录。
const AUTH_TOKEN = typeof process.env.ASMUSIC_TOKEN === 'string' ? process.env.ASMUSIC_TOKEN : '';
const TOKEN_HEADER = 'x-asmusic-token';
const KG_PUBLIC_PORT = 32125;
const KG_INTERNAL_PORT = 32126;

function log() {
  try { console.log.apply(console, arguments); } catch (_) {}
}

function tokenMatches(supplied) {
  if (!AUTH_TOKEN || typeof supplied !== 'string') return false;
  const a = Buffer.from(supplied);
  const b = Buffer.from(AUTH_TOKEN);
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

function requestAuthorized(req) {
  return tokenMatches(req.headers ? req.headers[TOKEN_HEADER] : undefined);
}

function sendUnauthorized(res) {
  res.statusCode = 401;
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.end(JSON.stringify({ ok: false, error: 'unauthorized' }));
}

function authenticatedProxy(listenPort, targetPort) {
  return new Promise((resolve, reject) => {
    const proxy = http.createServer((req, res) => {
      if (!requestAuthorized(req)) {
        sendUnauthorized(res);
        return;
      }
      const headers = Object.assign({}, req.headers);
      delete headers[TOKEN_HEADER];
      const upstreamReq = http.request({
        hostname: '127.0.0.1',
        port: targetPort,
        path: req.url,
        method: req.method,
        headers: headers
      }, (upstreamRes) => {
        res.writeHead(upstreamRes.statusCode || 502, upstreamRes.headers);
        upstreamRes.pipe(res);
      });
      upstreamReq.on('error', () => {
        if (!res.headersSent) {
          res.statusCode = 502;
          res.setHeader('Content-Type', 'application/json; charset=utf-8');
          res.end(JSON.stringify({ ok: false, error: 'upstream unavailable' }));
        } else {
          res.destroy();
        }
      });
      req.on('aborted', () => upstreamReq.destroy());
      req.pipe(upstreamReq);
    });
    proxy.on('error', reject);
    proxy.listen(listenPort, '127.0.0.1', () => resolve(proxy));
  });
}

process.on('uncaughtException', (err) => {
  log('uncaughtException: ' + String(err && err.stack ? err.stack : err));
});
process.on('unhandledRejection', (err) => {
  log('unhandledRejection: ' + String(err && err.stack ? err.stack : err));
});

// ---------------------------------------------------------------------------
// 内置多平台服务（D1=B）：QQ 音乐 / 酷狗音乐
// ---------------------------------------------------------------------------
// 上游实现由 Kotlin 侧从 assets 解压到 filesDir/music-api/<ver>/，这里只负责启动与
// 健康状态汇总。全程 127.0.0.1，不对外监听；任何失败只影响对应平台。
const upstream = { tx: 'off', kg: 'off' };

function startUpstream() {
  const root = process.argv[4];
  if (!root) {
    log('music-api root not provided, upstream disabled');
    return;
  }
  const txHost = path.join(root, 'qq', 'asmusic-host.js');
  const kgServer = path.join(root, 'kg', 'server.js');

  if (fs.existsSync(txHost)) {
    Promise.resolve()
      .then(() => require(txHost).start(32124, '127.0.0.1'))
      .then(() => { upstream.tx = 'ready'; log('tx ready on 32124'); })
      .catch((err) => { upstream.tx = 'down'; log('tx start failed: ' + String(err && err.message ? err.message : err)); });
  } else {
    upstream.tx = 'missing';
    log('tx bundle missing: ' + txHost);
  }

  if (fs.existsSync(kgServer)) {
    const prevPort = process.env.PORT;
    const prevHost = process.env.HOST;
    process.env.PORT = String(KG_INTERNAL_PORT);
    process.env.HOST = '127.0.0.1';
    Promise.resolve()
      .then(() => require(kgServer).startService())
      .then(() => authenticatedProxy(KG_PUBLIC_PORT, KG_INTERNAL_PORT))
      .then(() => { upstream.kg = 'ready'; log('kg ready on ' + KG_PUBLIC_PORT + ' (internal ' + KG_INTERNAL_PORT + ')'); })
      .catch((err) => { upstream.kg = 'down'; log('kg start failed: ' + String(err && err.message ? err.message : err)); })
      .finally(() => {
        if (prevPort === undefined) delete process.env.PORT; else process.env.PORT = prevPort;
        if (prevHost === undefined) delete process.env.HOST; else process.env.HOST = prevHost;
      });
  } else {
    upstream.kg = 'missing';
    log('kg bundle missing: ' + kgServer);
  }
}

const server = http.createServer((req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  if (!requestAuthorized(req)) {
    sendUnauthorized(res);
    return;
  }
  if (req.method === 'GET' && req.url === '/health') {
    res.end(JSON.stringify({ ok: true, tx: upstream.tx, kg: upstream.kg }));
    return;
  }
  // 用户脚本解析入口已下线（QuickJS 隔离）；这里不再接受 /resolve。
  res.statusCode = 404;
  res.end(JSON.stringify({ error: 'not found' }));
});

server.on('error', (err) => {
  log('server error: ' + String(err && err.stack ? err.stack : err));
});
server.listen(port, '127.0.0.1', () => {
  log('node-source-server ready on ' + port + ' (builtin upstream only)');
  startUpstream();
});