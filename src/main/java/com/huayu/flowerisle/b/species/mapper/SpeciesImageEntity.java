package com.huayu.flowerisle.b.species.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("species_image")
public class SpeciesImageEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String speciesId;
    private String mediaId;
    private Integer position;
    private String altText;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}

