package com.huayu.flowerisle.b.species.api;

import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerPublic;
import java.util.Optional;

/** 给 A/C 校验公开花种引用、读取可预填数据；不暴露编辑稿或 sourceRef。 */
public interface SpeciesCatalogFacade {

    boolean isPublishedSpecies(String speciesId);

    Optional<FlowerPublic> findPublishedSpecies(String speciesId);
}

