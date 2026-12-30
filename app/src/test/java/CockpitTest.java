package com.automotive.swiftlauncher;

import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import kotlin.Pair;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 27, qualifiers = "w1365dp-h800dp-land-ldpi")
public class CockpitTest {

    @Test
    public void obdProtocol_parsesMode01PidsAccurately() {
        ObdProtocol obd = ObdProtocol.INSTANCE;

        Pair<Integer, List<Integer>> rpmParsed = obd.parseMode01Response("41 0C 1A F8\r\n>");
        assertNotNull(rpmParsed);
        assertEquals(0x0C, rpmParsed.getFirst().intValue());
        assertEquals(1726, obd.parseRpm(rpmParsed.getSecond()).intValue());

        assertEquals(64, obd.parseSpeedKmh(Collections.singletonList(0x40)).intValue());
        assertEquals(90, obd.parseCoolantC(Collections.singletonList(130)).intValue());
        assertEquals(32, obd.parseIntakeAirC(Collections.singletonList(72)).intValue());
        assertEquals(50, obd.parsePercent(Collections.singletonList(128)).intValue());
        assertEquals(12.34, obd.parseMafGramsPerSec(Arrays.asList(0x04, 0xD2)), 0.01);
        assertEquals(55, obd.parseMapKpa(Collections.singletonList(55)).intValue());
        assertEquals(258, obd.parseRuntimeSec(Arrays.asList(0x01, 0x02)).intValue());

        Pair<Boolean, Integer> mil = obd.parseMilAndDtcCount(Arrays.asList(0x83, 0x00, 0x00, 0x00));
        assertNotNull(mil);
        assertTrue(mil.getFirst());
        assertEquals(3, mil.getSecond().intValue());

        Pair<Boolean, Integer> milOff = obd.parseMilAndDtcCount(Arrays.asList(0x00, 0x00, 0x00, 0x00));
        assertNotNull(milOff);
        assertFalse(milOff.getFirst());
        assertEquals(0, milOff.getSecond().intValue());
    }

    @Test
    public void obdProtocol_parsesVoltageAndReadOnlyDtcs() {
        ObdProtocol obd = ObdProtocol.INSTANCE;

        assertEquals(14.1, obd.parseVoltage("14.1V\r\n>"), 0.001);
        assertNull(obd.parseVoltage("NO DATA"));

        List<String> dtcs = obd.parseStoredDtcs("43 01 33 04 20 00 00\r\n>");
        assertEquals(Arrays.asList("P0133", "P0420"), dtcs);

        assertTrue(obd.parseStoredDtcs("43 00 00").isEmpty());
        assertTrue(obd.parseStoredDtcs("NO DATA").isEmpty());
    }

    @Test
    public void obdProtocol_estimatesFuelEconomyAndChecksStaleness() {
        ObdProtocol obd = ObdProtocol.INSTANCE;

        Pair<Double, String> mafEst = obd.estimateFuelEconomy(
                60, 8.0, null, 2000, 30, 1197
        );
        assertNotNull(mafEst);
        assertEquals("EST · MAF", mafEst.getSecond());
        assertTrue(mafEst.getFirst() > 10.0 && mafEst.getFirst() < 40.0);

        Pair<Double, String> mapEst = obd.estimateFuelEconomy(
                60, null, 45, 2200, 35, 1197
        );
        assertNotNull(mapEst);
        assertEquals("EST · MAP", mapEst.getSecond());
        assertTrue(mapEst.getFirst() > 5.0 && mapEst.getFirst() < 40.0);

        assertNull(obd.estimateFuelEconomy(0, 2.0, null, 800, 30, 1197));

        long now = 100_000L;
        assertTrue(obd.isFresh(now - 2000L, now));
        assertFalse(obd.isFresh(now - 5000L, now));
        assertFalse(obd.isFresh(0L, now));
        assertEquals("01:02:03", obd.formatRuntime(3723));
    }

    @Test
    public void ordinaryLauncherRemainsDefaultAndCockpitSwitchesCleanly() {
        PreferenceHelper prefs = new PreferenceHelper(RuntimeEnvironment.getApplication());
        prefs.setCarPreset(PreferenceHelper.PRESET_HATCHBACK);

        MainActivity activity = Robolectric.buildActivity(MainActivity.class)
                .create().start().resume().get();

        View rootLayout = activity.findViewById(R.id.rootLayout);
        View cockpitContainer = activity.findViewById(R.id.cockpitContainer);
        assertEquals(View.VISIBLE, rootLayout.getVisibility());
        assertEquals(View.GONE, cockpitContainer.getVisibility());

        // Switch to cockpit via preset
        prefs.setLastCarPreset(PreferenceHelper.PRESET_HATCHBACK);
        prefs.setCarPreset(PreferenceHelper.PRESET_COCKPIT);
        activity.applyVehicleCustomizations();

        // Default center panel is Trip Stats and Zero-Plug activates when no OBD adapter is paired
        assertTrue(prefs.getCockpitCenterTripMode());
        assertEquals(View.VISIBLE, cockpitContainer.getVisibility());
        VirtualCockpitView cockpitView = activity.findViewById(R.id.virtualCockpitView);
        assertTrue(cockpitView.getZeroPlugMode());
        assertTrue(cockpitView.getShowTripInCenter());

        TextView statusBtn = activity.findViewById(R.id.btnCockpitObdStatus);
        assertEquals("ZERO-PLUG · GPS+G", statusBtn.getText().toString());

        // Switching to OBD-II mode updates the cluster layout immediately even with no adapter plugged in
        prefs.setCockpitMode(PreferenceHelper.COCKPIT_MODE_OBD2);
        activity.applyVehicleCustomizations();
        assertFalse(cockpitView.getZeroPlugMode());
        assertEquals("OBD-II: Setup", statusBtn.getText().toString());

        // Verify OBD/Simulator telemetry rendering updates status, MIL badge, and stale/missing placeholders
        long now = System.currentTimeMillis();
        ObdSnapshot liveSnap = new ObdSnapshot(
                2450, now, 3100,
                62, now,
                91, now,
                34, now,
                28, now,
                41, now,
                4.8, now,
                null, 0L,
                14.1, now,
                612, now,
                true, 1, Collections.singletonList("P0420"), now,
                16.4, 15.2, "EST · MAF",
                null, 0L,
                4.2, 74
        );
        activity.renderCockpitTelemetry(ObdConnectionState.SIMULATOR, "SIMULATOR · DEMO", liveSnap);

        // Stopped in Drive (speed=0, rpm=820, no reported gear) must show live RPM ("820"), never guess "P"
        ObdSnapshot stoppedSnap = new ObdSnapshot(
                820, now, 3100,
                0, now,
                91, now,
                34, now,
                12, now,
                25, now,
                2.1, now,
                null, 0L,
                14.1, now,
                620, now,
                false, 0, Collections.emptyList(), now,
                null, 15.2, "EST · MAF",
                null, 0L,
                4.2, 74
        );
        cockpitView.updateTelemetry(ObdConnectionState.CONNECTED, stoppedSnap);
        Pair<String, String> stoppedDial = cockpitView.resolvedLeftDialDisplay(now);
        assertEquals("820", stoppedDial.getFirst());
        assertEquals("RPM", stoppedDial.getSecond());

        // When ECU explicitly reports a gear, show it in the subtitle alongside RPM
        ObdSnapshot gearSnap = new ObdSnapshot(
                2100, now, 3100,
                45, now,
                91, now,
                34, now,
                28, now,
                41, now,
                4.8, now,
                null, 0L,
                14.1, now,
                630, now,
                false, 0, Collections.emptyList(), now,
                16.4, 15.2, "EST · MAF",
                "D3", now,
                4.5, 74
        );
        cockpitView.updateTelemetry(ObdConnectionState.CONNECTED, gearSnap);
        Pair<String, String> gearDial = cockpitView.resolvedLeftDialDisplay(now);
        assertEquals("2100", gearDial.getFirst());
        assertEquals("RPM · D3", gearDial.getSecond());

        // Restore liveSnap state for UI assertions below
        activity.renderCockpitTelemetry(ObdConnectionState.SIMULATOR, "SIMULATOR · DEMO", liveSnap);

        TextView milBtn = activity.findViewById(R.id.btnCockpitMil);
        TextView peakText = activity.findViewById(R.id.textCockpitPeak);
        assertEquals("SIMULATOR", statusBtn.getText().toString());
        assertEquals(View.VISIBLE, milBtn.getVisibility());
        assertTrue(milBtn.getText().toString().contains("1 DTC"));
        assertTrue(peakText.getText().toString().contains("3100"));

        // Stale / disconnected readings should clear MIL & show "--"
        ObdSnapshot staleSnap = new ObdSnapshot();
        activity.renderCockpitTelemetry(ObdConnectionState.DISCONNECTED, "DISCONNECTED", staleSnap);
        assertEquals("OBD-II: Setup", statusBtn.getText().toString());
        assertEquals(View.GONE, milBtn.getVisibility());

        // Exit cockpit restores previous car preset and ordinary launcher
        activity.findViewById(R.id.btnExitCockpit).performClick();
        assertEquals(PreferenceHelper.PRESET_HATCHBACK, prefs.getCarPreset());
        assertEquals(View.VISIBLE, rootLayout.getVisibility());
        assertEquals(View.GONE, cockpitContainer.getVisibility());

        // Home Cockpit button launches Cockpit directly in 1 tap
        activity.findViewById(R.id.btnHomeCockpit).performClick();
        assertEquals(PreferenceHelper.PRESET_COCKPIT, prefs.getCarPreset());
        assertEquals(View.VISIBLE, cockpitContainer.getVisibility());
        activity.findViewById(R.id.btnExitCockpit).performClick();
        assertEquals(PreferenceHelper.PRESET_HATCHBACK, prefs.getCarPreset());
    }
}
