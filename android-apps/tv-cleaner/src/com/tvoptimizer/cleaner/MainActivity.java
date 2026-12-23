package com.tvoptimizer.cleaner;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Universal non-root Android TV background memory cleaner (Android 5.0+, API 21+).
 * Dynamically protects the active HOME launcher, default IME, enabled accessibility
 * services, and major Smart TV system/casting/voice packages (Xiaomi/Redmi, Hisense,
 * TCL, Skyworth, Google TV, Aerial TV, LiteCast).
 */
public class MainActivity extends Activity {
    private static final Set<String> EXACT_WHITELIST = new HashSet<>(Arrays.asList(
            "com.tvoptimizer.cleaner",
            "com.tvoptimizer.mytvupdater",
            "app.orchard.tv",
            "io.github.litecast",
            // Generic Android / Google TV
            "com.android.systemui",
            "com.android.settings",
            "com.google.android.tvlauncher",
            // Xiaomi / Redmi
            "com.mitv.tvhome",
            "com.mitv.tvhome.atv",
            "com.xiaomi.mitv.appstore",
            "com.xiaomi.smarthome.tv.service",
            "com.xiaomi.mitv.tvmanager",
            "com.xiaomi.voicecontrol",
            "com.xiaomi.mitv.settings",
            "com.xiaomi.mitv.systemui",
            "com.xiaomi.mitv.remotecontroller.service",
            "com.xiaomi.miplay",
            "com.xiaomi.mitv.smartshare",
            "com.duokan.airkan.tvbox",
            "com.xiaomi.mi_connect_service",
            "com.droidlogic.tvinput",
            "com.xiaomi.mitv.tvplayer",
            // Hisense / Vidda
            "com.jamdeo.tv.livetv",
            "com.jamdeo.tv.vod",
            "com.hisense.tv.launcher",
            "com.hisense.tv.input",
            // TCL / FFalcon
            "com.tcl.tv",
            "com.tcl.settings",
            "com.tcl.cyberui",
            "com.tcl.launcher",
            // Skyworth / Coocaa
            "com.tianci.setting",
            "com.tianci.movieplatform",
            "com.coocaa.os.launcher",
            // Common TV IME
            "com.sohu.inputmethod.sogou.tv"
    ));

    private static final String[] KEYWORD_WHITELIST = new String[]{
            "wifi", "network", "settings", "systemui", "bluetooth",
            "tvinput", "hdmi", "remotecontroller", "inputmethod", "sogou",
            "voice", "assistant", "miplay", "smartshare", "airkan",
            "orchard", "litecast", "launcher", "leanback", "miracast",
            "dlna", "droidlogic", "amlogic", "hisilicon", "mediatek",
            "realtek", "mstar"
    };

    private TextView hudTitle;
    private TextView hudSub;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean closing = false;

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private Set<String> collectDynamicWhitelist(PackageManager pm) {
        Set<String> dyn = new HashSet<>(EXACT_WHITELIST);
        // 1. Default HOME launcher
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                dyn.add(ri.activityInfo.packageName);
            }
        } catch (Throwable ignored) {}

        // 2. Default input method
        try {
            String ime = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (ime != null && !ime.isEmpty()) {
                int slash = ime.indexOf('/');
                dyn.add(slash > 0 ? ime.substring(0, slash) : ime);
            }
        } catch (Throwable ignored) {}

        // 3. Enabled accessibility services (e.g., launcher guard, voice assistant)
        try {
            String acc = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (acc != null && !acc.isEmpty()) {
                for (String item : acc.split(":")) {
                    int slash = item.indexOf('/');
                    String pkg = slash > 0 ? item.substring(0, slash) : item;
                    if (!pkg.isEmpty()) dyn.add(pkg.trim());
                }
            }
        } catch (Throwable ignored) {}

        return dyn;
    }

    private boolean isProtected(String pkg, Set<String> dynWhitelist) {
        if (pkg == null || pkg.isEmpty()) return true;
        if (dynWhitelist.contains(pkg)) return true;
        String low = pkg.toLowerCase(Locale.US);
        for (String kw : KEYWORD_WHITELIST) {
            if (low.contains(kw)) return true;
        }
        return false;
    }

    private int getAvailMb(ActivityManager am) {
        try {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return (int) (mi.availMem / (1024L * 1024L));
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private Set<String> getRunningPackages(ActivityManager am) {
        Set<String> set = new HashSet<>();
        try {
            List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
            if (procs != null) {
                for (ActivityManager.RunningAppProcessInfo p : procs) {
                    if (p.pkgList != null) {
                        for (String pkg : p.pkgList) {
                            if (pkg != null && !pkg.isEmpty()) {
                                set.add(pkg);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return set;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER_HORIZONTAL);
        pill.setPadding(dp(28), dp(14), dp(28), dp(14));

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(Color.parseColor("#E60F172A"));
        bg.setStroke(dp(1), Color.parseColor("#5534D399"));
        pill.setBackground(bg);
        pill.setElevation(dp(8));

        hudTitle = new TextView(this);
        hudTitle.setText("正在清理后台缓存...");
        hudTitle.setTextColor(Color.WHITE);
        hudTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        hudTitle.setTypeface(Typeface.DEFAULT_BOLD);
        hudTitle.setGravity(Gravity.CENTER);
        hudTitle.setSingleLine(true);
        hudTitle.setMaxLines(1);
        pill.addView(hudTitle, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        hudSub = new TextView(this);
        hudSub.setText("免 Root 通用清理 · 自动保护桌面、投屏、语音与输入法");
        hudSub.setTextColor(Color.parseColor("#94E2D5"));
        hudSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hudSub.setGravity(Gravity.CENTER);
        hudSub.setSingleLine(true);
        hudSub.setMaxLines(1);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        pill.addView(hudSub, subLp);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(48);
        root.addView(pill, lp);

        setContentView(root);

        new Thread(new Runnable() {
            @Override
            public void run() {
                String title;
                String sub = "免 Root 温和清理 · 桌面/投屏/语音/输入法已保留";
                boolean isError = false;
                try {
                    ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                    PackageManager pm = getPackageManager();
                    if (am == null) {
                        throw new IllegalStateException("系统服务不可用");
                    }

                    Set<String> dynWhitelist = collectDynamicWhitelist(pm);
                    int beforeMb = getAvailMb(am);
                    Set<String> runningBefore = getRunningPackages(am);
                    Set<String> candidates = new HashSet<>();

                    List<ApplicationInfo> installed = pm.getInstalledApplications(0);
                    if (installed != null) {
                        for (ApplicationInfo ai : installed) {
                            String pkg = ai.packageName;
                            if (isProtected(pkg, dynWhitelist)) continue;
                            boolean isThirdParty = (ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0
                                    || (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
                            if (isThirdParty || runningBefore.contains(pkg)) {
                                candidates.add(pkg);
                            }
                        }
                    }
                    for (String pkg : runningBefore) {
                        if (!isProtected(pkg, dynWhitelist)) {
                            candidates.add(pkg);
                        }
                    }

                    int targeted = 0;
                    for (String pkg : candidates) {
                        try {
                            am.killBackgroundProcesses(pkg);
                            targeted++;
                        } catch (Throwable ignored) {}
                    }

                    Thread.sleep(900L);

                    Set<String> runningAfter = getRunningPackages(am);
                    int stoppedCount = 0;
                    for (String pkg : runningBefore) {
                        if (!isProtected(pkg, dynWhitelist) && !runningAfter.contains(pkg)) {
                            stoppedCount++;
                        }
                    }

                    int afterMb = getAvailMb(am);
                    int freedMb = (beforeMb >= 0 && afterMb >= 0) ? Math.max(0, afterMb - beforeMb) : 0;

                    if (stoppedCount > 0 && beforeMb >= 0 && afterMb >= 0) {
                        title = "[OK] 已清理 " + stoppedCount + " 个后台 · 可用内存 "
                                + beforeMb + "→" + afterMb + " MB (+" + freedMb + " MB)";
                    } else if (freedMb > 0 && beforeMb >= 0 && afterMb >= 0) {
                        title = "[OK] 已释放后台缓存 · 可用内存 "
                                + beforeMb + "→" + afterMb + " MB (+" + freedMb + " MB)";
                    } else if (afterMb >= 0) {
                        title = "[OK] 后台已很干净（扫描 " + targeted + " 项）· 可用 " + afterMb + " MB";
                    } else {
                        title = "[OK] 已温和清理 " + targeted + " 个应用后台缓存";
                    }
                } catch (Throwable e) {
                    title = "清理失败：" + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
                    isError = true;
                }

                final String fTitle = title;
                final String fSub = sub;
                final boolean fErr = isError;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (closing) return;
                        hudTitle.setTextColor(Color.parseColor(fErr ? "#FCA5A5" : "#6EE7B7"));
                        hudTitle.setText(fTitle);
                        hudSub.setText(fSub);
                        hudTitle.requestLayout();
                        hudSub.requestLayout();
                        if (hudTitle.getParent() != null) {
                            hudTitle.getParent().requestLayout();
                        }
                        ui.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                closing = true;
                                finishAndRemoveTask();
                            }
                        }, 2200L);
                    }
                });
            }
        }).start();
    }
}
