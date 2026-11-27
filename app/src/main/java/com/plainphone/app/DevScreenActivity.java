package com.plainphone.app;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Color;
import android.os.Bundle;
import android.os.IBinder;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

/** Remote GUI: a {@link ScreenSurface} over the daemon's {@code screen} channel. */
public class DevScreenActivity extends Activity implements DevService.StateListener {

    private String hostId;
    private ScreenSurface surface;
    private DevService service;

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((DevService.LocalBinder) binder).service();
            pushConnection();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        hostId = getIntent().getStringExtra(DevHostActivity.EXTRA_HOST_ID);
        DevHost host = DevHost.find(this, hostId);
        if (host == null) {
            finish();
            return;
        }
        setTaskDescription(new android.app.ActivityManager.TaskDescription(host.label + " · screen"));

        surface = new ScreenSurface(this);

        boolean stage = Skin.cur().stage;
        LinearLayout head = UiKit.header(this, host.label + " · screen");
        if (!stage) {   // Stage has these in the tool row
            head.addView(surface.mapButton(this), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
            head.addView(surface.keysButton(this), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        head.addView(surface.keyboardButton(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Skin.pick(Color.BLACK, 0));
        root.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View hair = new View(this);
        hair.setBackgroundColor(Skin.cur().hair);
        if (!stage) root.addView(hair, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
        View tools = stage ? surface.toolRow(this) : null;
        if (tools != null) root.addView(tools);
        root.addView(surface, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // Landscape with the keyboard up: the screen gets all the height there is.
        surface.setFocusListener(focus -> {
            head.setVisibility(focus ? View.GONE : View.VISIBLE);
            hair.setVisibility(focus ? View.GONE : View.VISIBLE);
            if (tools != null) tools.setVisibility(focus ? View.GONE : View.VISIBLE);
        });
        setContentView(root);
    }

    @Override
    protected void onStart() {
        super.onStart();
        DevService.addStateListener(this);
        bindService(new Intent(this, DevService.class), conn, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        DevService.connect(this, hostId);
        pushConnection();
    }

    @Override
    protected void onStop() {
        super.onStop();
        DevService.removeStateListener(this);
        surface.detach();
        if (service != null) service.clearActivities(this);
        try {
            unbindService(conn);
        } catch (IllegalArgumentException ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        surface.release();
    }

    @Override
    public void onDevState() {
        runOnUiThread(this::pushConnection);
    }

    private void pushConnection() {
        DevConnection live = (service != null && DevService.isConnected(hostId)) ? service.connection(hostId) : null;
        surface.attach(live);
        if (service != null) {
            if (live != null) {
                service.setActivities(this,
                        new Intent(this, DevScreenActivity.class).putExtra(DevHostActivity.EXTRA_HOST_ID, hostId)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                        java.util.Collections.singletonList(new String[]{hostId, "screen"}));
            } else {
                service.clearActivities(this);
            }
        }
    }
}
