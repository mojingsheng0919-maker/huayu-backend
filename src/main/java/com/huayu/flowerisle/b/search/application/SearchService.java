package com.huayu.flowerisle.b.search.application;

import com.huayu.flowerisle.b.common.BizException;
import com.huayu.flowerisle.b.common.TextRules;
import com.huayu.flowerisle.b.portal.api.PortalModels.Results;
import com.huayu.flowerisle.b.search.api.SearchHit;
import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerCard;
import com.huayu.flowerisle.b.species.application.SpeciesService;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialCard;
import com.huayu.flowerisle.b.tutorial.application.TutorialQueryService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

/** M06：两类公开结果共享一个分页窗口，精确匹配优先、前缀其次，再按固定 ID/类型顺序。 */
@Service
public class SearchService {

    private final SpeciesService speciesService;
    private final TutorialQueryService tutorialQueryService;

    public SearchService(SpeciesService speciesService, TutorialQueryService tutorialQueryService) {
        this.speciesService = speciesService;
        this.tutorialQueryService = tutorialQueryService;
    }

    public Results search(String q, String type, int page, int size) {
        String normalized = TextRules.normalized(q);
        if (normalized == null || normalized.length() > 80) {
            throw BizException.validation("q", "关键词长度必须为 1–80");
        }
        if (page < 1 || size < 1 || size > 100) {
            throw BizException.validation("分页参数非法");
        }
        String effectiveType =
                type == null || type.isBlank() ? "ALL" : type.trim().toUpperCase(Locale.ROOT);
        if (!List.of("ALL", "SPECIES", "TEMPLATE").contains(effectiveType)) {
            throw BizException.validation("type", "不支持的搜索类型");
        }
        List<Ranked<FlowerCard>> flowers = new ArrayList<>();
        List<Ranked<TutorialCard>> tutorials = new ArrayList<>();
        if (!"TEMPLATE".equals(effectiveType)) {
            for (SearchHit<FlowerCard> hit : speciesService.searchPublic(normalized)) {
                flowers.add(new Ranked<>(hit.card(), rank(normalized, hit.names()), 0));
            }
        }
        if (!"SPECIES".equals(effectiveType)) {
            for (SearchHit<TutorialCard> hit : tutorialQueryService.searchPublic(normalized)) {
                tutorials.add(new Ranked<>(hit.card(), rank(normalized, hit.names()), 1));
            }
        }
        List<Combined> merged = new ArrayList<>();
        for (Ranked<FlowerCard> flower : flowers) {
            merged.add(
                    new Combined(
                            flower.rank(),
                            flower.card().id(),
                            flower.typeOrder(),
                            flower.card(),
                            null));
        }
        for (Ranked<TutorialCard> tutorial : tutorials) {
            merged.add(
                    new Combined(
                            tutorial.rank(),
                            tutorial.card().id(),
                            tutorial.typeOrder(),
                            null,
                            tutorial.card()));
        }
        merged.sort(
                Comparator.comparingInt(Combined::rank)
                        .thenComparing(Combined::id)
                        .thenComparingInt(Combined::typeOrder));
        int from = (int) Math.min((long) merged.size(), (long) (page - 1) * size);
        int to = Math.min(merged.size(), from + size);
        List<FlowerCard> resultFlowers = new ArrayList<>();
        List<TutorialCard> resultTutorials = new ArrayList<>();
        for (Combined row : merged.subList(from, to)) {
            if (row.flower() != null) {
                resultFlowers.add(row.flower());
            } else {
                resultTutorials.add(row.tutorial());
            }
        }
        return new Results(
                List.copyOf(resultFlowers),
                List.copyOf(resultTutorials),
                page,
                size,
                merged.size());
    }

    private static int rank(String query, List<String> names) {
        if (names == null) {
            return 2;
        }
        int best = 2;
        for (String name : names) {
            String normalizedName = TextRules.normalized(name);
            if (normalizedName == null) {
                continue;
            }
            if (normalizedName.equals(query)) {
                return 0;
            }
            if (normalizedName.startsWith(query)) {
                best = 1;
            }
        }
        return best;
    }

    private record Ranked<T>(T card, int rank, int typeOrder) {}

    private record Combined(
            int rank, String id, int typeOrder, FlowerCard flower, TutorialCard tutorial) {}
}
