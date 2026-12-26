package com.huayu.flowerisle.b.species.application;

import com.huayu.flowerisle.b.common.BizException;
import com.huayu.flowerisle.b.common.ContentDtoMapper;
import com.huayu.flowerisle.b.common.HtmlSanitizer;
import com.huayu.flowerisle.b.common.IdempotencyStore;
import com.huayu.flowerisle.b.common.IdempotentResult;
import com.huayu.flowerisle.b.common.JsonSupport;
import com.huayu.flowerisle.b.common.Roles;
import com.huayu.flowerisle.b.common.TextRules;
import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.common.TraceContext;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.media.api.ContentKind;
import com.huayu.flowerisle.b.media.api.MediaBindingFacade;
import com.huayu.flowerisle.b.media.api.MediaReadFacade;
import com.huayu.flowerisle.b.media.application.MediaReleaseCoordinator;
import com.huayu.flowerisle.b.media.application.MediaService;
import com.huayu.flowerisle.b.portal.api.PortalModels.WorkCard;
import com.huayu.flowerisle.b.portal.api.SearchHit;
import com.huayu.flowerisle.b.portal.application.RedisCatalogCache;
import com.huayu.flowerisle.b.portal.application.RedisCatalogCache.CacheLookup;
import com.huayu.flowerisle.b.portal.infra.PortalMetrics;
import com.huayu.flowerisle.b.portal.port.CatalogCacheInvalidator;
import com.huayu.flowerisle.b.portal.port.InteractionMetricsPort;
import com.huayu.flowerisle.b.portal.port.PublicWorkQueryPort;
import com.huayu.flowerisle.b.security.CurrentActor;
import com.huayu.flowerisle.b.species.api.SpeciesCatalogFacade;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Batch;
import com.huayu.flowerisle.b.species.api.SpeciesModels.BatchAction;
import com.huayu.flowerisle.b.species.api.SpeciesModels.BatchResult;
import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerCard;
import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerDetail;
import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerEdit;
import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerForm;
import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerPublic;
import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerUpdate;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Flowers;
import com.huayu.flowerisle.b.species.api.SpeciesModels.ItemResult;
import com.huayu.flowerisle.b.species.api.SpeciesModels.PetSafety;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Pic;
import com.huayu.flowerisle.b.species.api.SpeciesModels.PubState;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Saved;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Seo;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Sort;
import com.huayu.flowerisle.b.species.mapper.ContentAuditLogEntity;
import com.huayu.flowerisle.b.species.mapper.ContentAuditLogMapper;
import com.huayu.flowerisle.b.species.mapper.SpeciesAliasEntity;
import com.huayu.flowerisle.b.species.mapper.SpeciesAliasMapper;
import com.huayu.flowerisle.b.species.mapper.SpeciesEntity;
import com.huayu.flowerisle.b.species.mapper.SpeciesImageEntity;
import com.huayu.flowerisle.b.species.mapper.SpeciesImageMapper;
import com.huayu.flowerisle.b.species.mapper.SpeciesMapper;
import com.huayu.flowerisle.b.tutorial.application.TutorialQueryService;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SpeciesService implements SpeciesCatalogFacade {

    private static final Logger log = LoggerFactory.getLogger(SpeciesService.class);
    private static final String TARGET = "SPECIES";

    private final SpeciesMapper speciesMapper;
    private final SpeciesAliasMapper aliasMapper;
    private final SpeciesImageMapper imageMapper;
    private final ContentAuditLogMapper auditMapper;
    private final ContentDtoMapper dtoMapper;
    private final JsonSupport json;
    private final HtmlSanitizer sanitizer;
    private final IdempotencyStore idempotency;
    private final MediaBindingFacade mediaBinding;
    private final MediaReadFacade mediaRead;
    private final MediaReleaseCoordinator releaseCoordinator;
    private final CatalogCacheInvalidator cacheInvalidator;
    private final RedisCatalogCache catalogCache;
    private final InteractionMetricsPort interactionMetrics;
    private final PublicWorkQueryPort workQuery;
    private final TutorialQueryService tutorialQuery;
    private final PortalMetrics metrics;
    private final FlowerIsleProperties properties;
    private final TimeProvider time;
    private final TransactionTemplate transactions;

    public SpeciesService(
            SpeciesMapper speciesMapper,
            SpeciesAliasMapper aliasMapper,
            SpeciesImageMapper imageMapper,
            ContentAuditLogMapper auditMapper,
            ContentDtoMapper dtoMapper,
            JsonSupport json,
            HtmlSanitizer sanitizer,
            IdempotencyStore idempotency,
            MediaBindingFacade mediaBinding,
            MediaReadFacade mediaRead,
            MediaReleaseCoordinator releaseCoordinator,
            CatalogCacheInvalidator cacheInvalidator,
            RedisCatalogCache catalogCache,
            InteractionMetricsPort interactionMetrics,
            PublicWorkQueryPort workQuery,
            TutorialQueryService tutorialQuery,
            PortalMetrics metrics,
            FlowerIsleProperties properties,
            TimeProvider time,
            PlatformTransactionManager transactionManager) {
        this.speciesMapper = speciesMapper;
        this.aliasMapper = aliasMapper;
        this.imageMapper = imageMapper;
        this.auditMapper = auditMapper;
        this.dtoMapper = dtoMapper;
        this.json = json;
        this.sanitizer = sanitizer;
        this.idempotency = idempotency;
        this.mediaBinding = mediaBinding;
        this.mediaRead = mediaRead;
        this.releaseCoordinator = releaseCoordinator;
        this.cacheInvalidator = cacheInvalidator;
        this.catalogCache = catalogCache;
        this.interactionMetrics = interactionMetrics;
        this.workQuery = workQuery;
        this.tutorialQuery = tutorialQuery;
        this.metrics = metrics;
        this.properties = properties;
        this.time = time;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Transactional(rollbackFor = Exception.class)
    public Saved createDraft(CurrentActor actor, String idempotencyKey, FlowerForm input) {
        requireEditor(actor);
        FlowerForm form = normalize(input);
        IdempotentResult result =
                idempotency.execute(
                        actor,
                        "SPECIES_CREATE",
                        idempotencyKey,
                        form,
                        () -> {
                            if (speciesMapper.findBySlug(form.slug()) != null) {
                                throw BizException.conflict("SLUG_CONFLICT", "slug 已被占用");
                            }
                            String id = "sp_" + UUID.randomUUID().toString().replace("-", "");
                            LocalDateTime now = time.utcNow();
                            SpeciesEntity entity = new SpeciesEntity();
                            entity.setId(id);
                            entity.setName(form.name());
                            entity.setSlug(form.slug());
                            entity.setStatus(PubState.DRAFT.name());
                            entity.setVersion(1L);
                            entity.setDraftJson(json.write(form));
                            entity.setCreatedAt(now);
                            entity.setUpdatedAt(now);
                            entity.setCreatedBy(actor.accountId());
                            entity.setUpdatedBy(actor.accountId());
                            insertSpecies(entity);
                            mediaBinding.bind(
                                    actor, form.mediaIds(), ContentKind.SPECIES, id, 1L);
                            replaceImages(id, form.mediaIds(), now);
                            audit(
                                    actor,
                                    "SPECIES_CREATE",
                                    id,
                                    1L,
                                    null,
                                    form,
                                    null);
                            return new IdempotentResult(id, 1L);
                        });
        return new Saved(result.id(), result.version());
    }

    @Transactional(rollbackFor = Exception.class)
    public Saved update(CurrentActor actor, String id, FlowerUpdate update) {
        requireEditor(actor);
        SpeciesEntity entity = speciesMapper.lockById(id);
        if (entity == null) {
            throw BizException.notFound();
        }
        if (!entity.getVersion().equals(update.version())) {
            throw BizException.conflict("VERSION_CONFLICT", "花种已被更新，请刷新后再试");
        }
        FlowerForm form = normalize(update.form());
        if (entity.getPublishedVersion() != null && !entity.getSlug().equals(form.slug())) {
            throw BizException.conflict("SLUG_CONFLICT", "花种已发布，slug 已固定不可修改");
        }
        SpeciesEntity slugOwner = speciesMapper.findBySlug(form.slug());
        if (slugOwner != null && !slugOwner.getId().equals(id)) {
            throw BizException.conflict("SLUG_CONFLICT", "slug 已被占用");
        }
        LocalDateTime now = time.utcNow();
        long nextVersion = entity.getVersion() + 1;
        String oldSlug = entity.getSlug();
        entity.setName(form.name());
        entity.setSlug(form.slug());
        entity.setDraftJson(json.write(form));
        entity.setVersion(nextVersion);
        entity.setUpdatedAt(now);
        entity.setUpdatedBy(actor.accountId());
        try {
            speciesMapper.updateById(entity);
        } catch (DuplicateKeyException ex) {
            throw BizException.conflict("SLUG_CONFLICT", "slug 已被占用");
        }
        mediaBinding.bind(actor, form.mediaIds(), ContentKind.SPECIES, id, nextVersion);
        replaceImages(id, form.mediaIds(), now);
        audit(
                actor,
                "SPECIES_UPDATE",
                id,
                nextVersion,
                entity.getStatus(),
                form,
                null);
        String newSlug = form.slug();
        com.huayu.flowerisle.b.common.AfterCommit.run(
                () -> {
                    cacheInvalidator.evictSpecies(oldSlug);
                    if (!oldSlug.equals(newSlug)) {
                        cacheInvalidator.evictSpecies(newSlug);
                    }
                });
        return new Saved(id, nextVersion);
    }

    public BatchResult changeStatus(CurrentActor actor, Batch batch) {
        requireEditor(actor);
        List<ItemResult> results = new ArrayList<>();
        for (Saved item : batch.items()) {
            ItemResult result;
            try {
                result =
                        transactions.execute(
                                status -> applyStatus(actor, item, batch.action()));
            } catch (BizException ex) {
                result = new ItemResult(item.id(), false, ex.getCode(), null);
            } catch (RuntimeException ex) {
                log.error(
                        "species batch item failed id={} action={}",
                        item.id(),
                        batch.action(),
                        ex);
                result = new ItemResult(item.id(), false, "INTERNAL_ERROR", null);
            }
            results.add(result == null ? new ItemResult(item.id(), false, "INTERNAL_ERROR", null) : result);
        }
        return new BatchResult(List.copyOf(results));
    }

    private ItemResult applyStatus(CurrentActor actor, Saved requested, BatchAction action) {
        SpeciesEntity entity = speciesMapper.lockById(requested.id());
        if (entity == null) {
            return new ItemResult(requested.id(), false, "NOT_FOUND", null);
        }
        if (!entity.getVersion().equals(requested.version())) {
            return new ItemResult(requested.id(), false, "VERSION_CONFLICT", null);
        }
        long version = entity.getVersion();
        if (action == BatchAction.PUBLISH) {
            if (PubState.PUBLISHED.name().equals(entity.getStatus())
                    && entity.getPublishedVersion() != null
                    && entity.getPublishedVersion() == version) {
                return new ItemResult(entity.getId(), true, "OK", version);
            }
            FlowerForm form = json.read(entity.getDraftJson(), FlowerForm.class);
            if (form == null
                    || form.name() == null
                    || form.name().isBlank()
                    || form.slug() == null
                    || form.slug().isBlank()) {
                return new ItemResult(entity.getId(), false, "VALIDATION_FAILED", null);
            }
            try {
                mediaBinding.requireReadyBindings(ContentKind.SPECIES, entity.getId(), version);
            } catch (BizException ex) {
                return new ItemResult(entity.getId(), false, ex.getCode(), null);
            }
            LocalDateTime now = time.utcNow();
            FlowerPublic snapshot = dtoMapper.toPublic(form);
            String beforeStatus = entity.getStatus();
            entity.setStatus(PubState.PUBLISHED.name());
            entity.setPublishedSnapshot(json.write(snapshot));
            entity.setPublishedVersion(version);
            entity.setPublishedAt(now);
            entity.setPublishedBy(actor.accountId());
            entity.setUpdatedAt(now);
            entity.setUpdatedBy(actor.accountId());
            speciesMapper.updateById(entity);
            replaceAliases(entity.getId(), snapshot.aliases(), now);
            releaseCoordinator.prepareNewVersion(ContentKind.SPECIES, entity.getId(), version);
            audit(actor, "SPECIES_PUBLISH", entity.getId(), version, beforeStatus, snapshot, null);
            String slug = snapshot.slug();
            com.huayu.flowerisle.b.common.AfterCommit.run(
                    () -> cacheInvalidator.evictSpecies(slug));
            return new ItemResult(entity.getId(), true, "OK", version);
        }
        if (PubState.TAKEDOWN.name().equals(entity.getStatus())) {
            return new ItemResult(entity.getId(), true, "OK", version);
        }
        if (!PubState.PUBLISHED.name().equals(entity.getStatus())) {
            return new ItemResult(entity.getId(), false, "STATE_CONFLICT", null);
        }
        LocalDateTime now = time.utcNow();
        String beforeStatus = entity.getStatus();
        entity.setStatus(PubState.TAKEDOWN.name());
        entity.setUpdatedAt(now);
        entity.setUpdatedBy(actor.accountId());
        speciesMapper.updateById(entity);
        aliasMapper.deleteBySpeciesId(entity.getId());
        releaseCoordinator.revokeTarget(ContentKind.SPECIES, entity.getId());
        audit(actor, "SPECIES_TAKEDOWN", entity.getId(), version, beforeStatus, PubState.TAKEDOWN, null);
        String slug = entity.getSlug();
        com.huayu.flowerisle.b.common.AfterCommit.run(
                () -> cacheInvalidator.evictSpecies(slug));
        return new ItemResult(entity.getId(), true, "OK", version);
    }

    public Flowers listAdmin(
            CurrentActor actor,
            int page,
            int size,
            String q,
            String family,
            PubState status) {
        requireEditor(actor);
        String pattern = optionalPattern(q, 80);
        String exactFamily = TextRules.trimToNull(family);
        if (exactFamily != null && exactFamily.length() > 120) {
            throw BizException.validation("family", "长度不能超过 120");
        }
        long total =
                speciesMapper.countAdmin(
                        status == null ? null : status.name(), exactFamily, pattern);
        List<SpeciesEntity> rows =
                speciesMapper.findAdminPage(
                        status == null ? null : status.name(),
                        exactFamily,
                        pattern,
                        size,
                        (long) (page - 1) * size);
        return new Flowers(toCards(rows, actor), page, size, total);
    }

    public FlowerEdit getEdit(CurrentActor actor, String id) {
        requireEditor(actor);
        SpeciesEntity entity = speciesMapper.selectById(id);
        if (entity == null) {
            throw BizException.notFound();
        }
        FlowerForm form = json.read(entity.getDraftJson(), FlowerForm.class);
        Map<String, Pic> previews = mediaRead.editorPreviews(actor, form.mediaIds());
        List<Pic> images = new ArrayList<>();
        for (String mediaId : form.mediaIds()) {
            Pic pic = previews.get(mediaId);
            if (pic != null) {
                images.add(pic);
            }
        }
        return new FlowerEdit(
                id, form, entity.getVersion(), PubState.valueOf(entity.getStatus()), images);
    }

    public Flowers listPublic(
            String q,
            String season,
            String family,
            String genus,
            Integer difficulty,
            String light,
            String petSafety,
            Sort sort,
            int page,
            int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw BizException.validation("分页参数非法");
        }
        String pattern = optionalPattern(q, 80);
        String safeSeason = optionalExact(season, 120, "season");
        String safeFamily = optionalExact(family, 120, "family");
        String safeGenus = optionalExact(genus, 120, "genus");
        String safeLight = optionalExact(light, 300, "light");
        String safePet = optionalExact(petSafety, 16, "petSafety");
        if (safePet != null) {
            try {
                PetSafety.valueOf(safePet);
            } catch (IllegalArgumentException ex) {
                throw BizException.validation("petSafety", "取值不受支持");
            }
        }
        if (difficulty != null && (difficulty < 1 || difficulty > 5)) {
            throw BizException.validation("difficulty", "必须在 1–5 之间");
        }
        Sort effectiveSort = sort == null ? Sort.LATEST : sort;
        if (effectiveSort != Sort.HOT) {
            return listLatest(
                    pattern,
                    safeSeason,
                    safeFamily,
                    safeGenus,
                    difficulty,
                    safeLight,
                    safePet,
                    page,
                    size);
        }
        try {
            List<SpeciesEntity> candidates =
                    speciesMapper.findPublic(
                            pattern,
                            safeSeason,
                            safeFamily,
                            safeGenus,
                            difficulty,
                            safeLight,
                            safePet,
                            null,
                            0);
            if (candidates.isEmpty()) {
                return new Flowers(List.of(), page, size, 0);
            }
            List<String> ids = candidates.stream().map(SpeciesEntity::getId).toList();
            Map<String, Long> favorites = interactionMetrics.favoriteCounts(TARGET, ids);
            Map<String, Long> works = workQuery.publicWorkCountsBySpecies(ids);
            if (favorites == null || works == null) {
                throw new IllegalStateException("ranking source returned null");
            }
            candidates.sort(
                    Comparator.comparingLong(
                                    (SpeciesEntity entity) ->
                                            Math.multiplyExact(
                                                            favorites.getOrDefault(entity.getId(), 0L),
                                                            3L)
                                                    + works.getOrDefault(entity.getId(), 0L))
                            .reversed()
                            .thenComparing(SpeciesEntity::getId));
            int from = Math.min(candidates.size(), (page - 1) * size);
            int to = Math.min(candidates.size(), from + size);
            List<SpeciesEntity> slice = candidates.subList(from, to);
            return new Flowers(toCards(slice, null), page, size, candidates.size());
        } catch (RuntimeException ex) {
            log.warn("species HOT ranking degraded to LATEST: {}", ex.getClass().getSimpleName());
            metrics.degraded("species_hot_fallback_latest");
            return listLatest(
                    pattern,
                    safeSeason,
                    safeFamily,
                    safeGenus,
                    difficulty,
                    safeLight,
                    safePet,
                    page,
                    size);
        }
    }

    private Flowers listLatest(
            String pattern,
            String season,
            String family,
            String genus,
            Integer difficulty,
            String light,
            String petSafety,
            int page,
            int size) {
        long total =
                speciesMapper.countPublic(
                        pattern, season, family, genus, difficulty, light, petSafety);
        List<SpeciesEntity> rows =
                speciesMapper.findPublic(
                        pattern,
                        season,
                        family,
                        genus,
                        difficulty,
                        light,
                        petSafety,
                        size,
                        (long) (page - 1) * size);
        return new Flowers(toCards(rows, null), page, size, total);
    }

    public FlowerDetail getPublic(String slug) {
        if (slug == null || slug.isBlank() || slug.length() > 160) {
            throw BizException.notFound();
        }
        CacheLookup<FlowerDetail> cached = catalogCache.lookupSpecies(slug);
        if (cached.present()) {
            if (cached.value() == null) {
                throw BizException.notFound();
            }
            return cached.value();
        }
        SpeciesEntity entity = speciesMapper.findBySlug(slug);
        if (entity == null
                || !PubState.PUBLISHED.name().equals(entity.getStatus())
                || entity.getPublishedSnapshot() == null) {
            catalogCache.storeSpeciesNull(slug);
            throw BizException.notFound();
        }
        FlowerDetail detail = buildDetail(entity);
        catalogCache.storeSpecies(slug, detail);
        return detail;
    }

    private FlowerDetail buildDetail(SpeciesEntity entity) {
        FlowerPublic flower = json.read(entity.getPublishedSnapshot(), FlowerPublic.class);
        List<String> mediaIds =
                flower.mediaIds() == null ? List.of() : flower.mediaIds();
        Map<String, Pic> pics = mediaRead.publicPics(mediaIds);
        List<Pic> gallery = new ArrayList<>();
        for (String mediaId : mediaIds) {
            Pic pic = pics.get(mediaId);
            if (pic != null) {
                gallery.add(pic);
            }
        }
        int tutorialLimit = properties.getCatalog().getDetailTutorials();
        var tutorials = tutorialQuery.publishedCardsBySpecies(entity.getId(), tutorialLimit);
        List<WorkCard> works = List.of();
        try {
            List<WorkCard> fetched =
                    workQuery.publicBySpecies(
                            entity.getId(), properties.getCatalog().getDetailWorks());
            works = fetched == null ? List.of() : fetched;
        } catch (RuntimeException ex) {
            metrics.degraded("species_detail_works_unavailable");
            log.warn("public works for species unavailable id={}", entity.getId());
        }
        return new FlowerDetail(
                flower,
                List.copyOf(gallery),
                tutorials,
                List.copyOf(works),
                entity.getPublishedVersion() == null
                        ? entity.getVersion()
                        : entity.getPublishedVersion(),
                entity.getId());
    }

    public List<FlowerCard> featured(int limit) {
        return toCards(speciesMapper.findFeatured(limit), null);
    }

    public long countPublished() {
        return speciesMapper.countPublished();
    }

    public List<SearchHit<FlowerCard>> searchPublic(String q) {
        String normalized = TextRules.normalized(q);
        if (normalized == null || normalized.length() > 80) {
            throw BizException.validation("q", "关键词长度必须为 1–80");
        }
        String pattern = TextRules.likePattern(normalized);
        List<SpeciesEntity> rows = speciesMapper.searchPublished(pattern);
        List<FlowerCard> cards = toCards(rows, null);
        List<SearchHit<FlowerCard>> hits = new ArrayList<>();
        for (int i = 0; i < rows.size() && i < cards.size(); i++) {
            FlowerPublic snapshot =
                    json.read(rows.get(i).getPublishedSnapshot(), FlowerPublic.class);
            List<String> names = new ArrayList<>();
            if (snapshot.name() != null) {
                names.add(snapshot.name());
            }
            if (snapshot.aliases() != null) {
                names.addAll(snapshot.aliases());
            }
            hits.add(new SearchHit<>(cards.get(i), List.copyOf(names)));
        }
        return hits;
    }

    public List<FlowerCard> toCards(List<SpeciesEntity> rows, CurrentActor actor) {
        if (rows.isEmpty()) {
            return List.of();
        }
        boolean admin = actor != null;
        Map<String, FlowerForm> forms = new LinkedHashMap<>();
        List<String> galleryIds = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            SpeciesEntity entity = rows.get(i);
            String raw = admin ? entity.getDraftJson() : entity.getPublishedSnapshot();
            FlowerForm form = admin ? json.read(raw, FlowerForm.class) : null;
            if (form != null) {
                forms.put(entity.getId(), form);
                if (!form.mediaIds().isEmpty()) {
                    galleryIds.add(form.mediaIds().get(0));
                }
            } else {
                FlowerPublic snapshot = json.read(raw, FlowerPublic.class);
                FloweHold holder = new FloweHold(snapshot);
                forms.put(entity.getId(), holder.asForm());
                if (snapshot.mediaIds() != null && !snapshot.mediaIds().isEmpty()) {
                    galleryIds.add(snapshot.mediaIds().get(0));
                }
            }
        }
        Map<String, Pic> pics =
                admin
                        ? mediaRead.editorPreviews(actor, galleryIds)
                        : mediaRead.publicPics(galleryIds);
        List<FlowerCard> cards = new ArrayList<>();
        for (SpeciesEntity entity : rows) {
            FlowerForm form = forms.get(entity.getId());
            String firstMedia =
                    form.mediaIds() == null || form.mediaIds().isEmpty()
                            ? null
                            : form.mediaIds().get(0);
            Pic cover = firstMedia == null ? null : pics.get(firstMedia);
            cards.add(
                    new FlowerCard(
                            entity.getId(),
                            form.name(),
                            form.slug(),
                            form.scientificName(),
                            form.meaning(),
                            form.season(),
                            form.bloom(),
                            form.difficulty(),
                            cover,
                            admin ? entity.getStatus() : null,
                            admin ? entity.getVersion() : null,
                            admin ? form.weight() : null));
        }
        return List.copyOf(cards);
    }

    @Override
    public boolean isPublishedSpecies(String speciesId) {
        if (speciesId == null || speciesId.isBlank()) {
            return false;
        }
        SpeciesEntity entity = speciesMapper.selectById(speciesId);
        return entity != null
                && PubState.PUBLISHED.name().equals(entity.getStatus())
                && entity.getPublishedSnapshot() != null;
    }

    @Override
    public Optional<FlowerPublic> findPublishedSpecies(String speciesId) {
        if (speciesId == null || speciesId.isBlank()) {
            return Optional.empty();
        }
        SpeciesEntity entity = speciesMapper.selectById(speciesId);
        if (entity == null
                || !PubState.PUBLISHED.name().equals(entity.getStatus())
                || entity.getPublishedSnapshot() == null) {
            return Optional.empty();
        }
        return Optional.of(json.read(entity.getPublishedSnapshot(), FlowerPublic.class));
    }

    private FlowerForm normalize(FlowerForm input) {
        if (input == null) {
            throw BizException.validation("表单不能为空");
        }
        String name = TextRules.trimToNull(input.name());
        String slug = TextRules.normalized(input.slug());
        if (name == null || slug == null) {
            throw BizException.validation("name/slug", "不能为空");
        }
        List<String> aliases = TextRules.distinctTrimmed(input.aliases(), 160);
        List<String> mediaIds = TextRules.distinctTrimmed(input.mediaIds(), 40);
        if (mediaIds.size() > 100) {
            throw BizException.validation("mediaIds", "图片数量不能超过 100");
        }
        String body = sanitizer.clean(input.body());
        Seo seo = null;
        if (input.seo() != null) {
            seo = new Seo(trim(input.seo().title()), trim(input.seo().description()));
        }
        return new FlowerForm(
                name,
                slug,
                TextRules.trimToNull(input.scientificName()),
                aliases,
                TextRules.trimToNull(input.family()),
                TextRules.trimToNull(input.genus()),
                TextRules.trimToNull(input.season()),
                TextRules.trimToNull(input.bloom()),
                TextRules.trimToNull(input.meaning()),
                input.difficulty() == null ? 1 : input.difficulty(),
                TextRules.trimToNull(input.light()),
                TextRules.trimToNull(input.watering()),
                TextRules.trimToNull(input.temperature()),
                TextRules.trimToNull(input.toxicity()),
                input.petSafety() == null ? PetSafety.UNKNOWN : input.petSafety(),
                mediaIds,
                body,
                input.weight() == null ? 0 : input.weight(),
                seo,
                TextRules.trimToNull(input.sourceRef()));
    }

    private void insertSpecies(SpeciesEntity entity) {
        try {
            speciesMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw BizException.conflict("SLUG_CONFLICT", "slug 已被占用");
        }
    }

    private void replaceImages(String speciesId, List<String> mediaIds, LocalDateTime now) {
        imageMapper.deleteBySpeciesId(speciesId);
        int position = 0;
        for (String mediaId : mediaIds) {
            SpeciesImageEntity image = new SpeciesImageEntity();
            image.setSpeciesId(speciesId);
            image.setMediaId(mediaId);
            image.setPosition(position++);
            image.setAltText("");
            image.setCreatedAt(now);
            image.setUpdatedAt(now);
            image.setVersion(1L);
            imageMapper.insert(image);
        }
    }

    private void replaceAliases(String speciesId, List<String> aliases, LocalDateTime now) {
        aliasMapper.deleteBySpeciesId(speciesId);
        if (aliases == null) {
            return;
        }
        Map<String, String> byNormalized = new LinkedHashMap<>();
        for (String alias : aliases) {
            String normalized = TextRules.normalized(alias);
            if (normalized != null) {
                byNormalized.putIfAbsent(normalized, alias.trim());
            }
        }
        int position = 0;
        for (Map.Entry<String, String> alias : byNormalized.entrySet()) {
            SpeciesAliasEntity entity = new SpeciesAliasEntity();
            entity.setSpeciesId(speciesId);
            entity.setAliasName(alias.getValue());
            entity.setNormalizedName(alias.getKey());
            entity.setPosition(position++);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            entity.setVersion(1L);
            aliasMapper.insert(entity);
        }
    }

    private void audit(
            CurrentActor actor,
            String action,
            String targetId,
            long version,
            Object before,
            Object after,
            String reason) {
        ContentAuditLogEntity entity = new ContentAuditLogEntity();
        entity.setActorId(actor.accountId());
        entity.setAction(action);
        entity.setTargetType(TARGET);
        entity.setTargetId(targetId);
        entity.setTargetVersion(version);
        entity.setReason(reason);
        entity.setBeforeJson(before == null ? null : json.write(before));
        entity.setAfterJson(after == null ? null : json.write(after));
        entity.setTraceId(TraceContext.currentTraceId());
        entity.setCreatedAt(time.utcNow());
        auditMapper.insert(entity);
    }

    private static void requireEditor(CurrentActor actor) {
        MediaService.requireActive(actor);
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

    private static String optionalExact(String value, int maxLength, String field) {
        String trimmed = TextRules.trimToNull(value);
        if (trimmed != null && trimmed.length() > maxLength) {
            throw BizException.validation(field, "长度超过上限");
        }
        return trimmed;
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    /** 仅用于把公开快照投影成卡片；永不填 sourceRef，不写回草稿。 */
    private record FloweHold(FlowerPublic snapshot) {
        FlowerForm asForm() {
            return new FlowerForm(
                    snapshot.name(),
                    snapshot.slug(),
                    snapshot.scientificName(),
                    snapshot.aliases(),
                    snapshot.family(),
                    snapshot.genus(),
                    snapshot.season(),
                    snapshot.bloom(),
                    snapshot.meaning(),
                    snapshot.difficulty(),
                    snapshot.light(),
                    snapshot.watering(),
                    snapshot.temperature(),
                    snapshot.toxicity(),
                    snapshot.petSafety(),
                    snapshot.mediaIds(),
                    snapshot.body(),
                    null,
                    snapshot.seo(),
                    null);
        }
    }
}

