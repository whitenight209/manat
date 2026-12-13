package dev.manat.focus;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;

abstract class ProfileScreen extends AppCompatActivity {
    protected boolean wide() { return getResources().getInteger(R.integer.columns) == 2; }

    protected void showScreen(View root) {
        int gap = getResources().getDimensionPixelSize(R.dimen.gutter);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            var safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(safe.left + gap, safe.top, safe.right + gap, safe.bottom);
            return insets;
        });
        setContentView(root);
        WindowCompat.getInsetsController(getWindow(), root)
                .setAppearanceLightNavigationBars(getResources().getBoolean(R.bool.light_bars));
    }

    protected void arrange(LinearLayout columns, View left, View right) {
        if (wide()) {
            ScrollView sidebar = new ScrollView(this);
            sidebar.addView(left);
            var params = new LinearLayout.LayoutParams(0, MATCH_PARENT, 1);
            params.setMarginEnd(getResources().getDimensionPixelSize(R.dimen.gutter));
            columns.addView(sidebar, params);
            columns.addView(right, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1.18f));
        } else {
            columns.addView(right, MATCH_PARENT, MATCH_PARENT);
        }
    }
}
