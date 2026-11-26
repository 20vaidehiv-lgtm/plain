package com.plainphone.app;

import android.content.Context;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The home art as a window: the picture, where it shows, and the way into the gallery. */
final class StageArtContent implements PanelContent {

    private final Runnable placeChanged;
    private Context ctx;
    private LinearLayout root;

    StageArtContent(Runnable placeChanged) {
        this.placeChanged = placeChanged;
    }

    @Override
    public View onCreate(Context context) {
        ctx = context;
        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = StageViews.dp(context, 10);
        root.setPadding(pad, pad, pad, pad);
        return root;
    }

    @Override public String title() { return "Home art"; }

    @Override public String kind() { return "art"; }

    @Override public void onShow() { render(); }

    @Override public void onHide() { if (root != null) root.removeAllViews(); }   // stops animations

    @Override public void onLeave() { onHide(); }

    @Override public void onClose() { onHide(); }

    private void render() {
        if (root == null) return;
        root.removeAllViews();
        String id = ArtGallery.currentId(ctx);
        View art = id == null ? null : ArtKit.viewFor(ctx, id);
        FrameLayout frame = new FrameLayout(ctx);
        frame.setBackground(StageUi.glass(ctx, 0x33000000, 0x30FFFFFF, 12));
        frame.setClipToOutline(true);
        if (art != null) {
            frame.addView(art, new FrameLayout.LayoutParams(StageViews.MATCH, StageViews.MATCH));
        } else {
            TextView none = StageViews.text(ctx, "No art selected", 13, 0xA6FFFFFF, 500);
            none.setGravity(Gravity.CENTER);
            frame.addView(none, new FrameLayout.LayoutParams(StageViews.MATCH, StageViews.MATCH));
        }
        root.addView(frame, new LinearLayout.LayoutParams(StageViews.MATCH, 0, 1f));

        boolean allOff = "off".equals(Config.getArtMode(ctx));
        String place = StageStore.artPlace(ctx);
        LinearLayout segments = new LinearLayout(ctx);
        segments.setPadding(0, StageViews.dp(ctx, 9), 0, 0);
        segment(segments, "Card", StageStore.ART_CARD, place);
        segment(segments, "Wallpaper", StageStore.ART_WALLPAPER, place);
        segment(segments, "Off", StageStore.ART_OFF, place);
        root.addView(segments);

        TextView choose = StageViews.text(ctx, allOff ? "Turn art on and choose" : "Choose art and slideshow",
                13, 0xFFFFFFFF, 700);
        choose.setGravity(Gravity.CENTER);
        choose.setBackground(StageViews.pressable(ctx, StageViews.GLASS, StageViews.GLASS_EDGE, 12));
        choose.setOnClickListener(v -> ctx.startActivity(new Intent(ctx, PixelSceneActivity.class)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(StageViews.MATCH, StageViews.dp(ctx, 38));
        p.topMargin = StageViews.dp(ctx, 8);
        root.addView(choose, p);
    }

    private void segment(LinearLayout row, String label, String value, String current) {
        boolean on = value.equals(current);
        TextView t = StageViews.text(ctx, label, 12.5f, 0xFFFFFFFF, 700);
        t.setGravity(Gravity.CENTER);
        t.setBackground(StageViews.pressable(ctx, on ? StageUi.VIOLET : StageViews.GLASS,
                on ? StageUi.VIOLET : StageViews.GLASS_EDGE, 12));
        t.setOnClickListener(v -> {
            StageStore.setArtPlace(ctx, value);
            render();
            placeChanged.run();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, StageViews.dp(ctx, 34), 1f);
        p.leftMargin = p.rightMargin = StageViews.dp(ctx, 3);
        row.addView(t, p);
    }
}
