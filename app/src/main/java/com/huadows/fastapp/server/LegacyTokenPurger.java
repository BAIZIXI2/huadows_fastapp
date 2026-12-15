// app/src/main/java/com/huadows/fastapp/server/LegacyTokenPurger.java
package com.huadows.fastapp.server;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.File;
import java.util.Locale;

/**
 * 版本升级时的旧 Token 清理器。
 *
 * 1.0.1 起访问 Token 只存在于内存（见 {@link TokenManager}），既不落盘也从不读取磁盘上的任何 Token。
 * 本类负责在升级后把更早版本可能残留的持久化 Token 一并删掉，避免旧凭据继续留在设备上。
 *
 * 清理是幂等的，可以在任意进程启动时安全调用。
 */
public final class LegacyTokenPurger {

    private static final String TAG = "LegacyTokenPurger";

    /** 旧版本可能使用过的 SharedPreferences 文件名。 */
    private static final String[] LEGACY_PREFS_FILES = {
            "FastAppPrefs", "fastapp_prefs", "FastAppToken", "fastapp_token", "token_prefs"
    };

    /** 旧版本可能使用过的 Token 键名。 */
    private static final String[] LEGACY_PREFS_KEYS = {
            "token", "KEY_TOKEN", "auth_token", "access_token", "bearer_token",
            "fastapp_token", "server_token", "handshake_token"
    };

    private LegacyTokenPurger() {}

    /**
     * 清理旧版本可能残留的持久化 Token。
     * @param context 任意有效的 Context。
     */
    public static void purge(Context context) {
        if (context == null) {
            return;
        }
        try {
            purgePrefs(context);
            purgeTokenFiles(context.getFilesDir());
            purgeTokenFiles(context.getCacheDir());
            purgeTokenFiles(context.getNoBackupFilesDir());
        } catch (Throwable t) {
            Log.w(TAG, "Failed to purge legacy token storage.", t);
        }
    }

    /**
     * 清理 SharedPreferences 里的旧 Token 键。
     * 只处理确实存在的 prefs 文件，避免无谓地创建新的 prefs 文件。
     */
    private static void purgePrefs(Context context) {
        File prefsDir = new File(context.getApplicationInfo().dataDir, "shared_prefs");
        if (!prefsDir.isDirectory()) {
            return;
        }
        for (String prefsName : LEGACY_PREFS_FILES) {
            File prefsFile = new File(prefsDir, prefsName + ".xml");
            if (!prefsFile.exists()) {
                continue;
            }
            try {
                SharedPreferences prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE);
                SharedPreferences.Editor editor = prefs.edit();
                boolean changed = false;
                for (String key : LEGACY_PREFS_KEYS) {
                    if (prefs.contains(key)) {
                        editor.remove(key);
                        changed = true;
                        Log.i(TAG, "Removed legacy token key '" + key + "' from " + prefsName);
                    }
                }
                if (changed) {
                    editor.apply();
                }
            } catch (Throwable t) {
                Log.w(TAG, "Failed to purge legacy token keys from prefs: " + prefsName, t);
            }
        }
    }

    /**
     * 删除目录下文件名包含 token 的文件（旧版本若曾把 Token 写成文件，这里一并清掉）。
     * 只看该目录下的直接文件，不做递归，避免误删其他数据。
     */
    private static void purgeTokenFiles(File dir) {
        if (dir == null || !dir.isDirectory()) {
            return;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (file == null || !file.isFile()) {
                continue;
            }
            String name = file.getName().toLowerCase(Locale.ROOT);
            if (!name.contains("token")) {
                continue;
            }
            if (file.delete()) {
                Log.i(TAG, "Deleted legacy token file: " + file.getAbsolutePath());
            } else {
                Log.w(TAG, "Failed to delete legacy token file: " + file.getAbsolutePath());
            }
        }
    }
}
