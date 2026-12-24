package com.getjobs.worker.foreign;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** 地点/关键词过滤逻辑测试 */
class ForeignJobFilterTest {

    private static final List<String> LOCATIONS = ForeignJobFilter.parseList(
            "China, Shanghai, Beijing, Shenzhen, Guangzhou, Hangzhou, Hong Kong, Remote, APAC, Singapore");

    private ForeignJobPosting job(String title, String location, String description) {
        return new ForeignJobPosting("1", "Acme", title, location, "Eng",
                "https://example.com/job", "https://example.com/apply", description, "");
    }

    @Test
    void passesTargetLocations() {
        assertNull(ForeignJobFilter.filterReason(
                job("Engineer", "Shanghai, China", ""), LOCATIONS, List.of(), List.of()));
        assertNull(ForeignJobFilter.filterReason(
                job("Engineer", "Hybrid; Singapore", ""), LOCATIONS, List.of(), List.of()));
        assertNull(ForeignJobFilter.filterReason(
                job("Engineer", "Remote - APAC", ""), LOCATIONS, List.of(), List.of()));
        assertNull(ForeignJobFilter.filterReason(
                job("Engineer", "Remote", ""), LOCATIONS, List.of(), List.of()));
    }

    @Test
    void filtersOtherLocationsAndRestrictedRemote() {
        assertNotNull(ForeignJobFilter.filterReason(
                job("Engineer", "Austin, TX", ""), LOCATIONS, List.of(), List.of()));
        // 只对美国开放的远程岗不该因为包含 Remote 混进来
        assertNotNull(ForeignJobFilter.filterReason(
                job("Engineer", "Remote - USA", ""), LOCATIONS, List.of(), List.of()));
        assertNotNull(ForeignJobFilter.filterReason(
                job("Engineer", "Remote (EMEA)", ""), LOCATIONS, List.of(), List.of()));
        // 同时面向目标地区则放行
        assertNull(ForeignJobFilter.filterReason(
                job("Engineer", "Remote - USA; Singapore", ""), LOCATIONS, List.of(), List.of()));
    }

    @Test
    void includeAndExcludeKeywords() {
        ForeignJobPosting backend = job("Backend Engineer", "Singapore", "Java and Spring");
        assertNull(ForeignJobFilter.filterReason(backend, LOCATIONS, List.of("java"), List.of()));
        assertNotNull(ForeignJobFilter.filterReason(backend, LOCATIONS, List.of("golang"), List.of()));
        assertNotNull(ForeignJobFilter.filterReason(backend, LOCATIONS, List.of(), List.of("spring")));
        // 地点白名单为空表示不过滤地点
        assertNull(ForeignJobFilter.filterReason(
                job("Engineer", "Austin, TX", ""), List.of(), List.of(), List.of()));
    }
}
