package com.huayu.flowerisle.b.tutorial.application;

import com.huayu.flowerisle.b.common.AfterCommit;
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
import com.huayu.flowerisle.b.media.api.ContentKind;
import com.huayu.flowerisle.b.media.api.MediaBindingFacade;
import com.huayu.flowerisle.b.media.api.MediaReadFacade;
import com.huayu.flowerisle.b.media.application.MediaReleaseCoordinator;
import com.huayu.flowerisle.b.media.application.MediaService;
import com.huayu.flowerisle.b.portal.port.CatalogCacheInvalidator;
import com.huayu.flowerisle.b.security.CurrentActor;
import com.huayu.flowerisle.b.species.api.SpeciesCatalogFacade;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Batch;
import com.huayu.flowerisle.b.species.api.SpeciesModels.BatchAction;
import com.huayu.flowerisle.b.species.api.SpeciesModels.BatchResult;
import com.huayu.flowerisle.b.species.api.SpeciesModels.ItemResult;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Pic;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Saved;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Seo;
import com.huayu.flowerisle.b.species.mapper.ContentAuditLogEntity;
import com.huayu.flowerisle.b.species.mapper.ContentAuditLogMapper;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.Material;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.PubState;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.Step;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialEdit;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialForm;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialPublic;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialUpdate;
import com.huayu.flowerisle.b.tutorial.mapper.MaterialEntity;
import com.huayu.flowerisle.b.tutorial.mapper.MaterialMapper;
import com.huayu.flowerisle.b.tutorial.mapper.TutorialEntity;
import com.huayu.flowerisle.b.tutorial.mapper.TutorialMapper;
import com.huayu.flowerisle.b.tutorial.mapper.TutorialStepEntity;
import com.huayu.flowerisle.b.tutorial.mapper.TutorialStepMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class TutorialService {

    private static final Logger log = LoggerFactory.getLogger(TutorialService.class);
    private static final String TARGET = "TEMPLATE";

    private final TutorialMapper tutorialMapper;
    private final MaterialMapper materialMapper;
    private final TutorialStepMapper stepMapper;
    private final SpeciesCatalogFacade speciesCatalog;
    private final ContentAuditLogMapper auditMapper;
    private final ContentDtoMapper dtoMapper;
    private final JsonSupport json;
    private final HtmlSanitizer sanitizer;
    private final IdempotencyStore idempotency;
    private final MediaBindingFacade mediaBinding;
    private final MediaReadFacade mediaRead;
    private final MediaReleaseCoordinator releaseCoordinator;
    private final CatalogCacheInvalidator cacheInvalidator;
    private final TimeProvider time;
    private final TransactionTemplate transactions;

    public TutorialService(
            TutorialMapper tutorialMapper,
            MaterialMapper materialMapper,
            TutorialStepMapper stepMapper,
            SpeciesCatalogFacade speciesCatalog,
            ContentAuditLogMapper auditMapper,
            ContentDtoMapper dtoMapper,
            JsonSupport json,
            HtmlSanitizer sanitizer,
            IdempotencyStore idempotency,
            MediaBindingFacade mediaBinding,
            MediaReadFacade mediaRead,
            MediaReleaseCoordinator releaseCoordinator,
            CatalogCacheInvalidator cacheInvalidator,
            TimeProvider time,
            PlatformTransactionManager transactionManager) {
        this.tutorialMapper = tutorialMapper;
        this.materialMapper = materialMapper;
        this.stepMapper = stepMapper;
        this.speciesCatalog = speciesCatalog;
        this.auditMapper = auditMapper;
        this.dtoMapper = dtoMapper;
        this.json = json;
        this.sanitizer = sanitizer;
        this.idempotency = idempotency;
        this.mediaBinding = mediaBinding;
        this.mediaRead = mediaRead;
        this.releaseCoordinator = releaseCoordinator;
        this.cacheInvalidator = cacheInvalidator;
        this.time = time;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Transactional(rollbackFor = Exception.class)
    public Saved createDraft(CurrentActor actor, String idempotencyKey, TutorialForm input) {
        requireEditor(actor);
        TutorialForm form = normalize(input);
        requirePublishedSpecies(form.speciesId());
        IdempotentResult result =
                idempotency.execute(
                        actor,
                        "TEMPLATE_CREATE",
                        idempotencyKey,
                        form,
                        () -> {
                            String id = "tp_" + UUID.randomUUID().toString().replace("-", "");
                            LocalDateTime now = time.utcNow();
                            TutorialEntity entity = new TutorialEntity();
                            entity.setId(id);
                            entity.setTitle(form.title());
                            entity.setSpeciesId(form.speciesId());
                            entity.setStatus(PubState.DRAFT.name());
                            entity.setVersion(1L);
                            entity.setDraftJson(json.write(form));
                            entity.setCreatedAt(now);
                            entity.setUpdatedAt(now);
                            entity.setCreatedBy(actor.accountId());
                            entity.setUpdatedBy(actor.accountId());
                            tutorialMapper.insert(entity);
                            mediaBinding.bind(
                                    actor, mediaIdsOf(form), ContentKind.TEMPLATE, id, 1L);
                            audit(actor, "TEMPLATE_CREATE", id, 1L, null, form);
                            return new IdempotentResult(id, 1L);
                        });
        return new Saved(result.id(), result.version());
    }

    @Transactional(rollbackFor = Exception.class)
    public Saved update(CurrentActor actor, String id, TutorialUpdate update) {
        requireEditor(actor);
        TutorialEntity entity = tutorialMapper.lockById(id);
        if (entity == null) {
            throw BizException.notFound();
        }
        if (!entity.getVersion().equals(update.version())) {
            throw BizException.conflict("VERSION_CONFLICT", "教程已被更新，请刷新后再试");
        }
        TutorialForm form = normalize(update.form());
        requirePublishedSpecies(form.speciesId());
        LocalDateTime now = time.utcNow();
        long nextVersion = entity.getVersion() + 1;
        entity.setTitle(form.title());
        entity.setSpeciesId(form.speciesId());
        entity.setDraftJson(json.write(form));
        entity.setVersion(nextVersion);
        entity.setUpdatedAt(now);
        entity.setUpdatedBy(actor.accountId());
        tutorialMapper.updateById(entity);
        mediaBinding.bind(actor, mediaIdsOf(form), ContentKind.TEMPLATE, id, nextVersion);
        audit(actor, "TEMPLATE_UPDATE", id, nextVersion, null, form);
        AfterCommit.run(() -> cacheInvalidator.evictTutorial(id));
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
            } catch (RuntimeException ex) {
                log.error(
                        "tutorial batch item failed id={} action={}",
                        item.id(),
                        batch.action(),
                        ex);
                result = new ItemResult(item.id(), false, "INTERNAL_ERROR", null);
            }
            results.add(
                    result == null
                            ? new ItemResult(item.id(), false, "INTERNAL_ERROR", null)
                            : result);
        }
        return new BatchResult(List.copyOf(results));
    }

    private ItemResult applyStatus(CurrentActor actor, Saved requested, BatchAction action) {
        TutorialEntity entity = tutorialMapper.lockById(requested.id());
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
            TutorialForm form = json.read(entity.getDraftJson(), TutorialForm.class);
            String publishError = validateForPublish(form);
            if (publishError != null) {
                return new ItemResult(entity.getId(), false, "VALIDATION_FAILED", null);
            }
            if (!speciesCatalog.isPublishedSpecies(form.speciesId())) {
                return new ItemResult(entity.getId(), false, "VALIDATION_FAILED", null);
            }
            try {
                mediaBinding.requireReadyBindings(ContentKind.TEMPLATE, entity.getId(), version);
            } catch (BizException ex) {
                return new ItemResult(entity.getId(), false, ex.getCode(), null);
            }
            LocalDateTime now = time.utcNow();
            TutorialPublic snapshot = dtoMapper.toPublic(form);
            String beforeStatus = entity.getStatus();
            entity.setStatus(PubState.PUBLISHED.name());
            entity.setPublishedSnapshot(json.write(snapshot));
            entity.setPublishedVersion(version);
            entity.setPublishedAt(now);
            entity.setPublishedBy(actor.accountId());
            entity.setUpdatedAt(now);
            entity.setUpdatedBy(actor.accountId());
            tutorialMapper.updateById(entity);
            replacePublicChildren(entity.getId(), form, now);
            releaseCoordinator.prepareNewVersion(ContentKind.TEMPLATE, entity.getId(), version);
            audit(actor, "TEMPLATE_PUBLISH", entity.getId(), version, beforeStatus, snapshot);
            AfterCommit.run(() -> cacheInvalidator.evictTutorial(entity.getId()));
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
        tutorialMapper.updateById(entity);
        materialMapper.deleteByTutorialId(entity.getId());
        stepMapper.deleteByTutorialId(entity.getId());
        releaseCoordinator.revokeTarget(ContentKind.TEMPLATE, entity.getId());
        audit(actor, "TEMPLATE_TAKEDOWN", entity.getId(), version, beforeStatus, PubState.TAKEDOWN);
        AfterCommit.run(() -> cacheInvalidator.evictTutorial(entity.getId()));
        return new ItemResult(entity.getId(), true, "OK", version);
    }

    public TutorialEdit getEdit(CurrentActor actor, String id) {
        requireEditor(actor);
        TutorialEntity entity = tutorialMapper.selectById(id);
        if (entity == null) {
            throw BizException.notFound();
        }
        TutorialForm form = json.read(entity.getDraftJson(), TutorialForm.class);
        Map<String, Pic> previews = mediaRead.editorPreviews(actor, mediaIdsOf(form));
        List<Pic> images = new ArrayList<>();
        for (String mediaId : mediaIdsOf(form)) {
            Pic pic = previews.get(mediaId);
            if (pic != null) {
                images.add(pic);
            }
        }
        return new TutorialEdit(
                id, form, entity.getVersion(), PubState.valueOf(entity.getStatus()), images);
    }

    private void replacePublicChildren(String tutorialId, TutorialForm form, LocalDateTime now) {
        materialMapper.deleteByTutorialId(tutorialId);
        stepMapper.deleteByTutorialId(tutorialId);
        int materialPosition = 0;
        for (Material material : form.materials()) {
            MaterialEntity entity = new MaterialEntity();
            entity.setTutorialId(tutorialId);
            entity.setPosition(materialPosition++);
            entity.setName(material.name());
            entity.setAmount(material.amount());
            entity.setNote(material.note());
            entity.setSubstitute(material.substitute());
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            entity.setVersion(1L);
            materialMapper.insert(entity);
        }
        List<Step> ordered = new ArrayList<>(form.steps());
        ordered.sort(Comparator.comparing(Step::position));
        for (Step step : ordered) {
            TutorialStepEntity entity = new TutorialStepEntity();
            entity.setTutorialId(tutorialId);
            entity.setStepId(step.stepId());
            entity.setPosition(step.position());
            entity.setStepText(step.text());
            entity.setMediaId(step.mediaId());
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            entity.setVersion(1L);
            stepMapper.insert(entity);
        }
    }

    private TutorialForm normalize(TutorialForm input) {
        if (input == null) {
            throw BizException.validation("表单不能为空");
        }
        String title = TextRules.trimToNull(input.title());
        String speciesId = TextRules.trimToNull(input.speciesId());
        if (title == null || speciesId == null) {
            throw BizException.validation("title/speciesId", "不能为空");
        }
        List<Material> materials = new ArrayList<>();
        if (input.materials() != null) {
            if (input.materials().size() > 100) {
                throw BizException.validation("materials", "不能超过 100 行");
            }
            for (Material material : input.materials()) {
                if (material == null) {
                    throw BizException.validation("materials", "材料行不能为空");
                }
                materials.add(
                        new Material(
                                trim(material.name()),
                                trim(material.amount()),
                                TextRules.trimToNull(material.note()),
                                TextRules.trimToNull(material.substitute())));
            }
        }
        List<String> tools = TextRules.distinctTrimmed(input.tools(), 160);
        List<Step> steps = new ArrayList<>();
        if (input.steps() != null) {
            if (input.steps().size() > 100) {
                throw BizException.validation("steps", "不能超过 100 个");
            }
            for (Step step : input.steps()) {
                if (step == null) {
                    throw BizException.validation("steps", "步骤不能为空");
                }
                String stepId = TextRules.trimToNull(step.stepId());
                if (stepId == null) {
                    throw BizException.validation("steps", "stepId 不能为空");
                }
                steps.add(
                        new Step(
                                stepId,
                                step.position(),
                                step.text() == null ? "" : step.text().trim(),
                                TextRules.trimToNull(step.mediaId())));
            }
            steps.sort(Comparator.comparing(Step::position));
        }
        String tips = sanitizer.clean(input.tips());
        Seo seo = null;
        if (input.seo() != null) {
            seo =
                    new Seo(
                            trim(input.seo().title()),
                            trim(input.seo().description()));
        }
        return new TutorialForm(
                title,
                speciesId,
                TextRules.trimToNull(input.coverId()),
                TextRules.trimToNull(input.authorName()),
                input.difficulty() == null ? 1 : input.difficulty(),
                input.minutes() == null ? 0 : input.minutes(),
                List.copyOf(materials),
                tools,
                List.copyOf(steps),
                tips,
                seo,
                TextRules.trimToNull(input.sourceRef()));
    }

    private static String validateForPublish(TutorialForm form) {
        if (form == null
                || form.title() == null
                || form.title().isBlank()
                || form.speciesId() == null
                || form.speciesId().isBlank()
                || form.coverId() == null
                || form.coverId().isBlank()) {
            return "标题、花种与封面必填";
        }
        if (form.materials() == null || form.materials().isEmpty()) {
            return "至少需要一行材料";
        }
        for (Material material : form.materials()) {
            if (material.name() == null
                    || material.name().isBlank()
                    || material.amount() == null
                    || material.amount().isBlank()) {
                return "材料名称与数量不能为空";
            }
        }
        if (form.steps() == null || form.steps().isEmpty()) {
            return "至少需要一个有效步骤";
        }
        Set<String> stepIds = new HashSet<>();
        Set<Integer> positions = new HashSet<>();
        for (Step step : form.steps()) {
            if (step.stepId() == null
                    || step.stepId().isBlank()
                    || step.text() == null
                    || step.text().isBlank()
                    || step.position() == null
                    || step.position() < 0) {
                return "步骤 ID、正文与位置不能为空";
            }
            if (!stepIds.add(step.stepId()) || !positions.add(step.position())) {
                return "步骤 ID 与位置必须唯一";
            }
        }
        return null;
    }

    private static List<String> mediaIdsOf(TutorialForm form) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        if (form.coverId() != null && !form.coverId().isBlank()) {
            ids.add(form.coverId());
        }
        if (form.steps() != null) {
            for (Step step : form.steps()) {
                if (step.mediaId() != null && !step.mediaId().isBlank()) {
                    ids.add(step.mediaId());
                }
            }
        }
        return List.copyOf(ids);
    }

    private void requirePublishedSpecies(String speciesId) {
        if (!speciesCatalog.isPublishedSpecies(speciesId)) {
            throw BizException.validation("speciesId", "花种不存在或尚未发布");
        }
    }

    private void audit(
            CurrentActor actor,
            String action,
            String targetId,
            long version,
            Object before,
            Object after) {
        ContentAuditLogEntity entity = new ContentAuditLogEntity();
        entity.setActorId(actor.accountId());
        entity.setAction(action);
        entity.setTargetType(TARGET);
        entity.setTargetId(targetId);
        entity.setTargetVersion(version);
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

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
