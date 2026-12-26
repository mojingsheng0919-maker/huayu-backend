package com.huayu.flowerisle.b.portal.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("visit_daily")
public class VisitDailyEntity {
    @TableId(type = IdType.INPUT)
    private LocalDate visitDate;

    private Integer uv;
    private String source;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}

