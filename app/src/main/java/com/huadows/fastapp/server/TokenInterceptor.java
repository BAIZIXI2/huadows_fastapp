// 文件路径: app/src/main/java/com/huadows/fastapp/server/TokenInterceptor.java
package com.huadows.fastapp.server;

import androidx.annotation.NonNull;

import com.yanzhenjie.andserver.annotation.Interceptor; // 重新添加 @Interceptor 注解
import com.yanzhenjie.andserver.error.HttpException;
import com.yanzhenjie.andserver.framework.HandlerInterceptor;
import com.yanzhenjie.andserver.framework.handler.RequestHandler;
import com.yanzhenjie.andserver.http.HttpRequest;
import com.yanzhenjie.andserver.http.HttpResponse;

/**
 * 验证请求头中是否包含有效 Token 的拦截器。
 * 使用 @Interceptor 注解，让 AndServer 自动扫描并全局应用。
 *
 * Token 的有效性判断统一由 {@link TokenManager} 负责：内存态、带空闲超时、可吊销。
 * 校验失败统一返回 401，客户端收到 401 后会重新握手换取新 Token 并重试。
 */
@Interceptor
public class TokenInterceptor implements HandlerInterceptor {

    @Override
    public boolean onIntercept(@NonNull HttpRequest request, @NonNull HttpResponse response, @NonNull RequestHandler handler) throws Exception {
        String path = request.getPath();

        // ====================== 关键修复点 ======================
        // 在拦截器内部判断路径。
        // 只对 /app/ 与 /icon 路径执行 Token 验证逻辑，其余路径直接放行。
        if (!path.startsWith("/app/") && !path.startsWith("/icon")) {
            return false;
        }
        // =======================================================

        // --- 以下是原来的验证逻辑，现在只对 /app/ 与 /icon 路径生效 ---
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            // 校验通过会顺带刷新该 Token 的活跃时间；过期/已吊销的 Token 返回 null
            String packageName = TokenManager.get().getPackageNameForToken(token);
            if (packageName != null) {
                request.setAttribute("callerPackageName", packageName);
                return false; // 验证通过，继续执行请求
            }
        }

        // 验证失败（缺失/无效/已过期/已吊销），抛出401未授权异常
        throw new HttpException(401, "无效访问");
    }
}