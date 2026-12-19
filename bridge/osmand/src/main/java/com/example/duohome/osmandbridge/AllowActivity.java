/*
 * «جسر OsmAnd» — OsmAnd bridge for Sara Home.
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version. It is distributed WITHOUT ANY WARRANTY; see the GNU General Public License
 * (bridge/LICENSE) for more details.
 */
package com.example.duohome.osmandbridge;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Opened from the home's card («اسمح في OsmAnd…»): OsmAnd asks the driver once whether this app may see its
 * guidance. An OsmAnd without that question (before December 2026) is opened instead, where the app is allowed
 * under Plugins.
 */
public final class AllowActivity extends Activity {

    private static final String REQUEST = "net.osmand.aidl.REQUEST_PERMISSIONS";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) return;
        String pack = getIntent().getStringExtra("osmand");
        if (pack == null) pack = BridgeService.OSMAND[0];
        Intent ask = new Intent(REQUEST).setPackage(pack).putExtra("groups", new String[]{"navigation"});
        try {
            startActivityForResult(ask, 1);
            return;
        } catch (Exception ignored) {
        }
        Intent open = getPackageManager().getLaunchIntentForPackage(pack);
        if (open != null) {
            try {
                startActivity(open);
            } catch (Exception ignored) {
            }
        }
        finish();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        finish();
    }
}
