package com.automotive.swiftlauncher;

import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=27, qualifiers="w820dp-h400dp-land-mdpi")
public class MistTest {
    @Test public void navigationSideFollowsDrivePreference() {
        android.graphics.Rect screen = new android.graphics.Rect(0,0,2400,1080);
        for (int width : new int[]{720,1200,1680}) {
            android.graphics.Rect left = new android.graphics.Rect(0,0,width,1080);
            android.graphics.Rect right = new android.graphics.Rect(2400-width,0,2400,1080);
            assertEquals("right", MainActivityKt.misplacedNavigationTarget(false,right,screen));
            assertNull(MainActivityKt.misplacedNavigationTarget(false,left,screen));
            assertEquals("left", MainActivityKt.misplacedNavigationTarget(true,left,screen));
            assertNull(MainActivityKt.misplacedNavigationTarget(true,right,screen));
        }
        assertNull(MainActivityKt.misplacedNavigationTarget(true,screen,screen));
        assertNull(MainActivityKt.misplacedNavigationTarget(false,new android.graphics.Rect(0,0,2400,540),screen));
    }

    @Test public void dashboardVariants() {
        Application app = RuntimeEnvironment.getApplication();
        PreferenceHelper prefs = new PreferenceHelper(app);
        prefs.setFloatingMuteEnabled(false);
        prefs.setFloatingMutePrompted(true);
        for (int i=1; i<=7; i++) prefs.saveTileConfig(i,new TileConfig("pkg"+i,"App"+i,"app"));
        for (int grid=0; grid<4; grid++) {
            boolean left = grid%2==1;
            app.getSharedPreferences("swift_launcher_prefs",0).edit()
                .putBoolean("leftDrive",left).putBoolean("silver",grid>1).putInt("layoutIndex",grid).commit();
            try (org.robolectric.android.controller.ActivityController<MainActivity> controller=Robolectric.buildActivity(MainActivity.class).setup()) {
                MainActivity a=controller.get();
                ViewGroup panel=a.findViewById(R.id.rightPanelContainer);
                View dock=a.findViewById(R.id.togglesContainer);
                assertEquals(left, panel.getLeft()<dock.getLeft());
                if(grid>0) {
                    ViewGroup rows=(ViewGroup)panel.getChildAt(0);
                    assertEquals(new int[]{0,6,8,9}[grid], rows.getChildCount()*((ViewGroup)rows.getChildAt(0)).getChildCount());
                }
                a.findViewById(R.id.navDot).performClick();
                assertEquals(View.VISIBLE,a.findViewById(R.id.navigationPane).getVisibility());
                a.onMultiWindowModeChanged(true,a.getResources().getConfiguration());
                assertEquals(View.GONE,panel.getVisibility());
                a.onMultiWindowModeChanged(false,a.getResources().getConfiguration());
                assertEquals(View.VISIBLE,panel.getVisibility());
                assertEquals(View.VISIBLE,panel.getChildAt(0).getVisibility());
            }
        }
        for(int i=1;i<=7;i++) assertEquals("pkg"+i,prefs.getTileConfig(i).getPackageName());
    }
}
