package com.huayu.flowerisle.b.species.api;

import com.huayu.flowerisle.b.portal.api.PortalModels;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class SpeciesModels {

    private SpeciesModels() {}

    public enum PetSafety {
        SAFE,
        UNSAFE,
        UNKNOWN
    }

    public enum PubState {
        DRAFT,
        PUBLISHED,
        TAKEDOWN
    }

    public enum Sort {
        LATEST,
        HOT
    }

    public enum BatchAction {
        PUBLISH,
        TAKEDOWN
    }

    public record Pic(String mediaId, String url, int width, int height, String alt) {}

    public record Seo(
            @NotNull @Size(max = 200) String title, @NotNull @Size(max = 500) String description) {}

    public record FlowerForm(
            @NotBlank @Size(max = 100) String name,
            @NotBlank
                    @Size(max = 160)
                    @Pattern(
                            regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$",
                            message = "slug 只能由小写字母、数字和单个连字符组成")
                    String slug,
            @Size(max = 200) String scientificName,
            @Size(max = 100) List<@NotBlank @Size(max = 160) String> aliases,
            @Size(max = 120) String family,
            @Size(max = 120) String genus,
            @Size(max = 120) String season,
            @Size(max = 200) String bloom,
            @Size(max = 1000) String meaning,
            @Min(1) @Max(5) Integer difficulty,
            @Size(max = 300) String light,
            @Size(max = 300) String watering,
            @Size(max = 300) String temperature,
            @Size(max = 500) String toxicity,
            PetSafety petSafety,
            @Size(max = 100) List<@NotBlank @Size(max = 40) String> mediaIds,
            @Size(max = 50_000) String body,
            @Min(0) Integer weight,
            @Valid Seo seo,
            @Size(max = 120) String sourceRef) {}

    public record FlowerUpdate(@NotNull @Min(0) Long version, @NotNull @Valid FlowerForm form) {}

    /** 公开字段白名单；严禁加入 sourceRef、状态、审计或内部键。 */
    public record FlowerPublic(
            String name,
            String slug,
            String scientificName,
            List<String> aliases,
            String family,
            String genus,
            String season,
            String bloom,
            String meaning,
            Integer difficulty,
            String light,
            String watering,
            String temperature,
            String toxicity,
            PetSafety petSafety,
            List<String> mediaIds,
            String body,
            Seo seo) {}

    public record FlowerCard(
            String id,
            String name,
            String slug,
            String scientificName,
            String meaning,
            String season,
            String bloom,
            Integer difficulty,
            Pic cover,
            String status,
            Long version,
            Integer weight) {}

    public record FlowerDetail(
            FlowerPublic flower,
            List<Pic> gallery,
            List<TutorialModels.TutorialCard> tutorials,
            List<PortalModels.WorkCard> works,
            long version,
            String id) {}

    public record FlowerEdit(
            String id,
            FlowerForm form,
            long version,
            PubState status,
            List<Pic> images) {}

    public record Flowers(List<FlowerCard> items, long page, int size, long total) {}

    public record Saved(String id, long version) {}

    public record Batch(@Size(min = 1, max = 100) List<@NotNull @Valid Saved> items, @NotNull BatchAction action) {}

    public record ItemResult(String id, boolean ok, String code, Long version) {}

    public record BatchResult(List<ItemResult> items) {}
}
