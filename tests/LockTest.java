package cn.home.tvguard;
import java.io.*;

public final class LockTest {
    static int n;
    static void check(boolean ok,String description){
        if(!ok)throw new AssertionError(description);
        n++;
    }
    static Screen window(String dump)throws IOException{
        return Screen.foreground(new BufferedReader(new StringReader(dump)));
    }
    static void page(Screen expected,String component)throws IOException{
        String sample=" * Hist #1: ActivityRecord{2234 u0 com.mitv.tvhome/.app.tabsort.TabSortActivity t1218}\n"
               +"     mResumedActivity: ActivityRecord{56be u0 "+component+" t42}\n";
        check(Screen.foreground(new BufferedReader(new StringReader(sample)))==expected,component);
    }
    public static void main(String[] args)throws IOException{
        page(Screen.HOME,"com.mitv.tvhome/.MainActivityUserMode");
        page(Screen.NAV,"com.mitv.tvhome/.app.tabsort.TabSortActivity");
        page(Screen.OTHER,"cn.home.tvguard/.MainActivity");
        page(Screen.OTHER,"com.mitv.tvhome/.NewMyAppActivity");
        page(Screen.OTHER,"com.mitv.tvhome/.LocalAppActivity");
        page(Screen.INSTALL,"com.mitv.tvhome/.ThirdAppInstallerActivity");
        page(Screen.INSTALL,"com.mitv.tvhome/.AppStoreActivity");
        page(Screen.INSTALL,"com.mitv.tvhome/.activity.MyAppStoreStandaloneActivity");
        page(Screen.INSTALL,"com.xiaomi.mitv.appstore/.search.SearchActivity");
        page(Screen.INSTALL,"com.android.packageinstaller/.PackageInstallerActivity");
        page(Screen.OTHER,"com.android.packageinstaller/.UninstallerActivity");
        page(Screen.OTHER,"com.android.packageinstaller/.permission.ui.GrantPermissionsActivity");
        page(Screen.OTHER,"com.xiaomi.mitv.tvmanager/.app.UninstallAppActivity");
        page(Screen.SETTINGS,"com.xiaomi.mitv.settings/.entry.MainActivity");
        page(Screen.SETTINGS,"com.xiaomi.mitv.settings/.entry.SecurityActivity");
        page(Screen.SETTINGS,"com.android.settings/.Settings$WifiSettingsActivity");
        page(Screen.OTHER,"com.xiaomi.mitv.settings/.installation.WelcomeGuideActivity");
        page(Screen.OTHER,"com.xiaomi.mitv.settings/.bluetooth.AddRemoteActivity");
        page(Screen.CAST,"com.xiaomi.mitv.tvmanager/com.xiaomi.mitv.quickmirror_tvm.QuickMirrorActivity");
        page(Screen.CAST,"com.xiaomi.mitv.tvmanager/com.xiaomi.mitv.quickmirror_tvm.WfdPlayerActivity");
        page(Screen.OTHER,"com.mitv.videoplayer/.PlayerActivity");
        page(Screen.OTHER,"com.xiaomi.mitv.tvmanager/.MainActivity");
        page(Screen.OTHER,"com.example/.PackageInstallerActivity");
        page(Screen.CAST,"com.mi.miplay.mitvupnpsink/.MediaRendererActivity");
        page(Screen.CAST,"com.duokan.airkan.tvbox/com.duokan.airkan.security.MilinkSecurityConfirmationActivity");
        page(Screen.INSTALL,"com.android.packageinstaller/.ui.PackageInstallerActivity");
        page(Screen.OTHER,"com.android.packageinstaller/.ui.PackageUninstallerActivity");
        page(Screen.OTHER,"com.android.packageinstaller/.grantpermission.GrantPermissionsActivity");
        check(Screen.foreground(new BufferedReader(new StringReader("Permission Denial")))==Screen.UNKNOWN,"missing data");
        String behind="  mFocusedApp=AppWindowToken{2a33c21 token=Token{e9aa88 ActivityRecord{47ac62b u0 com.mitv.tvhome/.MainActivityUserMode t1218}}}\n";
        String panel="  Window #3 Window{30b4f37 u0 com.xiaomi.mitv.settings}:\n"
            +"    mAttrs=WM.LayoutParams{(0,0)(fillxfill) gr=#11 sim=#30 ty=2008 fl=#1010500 pfl=0x2 fmt=1}\n"
            +"    mViewVisibility=0x0 mHaveFrame=true mObscured=true\n    mHasSurface=true mShownFrame=[0,0][1920,1080]\n";
        String focus="  mCurrentFocus=Window{30b4f37 u0 com.xiaomi.mitv.settings}\n";
        String gate="  mCurrentFocus=Window{7b44625 u0 TVGuardPIN}\n";
        check(window(panel+focus+behind)==Screen.SETTINGS,"settings panel");
        check(window(panel+gate+behind)==Screen.SETTINGS,"settings behind PIN");
        check(window(panel.replace("0x0 ","0x8 ")+gate+behind)==Screen.HOME,"hidden panel");
        check(window(panel.replace("ty=2008","ty=2003")+gate+behind)==Screen.HOME,"other system popup");
        check(window(gate+behind.replace("com.mitv.tvhome/.MainActivityUserMode","com.xiaomi.mitv.appstore/.MainActivity"))==Screen.INSTALL,"store behind PIN");
        for(Screen f:Screen.OPTIONS){
            Session s=new Session();
            s.visit(f);
            check(s.needsPin(),"locked by default");
            check(!s.allow(Screen.NAV),"stale input cannot authorize another category");
            check(s.allow(f)&&!s.needsPin(),"admitted");
            check(!s.visit(f)&&!s.needsPin(),"preserve single-session authorization");
            s.visit(Screen.NAV);
            check(s.needsPin(),"different category");
            s.visit(Screen.HOME);
            check(!s.needsPin(),"home");
            s.visit(f);
            check(s.needsPin(),"relock on reentry");
            s.visit(Screen.UNKNOWN);
            check(s.needsPin(),"transient signal loss cannot unlock");
        }
        System.out.println(n+" lock checks passed");
    }
}
