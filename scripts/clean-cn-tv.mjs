// 全国通用智能电视直播源深度测速清洗脚本
// 功能：自动识别当前宽带公网 IP 所在省市 -> 聚合公开 IPv4/IPv6 源 -> 100 并发真实分片测速
// 产出：高清央视频道 + 全国主流省级卫视 + 自动匹配的本省/本市本地频道（去重并优选最快秒开线路）
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import dns from 'node:dns/promises';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const WORK_DIR = path.resolve(__dirname, '..');
const OUT_FILE = path.join(WORK_DIR, 'output', 'cn_mainstream_tv.m3u');

const args = process.argv.slice(2);
function getArg(flag, fallback = '') {
  const idx = args.indexOf(flag);
  return idx !== -1 && args[idx + 1] ? args[idx + 1].trim() : fallback;
}

// 公开合规直播源聚合列表（涵盖全国央视/卫视/各省市地面台，全部经过真实分片测速，仅保留当前宽带秒开线路）
const SOURCES = [
  { tag: 'Guovin-all', url: 'https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/result.m3u' },
  { tag: 'Guovin-v4', url: 'https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/ipv4/result.m3u' },
  { tag: 'Guovin-v6', url: 'https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/ipv6/result.m3u' },
  { tag: 'YanG-Gather', url: 'https://raw.githubusercontent.com/YanG-1989/m3u/main/Gather.m3u' },
  { tag: 'Kimentanm', url: 'https://raw.githubusercontent.com/Kimentanm/aptv/master/m3u/iptv.m3u' },
  { tag: 'BigBigGrandG', url: 'https://raw.githubusercontent.com/BigBigGrandG/IPTV-URL/release/Gather.m3u' },
  { tag: 'zbds-v4', url: 'https://live.zbds.top/tv/iptv4.m3u' },
  { tag: 'zbds-v6', url: 'https://live.zbds.top/tv/iptv6.m3u' },
  { tag: 'suxuang-v4', url: 'https://raw.githubusercontent.com/suxuang/myIPTV/refs/heads/main/ipv4.m3u' },
  { tag: 'suxuang-v6', url: 'https://raw.githubusercontent.com/suxuang/myIPTV/refs/heads/main/ipv6.m3u' },
  { tag: 'fanmingming-v6', url: 'https://live.fanmingming.cn/tv/m3u/ipv6.m3u' },
  { tag: 'BurningC4-v4', url: 'https://raw.githubusercontent.com/BurningC4/Chinese-IPTV/master/TV-IPV4.m3u' },
  { tag: 'cicivi-iptv', url: 'https://raw.githubusercontent.com/cicivi/jsyd-iptv/main/m3u/iptv.m3u8' },
  { tag: '0x1301FDF-v6', url: 'https://raw.githubusercontent.com/0x1301FDF/iptv/main/iptv-v6.m3u8' },
  { tag: 'iyouhun', url: 'https://www.iyouhun.com/tv/zb' },
  { tag: 'freetv-ci', url: 'https://freetv.us.ci/live.m3u' },
  { tag: 'epg-pw-cn', url: 'https://epg.pw/test_channels.m3u' },
  { tag: 'iptv-org-cn', url: 'https://iptv-org.github.io/iptv/countries/cn.m3u' },
  { tag: 'Free-TV', url: 'https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8' },
];

// 重点省市/直辖市地面频道常见简称与台标关键词增强映射
const REGION_EXTRA_KEYWORDS = {
  北京: ['BRTV', 'BTV', '北京新闻', '北京文艺', '北京科教', '北京影视', '北京财经', '北京体育', '北京生活', '北京纪实', '卡酷'],
  上海: ['上海新闻', '上海都市', '五星体育', '东方影视', '第一财经', '纪实人文', '哈哈炫动', '七彩戏剧', '上海教育'],
  天津: ['天津新闻', '天津文艺', '天津影视', '天津都市', '天津体育', '天津科教', '天津少儿'],
  重庆: ['重庆新闻', '重庆影视', '重庆都市', '重庆科教', '重庆文体', '重庆少儿', '重庆汽摩'],
  广东: ['珠江', '广东新闻', '广东体育', '广东民生', '广东影视', '广东少儿', '嘉佳卡通', '大湾区'],
  广州: ['广州综合', '广州新闻', '广州影视', '广州竞赛', '广州南国'],
  深圳: ['深圳都市', '深圳财经', '深圳公共', '深圳电视剧', '深圳少儿', '深圳移动'],
  江苏: ['江苏城市', '江苏综艺', '江苏影视', '江苏新闻', '江苏公共', '江苏体育', '江苏国际', '优漫卡通'],
  浙江: ['钱江', '浙江经视', '浙江教科', '浙江民生', '浙江新闻', '浙江少儿', '之江纪录'],
  杭州: ['杭州综合', '杭州明珠', '杭州生活', '杭州影视', '杭州青少'],
  湖南: ['湖南经视', '湖南都市', '湖南电视剧', '湖南娱乐', '湖南电影', '湖南爱晚', '金鹰卡通', '金鹰纪实'],
  四川: ['四川影视', '四川文化', '四川新闻', '四川科教', '四川妇女', '四川乡村'],
  成都: ['成都新闻', '成都经济', '成都都市', '成都影视', '成都公共', '成都少儿'],
  山东: ['齐鲁', '山东农科', '山东生活', '山东综艺', '山东影视', '山东体育', '山东少儿', '山东新闻'],
  湖北: ['湖北综合', '湖北经视', '湖北影视', '湖北生活', '湖北教育', '湖北垄上'],
  河南: ['河南都市', '河南民生', '河南法治', '河南电视剧', '河南新闻', '河南梨园', '河南公共'],
  福建: ['福建综合', '福建新闻', '福建电视剧', '福建都市', '福建经视', '福建体育', '福建少儿'],
  辽宁: ['辽宁都市', '辽宁影视', '辽宁体育', '辽宁生活', '辽宁北方', '辽宁教育'],
  陕西: ['陕西新闻', '陕西都市', '陕西银龄', '陕西秦腔', '陕西农林', '陕西体育'],
  安徽: ['安徽经济', '安徽影视', '安徽公共', '安徽综艺', '安徽农业', '安徽科教'],
  河北: ['河北经济', '河北都市', '河北影视', '河北少儿', '河北公共', '河北农民'],
  江西: ['江西都市', '江西经济', '江西影视', '江西公共', '江西少儿', '江西新闻'],
  广西: ['广西综艺', '广西都市', '广西影视', '广西新闻', '广西国际', '广西移动'],
  云南: ['云南都市', '云南娱乐', '云南影视', '云南公共', '云南少儿'],
  黑龙江: ['黑龙江影视', '黑龙江文艺', '黑龙江都市', '黑龙江新闻', '黑龙江农业'],
  吉林: ['吉林都市', '吉林生活', '吉林影视', '吉林乡村', '吉林公共', '吉林综艺'],
  山西: ['山西经济', '山西影视', '山西社会', '山西黄河', '山西文体'],
  贵州: ['贵州公共', '贵州影视', '贵州大众', '贵州生态', '贵州科教'],
};

// 标准化省/市名（去除行政区划后缀）
function normalizeRegionName(raw) {
  if (!raw || typeof raw !== 'string') return '';
  return raw
    .trim()
    .replace(/(维吾尔自治区|回族自治区|壮族自治区|自治区|特别行政区|自治州|省|市|地区|盟)$/g, '')
    .trim();
}

// 英文省/市名兜底映射（部分国际 IP 库可能返回拼音/英文）
const EN_TO_ZH_REGION = {
  beijing: '北京', shanghai: '上海', tianjin: '天津', chongqing: '重庆',
  jiangsu: '江苏', zhejiang: '浙江', guangdong: '广东', sichuan: '四川',
  hunan: '湖南', hubei: '湖北', shandong: '山东', henan: '河南',
  fujian: '福建', anhui: '安徽', hebei: '河北', shaanxi: '陕西',
  shanxi: '山西', liaoning: '辽宁', jilin: '吉林', heilongjiang: '黑龙江',
  jiangxi: '江西', guangxi: '广西', yunnan: '云南', guizhou: '贵州',
  gansu: '甘肃', hainan: '海南', ningxia: '宁夏', qinghai: '青海',
  xinjiang: '新疆', tibet: '西藏', 'inner mongolia': '内蒙古',
  wuxi: '无锡', nanjing: '南京', suzhou: '苏州', hangzhou: '杭州',
  ningbo: '宁波', guangzhou: '广州', shenzhen: '深圳', chengdu: '成都',
  wuhan: '武汉', changsha: '长沙', zhengzhou: '郑州', jinan: '济南',
  qingdao: '青岛', xian: '西安', "xi'an": '西安', shenyang: '沈阳',
  dalian: '大连', hefei: '合肥', fuzhou: '福州', xiamen: '厦门',
  kunming: '昆明', harbin: '哈尔滨', changchun: '长春', nanchang: '南昌',
  nanning: '南宁', guiyang: '贵阳', taiyuan: '太原', shijiazhuang: '石家庄',
};

function mapEnglishRegion(name) {
  if (!name) return '';
  const low = name.toLowerCase().trim();
  return EN_TO_ZH_REGION[low] || normalizeRegionName(name);
}

// 自动根据当前公网 IP 定位省/市（多接口超时降级，仅输出省市名，不打印具体 IP）
async function detectUserLocation() {
  const cliCity = normalizeRegionName(getArg('--city', process.env.TV_CITY || ''));
  const cliProv = normalizeRegionName(getArg('--province', process.env.TV_PROVINCE || ''));
  if (cliCity || cliProv) {
    return { province: cliProv, city: cliCity, source: 'manual' };
  }

  // 接口 1：ipip.net（国内直连快、原生中文）
  try {
    const res = await fetch('https://myip.ipip.net/json', {
      signal: AbortSignal.timeout(3500),
      headers: { 'User-Agent': 'curl/8.0' },
    });
    if (res.ok) {
      const json = await res.json();
      const loc = json?.data?.location;
      if (Array.isArray(loc) && loc[0] === '中国') {
        const province = normalizeRegionName(loc[1] || '');
        const city = normalizeRegionName(loc[2] || '') || province;
        if (province || city) return { province, city, source: 'ipip.net' };
      }
    }
  } catch { /* fallback */ }

  // 接口 2：太平洋网络 IP 库（国内直连）
  try {
    const res = await fetch('https://whois.pconline.com.cn/ipJson.jsp?json=true', {
      signal: AbortSignal.timeout(3500),
    });
    if (res.ok) {
      const buf = await res.arrayBuffer();
      const text = new TextDecoder('gbk').decode(buf);
      const json = JSON.parse(text);
      const province = normalizeRegionName(json.pro || '');
      const city = normalizeRegionName(json.city || '') || province;
      if (province || city) return { province, city, source: 'pconline' };
    }
  } catch { /* fallback */ }

  // 接口 3：ip-api.com（国际/代理环境兜底）
  try {
    const res = await fetch('http://ip-api.com/json/?lang=zh-CN', {
      signal: AbortSignal.timeout(3500),
    });
    if (res.ok) {
      const json = await res.json();
      if (json.status === 'success' && (json.countryCode === 'CN' || json.country === '中国')) {
        const province = mapEnglishRegion(json.regionName || '');
        const city = mapEnglishRegion(json.city || '') || province;
        if (province || city) return { province, city, source: 'ip-api' };
      }
    }
  } catch { /* fallback */ }

  return { province: '', city: '', source: 'unknown' };
}

// 严格聚焦：央视频道 + 全国省级卫视 + 自动匹配的本省/本市本地频道
function createClassifier(geo) {
  const province = geo.province || '';
  const city = geo.city || '';
  const hasGeo = Boolean(city || province);
  const localGroupName = !hasGeo
    ? '热门地面频道'
    : (city && province && city !== province ? `${city}与${province}本地` : `${city || province}本地频道`);

  const cityExtras = REGION_EXTRA_KEYWORDS[city] || [];
  const provExtras = REGION_EXTRA_KEYWORDS[province] || [];

  const weishiList = [
    '湖南卫视', '浙江卫视', '江苏卫视', '东方卫视', '北京卫视', '广东卫视', '深圳卫视',
    '山东卫视', '安徽卫视', '河南卫视', '湖北卫视', '四川卫视', '天津卫视', '重庆卫视',
    '黑龙江卫视', '辽宁卫视', '吉林卫视', '河北卫视', '山西卫视', '陕西卫视', '江西卫视',
    '东南卫视', '厦门卫视', '广西卫视', '云南卫视', '贵州卫视', '甘肃卫视', '宁夏卫视',
    '青海卫视', '西藏卫视', '新疆卫视', '内蒙古卫视', '海南卫视', '三沙卫视', '大湾区卫视',
    '康巴卫视', '安多卫视', '兵团卫视', '海峡卫视', '延边卫视', '农林卫视',
  ];

  function cleanLocalChannelName(raw) {
    return raw
      .replace(/\[.*?\]|\(.*?\)|（.*?）/g, '')
      .replace(/\s*(HD|FHD|4K|高清|超清|标清|IPV6|IPV4|测试|备用)$/gi, '')
      .replace(/\s+/g, '')
      .trim();
  }

  return {
    localGroupName,
    classify(rawName) {
      const n = rawName.trim();
      const up = n.toUpperCase().replace(/\s+/g, '');

      // 1. 央视 CCTV（仅匹配标准 CCTV1~17 / 5+ / 4K / 8K）
      const cctvM = up.match(/^CCTV-?(1[0-7]|5\+|[1-9]|4K|8K)(?!\d)/i);
      if (cctvM) {
        const num = cctvM[1].toUpperCase();
        const orderMap = {
          '1': 1, '2': 2, '3': 3, '4': 4, '5': 5, '5+': 6, '6': 7, '7': 8,
          '8': 9, '9': 10, '10': 11, '11': 12, '12': 13, '13': 14, '14': 15,
          '15': 16, '16': 17, '17': 18, '4K': 19, '8K': 20,
        };
        return { group: '央视频道', normName: `CCTV${num}`, sortKey: orderMap[num] ?? 99 };
      }
      if (/^CGTN/i.test(up)) {
        return { group: '央视频道', normName: cleanLocalChannelName(n) || n, sortKey: 50 };
      }

      // 2. 全国省级卫视
      for (let i = 0; i < weishiList.length; i++) {
        const w = weishiList[i];
        const shortW = w.replace('卫视', '');
        if (n.includes(w) || (n.includes(shortW) && n.includes('卫视'))) {
          return { group: '省级卫视', normName: w, sortKey: 100 + i };
        }
      }

      // 3. 自动匹配当前 IP 所在城市与省份的本地地面频道
      if (hasGeo) {
        const cleaned = cleanLocalChannelName(n);
        if (!cleaned || cleaned.length > 16) return null;

        // 3a. 优先匹配本市频道（含关键词及增强别名）
        if (city && city.length >= 2) {
          if (cleaned.includes(city)) {
            return { group: localGroupName, normName: cleaned, sortKey: 200 };
          }
          for (let i = 0; i < cityExtras.length; i++) {
            if (cleaned.toUpperCase().includes(cityExtras[i].toUpperCase())) {
              return { group: localGroupName, normName: cleaned, sortKey: 210 + i };
            }
          }
        }

        // 3b. 其次匹配本省非卫视地面频道（含省份名及增强别名）
        if (province && province.length >= 2) {
          if (cleaned.includes(province)) {
            return { group: localGroupName, normName: cleaned, sortKey: 250 };
          }
          for (let i = 0; i < provExtras.length; i++) {
            if (cleaned.toUpperCase().includes(provExtras[i].toUpperCase())) {
              return { group: localGroupName, normName: cleaned, sortKey: 260 + i };
            }
          }
        }
      }

      return null;
    },
  };
}

function parseM3U(text, sourceTag, classify) {
  const lines = text.split(/\r?\n/);
  const entries = [];
  let pendingInfo = null;
  for (const raw of lines) {
    const line = raw.trim();
    if (!line) continue;
    if (line.startsWith('#EXTINF:')) {
      pendingInfo = line;
    } else if (!line.startsWith('#') && /^https?:\/\//i.test(line)) {
      if (pendingInfo) {
        const commaIdx = pendingInfo.lastIndexOf(',');
        const name = commaIdx >= 0 ? pendingInfo.slice(commaIdx + 1).trim() : '';
        const cls = classify(name);
        if (cls) {
          entries.push({ ...cls, rawName: name, url: line, sourceTag });
        }
        pendingInfo = null;
      }
    } else if (!line.startsWith('#') && line.includes(',http')) {
      const idx = line.indexOf(',http');
      const name = line.slice(0, idx).trim();
      const url = line.slice(idx + 1).split('#')[0].trim();
      const cls = classify(name);
      if (cls && /^https?:\/\//i.test(url)) {
        entries.push({ ...cls, rawName: name, url, sourceTag });
      }
    }
  }
  return entries;
}

async function fetchWithTimeout(url, timeoutMs) {
  const ac = new AbortController();
  const timer = setTimeout(() => ac.abort(), timeoutMs);
  try {
    const res = await fetch(url, {
      method: 'GET',
      signal: ac.signal,
      redirect: 'follow',
      headers: { 'User-Agent': 'Mytv.Android/3.0 (Linux; Android TV)' },
    });
    return { res, timer };
  } catch (err) {
    clearTimeout(timer);
    throw err;
  }
}

const LITERAL_IPV6_RE = /^https?:\/\/\[/i;

function isIpv6LiteralUrl(url) {
  return LITERAL_IPV6_RE.test(url);
}

const hostV6Cache = new Map();
async function isIpv6Url(url) {
  if (isIpv6LiteralUrl(url)) return true;
  let host = '';
  try {
    host = new URL(url).hostname;
  } catch {
    return false;
  }
  if (!host || /^\d{1,3}(\.\d{1,3}){3}$/.test(host)) return false;
  if (host.includes(':')) return true;
  if (hostV6Cache.has(host)) return hostV6Cache.get(host);
  let hasAaaa = false;
  try {
    const addrs = await dns.resolve6(host);
    hasAaaa = Array.isArray(addrs) && addrs.length > 0;
  } catch {
    hasAaaa = false;
  }
  hostV6Cache.set(host, hasAaaa);
  return hasAaaa;
}

// 深度检测：不仅是 m3u8 200，还会真正拉取首个分片(.ts/子m3u8)确认能吐出真实视频流
async function deepProbe(entry, hasIpv6) {
  const start = Date.now();
  try {
    const { res, timer } = await fetchWithTimeout(entry.url, 2500);
    if (!res.ok) { clearTimeout(timer); return null; }
    const ct = (res.headers.get('content-type') || '').toLowerCase();
    if (ct.includes('text/html')) { clearTimeout(timer); return null; }

    let isV6 = isIpv6LiteralUrl(res.url || entry.url);
    if (ct.includes('mpegurl') || entry.url.toLowerCase().includes('.m3u8')) {
      const text = await res.text();
      clearTimeout(timer);
      if (!text.includes('#EXTM3U')) return null;

      const segLine = text.split(/\r?\n/).map((s) => s.trim()).find((s) => s && !s.startsWith('#'));
      if (!segLine) return null;
      let segUrl;
      try { segUrl = new URL(segLine, res.url).toString(); } catch { return null; }
      if (!hasIpv6 && isIpv6LiteralUrl(segUrl)) return null;

      const { res: segRes, timer: segTimer } = await fetchWithTimeout(segUrl, 2000);
      if (!segRes.ok) { clearTimeout(segTimer); return null; }
      if (!isV6 && isIpv6LiteralUrl(segRes.url || segUrl)) isV6 = true;
      const reader = segRes.body?.getReader();
      let gotBytes = 0;
      if (reader) {
        const { value } = await reader.read();
        if (value) gotBytes = value.length;
        try { await reader.cancel(); } catch {}
      }
      clearTimeout(segTimer);
      if (gotBytes < 16) return null;
      if (hasIpv6 && !isV6) {
        isV6 = await isIpv6Url(entry.url);
      }
      return { ...entry, ms: Date.now() - start, isIpv6 };
    } else {
      const reader = res.body?.getReader();
      let gotBytes = 0;
      if (reader) {
        while (gotBytes < 4096) {
          const { value, done } = await reader.read();
          if (done || !value) break;
          gotBytes += value.length;
        }
        try { await reader.cancel(); } catch {}
      }
      clearTimeout(timer);
      if (gotBytes < 1024) return null;
      if (hasIpv6 && !isV6) {
        isV6 = await isIpv6Url(entry.url);
      }
      return { ...entry, ms: Date.now() - start, isIpv6 };
    }
  } catch {
    return null;
  }
}

async function runPool(items, concurrency, fn) {
  const results = [];
  let idx = 0;
  async function worker() {
    while (idx < items.length) {
      const i = idx++;
      const r = await fn(items[i]);
      if (r) results.push(r);
    }
  }
  await Promise.all(Array.from({ length: concurrency }, worker));
  return results;
}

async function main() {
  // 1. 检测本地 IPv6 能力
  let hasIpv6 = false;
  const nets = os.networkInterfaces();
  for (const ifaces of Object.values(nets)) {
    for (const ni of ifaces || []) {
      if (ni.family === 'IPv6' && !ni.internal && /^[23]/i.test(ni.address)) {
        hasIpv6 = true;
      }
    }
  }

  // 2. 自动定位当前宽带所在省市（不打印具体 IP）
  const geo = await detectUserLocation();
  const { localGroupName, classify } = createClassifier(geo);
  console.log(`LOCAL_IPV6_DETECTED=${hasIpv6}`);
  console.log(`AUTO_REGION_DETECTED: province=${geo.province || '未知'}, city=${geo.city || '未知'} (source=${geo.source}, group="${localGroupName}")`);

  const maxPerChannel = Math.max(1, parseInt(getArg('--max-per-channel', '3'), 10) || 3);

  // 3. 并发拉取公开源并按「央视 + 省级卫视 + 自动本地台」筛选（8 秒超时）
  // 无公网 IPv6 时自动跳过 IPv6 专属源与字面 IPv6 地址
  const activeSources = SOURCES.filter((s) => hasIpv6 || !/-v6$/i.test(s.tag));
  const seenUrl = new Set();
  const candidates = [];

  const fetchResults = await Promise.allSettled(
    activeSources.map(async (src) => {
      const res = await fetch(src.url, { signal: AbortSignal.timeout(8000) });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const txt = await res.text();
      return { src, txt };
    })
  );

  for (let i = 0; i < fetchResults.length; i++) {
    const r = fetchResults[i];
    const src = activeSources[i];
    if (r.status !== 'fulfilled') {
      console.log(`FETCH_ERR ${src.tag}: ${r.reason?.message || 'failed'}`);
      continue;
    }
    const parsed = parseM3U(r.value.txt, src.tag, classify);
    let added = 0;
    for (const e of parsed) {
      if (!hasIpv6 && isIpv6LiteralUrl(e.url)) continue;
      if (!seenUrl.has(e.url)) {
        seenUrl.add(e.url);
        candidates.push(e);
        added++;
      }
    }
    console.log(`FETCH_OK ${src.tag}: matched=${parsed.length}, added=${added}`);
  }

  // 每频道最多保留前 24 条候选（若开启 IPv6，优先让 IPv6 候选入池），100 并发确保 20~40 秒内测完
  if (hasIpv6) {
    candidates.sort((a, b) => (isIpv6LiteralUrl(b.url) ? 1 : 0) - (isIpv6LiteralUrl(a.url) ? 1 : 0));
  }
  const perNameCap = new Map();
  const capped = [];
  for (const c of candidates) {
    const cnt = perNameCap.get(c.normName) || 0;
    if (cnt < 24) {
      perNameCap.set(c.normName, cnt + 1);
      capped.push(c);
    }
  }
  console.log(`TOTAL_CANDIDATES=${capped.length} (from ${candidates.length}, probing with 100x concurrency, ipv6First=${hasIpv6}, maxPerChannel=${maxPerChannel})...`);
  const alive = await runPool(capped, 100, (entry) => deepProbe(entry, hasIpv6));
  console.log(`DEEP_VERIFIED_ALIVE=${alive.length}`);

  // 4. 按频道分组：同时保留 IPv4 与 IPv6，有公网 IPv6 时「IPv6 线路优先 → 再按实测延迟」，每台保留最快 maxPerChannel 条
  const byName = new Map();
  for (const ch of alive) {
    if (!byName.has(ch.normName)) byName.set(ch.normName, []);
    byName.get(ch.normName).push(ch);
  }

  const finalEntries = [];
  let totalV6Links = 0;
  for (const [, list] of byName.entries()) {
    list.sort((a, b) => {
      if (hasIpv6) {
        const v6Diff = (b.isIpv6 ? 1 : 0) - (a.isIpv6 ? 1 : 0);
        if (v6Diff !== 0) return v6Diff;
      }
      return a.ms - b.ms;
    });
    const picked = new Set();
    let kept = 0;
    for (const item of list) {
      if (picked.has(item.url)) continue;
      picked.add(item.url);
      finalEntries.push(item);
      if (item.isIpv6) totalV6Links++;
      kept++;
      if (kept >= maxPerChannel) break;
    }
  }

  finalEntries.sort((a, b) => {
    if (a.sortKey !== b.sortKey) return a.sortKey - b.sortKey;
    if (a.normName !== b.normName) return a.normName.localeCompare(b.normName, 'zh-CN');
    if (hasIpv6) {
      const v6Diff = (b.isIpv6 ? 1 : 0) - (a.isIpv6 ? 1 : 0);
      if (v6Diff !== 0) return v6Diff;
    }
    return a.ms - b.ms;
  });

  const outLines = ['#EXTM3U x-tvg-url="https://live.fanmingming.cn/e.xml"'];
  for (const ch of finalEntries) {
    const logoName = ch.normName.replace(/[^A-Za-z0-9\u4e00-\u9fa5+]/g, '');
    const logo = `https://live.fanmingming.cn/tv/${encodeURIComponent(logoName)}.png`;
    outLines.push(`#EXTINF:-1 tvg-name="${ch.normName}" tvg-logo="${logo}" group-title="${ch.group}",${ch.normName}`);
    outLines.push(ch.url);
  }

  fs.mkdirSync(path.dirname(OUT_FILE), { recursive: true });
  fs.writeFileSync(OUT_FILE, outLines.join('\n') + '\n', 'utf8');

  const uniqueChannels = [...byName.keys()];
  const cctvCount = [...byName.values()].filter((v) => v[0].group === '央视频道').length;
  const wsCount = [...byName.values()].filter((v) => v[0].group === '省级卫视').length;
  const localCount = [...byName.values()].filter((v) => v[0].group === localGroupName).length;

  console.log(`FINAL_SUMMARY: unique_channels=${uniqueChannels.length}, total_links=${finalEntries.length}, ipv6_links=${totalV6Links} (央视=${cctvCount}, 卫视=${wsCount}, ${localGroupName}=${localCount})`);
  console.log('SAMPLE_FASTEST_10:');
  for (const ch of finalEntries.slice(0, 10)) {
    console.log(`  [${ch.isIpv6 ? 'IPv6' : 'IPv4'} ${ch.ms}ms] [${ch.group}] ${ch.normName} (${ch.sourceTag})`);
  }
}

main();
