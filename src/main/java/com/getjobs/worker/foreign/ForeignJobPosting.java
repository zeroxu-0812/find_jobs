package com.getjobs.worker.foreign;

/**
 * 三个 ATS 渠道标准化后的岗位 DTO。
 * description 一律是清洗过的纯文本；postedAt 保留渠道原始时间字符串。
 */
public record ForeignJobPosting(
        String externalId,
        String company,
        String title,
        String location,
        String department,
        String jobUrl,
        String applyUrl,
        String description,
        String postedAt) {
}
