package com.getjobs.application.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * foreign_job 表实体：从外资企业 ATS 渠道同步下来的岗位。
 * status 流转：NEW -> SHORTLISTED -> APPLYING -> APPLIED -> INTERVIEW/REJECTED，
 * 不符合过滤条件的是 FILTERED，投递预填/提交失败的是 FAILED。
 */
@Data
@TableName("foreign_job")
public class ForeignJobEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String provider;

    /** 渠道内的岗位 id，与 provider 组成唯一键去重 */
    @TableField("external_id")
    private String externalId;

    @TableField("board_token")
    private String boardToken;

    private String company;
    private String title;
    private String location;
    private String department;

    @TableField("job_url")
    private String jobUrl;

    @TableField("apply_url")
    private String applyUrl;

    /** 纯文本岗位描述（HTML 已清洗） */
    private String description;

    @TableField("posted_at")
    private String postedAt;

    /** AI 匹配分 0-100，未打分时为空 */
    @TableField("match_score")
    private Integer matchScore;

    @TableField("match_reason")
    private String matchReason;

    @TableField("cover_letter")
    private String coverLetter;

    private String status;

    /** 最近一次投递失败原因 */
    @TableField("apply_error")
    private String applyError;

    @TableField("applied_at")
    private LocalDateTime appliedAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
