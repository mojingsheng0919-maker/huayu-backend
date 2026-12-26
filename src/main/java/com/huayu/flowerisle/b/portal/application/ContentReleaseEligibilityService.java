package com.huayu.flowerisle.b.portal.application;

import com.huayu.flowerisle.b.media.api.ContentKind;
import com.huayu.flowerisle.b.media.port.ContentReleaseEligibilityPort;
import com.huayu.flowerisle.b.portal.port.WorkVisibilityPort;
import com.huayu.flowerisle.b.species.mapper.SpeciesMapper;
import com.huayu.flowerisle.b.tutorial.mapper.TutorialMapper;
import org.springframework.stereotype.Service;

@Service
public class ContentReleaseEligibilityService implements ContentReleaseEligibilityPort {

    private final WorkVisibilityPort workVisibility;
    private final SpeciesMapper speciesMapper;
    private final TutorialMapper tutorialMapper;

    public ContentReleaseEligibilityService(
            WorkVisibilityPort workVisibility,
            SpeciesMapper speciesMapper,
            TutorialMapper tutorialMapper) {
        this.workVisibility = workVisibility;
        this.speciesMapper = speciesMapper;
        this.tutorialMapper = tutorialMapper;
    }

    @Override
    public boolean isPublicAtRevision(ContentKind kind, String targetId, long revision) {
        return switch (kind) {
            case WORK -> workVisibility.isPublicAtRevision(targetId, revision);
            case SPECIES -> speciesMapper.countPublicAtVersion(targetId, revision) > 0;
            case TEMPLATE -> tutorialMapper.countPublicAtVersion(targetId, revision) > 0;
        };
    }
}

