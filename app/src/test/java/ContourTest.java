package com.automotive.swiftlauncher;
import android.app.*;
import android.view.*;
import android.widget.*;
import android.location.*;
import android.os.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=27, qualifiers="w1365dp-h800dp-land-ldpi")
public class ContourTest {
    private PreferenceHelper prefs;
    private MainActivity a;
    @Before public void setup(){
        Application app=RuntimeEnvironment.getApplication();
        prefs=new PreferenceHelper(app);
        prefs.setFloatingMuteEnabled(false);
        prefs.setFloatingMutePrompted(true);
        prefs.setShowSpeedometer(true);
        prefs.setSpeedUnitMph(false);
        prefs.setBootLaunchPackage("example.maps");
        prefs.setBootLaunchLabel("Maps");
        prefs.setCustomCarPath("/test.png");
        prefs.setCarPreset("custom");
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION);
        a=Robolectric.buildActivity(MainActivity.class).setup().get();
    }
    private String label(int id){return ((TextView)a.findViewById(id)).getText().toString();}
    @Test public void navigationPageKeepsControlsAndSwitchesBack() {
        a.findViewById(R.id.navDot).performClick();
        assertEquals(View.VISIBLE, a.findViewById(R.id.navigationPane).getVisibility());
        a.onMultiWindowModeChanged(true, a.getResources().getConfiguration());
        assertEquals(View.GONE, a.findViewById(R.id.rightPanelContainer).getVisibility());
        assertEquals(View.VISIBLE, a.findViewById(R.id.mediaControllerBar).getVisibility());
        assertEquals(View.VISIBLE, a.findViewById(R.id.exitSplit).getVisibility());
        assertEquals(View.GONE, a.findViewById(R.id.textVehicleName).getVisibility());
        ReflectionHelpers.callInstanceMethod(a, "sizeDashboard",
            ReflectionHelpers.ClassParameter.from(int.class, 195),
            ReflectionHelpers.ClassParameter.from(int.class, 270));
        assertEquals(View.GONE, a.findViewById(R.id.textDayDate).getVisibility());
        assertEquals(View.GONE, a.findViewById(R.id.rowTopCards).getVisibility());
        assertEquals(View.VISIBLE, a.findViewById(R.id.togglesContainer).getVisibility());
        androidx.constraintlayout.widget.ConstraintLayout.LayoutParams params =
            (androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) a.findViewById(R.id.guidelineCenter).getLayoutParams();
        assertEquals(1f, params.guidePercent, 0.001f);
        a.onMultiWindowModeChanged(false, a.getResources().getConfiguration());
        assertEquals(View.VISIBLE, a.findViewById(R.id.rightPanelContainer).getVisibility());
        assertEquals(View.GONE, a.findViewById(R.id.exitSplit).getVisibility());
        assertEquals(View.GONE, a.findViewById(R.id.navigationPane).getVisibility());
        assertEquals(View.VISIBLE, a.findViewById(R.id.rowTopCards).getVisibility());
    }
    @Test public void navigationAlwaysAsksEvenWithOldSelection() {
        a.getSharedPreferences("swift_launcher_prefs", 0).edit()
            .putString("navigation_package", "example.maps").putString("navigation_label", "Maps").apply();
        a.findViewById(R.id.navDot).performClick();
        assertEquals("Choose navigation app",label(R.id.navigationPane));
        a.findViewById(R.id.navigationPane).performClick();
        assertEquals(AppDrawerActivity.ACTION_PICK_APP, Shadows.shadowOf(a).getNextStartedActivityForResult().intent.getAction());
    }

    @Test public void warningOpensAccessChecklist() {
        assertEquals(View.VISIBLE, a.findViewById(R.id.accessWarning).getVisibility());
        assertTrue(label(R.id.accessWarning).matches("!  [1-4]"));
        a.findViewById(R.id.accessWarning).performClick();
        LinearLayout list = ReflectionHelpers.getField(a, "accessList");
        assertEquals(4,list.getChildCount());
        assertFalse(list.getChildAt(0).isClickable());
        assertTrue(list.getChildAt(1).isClickable());
    }

    @Test public void speedExpires(){
        SpeedometerHelper helper=ReflectionHelpers.getField(a,"speedometerHelper");
        LocationListener listener=ReflectionHelpers.getField(helper,"locationListener");
        Location loc=new Location("gps");loc.setSpeed(20f);loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        listener.onLocationChanged(loc);
        assertEquals("72",label(R.id.textSpeedValue));
        listener.onProviderDisabled("gps");
        assertEquals("--",label(R.id.textSpeedValue));
        listener.onLocationChanged(new Location("gps"));
        assertEquals("--",label(R.id.textSpeedValue));
        listener.onLocationChanged(loc);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(5100,java.util.concurrent.TimeUnit.MILLISECONDS);
        assertEquals("--",label(R.id.textSpeedValue));
    }
    @Test public void cancelDiscardsAllChanges(){
        a.findViewById(R.id.imageCar).performClick();
        Dialog d=ShadowDialog.getLatestDialog();
        d.findViewById(R.id.btnClearCustomImage).performClick();
        d.findViewById(R.id.tab3).performClick();
        assertEquals(View.GONE,d.findViewById(R.id.page0).getVisibility());
        assertEquals(View.VISIBLE,d.findViewById(R.id.page3).getVisibility());
        d.findViewById(R.id.btnClearBootApp).performClick();
        d.findViewById(R.id.btnCancelSettings).performClick();
        assertEquals("example.maps",prefs.getBootLaunchPackage());
        assertEquals("/test.png",prefs.getCustomCarPath());
    }
    @Test public void labels(){
        for(String val:new String[]{"50%","15%","Auto","100%"}){
            a.findViewById(R.id.btnBrightness).performClick();
            assertEquals(val,label(R.id.labelBrightness));
        }
        android.media.AudioManager audio=a.getSystemService(android.media.AudioManager.class);
        audio.setStreamVolume(3,5,0);
        a.findViewById(R.id.btnVolume).performClick();
        assertEquals("Muted",label(R.id.labelVolume));
        a.findViewById(R.id.btnVolume).performClick();
        assertEquals("Volume",label(R.id.labelVolume));
        assertEquals(5,audio.getStreamVolume(3));
    }
    @Test public void hiddenAppsPersistAndRespectSearch(){
        DrawerVisibility drawer = new DrawerVisibility(a);
        AppInfo maps = new AppInfo("Maps","com.testing.maps","Home",null);
        AppInfo music = new AppInfo("Player","com.testing.music","Home",null);
        java.util.List<AppInfo> apps = java.util.Arrays.asList(maps,music);
        drawer.setHidden(music.getPackageName(),true);
        drawer = new DrawerVisibility(a);
        assertEquals(java.util.Collections.singletonList(maps),drawer.filter(apps,false,""));
        assertTrue(drawer.filter(apps,false,"player").isEmpty());
        assertEquals(java.util.Collections.singletonList(music),drawer.filter(apps,true," MUSIC "));
        drawer.setHidden(music.getPackageName(),false);
        assertTrue(drawer.filter(apps,true,"").isEmpty());
        assertEquals(apps,drawer.filter(apps,false,""));
    }

    @Test public void drawerGestures(){
        AppDrawerActivity d=Robolectric.buildActivity(AppDrawerActivity.class).setup().get();
        androidx.recyclerview.widget.RecyclerView list=d.findViewById(R.id.recyclerApps);
        AppAdapter adapter=(AppAdapter)list.getAdapter();
        AppInfo app=new AppInfo("Radio","test.radio","Activity",null);
        ReflectionHelpers.setField(d,"installed",java.util.Collections.singletonList(app));
        ReflectionHelpers.setField(d,"loaded",true);
        ((EditText)d.findViewById(R.id.editSearch)).setText("Rad");
        assertEquals(1,adapter.getItemCount());
        AppAdapter.AppViewHolder h=adapter.onCreateViewHolder(list,0);
        adapter.onBindViewHolder(h,0);
        assertTrue(h.itemView.performLongClick());
        assertEquals(0,adapter.getItemCount());
        d.findViewById(R.id.tabHidden).performClick();
        assertEquals(1,adapter.getItemCount());
        adapter.onBindViewHolder(h,0);
        assertTrue(h.itemView.performLongClick());
        assertEquals(0,adapter.getItemCount());
        d.findViewById(R.id.tabVisible).performClick();
        assertEquals(1,adapter.getItemCount());
    }

    @Test public void vehiclePresetsAndMedia() throws Exception {
        int[] buttons={R.id.btnPresetWagonR,R.id.btnPresetDzire,R.id.btnPresetBolero,R.id.btnPresetHatchback};
        String[] names={"wagonr","dzire","bolero","hatchback"};
        java.lang.reflect.Method render=MainActivity.class.getDeclaredMethod("renderMediaState",MediaUiState.class);
        render.setAccessible(true);
        int dock=-1;
        View root=a.getWindow().getDecorView();
        for(int i=0;i<buttons.length;i++){
            a.findViewById(R.id.imageCar).performClick();
            Dialog dialog=ShadowDialog.getLatestDialog();
            dialog.findViewById(buttons[i]).performClick();
            dialog.findViewById(R.id.btnSaveSettings).performClick();
            assertEquals(names[i],prefs.getCarPreset());
            for(boolean active:new boolean[]{true,false}){
                render.invoke(a,new MediaUiState(active,"Radio","Test",active));
                root.measure(View.MeasureSpec.makeMeasureSpec(1024,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY));
                root.layout(0,0,1024,600);
                ImageView car=a.findViewById(R.id.imageCar);
                assertNotNull(car.getDrawable());
                assertTrue(car.getHeight()>0 && car.getWidth()>0 && car.getScaleX()<=1f);
                int y=a.findViewById(R.id.togglesContainer).getTop();
                if(dock<0)dock=y;
                assertEquals(dock,y);
                System.out.println(names[i]+" media="+active+" frame "+car.getWidth()+" x "+car.getHeight()+" dock "+y);
            }
        }
    }
}
