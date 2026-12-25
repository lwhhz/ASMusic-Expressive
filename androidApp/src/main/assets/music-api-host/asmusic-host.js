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