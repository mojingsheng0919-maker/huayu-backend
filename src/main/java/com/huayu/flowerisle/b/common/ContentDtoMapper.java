package com.huayu.flowerisle.b.common;

import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerForm;
import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerPublic;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialForm;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialPublic;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface ContentDtoMapper {

    FlowerPublic toPublic(FlowerForm form);

    TutorialPublic toPublic(TutorialForm form);
}

