package com.plainphone.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.caverock.androidsvg.SVG;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.IntConsumer;

/** The colours and building blocks of the Cloud pages, in either home style. */
final class CloudUi {

    private CloudUi() {}

    static boolean stage() {
        return Skin.cur().stage;
    }

    static int ink() {
        return Skin.pick(0xFFD2D2D2, 0xFFFFFFFF);
    }

    static int dim() {
        return Skin.pick(0xFF7A7A7A, 0x99FFFFFF);
    }

    static int hair() {
        return Skin.pick(0xFF1E1E1E, 0x1FFFFFFF);
    }

    static int edge() {
        return Skin.pick(0xFF2C2C2C, 0x42FFFFFF);
    }

    static int accent() {
        return Skin.pick(0xFFFFFFFF, StageUi.VIOLET);
    }

    static int onAccent() {
        return Skin.pick(0xFF000000, 0xFFFFFFFF);
    }

    static int data() {
        return Skin.pick(0xFFD2D2D2, 0xFF9B8FFF);
    }

    static int bad() {
        return Skin.pick(0xFFE5484D, 0xFFFF6B6B);
    }

    static int warn() {
        return Skin.pick(0xFFC9A227, 0xFFFFB347);
    }

    static int colour(CloudReport.Health h) {
        switch (h) {
            case OK: return Skin.pick(0xFFD2D2D2, 0xFF4FD8A0);
            case WARN: return warn();
            case BAD: return bad();
            default: return dim();
        }
    }

    static String icon(CloudReport.Health h) {
        switch (h) {
            case OK: return StageIcon.CHECK_CIRCLE;
            case WARN: return StageIcon.ALERT;
            case BAD: return StageIcon.CROSS_CIRCLE;
            default: return StageIcon.MINUS_CIRCLE;
        }
    }

    static int dp(Context c, float v) {
        return UiKit.dp(c, v);
    }

    static TextView text(Context c, CharSequence s, float sp, int colour, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        if (stage()) t.setTypeface(StageUi.font(c, bold ? 700 : 500));
        else t.setTypeface(Fonts.current(c));
        return t;
    }

    static TextView line(Context c, CharSequence s, float sp, int colour, boolean bold) {
        TextView t = text(c, s, sp, colour, bold);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    /** The parts of a page that are filled in by its screen. */
    static final class Page {
        /** The column that scrolls. */
        final LinearLayout column;
        final ScrollView scroll;
        /** Pinned under the scrolling column; empty unless used. */
        final LinearLayout foot;

        private Page(LinearLayout column, ScrollView scroll, LinearLayout foot) {
            this.column = column;
            this.scroll = scroll;
            this.foot = foot;
        }
    }

    /** A page: header with buttons on the right, a column that scrolls, and a pinned foot. */
    static Page page(Activity a, String title, View... buttons) {
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Skin.cur().bg);
        LinearLayout trailing = new LinearLayout(a);
        for (View b : buttons) trailing.addView(b, new LinearLayout.LayoutParams(dp(a, 40), dp(a, 44)));
        root.addView(UiKit.header(a, title, trailing), match());
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(a, 12), dp(a, 4), dp(a, 12), dp(a, 24));
        // Wrapped, so the shared header styling leaves this column as it is built.
        FrameLayout holder = new FrameLayout(a);
        holder.addView(column, match());
        ScrollView scroll = new ScrollView(a);
        scroll.addView(holder, match());
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout foot = new LinearLayout(a);
        foot.setOrientation(LinearLayout.VERTICAL);
        root.addView(foot, match());
        a.setContentView(root);
        return new Page(column, scroll, foot);
    }

    static FrameLayout button(Context c, String icon, String description, Runnable click) {
        return StageViews.iconButton(c, icon, ink(), 20, description, click);
    }

    static LinearLayout.LayoutParams match() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams spaced(Context c, float top) {
        LinearLayout.LayoutParams p = match();
        p.topMargin = dp(c, top);
        return p;
    }

    private static GradientDrawable box(Context c, int fill, int stroke, float radius) {
        GradientDrawable back = new GradientDrawable();
        back.setColor(fill);
        back.setCornerRadius(dp(c, radius));
        back.setStroke(Math.max(1, dp(c, 1)), stroke);
        return back;
    }

    /** A box for one group of things. {@code alarm} edges it in the failure colour. */
    static LinearLayout card(Context c, boolean alarm) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(box(c, Skin.pick(0xFF000000, 0x8C141A30),
                alarm ? bad() : Skin.pick(0xFF262626, 0x30FFFFFF), stage() ? 14 : 10));
        card.setPadding(dp(c, 12), dp(c, 9), dp(c, 12), dp(c, 9));
        return card;
    }

    /** A heading above a card, with an optional note at the right. */
    static LinearLayout section(Context c, String title, TextView note) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.BOTTOM);
        row.setPadding(dp(c, 3), dp(c, 12), dp(c, 3), dp(c, 6));
        TextView t = line(c, stage() ? title : title.toUpperCase(java.util.Locale.ROOT),
                stage() ? 12.5f : 11, dim(), true);
        if (!stage()) t.setLetterSpacing(0.15f);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (note != null) row.addView(note);
        return row;
    }

    static View rule(Context c) {
        View v = new View(c);
        v.setBackgroundColor(hair());
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(c, 0.7f))));
        return v;
    }

    /** One line of a card: something in front, a title over a detail, and something at the end. */
    static LinearLayout row(Context c, View front, String title, String detail, View end, Runnable click) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(c, 8), 0, dp(c, 8));
        if (front != null) {
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) front.getLayoutParams();
            if (p == null) p = new LinearLayout.LayoutParams(dp(c, 26), dp(c, 26));
            p.rightMargin = dp(c, 10);
            row.addView(front, p);
        }
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(line(c, title, 13.5f, ink(), true));
        if (detail != null && !detail.isEmpty()) words.addView(line(c, detail, 11.5f, dim(), false));
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (end != null) {
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) end.getLayoutParams();
            if (p == null) {
                p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            p.leftMargin = dp(c, 8);
            row.addView(end, p);
        }
        if (click != null) {
            row.setBackground(StageViews.pressable(c, 0, 0, 8));
            row.setOnClickListener(v -> click.run());
        }
        return row;
    }

    /** A pill that does something; {@code main} fills it with the accent. */
    static TextView pill(Context c, String label, boolean main, Runnable click) {
        TextView t = line(c, label, 12.5f, main ? onAccent() : ink(), true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        t.setBackground(box(c, main ? accent() : Skin.pick(0xFF000000, 0x8C141A30),
                main ? accent() : edge(), stage() ? 18 : 9));
        if (click != null) t.setOnClickListener(v -> click.run());
        return t;
    }

    /** A row of choices that scrolls sideways when it must; one is chosen. */
    static View chips(Context c, String[] labels, int chosen, IntConsumer pick) {
        LinearLayout row = new LinearLayout(c);
        for (int i = 0; i < labels.length; i++) {
            final int at = i;
            TextView chip = pill(c, labels[i], i == chosen, () -> pick.accept(at));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) p.leftMargin = dp(c, 6);
            row.addView(chip, p);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row);
        return scroll;
    }

    /** Equal parts of one bar; one is chosen. */
    static View segments(Context c, String[] labels, int chosen, IntConsumer pick) {
        LinearLayout row = new LinearLayout(c);
        row.setBackground(box(c, Skin.pick(0xFF000000, 0x66000000), edge(), stage() ? 12 : 9));
        int pad = dp(c, 3);
        row.setPadding(pad, pad, pad, pad);
        for (int i = 0; i < labels.length; i++) {
            final int at = i;
            TextView t = line(c, labels[i], 12, i == chosen ? onAccent() : dim(), true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(c, 7), 0, dp(c, 7));
            if (i == chosen) t.setBackground(box(c, accent(), accent(), stage() ? 9 : 7));
            t.setOnClickListener(v -> pick.accept(at));
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return row;
    }

    /** An On or Off pill for a setting row. */
    static TextView toggle(Context c, boolean on) {
        TextView t = pill(c, on ? "On" : "Off", on, null);
        t.setClickable(false);
        return t;
    }

    /** The status icon of a health, sized for a row end. */
    static ImageView status(Context c, CloudReport.Health h, float size) {
        ImageView view = StageViews.icon(c, icon(h), colour(h), 2f, size);
        view.setContentDescription(h.name().toLowerCase(java.util.Locale.ROOT));
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(c, size), dp(c, size)));
        return view;
    }

    /** A service's own mark in a small tile: in its colour on Stage, grey in Minimal. */
    static View logo(Context c, String kind, float size) {
        FrameLayout tile = new FrameLayout(c);
        tile.setBackground(box(c, Skin.pick(0xFF000000, 0xE60D1018), Skin.pick(0xFF3A3A3A, 0x3DFFFFFF),
                size * 0.28f));
        int mark = dp(c, size * 0.58f);
        ImageView image = new ImageView(c);
        CloudService service = CloudService.of(kind);
        Bitmap bitmap = service == null ? null
                : mark(c, kind, mark, stage() ? service.colour : "#d2d2d2");
        if (bitmap != null) {
            image.setImageBitmap(bitmap);
        } else {   // uptime checks have no brand
            image.setImageDrawable(new StageIcon(StageIcon.GLOBE, Skin.pick(0xFFD2D2D2, 0xFF6F9BFF), 2f));
        }
        tile.addView(image, new FrameLayout.LayoutParams(mark, mark, Gravity.CENTER));
        tile.setLayoutParams(new LinearLayout.LayoutParams(dp(c, size), dp(c, size)));
        return tile;
    }

    /** The mark in {@code assets/brand}, or null if there is none to draw. */
    private static Bitmap mark(Context c, String kind, int size, String colour) {
        try (InputStream in = c.getAssets().open("brand/" + kind + ".svg")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[2048];
            for (int n; (n = in.read(buffer)) > 0; ) bytes.write(buffer, 0, n);
            // One flat colour: drop the file's own and give the drawing ours.
            String source = new String(bytes.toByteArray(), StandardCharsets.UTF_8)
                    .replaceAll("\\sfill=\"[^\"]*\"", "")
                    .replaceFirst("<svg ", "<svg fill=\"" + colour + "\" ");
            SVG svg = SVG.getFromString(source);
            svg.setDocumentWidth(size);
            svg.setDocumentHeight(size);
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            svg.renderToCanvas(new Canvas(bitmap));
            return bitmap;
        } catch (Exception e) {
            return null;
        }
    }

    static void open(Context c, String url) {
        if (url == null || !url.startsWith("https://")) return;
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {
        }
    }

    /** Opens the page of one account. */
    static void openService(Context c, DevAccount a) {
        c.startActivity(new Intent(c, CloudPanelActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(CloudPanelActivity.EXTRA_KIND, a.kind)
                .putExtra(CloudPanelActivity.EXTRA_ACCOUNT_ID, a.id));
    }

    /** One feed line: logo, what happened, when, and how it went. Opens the event. */
    static View eventRow(Context c, CloudEvent e) {
        LinearLayout end = new LinearLayout(c);
        end.setGravity(Gravity.CENTER_VERTICAL);
        TextView when = line(c, new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                .format(new java.util.Date(e.time)), 11, dim(), false);
        when.setPadding(0, 0, dp(c, 6), 0);
        end.addView(when);
        end.addView(status(c, e.health, 16));
        return row(c, logo(c, e.service, 26), e.title, e.detail, end,
                () -> c.startActivity(new Intent(c, CloudEventActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(CloudEventActivity.EXTRA_ID, e.id)));
    }

    /** The lock cover shown in place of a page while Dev is locked. */
    static void gate(Activity a, LinearLayout column) {
        column.addView(new LockGate(a, "Tap to unlock Dev", () -> a.startActivity(Lock.DEV.pinGate(a))),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 420)));
    }
}
