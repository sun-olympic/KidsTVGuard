package cn.home.tvguard;

import java.io.*;
public class ScreenTest {
    static final String HOME = "TASK com.mitv.tvhome id=1218\n  ACTIVITY com.mitv.tvhome/.MainActivityUserMode 5fd40d8 pid=3275\n";
    static final String SHORT = "            PageWithLoaderFragment{@128701486'mCode='bilibili_short_movie'vis='true'}\n";
    static final String CACHED = "            PageWithLoaderFragment{@128701486'mCode='bilibili_short_movie'vis='false'}\n";
    static final String OTHER = "            PageWithLoaderFragment{@68357850'mCode='stream_free_channel_new'vis='true'}\n";
    static Screen parse(String s) throws IOException{
        return Screen.parse(new BufferedReader(new StringReader(s)));
    }
    static void expect(Screen value,String s) throws IOException{
        Screen result=parse(s);
        if(result!=value)throw new AssertionError(value+" != "+result);
    }
    static Screen replay() throws IOException{
        expect(Screen.NAV,"  ACTIVITY com.mitv.tvhome/.app.tabsort.TabSortActivity a150b58 pid=3275\n");
        expect(Screen.HOME,HOME+CACHED+OTHER);
        expect(Screen.HOME,HOME+OTHER+"mTag=android:switcher:2131364508:bilibili_short_movie\n");
        expect(Screen.HOME,HOME+OTHER+"PageWithLoaderFragment{@1'mCode='kids_older'vis='true'}\n");
        expect(Screen.HOME,HOME+OTHER+"PageWithLoaderFragment{@1'mCode='documentary'vis='true'}\n");
        expect(Screen.OTHER,"  ACTIVITY com.other/.Player 123 pid=4\n"+SHORT);
        expect(Screen.OTHER,"  ACTIVITY com.mitv.tvhome/.NewMyAppActivity 456 pid=5\n"+SHORT);
        expect(Screen.UNKNOWN,"Permission Denial: cannot dump");
        expect(Screen.SHORT,HOME+SHORT+OTHER);
        return parse(HOME+OTHER+SHORT);
    }
    public static void main(String[] args)throws Exception{
        if(replay()!=Screen.SHORT)throw new AssertionError();
        System.out.println("10 cases passed");
    }
}
