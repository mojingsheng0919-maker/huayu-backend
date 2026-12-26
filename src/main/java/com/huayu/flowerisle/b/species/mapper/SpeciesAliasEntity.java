package com.huayu.flowerisle.b.species.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("species_alias")
public class SpeciesAliasEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String speciesId;
    private String aliasName;
    private String normalizedName;
    private Integer position;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}

