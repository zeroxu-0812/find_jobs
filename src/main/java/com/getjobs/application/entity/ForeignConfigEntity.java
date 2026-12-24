package com.getjobs.application.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** foreign_config 表实体：外资岗位过滤与投递配置（单行） */
@Data
@TableName("foreign_config")
public class ForeignConfigEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 标题/描述必须包含的关键词，逗号分隔，留空表示不过滤 */
    @TableField("include_keywords")
    private String includeKeywords;

    /** 标题/描述包含任一即过滤，逗号分隔 */
    @TableField("exclude_keywords")
    private String excludeKeywords;

    /** 地点白名单，逗号分隔；岗位 location 包含任一才算通过 */
    private String locations;

    /**
     * 是否自动点击提交。默认 0：预填完停在提交前，由用户在浏览器里确认。
     * 自动提交一旦点错无法撤回，且部分 ATS 有验证码/自定义问题必须人工处理。
     */
    @TableField("auto_submit")
    private Integer autoSubmit;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
