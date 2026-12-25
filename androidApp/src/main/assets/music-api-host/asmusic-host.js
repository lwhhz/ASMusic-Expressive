'use strict';
// asmusic-host.js — ASMusic 宿主胶水（不是上游代码）。
//
// 作用：只装配 Koa 与上游的 koa-router，对外暴露 QQ 音乐 HTTP 接口。
// 与上游 qq/app.js 的差异（均为 Android/本地部署必需，不触碰任何 API 逻辑）：
//   1. 跳过 require('@babel/register')：上游没有 babel 配置，源码是纯 CJS，无需转译；
//   2. 跳过启动时的 npm info QQ-Music-API version 版本自检：Android 上没有 npm；
//   3. 监听地址固定 127.0.0.1，端口由调用方指定，不暴露到局域网。
//
// 上游：Rain120/qq-music-api (MIT)。本文件由 ASMusic 维护。
const Koa = require('koa');
const bodyParser = require('koa-bodyparser');
const crypto = require('crypto');
const router = require('./routers/router');
const cookie = require('./util/cookie');
const userInfo = require('./config/user-info');
require('./util/colors');

const AUTH_TOKEN = typeof process.env.ASMUSIC_TOKEN === 'string' ? process.env.ASMUSIC_TOKEN : '';

function tokenMatches(supplied) {
  if (!AUTH_TOKEN || typeof supplied !== 'string') return false;
  const a = Buffer.from(supplied);
  const b = Buffer.from(AUTH_TOKEN);
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

global.userInfo = Object.assign({}, userInfo);

/**
 * QQ 账号资料（昵称 / 头像）。
 * 上游没有任何资料接口，这里自己补一个：
 *  - 昵称：QQ 资料页 fcg_get_profile_homepage.fcg（带登录 cookie，失败就用默认名）；
 *  - 头像：优先资料页 headpic，拿不到退回 QQ 号公开头像接口 q1.qlogo.cn（无需鉴权）。
 */
async function asmusicProfile() {
  const info = global.userInfo || {};
  const cookie = info.cookie || '';
  const rawUin = String(info.uin || info.loginUin || '');
  const uin = rawUin.replace(/^o/, '');
  let nickname = '';
  let avatar = '';
  if (cookie) {
    try {
      const url = 'https://c.y.qq.com/rsc/fcgi-bin/fcg_get_profile_homepage.fcg' +
        '?format=json&cid=205360838&reqfrom=1&ct=20&userid=' + encodeURIComponent(uin) +
        '&loginUin=' + encodeURIComponent(uin) + '&hostUin=0&platform=yqq&needNewCode=0';
      const res = await fetch(url, { headers: { Cookie: cookie, Referer: 'https://y.qq.com/' } });
      const text = await res.text();
      const json = JSON.parse(String(text).replace(/^callback\(|\);?$/g, ''));
      const creator = (json && json.data && json.data.creator) || {};
      nickname = creator.nick || creator.nickname || '';
      avatar = creator.headpic || creator.avatarUrl || '';
    } catch (err) {
      console.log('[tx] profile fetch failed: ' + (err && err.message ? err.message : err));
    }
  }
  if (!avatar && uin) avatar = 'https://q1.qlogo.cn/g?b=qq&nk=' + uin + '&s=140';
  return { uin: uin, nickname: nickname || 'QQ 音乐用户', avatar: avatar };
}

/**
 * QQ 音乐搜索（musicu.fcg 的 DoSearchForQQMusicMobile）。
 *
 * 上游旧搜索接口 c.y.qq.com/soso/fcgi-bin/client_search_cp 已失效（HTTP 500），
 * 新接口匿名会返回 code=2001，必须带登录态：
 *  - comm 里的 qq / authst / tmeLoginType 来自 /asmusic/restore 同步到 global.userInfo 的 cookie；
 *  - 同时附带完整 Cookie 头更稳（与登录态一致）。
 * 返回上游的 req 对象：{ code, data: { body: { item_song: [...] } } }。
 */
async function asmusicSearch(body) {
  const keyword = String((body && body.keyword) || '').trim();
  const rawLimit = Number(body && body.limit);
  const limit = Number.isFinite(rawLimit) && rawLimit > 0 ? Math.min(Math.floor(rawLimit), 50) : 20;
  if (!keyword) return { status: 400, body: { code: -1, error: 'keyword required' } };

  const info = global.userInfo || {};
  const cookie = String(info.cookie || '');
  const jar = {};
  cookie.split(';').forEach(function (part) {
    const seg = part.trim();
    const eq = seg.indexOf('=');
    if (eq > 0) jar[seg.slice(0, eq).trim()] = seg.slice(eq + 1).trim();
  });
  const rawUin = String(info.uin || info.loginUin || jar.uin || '').replace(/^o/, '');
  const musicKey = jar.qqmusic_key || jar.qm_keyst || '';
  const comm = {
    ct: '11',
    cv: 13020508,
    v: 13020508,
    tmeAppID: 'qqmusic',
    format: 'json',
    inCharset: 'utf-8',
    outCharset: 'utf-8',
    uid: rawUin || '0',
    QIMEI36: crypto.randomBytes(18).toString('hex'),
  };
  if (rawUin && musicKey) {
    comm.qq = rawUin;
    comm.authst = musicKey;
    comm.tmeLoginType = musicKey.indexOf('W_X_') === 0 ? '1' : '2';
  }
  const payload = {
    comm: comm,
    req: {
      module: 'music.search.SearchCgiService',
      method: 'DoSearchForQQMusicMobile',
      param: {
        searchid: Date.now().toString(36) + crypto.randomBytes(12).toString('hex'),
        query: keyword,
        search_type: 0,
        num_per_page: limit,
        page_num: 1,
        highlight: 1,
        grp: 1,
      },
    },
  };
  const headers = {
    'Content-Type': 'application/json',
    'User-Agent': 'Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36',
    Referer: 'https://y.qq.com/',
    Origin: 'https://y.qq.com',
  };
  if (cookie) headers.Cookie = cookie;
  const res = await fetch('https://u.y.qq.com/cgi-bin/musicu.fcg', {
    method: 'POST',
    headers: headers,
    body: JSON.stringify(payload),
  });
  const text = await res.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch (_) {
    json = null;
  }
  const req = json && (json.req || (json.data && json.data.req));
  if (!res.ok || !req) {
    return { status: 502, body: { code: -1, error: 'upstream search failed: HTTP ' + res.status } };
  }
  return { status: 200, body: req };
}

module.exports.start = function start(port, host) {
  const app = new Koa();
  app.use(async function asmusicAuth(ctx, next) {
    if (!tokenMatches(ctx.get('x-asmusic-token'))) {
      ctx.type = 'application/json; charset=utf-8';
      ctx.status = 401;
      ctx.body = JSON.stringify({ ok: false, error: 'unauthorized' });
      return;
    }
    await next();
  });
  app.use(bodyParser());
  app.use(cookie());
  // ASMusic 自己的资料接口（非上游路由）：给账号页提供昵称与头像。
  // 凭据回灌：bundle 升级会重建 qq/ 目录，上游的 user-info.json 随之丢失。
  // 客户端每次启动把 SharedPreferences 里的 cookie 推回来，登录态与资料就不会丢。
  app.use(async function asmusicRestoreRoute(ctx, next) {
    if (ctx.path === '/asmusic/restore') {
      ctx.type = 'application/json; charset=utf-8';
      if (ctx.method !== 'POST') {
        ctx.status = 405;
        ctx.set('Allow', 'POST');
        ctx.body = JSON.stringify({ ok: false, error: 'method not allowed' });
        return;
      }
      const body = ctx.request.body && typeof ctx.request.body === 'object' ? ctx.request.body : {};
      const restored = typeof body.cookie === 'string' ? body.cookie : '';
      if (!restored) {
        ctx.status = 400;
        ctx.body = JSON.stringify({ ok: false, error: 'cookie required' });
        return;
      }
      try {
        const info = require('./config/user-info');
        global.userInfo = Object.assign({}, info.refreshData(restored));
        ctx.body = JSON.stringify({ ok: true, uin: global.userInfo.uin || '' });
      } catch (err) {
        ctx.status = 500;
        ctx.body = JSON.stringify({ ok: false, error: String(err && err.message ? err.message : err) });
      }
      return;
    }
    await next();
  });

  app.use(async function asmusicProfileRoute(ctx, next) {
    if (ctx.path === '/asmusic/user') {
      ctx.type = 'application/json; charset=utf-8';
      ctx.body = JSON.stringify(await asmusicProfile());
      return;
    }
    await next();
  });
  // QQ 音乐搜索（需登录态，凭据来自 /asmusic/restore 同步的 global.userInfo）。
  app.use(async function asmusicSearchRoute(ctx, next) {
    if (ctx.path === '/asmusic/search') {
      ctx.type = 'application/json; charset=utf-8';
      if (ctx.method !== 'POST') {
        ctx.status = 405;
        ctx.set('Allow', 'POST');
        ctx.body = JSON.stringify({ ok: false, error: 'method not allowed' });
        return;
      }
      try {
        const result = await asmusicSearch(ctx.request.body);
        ctx.status = result.status;
        ctx.body = JSON.stringify(result.body);
      } catch (err) {
        ctx.status = 502;
        ctx.body = JSON.stringify({ code: -1, error: String(err && err.message ? err.message : err) });
      }
      return;
    }
    await next();
  });
  app.use(router.routes()).use(router.allowedMethods());
  return new Promise(function (resolve, reject) {
    const server = app.listen(port, host || '127.0.0.1', function () {
      console.log('[tx] qq-music-api listening on ' + (host || '127.0.0.1') + ':' + port);
      resolve(server);
    });
    server.on('error', reject);
  });
};

module.exports.stop = function stop(server) {
  return new Promise(function (resolve) {
    if (!server || !server.close) return resolve();
    server.close(function () { resolve(); });
  });
};