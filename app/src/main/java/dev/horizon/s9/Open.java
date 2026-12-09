package dev.horizon.s9;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

final class Open {
    private Open() {}

    static void url(Context c, String url) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(intent);
    }
}
