package com.getjobs.worker.foreign;

import java.util.List;
import java.util.Locale;

/**
 * 外资岗位过滤：地点白名单 + 标题/描述关键词包含/排除。
 * 全部大小写不敏感的子串匹配，配置里逗号分隔。
 */
public final class ForeignJobFilter {

    /**
     * "Remote - USA" 这类只对特定国家开放的远程岗，不该因为包含 Remote
     * 就混进面向中国/APAC 的列表；但如果同时写了 APAC/China 等目标地区则放行。
     */
    private static final List<String> REMOTE_RESTRICTED = List.of(
            "remote - usa", "remote - us", "remote (us", "remote, us", "us only",
            "united states only", "remote - canada", "remote - europe", "remote - emea",
            "remote (emea", "europe only", "emea only", "remote - uk", "uk only");
    private static final List<String> TARGET_REGIONS = List.of(
            "china", "hong kong", "apac", "asia", "singapore", "taiwan", "japan", "global");

    private ForeignJobFilter() {
    }

    public static List<String> parseList(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(csv.split("[,，;；\n]"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /**
     * @return null 表示通过；否则是被过滤的原因（给同步统计和排查用）
     */
    public static String filterReason(ForeignJobPosting job, List<String> locations,
                                      List<String> includeKeywords, List<String> excludeKeywords) {
        String location = lower(job.location());
        if (!locations.isEmpty()) {
            boolean matched = locations.stream()
                    .map(ForeignJobFilter::lower)
                    .anyMatch(location::contains);
            if (matched && isRestrictedRemote(location, locations)) {
                matched = false;
            }
            if (!matched) {
                return "地点不匹配: " + job.location();
            }
        }
        String titleAndDesc = lower(job.title()) + "\n" + lower(job.description());
        if (!includeKeywords.isEmpty()) {
            boolean matched = includeKeywords.stream()
                    .map(ForeignJobFilter::lower)
                    .anyMatch(titleAndDesc::contains);
            if (!matched) {
                return "不包含任一目标关键词";
            }
        }
        for (String keyword : excludeKeywords) {
            if (titleAndDesc.contains(lower(keyword))) {
                return "命中排除关键词: " + keyword;
            }
        }
        return null;
    }

    private static boolean isRestrictedRemote(String location, List<String> wantedLocations) {
        // 用户白名单里没写 Remote 时，这个守卫不该误伤
        boolean wantsRemote = wantedLocations.stream()
                .anyMatch(l -> lower(l).contains("remote"));
        if (!wantsRemote) {
            return false;
        }
        boolean restricted = REMOTE_RESTRICTED.stream().anyMatch(location::contains);
        if (!restricted) {
            return false;
        }
        // 同时面向目标地区的远程岗放行，如 "Remote - APAC"、"Remote, Global"
        return TARGET_REGIONS.stream().noneMatch(location::contains);
    }

    private static String lower(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT);
    }
}
