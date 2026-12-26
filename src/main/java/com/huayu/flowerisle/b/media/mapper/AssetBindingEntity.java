package com.huayu.flowerisle.b.media.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("asset_binding")
public class AssetBindingEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String assetId;
    private String targetType;
    private String targetId;
    private Long targetVersion;
    private String boundBy;
    private Boolean activePublic;
    private LocalDateTime releasedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}

