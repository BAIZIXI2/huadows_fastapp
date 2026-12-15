// app/src/main/java/com/huadows/fastapp/server/TokenManager.java
package com.huadows.fastapp.server;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 负责生成、存储和验证访问 Token 的管理器。
 *
 * 设计约定（1.0.1 起）：
 *  - Token 只存在于内存中，随服务进程存活，绝不写入磁盘、不写入 SharedPreferences；
 *    服务进程退出后所有 Token 自然失效。
 *  - 空闲超时：连续 {@link #IDLE_TIMEOUT_MS} 没有携带该 Token 的请求即视为失效，
 *    只要会话还在用就会不断续期；停止使用后不会被长期持有。
 *  - 同一包名最多保留 {@link #MAX_TOKENS_PER_PACKAGE} 个 Token，超出则淘汰最久未用的那个，
 *    避免重连不断产生新 Token 导致 Map 无限增长。
 *  - 提供 {@link #revokeToken(String)} / {@link #revokeAllForPackage(String)} 供主动吊销。
 */
public class TokenManager {

    /** 空闲超时（毫秒）：超过这么久没有使用，Token 自动作废。 */
    public static final long IDLE_TIMEOUT_MS = 30 * 60 * 1000L;

    /** 每个包名最多同时保留的 Token 数量。 */
    private static final int MAX_TOKENS_PER_PACKAGE = 4;

    private static final TokenManager sInstance = new TokenManager();

    private static final class TokenEntry {
        final String packageName;
        volatile long lastUsedAt;

        TokenEntry(String packageName, long now) {
            this.packageName = packageName;
            this.lastUsedAt = now;
        }
    }

    /** 仅在内存中保存，不做任何持久化（不落盘）。 */
    private final ConcurrentHashMap<String, TokenEntry> mTokenMap = new ConcurrentHashMap<>();

    private TokenManager() {}

    public static TokenManager get() {
        return sInstance;
    }

    /**
     * 为合法的包名生成一个新的 Token。
     * @param packageName 合法的包名。
     * @return 生成的 Token。
     */
    public String generateToken(String packageName) {
        purgeExpired();
        evictIfFull(packageName);
        String token = UUID.randomUUID().toString();
        mTokenMap.put(token, new TokenEntry(packageName, System.currentTimeMillis()));
        return token;
    }

    /**
     * 验证 Token 是否有效；有效时刷新它的活跃时间。
     * @param token 待验证的 Token。
     * @return 如果有效，返回对应的包名；无效/已过期/已吊销则返回 null。
     */
    public String getPackageNameForToken(String token) {
        if (token == null) {
            return null;
        }
        TokenEntry entry = mTokenMap.get(token);
        if (entry == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        if (now - entry.lastUsedAt >= IDLE_TIMEOUT_MS) {
            mTokenMap.remove(token, entry);
            return null;
        }
        entry.lastUsedAt = now;
        return entry.packageName;
    }

    /** 吊销单个 Token。 */
    public void revokeToken(String token) {
        if (token != null) {
            mTokenMap.remove(token);
        }
    }

    /** 吊销某个包名名下的全部 Token。 */
    public void revokeAllForPackage(String packageName) {
        if (packageName == null) {
            return;
        }
        Iterator<Map.Entry<String, TokenEntry>> it = mTokenMap.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, TokenEntry> e = it.next();
            if (packageName.equals(e.getValue().packageName)) {
                mTokenMap.remove(e.getKey(), e.getValue());
            }
        }
    }

    /** 清除已过期的 Token，避免 Map 无限增长。 */
    public void purgeExpired() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, TokenEntry>> it = mTokenMap.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, TokenEntry> e = it.next();
            if (now - e.getValue().lastUsedAt >= IDLE_TIMEOUT_MS) {
                mTokenMap.remove(e.getKey(), e.getValue());
            }
        }
    }

    /** 当前有效 Token 数量（调试用）。 */
    public int size() {
        purgeExpired();
        return mTokenMap.size();
    }

    /**
     * 同一包名的 Token 达到上限时，淘汰最久未使用的那个。
     */
    private void evictIfFull(String packageName) {
        int count = 0;
        String oldestToken = null;
        long oldestUsedAt = Long.MAX_VALUE;
        for (Map.Entry<String, TokenEntry> e : mTokenMap.entrySet()) {
            if (packageName.equals(e.getValue().packageName)) {
                count++;
                long usedAt = e.getValue().lastUsedAt;
                if (usedAt < oldestUsedAt) {
                    oldestUsedAt = usedAt;
                    oldestToken = e.getKey();
                }
            }
        }
        if (count >= MAX_TOKENS_PER_PACKAGE && oldestToken != null) {
            mTokenMap.remove(oldestToken);
        }
    }
}
