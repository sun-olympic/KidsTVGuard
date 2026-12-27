package cn.home.tvguard;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

enum Screen {
    UNKNOWN, OTHER, HOME, SHORT,
    NAV("导航管理"), INSTALL("应用商店与安装"), SETTINGS("系统设置"), CAST("无线投屏");

    static final String DESK = "com.mitv.tvhome";
    static final String EDITOR = DESK + ".app.tabsort.TabSortActivity";
    static final String SETTINGS_PACKAGE = "com.xiaomi.mitv.settings";
    static final Screen[] OPTIONS = {INSTALL, SETTINGS, CAST};
    final String label;
    Screen() { this(null); }
    Screen(String label) { this.label = label; }
    boolean protectedPage() { return label != null; }
    String key() { return "protect_" + name(); }

    static Screen classify(String pkg, String cls) {
        if (pkg == null || cls == null || cls.isEmpty()) return UNKNOWN;
        if (cls.startsWith(".")) cls = pkg + cls;
        switch (pkg) {
            case DESK:
                if (EDITOR.equals(cls) || (DESK+".app.tabsort.TabSortGuideActivity").equals(cls)) return NAV;
                if (cls.equals(DESK+".MainActivityUserMode") || cls.equals(DESK+".MainActivity")) return HOME;
                if (cls.equals(DESK+".AppStoreActivity") ||
                    cls.equals(DESK+".activity.MyAppStoreStandaloneActivity") ||
                    cls.equals(DESK+".DownloadTipsActivity") ||
                    cls.equals(DESK+".ThirdAppInstallerActivity")) return INSTALL;
                return OTHER;
            case "com.xiaomi.mitv.appstore":
                return INSTALL;
            case "com.android.packageinstaller":
            case "com.google.android.packageinstaller":
            case "com.miui.packageinstaller":
            case "com.xiaomi.mitv.packageinstaller":
                // Never block permission dialogs, uninstall, or recovery paths.
                return cls.endsWith(".PackageInstallerActivity") || cls.endsWith(".InstallStart")
                    || cls.endsWith(".InstallStaging") || cls.endsWith(".InstallAppProgress")
                    || cls.endsWith(".InstallInstalling") ? INSTALL : OTHER;
            case SETTINGS_PACKAGE:
                if (cls.startsWith(pkg+".installation.") || cls.startsWith(pkg+".upgrade.")
                    || cls.endsWith(".CaptivePortalClientActivity") || cls.endsWith(".AddRemoteActivity"))
                    return OTHER;
                return SETTINGS;
            case "com.android.settings":
                return cls.equals(pkg+".Settings") || cls.startsWith(pkg+".Settings$")
                    || cls.equals(pkg+".SubSettings") ? SETTINGS : OTHER;
            case "com.xiaomi.mitv.tvmanager":
                return cls.startsWith("com.xiaomi.mitv.quickmirror_tvm.") ? CAST : OTHER;
            case "com.mi.miplay.mitvupnpsink":
                return cls.equals(pkg+".MediaRendererActivity") ? CAST : OTHER;
            case "com.duokan.airkan.tvbox":
            case "com.xiaomi.miplay":
            case "com.hpplay.happycast":
                return CAST;
            default: return OTHER;
        }
    }

    private static final Pattern TOP = Pattern.compile(
        "\\bu[0-9]+\\s+([a-zA-Z0-9_.]+)/([a-zA-Z0-9_.$]+)(?:\\s|\\})");
    // The main settings panel is a full-screen TYPE_SYSTEM_DIALOG on MiTV 4A.
    // Once our PIN overlay takes focus, track the panel surface behind it instead.
    static Screen foreground(BufferedReader reader) throws IOException {
        Screen fallback = UNKNOWN;
        boolean panel = false, full = false, visible = false, settingsShown = false;
        boolean settingsFocus = false, guardFocus = false;
        for (String line; (line=reader.readLine()) != null; ) {
            if (line.contains("Window #") && line.contains("Window{")) {
                panel = line.contains(" "+SETTINGS_PACKAGE+"}:");
                full = visible = false;
            } else if (panel && line.contains("mAttrs=")) {
                full = line.contains("ty=2008 ") && line.contains("fillxfill");
            } else if (panel && line.contains("mViewVisibility=")) {
                visible = line.contains("mViewVisibility=0x0 ");
            } else if (panel && full && visible && line.contains("mHasSurface=true")) {
                settingsShown = true;
            }
            if (line.contains("mCurrentFocus=")) {
                settingsFocus = line.contains(" "+SETTINGS_PACKAGE+"}");
                guardFocus = line.contains(" TVGuardPIN}");
            }
            if (!(line.contains("mResumedActivity") || line.contains("mFocusedActivity")
                    || line.contains("topResumedActivity") || line.contains("mFocusedApp="))) continue;
            Matcher m = TOP.matcher(line);
            if (m.find()) fallback = classify(m.group(1),m.group(2));
        }
        if (settingsFocus || (guardFocus && settingsShown)) return SETTINGS;
        return fallback;
    }

    static Screen parse(BufferedReader reader) throws IOException {
        boolean home = false;
        for (String line; (line=reader.readLine()) != null; ) {
            if (line.contains("Permission Denial") || line.contains("Permission denied")) return UNKNOWN;
            if (line.startsWith("  ACTIVITY ")) {
                if (home) break;
                String component = line.substring(11).split(" ",2)[0];
                int slash = component.indexOf('/');
                if (slash <= 0) return UNKNOWN;
                Screen page = classify(component.substring(0,slash),component.substring(slash+1));
                if (page != HOME) return page;
                home = true;
            }
            if (home && line.contains("mCode='bilibili_short_movie'vis='true'")) return SHORT;
        }
        return home ? HOME : OTHER;
    }
}
