package dev.horizon.s9.ui;

import android.os.Build;
import android.os.Bundle;

import dev.gpui.mobile.GpuiInputActivity;
import dev.horizon.s9.Bridge;

public final class HorizonActivity extends GpuiInputActivity {
    public static native void nativeBack();

    @Override
    public void onBackPressed() {
        nativeBack();
    }

    @Override
    protected void onCreate(Bundle state) {
        Bridge.install(getApplicationContext());
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        Bridge.startSetup();
    }
}
