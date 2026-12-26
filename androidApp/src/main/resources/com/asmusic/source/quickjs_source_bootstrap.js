(function () {
  'use strict';

  var MAX_TIMERS = 256;
  var MAX_ACTIVE_FETCHES = 32;

  // ---------------------------------------------------------------------------
  // Base64 / UTF-8 / 基础字节工具
  // ---------------------------------------------------------------------------

  var B64_ALPHABET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
  var B64_LOOKUP = new Int16Array(128);
  var b64i;
  for (b64i = 0; b64i < 128; b64i++) B64_LOOKUP[b64i] = -1;
  for (b64i = 0; b64i < B64_ALPHABET.length; b64i++) B64_LOOKUP[B64_ALPHABET.charCodeAt(b64i)] = b64i;

  function b64CharValue(str, index, allowPad) {
    var ch = str.charAt(index);
    if (ch === '=' && allowPad) return 0;
    var code = str.charCodeAt(index);
    var value = code < 128 ? B64_LOOKUP[code] : -1;
    if (value < 0) throw new Error('invalid base64 string');
    return value;
  }

  function bytesToBase64(bytes) {
    var len = bytes.length;
    var out = '';
    var chunk = '';
    for (var i = 0; i < len; i += 3) {
      var b0 = bytes[i] & 255;
      var b1 = i + 1 < len ? bytes[i + 1] & 255 : 0;
      var b2 = i + 2 < len ? bytes[i + 2] & 255 : 0;
      var triple = (b0 << 16) | (b1 << 8) | b2;
      chunk +=
        B64_ALPHABET.charAt((triple >> 18) & 63) +
        B64_ALPHABET.charAt((triple >> 12) & 63) +
        (i + 1 < len ? B64_ALPHABET.charAt((triple >> 6) & 63) : '=') +
        (i + 2 < len ? B64_ALPHABET.charAt(triple & 63) : '=');
      if (chunk.length >= 8192) {
        out += chunk;
        chunk = '';
      }
    }
    return out + chunk;
  }

  function base64ToBytes(input) {
    var str = String(input == null ? '' : input).replace(/\s+/g, '');
    var len = str.length;
    if (len % 4 === 1) throw new Error('invalid base64 string');
    var pad = 0;
    if (len >= 1 && str.charAt(len - 1) === '=') {
      pad++;
      if (len >= 2 && str.charAt(len - 2) === '=') pad++;
    }
    var outLen = ((len * 3) >> 2) - pad;
    var out = new Uint8Array(outLen > 0 ? outLen : 0);
    var p = 0;
    for (var i = 0; i < len; i += 4) {
      var c0 = b64CharValue(str, i, false);
      var c1 = b64CharValue(str, i + 1, false);
      var c2 = i + 2 < len ? b64CharValue(str, i + 2, true) : 0;
      var c3 = i + 3 < len ? b64CharValue(str, i + 3, true) : 0;
      var triple = (c0 << 18) | (c1 << 12) | (c2 << 6) | c3;
      if (p < outLen) out[p++] = (triple >> 16) & 255;
      if (p < outLen) out[p++] = (triple >> 8) & 255;
      if (p < outLen) out[p++] = triple & 255;
    }
    return out;
  }

  function utf8Encode(str) {
    str = String(str);
    var out = [];
    for (var i = 0; i < str.length; i++) {
      var code = str.charCodeAt(i);
      if (code < 0x80) {
        out.push(code);
      } else if (code < 0x800) {
        out.push(0xc0 | (code >> 6), 0x80 | (code & 63));
      } else if (code >= 0xd800 && code <= 0xdbff && i + 1 < str.length) {
        var next = str.charCodeAt(i + 1);
        if (next >= 0xdc00 && next <= 0xdfff) {
          var cp = 0x10000 + ((code - 0xd800) << 10) + (next - 0xdc00);
          out.push(
            0xf0 | (cp >> 18),
            0x80 | ((cp >> 12) & 63),
            0x80 | ((cp >> 6) & 63),
            0x80 | (cp & 63)
          );
          i++;
        } else {
          out.push(0xef, 0xbf, 0xbd);
        }
      } else if (code >= 0xd800 && code <= 0xdfff) {
        out.push(0xef, 0xbf, 0xbd);
      } else {
        out.push(0xe0 | (code >> 12), 0x80 | ((code >> 6) & 63), 0x80 | (code & 63));
      }
    }
    return new Uint8Array(out);
  }

  function utf8Decode(bytes) {
    var len = bytes.length;
    var out = '';
    var chunk = '';
    var i = 0;
    while (i < len) {
      var b0 = bytes[i++];
      var cp;
      if (b0 < 0x80) {
        cp = b0;
      } else if (b0 >= 0xc2 && b0 < 0xe0 && i < len) {
        var b1 = bytes[i];
        if ((b1 & 0xc0) !== 0x80) {
          cp = 0xfffd;
        } else {
          i++;
          cp = ((b0 & 31) << 6) | (b1 & 63);
        }
      } else if (b0 >= 0xe0 && b0 < 0xf0 && i + 1 < len) {
        var c1 = bytes[i];
        var c2 = bytes[i + 1];
        if ((c1 & 0xc0) !== 0x80 || (c2 & 0xc0) !== 0x80) {
          cp = 0xfffd;
        } else {
          i += 2;
          cp = ((b0 & 15) << 12) | ((c1 & 63) << 6) | (c2 & 63);
          if (cp >= 0xd800 && cp <= 0xdfff) cp = 0xfffd;
          if (cp < 0x800) cp = 0xfffd;
        }
      } else if (b0 >= 0xf0 && b0 < 0xf5 && i + 2 < len) {
        var d1 = bytes[i];
        var d2 = bytes[i + 1];
        var d3 = bytes[i + 2];
        if ((d1 & 0xc0) !== 0x80 || (d2 & 0xc0) !== 0x80 || (d3 & 0xc0) !== 0x80) {
          cp = 0xfffd;
        } else {
          i += 3;
          cp = ((b0 & 7) << 18) | ((d1 & 63) << 12) | ((d2 & 63) << 6) | (d3 & 63);
          if (cp > 0x10ffff || cp < 0x10000) cp = 0xfffd;
        }
      } else {
        cp = 0xfffd;
      }
      if (cp > 0xffff) {
        cp -= 0x10000;
        chunk += String.fromCharCode(0xd800 + (cp >> 10), 0xdc00 + (cp & 1023));
      } else {
        chunk += String.fromCharCode(cp);
      }
      if (chunk.length >= 8192) {
        out += chunk;
        chunk = '';
      }
    }
    return out + chunk;
  }

  function toUint8Array(value) {
    if (value instanceof Uint8Array) return value;
    if (value instanceof ArrayBuffer) return new Uint8Array(value);
    if (ArrayBuffer.isView(value)) return new Uint8Array(value.buffer, value.byteOffset, value.byteLength);
    if (Array.isArray(value)) return new Uint8Array(value);
    if (typeof value === 'string') return utf8Encode(value);
    if (value == null) return new Uint8Array(0);
    return new Uint8Array(value);
  }

  function copyBytes(value) {
    var source = toUint8Array(value);
    var copy = new Uint8Array(source.length);
    copy.set(source);
    return copy;
  }

  // ---------------------------------------------------------------------------
  // 编码辅助、Buffer、TextEncoder / TextDecoder
  // ---------------------------------------------------------------------------

  var HEX_CHARS = '0123456789abcdef';

  function normalizeEncoding(encoding, fallback) {
    if (encoding === undefined || encoding === null || encoding === '') return fallback || 'utf8';
    var enc = String(encoding).toLowerCase();
    if (enc === 'utf-8') return 'utf8';
    if (enc === 'utf-16le' || enc === 'utf-16') return 'utf16le';
    if (enc === 'ucs-2') return 'ucs2';
    if (enc === 'latin-1') return 'latin1';
    return enc;
  }

  function stringToBytes(str, encoding) {
    var enc = normalizeEncoding(encoding, 'utf8');
    str = String(str);
    if (enc === 'utf8') return utf8Encode(str);
    if (enc === 'hex') {
      var hexLen = Math.floor(str.length / 2);
      var outHex = new Uint8Array(hexLen);
      for (var h = 0; h < hexLen; h++) {
        var byte = parseInt(str.substr(h * 2, 2), 16);
        if (isNaN(byte)) throw new TypeError('invalid hex string');
        outHex[h] = byte;
      }
      return outHex;
    }
    if (enc === 'base64' || enc === 'base64url') {
      var b64 = str;
      if (enc === 'base64url') b64 = b64.replace(/-/g, '+').replace(/_/g, '/');
      return base64ToBytes(b64);
    }
    if (enc === 'latin1' || enc === 'ascii' || enc === 'binary') {
      var outLatin = new Uint8Array(str.length);
      for (var l = 0; l < str.length; l++) outLatin[l] = str.charCodeAt(l) & 0xff;
      return outLatin;
    }
    if (enc === 'utf16le' || enc === 'ucs2') {
      var out16 = new Uint8Array(str.length * 2);
      for (var u16 = 0; u16 < str.length; u16++) {
        var code = str.charCodeAt(u16);
        out16[u16 * 2] = code & 0xff;
        out16[u16 * 2 + 1] = (code >> 8) & 0xff;
      }
      return out16;
    }
    throw new TypeError('Unknown encoding: ' + encoding);
  }

  function bytesToString(bytes, encoding) {
    var enc = normalizeEncoding(encoding, 'utf8');
    if (enc === 'utf8') return utf8Decode(bytes);
    if (enc === 'hex') {
      var out = '';
      var chunk = '';
      for (var i = 0; i < bytes.length; i++) {
        var b = bytes[i] & 255;
        chunk += HEX_CHARS.charAt(b >> 4) + HEX_CHARS.charAt(b & 15);
        if (chunk.length >= 8192) {
          out += chunk;
          chunk = '';
        }
      }
      return out + chunk;
    }
    if (enc === 'base64') return bytesToBase64(bytes);
    if (enc === 'base64url') {
      return bytesToBase64(bytes).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
    }
    if (enc === 'latin1' || enc === 'ascii' || enc === 'binary') {
      var outLatin = '';
      var chunkLatin = '';
      for (var l = 0; l < bytes.length; l++) {
        chunkLatin += String.fromCharCode(bytes[l]);
        if (chunkLatin.length >= 8192) {
          outLatin += chunkLatin;
          chunkLatin = '';
        }
      }
      return outLatin + chunkLatin;
    }
    if (enc === 'utf16le' || enc === 'ucs2') {
      var out16 = '';
      for (var u16 = 0; u16 + 1 < bytes.length; u16 += 2) {
        out16 += String.fromCharCode(bytes[u16] | (bytes[u16 + 1] << 8));
      }
      return out16;
    }
    throw new TypeError('Unknown encoding: ' + encoding);
  }

  function normalizeRange(start, end, len) {
    var s = start === undefined ? 0 : Number(start);
    var e = end === undefined ? len : Number(end);
    if (isNaN(s)) s = 0;
    if (isNaN(e)) e = len;
    s = Math.floor(s);
    e = Math.floor(e);
    if (s < 0) s = Math.max(len + s, 0);
    else if (s > len) s = len;
    if (e < 0) e = Math.max(len + e, 0);
    else if (e > len) e = len;
    if (e < s) e = s;
    return { start: s, end: e };
  }

  class Buffer extends Uint8Array {
    constructor(value, byteOffset, length) {
      if (typeof value === 'number') {
        super(value);
      } else if (value instanceof ArrayBuffer) {
        if (length === undefined) {
          super(value, byteOffset || 0);
        } else {
          super(value, byteOffset || 0, length);
        }
      } else if (value && value.buffer instanceof ArrayBuffer) {
        super(value.buffer, value.byteOffset || 0, value.byteLength);
      } else if (value && typeof value.length === 'number') {
        super(value);
      } else {
        super(0);
      }
    }

    static from(value, encoding, byteOffset, length) {
      if (typeof value === 'string') return new Buffer(stringToBytes(value, encoding));
      if (value instanceof ArrayBuffer) {
        var offset = byteOffset || 0;
        var len = length === undefined ? value.byteLength - offset : length;
        if (offset < 0 || len < 0 || offset + len > value.byteLength) {
          throw new RangeError('byteOffset/length out of range');
        }
        return new Buffer(value, offset, len);
      }
      if (value && value.buffer instanceof ArrayBuffer) {
        var copy = copyBytes(value);
        return new Buffer(copy.buffer);
      }
      if (Array.isArray(value)) {
        var arr = new Uint8Array(value.length);
        arr.set(value);
        return new Buffer(arr.buffer);
      }
      if (value && value.type === 'Buffer' && Array.isArray(value.data)) {
        var dataArr = new Uint8Array(value.data);
        return new Buffer(dataArr.buffer);
      }
      throw new TypeError('Buffer.from expects a string, Buffer, Uint8Array or ArrayBuffer');
    }

    static alloc(size, fill, encoding) {
      var n = Number(size);
      if (!isFinite(n) || n < 0) throw new RangeError('Invalid size');
      n = Math.floor(n);
      var buf = new Buffer(new ArrayBuffer(n));
      if (fill !== undefined) {
        if (typeof fill === 'string' || fill instanceof Uint8Array || Array.isArray(fill)) {
          var fillBytes = typeof fill === 'string' ? stringToBytes(fill, encoding) : toUint8Array(fill);
          if (fillBytes.length > 0) {
            for (var i = 0; i < n; i++) buf[i] = fillBytes[i % fillBytes.length];
          }
        } else {
          buf.fill(Number(fill) & 255);
        }
      }
      return buf;
    }

    static allocUnsafe(size) {
      return Buffer.alloc(size);
    }

    static allocUnsafeSlow(size) {
      return Buffer.alloc(size);
    }

    static concat(list, totalLength) {
      if (!Array.isArray(list)) throw new TypeError('Buffer.concat expects an Array');
      var total = 0;
      var i;
      for (i = 0; i < list.length; i++) total += list[i].length;
      if (totalLength !== undefined) total = Number(totalLength);
      var out = new Buffer(new ArrayBuffer(total));
      var offset = 0;
      for (i = 0; i < list.length && offset < total; i++) {
        var item = toUint8Array(list[i]);
        var take = Math.min(item.length, total - offset);
        for (var j = 0; j < take; j++) out[offset + j] = item[j];
        offset += take;
      }
      return out;
    }

    static isBuffer(value) {
      return value instanceof Buffer;
    }

    static byteLength(string, encoding) {
      if (typeof string !== 'string') {
        if (string instanceof Uint8Array || string instanceof ArrayBuffer || ArrayBuffer.isView(string)) {
          return toUint8Array(string).length;
        }
        return 0;
      }
      return stringToBytes(string, encoding).length;
    }

    static compare(a, b) {
      var left = toUint8Array(a);
      var right = toUint8Array(b);
      var n = Math.min(left.length, right.length);
      for (var i = 0; i < n; i++) {
        if (left[i] !== right[i]) return left[i] < right[i] ? -1 : 1;
      }
      if (left.length === right.length) return 0;
      return left.length < right.length ? -1 : 1;
    }

    static isEncoding(encoding) {
      if (typeof encoding !== 'string') return false;
      var enc = normalizeEncoding(encoding, 'utf8');
      return (
        enc === 'utf8' ||
        enc === 'hex' ||
        enc === 'base64' ||
        enc === 'base64url' ||
        enc === 'latin1' ||
        enc === 'ascii' ||
        enc === 'binary' ||
        enc === 'utf16le' ||
        enc === 'ucs2'
      );
    }

    toString(encoding, start, end) {
      var range = normalizeRange(start, end, this.length);
      var view = new Uint8Array(this.buffer, this.byteOffset + range.start, range.end - range.start);
      return bytesToString(view, encoding);
    }

    write(string, offset, length, encoding) {
      if (typeof offset === 'string') {
        encoding = offset;
        offset = 0;
        length = this.length;
      } else if (typeof length === 'string') {
        encoding = length;
        length = this.length - (offset || 0);
      }
      offset = offset === undefined ? 0 : Number(offset);
      length = length === undefined ? this.length - offset : Number(length);
      var bytes = stringToBytes(string, encoding);
      var count = Math.min(bytes.length, length, this.length - offset);
      if (count < 0) count = 0;
      for (var i = 0; i < count; i++) this[offset + i] = bytes[i];
      return count;
    }

    slice(start, end) {
      var range = normalizeRange(start, end, this.length);
      return new Buffer(this.buffer, this.byteOffset + range.start, range.end - range.start);
    }

    subarray(start, end) {
      return this.slice(start, end);
    }

    copy(target, targetStart, sourceStart, sourceEnd) {
      var dst = toUint8Array(target);
      var tStart = targetStart === undefined ? 0 : Number(targetStart);
      var sRange = normalizeRange(sourceStart, sourceEnd, this.length);
      var count = Math.min(sRange.end - sRange.start, dst.length - tStart);
      if (count <= 0) return 0;
      for (var i = 0; i < count; i++) dst[tStart + i] = this[sRange.start + i];
      return count;
    }

    equals(other) {
      var rhs = toUint8Array(other);
      if (rhs.length !== this.length) return false;
      for (var i = 0; i < this.length; i++) {
        if (this[i] !== rhs[i]) return false;
      }
      return true;
    }

    compare(other) {
      return Buffer.compare(this, other);
    }

    toJSON() {
      return { type: 'Buffer', data: Array.prototype.slice.call(this) };
    }

    inspect() {
      var parts = [];
      var limit = Math.min(this.length, 50);
      for (var i = 0; i < limit; i++) {
        parts.push((this[i] & 255).toString(16).padStart(2, '0'));
      }
      if (this.length > 50) parts.push('... ' + (this.length - 50) + ' more bytes');
      return '<Buffer ' + parts.join(' ') + '>';
    }
  }

  class TextEncoder {
    constructor() {
      this.encoding = 'utf-8';
    }

    encode(input) {
      return utf8Encode(input === undefined ? '' : String(input));
    }

    encodeInto(input, destination) {
      var text = String(input);
      var bytes = utf8Encode(text);
      var written = Math.min(bytes.length, destination.length);
      for (var i = 0; i < written; i++) destination[i] = bytes[i];
      return { read: text.length, written: written };
    }
  }

  class TextDecoder {
    constructor(label, options) {
      this.encoding = 'utf-8';
      this.fatal = !!(options && options.fatal);
      this.ignoreBOM = !!(options && options.ignoreBOM);
    }

    decode(input) {
      if (input == null) return '';
      return utf8Decode(toUint8Array(input));
    }
  }

  // ---------------------------------------------------------------------------
  // URL / URLSearchParams
  // ---------------------------------------------------------------------------

  function decodeFormPart(text) {
    var value = String(text).replace(/\+/g, ' ');
    try {
      return decodeURIComponent(value);
    } catch (_) {
      return value;
    }
  }

  function encodeFormPart(text) {
    return encodeURIComponent(String(text))
      .replace(/%20/g, '+')
      .replace(/[!'()*]/g, function (ch) {
        return '%' + ch.charCodeAt(0).toString(16).toUpperCase();
      });
  }

  class URLSearchParams {
    constructor(init) {
      this._list = [];
      if (init == null) return;
      if (init instanceof URLSearchParams) {
        this._list = init._list.map(function (pair) {
          return [pair[0], pair[1]];
        });
        return;
      }
      if (typeof init === 'string') {
        this._parse(init);
        return;
      }
      if (Array.isArray(init)) {
        for (var i = 0; i < init.length; i++) {
          if (init[i] && init[i].length >= 2) this.append(init[i][0], init[i][1]);
        }
        return;
      }
      if (typeof init === 'object') {
        var keys = Object.keys(init);
        for (var k = 0; k < keys.length; k++) this.append(keys[k], init[keys[k]]);
      }
    }

    _parse(text) {
      var raw = String(text);
      if (raw.charAt(0) === '?') raw = raw.slice(1);
      if (!raw) return;
      var parts = raw.split('&');
      for (var i = 0; i < parts.length; i++) {
        if (!parts[i]) continue;
        var eq = parts[i].indexOf('=');
        var key = eq >= 0 ? parts[i].slice(0, eq) : parts[i];
        var value = eq >= 0 ? parts[i].slice(eq + 1) : '';
        this._list.push([decodeFormPart(key), decodeFormPart(value)]);
      }
    }

    append(name, value) {
      this._list.push([String(name), String(value)]);
    }

    set(name, value) {
      var key = String(name);
      var next = [];
      var found = false;
      for (var i = 0; i < this._list.length; i++) {
        if (this._list[i][0] === key) {
          if (!found) {
            next.push([key, String(value)]);
            found = true;
          }
        } else {
          next.push(this._list[i]);
        }
      }
      if (!found) next.push([key, String(value)]);
      this._list = next;
    }

    get(name) {
      var key = String(name);
      for (var i = 0; i < this._list.length; i++) {
        if (this._list[i][0] === key) return this._list[i][1];
      }
      return null;
    }

    getAll(name) {
      var key = String(name);
      var out = [];
      for (var i = 0; i < this._list.length; i++) {
        if (this._list[i][0] === key) out.push(this._list[i][1]);
      }
      return out;
    }

    has(name) {
      var key = String(name);
      for (var i = 0; i < this._list.length; i++) {
        if (this._list[i][0] === key) return true;
      }
      return false;
    }

    delete(name) {
      var key = String(name);
      this._list = this._list.filter(function (pair) {
        return pair[0] !== key;
      });
    }

    sort() {
      this._list.sort(function (a, b) {
        return a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0;
      });
    }

    entries() {
      var copy = this._list.map(function (pair) {
        return [pair[0], pair[1]];
      });
      return copy[Symbol.iterator]();
    }

    keys() {
      var copy = this._list.map(function (pair) {
        return pair[0];
      });
      return copy[Symbol.iterator]();
    }

    values() {
      var copy = this._list.map(function (pair) {
        return pair[1];
      });
      return copy[Symbol.iterator]();
    }

    forEach(callback, thisArg) {
      for (var i = 0; i < this._list.length; i++) {
        callback.call(thisArg, this._list[i][1], this._list[i][0], this);
      }
    }

    toString() {
      var parts = [];
      for (var i = 0; i < this._list.length; i++) {
        parts.push(encodeFormPart(this._list[i][0]) + '=' + encodeFormPart(this._list[i][1]));
      }
      return parts.join('&');
    }

    [Symbol.iterator]() {
      return this.entries();
    }
  }

  class URL {
    constructor(input, base) {
      var inputText = String(input);
      var baseText =
        base === undefined || base === null ? null : base instanceof URL ? base.href : String(base);
      var raw = __asmusicResolveUrl(inputText, baseText);
      var parsed;
      try {
        parsed = JSON.parse(raw);
      } catch (_) {
        throw new TypeError('Invalid URL: ' + inputText);
      }
      if (!parsed || !parsed.ok) throw new TypeError('Invalid URL: ' + inputText);
      this._parse(parsed.href);
      this.searchParams = new URLSearchParams(this.search);
    }

    _parse(href) {
      this.href = href;
      var match = /^([a-zA-Z][a-zA-Z0-9+.-]*:)\/\/([^\/?#]*)([^?#]*)(\?[^#]*)?(#.*)?$/.exec(href);
      if (match) {
        this.protocol = match[1].toLowerCase();
        this.host = match[2];
        this.pathname = match[3] || '/';
        this.search = match[4] || '';
        this.hash = match[5] || '';
        this.hostname = this.host;
        this.port = '';
        if (this.host.charAt(0) === '[') {
          var close = this.host.indexOf(']');
          if (close >= 0) {
            this.hostname = this.host.slice(0, close + 1);
            if (this.host.charAt(close + 1) === ':') this.port = this.host.slice(close + 2);
          }
        } else {
          var colon = this.host.lastIndexOf(':');
          if (colon >= 0) {
            this.hostname = this.host.slice(0, colon);
            this.port = this.host.slice(colon + 1);
          }
        }
        this.origin =
          this.protocol === 'http:' || this.protocol === 'https:'
            ? this.protocol + '//' + this.host
            : 'null';
      } else {
        var pcolon = href.indexOf(':');
        this.protocol = pcolon > 0 ? href.slice(0, pcolon + 1).toLowerCase() : '';
        this.host = '';
        this.hostname = '';
        this.port = '';
        var rest = pcolon > 0 ? href.slice(pcolon + 1) : href;
        var q = rest.indexOf('?');
        var h = rest.indexOf('#');
        if (h >= 0) {
          this.hash = rest.slice(h);
          rest = h < q || q < 0 ? rest.slice(0, h) : rest;
          if (q >= h) q = -1;
        } else {
          this.hash = '';
        }
        if (q >= 0) {
          this.search = rest.slice(q);
          this.pathname = rest.slice(0, q);
        } else {
          this.search = '';
          this.pathname = rest;
        }
        this.origin = 'null';
      }
      if (!this.pathname) this.pathname = '/';
    }

    toString() {
      return this.href;
    }

    toJSON() {
      return this.href;
    }
  }

  // ---------------------------------------------------------------------------
  // AbortController / Headers / Response / Request / fetch
  // ---------------------------------------------------------------------------

  class AbortSignal {
    constructor() {
      this.aborted = false;
      this.reason = undefined;
      this._listeners = [];
      this.onabort = null;
    }

    addEventListener(type, listener, options) {
      if (type !== 'abort' || typeof listener !== 'function') return;
      this._listeners.push({ fn: listener, once: !!(options && options.once) });
    }

    removeEventListener(type, listener) {
      if (type !== 'abort') return;
      this._listeners = this._listeners.filter(function (item) {
        return item.fn !== listener;
      });
    }

    _fire() {
      var list = this._listeners.slice();
      this._listeners = [];
      if (typeof this.onabort === 'function') {
        try {
          this.onabort.call(this, { type: 'abort', target: this });
        } catch (_) {}
      }
      for (var i = 0; i < list.length; i++) {
        try {
          list[i].fn.call(this, { type: 'abort', target: this });
        } catch (_) {}
      }
    }
  }

  class AbortController {
    constructor() {
      this.signal = new AbortSignal();
    }

    abort(reason) {
      if (this.signal.aborted) return;
      this.signal.aborted = true;
      this.signal.reason = reason;
      this.signal._fire();
    }
  }

  function makeAbortError() {
    var err = new Error('The operation was aborted');
    err.name = 'AbortError';
    return err;
  }

  function normalizeHeaderName(name) {
    return String(name).toLowerCase();
  }

  class Headers {
    constructor(init) {
      this._map = new Map();
      if (init == null) return;
      if (init instanceof Headers) {
        var self = this;
        init.forEach(function (value, key) {
          self._map.set(key, value);
        });
      } else if (Array.isArray(init)) {
        for (var i = 0; i < init.length; i++) {
          if (init[i] && init[i].length >= 2) this.append(init[i][0], init[i][1]);
        }
      } else if (typeof init === 'object') {
        var keys = Object.keys(init);
        for (var k = 0; k < keys.length; k++) this.append(keys[k], init[keys[k]]);
      }
    }

    append(name, value) {
      var key = normalizeHeaderName(name);
      var text = String(value);
      if (this._map.has(key)) this._map.set(key, this._map.get(key) + ', ' + text);
      else this._map.set(key, text);
    }

    set(name, value) {
      this._map.set(normalizeHeaderName(name), String(value));
    }

    get(name) {
      var value = this._map.get(normalizeHeaderName(name));
      return value === undefined ? null : value;
    }

    has(name) {
      return this._map.has(normalizeHeaderName(name));
    }

    delete(name) {
      this._map.delete(normalizeHeaderName(name));
    }

    forEach(callback, thisArg) {
      this._map.forEach(function (value, key) {
        callback.call(thisArg, value, key, this);
      }, this);
    }

    entries() {
      return this._map.entries();
    }

    keys() {
      return this._map.keys();
    }

    values() {
      return this._map.values();
    }

    [Symbol.iterator]() {
      return this._map.entries();
    }
  }

  class Response {
    constructor(body, init) {
      var opts = init || {};
      this._bytes = body == null ? new Uint8Array(0) : copyBytes(body);
      this.status = opts.status === undefined ? 200 : Number(opts.status);
      this.statusText = opts.statusText === undefined ? '' : String(opts.statusText);
      this.headers = opts.headers instanceof Headers ? opts.headers : new Headers(opts.headers || {});
      this.url = opts.url ? String(opts.url) : '';
      this.ok = this.status >= 200 && this.status < 300;
      this.redirected = !!opts.redirected;
      this.type = 'basic';
      this.bodyUsed = false;
    }

    _consume() {
      if (this.bodyUsed) throw new TypeError('Body has already been consumed');
      this.bodyUsed = true;
      return this._bytes;
    }

    async text() {
      return utf8Decode(this._consume());
    }

    async json() {
      var text = await this.text();
      return JSON.parse(text);
    }

    async arrayBuffer() {
      var bytes = this._consume();
      return bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength);
    }

    async bytes() {
      return new Uint8Array(this._consume());
    }

    clone() {
      if (this.bodyUsed) throw new TypeError('Body has already been consumed');
      return new Response(this._bytes, {
        status: this.status,
        statusText: this.statusText,
        headers: new Headers(this.headers),
        url: this.url,
        redirected: this.redirected
      });
    }
  }

  class Request {
    constructor(input, init) {
      var opts = init || {};
      if (input instanceof Request) {
        this.url = input.url;
        this.method = opts.method || input.method;
        this.headers = new Headers(opts.headers || input.headers);
        this.body = opts.body !== undefined ? opts.body : input.body;
        this.redirect = opts.redirect || input.redirect;
        this.signal = opts.signal || input.signal;
      } else {
        this.url = typeof input === 'string' ? input : input && typeof input.url === 'string' ? input.url : String(input);
        this.method = opts.method || 'GET';
        this.headers = new Headers(opts.headers || {});
        this.body = opts.body;
        this.redirect = opts.redirect || 'follow';
        this.signal = opts.signal || null;
      }
    }
  }

  function serializeRequestBody(body, headers) {
    if (body == null) return { hasBody: false, bodyBase64: '' };
    if (typeof body === 'string') {
      return { hasBody: true, bodyBase64: bytesToBase64(utf8Encode(body)) };
    }
    if (body instanceof URLSearchParams) {
      if (!headers.has('content-type')) {
        headers.set('content-type', 'application/x-www-form-urlencoded;charset=UTF-8');
      }
      return { hasBody: true, bodyBase64: bytesToBase64(utf8Encode(body.toString())) };
    }
    if (body instanceof Uint8Array || body instanceof ArrayBuffer || ArrayBuffer.isView(body)) {
      return { hasBody: true, bodyBase64: bytesToBase64(toUint8Array(body)) };
    }
    throw new Error('unsupported request body in source sandbox');
  }

  var __fetchSeq = 1;
  var __activeFetches = new Map();

  function fetch(input, init) {
    var options = init || {};
    var requestInput = input instanceof Request ? input : null;
    var signal = options.signal !== undefined ? options.signal : requestInput ? requestInput.signal : null;
    if (signal && signal.aborted) return Promise.reject(makeAbortError());
    if (__activeFetches.size >= MAX_ACTIVE_FETCHES) {
      return Promise.reject(new Error('too many concurrent fetches in source sandbox'));
    }
    var urlText;
    var method;
    var rawHeaders;
    var body;
    var redirectMode;
    if (requestInput) {
      urlText = requestInput.url;
      method = options.method || requestInput.method;
      rawHeaders = new Headers(options.headers || requestInput.headers);
      body = options.body !== undefined ? options.body : requestInput.body;
      redirectMode = options.redirect || requestInput.redirect || 'follow';
    } else {
      urlText =
        typeof input === 'string'
          ? input
          : input && typeof input.url === 'string'
            ? input.url
            : String(input);
      method = options.method || 'GET';
      rawHeaders = new Headers(options.headers || {});
      body = options.body;
      redirectMode = options.redirect || 'follow';
    }
    var serialized;
    try {
      serialized = serializeRequestBody(body, rawHeaders);
    } catch (err) {
      return Promise.reject(err);
    }
    var headerList = [];
    rawHeaders.forEach(function (value, key) {
      headerList.push([key, value]);
    });
    var id = __fetchSeq++;
    var cleanup = false;
    var aborted = false;
    return new Promise(function (resolve, reject) {
      var entry = {
        cleanup: function () {
          if (aborted) return;
          cleanup = true;
          aborted = true;
          __activeFetches.delete(id);
          try {
            __asmusicAbortFetch(id);
          } catch (_) {}
        }
      };
      __activeFetches.set(id, entry);
      function onAbort() {
        if (aborted) return;
        aborted = true;
        __activeFetches.delete(id);
        try {
          __asmusicAbortFetch(id);
        } catch (_) {}
        if (!cleanup) reject(makeAbortError());
      }
      if (signal) signal.addEventListener('abort', onAbort, { once: true });

      var requestJson = JSON.stringify({
        url: String(urlText),
        method: String(method).toUpperCase(),
        headers: headerList,
        hasBody: !!serialized.hasBody,
        bodyBase64: serialized.bodyBase64 || '',
        redirect: String(redirectMode || 'follow')
      });

      __asmusicFetch(id, requestJson).then(
        function (responseJson) {
          __activeFetches.delete(id);
          if (signal) signal.removeEventListener('abort', onAbort);
          if (cleanup) return;
          var res;
          try {
            res = JSON.parse(responseJson);
          } catch (_) {
            reject(new Error('invalid response from source sandbox'));
            return;
          }
          if (!res || !res.ok) {
            if (aborted) return;
            reject(new Error((res && res.error) || 'fetch failed in source sandbox'));
            return;
          }
          try {
            var respHeaders = new Headers();
            var pairs = Array.isArray(res.headers) ? res.headers : [];
            for (var i = 0; i < pairs.length; i++) {
              if (pairs[i] && pairs[i].length >= 2) respHeaders.append(pairs[i][0], pairs[i][1]);
            }
            var bytes = base64ToBytes(res.bodyBase64 || '');
            resolve(
              new Response(bytes, {
                status: res.status,
                statusText: res.statusText || '',
                headers: respHeaders,
                url: res.url || String(urlText)
              })
            );
          } catch (err) {
            reject(err);
          }
        },
        function (err) {
          __activeFetches.delete(id);
          if (signal) signal.removeEventListener('abort', onAbort);
          if (cleanup || aborted) return;
          reject(err instanceof Error ? err : new Error(String(err)));
        }
      );
    });
  }

  function abortAllActiveFetchesForCleanup() {
    var entries = [];
    __activeFetches.forEach(function (entry) {
      entries.push(entry);
    });
    for (var i = 0; i < entries.length; i++) {
      try {
        entries[i].cleanup();
      } catch (_) {}
    }
    __activeFetches.clear();
  }

  // ---------------------------------------------------------------------------
  // 定时器：宿主侧用 CompletableDeferred 等待，clear/cleanup 时立即完成避免拖住 evaluate
  // ---------------------------------------------------------------------------

  var __timerSeq = 1;
  var __timers = new Map();
  var __intervals = new Map();

  function setTimeout(fn, delay) {
    if (typeof fn !== 'function') throw new TypeError('Callback must be a function');
    if (__timers.size + __intervals.size >= MAX_TIMERS) {
      throw new Error('too many timers in source sandbox');
    }
    var args = Array.prototype.slice.call(arguments, 2);
    var ms = Number(delay);
    if (!isFinite(ms) || ms < 0) ms = 0;
    ms = Math.min(ms, 60000);
    var id = __timerSeq++;
    __timers.set(id, true);
    __asmusicDelay(id, ms).then(
      function (fired) {
        if (!__timers.has(id)) return;
        __timers.delete(id);
        if (fired) {
          Promise.resolve().then(function () {
            try {
              fn.apply(null, args);
            } catch (err) {
              console.error(err);
            }
          });
        }
      },
      function () {
        __timers.delete(id);
      }
    );
    return id;
  }

  function clearTimeout(id) {
    id = Number(id);
    if (!__timers.has(id)) return;
    __timers.delete(id);
    try {
      __asmusicCancelDelay(id);
    } catch (_) {}
  }

  function setInterval(fn, delay) {
    if (typeof fn !== 'function') throw new TypeError('Callback must be a function');
    if (__timers.size + __intervals.size >= MAX_TIMERS) {
      throw new Error('too many timers in source sandbox');
    }
    var args = Array.prototype.slice.call(arguments, 2);
    var ms = Number(delay);
    if (!isFinite(ms) || ms < 0) ms = 0;
    ms = Math.min(ms, 60000);
    var id = __timerSeq++;
    var handle = { cancelled: false, timerId: 0 };
    __intervals.set(id, handle);
    function schedule() {
      if (handle.cancelled) return;
      handle.timerId = setTimeout(function () {
        if (handle.cancelled) return;
        try {
          fn.apply(null, args);
        } catch (err) {
          console.error(err);
        }
        if (!handle.cancelled) schedule();
      }, ms);
    }
    schedule();
    return id;
  }

  function clearInterval(id) {
    id = Number(id);
    var handle = __intervals.get(id);
    if (!handle) return;
    handle.cancelled = true;
    __intervals.delete(id);
    if (handle.timerId) clearTimeout(handle.timerId);
  }

  function setImmediate(fn) {
    var args = Array.prototype.slice.call(arguments, 1);
    return setTimeout.apply(null, [fn, 0].concat(args));
  }

  function clearAllTimers() {
    var handles = [];
    __intervals.forEach(function (handle) {
      handles.push(handle);
    });
    __intervals.clear();
    for (var i = 0; i < handles.length; i++) {
      handles[i].cancelled = true;
      if (handles[i].timerId && __timers.has(handles[i].timerId)) {
        var intervalTimerId = handles[i].timerId;
        __timers.delete(intervalTimerId);
        try {
          __asmusicCancelDelay(intervalTimerId);
        } catch (_) {}
      }
    }
    var ids = [];
    __timers.forEach(function (_value, key) {
      ids.push(key);
    });
    __timers.clear();
    for (var j = 0; j < ids.length; j++) {
      try {
        __asmusicCancelDelay(ids[j]);
      } catch (_) {}
    }
  }

  // ---------------------------------------------------------------------------
  // console（20 行/秒、200 行、64KB，每行 512 字符；Kotlin 侧还会再做速率限制与脱敏）
  // ---------------------------------------------------------------------------

  function safeConsoleArg(value) {
    if (typeof value === 'string') return value;
    try {
      if (typeof value === 'object' && value !== null) return JSON.stringify(value);
      return String(value);
    } catch (_) {
      return '[unprintable]';
    }
  }

  function createConsole() {
    var MAX_PER_WINDOW = 20;
    var WINDOW_MS = 1000;
    var MAX_TOTAL_LINES = 200;
    var MAX_TOTAL_CHARS = 64 * 1024;
    var MAX_LINE_CHARS = 512;
    var windowStart = Date.now();
    var windowLines = 0;
    var totalLines = 0;
    var totalChars = 0;

    function emit(level, args) {
      var now = Date.now();
      if (now - windowStart >= WINDOW_MS) {
        windowStart = now;
        windowLines = 0;
      }
      if (windowLines >= MAX_PER_WINDOW || totalLines >= MAX_TOTAL_LINES || totalChars >= MAX_TOTAL_CHARS) {
        return;
      }
      var text = '';
      for (var i = 0; i < args.length; i++) {
        if (i) text += ' ';
        text += safeConsoleArg(args[i]);
        if (text.length > MAX_LINE_CHARS) break;
      }
      if (text.length > MAX_LINE_CHARS) {
        text = text.slice(0, MAX_LINE_CHARS - 12) + '…[truncated]';
      }
      windowLines++;
      totalLines++;
      totalChars += text.length;
      try {
        __asmusicLog('[' + level + '] ' + text);
      } catch (_) {}
    }

    var log = function () {
      emit('log', arguments);
    };
    return Object.freeze({
      log: log,
      info: log,
      warn: log,
      error: log,
      debug: log,
      dir: log,
      trace: log,
      table: log,
      assert: function (condition) {
        if (!condition) {
          var args = Array.prototype.slice.call(arguments, 1);
          emit('log', args);
        }
      },
      time: function () {},
      timeEnd: function () {},
      group: function () {},
      groupEnd: function () {},
      count: function () {}
    });
  }

  // ---------------------------------------------------------------------------
  // btoa / atob / unescape 与 crypto / safe require
  // ---------------------------------------------------------------------------

  function btoaFn(input) {
    var text = String(input);
    var bytes = new Uint8Array(text.length);
    for (var i = 0; i < text.length; i++) {
      var code = text.charCodeAt(i);
      if (code > 255) throw new Error('Invalid character for btoa');
      bytes[i] = code;
    }
    return bytesToBase64(bytes);
  }

  function atobFn(input) {
    var bytes = base64ToBytes(String(input));
    var out = '';
    var chunk = '';
    for (var i = 0; i < bytes.length; i++) {
      chunk += String.fromCharCode(bytes[i]);
      if (chunk.length >= 8192) {
        out += chunk;
        chunk = '';
      }
    }
    return out + chunk;
  }

  function legacyUnescape(input) {
    var str = String(input);
    var out = '';
    for (var i = 0; i < str.length; i++) {
      var ch = str.charAt(i);
      if (ch === '%' && i + 2 < str.length && /^[0-9a-fA-F]{2}$/.test(str.slice(i + 1, i + 3))) {
        out += String.fromCharCode(parseInt(str.slice(i + 1, i + 3), 16));
        i += 2;
      } else if (ch === '%' && str.charAt(i + 1) === 'u' && i + 5 < str.length && /^[0-9a-fA-F]{4}$/.test(str.slice(i + 2, i + 6))) {
        out += String.fromCharCode(parseInt(str.slice(i + 2, i + 6), 16));
        i += 5;
      } else {
        out += ch;
      }
    }
    return out;
  }

  function cryptoHost(op, payload) {
    var raw = __asmusicCrypto(op, JSON.stringify(payload || {}));
    var res;
    try {
      res = JSON.parse(raw);
    } catch (_) {
      throw new Error('crypto host error');
    }
    if (!res || !res.ok) throw new Error((res && res.error) || 'crypto operation failed');
    return base64ToBytes(res.data || '');
  }

  function digestBytes(algo, data) {
    var bytes = toUint8Array(data);
    return cryptoHost('digest', { algo: String(algo), data: bytesToBase64(bytes) });
  }

  function hmacBytes(algo, key, data) {
    var keyBytes = toUint8Array(key);
    var dataBytes = toUint8Array(data);
    return cryptoHost('hmac', {
      algo: String(algo),
      key: bytesToBase64(keyBytes),
      data: bytesToBase64(dataBytes)
    });
  }

  function randomBytes(size) {
    var n = Number(size);
    if (!isFinite(n) || n < 0 || n > 65536) throw new RangeError('Invalid random byte size');
    n = Math.floor(n);
    var bytes = cryptoHost('random', { size: n });
    return Buffer.from(bytes);
  }

  function randomUUID() {
    return bytesToString(cryptoHost('uuid', {}), 'utf8');
  }

  function timingSafeEqual(a, b) {
    var left = toUint8Array(a);
    var right = toUint8Array(b);
    if (left.length !== right.length) throw new RangeError('Input buffers must have the same byte length');
    var diff = 0;
    for (var i = 0; i < left.length; i++) diff |= left[i] ^ right[i];
    return diff === 0;
  }

  function createHash(algo) {
    var chunks = [];
    return {
      update: function (data, encoding) {
        if (typeof data === 'string') chunks.push(stringToBytes(data, encoding));
        else chunks.push(copyBytes(data));
        return this;
      },
      digest: function (encoding) {
        var total = 0;
        for (var i = 0; i < chunks.length; i++) total += chunks[i].length;
        var merged = new Uint8Array(total);
        var offset = 0;
        for (var j = 0; j < chunks.length; j++) {
          merged.set(chunks[j], offset);
          offset += chunks[j].length;
        }
        var out = Buffer.from(digestBytes(algo, merged));
        if (encoding) return out.toString(encoding);
        return out;
      }
    };
  }

  function createHmac(algo, key) {
    var keyBytes = key instanceof Uint8Array ? copyBytes(key) : stringToBytes(String(key), 'utf8');
    var chunks = [];
    return {
      update: function (data, encoding) {
        if (typeof data === 'string') chunks.push(stringToBytes(data, encoding));
        else chunks.push(copyBytes(data));
        return this;
      },
      digest: function (encoding) {
        var total = 0;
        for (var i = 0; i < chunks.length; i++) total += chunks[i].length;
        var merged = new Uint8Array(total);
        var offset = 0;
        for (var j = 0; j < chunks.length; j++) {
          merged.set(chunks[j], offset);
          offset += chunks[j].length;
        }
        var out = Buffer.from(hmacBytes(algo, keyBytes, merged));
        if (encoding) return out.toString(encoding);
        return out;
      }
    };
  }

  var webcrypto = {
    subtle: {
      digest: function (algorithm, data) {
        try {
          var name = typeof algorithm === 'string' ? algorithm : algorithm && algorithm.name;
          var bytes = digestBytes(name, toUint8Array(data));
          return Promise.resolve(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength));
        } catch (err) {
          return Promise.reject(err);
        }
      }
    },
    getRandomValues: function (array) {
      if (!array || !ArrayBuffer.isView(array) || array instanceof DataView) {
        throw new TypeError('Expected an integer TypedArray');
      }
      if (array.length > 65536) throw new RangeError('getRandomValues max length is 65536');
      var bytes = cryptoHost('random', { size: array.byteLength });
      var view = new Uint8Array(array.buffer, array.byteOffset, array.byteLength);
      view.set(bytes.subarray(0, view.length));
      return array;
    },
    randomUUID: randomUUID
  };

  var cryptoModule = Object.freeze({
    createHash: createHash,
    createHmac: createHmac,
    randomBytes: randomBytes,
    randomUUID: randomUUID,
    timingSafeEqual: timingSafeEqual,
    webcrypto: webcrypto
  });
  var bufferModule = Object.freeze({ Buffer: Buffer });
  var urlModule = Object.freeze({ URL: URL, URLSearchParams: URLSearchParams });

  function safeRequire(name) {
    var id = String(name).replace(/^node:/, '');
    if (id === 'crypto') return cryptoModule;
    if (id === 'buffer') return bufferModule;
    if (id === 'url') return urlModule;
    throw new Error('module not allowed in source sandbox: ' + name);
  }

  // ---------------------------------------------------------------------------
  // LX 协议
  // ---------------------------------------------------------------------------

  var __lxHandler = null;
  var __lxWaiter = null;
  var __lxSentUrl = null;

  function lxNotify() {
    if (__lxWaiter) {
      var waiter = __lxWaiter;
      __lxWaiter = null;
      waiter(__lxSentUrl);
    }
  }

  function lxParseData(data) {
    if (typeof data === 'string') {
      try {
        return JSON.parse(data);
      } catch (_) {
        return null;
      }
    }
    return data;
  }

  function lxBytesArg(value) {
    if (typeof value === 'string') return stringToBytes(value, 'utf8');
    if (value == null) return new Uint8Array(0);
    if (value instanceof ArrayBuffer || value instanceof Uint8Array || ArrayBuffer.isView(value)) {
      return toUint8Array(value);
    }
    return stringToBytes(String(value), 'utf8');
  }

  function lxMakeBoundary() {
    var chars = '0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ';
    var out = '----AsMusicBoundary';
    for (var i = 0; i < 24; i++) out += chars[Math.floor(Math.random() * chars.length)];
    return out;
  }

  function lxSerializeFormData(formData, headers) {
    var boundary = lxMakeBoundary();
    var text = '';
    var keys = Object.keys(formData || {});
    for (var i = 0; i < keys.length; i++) {
      var key = keys[i];
      var value = formData[key];
      var values = Array.isArray(value) ? value : [value];
      for (var j = 0; j < values.length; j++) {
        var item = values[j];
        if (item == null) continue;
        text += '--' + boundary + '\r\n';
        if (item && typeof item === 'object' && item.filename) {
          var bytes = lxBytesArg(item.data !== undefined ? item.data : item.content);
          text +=
            'Content-Disposition: form-data; name="' +
            String(key).replace(/"/g, '%22') +
            '"; filename="' +
            String(item.filename).replace(/"/g, '%22') +
            '"\r\n';
          if (item.contentType) text += 'Content-Type: ' + String(item.contentType) + '\r\n';
          text += '\r\n' + bytesToString(bytes, 'latin1') + '\r\n';
        } else {
          text +=
            'Content-Disposition: form-data; name="' +
            String(key).replace(/"/g, '%22') +
            '"\r\n\r\n' +
            String(item) +
            '\r\n';
        }
      }
    }
    text += '--' + boundary + '--\r\n';
    if (!headers.has('content-type')) {
      headers.set('Content-Type', 'multipart/form-data; boundary=' + boundary);
    }
    return text;
  }

  var lx = {
    EVENT_NAMES: {
      request: 'request',
      inited: 'inited',
      updateAlert: 'updateAlert',
      error: 'error',
      download: 'download',
      log: 'log',
      progress: 'progress'
    },
    on: function (name, fn) {
      if (String(name) === 'request') __lxHandler = fn;
    },
    send: function (name, data) {
      if (String(name) !== 'request') return;
      var parsed = lxParseData(data);
      if (!parsed || parsed.action !== 'musicUrl') return;
      var payload = parsed.data;
      var url = typeof payload === 'string' ? payload : payload && (payload.url || payload.musicUrl);
      if (url) __lxSentUrl = url;
      lxNotify();
    },
    request: function (url, options, callback) {
      var opts = options || {};
      var target = String(url || '');
      var headers = new Headers(opts.headers || {});
      var method = opts.method || 'GET';
      var body = opts.body;
      if (opts.form !== undefined && opts.form !== null && body === undefined) {
        if (typeof opts.form === 'string') {
          body = opts.form;
        } else {
          body = new URLSearchParams(opts.form).toString();
        }
        if (!headers.has('content-type')) {
          headers.set('Content-Type', 'application/x-www-form-urlencoded;charset=UTF-8');
        }
      } else if (opts.formData !== undefined && opts.formData !== null && body === undefined) {
        body = lxSerializeFormData(opts.formData, headers);
      } else if (
        body &&
        typeof body !== 'string' &&
        !(body instanceof Uint8Array) &&
        !(body instanceof ArrayBuffer) &&
        !(body instanceof URLSearchParams) &&
        !ArrayBuffer.isView(body)
      ) {
        body = JSON.stringify(body);
        if (!headers.has('content-type')) headers.set('Content-Type', 'application/json');
      }
      var timeoutMs = 20000;
      if (opts.timeout !== undefined && opts.timeout !== null) {
        var parsedTimeout = Number(opts.timeout);
        if (isFinite(parsedTimeout) && parsedTimeout > 0) {
          timeoutMs = Math.min(Math.max(Math.floor(parsedTimeout), 500), 20000);
        }
      }
      var controller = new AbortController();
      var timer = setTimeout(function () {
        controller.abort();
      }, timeoutMs);
      var promise = fetch(target, {
        method: method,
        headers: headers,
        body: body,
        signal: controller.signal,
        redirect: opts.redirect || 'follow'
      })
        .then(function (resp) {
          return resp.text().then(function (text) {
            var headerObject = {};
            resp.headers.forEach(function (value, key) {
              headerObject[key] = value;
            });
            return {
              statusCode: resp.status,
              statusMessage: resp.statusText,
              headers: headerObject,
              body: text,
              url: resp.url || target
            };
          });
        })
        .then(
          function (result) {
            clearTimeout(timer);
            return result;
          },
          function (err) {
            clearTimeout(timer);
            throw err;
          }
        );
      var cancel = function () {
        clearTimeout(timer);
        controller.abort();
      };
      if (typeof callback === 'function') {
        promise.then(
          function (resp) {
            callback(null, resp, resp.body);
          },
          function (err) {
            callback(
              {
                name: err && err.name ? err.name : 'RequestError',
                message: err && err.message ? err.message : String(err)
              },
              null,
              null
            );
          }
        );
        return cancel;
      }
      promise.cancel = cancel;
      return promise;
    },
    utils: {
      buffer: {
        from: function (value, encoding) {
          return Buffer.from(value, encoding);
        },
        bufToString: function (value, format) {
          if (typeof value === 'string') return value;
          return Buffer.from(value).toString(format || 'utf8');
        }
      },
      crypto: {
        md5: function (value) {
          var bytes = lxBytesArg(value);
          return bytesToString(digestBytes('md5', bytes), 'hex');
        },
        aesEncrypt: function (buffer, mode, key, iv) {
          var dataBytes = lxBytesArg(buffer);
          var keyBytes = lxBytesArg(key);
          var ivBytes = lxBytesArg(iv);
          var out = cryptoHost('aesEncrypt', {
            data: bytesToBase64(dataBytes),
            mode: String(mode || 'aes-128-ecb'),
            key: bytesToBase64(keyBytes),
            iv: bytesToBase64(ivBytes)
          });
          return Buffer.from(out);
        },
        rsaEncrypt: function (buffer, key) {
          var dataBytes = lxBytesArg(buffer);
          var out = cryptoHost('rsaEncrypt', {
            data: bytesToBase64(dataBytes),
            key: String(key == null ? '' : key)
          });
          return Buffer.from(out);
        },
        randomBytes: function (size) {
          return randomBytes(size);
        }
      },
      zlib: {
        inflate: function (buffer) {
          return new Promise(function (resolve, reject) {
            try {
              var data = bytesToBase64(lxBytesArg(buffer));
              resolve(Buffer.from(cryptoHost('inflate', { data: data })));
            } catch (err) {
              reject(err);
            }
          });
        },
        deflate: function (buffer) {
          return new Promise(function (resolve, reject) {
            try {
              var data = bytesToBase64(lxBytesArg(buffer));
              resolve(Buffer.from(cryptoHost('deflate', { data: data })));
            } catch (err) {
              reject(err);
            }
          });
        }
      }
    },
    env: 'mobile',
    version: '2.9.0',
    currentScriptInfo: {
      name: '',
      description: '',
      version: '',
      author: '',
      homepage: '',
      rawScript: ''
    },
    _asmusicReset: function () {
      __lxSentUrl = null;
      __lxWaiter = null;
    },
    _asmusicNextSend: function () {
      if (__lxSentUrl) return Promise.resolve(__lxSentUrl);
      return new Promise(function (resolve) {
        __lxWaiter = resolve;
      });
    }
  };
  Object.defineProperty(lx, 'handler', {
    get: function () {
      return __lxHandler;
    }
  });

  var consoleObject = createConsole();

  function defineGlobal(name, value) {
    try {
      Object.defineProperty(globalThis, name, {
        value: value,
        writable: true,
        configurable: true,
        enumerable: false
      });
    } catch (_) {
      globalThis[name] = value;
    }
  }

  defineGlobal('console', consoleObject);
  defineGlobal('Buffer', Buffer);
  defineGlobal('URL', URL);
  defineGlobal('URLSearchParams', URLSearchParams);
  defineGlobal('TextEncoder', TextEncoder);
  defineGlobal('TextDecoder', TextDecoder);
  defineGlobal('AbortController', AbortController);
  defineGlobal('AbortSignal', AbortSignal);
  defineGlobal('Headers', Headers);
  defineGlobal('Request', Request);
  defineGlobal('Response', Response);
  defineGlobal('fetch', fetch);
  defineGlobal('crypto', webcrypto);
  defineGlobal('require', safeRequire);
  defineGlobal('lx', lx);
  defineGlobal('setTimeout', setTimeout);
  defineGlobal('clearTimeout', clearTimeout);
  defineGlobal('setInterval', setInterval);
  defineGlobal('clearInterval', clearInterval);
  defineGlobal('setImmediate', setImmediate);
  defineGlobal('clearImmediate', clearTimeout);
  defineGlobal('btoa', btoaFn);
  defineGlobal('atob', atobFn);
  defineGlobal('unescape', legacyUnescape);
  defineGlobal('global', globalThis);
  defineGlobal('self', globalThis);
  if (typeof globalThis.queueMicrotask !== 'function') {
    defineGlobal('queueMicrotask', function (fn) {
      Promise.resolve().then(fn);
    });
  }

  // ---------------------------------------------------------------------------
  // 单次解析入口：Kotlin 通过 evaluate 调用并取回 JSON 字符串
  // ---------------------------------------------------------------------------

  globalThis.__asmusicRunSource = async function (entryId, songJson, quality) {
    var started = Date.now();
    function makeResult(url, error) {
      var out = { id: entryId, latencyMs: Math.max(0, Date.now() - started) };
      if (url) out.url = String(url);
      else out.error = error ? String(error) : 'empty resolve result';
      return JSON.stringify(out);
    }
    try {
      var song = JSON.parse(songJson || '{}');
      var QUALITY = {
        standard: '128k',
        higher: '320k',
        exhigh: '320k',
        lossless: 'flac',
        hires: 'flac24bit',
        jyeffect: 'atmos',
        sky: 'atmos',
        jymaster: 'master'
      };
      var lxQuality = QUALITY[quality] || 'flac';

      var simpleResolve = null;
      var simpleSourceInfo = null;
      try {
        if (typeof globalThis.resolve === 'function') simpleResolve = globalThis.resolve;
        if (typeof globalThis.sourceInfo === 'function') simpleSourceInfo = globalThis.sourceInfo;
      } catch (_) {}
      if (simpleResolve && simpleSourceInfo && !lx.handler) {
        var simpleResult = await simpleResolve(JSON.stringify(song));
        var simpleUrl =
          typeof simpleResult === 'string'
            ? simpleResult
            : simpleResult && (simpleResult.url || simpleResult.musicUrl);
        if (simpleUrl) return makeResult(simpleUrl);
        return makeResult(null, 'simple resolve returned empty');
      }
      if (typeof lx.handler !== 'function') return makeResult(null, 'no request handler');

      lx._asmusicReset();
      var wait = lx._asmusicNextSend();
      var sid = String(song.sourceId || song.songmid || song.hash || song.id);
      var sourceName = song.source || 'wy';
      var qqMedia = song.strMediaMid || (sourceName === 'tx' ? song.platformExtra : '') || '';
      var kgAlbumAudio = song.albumAudioId || (sourceName === 'kg' ? song.platformExtra : '') || '';
      var info = {
        songmid: sid,
        songId: sid,
        musicId: sid,
        rid: sid,
        id: song.id,
        name: song.name || '',
        singer: song.artist || '',
        albumName: song.album || '',
        albumId: '',
        interval: String(Math.floor(Number(song.duration || 0) / 1000)),
        img: song.cover || '',
        hash: sid,
        strMediaMid: qqMedia,
        mediaId: song.mediaId || qqMedia,
        albumAudioId: kgAlbumAudio,
        album_audio_id: kgAlbumAudio,
        platformExtra: song.platformExtra || '',
        copyrightId: '',
        source: song.source || 'wy',
        type: song.source || 'wy',
        types: [{ type: song.source || 'wy', quality: lxQuality }]
      };
      var requestInfo = {
        source: song.source || 'wy',
        action: 'musicUrl',
        info: {
          type: lxQuality,
          quality: lxQuality,
          musicInfo: info
        }
      };
      var direct = await lx.handler(requestInfo);
      var directUrl =
        typeof direct === 'string' ? direct : direct && (direct.url || direct.musicUrl);
      if (directUrl) return makeResult(directUrl);
      var sent = await wait;
      if (sent) return makeResult(sent);
      return makeResult(null, 'timeout waiting for lx.send');
    } catch (err) {
      return makeResult(null, String(err && err.message ? err.message : err));
    } finally {
      try {
        clearAllTimers();
      } catch (_) {}
      try {
        abortAllActiveFetchesForCleanup();
      } catch (_) {}
    }
  };

  return 0;
})();