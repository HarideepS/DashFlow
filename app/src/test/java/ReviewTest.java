package com.automotive.swiftlauncher;
import android.app.*;
import android.view.*;
import android.widget.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=27, qualifiers="w1365dp-h800dp-land-ldpi")
public class ReviewTest {
 @Test public void controls() throws Exception {
    PreferenceHelper prefs=new PreferenceHelper(RuntimeEnvironment.getApplication());
    prefs.setFloatingMuteEnabled(false);prefs.setFloatingMutePrompted(true);
    prefs.setBootLaunchPackage("example.maps");prefs.setBootLaunchLabel("Maps");
    prefs.setCustomCarPath("/temp/test.png");prefs.setCarPreset("custom");
    prefs.setShowSpeedometer(true);prefs.setSpeedUnitMph(false);
    prefs.setCityName("Hyderabad");
    Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION);
    MainActivity a=Robolectric.buildActivity(MainActivity.class).setup().get();
    View root=a.getWindow().getDecorView();
    root.measure(View.MeasureSpec.makeMeasureSpec(1024,1073741824), View.MeasureSpec.makeMeasureSpec(600,1073741824));
    root.layout(0,0,1024,600);
    System.out.println("Clock initial "+prefs.is24HourFormat());a.findViewById(R.id.clockContainer).performClick();
    System.out.println("Clock tapped "+prefs.is24HourFormat());
    SpeedometerHelper helper=org.robolectric.util.ReflectionHelpers.getField(a,"speedometerHelper");
    android.location.LocationListener listener=org.robolectric.util.ReflectionHelpers.getField(helper,"locationListener");
    android.location.Location loc=new android.location.Location("gps");loc.setSpeed(20f);
    listener.onLocationChanged(loc);
    TextView speed=a.findViewById(R.id.textSpeedValue);
    System.out.println("GPS valid "+speed.getText());
    listener.onProviderDisabled("gps");
    System.out.println("GPS provider disabled "+speed.getText());
    listener.onLocationChanged(new android.location.Location("gps"));
    System.out.println("GPS missing speed "+speed.getText());
    android.media.AudioManager audio=a.getSystemService(android.media.AudioManager.class);
    audio.setStreamVolume(3,5,0);
    for(int j=0;j<2;j++){
     a.findViewById(R.id.btnVolume).performClick();
     System.out.println("Volume "+audio.getStreamVolume(3)+" label "+((TextView)a.findViewById(R.id.labelVolume)).getText());
    }
    java.lang.reflect.Method render=MainActivity.class.getDeclaredMethod("renderMediaState", MediaUiState.class);
    render.setAccessible(true);
    for(boolean active : new boolean[]{false,true}) {
     render.invoke(a,new MediaUiState(active,"Test track","Artist",active));
     root.measure(View.MeasureSpec.makeMeasureSpec(1024,1073741824), View.MeasureSpec.makeMeasureSpec(600,1073741824));
     root.layout(0,0,1024,600);
     System.out.println("Media active="+active+" bar="+a.findViewById(R.id.mediaControllerBar).getVisibility()+" car height="+a.findViewById(R.id.carFrameContainer).getHeight()+" dock Y="+a.findViewById(R.id.togglesContainer).getTop());
    }
    for(int i=0;i<4;i++){
      a.findViewById(R.id.btnBrightness).performClick();
      System.out.println("Brightness "+a.getWindow().getAttributes().screenBrightness+" label "+((TextView)a.findViewById(R.id.labelBrightness)).getText());
    }
    a.findViewById(R.id.cardSettings).performLongClick();
    Dialog d=ShadowDialog.getLatestDialog();
    ((EditText)d.findViewById(R.id.editVehicleName)).setText("Test Model");
    d.findViewById(R.id.btnClearBootApp).performClick();
    d.findViewById(R.id.btnCancelSettings).performClick();
    System.out.println("After cancel vehicle="+prefs.getVehicleName()+" boot=["+prefs.getBootLaunchPackage()+"]");
    a.findViewById(R.id.imageCar).performClick();
    d=ShadowDialog.getLatestDialog();
    System.out.println("Reopened "+((TextView)d.findViewById(R.id.textBootLaunchApp)).getText());
    ((EditText)d.findViewById(R.id.editVehicleName)).setText("Swift");
    ((EditText)d.findViewById(R.id.editLicensePlate)).setText("TEST 42");
    d.findViewById(R.id.btnSaveSettings).performClick();
    System.out.println("Saved "+prefs.getVehicleName()+" "+prefs.getLicensePlate());
    a.findViewById(R.id.cardYouTube).performLongClick();
    System.out.println("Tile dialog "+ShadowDialog.getLatestDialog().isShowing());
    d=ShadowDialog.getLatestDialog();
    ((EditText)d.findViewById(R.id.editTileLabel)).setText("Drive");
    d.findViewById(R.id.btnSaveTile).performClick();
    System.out.println("Renamed third tile "+prefs.getTileConfig(3).getLabel());
 }
}
