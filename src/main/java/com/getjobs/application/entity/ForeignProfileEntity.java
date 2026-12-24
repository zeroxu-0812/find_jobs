package com.getjobs.application.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * foreign_profile 表实体：申请人档案（单行）。
 * 种子为空，全部由用户在页面上填写；投递预填和 AI 匹配/cover letter 都读这里。
 */
@Data
@TableName("foreign_profile")
public class ForeignProfileEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("full_name")
    private String fullName;

    private String email;
    private String phone;
    private String linkedin;
    private String github;

    /** 本机简历文件绝对路径，投递时自动上传；留空则手动上传 */
    @TableField("resume_path")
    private String resumePath;

    private String location;

    /** 工作许可说明，如 "Authorized to work in China, no sponsorship required" */
    @TableField("work_authorization")
    private String workAuthorization;

    @TableField("notice_period")
    private String noticePeriod;

    @TableField("salary_expectation")
    private String salaryExpectation;

    /** 个人技能/经历摘要（建议英文），AI 打分和写 cover letter 的依据 */
    private String summary;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
