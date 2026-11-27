package com.plainphone.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Pick the Stage wallpaper from a grid of previews; a tap applies it at once. */
public class StageWallpaperActivity extends Activity {

    private static final int COLUMNS = 2;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout column = StageForm.screen(this, "Wallpaper");
        StageWallpaper chosen = StageWallpaper.current(this);
        LinearLayout row = null;
        StageWallpaper[] all = StageWallpaper.values();
        for (int i = 0; i < all.length; i++) {
            if (i % COLUMNS == 0) {
                row = new LinearLayout(this);
                column.addView(StageForm.loose(row, StageViews.WRAP, i == 0 ? 4 : 14));
            }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, StageViews.WRAP, 1f);
            p.leftMargin = p.rightMargin = UiKit.dp(this, 6);
            row.addView(preview(all[i], all[i] == chosen), p);
        }
        // An odd last preview keeps the width of the others.
        for (int i = all.length; i % COLUMNS != 0; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, 1, 1f);
            p.leftMargin = p.rightMargin = UiKit.dp(this, 6);
            row.addView(new View(this), p);
        }
    }

    private View preview(StageWallpaper wallpaper, boolean chosen) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setContentDescription(wallpaper.label + (chosen ? ", current" : ""));

        FrameLayout picture = new FrameLayout(this);
        View ground = new View(this);
        ground.setBackground(wallpaper.drawable());
        picture.addView(ground, new FrameLayout.LayoutParams(StageViews.MATCH, StageViews.MATCH));
        picture.setBackground(StageUi.glass(this, 0, 0, 18));
        picture.setClipToOutline(true);
        picture.setForeground(UiKit.rounded(this, 0, chosen ? StageUi.VIOLET : 0x4DFFFFFF,
                UiKit.dp(this, chosen ? 3 : 1), 18));
        box.addView(picture, new LinearLayout.LayoutParams(StageViews.MATCH, UiKit.dp(this, 270)));

        TextView name = StageViews.text(this, wallpaper.label + (chosen ? "  ✓" : ""), 14, 0xFFFFFFFF, 700);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, UiKit.dp(this, 9), 0, UiKit.dp(this, 3));
        box.addView(name);
        TextView about = StageViews.text(this, wallpaper.description, 11.5f, 0xA6FFFFFF, 500);
        about.setGravity(Gravity.CENTER);
        about.setLines(2);
        box.addView(about);

        box.setOnClickListener(v -> {
            if (chosen) return;
            StageWallpaper.choose(this, wallpaper);
            recreate();
        });
        return box;
    }
}
