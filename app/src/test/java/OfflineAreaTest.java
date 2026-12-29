package com.automotive.swiftlauncher;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=27)
public class OfflineAreaTest {
    @Test public void buildsDirectedOfflineGraphWithoutPrivateRoads() throws Exception {
        JSONArray elements = new JSONArray();
        for (int id=1; id<=3; id++) {
            elements.put(new JSONObject().put("type","node").put("id",id)
                .put("lat",17.4).put("lon",78.56+id*0.0002));
        }
        JSONObject tags = new JSONObject().put("highway","residential").put("oneway","-1").put("name","Main Road");
        elements.put(new JSONObject().put("type","way").put("id",77).put("tags",tags)
            .put("nodes",new JSONArray("[1,2,3]")));
        elements.put(new JSONObject().put("type","way").put("id",78)
            .put("tags",new JSONObject().put("highway","service").put("access","private").put("name","Private Road"))
            .put("nodes",new JSONArray("[2,3]")));
        String pack = new OfflineArea(17.4,78.56,1).makePack(new JSONObject().put("elements",elements));
        JSONArray network = new JSONArray(pack.substring("const network=".length(),pack.indexOf(";const roads=")));
        JSONArray ways = network.getJSONArray(1);
        assertEquals(1,ways.length());
        assertEquals("77",ways.getJSONArray(0).getString(0));
        assertEquals(-1,ways.getJSONArray(0).getInt(2));
        assertTrue(pack.contains("const savedArea="));
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsAreaWithoutDrivingRoads() throws Exception {
        new OfflineArea(17.4,78.56,1).makePack(new JSONObject().put("elements",new JSONArray()));
    }
}
