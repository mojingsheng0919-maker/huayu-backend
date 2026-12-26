package com.huayu.flowerisle.b.species.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SpeciesAliasMapper extends BaseMapper<SpeciesAliasEntity> {

    @Delete("DELETE FROM species_alias WHERE species_id = #{speciesId}")
    int deleteBySpeciesId(@Param("speciesId") String speciesId);
}

