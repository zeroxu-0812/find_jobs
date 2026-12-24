package com.getjobs.application.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** foreign_board 表实体：一个外资企业的公开 ATS 招聘渠道（Greenhouse/Lever/Ashby） */
@Data
@TableName("foreign_board")
public class ForeignBoardEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    /** greenhouse / lever / ashby */
    private String provider;

    /** ATS 上的公司标识，即公开 API 路径里的 board/company 段 */
    @TableField("board_token")
    private String boardToken;

    @TableField("company_name")
    private String companyName;

    /** 1 启用同步，0 停用 */
    private Integer enabled;

    @TableField("last_sync_at")
    private LocalDateTime lastSyncAt;

    /** 最近一次同步失败原因，成功后清空 */
    @TableField("last_error")
    private String lastError;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
