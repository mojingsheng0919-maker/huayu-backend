package com.huayu.flowerisle.b.tutorial.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TutorialStepMapper extends BaseMapper<TutorialStepEntity> {

    @Delete("DELETE FROM tutorial_step WHERE tutorial_id = #{tutorialId}")
    int deleteByTutorialId(@Param("tutorialId") String tutorialId);

    @Select(
            "SELECT * FROM tutorial_step WHERE tutorial_id = #{tutorialId} ORDER BY position ASC,"
                    + " id ASC")
    List<TutorialStepEntity> findOrdered(@Param("tutorialId") String tutorialId);
}
