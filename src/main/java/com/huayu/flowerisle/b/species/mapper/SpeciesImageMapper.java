package com.huayu.flowerisle.b.species.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SpeciesImageMapper extends BaseMapper<SpeciesImageEntity> {

    @Delete("DELETE FROM species_image WHERE species_id = #{speciesId}")
    int deleteBySpeciesId(@Param("speciesId") String speciesId);

    @Select(
            "SELECT * FROM species_image WHERE species_id = #{speciesId} ORDER BY position ASC, id"
                    + " ASC")
    List<SpeciesImageEntity> findOrdered(@Param("speciesId") String speciesId);
}
