package com.example.duohome;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.provider.Settings;

/**
 * Whether Sara Home is the phone's Home app. If it isn't, the Home button, closing all recent apps
 * and some system screens still go back to the phone's own launcher, so the user is asked once
 * with Android's own question.
 */
final class DefaultHome {
    static final int REQUEST = 7303;

    private DefaultHome() {
    }

    static boolean isDefault(Context context) {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager roles = context.getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
                if (!roles.isRoleHeld(RoleManager.ROLE_HOME)) return false;
                // 4.17.1-tv: the owner's TV holds the role for Sara yet its Home button opens the TV's own screen;
                // when Android's Home answer names another app, the settings must not say «مفعّلة».
                String other = homePackage(context);
                return other == null || other.equals("android") || other.equals(context.getPackageName());
            }
        }
        try {
            ResolveInfo home = context.getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
            return home != null && home.activityInfo != null && context.getPackageName().equals(home.activityInfo.packageName);
        } catch (Exception e) {
            return true; // can't tell: don't nag
        }
    }

    /** The package Android opens for Home, "android" when it would ask, null when it cannot tell. */
    private static String homePackage(Context context) {
        try {
            ResolveInfo home = context.getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
            return home == null || home.activityInfo == null ? null : home.activityInfo.packageName;
        } catch (Exception quiet) {
            Quiet.log("DefaultHome:homePackage", quiet);
            return null;
        }
    }

    /** Android's own "use Sara Home as your Home app?" question; the settings page where that isn't offered. */
    static void ask(Activity activity) {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager roles = activity.getSystemService(RoleManager.class);
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                try {
                    activity.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST);
                    return;
                } catch (Exception quiet) {
                    // fall through to the settings page
                    Quiet.log("DefaultHome:47", quiet);
                }
            }
        }
        openSettings(activity);
    }

    /**
     * 4.17.1-tv: Android's question on the first start after an install or an update (the owner's wish: the question
     * on the screen after installing), once per version, and only while Sara Home is not the Home app.
     */
    static void askAfterInstall(Activity activity, android.content.SharedPreferences prefs) {
        String key = "default_home_asked";
        String version = HomeActivity.VERSION_NAME;
        if (version.equals(prefs.getString(key, ""))) return;
        prefs.edit().putString(key, version).apply();
        if (Build.VERSION.SDK_INT < 29) return; // older Android asks by itself on the first Home press
        RoleManager roles = activity.getSystemService(RoleManager.class);
        if (roles == null || !roles.isRoleAvailable(RoleManager.ROLE_HOME) || roles.isRoleHeld(RoleManager.ROLE_HOME)) return;
        try {
            activity.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST);
        } catch (Exception quiet) {
            Quiet.log("DefaultHome:askAfterInstall", quiet);
        }
    }

    /** Settings → Default apps → Home app. Used when the question was turned down or isn't available. */
    static void openSettings(Activity activity) {
        try {
            activity.startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (Exception e) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
            } catch (Exception quiet) {
                Quiet.log("DefaultHome:63", quiet);
            }
        }
    }
}
