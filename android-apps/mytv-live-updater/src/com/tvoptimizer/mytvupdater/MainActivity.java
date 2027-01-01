package com.tvoptimizer.mytvupdater;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Proxy;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Universal non-root Live TV playlist updater (Android 5.0+, API 21+).
 * - Pre-audited 3-ISP (Mobile/Unicom/Telecom) source list with zero/low VOD contamination.
 * - Curated extension groups: 影视轮播 (iptv-org/zho) & 海外英语 (Free-TV / iptv-org/zho).
 * - Multi-layer pure-live filtering: blocks MP4/VOD, expired RTS tokens, #EXT-X-ENDLIST/VOD,
 *   stale #EXT-X-PROGRAM-DATE-TIME zombie playlists, disguised ftyp MP4, and frozen HLS loops.
 * - Adaptive two-phase low-concurrency probing (avoids starving old 1GB RAM / 2.4GHz TVs).
 * - Round-robin dual-stack interleaving + relaxed rescue pass to retain CCTV/卫视/local channels.
 * - Keeps at most 2 best live sources per channel (IPv6 primary + IPv4 cross-stack backup).
 * - Auto-detects user province/city via public IP (optional override: /sdcard/tvbox/region.txt).
 * - Auto-wakes and syncs MYTV (:10591) & HTV (:10381), writes /sdcard/tvbox/live.m3u.
 */
public class MainActivity extends Activity {
    private static final int REQ_STORAGE = 1001;
    private static final String MYTV_PKG = "com.github.mytv.android";
    private static final String HTV_PKG = "com.htwmedia.htv";
    private static final String TVBOX_PKG = "com.github.tvbox.osc.jun";
    private static final String MYTV_API = "http://127.0.0.1:10591/api/configs";
    private static final String HTV_API_BASE = "http://127.0.0.1:10381";
    private static final int LOCAL_HTTP_PORT = 18888;
    private static final String LOCAL_M3U_URL = "http://127.0.0.1:" + LOCAL_HTTP_PORT + "/live.m3u";
    private static final String EPG_URL = "https://live.fanmingming.cn/e.xml";
    private static final String LOGO_PROVIDER = "https://live.fanmingming.cn/tv/{name|uppercase}.png";

    private static final String GROUP_CCTV = "央视";
    private static final String GROUP_WEISHI = "卫视";
    private static final String GROUP_MOVIE = "影视轮播";
    private static final String GROUP_INTL = "海外英语";

    private static final int MAX_PER_CHANNEL = 2;
    private static final int MAX_V6_CANDIDATES_PER_CHANNEL = 5;
    private static final int MAX_V4_CANDIDATES_PER_CHANNEL = 6;
    private static final int MAX_LOCAL_V6_CANDIDATES = 5;
    private static final int MAX_LOCAL_V4_CANDIDATES = 8;
    private static final int MAX_EXT_CANDIDATES_PER_CHANNEL = 2;
    private static final int MAX_EXT_TOTAL_PER_GROUP = 20;
    private static final int MAX_SINGLE_STACK_CANDIDATES = 10;

    private static final int STAGE_B_V6_PER_CHANNEL = 3;
    private static final int STAGE_B_V4_PER_CHANNEL = 3;
    private static final int STAGE_B_SINGLE_PER_CHANNEL = 5;

    private static final long MAX_PDT_SKEW_MS = 20L * 60L * 1000L;
    private static final long MAX_RTS_AGE_SEC = 180L * 24L * 3600L;
    private static final long MAX_STATIC_VOD_BYTES = 50L * 1024L * 1024L;
    private static final int MAX_HLS_SEGMENTS_IN_LIVE = 25;
    private static final int MAX_PREFER_BANDWIDTH = 6500000;

    // {tag, url, ipv6Only, extOnly}
    // Pre-audited 18 sources: 16 core 3-ISP live sources + 2 extOnly curated movie/English sources.
    private static final Object[][] SOURCES = new Object[][]{
            {"cicivi-jsyd", "https://raw.githubusercontent.com/cicivi/jsyd-iptv/main/m3u/iptv.m3u8", false, false},
            {"0x1301FDF-v6", "https://raw.githubusercontent.com/0x1301FDF/iptv/main/iptv-v6.m3u8", true, false},
            {"Guovin-v6", "https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/ipv6/result.m3u", true, false},
            {"Guovin-v4", "https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/ipv4/result.m3u", false, false},
            {"BurningC4-v4", "https://raw.githubusercontent.com/BurningC4/Chinese-IPTV/master/TV-IPV4.m3u", false, false},
            {"fmm-ipv6", "https://raw.githubusercontent.com/fanmingming/live/main/tv/m3u/ipv6.m3u", true, false},
            {"cainiao-JSLT", "https://raw.githubusercontent.com/cainiaoxiaoyuan/JSLT_iptv/main/JSLT.m3u8", false, false},
            {"qiuhao-AHCU", "https://raw.githubusercontent.com/qiuhaotc/AnHuiLianTongIPTV/main/%E5%AE%89%E5%BE%BD%E8%81%94%E9%80%9AIPTV.m3u8", false, false},
            {"aefa6-ZJ", "https://raw.githubusercontent.com/aefa6/IPTV/main/tv.m3u", false, false},
            {"qwert-CU", "https://raw.githubusercontent.com/qwerttvv/Beijing-IPTV/master/IPTV-Unicom.m3u", false, false},
            {"qwert-CM", "https://raw.githubusercontent.com/qwerttvv/Beijing-IPTV/master/IPTV-Mobile.m3u", false, false},
            {"freetv-ci", "https://freetv.us.ci/live.m3u", false, false},
            {"epg-pw-cn", "https://epg.pw/test_channels.m3u", false, false},
            {"yyyr-all", "https://raw.githubusercontent.com/yyyr-otz/iptv-api/master/output/result.m3u", false, false},
            {"yyyr-v6", "https://raw.githubusercontent.com/yyyr-otz/iptv-api/master/output/ipv6/result.m3u", true, false},
            {"4yt1k-all", "https://raw.githubusercontent.com/4yt1k/m3u-autoupdate/master/output/result.m3u", false, false},
            {"iptv-org-zho", "https://iptv-org.github.io/iptv/languages/zho.m3u", false, true},
            {"Free-TV-ext", "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8", false, true},
    };

    private static final String[] MOVIE_KEYWORDS = new String[]{
            "CHC ACTION", "CHC HOME", "CHC FAMILY", "CHC动作", "CHC家庭", "CHC影迷",
            "CELESTIAL", "CCTV-STORM", "CCTV-THE FIRST", "风云剧场", "第一剧场", "怀旧剧场",
            "EBC MOVIE", "EBC FOREIGN", "东森电影", "东森洋片", "纬来电影", "CINEMAX", "HBO"
    };

    private static final String[] INTL_EN_KEYWORDS = new String[]{
            "NHK WORLD", "FRANCE 24", "AL JAZEERA", "BLOOMBERG", "BBC NEWS",
            "SKY NEWS", "EURONEWS", "DW ENGLISH", "DW (", "TRT WORLD", "WION",
            "ARIRANG", "CNA ", "CNN INTERNATIONAL", "NBC NEWS", "CBS NEWS", "ABC NEWS",
            "CGTN GLOBAL BIZ", "CGTN DOCUMENTARY"
    };

    private static final String[] VOD_EXT_BLACKLIST = new String[]{
            ".mp4", ".mkv", ".avi", ".mov", ".wmv", ".webm", ".rmvb", ".m4v", ".3gp",
            ".mp3", ".aac", ".m4a", ".wav", ".flac", ".jpg", ".jpeg", ".png", ".gif",
            ".webp", ".html", ".htm", ".zip", ".apk"
    };

    private static final String[] VOD_PATH_BLACKLIST = new String[]{
            "/upic/", "kwimgs.com", "douyin.com", "tiktok.com", "kuaishou.com",
            "bilibili.com/video", "/vod/", "/replay/", "/playback/", "playseek=",
            "starttime=", "endtime=", "backtime=", "type=vod", "record="
    };

    private static final String[] WEISHI_LIST = new String[]{
            "湖南卫视", "浙江卫视", "江苏卫视", "东方卫视", "北京卫视", "广东卫视", "深圳卫视",
            "山东卫视", "安徽卫视", "河南卫视", "湖北卫视", "四川卫视", "天津卫视", "重庆卫视",
            "黑龙江卫视", "辽宁卫视", "吉林卫视", "河北卫视", "山西卫视", "陕西卫视", "江西卫视",
            "东南卫视", "厦门卫视", "广西卫视", "云南卫视", "贵州卫视", "甘肃卫视", "宁夏卫视",
            "青海卫视", "西藏卫视", "新疆卫视", "内蒙古卫视", "海南卫视", "三沙卫视", "大湾区卫视",
            "康巴卫视", "安多卫视", "兵团卫视", "海峡卫视", "延边卫视", "农林卫视",
    };

    private static final Map<String, String[]> REGION_EXTRA_KEYWORDS = new HashMap<>();
    static {
        REGION_EXTRA_KEYWORDS.put("北京", new String[]{"BRTV", "BTV", "北京新闻", "北京文艺", "北京科教", "北京影视", "北京财经", "北京体育", "北京生活", "北京纪实", "卡酷"});
        REGION_EXTRA_KEYWORDS.put("上海", new String[]{"上海新闻", "上海都市", "五星体育", "东方影视", "第一财经", "纪实人文", "哈哈炫动", "七彩戏剧", "上海教育"});
        REGION_EXTRA_KEYWORDS.put("天津", new String[]{"天津新闻", "天津文艺", "天津影视", "天津都市", "天津体育", "天津科教", "天津少儿"});
        REGION_EXTRA_KEYWORDS.put("重庆", new String[]{"重庆新闻", "重庆影视", "重庆都市", "重庆科教", "重庆文体", "重庆少儿", "重庆汽摩"});
        REGION_EXTRA_KEYWORDS.put("广东", new String[]{"珠江", "广东新闻", "广东体育", "广东民生", "广东影视", "广东少儿", "嘉佳卡通", "大湾区"});
        REGION_EXTRA_KEYWORDS.put("广州", new String[]{"广州综合", "广州新闻", "广州影视", "广州竞赛", "广州南国"});
        REGION_EXTRA_KEYWORDS.put("深圳", new String[]{"深圳都市", "深圳财经", "深圳公共", "深圳电视剧", "深圳少儿", "深圳移动"});
        REGION_EXTRA_KEYWORDS.put("江苏", new String[]{"江苏城市", "江苏综艺", "江苏影视", "江苏新闻", "江苏公共", "江苏体育", "江苏国际", "优漫卡通"});
        REGION_EXTRA_KEYWORDS.put("浙江", new String[]{"钱江", "浙江经视", "浙江教科", "浙江民生", "浙江新闻", "浙江少儿", "之江纪录"});
        REGION_EXTRA_KEYWORDS.put("杭州", new String[]{"杭州综合", "杭州明珠", "杭州生活", "杭州影视", "杭州青少"});
        REGION_EXTRA_KEYWORDS.put("湖南", new String[]{"湖南经视", "湖南都市", "湖南电视剧", "湖南娱乐", "湖南电影", "湖南爱晚", "金鹰卡通", "金鹰纪实"});
        REGION_EXTRA_KEYWORDS.put("四川", new String[]{"四川影视", "四川文化", "四川新闻", "四川科教", "四川妇女", "四川乡村"});
        REGION_EXTRA_KEYWORDS.put("成都", new String[]{"成都新闻", "成都经济", "成都都市", "成都影视", "成都公共", "成都少儿"});
        REGION_EXTRA_KEYWORDS.put("山东", new String[]{"齐鲁", "山东农科", "山东生活", "山东综艺", "山东影视", "山东体育", "山东少儿", "山东新闻"});
        REGION_EXTRA_KEYWORDS.put("湖北", new String[]{"湖北综合", "湖北经视", "湖北影视", "湖北生活", "湖北教育", "湖北垄上"});
        REGION_EXTRA_KEYWORDS.put("河南", new String[]{"河南都市", "河南民生", "河南法治", "河南电视剧", "河南新闻", "河南梨园", "河南公共"});
        REGION_EXTRA_KEYWORDS.put("福建", new String[]{"福建综合", "福建新闻", "福建电视剧", "福建都市", "福建经视", "福建体育", "福建少儿"});
        REGION_EXTRA_KEYWORDS.put("辽宁", new String[]{"辽宁都市", "辽宁影视", "辽宁体育", "辽宁生活", "辽宁北方", "辽宁教育"});
        REGION_EXTRA_KEYWORDS.put("陕西", new String[]{"陕西新闻", "陕西都市", "陕西银龄", "陕西秦腔", "陕西农林", "陕西体育"});
        REGION_EXTRA_KEYWORDS.put("安徽", new String[]{"安徽经济", "安徽影视", "安徽公共", "安徽综艺", "安徽农业", "安徽科教"});
        REGION_EXTRA_KEYWORDS.put("河北", new String[]{"河北经济", "河北都市", "河北影视", "河北少儿", "河北公共", "河北农民"});
        REGION_EXTRA_KEYWORDS.put("江西", new String[]{"江西都市", "江西经济", "江西影视", "江西公共", "江西少儿", "江西新闻"});
        REGION_EXTRA_KEYWORDS.put("广西", new String[]{"广西综艺", "广西都市", "广西影视", "广西新闻", "广西国际", "广西移动"});
        REGION_EXTRA_KEYWORDS.put("云南", new String[]{"云南都市", "云南娱乐", "云南影视", "云南公共", "云南少儿"});
        REGION_EXTRA_KEYWORDS.put("黑龙江", new String[]{"黑龙江影视", "黑龙江文艺", "黑龙江都市", "黑龙江新闻", "黑龙江农业"});
        REGION_EXTRA_KEYWORDS.put("吉林", new String[]{"吉林都市", "吉林生活", "吉林影视", "吉林乡村", "吉林公共", "吉林综艺"});
        REGION_EXTRA_KEYWORDS.put("山西", new String[]{"山西经济", "山西影视", "山西社会", "山西黄河", "山西文体"});
        REGION_EXTRA_KEYWORDS.put("贵州", new String[]{"贵州公共", "贵州影视", "贵州大众", "贵州生态", "贵州科教"});
    }

    private static final Map<String, String> EN_TO_ZH_REGION = new HashMap<>();
    static {
        EN_TO_ZH_REGION.put("beijing", "北京"); EN_TO_ZH_REGION.put("shanghai", "上海");
        EN_TO_ZH_REGION.put("tianjin", "天津"); EN_TO_ZH_REGION.put("chongqing", "重庆");
        EN_TO_ZH_REGION.put("jiangsu", "江苏"); EN_TO_ZH_REGION.put("zhejiang", "浙江");
        EN_TO_ZH_REGION.put("guangdong", "广东"); EN_TO_ZH_REGION.put("sichuan", "四川");
        EN_TO_ZH_REGION.put("hunan", "湖南"); EN_TO_ZH_REGION.put("hubei", "湖北");
        EN_TO_ZH_REGION.put("shandong", "山东"); EN_TO_ZH_REGION.put("henan", "河南");
        EN_TO_ZH_REGION.put("fujian", "福建"); EN_TO_ZH_REGION.put("anhui", "安徽");
        EN_TO_ZH_REGION.put("hebei", "河北"); EN_TO_ZH_REGION.put("shaanxi", "陕西");
        EN_TO_ZH_REGION.put("shanxi", "山西"); EN_TO_ZH_REGION.put("liaoning", "辽宁");
        EN_TO_ZH_REGION.put("jilin", "吉林"); EN_TO_ZH_REGION.put("heilongjiang", "黑龙江");
        EN_TO_ZH_REGION.put("jiangxi", "江西"); EN_TO_ZH_REGION.put("guangxi", "广西");
        EN_TO_ZH_REGION.put("yunnan", "云南"); EN_TO_ZH_REGION.put("guizhou", "贵州");
        EN_TO_ZH_REGION.put("gansu", "甘肃"); EN_TO_ZH_REGION.put("hainan", "海南");
        EN_TO_ZH_REGION.put("ningxia", "宁夏"); EN_TO_ZH_REGION.put("qinghai", "青海");
        EN_TO_ZH_REGION.put("xinjiang", "新疆"); EN_TO_ZH_REGION.put("tibet", "西藏");
        EN_TO_ZH_REGION.put("inner mongolia", "内蒙古");
        EN_TO_ZH_REGION.put("wuxi", "无锡"); EN_TO_ZH_REGION.put("nanjing", "南京");
        EN_TO_ZH_REGION.put("suzhou", "苏州"); EN_TO_ZH_REGION.put("hangzhou", "杭州");
        EN_TO_ZH_REGION.put("ningbo", "宁波"); EN_TO_ZH_REGION.put("guangzhou", "广州");
        EN_TO_ZH_REGION.put("shenzhen", "深圳"); EN_TO_ZH_REGION.put("chengdu", "成都");
        EN_TO_ZH_REGION.put("wuhan", "武汉"); EN_TO_ZH_REGION.put("changsha", "长沙");
        EN_TO_ZH_REGION.put("zhengzhou", "郑州"); EN_TO_ZH_REGION.put("jinan", "济南");
        EN_TO_ZH_REGION.put("qingdao", "青岛"); EN_TO_ZH_REGION.put("xian", "西安");
        EN_TO_ZH_REGION.put("xi'an", "西安"); EN_TO_ZH_REGION.put("shenyang", "沈阳");
        EN_TO_ZH_REGION.put("dalian", "大连"); EN_TO_ZH_REGION.put("hefei", "合肥");
        EN_TO_ZH_REGION.put("fuzhou", "福州"); EN_TO_ZH_REGION.put("xiamen", "厦门");
        EN_TO_ZH_REGION.put("kunming", "昆明"); EN_TO_ZH_REGION.put("harbin", "哈尔滨");
        EN_TO_ZH_REGION.put("changchun", "长春"); EN_TO_ZH_REGION.put("nanchang", "南昌");
        EN_TO_ZH_REGION.put("nanning", "南宁"); EN_TO_ZH_REGION.put("guiyang", "贵阳");
        EN_TO_ZH_REGION.put("taiyuan", "太原"); EN_TO_ZH_REGION.put("shijiazhuang", "石家庄");
    }

    private static final Pattern REGION_SUFFIX = Pattern.compile("(维吾尔自治区|回族自治区|壮族自治区|自治区|特别行政区|自治州|省|市|地区|盟)$");
    private static final Pattern CCTV_PATTERN = Pattern.compile("^CCTV-?(1[0-7]|5\\+|[1-9]|4K|8K)(?!\\d)", Pattern.CASE_INSENSITIVE);
    private static final Pattern BRACKET_PATTERN = Pattern.compile("\\[.*?\\]|\\(.*?\\)|（.*?）");
    private static final Pattern SUFFIX_PATTERN = Pattern.compile("\\s*(HD|FHD|4K|高清|超清|标清|IPV6|IPV4|测试|备用)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern LITERAL_IPV6 = Pattern.compile("^https?://\\[", Pattern.CASE_INSENSITIVE);
    private static final Pattern LOGO_STRIP = Pattern.compile("[^A-Za-z0-9\\u4e00-\\u9fa5+]");
    private static final Pattern RTS_PATTERN = Pattern.compile("[?&]RTS=(\\d{10})(?:&|$)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PDT_PATTERN = Pattern.compile(
            "#EXT-X-PROGRAM-DATE-TIME:\\s*(\\d{4})-(\\d{2})-(\\d{2})T(\\d{2}):(\\d{2}):(\\d{2})(?:\\.\\d+)?(Z|[+-]\\d{2}:?\\d{2})?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MEDIA_SEQ_PATTERN = Pattern.compile("#EXT-X-MEDIA-SEQUENCE:\\s*(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern TARGET_DUR_PATTERN = Pattern.compile("#EXT-X-TARGETDURATION:\\s*(\\d+(?:\\.\\d+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern BANDWIDTH_PATTERN = Pattern.compile("BANDWIDTH=(\\d+)", Pattern.CASE_INSENSITIVE);

    private static final Map<String, Integer> CCTV_ORDER = new HashMap<>();
    static {
        CCTV_ORDER.put("1", 1); CCTV_ORDER.put("2", 2); CCTV_ORDER.put("3", 3); CCTV_ORDER.put("4", 4);
        CCTV_ORDER.put("5", 5); CCTV_ORDER.put("5+", 6); CCTV_ORDER.put("6", 7); CCTV_ORDER.put("7", 8);
        CCTV_ORDER.put("8", 9); CCTV_ORDER.put("9", 10); CCTV_ORDER.put("10", 11); CCTV_ORDER.put("11", 12);
        CCTV_ORDER.put("12", 13); CCTV_ORDER.put("13", 14); CCTV_ORDER.put("14", 15); CCTV_ORDER.put("15", 16);
        CCTV_ORDER.put("16", 17); CCTV_ORDER.put("17", 18); CCTV_ORDER.put("4K", 19); CCTV_ORDER.put("8K", 20);
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView titleText;
    private TextView subtitleText;
    private TextView statusText;
    private TextView countText;
    private TextView logText;
    private ScrollView logScroll;
    private ProgressBar progressBar;
    private Button openHtvBtn;
    private Button openMytvBtn;
    private Button retryBtn;
    private Button closeBtn;

    private volatile boolean running = false;
    private volatile boolean cancelled = false;
    private volatile ServerSocket localHttpServer = null;
    private volatile byte[] latestM3uBytes = null;
    private final StringBuilder logBuf = new StringBuilder();
    private SSLSocketFactory trustAllSsl;
    private HostnameVerifier trustAllHost;

    private static class DeviceProfile {
        final long totalRamMb;
        final int sdk;
        final boolean lowSpec;
        final int stageAThreads;
        final int stageBThreads;
        final int stageATimeoutMs;
        final int stageBConnTimeoutMs;
        final int stageBReadTimeoutMs;
        final int segSampleBytes;

        DeviceProfile(long totalRamMb, int sdk) {
            this.totalRamMb = totalRamMb;
            this.sdk = sdk;
            this.lowSpec = (totalRamMb > 0 && totalRamMb <= 1536) || sdk <= 25;
            if (lowSpec) {
                this.stageAThreads = 12;
                this.stageBThreads = 2;
                this.stageATimeoutMs = 2800;
                this.stageBConnTimeoutMs = 3500;
                this.stageBReadTimeoutMs = 4500;
                this.segSampleBytes = 65536;
            } else {
                this.stageAThreads = 16;
                this.stageBThreads = 4;
                this.stageATimeoutMs = 3000;
                this.stageBConnTimeoutMs = 3000;
                this.stageBReadTimeoutMs = 4000;
                this.segSampleBytes = 98304;
            }
        }
    }

    private static class GeoInfo {
        final String province;
        final String city;
        final String groupName;
        final String source;
        final String[] cityExtras;
        final String[] provExtras;

        GeoInfo(String province, String city, String source) {
            this.province = province == null ? "" : province;
            this.city = city == null ? "" : city;
            this.source = source;
            if (this.province.isEmpty() && this.city.isEmpty()) {
                this.groupName = "热门地面频道";
            } else if (!this.city.isEmpty() && !this.province.isEmpty() && !this.city.equals(this.province)) {
                this.groupName = this.city + "与" + this.province + "本地";
            } else {
                this.groupName = (this.city.isEmpty() ? this.province : this.city) + "本地频道";
            }
            this.cityExtras = REGION_EXTRA_KEYWORDS.get(this.city);
            this.provExtras = REGION_EXTRA_KEYWORDS.get(this.province);
        }
    }

    private static class Entry {
        final String group;
        final String normName;
        final int sortKey;
        final String url;
        final String sourceTag;
        boolean isIpv6Literal;
        long stageAMs;
        boolean isHls;
        String finalPlaylistUrl;
        String firstSegUrl;
        String lastSegLine;
        long mediaSeq = -1;
        int targetDurationSec = 6;
        boolean pdtFresh = false;
        long stageAFetchTimeMs;
        long stageBMs;
        long scoreMs;
        long bytesPerSec;

        Entry(String group, String normName, int sortKey, String url, String sourceTag) {
            this.group = group;
            this.normName = normName;
            this.sortKey = sortKey;
            this.url = url;
            this.sourceTag = sourceTag;
            this.isIpv6Literal = LITERAL_IPV6.matcher(url).find();
        }
    }

    private static class ProbeStats {
        final AtomicInteger preDroppedVod = new AtomicInteger(0);
        final AtomicInteger preDroppedExpiredRts = new AtomicInteger(0);
        final AtomicInteger preDroppedInvalid = new AtomicInteger(0);
        final AtomicInteger stageADroppedDead = new AtomicInteger(0);
        final AtomicInteger stageADroppedVod = new AtomicInteger(0);
        final AtomicInteger stageADroppedZombiePdt = new AtomicInteger(0);
        final AtomicInteger stageBDroppedSeg = new AtomicInteger(0);
        final AtomicInteger stageBDroppedMp4 = new AtomicInteger(0);
        final AtomicInteger stageBDroppedFrozen = new AtomicInteger(0);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        initTrustAllSsl();
        buildUi();
        if (ensureStoragePermission()) {
            startUpdate();
        }
    }

    private boolean ensureStoragePermission() {
        if (Build.VERSION.SDK_INT >= 23) {
            int r = checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE);
            int w = checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            if (r != PackageManager.PERMISSION_GRANTED || w != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                }, REQ_STORAGE);
                return false;
            }
        }
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE) {
            boolean granted = grantResults.length > 0;
            for (int g : grantResults) {
                if (g != PackageManager.PERMISSION_GRANTED) {
                    granted = false;
                    break;
                }
            }
            if (granted) {
                startUpdate();
            } else {
                appendLog("[!] 未授予存储权限，将仅通过本机接口与内存服务输出");
                startUpdate();
            }
        }
    }

    @Override
    protected void onDestroy() {
        cancelled = true;
        stopLocalHttpServer();
        super.onDestroy();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            cancelled = true;
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private DeviceProfile detectDeviceProfile() {
        long ramMb = 0;
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                ramMb = mi.totalMem / (1024L * 1024L);
            }
        } catch (Throwable ignored) {}
        return new DeviceProfile(ramMb, Build.VERSION.SDK_INT);
    }

    private void initTrustAllSsl() {
        try {
            TrustManager[] tms = new TrustManager[]{
                    new X509TrustManager() {
                        @Override public void checkClientTrusted(X509Certificate[] c, String a) {}
                        @Override public void checkServerTrusted(X509Certificate[] c, String a) {}
                        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                    }
            };
            SSLContext sc = SSLContext.getInstance("TLS");
            sc.init(null, tms, new SecureRandom());
            trustAllSsl = sc.getSocketFactory();
            trustAllHost = (h, s) -> true;
        } catch (Throwable ignored) {}
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private StateListDrawable buttonBg(int normalColor, int focusColor) {
        GradientDrawable normal = new GradientDrawable();
        normal.setCornerRadius(dp(10));
        normal.setColor(normalColor);
        normal.setStroke(dp(1), Color.parseColor("#3B4D70"));

        GradientDrawable focused = new GradientDrawable();
        focused.setCornerRadius(dp(10));
        focused.setColor(focusColor);
        focused.setStroke(dp(2), Color.WHITE);

        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, focused);
        sld.addState(new int[]{android.R.attr.state_pressed}, focused);
        sld.addState(new int[]{}, normal);
        return sld;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(34), dp(24), dp(34), dp(20));
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#0B162C"), Color.parseColor("#112240"), Color.parseColor("#0D1B34")}
        );
        root.setBackground(bg);

        titleText = new TextView(this);
        titleText.setText("直播源更新 v3.5 · 三网双栈+影视海外版");
        titleText.setTextColor(Color.WHITE);
        titleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        titleText.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(titleText);

        subtitleText = new TextView(this);
        subtitleText.setText("自动识别省市 · 纯直播过滤 · 低并发防误杀 · 每台最多 2 条源");
        subtitleText.setTextColor(Color.parseColor("#9EB3D1"));
        subtitleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        subLp.bottomMargin = dp(12);
        root.addView(subtitleText, subLp);

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);

        statusText = new TextView(this);
        statusText.setText("正在初始化...");
        statusText.setTextColor(Color.parseColor("#67E8F9"));
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        statusText.setTypeface(Typeface.DEFAULT_BOLD);
        statusRow.addView(statusText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        countText = new TextView(this);
        countText.setText("");
        countText.setTextColor(Color.parseColor("#CBD5E1"));
        countText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusRow.addView(countText);
        root.addView(statusRow);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(8));
        pbLp.topMargin = dp(8);
        pbLp.bottomMargin = dp(12);
        root.addView(progressBar, pbLp);

        GradientDrawable logBg = new GradientDrawable();
        logBg.setCornerRadius(dp(10));
        logBg.setColor(Color.parseColor("#88071022"));
        logBg.setStroke(dp(1), Color.parseColor("#243B61"));

        logScroll = new ScrollView(this);
        logScroll.setBackground(logBg);
        logScroll.setPadding(dp(14), dp(10), dp(14), dp(10));
        root.addView(logScroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        logText = new TextView(this);
        logText.setTextColor(Color.parseColor("#D1E4FF"));
        logText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        logText.setTypeface(Typeface.MONOSPACE);
        logText.setLineSpacing(dp(2), 1.0f);
        logScroll.addView(logText);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = dp(12);
        root.addView(btnRow, brLp);

        openHtvBtn = makeBtn("打开 HTV", "#1D4ED8", "#2563EB");
        openHtvBtn.setOnClickListener(v -> {
            if (isInstalled(HTV_PKG)) {
                openPackage(HTV_PKG);
                if (localHttpServer == null) {
                    ensureLocalHttpServer(readLocalM3uFallback());
                }
            }
        });
        openMytvBtn = makeBtn("打开 MYTV", "#0369A1", "#0284C7");
        openMytvBtn.setOnClickListener(v -> {
            if (isInstalled(MYTV_PKG)) {
                openPackage(MYTV_PKG);
                finish();
            }
        });
        retryBtn = makeBtn("重新测速", "#1E293B", "#334155");
        retryBtn.setOnClickListener(v -> {
            if (!running) startUpdate();
        });
        closeBtn = makeBtn("关闭", "#1E293B", "#475569");
        closeBtn.setOnClickListener(v -> {
            cancelled = true;
            finish();
        });

        addBtnIf(btnRow, openHtvBtn, 130, isInstalled(HTV_PKG));
        addBtnIf(btnRow, openMytvBtn, 130, isInstalled(MYTV_PKG));
        addBtnIf(btnRow, retryBtn, 115, true);
        addBtnIf(btnRow, closeBtn, 90, true);

        setContentView(root);
        closeBtn.requestFocus();
    }

    private void addBtnIf(LinearLayout row, Button btn, int widthDp, boolean show) {
        if (!show) {
            btn.setVisibility(View.GONE);
            return;
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(widthDp), dp(42));
        lp.leftMargin = dp(10);
        row.addView(btn, lp);
    }

    private Button makeBtn(String label, String normalHex, String focusHex) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setFocusable(true);
        b.setFocusableInTouchMode(false);
        b.setBackground(buttonBg(Color.parseColor(normalHex), Color.parseColor(focusHex)));
        return b;
    }

    private void appendLog(String line) {
        ui.post(() -> {
            if (logBuf.length() > 14000) logBuf.delete(0, 3500);
            logBuf.append(line).append('\n');
            logText.setText(logBuf.toString());
            logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
        });
    }

    private void setStatus(String status, String count, int progress) {
        ui.post(() -> {
            statusText.setText(status);
            if (count != null) countText.setText(count);
            if (progress >= 0) progressBar.setProgress(Math.min(100, progress));
        });
    }

    private boolean isInstalled(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void openPackage(String pkg) {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(intent);
            }
        } catch (Throwable ignored) {}
    }

    private boolean detectGlobalIpv6() {
        boolean hasAddr = false;
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            if (ifaces == null) return false;
            while (ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback()) continue;
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet6Address
                            && !addr.isLoopbackAddress()
                            && !addr.isLinkLocalAddress()
                            && !addr.isMulticastAddress()) {
                        byte[] b = addr.getAddress();
                        if (b != null && b.length == 16 && (b[0] & 0xE0) == 0x20) {
                            hasAddr = true;
                            break;
                        }
                    }
                }
                if (hasAddr) break;
            }
        } catch (Throwable ignored) {}
        if (!hasAddr) return false;

        String[] probes = new String[]{"2409:8087:2001:20:2800:0:df6e:eb02", "2400:3200::1"};
        int[] ports = new int[]{80, 53};
        for (int i = 0; i < probes.length; i++) {
            Socket s = null;
            try {
                s = new Socket();
                s.connect(new InetSocketAddress(InetAddress.getByName(probes[i]), ports[i]), 1200);
                return true;
            } catch (Throwable ignored) {
            } finally {
                if (s != null) {
                    try { s.close(); } catch (Throwable ignored) {}
                }
            }
        }
        return true;
    }

    private String normalizeRegionName(String raw) {
        if (raw == null) return "";
        return REGION_SUFFIX.matcher(raw.trim()).replaceAll("").trim();
    }

    private String mapEnglishRegion(String raw) {
        if (raw == null) return "";
        String key = raw.toLowerCase(Locale.US).trim();
        String mapped = EN_TO_ZH_REGION.get(key);
        return mapped != null ? mapped : normalizeRegionName(raw);
    }

    private GeoInfo detectUserGeo() {
        try {
            File override = new File(Environment.getExternalStorageDirectory(), "tvbox/region.txt");
            if (override.exists() && override.isFile()) {
                try (BufferedReader br = new BufferedReader(new FileReader(override))) {
                    String line = br.readLine();
                    if (line != null && !line.trim().isEmpty()) {
                        String[] parts = line.trim().replace("，", ",").split(",");
                        String c = normalizeRegionName(parts[0]);
                        String p = parts.length > 1 ? normalizeRegionName(parts[1]) : c;
                        if (!c.isEmpty() || !p.isEmpty()) return new GeoInfo(p, c, "manual");
                    }
                }
            }
        } catch (Throwable ignored) {}

        try {
            String body = fetchBytesAsString("https://myip.ipip.net/json", 3500, Proxy.NO_PROXY, StandardCharsets.UTF_8);
            if (body != null) {
                JSONObject json = new JSONObject(body);
                JSONObject data = json.optJSONObject("data");
                JSONArray loc = data != null ? data.optJSONArray("location") : null;
                if (loc != null && loc.length() >= 2 && "中国".equals(loc.optString(0))) {
                    String prov = normalizeRegionName(loc.optString(1, ""));
                    String city = loc.length() >= 3 ? normalizeRegionName(loc.optString(2, "")) : "";
                    if (city.isEmpty()) city = prov;
                    if (!prov.isEmpty() || !city.isEmpty()) return new GeoInfo(prov, city, "ipip.net");
                }
            }
        } catch (Throwable ignored) {}

        try {
            String body = fetchBytesAsString("https://whois.pconline.com.cn/ipJson.jsp?json=true", 3500, Proxy.NO_PROXY, Charset.forName("GBK"));
            if (body != null) {
                JSONObject json = new JSONObject(body);
                String prov = normalizeRegionName(json.optString("pro", ""));
                String city = normalizeRegionName(json.optString("city", ""));
                if (city.isEmpty()) city = prov;
                if (!prov.isEmpty() || !city.isEmpty()) return new GeoInfo(prov, city, "pconline");
            }
        } catch (Throwable ignored) {}

        try {
            String body = fetchBytesAsString("http://ip-api.com/json/?lang=zh-CN", 3500, null, StandardCharsets.UTF_8);
            if (body != null) {
                JSONObject json = new JSONObject(body);
                if ("success".equals(json.optString("status"))
                        && ("CN".equals(json.optString("countryCode")) || "中国".equals(json.optString("country")))) {
                    String prov = mapEnglishRegion(json.optString("regionName", ""));
                    String city = mapEnglishRegion(json.optString("city", ""));
                    if (city.isEmpty()) city = prov;
                    if (!prov.isEmpty() || !city.isEmpty()) return new GeoInfo(prov, city, "ip-api");
                }
            }
        } catch (Throwable ignored) {}

        return new GeoInfo("", "", "unknown");
    }

    private void startUpdate() {
        if (running) return;
        running = true;
        cancelled = false;
        logBuf.setLength(0);
        ui.post(() -> {
            logText.setText("");
            retryBtn.setEnabled(false);
            openHtvBtn.setEnabled(false);
            openMytvBtn.setEnabled(false);
            statusText.setTextColor(Color.parseColor("#67E8F9"));
        });
        new Thread(this::runUpdatePipeline, "live-updater-main").start();
    }

    private void runUpdatePipeline() {
        long t0 = System.currentTimeMillis();
        final ProbeStats stats = new ProbeStats();
        try {
            final DeviceProfile profile = detectDeviceProfile();
            final boolean hasIpv6 = detectGlobalIpv6();
            final String netMode = hasIpv6 ? "IPv4 + IPv6 双栈" : "纯 IPv4";
            final String specMode = profile.lowSpec ? "低配防误杀模式" : "标准模式";
            final GeoInfo geo = detectUserGeo();

            ui.post(() -> {
                titleText.setText("直播源更新 v3.5 · " + netMode);
                subtitleText.setText(specMode + " · 阶段A=" + profile.stageAThreads + "线程 / 阶段B="
                        + profile.stageBThreads + "线程 · 每台最多 " + MAX_PER_CHANNEL + " 条纯直播");
            });

            appendLog("设备：Android " + Build.VERSION.RELEASE + " (API " + profile.sdk + ") · RAM "
                    + (profile.totalRamMb > 0 ? profile.totalRamMb + "MB" : "未知") + " · " + specMode);
            appendLog("网络：" + netMode + " · 地区："
                    + (geo.province.isEmpty() ? "未知" : geo.province) + " "
                    + (geo.city.isEmpty() ? "" : geo.city) + "（" + geo.source + "）");
            appendLog("时间基线：" + formatNowIso() + "（PDT 允许偏差 ±20 分钟）");

            List<Object[]> activeSources = new ArrayList<>();
            for (Object[] src : SOURCES) {
                if ((Boolean) src[2] && !hasIpv6) continue;
                activeSources.add(src);
            }

            setStatus("1/4 正在拉取并预过滤公开源...", "0/" + activeSources.size(), 4);
            final List<List<Entry>> perSourceResults = new ArrayList<>(activeSources.size());
            for (int i = 0; i < activeSources.size(); i++) perSourceResults.add(null);
            final AtomicInteger fetchedCount = new AtomicInteger(0);
            final boolean[] fetchPhaseDone = new boolean[]{false};

            ExecutorService fetchPool = Executors.newFixedThreadPool(6);
            CountDownLatch fetchLatch = new CountDownLatch(activeSources.size());
            for (int i = 0; i < activeSources.size(); i++) {
                final int idx = i;
                final Object[] src = activeSources.get(i);
                final String tag = (String) src[0];
                final String url = (String) src[1];
                final boolean extOnly = (Boolean) src[3];
                fetchPool.submit(() -> {
                    try {
                        if (cancelled || fetchPhaseDone[0]) return;
                        String body = fetchTextWithFallback(url, 6500);
                        if (fetchPhaseDone[0]) return;
                        if (body != null && !body.isEmpty()) {
                            List<Entry> parsed = parseAndPreFilter(body, tag, hasIpv6, extOnly, geo, stats);
                            perSourceResults.set(idx, parsed);
                            appendLog("[OK] " + tag + "：初筛 " + parsed.size() + " 条");
                        } else {
                            appendLog("[--] " + tag + "：拉取失败或为空");
                        }
                    } catch (Throwable ex) {
                        if (!fetchPhaseDone[0]) appendLog("[--] " + tag + "：" + ex.getClass().getSimpleName());
                    } finally {
                        int done = fetchedCount.incrementAndGet();
                        if (!fetchPhaseDone[0]) {
                            int p = 4 + (int) (done * 16.0 / Math.max(1, activeSources.size()));
                            setStatus("1/4 正在拉取并预过滤公开源...", done + "/" + activeSources.size(), p);
                        }
                        fetchLatch.countDown();
                    }
                });
            }
            fetchLatch.await(90, TimeUnit.SECONDS);
            fetchPhaseDone[0] = true;
            fetchPool.shutdownNow();
            if (cancelled) return;

            final List<Entry> allCandidates = new ArrayList<>();
            final Set<String> seenUrl = new HashSet<>();
            for (List<Entry> list : perSourceResults) {
                if (list == null) continue;
                for (Entry e : list) {
                    if (seenUrl.add(e.url)) allCandidates.add(e);
                }
            }

            Map<String, Integer> capV6 = new HashMap<>();
            Map<String, Integer> capV4 = new HashMap<>();
            int movieCount = 0, intlCount = 0;
            List<Entry> capped = new ArrayList<>();
            for (Entry e : allCandidates) {
                boolean isLocal = geo.groupName.equals(e.group);
                boolean isMovie = GROUP_MOVIE.equals(e.group);
                boolean isIntl = GROUP_INTL.equals(e.group);
                if (isMovie || isIntl) {
                    int c = capV4.containsKey(e.normName) ? capV4.get(e.normName) : 0;
                    if (c >= MAX_EXT_CANDIDATES_PER_CHANNEL) continue;
                    if (isMovie && movieCount >= MAX_EXT_TOTAL_PER_GROUP) continue;
                    if (isIntl && intlCount >= MAX_EXT_TOTAL_PER_GROUP) continue;
                    capV4.put(e.normName, c + 1);
                    if (isMovie) movieCount++; else intlCount++;
                    capped.add(e);
                } else if (hasIpv6 && e.isIpv6Literal) {
                    int c = capV6.containsKey(e.normName) ? capV6.get(e.normName) : 0;
                    int limit = isLocal ? MAX_LOCAL_V6_CANDIDATES : MAX_V6_CANDIDATES_PER_CHANNEL;
                    if (c < limit) {
                        capV6.put(e.normName, c + 1);
                        capped.add(e);
                    }
                } else {
                    int c = capV4.containsKey(e.normName) ? capV4.get(e.normName) : 0;
                    int limit = hasIpv6
                            ? (isLocal ? MAX_LOCAL_V4_CANDIDATES : MAX_V4_CANDIDATES_PER_CHANNEL)
                            : (isLocal ? MAX_LOCAL_V4_CANDIDATES : MAX_SINGLE_STACK_CANDIDATES);
                    if (c < limit) {
                        capV4.put(e.normName, c + 1);
                        capped.add(e);
                    }
                }
            }

            appendLog("预过滤剔除：点播/MP4=" + stats.preDroppedVod.get()
                    + "，过期RTS=" + stats.preDroppedExpiredRts.get()
                    + "，非法URL=" + stats.preDroppedInvalid.get());

            if (capped.isEmpty()) {
                fail("未能拉取到任何可用候选源，请检查网络或系统代理");
                return;
            }

            // Round-robin interleaving per channel (local prioritized, 1st IPv6 + 1st IPv4 first)
            Map<String, List<Entry>> rrV6 = new LinkedHashMap<>();
            Map<String, List<Entry>> rrV4 = new LinkedHashMap<>();
            for (Entry e : capped) {
                Map<String, List<Entry>> target = (hasIpv6 && e.isIpv6Literal) ? rrV6 : rrV4;
                List<Entry> lst = target.get(e.normName);
                if (lst == null) { lst = new ArrayList<>(); target.put(e.normName, lst); }
                lst.add(e);
            }
            List<String> chOrder = new ArrayList<>();
            Set<String> seenCh = new HashSet<>();
            for (Entry e : capped) {
                if (seenCh.add(e.normName)) chOrder.add(e.normName);
            }
            Collections.sort(chOrder, (a, b) -> {
                boolean la = (rrV4.containsKey(a) && geo.groupName.equals(rrV4.get(a).get(0).group))
                        || (rrV6.containsKey(a) && geo.groupName.equals(rrV6.get(a).get(0).group));
                boolean lb = (rrV4.containsKey(b) && geo.groupName.equals(rrV4.get(b).get(0).group))
                        || (rrV6.containsKey(b) && geo.groupName.equals(rrV6.get(b).get(0).group));
                return Boolean.compare(lb, la);
            });
            List<Entry> interleaved = new ArrayList<>(capped.size());
            for (int round = 0; round < MAX_LOCAL_V4_CANDIDATES; round++) {
                for (String ch : chOrder) {
                    List<Entry> l6 = rrV6.get(ch);
                    if (l6 != null && round < l6.size()) interleaved.add(l6.get(round));
                    List<Entry> l4 = rrV4.get(ch);
                    if (l4 != null && round < l4.size()) interleaved.add(l4.get(round));
                }
            }
            capped = interleaved;

            appendLog("阶段A（轻量头+HLS真直播校验）：" + capped.size() + " 条，并发 " + profile.stageAThreads + " 线程");
            setStatus("2/4 阶段A：过滤死链/点播/僵尸假直播...", "0/" + capped.size(), 22);

            final List<Entry> stageASurvivors = Collections.synchronizedList(new ArrayList<>());
            final AtomicInteger stageADone = new AtomicInteger(0);
            final Map<String, Boolean> hostIpv4Cache = new ConcurrentHashMap<>();
            final int totalA = capped.size();

            ExecutorService poolA = Executors.newFixedThreadPool(profile.stageAThreads);
            CountDownLatch latchA = new CountDownLatch(totalA);
            for (final Entry e : capped) {
                poolA.submit(() -> {
                    try {
                        if (cancelled) return;
                        if (probeStageA(e, hasIpv6, profile, hostIpv4Cache, stats)) stageASurvivors.add(e);
                    } catch (Throwable ignored) {
                        stats.stageADroppedDead.incrementAndGet();
                    } finally {
                        int d = stageADone.incrementAndGet();
                        if (d % 15 == 0 || d == totalA) {
                            int p = 22 + (int) (d * 38.0 / totalA);
                            setStatus("2/4 阶段A：过滤死链/点播/僵尸假直播...",
                                    d + "/" + totalA + " · 通过 " + stageASurvivors.size(), p);
                        }
                        latchA.countDown();
                    }
                });
            }
            latchA.await(360, TimeUnit.SECONDS);
            poolA.shutdownNow();
            if (cancelled) return;

            appendLog("阶段A完成：通过 " + stageASurvivors.size() + " 条（死链="
                    + stats.stageADroppedDead.get()
                    + "，点播/ENDLIST=" + stats.stageADroppedVod.get()
                    + "，僵尸PDT=" + stats.stageADroppedZombiePdt.get() + "）");

            if (stageASurvivors.isEmpty()) {
                fail("阶段A未找到通过真直播校验的线路，已保留原有直播源");
                return;
            }

            Map<String, List<Entry>> aByChannel = new HashMap<>();
            for (Entry e : stageASurvivors) {
                List<Entry> list = aByChannel.get(e.normName);
                if (list == null) { list = new ArrayList<>(); aByChannel.put(e.normName, list); }
                list.add(e);
            }

            List<Entry> stageBQueue = new ArrayList<>();
            for (List<Entry> list : aByChannel.values()) {
                if (hasIpv6) {
                    List<Entry> v6 = new ArrayList<>(), v4 = new ArrayList<>();
                    for (Entry item : list) {
                        if (item.isIpv6Literal) v6.add(item); else v4.add(item);
                    }
                    Comparator<Entry> byA = (a, b) -> {
                        int p = Boolean.compare(b.pdtFresh, a.pdtFresh);
                        return p != 0 ? p : Long.compare(a.stageAMs, b.stageAMs);
                    };
                    Collections.sort(v6, byA);
                    Collections.sort(v4, byA);
                    for (int i = 0; i < Math.min(STAGE_B_V6_PER_CHANNEL, v6.size()); i++) stageBQueue.add(v6.get(i));
                    for (int i = 0; i < Math.min(STAGE_B_V4_PER_CHANNEL, v4.size()); i++) stageBQueue.add(v4.get(i));
                } else {
                    Collections.sort(list, (a, b) -> {
                        int p = Boolean.compare(b.pdtFresh, a.pdtFresh);
                        return p != 0 ? p : Long.compare(a.stageAMs, b.stageAMs);
                    });
                    for (int i = 0; i < Math.min(STAGE_B_SINGLE_PER_CHANNEL, list.size()); i++) stageBQueue.add(list.get(i));
                }
            }

            appendLog("阶段B（低并发真实分片测速+滚动校验）：" + stageBQueue.size() + " 条，并发 " + profile.stageBThreads + " 线程");
            setStatus("3/4 阶段B：低并发真实分片测速...", "0/" + stageBQueue.size(), 62);

            final List<Entry> verifiedLive = Collections.synchronizedList(new ArrayList<>());
            final AtomicInteger stageBDone = new AtomicInteger(0);
            final AtomicInteger aliveV6 = new AtomicInteger(0);
            final int totalB = stageBQueue.size();

            ExecutorService poolB = Executors.newFixedThreadPool(profile.stageBThreads);
            CountDownLatch latchB = new CountDownLatch(totalB);
            for (final Entry e : stageBQueue) {
                poolB.submit(() -> {
                    try {
                        if (cancelled) return;
                        if (probeStageB(e, hasIpv6, profile, hostIpv4Cache, stats)) {
                            verifiedLive.add(e);
                            if (e.isIpv6Literal) aliveV6.incrementAndGet();
                        }
                    } catch (Throwable ignored) {
                        stats.stageBDroppedSeg.incrementAndGet();
                    } finally {
                        int d = stageBDone.incrementAndGet();
                        if (d % 5 == 0 || d == totalB) {
                            int p = 62 + (int) (d * 28.0 / Math.max(1, totalB));
                            setStatus("3/4 阶段B：低并发真实分片测速...",
                                    d + "/" + totalB + " · 真直播 " + verifiedLive.size(), p);
                        }
                        latchB.countDown();
                    }
                });
            }
            latchB.await(240, TimeUnit.SECONDS);
            poolB.shutdownNow();
            if (cancelled) return;

            appendLog("阶段B完成：真直播可用 " + verifiedLive.size() + " 条（IPv6=" + aliveV6.get()
                    + "）｜剔除：分片失效=" + stats.stageBDroppedSeg.get()
                    + "，伪装MP4=" + stats.stageBDroppedMp4.get()
                    + "，静态循环=" + stats.stageBDroppedFrozen.get());

            // Relaxed rescue pass for channels with 0-1 strict Stage B survivors
            Map<String, Integer> bCountByChannel = new HashMap<>();
            Set<String> bUrls = new HashSet<>();
            for (Entry e : verifiedLive) {
                bCountByChannel.put(e.normName, (bCountByChannel.containsKey(e.normName) ? bCountByChannel.get(e.normName) : 0) + 1);
                bUrls.add(e.url);
            }
            List<Entry> rescueList = new ArrayList<>();
            for (Map.Entry<String, List<Entry>> me : aByChannel.entrySet()) {
                int have = bCountByChannel.containsKey(me.getKey()) ? bCountByChannel.get(me.getKey()) : 0;
                if (have >= MAX_PER_CHANNEL) continue;
                int need = MAX_PER_CHANNEL - have;
                List<Entry> cands = new ArrayList<>(me.getValue());
                Collections.sort(cands, (a, b) -> {
                    int p = Boolean.compare(b.pdtFresh, a.pdtFresh);
                    return p != 0 ? p : Long.compare(a.stageAMs, b.stageAMs);
                });
                int added = 0;
                for (Entry c : cands) {
                    if (bUrls.contains(c.url)) continue;
                    rescueList.add(c);
                    added++;
                    if (added >= need + 1) break;
                }
            }
            Collections.sort(rescueList, (a, b) -> {
                int ha = bCountByChannel.containsKey(a.normName) ? bCountByChannel.get(a.normName) : 0;
                int hb = bCountByChannel.containsKey(b.normName) ? bCountByChannel.get(b.normName) : 0;
                int cmp = Integer.compare(ha, hb);
                if (cmp != 0) return cmp;
                return Boolean.compare(geo.groupName.equals(b.group), geo.groupName.equals(a.group));
            });
            final AtomicInteger rescuedCount = new AtomicInteger(0);
            if (!rescueList.isEmpty() && !cancelled) {
                appendLog("保底补齐：" + rescueList.size() + " 条 Stage A 可连候选宽松复检...");
                ExecutorService rescuePool = Executors.newFixedThreadPool(profile.lowSpec ? 2 : 3);
                CountDownLatch rescueLatch = new CountDownLatch(rescueList.size());
                final Map<String, AtomicInteger> haveMap = new ConcurrentHashMap<>();
                for (Map.Entry<String, Integer> e0 : bCountByChannel.entrySet()) {
                    haveMap.put(e0.getKey(), new AtomicInteger(e0.getValue()));
                }
                final Set<String> bUrlSync = ConcurrentHashMap.newKeySet();
                bUrlSync.addAll(bUrls);
                for (final Entry c : rescueList) {
                    rescuePool.submit(() -> {
                        try {
                            if (cancelled) return;
                            AtomicInteger counter = haveMap.computeIfAbsent(c.normName, k -> new AtomicInteger(0));
                            if (counter.get() >= MAX_PER_CHANNEL) return;
                            if (probeRescue(c)) {
                                if (counter.incrementAndGet() <= MAX_PER_CHANNEL && bUrlSync.add(c.url)) {
                                    verifiedLive.add(c);
                                    if (c.isIpv6Literal) aliveV6.incrementAndGet();
                                    rescuedCount.incrementAndGet();
                                }
                            }
                        } finally {
                            rescueLatch.countDown();
                        }
                    });
                }
                rescueLatch.await(90, TimeUnit.SECONDS);
                rescuePool.shutdownNow();
                appendLog("保底补齐成功：" + rescuedCount.get() + " 条");
            }

            if (verifiedLive.isEmpty()) {
                fail("测速完成但未找到可用真直播线路，已保留原有直播源");
                return;
            }

            Map<String, List<Entry>> byName = new HashMap<>();
            for (Entry e : verifiedLive) {
                List<Entry> list = byName.get(e.normName);
                if (list == null) { list = new ArrayList<>(); byName.put(e.normName, list); }
                list.add(e);
            }

            List<List<Entry>> sortedGroups = new ArrayList<>(byName.values());
            Comparator<Entry> byScore = (a, b) -> {
                int p = Boolean.compare(b.pdtFresh, a.pdtFresh);
                return p != 0 ? p : Long.compare(a.scoreMs, b.scoreMs);
            };
            for (List<Entry> list : sortedGroups) {
                if (hasIpv6) {
                    List<Entry> v6List = new ArrayList<>(), v4List = new ArrayList<>();
                    for (Entry item : list) {
                        if (item.isIpv6Literal) v6List.add(item); else v4List.add(item);
                    }
                    Collections.sort(v6List, byScore);
                    Collections.sort(v4List, byScore);
                    List<Entry> balanced = new ArrayList<>();
                    if (!v6List.isEmpty()) balanced.add(v6List.get(0));
                    if (!v4List.isEmpty()) balanced.add(v4List.get(0));
                    int v6Idx = 1, v4Idx = 1;
                    while (balanced.size() < MAX_PER_CHANNEL && v6Idx < v6List.size()) balanced.add(v6List.get(v6Idx++));
                    while (balanced.size() < MAX_PER_CHANNEL && v4Idx < v4List.size()) balanced.add(v4List.get(v4Idx++));
                    list.clear();
                    list.addAll(balanced);
                } else {
                    Collections.sort(list, byScore);
                    if (list.size() > MAX_PER_CHANNEL) {
                        List<Entry> top = new ArrayList<>(list.subList(0, MAX_PER_CHANNEL));
                        list.clear();
                        list.addAll(top);
                    }
                }
            }
            Collections.sort(sortedGroups, (a, b) -> {
                int cmp = Integer.compare(a.get(0).sortKey, b.get(0).sortKey);
                return cmp != 0 ? cmp : a.get(0).normName.compareTo(b.get(0).normName);
            });

            StringBuilder m3u = new StringBuilder();
            m3u.append("#EXTM3U x-tvg-url=\"").append(EPG_URL).append("\"\n");

            int uniqueCh = 0, totalLinks = 0, cctv = 0, ws = 0, local = 0, mv = 0, intl = 0, dual = 0, finalV6 = 0;
            for (List<Entry> list : sortedGroups) {
                Entry first = list.get(0);
                String safeName = first.normName.replace(",", "").replace("\"", "").trim();
                String safeGroup = first.group.replace(",", "").replace("\"", "").trim();
                String logoKey = LOGO_STRIP.matcher(safeName).replaceAll("");
                String logo = "https://live.fanmingming.cn/tv/" + URLEncoder.encode(logoKey, "UTF-8") + ".png";
                Set<String> picked = new HashSet<>();
                int kept = 0;
                for (Entry item : list) {
                    if (picked.add(item.url)) {
                        m3u.append("#EXTINF:-1 tvg-name=\"").append(safeName)
                                .append("\" tvg-logo=\"").append(logo)
                                .append("\" group-title=\"").append(safeGroup)
                                .append("\",").append(safeName).append('\n');
                        m3u.append(item.url).append('\n');
                        if (item.isIpv6Literal) finalV6++;
                        totalLinks++;
                        kept++;
                        if (kept >= MAX_PER_CHANNEL) break;
                    }
                }
                if (kept > 0) {
                    uniqueCh++;
                    if (kept > 1) dual++;
                    if (GROUP_CCTV.equals(safeGroup)) cctv++;
                    else if (GROUP_WEISHI.equals(safeGroup)) ws++;
                    else if (GROUP_MOVIE.equals(safeGroup)) mv++;
                    else if (GROUP_INTL.equals(safeGroup)) intl++;
                    else local++;
                }
            }

            setStatus("4/4 正在写入配置并同步播放器...", uniqueCh + " 台 / " + totalLinks + " 线", 94);
            String m3uStr = m3u.toString();
            byte[] m3uBytes = m3uStr.getBytes(StandardCharsets.UTF_8);
            latestM3uBytes = m3uBytes;

            File outDir = resolveOutputDir();
            File m3uFile = new File(outDir, "live.m3u");
            try {
                writeAtomicUtf8(m3uFile, m3uStr);
                appendLog("[OK] 已写入 " + m3uFile.getAbsolutePath() + "（" + m3uBytes.length + " 字节）");
            } catch (Throwable ex) {
                appendLog("[!] 写入文件失败：" + ex.getMessage());
            }

            if (isInstalled(HTV_PKG)) {
                boolean htvOk = trySyncHtvApi(m3uBytes);
                appendLog(htvOk
                        ? "[OK] 已推送 HTV 接口 (10381) -> " + LOCAL_M3U_URL
                        : "[i] HTV 暂未响应，打开 HTV 后再点「重新测速」即可同步");
            }

            if (isInstalled(MYTV_PKG)) {
                boolean mytvOk = trySyncMytvApi(uniqueCh, m3uFile.getAbsolutePath());
                appendLog(mytvOk
                        ? "[OK] 已自动唤醒并同步 MYTV (10591)，已清缓存并移除失效/重复源"
                        : "[i] MYTV 接口未响应，启动后自动读取 " + m3uFile.getAbsolutePath());
            }

            long secs = Math.max(1, (System.currentTimeMillis() - t0) / 1000);
            String summary = "更新完成：" + uniqueCh + " 台 / " + totalLinks + " 条纯直播（IPv6=" + finalV6 + " · " + secs + " 秒）";
            appendLog("  央视 " + cctv + " 台 · 卫视 " + ws + " 台 · " + geo.groupName + " " + local + " 台 · 影视轮播 " + mv + " 台 · 海外英语 " + intl + " 台 · 双源 " + dual + " 台");

            ui.post(() -> {
                statusText.setTextColor(Color.parseColor("#4ADE80"));
                statusText.setText(summary);
                countText.setText("100%");
                progressBar.setProgress(100);
                openHtvBtn.setEnabled(true);
                openMytvBtn.setEnabled(true);
                retryBtn.setEnabled(true);
                if (isInstalled(MYTV_PKG)) openMytvBtn.requestFocus();
                else if (isInstalled(HTV_PKG)) openHtvBtn.requestFocus();
                else retryBtn.requestFocus();
            });
        } catch (Throwable e) {
            fail("更新异常：" + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
        } finally {
            running = false;
        }
    }

    private File resolveOutputDir() {
        try {
            File ext = new File(Environment.getExternalStorageDirectory(), "tvbox");
            if (!ext.exists()) //noinspection ResultOfMethodCallIgnored
                ext.mkdirs();
            if (ext.exists() && ext.canWrite()) return ext;
        } catch (Throwable ignored) {}
        File fallback = new File(getExternalFilesDir(null), "tvbox");
        if (!fallback.exists()) //noinspection ResultOfMethodCallIgnored
            fallback.mkdirs();
        return fallback;
    }

    private void fail(String msg) {
        appendLog("[!] " + msg);
        ui.post(() -> {
            statusText.setTextColor(Color.parseColor("#F87171"));
            statusText.setText(msg);
            retryBtn.setEnabled(true);
            openHtvBtn.setEnabled(true);
            openMytvBtn.setEnabled(true);
            retryBtn.requestFocus();
        });
    }

    private String sanitizeUrl(String raw) {
        if (raw == null) return null;
        String u = raw.trim();
        int hash = u.indexOf('#');
        if (hash >= 0) u = u.substring(0, hash).trim();
        if (u.isEmpty()) return null;
        if (!u.startsWith("http://") && !u.startsWith("https://")) return null;
        if (u.contains(";") || u.contains(" ") || u.contains("\t")) return null;
        return u;
    }

    private boolean isPreFilterBlocked(String url, ProbeStats stats) {
        String low = url.toLowerCase(Locale.US);
        String noQuery = low;
        int q = noQuery.indexOf('?');
        if (q >= 0) noQuery = noQuery.substring(0, q);
        for (String ext : VOD_EXT_BLACKLIST) {
            if (noQuery.endsWith(ext)) {
                stats.preDroppedVod.incrementAndGet();
                return true;
            }
        }
        for (String bad : VOD_PATH_BLACKLIST) {
            if (low.contains(bad)) {
                stats.preDroppedVod.incrementAndGet();
                return true;
            }
        }
        Matcher rm = RTS_PATTERN.matcher(url);
        if (rm.find()) {
            try {
                long rtsSec = Long.parseLong(rm.group(1));
                long nowSec = System.currentTimeMillis() / 1000L;
                if (nowSec - rtsSec > MAX_RTS_AGE_SEC) {
                    stats.preDroppedExpiredRts.incrementAndGet();
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private List<Entry> parseAndPreFilter(String text, String sourceTag, boolean hasIpv6, boolean extOnly, GeoInfo geo, ProbeStats stats) {
        List<Entry> out = new ArrayList<>();
        String pendingInfo = null;
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXTINF:")) {
                pendingInfo = line;
            } else if (!line.startsWith("#") && (line.startsWith("http://") || line.startsWith("https://"))) {
                if (pendingInfo != null) {
                    int comma = pendingInfo.lastIndexOf(',');
                    String name = comma >= 0 ? pendingInfo.substring(comma + 1).trim() : "";
                    String grp = extractGroupTitle(pendingInfo);
                    String cleanUrl = sanitizeUrl(line);
                    if (cleanUrl == null) {
                        stats.preDroppedInvalid.incrementAndGet();
                    } else if ((hasIpv6 || !LITERAL_IPV6.matcher(cleanUrl).find()) && !isPreFilterBlocked(cleanUrl, stats)) {
                        Entry e = extOnly ? classifyExtension(grp, name, cleanUrl, sourceTag) : classify(name, cleanUrl, sourceTag, geo);
                        if (e != null) out.add(e);
                    }
                    pendingInfo = null;
                }
            } else if (!line.startsWith("#") && line.contains(",http")) {
                int idx = line.indexOf(",http");
                String name = line.substring(0, idx).trim();
                String cleanUrl = sanitizeUrl(line.substring(idx + 1));
                if (cleanUrl == null) {
                    stats.preDroppedInvalid.incrementAndGet();
                } else if ((hasIpv6 || !LITERAL_IPV6.matcher(cleanUrl).find()) && !isPreFilterBlocked(cleanUrl, stats)) {
                    Entry e = extOnly ? classifyExtension("", name, cleanUrl, sourceTag) : classify(name, cleanUrl, sourceTag, geo);
                    if (e != null) out.add(e);
                }
            }
        }
        return out;
    }

    private String extractGroupTitle(String extinf) {
        int i = extinf.indexOf("group-title=\"");
        if (i < 0) return "";
        int start = i + 13;
        int end = extinf.indexOf('"', start);
        return end > start ? extinf.substring(start, end).trim() : "";
    }

    private Entry classifyExtension(String rawGroup, String rawName, String url, String sourceTag) {
        String gUp = rawGroup.toUpperCase(Locale.US);
        String nUp = rawName.toUpperCase(Locale.US);
        if (gUp.contains("VOD") || nUp.contains("VOD") || nUp.contains("GEO-BLOCKED") || nUp.contains("NOT 24/7")) {
            return null;
        }
        String cleanName = BRACKET_PATTERN.matcher(rawName).replaceAll("")
                .replace("Ⓨ", "").replace("Ⓖ", "").replace("Ⓢ", "").replace(",", "").trim();
        if (cleanName.isEmpty() || cleanName.length() > 36) return null;
        for (String kw : MOVIE_KEYWORDS) {
            if (nUp.contains(kw)) return new Entry(GROUP_MOVIE, cleanName, 300, url, sourceTag);
        }
        for (String kw : INTL_EN_KEYWORDS) {
            if (nUp.contains(kw)) return new Entry(GROUP_INTL, cleanName, 400, url, sourceTag);
        }
        return null;
    }

    private boolean probeStageA(Entry e, boolean hasIpv6, DeviceProfile profile,
                                Map<String, Boolean> hostIpv4Cache, ProbeStats stats) {
        long tStart = System.currentTimeMillis();
        if (!hasIpv6 && !hasIpv4Host(e.url, hostIpv4Cache)) {
            stats.stageADroppedDead.incrementAndGet();
            return false;
        }
        HttpURLConnection conn = null;
        try {
            conn = openDirect(new URL(e.url), profile.stageATimeoutMs, profile.stageATimeoutMs);
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                stats.stageADroppedDead.incrementAndGet();
                return false;
            }
            URL finalUrl = conn.getURL();
            String finalStr = finalUrl.toString();
            if (!hasIpv6 && LITERAL_IPV6.matcher(finalStr).find()) {
                stats.stageADroppedDead.incrementAndGet();
                return false;
            }
            if (isPreFilterBlocked(finalStr, stats)) {
                stats.stageADroppedVod.incrementAndGet();
                return false;
            }
            String ct = conn.getContentType();
            String ctLow = ct != null ? ct.toLowerCase(Locale.US) : "";
            if (ctLow.contains("text/html") || ctLow.contains("application/json")
                    || ctLow.contains("image/") || ctLow.contains("video/mp4")
                    || ctLow.contains("video/x-matroska") || ctLow.contains("video/webm")
                    || ctLow.contains("video/quicktime")) {
                stats.stageADroppedVod.incrementAndGet();
                return false;
            }
            long contentLen = getLongContentLength(conn);
            String acceptRanges = conn.getHeaderField("Accept-Ranges");
            boolean looksHls = ctLow.contains("mpegurl")
                    || finalStr.toLowerCase(Locale.US).contains(".m3u8")
                    || finalStr.toLowerCase(Locale.US).contains(".m3u");
            if (!looksHls && acceptRanges != null && acceptRanges.toLowerCase(Locale.US).contains("bytes")
                    && contentLen > MAX_STATIC_VOD_BYTES) {
                stats.stageADroppedVod.incrementAndGet();
                return false;
            }

            if (looksHls) {
                String text = readTextCap(conn.getInputStream(), 65536);
                if (!text.contains("#EXTM3U")) {
                    stats.stageADroppedDead.incrementAndGet();
                    return false;
                }
                if (text.contains("#EXT-X-STREAM-INF")) {
                    String variant = pickMasterVariant(text);
                    if (variant == null) {
                        stats.stageADroppedDead.incrementAndGet();
                        return false;
                    }
                    URL childUrl = new URL(finalUrl, variant);
                    conn.disconnect();
                    conn = openDirect(childUrl, profile.stageATimeoutMs, profile.stageATimeoutMs);
                    if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) {
                        stats.stageADroppedDead.incrementAndGet();
                        return false;
                    }
                    finalUrl = conn.getURL();
                    text = readTextCap(conn.getInputStream(), 65536);
                    if (!text.contains("#EXTM3U")) {
                        stats.stageADroppedDead.incrementAndGet();
                        return false;
                    }
                }
                String upper = text.toUpperCase(Locale.US);
                if (upper.contains("#EXT-X-ENDLIST")
                        || upper.contains("#EXT-X-PLAYLIST-TYPE:VOD")
                        || upper.contains("#EXT-X-PLAYLIST-TYPE:EVENT")) {
                    stats.stageADroppedVod.incrementAndGet();
                    return false;
                }
                int extinfCount = 0;
                String firstSeg = null, lastSeg = null;
                for (String raw : text.split("\\r?\\n")) {
                    String s = raw.trim();
                    if (s.startsWith("#EXTINF:")) extinfCount++;
                    else if (!s.isEmpty() && !s.startsWith("#")) {
                        if (firstSeg == null) firstSeg = s;
                        lastSeg = s;
                    }
                }
                if (firstSeg == null) {
                    stats.stageADroppedDead.incrementAndGet();
                    return false;
                }
                if (extinfCount > MAX_HLS_SEGMENTS_IN_LIVE) {
                    stats.stageADroppedVod.incrementAndGet();
                    return false;
                }
                Long pdtMs = parseLastPdtMillis(text);
                if (pdtMs != null) {
                    if (Math.abs(System.currentTimeMillis() - pdtMs) > MAX_PDT_SKEW_MS) {
                        stats.stageADroppedZombiePdt.incrementAndGet();
                        return false;
                    }
                    e.pdtFresh = true;
                }
                Matcher seqM = MEDIA_SEQ_PATTERN.matcher(text);
                if (seqM.find()) {
                    try { e.mediaSeq = Long.parseLong(seqM.group(1)); } catch (Throwable ignored) {}
                }
                Matcher tdM = TARGET_DUR_PATTERN.matcher(text);
                if (tdM.find()) {
                    try {
                        int td = (int) Math.ceil(Double.parseDouble(tdM.group(1)));
                        e.targetDurationSec = Math.max(2, Math.min(12, td));
                    } catch (Throwable ignored) {}
                }
                URL segUrl = new URL(finalUrl, firstSeg);
                if (!hasIpv6 && !hasIpv4Host(segUrl.toString(), hostIpv4Cache)) {
                    stats.stageADroppedDead.incrementAndGet();
                    return false;
                }
                e.isHls = true;
                e.finalPlaylistUrl = finalUrl.toString();
                e.firstSegUrl = segUrl.toString();
                e.lastSegLine = lastSeg;
                e.stageAFetchTimeMs = System.currentTimeMillis();
                e.stageAMs = Math.max(1, e.stageAFetchTimeMs - tStart);
                return true;
            } else {
                e.isHls = false;
                e.finalPlaylistUrl = finalUrl.toString();
                e.firstSegUrl = finalUrl.toString();
                e.stageAFetchTimeMs = System.currentTimeMillis();
                e.stageAMs = Math.max(1, e.stageAFetchTimeMs - tStart);
                return true;
            }
        } catch (Throwable ignored) {
            stats.stageADroppedDead.incrementAndGet();
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private boolean probeStageB(Entry e, boolean hasIpv6, DeviceProfile profile,
                                Map<String, Boolean> hostIpv4Cache, ProbeStats stats) {
        long tStart = System.currentTimeMillis();
        HttpURLConnection segConn = null;
        try {
            // Re-fetch HLS playlist fresh so we never probe an evicted/expired .ts segment from Stage A!
            String targetSegUrl = e.firstSegUrl;
            if (e.isHls) {
                HttpURLConnection plConn = null;
                String freshText;
                URL freshBase;
                try {
                    plConn = openDirect(new URL(e.finalPlaylistUrl), profile.stageATimeoutMs, profile.stageATimeoutMs);
                    if (plConn.getResponseCode() < 200 || plConn.getResponseCode() >= 300) {
                        stats.stageBDroppedSeg.incrementAndGet();
                        return false;
                    }
                    freshBase = plConn.getURL();
                    freshText = readTextCap(plConn.getInputStream(), 65536);
                } finally {
                    if (plConn != null) plConn.disconnect();
                }
                if (!freshText.contains("#EXTM3U")) {
                    stats.stageBDroppedSeg.incrementAndGet();
                    return false;
                }
                String upper = freshText.toUpperCase(Locale.US);
                if (upper.contains("#EXT-X-ENDLIST") || upper.contains("#EXT-X-PLAYLIST-TYPE:VOD")) {
                    stats.stageBDroppedFrozen.incrementAndGet();
                    return false;
                }
                if (!e.pdtFresh) {
                    Long pdtMs = parseLastPdtMillis(freshText);
                    if (pdtMs != null) {
                        if (Math.abs(System.currentTimeMillis() - pdtMs) > MAX_PDT_SKEW_MS) {
                            stats.stageBDroppedFrozen.incrementAndGet();
                            return false;
                        }
                        e.pdtFresh = true;
                    } else {
                        long newSeq = -1;
                        Matcher seqM = MEDIA_SEQ_PATTERN.matcher(freshText);
                        if (seqM.find()) {
                            try { newSeq = Long.parseLong(seqM.group(1)); } catch (Throwable ignored) {}
                        }
                        String newLastSeg = null;
                        for (String raw : freshText.split("\\r?\\n")) {
                            String s = raw.trim();
                            if (!s.isEmpty() && !s.startsWith("#")) newLastSeg = s;
                        }
                        boolean advanced = (e.mediaSeq >= 0 && newSeq > e.mediaSeq)
                                || (newLastSeg != null && !newLastSeg.equals(e.lastSegLine));
                        if (!advanced) {
                            long needWaitMs = Math.min(8000L, Math.max(4500L, e.targetDurationSec * 1000L));
                            long elapsed = System.currentTimeMillis() - e.stageAFetchTimeMs;
                            if (elapsed < needWaitMs && !cancelled) {
                                try { Thread.sleep(needWaitMs - elapsed); } catch (InterruptedException ignored) {}
                            }
                            if (cancelled || !checkHlsPlaylistAdvanced(e, profile)) {
                                stats.stageBDroppedFrozen.incrementAndGet();
                                return false;
                            }
                        }
                    }
                }
                String latestSeg = null;
                for (String raw : freshText.split("\\r?\\n")) {
                    String s = raw.trim();
                    if (!s.isEmpty() && !s.startsWith("#")) latestSeg = s;
                }
                if (latestSeg == null) {
                    stats.stageBDroppedSeg.incrementAndGet();
                    return false;
                }
                targetSegUrl = new URL(freshBase, latestSeg).toString();
            }

            if (!hasIpv6 && !hasIpv4Host(targetSegUrl, hostIpv4Cache)) {
                stats.stageBDroppedSeg.incrementAndGet();
                return false;
            }
            segConn = openDirect(new URL(targetSegUrl), profile.stageBConnTimeoutMs, profile.stageBReadTimeoutMs);
            if (segConn.getResponseCode() < 200 || segConn.getResponseCode() >= 300) {
                stats.stageBDroppedSeg.incrementAndGet();
                return false;
            }
            String ct = segConn.getContentType();
            String ctLow = ct != null ? ct.toLowerCase(Locale.US) : "";
            if (ctLow.contains("text/html") || ctLow.contains("video/mp4") || ctLow.contains("video/x-matroska")) {
                stats.stageBDroppedMp4.incrementAndGet();
                return false;
            }
            long readStart = System.currentTimeMillis();
            int gotTotal = 0, firstLen = 0;
            byte[] firstBuf = new byte[16];
            try (InputStream is = segConn.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while (gotTotal < profile.segSampleBytes && (n = is.read(buf)) != -1) {
                    if (firstLen < 16) {
                        int cp = Math.min(16 - firstLen, n);
                        System.arraycopy(buf, 0, firstBuf, firstLen, cp);
                        firstLen += cp;
                    }
                    gotTotal += n;
                    if (!e.isHls && gotTotal >= 8192) break;
                }
            }
            long readMs = Math.max(1, System.currentTimeMillis() - readStart);
            if (gotTotal < (e.isHls ? 2048 : 1024)) {
                stats.stageBDroppedSeg.incrementAndGet();
                return false;
            }
            if (firstLen >= 8 && firstBuf[4] == 'f' && firstBuf[5] == 't' && firstBuf[6] == 'y' && firstBuf[7] == 'p') {
                stats.stageBDroppedMp4.incrementAndGet();
                return false;
            }
            e.stageBMs = Math.max(1, System.currentTimeMillis() - tStart);
            e.bytesPerSec = (gotTotal * 1000L) / readMs;
            long penalty = (e.bytesPerSec < 120_000L) ? 800L : (e.bytesPerSec < 300_000L ? 250L : 0L);
            e.scoreMs = e.stageAMs / 2 + readMs + penalty;
            return true;
        } catch (Throwable ignored) {
            stats.stageBDroppedSeg.incrementAndGet();
            return false;
        } finally {
            if (segConn != null) segConn.disconnect();
        }
    }

    private boolean probeRescue(Entry e) {
        HttpURLConnection conn = null;
        try {
            String targetSegUrl = e.firstSegUrl;
            if (e.isHls) {
                HttpURLConnection plConn = null;
                try {
                    plConn = openDirect(new URL(e.finalPlaylistUrl), 5000, 6000);
                    if (plConn.getResponseCode() < 200 || plConn.getResponseCode() >= 300) return false;
                    URL base = plConn.getURL();
                    String txt = readTextCap(plConn.getInputStream(), 65536);
                    if (!txt.contains("#EXTM3U")) return false;
                    String upper = txt.toUpperCase(Locale.US);
                    if (upper.contains("#EXT-X-ENDLIST") || upper.contains("#EXT-X-PLAYLIST-TYPE:VOD")) return false;
                    String lastSeg = null;
                    for (String raw : txt.split("\\r?\\n")) {
                        String s = raw.trim();
                        if (!s.isEmpty() && !s.startsWith("#")) lastSeg = s;
                    }
                    if (lastSeg == null) return false;
                    targetSegUrl = new URL(base, lastSeg).toString();
                } finally {
                    if (plConn != null) plConn.disconnect();
                }
            }
            conn = openDirect(new URL(targetSegUrl), 6000, 7500);
            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return false;
            String ct = conn.getContentType();
            String ctLow = ct != null ? ct.toLowerCase(Locale.US) : "";
            if (ctLow.contains("text/html") || ctLow.contains("video/mp4") || ctLow.contains("video/x-matroska")) return false;
            byte[] buf = new byte[1024];
            int got = 0;
            try (InputStream is = conn.getInputStream()) {
                while (got < 512) {
                    int n = is.read(buf, got, buf.length - got);
                    if (n <= 0) break;
                    got += n;
                }
            }
            if (got < 128) return false;
            if (got >= 8 && buf[4] == 'f' && buf[5] == 't' && buf[6] == 'y' && buf[7] == 'p') return false;
            e.scoreMs = Math.max(2000L, e.stageAMs + 1500L);
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private boolean checkHlsPlaylistAdvanced(Entry e, DeviceProfile profile) {
        HttpURLConnection conn = null;
        try {
            conn = openDirect(new URL(e.finalPlaylistUrl), profile.stageATimeoutMs, profile.stageATimeoutMs);
            if (conn.getResponseCode() < 200 || conn.getResponseCode() >= 300) return false;
            String text = readTextCap(conn.getInputStream(), 65536);
            if (!text.contains("#EXTM3U")) return false;
            String upper = text.toUpperCase(Locale.US);
            if (upper.contains("#EXT-X-ENDLIST") || upper.contains("#EXT-X-PLAYLIST-TYPE:VOD")) return false;
            Long pdtMs = parseLastPdtMillis(text);
            if (pdtMs != null) {
                if (Math.abs(System.currentTimeMillis() - pdtMs) > MAX_PDT_SKEW_MS) return false;
                e.pdtFresh = true;
                return true;
            }
            long newSeq = -1;
            Matcher seqM = MEDIA_SEQ_PATTERN.matcher(text);
            if (seqM.find()) {
                try { newSeq = Long.parseLong(seqM.group(1)); } catch (Throwable ignored) {}
            }
            if (e.mediaSeq >= 0 && newSeq > e.mediaSeq) return true;
            String newLastSeg = null;
            for (String raw : text.split("\\r?\\n")) {
                String s = raw.trim();
                if (!s.isEmpty() && !s.startsWith("#")) newLastSeg = s;
            }
            return newLastSeg != null && !newLastSeg.equals(e.lastSegLine);
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private String pickMasterVariant(String text) {
        String[] lines = text.split("\\r?\\n");
        String bestUrl = null, firstUrl = null;
        long bestBw = -1;
        for (int i = 0; i < lines.length; i++) {
            String s = lines[i].trim();
            if (s.startsWith("#EXT-X-STREAM-INF:")) {
                long bw = 0;
                Matcher bm = BANDWIDTH_PATTERN.matcher(s);
                if (bm.find()) {
                    try { bw = Long.parseLong(bm.group(1)); } catch (Throwable ignored) {}
                }
                for (int j = i + 1; j < lines.length; j++) {
                    String next = lines[j].trim();
                    if (next.isEmpty()) continue;
                    if (next.startsWith("#")) break;
                    if (firstUrl == null) firstUrl = next;
                    if (bw <= MAX_PREFER_BANDWIDTH && bw >= bestBw) {
                        bestBw = bw;
                        bestUrl = next;
                    }
                    break;
                }
            }
        }
        return bestUrl != null ? bestUrl : firstUrl;
    }

    private Long parseLastPdtMillis(String text) {
        Matcher m = PDT_PATTERN.matcher(text);
        Long last = null;
        while (m.find()) {
            try {
                int year = Integer.parseInt(m.group(1));
                int month = Integer.parseInt(m.group(2)) - 1;
                int day = Integer.parseInt(m.group(3));
                int hour = Integer.parseInt(m.group(4));
                int min = Integer.parseInt(m.group(5));
                int sec = Integer.parseInt(m.group(6));
                String tzRaw = m.group(7);
                String tzId = "UTC";
                if (tzRaw != null && !tzRaw.isEmpty() && !"Z".equalsIgnoreCase(tzRaw)) {
                    String norm = tzRaw.contains(":") ? tzRaw : (tzRaw.substring(0, 3) + ":" + tzRaw.substring(3));
                    tzId = "GMT" + norm;
                }
                Calendar cal = Calendar.getInstance(TimeZone.getTimeZone(tzId));
                cal.clear();
                cal.set(year, month, day, hour, min, sec);
                last = cal.getTimeInMillis();
            } catch (Throwable ignored) {}
        }
        return last;
    }

    private String formatNowIso() {
        Calendar c = Calendar.getInstance();
        return String.format(Locale.US, "%04d-%02d-%02d %02d:%02d:%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND));
    }

    private long getLongContentLength(HttpURLConnection conn) {
        try {
            if (Build.VERSION.SDK_INT >= 24) return conn.getContentLengthLong();
            String cl = conn.getHeaderField("Content-Length");
            if (cl != null && !cl.isEmpty()) return Long.parseLong(cl.trim());
        } catch (Throwable ignored) {}
        return -1;
    }

    private HttpURLConnection openDirect(URL u, int connTimeout, int readTimeout) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) u.openConnection(Proxy.NO_PROXY);
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(connTimeout);
        conn.setReadTimeout(readTimeout);
        conn.setRequestProperty("User-Agent", "Mytv.Android/3.0 (Linux; Android TV)");
        applySsl(conn);
        return conn;
    }

    private String readTextCap(InputStream is, int maxBytes) throws Exception {
        try (InputStream in = is; ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n, total = 0;
            while ((n = in.read(buf)) != -1 && total < maxBytes) {
                bos.write(buf, 0, n);
                total += n;
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private String fetchTextWithFallback(String urlStr, int timeoutMs) {
        // Respect system HTTP proxy first (if configured), then direct fallback
        String r = fetchBytesAsString(urlStr, timeoutMs, null, StandardCharsets.UTF_8);
        if (r != null && !r.isEmpty()) return r;
        return fetchBytesAsString(urlStr, timeoutMs, Proxy.NO_PROXY, StandardCharsets.UTF_8);
    }

    private String fetchBytesAsString(String urlStr, int timeoutMs, Proxy proxy, Charset charset) {
        HttpURLConnection conn = null;
        try {
            URL u = new URL(urlStr);
            conn = (HttpURLConnection) (proxy != null ? u.openConnection(proxy) : u.openConnection());
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("User-Agent", "Mytv.Android/3.0 (Linux; Android TV)");
            applySsl(conn);
            if (conn.getResponseCode() != 200) return null;
            try (InputStream is = conn.getInputStream();
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = is.read(buf)) != -1) {
                    bos.write(buf, 0, n);
                    total += n;
                    if (total > 3 * 1024 * 1024) break;
                }
                return new String(bos.toByteArray(), charset);
            }
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void applySsl(HttpURLConnection conn) {
        if (conn instanceof HttpsURLConnection && trustAllSsl != null) {
            HttpsURLConnection h = (HttpsURLConnection) conn;
            h.setSSLSocketFactory(trustAllSsl);
            h.setHostnameVerifier(trustAllHost);
        }
    }

    private boolean hasIpv4Host(String urlStr, Map<String, Boolean> cache) {
        if (LITERAL_IPV6.matcher(urlStr).find()) return false;
        String host;
        try {
            host = new URL(urlStr).getHost();
        } catch (Throwable e) {
            return false;
        }
        if (host == null || host.isEmpty() || host.indexOf(':') >= 0) return false;
        Boolean cached = cache.get(host);
        if (cached != null) return cached;
        boolean ok = false;
        try {
            for (InetAddress addr : InetAddress.getAllByName(host)) {
                if (addr instanceof Inet4Address) { ok = true; break; }
            }
        } catch (Throwable ignored) {}
        cache.put(host, ok);
        return ok;
    }

    private void writeAtomicUtf8(File target, String content) throws Exception {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        }
        if (target.exists()) //noinspection ResultOfMethodCallIgnored
            target.delete();
        if (!tmp.renameTo(target)) {
            try (FileOutputStream fos = new FileOutputStream(target)) {
                fos.write(content.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private byte[] readLocalM3uFallback() {
        if (latestM3uBytes != null && latestM3uBytes.length > 0) return latestM3uBytes;
        try {
            File f = new File(resolveOutputDir(), "live.m3u");
            if (f.exists()) {
                try (FileInputStream fis = new FileInputStream(f);
                     ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
                    return bos.toByteArray();
                }
            }
        } catch (Throwable ignored) {}
        return new byte[0];
    }

    private void stopLocalHttpServer() {
        ServerSocket ss = localHttpServer;
        localHttpServer = null;
        if (ss != null) {
            try { ss.close(); } catch (Throwable ignored) {}
        }
    }

    private boolean ensureLocalHttpServer(byte[] m3uBytes) {
        latestM3uBytes = m3uBytes;
        if (localHttpServer != null && !localHttpServer.isClosed()) return true;
        try {
            ServerSocket ss = new ServerSocket(LOCAL_HTTP_PORT, 16, InetAddress.getByName("127.0.0.1"));
            localHttpServer = ss;
            Thread t = new Thread(() -> {
                while (!ss.isClosed() && localHttpServer == ss) {
                    Socket sock = null;
                    try {
                        sock = ss.accept();
                        sock.setSoTimeout(5000);
                        byte[] reqBuf = new byte[1024];
                        int rn = sock.getInputStream().read(reqBuf);
                        String reqLine = rn > 0 ? new String(reqBuf, 0, rn, StandardCharsets.US_ASCII) : "";
                        byte[] body = readLocalM3uFallback();
                        boolean isHead = reqLine.startsWith("HEAD ");
                        String headers = "HTTP/1.1 200 OK\r\n"
                                + "Content-Type: audio/x-mpegurl; charset=utf-8\r\n"
                                + "Content-Length: " + body.length + "\r\n"
                                + "Cache-Control: no-store\r\n"
                                + "Connection: close\r\n\r\n";
                        OutputStream os = sock.getOutputStream();
                        os.write(headers.getBytes(StandardCharsets.US_ASCII));
                        if (!isHead && body.length > 0) os.write(body);
                        os.flush();
                    } catch (Throwable ignored) {
                    } finally {
                        if (sock != null) {
                            try { sock.close(); } catch (Throwable ignored) {}
                        }
                    }
                }
            }, "local-m3u-http");
            t.setDaemon(true);
            t.start();
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isPortResponding(String urlStr, int timeoutMs) {
        HttpURLConnection conn = null;
        try {
            conn = openDirect(new URL(urlStr), timeoutMs, timeoutMs);
            int code = conn.getResponseCode();
            return code >= 200 && code < 500;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private boolean trySyncHtvApi(byte[] m3uBytes) {
        if (!ensureLocalHttpServer(m3uBytes)) return false;
        boolean ready = isPortResponding(HTV_API_BASE + "/", 1000);
        if (!ready) {
            openPackage(HTV_PKG);
            for (int i = 0; i < 10 && !cancelled; i++) {
                try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                if (isPortResponding(HTV_API_BASE + "/", 800)) { ready = true; break; }
            }
            try {
                Intent self = new Intent(this, MainActivity.class);
                self.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(self);
            } catch (Throwable ignored) {}
        }
        if (!ready) return false;
        HttpURLConnection conn = null;
        try {
            String pushUrl = HTV_API_BASE + "/api/IptvSettings/customIptvSource?source="
                    + URLEncoder.encode(LOCAL_M3U_URL, "UTF-8");
            conn = openDirect(new URL(pushUrl), 2000, 3000);
            int code = conn.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private boolean trySyncMytvApi(int chCount, String m3uPath) {
        boolean ready = isPortResponding(MYTV_API, 1200);
        if (!ready) {
            appendLog("[i] MYTV 未在后台运行，自动唤醒以同步配置 (10591)...");
            openPackage(MYTV_PKG);
            for (int i = 0; i < 10 && !cancelled; i++) {
                try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
                if (isPortResponding(MYTV_API, 1000)) { ready = true; break; }
            }
            try {
                Intent self = new Intent(this, MainActivity.class);
                self.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(self);
            } catch (Throwable ignored) {}
        }
        if (!ready) return false;

        HttpURLConnection conn = null, post = null;
        try {
            URL url = new URL(MYTV_API);
            conn = openDirect(url, 1500, 2500);
            if (conn.getResponseCode() != 200) return false;
            String raw = readTextCap(conn.getInputStream(), 2 * 1024 * 1024);
            JSONObject cfg = new JSONObject(raw);
            JSONObject listWrap = cfg.optJSONObject("iptvSourceList");
            JSONArray oldArr = listWrap != null ? listWrap.optJSONArray("value") : null;

            JSONObject srcObj;
            if (oldArr != null && oldArr.length() > 0 && oldArr.optJSONObject(0) != null) {
                srcObj = new JSONObject(oldArr.getJSONObject(0).toString());
            } else {
                srcObj = new JSONObject();
                srcObj.put("sourceType", 1);
                srcObj.put("aggregateSources", new JSONArray());
                srcObj.put("disableChannelPreview", false);
                srcObj.put("disableDelayDetection", false);
                srcObj.put("autoRefresh", 0);
            }
            srcObj.put("name", "纯直播双栈源(" + chCount + "台)");
            srcObj.put("url", m3uPath);
            srcObj.put("sourceType", 1);
            srcObj.put("epg", EPG_URL);

            JSONArray newArr = new JSONArray();
            newArr.put(srcObj);
            if (oldArr != null) {
                for (int i = 0; i < oldArr.length(); i++) {
                    JSONObject item = oldArr.optJSONObject(i);
                    if (item == null) continue;
                    String oldUrl = item.optString("url");
                    if (m3uPath.equals(oldUrl)
                            || oldUrl.contains("webview_demo.m3u")
                            || oldUrl.contains("iptv-org.github.io/iptv/countries/cn.m3u")) {
                        continue;
                    }
                    newArr.put(item);
                }
            }
            JSONObject newWrap = new JSONObject();
            newWrap.put("value", newArr);
            cfg.put("iptvSourceList", newWrap);
            cfg.put("iptvSourceCurrentIdx", 0);
            cfg.put("iptvSourceCacheTime", 0);
            cfg.put("iptvSimilarChannelMerge", true);
            cfg.put("iptvChannelLogoProvider", LOGO_PROVIDER);
            cfg.put("appAgreementAgreed", true);
            cfg.put("globalVideoPlayerCore", "MEDIA3");
            cfg.put("videoPlayerRenderMode", "SURFACE_VIEW");
            cfg.put("videoPlayerStopPreviousMediaItem", true);
            cfg.put("uiShowChannelPreview", false);
            cfg.put("uiListAnimation", false);
            cfg.put("videoPlayerLoadTimeout", 8000);
            cfg.put("networkRetryCount", 4);
            cfg.put("networkRetryInterval", 800);
            cfg.put("appStartupScreen", "Live");

            byte[] payload = cfg.toString().getBytes(StandardCharsets.UTF_8);
            post = openDirect(url, 2000, 3000);
            post.setRequestMethod("POST");
            post.setDoOutput(true);
            post.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            try (OutputStream os = post.getOutputStream()) {
                os.write(payload);
                os.flush();
            }
            int code = post.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
            if (post != null) post.disconnect();
        }
    }

    private String cleanLocalName(String raw) {
        String s = BRACKET_PATTERN.matcher(raw).replaceAll("");
        s = SUFFIX_PATTERN.matcher(s).replaceAll("");
        return s.replace(",", "").replaceAll("\\s+", "").trim();
    }

    private Entry classify(String rawName, String url, String sourceTag, GeoInfo geo) {
        String n = rawName.trim();
        String up = n.toUpperCase(Locale.US).replaceAll("\\s+", "");

        Matcher m = CCTV_PATTERN.matcher(up);
        if (m.find()) {
            String num = m.group(1).toUpperCase(Locale.US);
            Integer order = CCTV_ORDER.get(num);
            return new Entry(GROUP_CCTV, "CCTV" + num, order != null ? order : 99, url, sourceTag);
        }
        if (up.startsWith("CGTN")) {
            String nm = cleanLocalName(n);
            return new Entry(GROUP_CCTV, nm.isEmpty() ? n.replace(",", "") : nm, 50, url, sourceTag);
        }
        for (int i = 0; i < WEISHI_LIST.length; i++) {
            String w = WEISHI_LIST[i];
            String shortW = w.replace("卫视", "");
            if (n.contains(w) || (n.contains(shortW) && n.contains("卫视"))) {
                return new Entry(GROUP_WEISHI, w, 100 + i, url, sourceTag);
            }
        }

        if (!geo.city.isEmpty() || !geo.province.isEmpty()) {
            String cleaned = cleanLocalName(n);
            if (cleaned.isEmpty() || cleaned.length() > 16) return null;
            if (cleaned.contains("广播") || cleaned.contains("电台") || up.contains("FM")) return null;
            if (geo.city.length() >= 2) {
                if (cleaned.contains(geo.city)) return new Entry(geo.groupName, cleaned, 200, url, sourceTag);
                if (geo.cityExtras != null) {
                    for (int i = 0; i < geo.cityExtras.length; i++) {
                        if (cleaned.toUpperCase(Locale.US).contains(geo.cityExtras[i].toUpperCase(Locale.US))) {
                            return new Entry(geo.groupName, cleaned, 210 + i, url, sourceTag);
                        }
                    }
                }
            }
            if (geo.province.length() >= 2) {
                if (cleaned.contains(geo.province)) return new Entry(geo.groupName, cleaned, 250, url, sourceTag);
                if (geo.provExtras != null) {
                    for (int i = 0; i < geo.provExtras.length; i++) {
                        if (cleaned.toUpperCase(Locale.US).contains(geo.provExtras[i].toUpperCase(Locale.US))) {
                            return new Entry(geo.groupName, cleaned, 260 + i, url, sourceTag);
                        }
                    }
                }
            }
        }
        return null;
    }
}
