package dev.manat.focus;

import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class UpdateSourceTest {
    private JSONObject release() throws JSONException {
        var debug = new JSONObject().put("name", "manat-v0.10.0-debug.apk");
        var apk = new JSONObject().put("name", "manat-v0.10.0.apk")
                .put("size", 1500).put("digest", "sha256:" + "ab".repeat(32));
        return new JSONObject().put("tag_name", "v0.10.0").put("draft", false)
                .put("prerelease", false).put("assets", new JSONArray().put(debug).put(apk));
    }

    @Test public void selectsOnlyNewerStableRelease() throws Exception {
        var json = release();
        var update = UpdateSource.Release.newer(json, "0.9.9");
        assertEquals("https://github.com/whitenight209/manat/releases/download/v0.10.0/manat-v0.10.0.apk", update.url());
        assertNull(UpdateSource.Release.newer(json, "0.10.0"));
        assertNull(UpdateSource.Release.newer(json, "1.0.0"));
        assertNull(UpdateSource.Release.newer(json.put("prerelease", true), "0.9.9"));
    }

    @Test public void rejectsMissingDigestAndDebugOnly() throws Exception {
        var json = release();
        var assets = json.getJSONArray("assets");
        assets.getJSONObject(1).remove("digest");
        assertThrows(JSONException.class, () -> UpdateSource.Release.newer(json, "0.9.0"));
        assets.remove(1);
        assertThrows(JSONException.class, () -> UpdateSource.Release.newer(json, "0.9.0"));
    }

    private PackageInfo info(int code, int key) {
        var info = new PackageInfo();
        info.packageName = "dev.manat.focus";
        info.versionName = "0.4.0";
        info.setLongVersionCode(code);
        info.signatures = new Signature[]{new Signature(new byte[]{(byte)key})};
        return info;
    }

    @Test public void requiresSameSignerPackageAndIncreasingCode() {
        assertTrue(UpdateSource.compatible(info(5,1), info(6,1), "0.4.0"));
        assertFalse(UpdateSource.compatible(info(5,1), info(6,2), "0.4.0"));
        assertFalse(UpdateSource.compatible(info(6,1), info(6,1), "0.4.0"));
        assertFalse(UpdateSource.compatible(info(5,1), info(6,1), "0.5.0"));
        var wrong = info(6,1);
        wrong.packageName = "other";
        assertFalse(UpdateSource.compatible(info(5,1), wrong, "0.4.0"));
    }

    @Test public void contentCannotChangeRulesOrRollBack() throws Exception {
        var context = RuntimeEnvironment.getApplication();
        var rules = new Rules(context.getSharedPreferences("rules", 0));
        rules.save(null, new Rules.Schedule("업무", 540, 1080, java.util.Collections.singleton("calendar")));
        var before = rules.all();
        var source = new UpdateSource(context);
        var json = new JSONObject().put("schema", 1).put("revision", 2).put("tip", "집중 시간")
                .put("start", "22:15").put("end", "06:00");
        assertTrue(source.applyContent(json));
        assertEquals(1335, source.content().start());
        assertFalse(source.applyContent(json.put("revision", 1)));
        assertThrows(JSONException.class, () -> source.applyContent(json.put("revision", 3).put("end", "24:30")));
        assertThrows(JSONException.class, () -> source.applyContent(json.put("end", "22:15")));
        assertEquals(2, new UpdateSource(context).content().revision());
        assertEquals(before, rules.all());
    }
}
