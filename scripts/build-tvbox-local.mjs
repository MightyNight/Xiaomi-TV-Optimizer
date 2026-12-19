// 将 output/cn_mainstream_tv.m3u 同步生成 TVBoxOSC 标准本地目录 output/tvbox/
// 包含：config.json（UTF-8无BOM）、live.m3u（UTF-8无BOM）、live.txt（经典 #genre# 格式，UTF-8无BOM）
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const WORK_DIR = path.resolve(__dirname, '..');
const M3U_SRC = path.join(WORK_DIR, 'output', 'cn_mainstream_tv.m3u');
const OUT_DIR = path.join(WORK_DIR, 'output', 'tvbox');

if (!fs.existsSync(M3U_SRC)) {
  console.error(`Missing source playlist: ${M3U_SRC}. Please run scripts/clean-cn-tv.mjs first.`);
  process.exit(1);
}

fs.mkdirSync(OUT_DIR, { recursive: true });

const m3uText = fs.readFileSync(M3U_SRC, 'utf8').replace(/^\uFEFF/, '');
fs.writeFileSync(path.join(OUT_DIR, 'live.m3u'), m3uText, 'utf8');

// 转换为 TVBoxOSC 原生最稳的 #genre# TXT 格式
const groups = new Map();
const lines = m3uText.split(/\r?\n/);
let pending = null;
let channelCount = 0;

for (const raw of lines) {
  const l = raw.trim();
  if (!l) continue;
  if (l.startsWith('#EXTINF:')) {
    const gm = l.match(/group-title="([^"]*)"/i);
    const group = gm ? gm[1].trim() : '公开频道';
    const comma = l.lastIndexOf(',');
    const name = comma >= 0 ? l.slice(comma + 1).trim() : '频道';
    pending = { group, name };
  } else if (!l.startsWith('#') && pending) {
    if (!groups.has(pending.group)) groups.set(pending.group, []);
    groups.get(pending.group).push(`${pending.name},${l}`);
    channelCount++;
    pending = null;
  }
}

const txtLines = [];
for (const [g, items] of groups.entries()) {
  txtLines.push(`${g},#genre#`);
  for (const it of items) txtLines.push(it);
}
fs.writeFileSync(path.join(OUT_DIR, 'live.txt'), txtLines.join('\n') + '\n', 'utf8');

// 生成 100% 合法、无外链超时的 TVBoxOSC 主配置 config.json（UTF-8 无 BOM）
const liveTxtB64 = Buffer.from('clan://localhost/tvbox/live.txt', 'utf8').toString('base64');
const config = {
  warningText: `本地自建合法直播配置（${channelCount}台优选秒开）`,
  sites: [
    {
      key: 'push_agent',
      name: '推送┃局域网播放',
      type: 3,
      api: 'csp_PushAgent',
      searchable: 0,
      quickSearch: 0,
      filterable: 0,
    },
  ],
  lives: [
    {
      group: 'redirect',
      channels: [
        {
          name: `本地极速优选源(${channelCount}台)`,
          urls: [`proxy://do=live&type=txt&ext=${liveTxtB64}`],
        },
      ],
    },
  ],
  parses: [
    { name: '并发嗅探', type: 3, url: 'Demo' },
    { name: '聚合解析', type: 3, url: 'Web' },
  ],
  doh: [
    { name: 'AliDNS', url: 'https://dns.alidns.com/dns-query', ips: ['223.5.5.5', '223.6.6.6'] },
    { name: 'Cloudflare', url: 'https://cloudflare-dns.com/dns-query', ips: ['1.1.1.1', '1.0.0.1'] },
  ],
  ads: [
    'mimg.0c1q0l.cn',
    'www.googletagmanager.com',
    'www.google-analytics.com',
  ],
};

fs.writeFileSync(path.join(OUT_DIR, 'config.json'), JSON.stringify(config, null, 2) + '\n', 'utf8');
console.log(`TVBOX_LOCAL_READY: live.m3u + live.txt (${channelCount} channels) + config.json -> ${OUT_DIR}`);
