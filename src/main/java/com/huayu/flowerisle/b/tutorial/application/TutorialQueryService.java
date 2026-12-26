package com.huayu.flowerisle.b.tutorial.application;

import com.huayu.flowerisle.b.common.BizException;
import com.huayu.flowerisle.b.common.JsonSupport;
import com.huayu.flowerisle.b.common.Roles;
import com.huayu.flowerisle.b.common.TextRules;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.media.api.MediaReadFacade;
import com.huayu.flowerisle.b.portal.api.PortalModels.WorkCard;
import com.huayu.flowerisle.b.portal.api.SearchHit;
import com.huayu.flowerisle.b.portal.application.RedisCatalogCache;
import com.huayu.flowerisle.b.portal.application.RedisCatalogCache.CacheLookup;
import com.huayu.flowerisle.b.portal.infra.PortalMetrics;
import com.huayu.flowerisle.b.portal.port.InteractionMetricsPort;
import com.huayu.flowerisle.b.portal.port.PublicWorkQueryPort;
import com.huayu.flowerisle.b.security.CurrentActor;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Pic;
import com.huayu.flowerisle.b.tutorial.api.TutorialCatalogFacade;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.AdminSort;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.Material;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.PubState;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.PublicSort;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.Step;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialCard;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialDetail;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialForm;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialPublic;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.Tutorials;
import com.huayu.flowerisle.b.tutorial.mapper.TutorialEntity;
import com.huayu.flowerisle.b.tutorial.mapper.TutorialMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class TutorialQueryService implements TutorialCatalogFacade {

    private static final Logger log = LoggerFactory.getLogger(TutorialQueryService.class);
    private static final String TARGET = "TEMPLATE";

    private final TutorialMapper tutorialMapper;
    private final MediaReadFacade mediaRead;
    private final InteractionMetricsPort interactionMetrics;
    private final PublicWorkQueryPort workQuery;
    private final RedisCatalogCache catalogCache;
    private final PortalMetrics metrics;
    private final FlowerIsleProperties properties;
    private final JsonSupport json;

    public TutorialQueryService(
            TutorialMapper tutorialMapper,
            MediaReadFacade mediaRead,
            InteractionMetricsPort interactionMetrics,
            PublicWorkQueryPort workQuery,
            RedisCatalogCache catalogCache,
            PortalMetrics metrics,
            FlowerIsleProperties properties,
            JsonSupport json) {
        this.tutorialMapper = tutorialMapper;
        this.mediaRead = mediaRead;
        this.interactionMetrics = interactionMetrics;
        this.workQuery = workQuery;
        this.catalogCache = catalogCache;
        this.metrics = metrics;
        this.properties = properties;
        this.json = json;
    }

    public Tutorials listAdmin(
            CurrentActor actor,
            int page,
            int size,
            String q,
            Integer difficulty,
            String speciesId,
            PubState status,
            AdminSort sort) {
        requireEditor(actor);
        if (page < 1 || size < 1 || size > 100) {
            throw BizException.validation("分页参数非法");
        }
        if (difficulty != null && (difficulty < 1 || difficulty > 5)) {
            throw BizException.validation("difficulty", "必须在 1–5 之间");
        }
        String pattern = optionalPattern(q, 80);
        String species = TextRules.trimToNull(speciesId);
        if (species != null && species.length() > 40) {
            throw BizException.validation("speciesId", "长度超过上限");
        }
        AdminSort effective = sort == null ? AdminSort.LATEST : sort;
        if (effective == AdminSort.LATEST) {
            long total =
                    tutorialMapper.countAdmin(
                            status == null ? null : status.name(), species, difficulty, pattern);
            List<TutorialEntity> rows =
                    tutorialMapper.findAdminPage(
                            status == null ? null : status.name(),
                            species,
                            difficulty,
                            pattern,
                            size,
                            (long) (page - 1) * size);
            return new Tutorials(toCards(rows, actor, true), page, size, total);
        }
        try {
            List<TutorialEntity> all = loadAdminCandidates(status, species, difficulty, pattern);
            if (all.isEmpty()) {
                return new Tutorials(List.of(), page, size, 0);
            }
            Map<String, Long> favorites = favoriteCountsOrThrow(ids(all));
            all.sort(
                    Comparator.comparingLong(
                                    (TutorialEntity e) -> favorites.getOrDefault(e.getId(), 0L))
                            .reversed()
                            .thenComparing(TutorialEntity::getId));
            int from = Math.min(all.size(), (page - 1) * size);
            int to = Math.min(all.size(), from + size);
            return new Tutorials(
                    toCards(all.subList(from, to), actor, true), page, size, all.size());
        } catch (RuntimeException ex) {
            metrics.degraded("admin_templates_favorites_fallback_latest");
            log.warn("admin tutorial FAVORITES sort degraded to LATEST");
            return listAdmin(actor, page, size, q, difficulty, speciesId, status, AdminSort.LATEST);
        }
    }

    private List<TutorialEntity> loadAdminCandidates(
            PubState status, String species, Integer difficulty, String pattern) {
        int fetchSize = 100;
        List<TutorialEntity> all = new ArrayList<>();
        long offset = 0;
        while (true) {
            List<TutorialEntity> chunk =
                    tutorialMapper.findAdminPage(
                            status == null ? null : status.name(),
                            species,
                            difficulty,
                            pattern,
                            fetchSize,
                            offset);
            all.addAll(chunk);
            if (chunk.size() < fetchSize) {
                return all;
            }
            offset += fetchSize;
        }
    }

    public Tutorials listPublic(
            String q,
            Integer difficulty,
            Integer maxMinutes,
            String material,
            String speciesId,
            PublicSort sort,
            int page,
            int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw BizException.validation("分页参数非法");
        }
        if (difficulty != null && (difficulty < 1 || difficulty > 5)) {
            throw BizException.validation("difficulty", "必须在 1–5 之间");
        }
        if (maxMinutes != null && maxMinutes < 0) {
            throw BizException.validation("maxMinutes", "不能为负数");
        }
        String pattern = optionalPattern(q, 80);
        String materialPattern = optionalPattern(material, 80);
        String species = TextRules.trimToNull(speciesId);
        if (species != null && species.length() > 40) {
            throw BizException.validation("speciesId", "长度超过上限");
        }
        PublicSort effective = sort == null ? PublicSort.LATEST : sort;
        if (effective == PublicSort.LATEST) {
            return listPublicLatest(
                    pattern, materialPattern, difficulty, maxMinutes, species, page, size);
        }
        try {
            List<TutorialEntity> all =
                    loadPublicCandidates(pattern, materialPattern, difficulty, maxMinutes, species);
            if (all.isEmpty()) {
                return new Tutorials(List.of(), page, size, 0);
            }
            List<String> ids = ids(all);
            Map<String, Long> favorites = favoriteCountsOrThrow(ids);
            Map<String, Long> works =
                    effective == PublicSort.HOT
                            ? workQuery.publicWorkCountsByTemplate(ids)
                            : Map.of();
            if (works == null) {
                throw new IllegalStateException("work counts returned null");
            }
            Comparator<TutorialEntity> comparator =
                    Comparator.comparingLong(
                                    (TutorialEntity e) -> {
                                        long fav = favorites.getOrDefault(e.getId(), 0L);
                                        return effective == PublicSort.HOT
                                                ? Math.addExact(
                                                        Math.multiplyExact(fav, 3L),
                                                        works.getOrDefault(e.getId(), 0L))
                                                : fav;
                                    })
                            .reversed()
                            .thenComparing(TutorialEntity::getId);
            all.sort(comparator);
            int from = Math.min(all.size(), (page - 1) * size);
            int to = Math.min(all.size(), from + size);
            return new Tutorials(
                    toCards(all.subList(from, to), null, false), page, size, all.size());
        } catch (RuntimeException ex) {
            metrics.degraded("tutorial_" + effective.name().toLowerCase() + "_fallback_latest");
            log.warn("tutorial {} sort degraded to LATEST", effective);
            return listPublicLatest(
                    pattern, materialPattern, difficulty, maxMinutes, species, page, size);
        }
    }

    private Tutorials listPublicLatest(
            String pattern,
            String materialPattern,
            Integer difficulty,
            Integer maxMinutes,
            String speciesId,
            int page,
            int size) {
        long total =
                tutorialMapper.countPublic(
                        pattern, materialPattern, difficulty, maxMinutes, speciesId);
        List<TutorialEntity> rows =
                tutorialMapper.findPublic(
                        pattern,
                        materialPattern,
                        difficulty,
                        maxMinutes,
                        speciesId,
                        size,
                        (long) (page - 1) * size);
        return new Tutorials(toCards(rows, null, false), page, size, total);
    }

    private List<TutorialEntity> loadPublicCandidates(
            String pattern,
            String materialPattern,
            Integer difficulty,
            Integer maxMinutes,
            String speciesId) {
        int fetchSize = 100;
        List<TutorialEntity> all = new ArrayList<>();
        long offset = 0;
        while (true) {
            List<TutorialEntity> chunk =
                    tutorialMapper.findPublic(
                            pattern,
                            materialPattern,
                            difficulty,
                            maxMinutes,
                            speciesId,
                            fetchSize,
                            offset);
            all.addAll(chunk);
            if (chunk.size() < fetchSize) {
                return all;
            }
            offset += fetchSize;
        }
    }

    public TutorialDetail getPublic(String id) {
        if (id == null || id.isBlank() || id.length() > 40) {
            throw BizException.notFound();
        }
        CacheLookup<TutorialDetail> cached = catalogCache.lookupTutorial(id);
        if (cached.present()) {
            if (cached.value() == null) {
                throw BizException.notFound();
            }
            return cached.value();
        }
        TutorialEntity entity = tutorialMapper.selectById(id);
        if (entity == null
                || !PubState.PUBLISHED.name().equals(entity.getStatus())
                || entity.getPublishedSnapshot() == null) {
            catalogCache.storeTutorialNull(id);
            throw BizException.notFound();
        }
        TutorialDetail detail = buildDetail(entity);
        catalogCache.storeTutorial(id, detail);
        return detail;
    }

    private TutorialDetail buildDetail(TutorialEntity entity) {
        TutorialPublic tutorial = json.read(entity.getPublishedSnapshot(), TutorialPublic.class);
        List<String> mediaIds = new ArrayList<>();
        if (tutorial.coverId() != null) {
            mediaIds.add(tutorial.coverId());
        }
        if (tutorial.steps() != null) {
            for (Step step : tutorial.steps()) {
                if (step.mediaId() != null && !mediaIds.contains(step.mediaId())) {
                    mediaIds.add(step.mediaId());
                }
            }
        }
        Map<String, Pic> pics = mediaRead.publicPics(mediaIds);
        List<Pic> images = new ArrayList<>();
        for (String mediaId : mediaIds) {
            Pic pic = pics.get(mediaId);
            if (pic != null) {
                images.add(pic);
            }
        }
        List<WorkCard> works = List.of();
        try {
            List<WorkCard> fetched =
                    workQuery.publicByTemplate(
                            entity.getId(), properties.getCatalog().getDetailWorks());
            works = fetched == null ? List.of() : fetched;
        } catch (RuntimeException ex) {
            metrics.degraded("tutorial_detail_works_unavailable");
            log.warn("public works for tutorial unavailable id={}", entity.getId());
        }
        long favorites = 0;
        try {
            Map<String, Long> counts =
                    interactionMetrics.favoriteCounts(TARGET, List.of(entity.getId()));
            favorites = counts == null ? 0 : counts.getOrDefault(entity.getId(), 0L);
            if (counts == null) {
                metrics.degraded("tutorial_detail_favorite_unavailable");
            }
        } catch (RuntimeException ex) {
            metrics.degraded("tutorial_detail_favorite_unavailable");
            log.warn("favorite count unavailable for tutorial id={}", entity.getId());
        }
        return new TutorialDetail(
                tutorial,
                List.copyOf(images),
                List.copyOf(works),
                entity.getPublishedVersion() == null
                        ? entity.getVersion()
                        : entity.getPublishedVersion(),
                favorites,
                entity.getId());
    }

    public List<TutorialCard> publishedCardsBySpecies(String speciesId, int limit) {
        return toCards(tutorialMapper.findPublishedBySpecies(speciesId, limit), null, false);
    }

    public List<TutorialCard> featured(int limit) {
        return toCards(tutorialMapper.findFeatured(limit), null, false);
    }

    public long countPublished() {
        return tutorialMapper.countPublished();
    }

    public List<SearchHit<TutorialCard>> searchPublic(String q) {
        String normalized = TextRules.normalized(q);
        if (normalized == null || normalized.length() > 80) {
            throw BizException.validation("q", "关键词长度必须为 1–80");
        }
        List<TutorialEntity> rows =
                tutorialMapper.searchPublished(TextRules.likePattern(normalized));
        List<TutorialCard> cards = toCards(rows, null, false);
        List<SearchHit<TutorialCard>> hits = new ArrayList<>();
        for (int i = 0; i < rows.size() && i < cards.size(); i++) {
            hits.add(
                    new SearchHit<>(
                            cards.get(i),
                            List.of(
                                    json.read(
                                                    rows.get(i).getPublishedSnapshot(),
                                                    TutorialPublic.class)
                                            .title())));
        }
        return hits;
    }

    public List<TutorialCard> toCards(
            List<TutorialEntity> rows, CurrentActor actor, boolean admin) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<String> ids = ids(rows);
        Map<String, Long> favorites = favoriteCountsDegradable(ids);
        List<String> coverIds = new ArrayList<>();
        Map<String, TutorialForm> forms = new LinkedHashMap<>();
        for (TutorialEntity entity : rows) {
            String raw = admin ? entity.getDraftJson() : entity.getPublishedSnapshot();
            TutorialForm form;
            if (admin) {
                form = json.read(raw, TutorialForm.class);
            } else {
                TutorialPublic snapshot = json.read(raw, TutorialPublic.class);
                form = fromPublic(snapshot);
            }
            forms.put(entity.getId(), form);
            if (form.coverId() != null) {
                coverIds.add(form.coverId());
            }
        }
        Map<String, Pic> covers =
                admin ? mediaRead.editorPreviews(actor, coverIds) : mediaRead.publicPics(coverIds);
        List<TutorialCard> cards = new ArrayList<>();
        for (TutorialEntity entity : rows) {
            TutorialForm form = forms.get(entity.getId());
            List<Material> materials = form.materials() == null ? List.of() : form.materials();
            cards.add(
                    new TutorialCard(
                            entity.getId(),
                            form.title(),
                            form.speciesId(),
                            form.difficulty(),
                            form.minutes() == null ? 0 : form.minutes(),
                            materials.size(),
                            favorites.getOrDefault(entity.getId(), 0L),
                            form.coverId() == null ? null : covers.get(form.coverId()),
                            admin ? entity.getStatus() : null,
                            admin ? entity.getVersion() : null));
        }
        return List.copyOf(cards);
    }

    private Map<String, Long> favoriteCountsDegradable(List<String> ids) {
        try {
            return favoriteCountsOrThrow(ids);
        } catch (RuntimeException ex) {
            metrics.degraded("template_favorite_unavailable");
            log.warn("favorite count unavailable for templates count={}", ids.size());
            return Map.of();
        }
    }

    private Map<String, Long> favoriteCountsOrThrow(List<String> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<String, Long> counts = interactionMetrics.favoriteCounts(TARGET, ids);
        if (counts == null) {
            throw new IllegalStateException("favorite counts returned null");
        }
        return counts;
    }

    @Override
    public boolean isPublishedTemplate(String templateId) {
        if (templateId == null || templateId.isBlank()) {
            return false;
        }
        TutorialEntity entity = tutorialMapper.selectById(templateId);
        return entity != null
                && PubState.PUBLISHED.name().equals(entity.getStatus())
                && entity.getPublishedSnapshot() != null;
    }

    @Override
    public Optional<TutorialPublic> findPublishedTemplate(String templateId) {
        if (templateId == null || templateId.isBlank()) {
            return Optional.empty();
        }
        TutorialEntity entity = tutorialMapper.selectById(templateId);
        if (entity == null
                || !PubState.PUBLISHED.name().equals(entity.getStatus())
                || entity.getPublishedSnapshot() == null) {
            return Optional.empty();
        }
        return Optional.of(json.read(entity.getPublishedSnapshot(), TutorialPublic.class));
    }

    @Override
    public boolean templateMatchesSpecies(String templateId, String speciesId) {
        if (templateId == null || speciesId == null) {
            return false;
        }
        Optional<TutorialPublic> tutorial = findPublishedTemplate(templateId);
        return tutorial.isPresent() && speciesId.equals(tutorial.get().speciesId());
    }

    private static TutorialForm fromPublic(TutorialPublic snapshot) {
        return new TutorialForm(
                snapshot.title(),
                snapshot.speciesId(),
                snapshot.coverId(),
                snapshot.authorName(),
                snapshot.difficulty(),
                snapshot.minutes(),
                snapshot.materials(),
                snapshot.tools(),
                snapshot.steps(),
                snapshot.tips(),
                snapshot.seo(),
                null);
    }

    private static List<String> ids(List<TutorialEntity> rows) {
        return rows.stream().map(TutorialEntity::getId).toList();
    }

    private static void requireEditor(CurrentActor actor) {
        com.huayu.flowerisle.b.media.application.MediaService.requireActive(actor);
        if (!actor.hasAnyRole(Roles.CONTENT_EDITORS)) {
            throw BizException.forbidden("FORBIDDEN", "仅编辑或管理员可执行该操作");
        }
    }

    private static String optionalPattern(String value, int maxLength) {
        String trimmed = TextRules.trimToNull(value);
        if (trimmed == null) {
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw BizException.validation("q", "关键词过长");
        }
        return TextRules.likePattern(trimmed);
    }
}
