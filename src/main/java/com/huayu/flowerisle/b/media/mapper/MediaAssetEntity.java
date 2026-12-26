package com.huayu.flowerisle.b.media.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("media_asset")
public class MediaAssetEntity {
    @TableId(type = IdType.INPUT)
    private String id;

    private String ownerId;
    private String purpose;
    private String declaredMime;
    private Long declaredBytes;
    private String declaredSha256;
    private String quarantineKey;
    private String immutableKey;
    private String providerVersionId;
    private String previewKey;
    private String stagedPublicKey;
    private String publicKey;
    private String actualMime;
    private Long actualBytes;
    private String actualSha256;
    private Integer width;
    private Integer height;
    private String state;
    private String rejectReason;
    private LocalDateTime uploadExpiresAt;
    private LocalDateTime confirmedAt;
    private LocalDateTime processedAt;
    private LocalDateTime releasedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}

