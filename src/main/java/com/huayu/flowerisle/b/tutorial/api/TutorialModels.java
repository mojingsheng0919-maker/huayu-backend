package com.huayu.flowerisle.b.tutorial.api;

import com.huayu.flowerisle.b.species.api.SpeciesModels.Pic;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Seo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class TutorialModels {

    private TutorialModels() {}

    public enum PubState {
        DRAFT,
        PUBLISHED,
        TAKEDOWN
    }

    public enum PublicSort {
        LATEST,
        HOT,
        FAVORITES
    }

    public enum AdminSort {
        LATEST,
        FAVORITES
    }

    public record Material(
            @NotNull @Size(max = 160) String name,
            @NotNull @Size(max = 120) String amount,
            @Size(max = 500) String note,
            @Size(max = 500) String substitute) {}

    public record Step(
            @NotBlank @Size(max = 80) String stepId,
            @NotNull @Min(0) Integer position,
            @NotNull @Size(max = 10_000) String text,
            @Size(max = 40) String mediaId) {}

    public record TutorialForm(
            @NotBlank @Size(max = 160) String title,
            @NotBlank @Size(max = 40) String speciesId,
            @Size(max = 40) String coverId,
            @Size(max = 100) String authorName,
            @Min(1) @Max(5) Integer difficulty,
            @Min(0) Integer minutes,
            @Size(max = 100) List<@NotNull @Valid Material> materials,
            @Size(max = 100) List<@Size(max = 160) String> tools,
            @Size(max = 100) List<@NotNull @Valid Step> steps,
            @Size(max = 10_000) String tips,
            @Valid Seo seo,
            @Size(max = 120) String sourceRef) {}

    public record TutorialUpdate(@NotNull @Min(0) Long version, @NotNull @Valid TutorialForm form) {}

    /** 公开字段白名单；非编辑版、无 sourceRef、无内部台账。 */
    public record TutorialPublic(
            String title,
            String speciesId,
            String coverId,
            String authorName,
            Integer difficulty,
            Integer minutes,
            List<Material> materials,
            List<String> tools,
            List<Step> steps,
            String tips,
            Seo seo) {}

    public record TutorialCard(
            String id,
            String title,
            String speciesId,
            Integer difficulty,
            Integer minutes,
            int materialCount,
            long favoriteCount,
            Pic cover,
            String status,
            Long version) {}

    public record TutorialDetail(
            TutorialPublic tutorial,
            List<Pic> images,
            List<com.huayu.flowerisle.b.portal.api.PortalModels.WorkCard> works,
            long version,
            long favoriteCount,
            String id) {}

    public record TutorialEdit(
            String id,
            TutorialForm form,
            long version,
            PubState status,
            List<Pic> images) {}

    public record Tutorials(List<TutorialCard> items, long page, int size, long total) {}
}
