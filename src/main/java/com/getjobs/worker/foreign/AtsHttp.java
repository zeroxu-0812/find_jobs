package com.getjobs.worker.foreign;

import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** ATS 公开接口的共享 GET：统一超时和 UA，非 200 直接抛错带状态码 */
final class AtsHttp {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            // 跟随 JVM 系统代理设置（-Dhttps.proxyHost 等），公司网络下也能拉渠道
            .proxy(ProxySelector.getDefault())
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private AtsHttp() {
    }

    static String get(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .header("Accept", "application/json")
                .header("User-Agent", "find-jobs/2.0 (personal job search tool)")
                .GET()
                .build();
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            String body = response.body() == null ? "" : response.body();
            if (body.length() > 200) {
                body = body.substring(0, 200);
            }
            throw new IllegalStateException(
                    "ATS 接口返回 HTTP " + response.statusCode() + "：" + url + " " + body.strip());
        }
        return response.body();
    }

    /** board token 只允许 URL 安全字符，防止拼出意料之外的路径 */
    static String requireSafeToken(String boardToken) {
        if (boardToken == null || !boardToken.matches("[A-Za-z0-9._-]{1,100}")) {
            throw new IllegalArgumentException("board token 不合法: " + boardToken);
        }
        return boardToken;
    }
}
