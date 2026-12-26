package com.huayu.flowerisle.b.tutorial.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("material")
public class MaterialEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String tutorialId;
    private Integer position;
    private String name;
    private String amount;
    private String note;
    private String substitute;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}

