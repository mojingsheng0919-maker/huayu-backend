package com.huayu.flowerisle.b.species.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("species")
public class SpeciesEntity {
    @TableId(type = IdType.INPUT)
    private String id;

    private String name;
    private String slug;
    private String status;
    private Long version;
    private String draftJson;
    private String publishedSnapshot;
    private Long publishedVersion;
    private LocalDateTime publishedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String createdBy;
    private String updatedBy;
    private String publishedBy;
}

