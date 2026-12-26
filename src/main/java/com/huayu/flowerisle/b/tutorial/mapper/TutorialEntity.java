package com.huayu.flowerisle.b.tutorial.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("tutorial")
public class TutorialEntity {
    @TableId(type = IdType.INPUT)
    private String id;

    private String title;
    private String speciesId;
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

