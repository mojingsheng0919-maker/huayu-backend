package com.huayu.flowerisle.b.tutorial.mapper;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("tutorial_step")
public class TutorialStepEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String tutorialId;
    private String stepId;
    private Integer position;
    private String stepText;
    private String mediaId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}

