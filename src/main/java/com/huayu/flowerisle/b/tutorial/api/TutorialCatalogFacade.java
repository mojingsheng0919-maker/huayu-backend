package com.huayu.flowerisle.b.tutorial.api;

import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialPublic;
import java.util.Optional;

public interface TutorialCatalogFacade {

    boolean isPublishedTemplate(String templateId);

    Optional<TutorialPublic> findPublishedTemplate(String templateId);

    boolean templateMatchesSpecies(String templateId, String speciesId);
}

