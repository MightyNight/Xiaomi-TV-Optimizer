package com.tvoptimizer.mytvupdater;

import android.Manifest;
import android.app.Activity;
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
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Proxy;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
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
 * Universal non-root Live TV playlist updater for mytv-android (Android 5.0+, API 21+).
 * - Auto-detects global IPv4 / IPv6 dual-stack capability (skips IPv6 sources when unavailable).
 * - Auto-detects current ISP province & city via public IP (optional override: /sdcard/tvbox/region.txt).
 * - Probes real HLS segments / streams directly (Proxy.NO_PROXY), prioritizes IPv6 lines first,
 *   and keeps up to 3 fastest routes per channel (IPv6 primary + IPv4 fallback).
 * - Writes /sdcard/tvbox/live.m3u only and syncs mytv-android local API (:10591) with smooth-first presets.
 */
public class MainActivity extends Activity {
    private static final int REQ_STORAGE = 1001;
    private static final String MYTV_PKG = "com.github.mytv.android";
    private static final String MYTV_API = "http://127.0.0.1:10591/api/configs";
    private static final String EPG_URL = "https://live.fanmingming.cn/e.xml";
    private static final String LOGO_PROVIDER = "https://live.fanmingming.cn/tv/{name|uppercase}.png";

    private static final int MAX_PER_CHANNEL = 3;
    private static final int MAX_CANDIDATES_PER_CHANNEL = 24;
    private static final int PROBE_THREADS = 36;

    // {tag, url, ipv6Only}
    private static final Object[][] SOURCES = new Object[][]{
            {"Guovin-all", "https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/result.m3u", false},
            {"Guovin-v4", "https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/ipv4/result.m3u", false},
            {"Guovin-v6", "https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/ipv6/result.m3u", true},
            {"YanG-Gather", "https://raw.githubusercontent.com/YanG-1989/m3u/main/Gather.m3u", false},
            {"Kimentanm", "https://raw.githubusercontent.com/Kimentanm/aptv/master/m3u/iptv.m3u", false},
            {"BigBigGrandG", "https://raw.githubusercontent.com/BigBigGrandG/IPTV-URL/release/Gather.m3u", false},
            {"zbds-v4", "https://live.zbds.top/tv/iptv4.m3u", false},
            {"zbds-v6", "https://live.zbds.top/tv/iptv6.m3u", true},
            {"suxuang-v4", "https://raw.githubusercontent.com/suxuang/myIPTV/refs/heads/main/ipv4.m3u", false},
            {"suxuang-v6", "https://raw.githubusercontent.com/suxuang/myIPTV/refs/heads/main/ipv6.m3u", true},
            {"fanmingming-v6", "https://live.fanmingming.cn/tv/m3u/ipv6.m3u", true},
            {"BurningC4-v4", "https://raw.githubusercontent.com/BurningC4/Chinese-IPTV/master/TV-IPV4.m3u", false},
            {"cicivi-iptv", "https://raw.githubusercontent.com/cicivi/jsyd-iptv/main/m3u/iptv.m3u8", false},
            {"0x1301FDF-v6", "https://raw.githubusercontent.com/0x1301FDF/iptv/main/iptv-v6.m3u8", true},
            {"iyouhun", "https://www.iyouhun.com/tv/zb", false},
            {"freetv-ci", "https://freetv.us.ci/live.m3u", false},
            {"epg-pw-cn", "https://epg.pw/test_channels.m3u", false},
            {"iptv-org-cn", "https://iptv-org.github.io/iptv/countries/cn.m3u", false},
            {"Free-TV", "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8", false},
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
    private Button openMytvBtn;
    private Button retryBtn;
    private Button closeBtn;

    private volatile boolean running = false;
    private volatile boolean cancelled = false;
    private volatile Runnable autoLaunchTask = null;
    private final StringBuilder logBuf = new StringBuilder();
    private SSLSocketFactory trustAllSsl;
    private HostnameVerifier trustAllHost;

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
        long ms;
        boolean isIpv6Literal;

        Entry(String group, String normName, int sortKey, String url, String sourceTag) {
            this.group = group;
            this.normName = normName;
            this.sortKey = sortKey;
            this.url = url;
            this.sourceTag = sourceTag;
            this.isIpv6Literal = LITERAL_IPV6.matcher(url).find();
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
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
                fail("需要存储权限才能写入 /sdcard/tvbox/live.m3u");
            }
        }
    }

    @Override
    protected void onDestroy() {
        cancelled = true;
        cancelAutoLaunch();
        super.onDestroy();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            cancelAutoLaunch();
            cancelled = true;
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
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
        root.setPadding(dp(36), dp(26), dp(36), dp(22));
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#0B162C"), Color.parseColor("#112240"), Color.parseColor("#0D1B34")}
        );
        root.setBackground(bg);

        titleText = new TextView(this);
        titleText.setText("MYTV 直播源测速更新 · 双栈免 Root");
        titleText.setTextColor(Color.WHITE);
        titleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        titleText.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(titleText);

        subtitleText = new TextView(this);
        subtitleText.setText("自动识别所在省市 · 央视 + 省级卫视 + 本地频道 · 仅配置 MYTV（IPv6 优先）");
        subtitleText.setTextColor(Color.parseColor("#9EB3D1"));
        subtitleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        subLp.bottomMargin = dp(14);
        root.addView(subtitleText, subLp);

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);

        statusText = new TextView(this);
        statusText.setText("正在初始化...");
        statusText.setTextColor(Color.parseColor("#67E8F9"));
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        statusText.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        statusRow.addView(statusText, stLp);

        countText = new TextView(this);
        countText.setText("");
        countText.setTextColor(Color.parseColor("#CBD5E1"));
        countText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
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
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(logScroll, scLp);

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

        openMytvBtn = makeBtn("立即打开 MYTV", "#1D4ED8", "#2563EB");
        openMytvBtn.setOnClickListener(v -> {
            cancelAutoLaunch();
            openMytv();
        });
        retryBtn = makeBtn("重新测速", "#1E293B", "#334155");
        retryBtn.setOnClickListener(v -> {
            cancelAutoLaunch();
            if (!running && ensureStoragePermission()) startUpdate();
        });
        closeBtn = makeBtn("关闭", "#1E293B", "#475569");
        closeBtn.setOnClickListener(v -> {
            cancelAutoLaunch();
            cancelled = true;
            finish();
        });

        LinearLayout.LayoutParams bLp1 = new LinearLayout.LayoutParams(dp(170), dp(42));
        bLp1.leftMargin = dp(12);
        btnRow.addView(openMytvBtn, bLp1);
        LinearLayout.LayoutParams bLp2 = new LinearLayout.LayoutParams(dp(130), dp(42));
        bLp2.leftMargin = dp(12);
        btnRow.addView(retryBtn, bLp2);
        LinearLayout.LayoutParams bLp3 = new LinearLayout.LayoutParams(dp(100), dp(42));
        bLp3.leftMargin = dp(12);
        btnRow.addView(closeBtn, bLp3);

        setContentView(root);
        closeBtn.requestFocus();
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

    private void cancelAutoLaunch() {
        Runnable r = autoLaunchTask;
        if (r != null) {
            ui.removeCallbacks(r);
            autoLaunchTask = null;
        }
    }

    private void appendLog(String line) {
        ui.post(() -> {
            if (logBuf.length() > 12000) {
                logBuf.delete(0, 3000);
            }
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

    private void openMytv() {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage(MYTV_PKG);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(intent);
            }
        } catch (Throwable ignored) {}
        finish();
    }

    private boolean detectGlobalIpv6() {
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
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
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
        // Optional manual override: /sdcard/tvbox/region.txt containing "城市,省份" (e.g. "成都,四川")
        try {
            File override = new File(Environment.getExternalStorageDirectory(), "tvbox/region.txt");
            if (override.exists() && override.isFile()) {
                try (BufferedReader br = new BufferedReader(new FileReader(override))) {
                    String line = br.readLine();
                    if (line != null && !line.trim().isEmpty()) {
                        String[] parts = line.trim().replace("，", ",").split(",");
                        String c = normalizeRegionName(parts[0]);
                        String p = parts.length > 1 ? normalizeRegionName(parts[1]) : c;
                        if (!c.isEmpty() || !p.isEmpty()) {
                            return new GeoInfo(p, c, "manual");
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 1. ipip.net (native Chinese)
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
                    if (!prov.isEmpty() || !city.isEmpty()) {
                        return new GeoInfo(prov, city, "ipip.net");
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 2. pconline (GBK)
        try {
            String body = fetchBytesAsString("https://whois.pconline.com.cn/ipJson.jsp?json=true", 3500, Proxy.NO_PROXY, Charset.forName("GBK"));
            if (body != null) {
                JSONObject json = new JSONObject(body);
                String prov = normalizeRegionName(json.optString("pro", ""));
                String city = normalizeRegionName(json.optString("city", ""));
                if (city.isEmpty()) city = prov;
                if (!prov.isEmpty() || !city.isEmpty()) {
                    return new GeoInfo(prov, city, "pconline");
                }
            }
        } catch (Throwable ignored) {}

        // 3. ip-api.com fallback
        try {
            String body = fetchBytesAsString("http://ip-api.com/json/?lang=zh-CN", 3500, null, StandardCharsets.UTF_8);
            if (body != null) {
                JSONObject json = new JSONObject(body);
                if ("success".equals(json.optString("status"))
                        && ("CN".equals(json.optString("countryCode")) || "中国".equals(json.optString("country")))) {
                    String prov = mapEnglishRegion(json.optString("regionName", ""));
                    String city = mapEnglishRegion(json.optString("city", ""));
                    if (city.isEmpty()) city = prov;
                    if (!prov.isEmpty() || !city.isEmpty()) {
                        return new GeoInfo(prov, city, "ip-api");
                    }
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
            openMytvBtn.setEnabled(false);
            statusText.setTextColor(Color.parseColor("#67E8F9"));
        });
        new Thread(this::runUpdatePipeline).start();
    }

    private void runUpdatePipeline() {
        long t0 = System.currentTimeMillis();
        try {
            final boolean hasIpv6 = detectGlobalIpv6();
            final String netMode = hasIpv6 ? "IPv4 + IPv6 双栈" : "纯 IPv4";
            final GeoInfo geo = detectUserGeo();

            ui.post(() -> {
                titleText.setText("MYTV 直播源测速更新 · " + netMode);
                subtitleText.setText("央视 + 省级卫视 + " + geo.groupName + " · " + (hasIpv6 ? "IPv6 优先 / " : "") + "每台最多 3 条线路");
            });

            List<Object[]> activeSources = new ArrayList<>();
            for (Object[] src : SOURCES) {
                boolean v6Only = (Boolean) src[2];
                if (v6Only && !hasIpv6) continue;
                activeSources.add(src);
            }

            setStatus("1/3 正在拉取公开直播源列表...", "0/" + activeSources.size(), 5);
            appendLog("检测到电视网络：" + netMode + "（地区："
                    + (geo.province.isEmpty() ? "未知" : geo.province) + " "
                    + (geo.city.isEmpty() ? "" : geo.city)
                    + "，来源：" + geo.source + "）");
            appendLog("开始拉取 " + activeSources.size() + " 个公开直播源...");

            final List<Entry> allCandidates = Collections.synchronizedList(new ArrayList<Entry>());
            final Set<String> seenUrl = ConcurrentHashMap.newKeySet();
            final AtomicInteger fetchedCount = new AtomicInteger(0);
            ExecutorService fetchPool = Executors.newFixedThreadPool(6);
            CountDownLatch fetchLatch = new CountDownLatch(activeSources.size());

            for (final Object[] src : activeSources) {
                final String tag = (String) src[0];
                final String url = (String) src[1];
                fetchPool.submit(() -> {
                    try {
                        if (cancelled) return;
                        String body = fetchTextWithFallback(url, 6000);
                        if (body != null && !body.isEmpty()) {
                            List<Entry> parsed = parseM3u(body, tag, hasIpv6, geo);
                            int added = 0;
                            for (Entry e : parsed) {
                                if (seenUrl.add(e.url)) {
                                    allCandidates.add(e);
                                    added++;
                                }
                            }
                            appendLog("[OK] " + tag + "：匹配 " + parsed.size() + " 条，新增 " + added + " 条");
                        } else {
                            appendLog("[--] " + tag + "：拉取失败或为空");
                        }
                    } catch (Throwable ex) {
                        appendLog("[--] " + tag + "：" + ex.getClass().getSimpleName());
                    } finally {
                        int done = fetchedCount.incrementAndGet();
                        int p = 5 + (int) (done * 20.0 / activeSources.size());
                        setStatus("1/3 正在拉取公开直播源列表...", done + "/" + activeSources.size(), p);
                        fetchLatch.countDown();
                    }
                });
            }
            fetchLatch.await(45, TimeUnit.SECONDS);
            fetchPool.shutdownNow();

            if (cancelled) return;

            if (hasIpv6) {
                Collections.sort(allCandidates, new Comparator<Entry>() {
                    @Override
                    public int compare(Entry a, Entry b) {
                        return Integer.compare(b.isIpv6Literal ? 1 : 0, a.isIpv6Literal ? 1 : 0);
                    }
                });
            }

            Map<String, Integer> capMap = new HashMap<>();
            List<Entry> capped = new ArrayList<>();
            for (Entry e : allCandidates) {
                int c = capMap.containsKey(e.normName) ? capMap.get(e.normName) : 0;
                if (c < MAX_CANDIDATES_PER_CHANNEL) {
                    capMap.put(e.normName, c + 1);
                    capped.add(e);
                }
            }

            if (capped.isEmpty()) {
                fail("未能拉取到任何可用候选源，请检查电视网络连接或系统代理");
                return;
            }

            appendLog("候选汇总：" + capped.size() + " 条（去重总 " + allCandidates.size() + " 条），启动 " + PROBE_THREADS + " 线程真实分片测速...");
            setStatus("2/3 正在电视本地直连测速（" + netMode + "）...", "0/" + capped.size(), 25);

            final List<Entry> alive = Collections.synchronizedList(new ArrayList<Entry>());
            final AtomicInteger probed = new AtomicInteger(0);
            final AtomicInteger aliveV6 = new AtomicInteger(0);
            final int totalCand = capped.size();
            final Map<String, Boolean> hostIpv4Cache = new ConcurrentHashMap<>();
            final Map<String, Boolean> hostIpv6Cache = new ConcurrentHashMap<>();

            ExecutorService probePool = Executors.newFixedThreadPool(PROBE_THREADS);
            CountDownLatch probeLatch = new CountDownLatch(totalCand);
            for (final Entry e : capped) {
                probePool.submit(() -> {
                    try {
                        if (cancelled) return;
                        long ms = deepProbeDualStack(e.url, hasIpv6, hostIpv4Cache);
                        if (ms > 0) {
                            e.ms = ms;
                            if (hasIpv6 && !e.isIpv6Literal) {
                                e.isIpv6Literal = hasIpv6Host(e.url, hostIpv6Cache);
                            }
                            alive.add(e);
                            if (e.isIpv6Literal) {
                                aliveV6.incrementAndGet();
                            }
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        int d = probed.incrementAndGet();
                        if (d % 15 == 0 || d == totalCand) {
                            int p = 25 + (int) (d * 65.0 / totalCand);
                            setStatus("2/3 正在电视本地直连测速（" + netMode + "）...",
                                    d + "/" + totalCand + " · 可用 " + alive.size(), p);
                        }
                        probeLatch.countDown();
                    }
                });
            }
            probeLatch.await(150, TimeUnit.SECONDS);
            probePool.shutdownNow();

            if (cancelled) return;
            appendLog("测速完成：可用 " + alive.size() + " 条线路（含直连 IPv6 线路 " + aliveV6.get() + " 条）");

            if (alive.isEmpty()) {
                fail("测速完成但未找到可用线路，已保留原有直播源文件");
                return;
            }

            Map<String, List<Entry>> byName = new HashMap<>();
            for (Entry e : alive) {
                List<Entry> list = byName.get(e.normName);
                if (list == null) {
                    list = new ArrayList<>();
                    byName.put(e.normName, list);
                }
                list.add(e);
            }

            List<List<Entry>> sortedGroups = new ArrayList<>(byName.values());
            for (List<Entry> list : sortedGroups) {
                Collections.sort(list, new Comparator<Entry>() {
                    @Override
                    public int compare(Entry a, Entry b) {
                        if (hasIpv6) {
                            int v6Diff = Integer.compare(b.isIpv6Literal ? 1 : 0, a.isIpv6Literal ? 1 : 0);
                            if (v6Diff != 0) return v6Diff;
                        }
                        return Long.compare(a.ms, b.ms);
                    }
                });
            }
            Collections.sort(sortedGroups, new Comparator<List<Entry>>() {
                @Override
                public int compare(List<Entry> a, List<Entry> b) {
                    int cmp = Integer.compare(a.get(0).sortKey, b.get(0).sortKey);
                    if (cmp != 0) return cmp;
                    return a.get(0).normName.compareTo(b.get(0).normName);
                }
            });

            StringBuilder m3u = new StringBuilder();
            m3u.append("#EXTM3U x-tvg-url=\"").append(EPG_URL).append("\"\n");

            int uniqueCh = 0;
            int totalLinks = 0;
            int cctv = 0, ws = 0, local = 0, multi = 0, finalV6 = 0;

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
                        m3u.append(item.url.trim()).append('\n');
                        if (item.isIpv6Literal) finalV6++;
                        totalLinks++;
                        kept++;
                        if (kept >= MAX_PER_CHANNEL) break;
                    }
                }
                if (kept > 0) {
                    uniqueCh++;
                    if (kept > 1) multi++;
                    if ("央视频道".equals(safeGroup)) cctv++;
                    else if ("省级卫视".equals(safeGroup)) ws++;
                    else local++;
                }
            }

            setStatus("3/3 正在写入 /sdcard/tvbox/live.m3u 并同步 MYTV...", uniqueCh + " 台 / " + totalLinks + " 线", 92);
            File tvboxDir = new File(Environment.getExternalStorageDirectory(), "tvbox");
            if (!tvboxDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tvboxDir.mkdirs();
            }

            File m3uFile = new File(tvboxDir, "live.m3u");
            writeAtomicUtf8(m3uFile, m3u.toString());
            appendLog("[OK] 已写入 " + m3uFile.getAbsolutePath() + "（仅配置 MYTV）");

            boolean apiSynced = trySyncMytvApi(uniqueCh, m3uFile.getAbsolutePath());
            if (apiSynced) {
                appendLog("[OK] 已通过 MYTV 本机接口 (10591) 实时同步配置并默认直进直播！");
            } else {
                appendLog("[i] MYTV 当前未在后台运行，下次打开会自动读取最新 live.m3u");
            }

            long secs = Math.max(1, (System.currentTimeMillis() - t0) / 1000);
            String summary = "更新成功：" + uniqueCh + " 台 / " + totalLinks + " 条线路（IPv6 " + finalV6 + " 条 · " + secs + " 秒）";
            appendLog("  央视 " + cctv + " 台 · 卫视 " + ws + " 台 · " + geo.groupName + " " + local + " 台 · 多源备份 " + multi + " 台");
            appendLog("  3 秒后自动打开 MYTV（按返回键或「关闭」可取消）...");

            ui.post(() -> {
                statusText.setTextColor(Color.parseColor("#4ADE80"));
                statusText.setText(summary);
                countText.setText("100%");
                progressBar.setProgress(100);
                openMytvBtn.setEnabled(true);
                retryBtn.setEnabled(true);
                openMytvBtn.requestFocus();
                autoLaunchTask = this::openMytv;
                ui.postDelayed(autoLaunchTask, 3000L);
            });
        } catch (Throwable e) {
            fail("更新异常：" + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
        } finally {
            running = false;
        }
    }

    private void writeAtomicUtf8(File target, String content) throws Exception {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        }
        if (target.exists()) {
            //noinspection ResultOfMethodCallIgnored
            target.delete();
        }
        if (!tmp.renameTo(target)) {
            try (FileOutputStream fos = new FileOutputStream(target)) {
                fos.write(content.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private boolean trySyncMytvApi(int chCount, String m3uPath) {
        HttpURLConnection conn = null;
        HttpURLConnection post = null;
        try {
            URL url = new URL(MYTV_API);
            conn = (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
            conn.setConnectTimeout(1500);
            conn.setReadTimeout(2500);
            if (conn.getResponseCode() != 200) return false;
            String raw;
            try (InputStream is = conn.getInputStream();
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) != -1) {
                    bos.write(buf, 0, n);
                }
                raw = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            }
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
            srcObj.put("name", "本地双栈优选源(" + chCount + "台)");
            srcObj.put("url", m3uPath);
            srcObj.put("sourceType", 1);
            srcObj.put("epg", EPG_URL);

            JSONArray newArr = new JSONArray();
            newArr.put(srcObj);
            if (oldArr != null) {
                for (int i = 0; i < oldArr.length(); i++) {
                    JSONObject item = oldArr.optJSONObject(i);
                    if (item != null && !m3uPath.equals(item.optString("url"))) {
                        newArr.put(item);
                    }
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
            // Default to launching straight into live playback (elder-friendly)
            cfg.put("appStartupScreen", "Live");

            byte[] payload = cfg.toString().getBytes(StandardCharsets.UTF_8);
            post = (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
            post.setRequestMethod("POST");
            post.setDoOutput(true);
            post.setConnectTimeout(2000);
            post.setReadTimeout(3000);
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

    private void fail(String msg) {
        appendLog("[!] " + msg);
        ui.post(() -> {
            statusText.setTextColor(Color.parseColor("#F87171"));
            statusText.setText(msg);
            retryBtn.setEnabled(true);
            openMytvBtn.setEnabled(true);
            retryBtn.requestFocus();
        });
    }

    private String fetchTextWithFallback(String urlStr, int timeoutMs) {
        // 1. Respect system HTTP proxy (if configured)
        String r = fetchBytesAsString(urlStr, timeoutMs, null, StandardCharsets.UTF_8);
        if (r != null && !r.isEmpty()) return r;
        // 2. Direct fallback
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
                int n;
                int total = 0;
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

    private boolean hasIpv6Host(String urlStr, Map<String, Boolean> cache) {
        if (LITERAL_IPV6.matcher(urlStr).find()) return true;
        String host;
        try {
            host = new URL(urlStr).getHost();
        } catch (Throwable e) {
            return false;
        }
        if (host == null || host.isEmpty()) return false;
        if (host.indexOf(':') >= 0) return true;
        Boolean cached = cache.get(host);
        if (cached != null) return cached;
        boolean ok = false;
        try {
            for (InetAddress addr : InetAddress.getAllByName(host)) {
                if (addr instanceof Inet6Address && !addr.isLoopbackAddress() && !addr.isLinkLocalAddress()) {
                    ok = true;
                    break;
                }
            }
        } catch (Throwable ignored) {}
        cache.put(host, ok);
        return ok;
    }

    private boolean hasIpv4Host(String urlStr, Map<String, Boolean> cache) {
        if (LITERAL_IPV6.matcher(urlStr).find()) return false;
        String host;
        try {
            host = new URL(urlStr).getHost();
        } catch (Throwable e) {
            return false;
        }
        if (host == null || host.isEmpty()) return false;
        if (host.indexOf(':') >= 0) return false;
        Boolean cached = cache.get(host);
        if (cached != null) return cached;
        boolean ok = false;
        try {
            for (InetAddress addr : InetAddress.getAllByName(host)) {
                if (addr instanceof Inet4Address) {
                    ok = true;
                    break;
                }
            }
        } catch (Throwable ignored) {}
        cache.put(host, ok);
        return ok;
    }

    private long deepProbeDualStack(String urlStr, boolean hasIpv6, Map<String, Boolean> hostIpv4Cache) {
        long start = System.currentTimeMillis();
        HttpURLConnection conn = null;
        HttpURLConnection segConn = null;
        try {
            if (!hasIpv6 && !hasIpv4Host(urlStr, hostIpv4Cache)) return -1;
            URL u = new URL(urlStr);
            conn = (HttpURLConnection) u.openConnection(Proxy.NO_PROXY);
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            conn.setRequestProperty("User-Agent", "Mytv.Android/3.0 (Linux; Android TV)");
            applySsl(conn);
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return -1;
            URL finalUrl = conn.getURL();
            if (!hasIpv6 && LITERAL_IPV6.matcher(finalUrl.toString()).find()) return -1;

            String ct = conn.getContentType();
            String ctLow = ct != null ? ct.toLowerCase(Locale.US) : "";
            if (ctLow.contains("text/html")) return -1;

            if (ctLow.contains("mpegurl") || urlStr.toLowerCase(Locale.US).contains(".m3u8")) {
                String text;
                try (InputStream is = conn.getInputStream();
                     ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[4096];
                    int n, total = 0;
                    while ((n = is.read(buf)) != -1 && total < 65536) {
                        bos.write(buf, 0, n);
                        total += n;
                    }
                    text = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                }
                if (!text.contains("#EXTM3U")) return -1;
                String segLine = null;
                for (String raw : text.split("\\r?\\n")) {
                    String s = raw.trim();
                    if (!s.isEmpty() && !s.startsWith("#")) {
                        segLine = s;
                        break;
                    }
                }
                if (segLine == null) return -1;
                URL segUrl = new URL(finalUrl, segLine);
                if (!hasIpv6 && !hasIpv4Host(segUrl.toString(), hostIpv4Cache)) return -1;
                segConn = (HttpURLConnection) segUrl.openConnection(Proxy.NO_PROXY);
                segConn.setInstanceFollowRedirects(true);
                segConn.setConnectTimeout(2200);
                segConn.setReadTimeout(2200);
                segConn.setRequestProperty("User-Agent", "Mytv.Android/3.0 (Linux; Android TV)");
                applySsl(segConn);
                int segCode = segConn.getResponseCode();
                if (segCode < 200 || segCode >= 300) return -1;
                if (!hasIpv6 && LITERAL_IPV6.matcher(segConn.getURL().toString()).find()) return -1;
                try (InputStream sis = segConn.getInputStream()) {
                    byte[] b = new byte[256];
                    int got = sis.read(b);
                    if (got < 16) return -1;
                }
                return Math.max(1, System.currentTimeMillis() - start);
            } else {
                try (InputStream is = conn.getInputStream()) {
                    byte[] b = new byte[2048];
                    int total = 0;
                    while (total < 1024) {
                        int n = is.read(b);
                        if (n <= 0) break;
                        total += n;
                    }
                    if (total < 1024) return -1;
                }
                return Math.max(1, System.currentTimeMillis() - start);
            }
        } catch (Throwable ignored) {
            return -1;
        } finally {
            if (segConn != null) segConn.disconnect();
            if (conn != null) conn.disconnect();
        }
    }

    private List<Entry> parseM3u(String text, String sourceTag, boolean hasIpv6, GeoInfo geo) {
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
                    if (!line.contains(";") && (hasIpv6 || !LITERAL_IPV6.matcher(line).find())) {
                        Entry e = classify(name, line, sourceTag, geo);
                        if (e != null) out.add(e);
                    }
                    pendingInfo = null;
                }
            } else if (!line.startsWith("#") && line.contains(",http")) {
                int idx = line.indexOf(",http");
                String name = line.substring(0, idx).trim();
                String url = line.substring(idx + 1).split("#")[0].trim();
                if ((url.startsWith("http://") || url.startsWith("https://"))
                        && !url.contains(";") && (hasIpv6 || !LITERAL_IPV6.matcher(url).find())) {
                    Entry e = classify(name, url, sourceTag, geo);
                    if (e != null) out.add(e);
                }
            }
        }
        return out;
    }

    private String cleanLocalName(String raw) {
        String s = BRACKET_PATTERN.matcher(raw).replaceAll("");
        s = SUFFIX_PATTERN.matcher(s).replaceAll("");
        s = s.replace(",", "").replaceAll("\\s+", "").trim();
        return s;
    }

    private Entry classify(String rawName, String url, String sourceTag, GeoInfo geo) {
        String n = rawName.trim();
        String up = n.toUpperCase(Locale.US).replaceAll("\\s+", "");

        Matcher m = CCTV_PATTERN.matcher(up);
        if (m.find()) {
            String num = m.group(1).toUpperCase(Locale.US);
            Integer order = CCTV_ORDER.get(num);
            return new Entry("央视频道", "CCTV" + num, order != null ? order : 99, url, sourceTag);
        }
        if (up.startsWith("CGTN")) {
            String nm = cleanLocalName(n);
            return new Entry("央视频道", nm.isEmpty() ? n.replace(",", "") : nm, 50, url, sourceTag);
        }
        for (int i = 0; i < WEISHI_LIST.length; i++) {
            String w = WEISHI_LIST[i];
            String shortW = w.replace("卫视", "");
            if (n.contains(w) || (n.contains(shortW) && n.contains("卫视"))) {
                return new Entry("省级卫视", w, 100 + i, url, sourceTag);
            }
        }

        if (!geo.city.isEmpty() || !geo.province.isEmpty()) {
            String cleaned = cleanLocalName(n);
            if (cleaned.isEmpty() || cleaned.length() > 16) return null;
            if (geo.city.length() >= 2) {
                if (cleaned.contains(geo.city)) {
                    return new Entry(geo.groupName, cleaned, 200, url, sourceTag);
                }
                if (geo.cityExtras != null) {
                    for (int i = 0; i < geo.cityExtras.length; i++) {
                        if (cleaned.toUpperCase(Locale.US).contains(geo.cityExtras[i].toUpperCase(Locale.US))) {
                            return new Entry(geo.groupName, cleaned, 210 + i, url, sourceTag);
                        }
                    }
                }
            }
            if (geo.province.length() >= 2) {
                if (cleaned.contains(geo.province)) {
                    return new Entry(geo.groupName, cleaned, 250, url, sourceTag);
                }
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
