package com.huayu.flowerisle.b.species.mapper;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("content_idempotency")
public class ContentIdempotencyEntity {
    private String actorId;
    private String operation;
    private String idemKey;
    private String requestHash;
    private String state;
    private String resourceId;
    private Long resourceVersion;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime expiresAt;
}

