package com.huayu.flowerisle.b.species.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("content_audit_log")
public class ContentAuditLogEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String actorId;
    private String action;
    private String targetType;
    private String targetId;
    private Long targetVersion;
    private String reason;
    private String beforeJson;
    private String afterJson;
    private String traceId;
    private LocalDateTime createdAt;
}

