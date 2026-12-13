package dev.manat.focus;

import android.os.Bundle;
import androidx.activity.OnBackPressedCallback;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.ServerPath;

public class Main extends BridgeActivity {
    Updates updates;
    private final Runnable recover = () -> {
        if (LiveUpdatePlugin.inTrial(this) && !isFinishing()) recreate();
    };

    @Override public void onCreate(Bundle state) {
        registerPlugin(ManatPlugin.class);
        registerPlugin(LiveUpdatePlugin.class);
        String path = LiveUpdatePlugin.beginBoot(this);
        if (path != null) bridgeBuilder.setServerPath(new ServerPath(ServerPath.PathType.BASE_PATH, path));
        super.onCreate(state);
        updates = new ViewModelProvider(this).get(Updates.class);
        if (bridge == null) return;
        applyBars();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (view, insets) -> {
            var safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                bridge.getWebView().evaluateJavascript("window.manatBack?.()", handled -> {
                    if (!"true".equals(handled)) moveTaskToBack(true);
                });
            }
        });
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        applyBars();
    }

    private void applyBars() {
        var content = findViewById(android.R.id.content);
        content.setBackgroundColor(getColor(R.color.surface));
        var controller = androidx.core.view.WindowCompat.getInsetsController(getWindow(), content);
        boolean light = getResources().getBoolean(R.bool.light_bars);
        controller.setAppearanceLightStatusBars(light);
        controller.setAppearanceLightNavigationBars(light);
    }

    @Override public void onResume() {
        super.onResume();
        updates.automatic();
        if (bridge != null && LiveUpdatePlugin.inTrial(this)) {
            bridge.getWebView().postDelayed(recover, 15000);
        }
    }

    @Override public void onPause() {
        if (bridge != null) bridge.getWebView().removeCallbacks(recover);
        super.onPause();
    }
}
