package com.huayu.flowerisle.b.media.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("media_job")
public class MediaJobEntity {
    @TableId(type = IdType.INPUT)
    private String id;

    private String jobType;
    private String dedupKey;
    private String mediaId;
    private String targetType;
    private String targetId;
    private Long targetVersion;
    private String payloadJson;
    private String state;
    private Integer attempts;
    private LocalDateTime nextAttemptAt;
    private LocalDateTime leaseUntil;
    private String lastError;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}

