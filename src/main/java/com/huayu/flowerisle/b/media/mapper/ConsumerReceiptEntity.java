package com.huayu.flowerisle.b.media.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("consumer_receipt")
public class ConsumerReceiptEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String consumer;
    private String eventId;
    private String eventType;
    private String targetType;
    private String targetId;
    private Long targetVersion;
    private LocalDateTime occurredAt;
    private String traceId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}

