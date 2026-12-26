package com.huayu.flowerisle.b.media.application;

import com.huayu.flowerisle.b.common.AfterCommit;
import com.huayu.flowerisle.b.common.BizException;
import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.media.api.ContentEvent;
import com.huayu.flowerisle.b.media.api.ContentEventAck;
import com.huayu.flowerisle.b.media.api.ContentKind;
import com.huayu.flowerisle.b.media.api.MediaEventConsumer;
import com.huayu.flowerisle.b.media.mapper.ConsumerReceiptEntity;
import com.huayu.flowerisle.b.media.mapper.ConsumerReceiptMapper;
import com.huayu.flowerisle.b.media.port.ContentReleaseEligibilityPort;
import com.huayu.flowerisle.b.portal.port.CatalogCacheInvalidator;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MediaEventService implements MediaEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(MediaEventService.class);
    private static final String CONSUMER = "backend-b.media";
    private static final Set<ContentKind> ALL_HIDE_KINDS =
            EnumSet.of(ContentKind.WORK, ContentKind.SPECIES, ContentKind.TEMPLATE);

    private final ConsumerReceiptMapper receiptMapper;
    private final MediaReleaseCoordinator coordinator;
    private final CatalogCacheInvalidator cacheInvalidator;
    private final ContentReleaseEligibilityPort eligibility;
    private final TimeProvider time;
    private final TransactionTemplate transactions;

    public MediaEventService(
            ConsumerReceiptMapper receiptMapper,
            MediaReleaseCoordinator coordinator,
            CatalogCacheInvalidator cacheInvalidator,
            ContentReleaseEligibilityPort eligibility,
            TimeProvider time,
            PlatformTransactionManager transactionManager) {
        this.receiptMapper = receiptMapper;
        this.coordinator = coordinator;
        this.cacheInvalidator = cacheInvalidator;
        this.eligibility = eligibility;
        this.time = time;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public ContentEventAck onMediaRelease(ContentEvent event) {
        requireEvent(event, "MEDIA_RELEASE", Set.of(ContentKind.WORK));
        return consume(
                event,
                kind -> {
                    // 迟到/旧版本的 MEDIA_RELEASE 不能先撤掉当前公开版的图片。
                    if (eligibility.isPublicAtRevision(kind, event.targetId(), event.revision())) {
                        coordinator.prepareNewVersion(kind, event.targetId(), event.revision());
                    }
                });
    }

    @Override
    public ContentEventAck onContentHidden(ContentEvent event) {
        requireEvent(event, "CONTENT_HIDDEN", ALL_HIDE_KINDS);
        ContentEventAck ack =
                consume(
                        event,
                        kind -> {
                            coordinator.revokeTarget(kind, event.targetId());
                            AfterCommit.run(
                                    () -> {
                                        try {
                                            if (kind == ContentKind.SPECIES) {
                                                cacheInvalidator.evictSpeciesById(event.targetId());
                                            } else if (kind == ContentKind.TEMPLATE) {
                                                cacheInvalidator.evictTutorial(event.targetId());
                                            }
                                        } catch (RuntimeException ex) {
                                            log.warn(
                                                    "cache invalidation after hidden event failed"
                                                            + " kind={} targetId={}",
                                                    kind,
                                                    event.targetId());
                                        }
                                    });
                        });
        return ack;
    }

    private ContentEventAck consume(ContentEvent event, Consumer<ContentKind> action) {
        ContentKind kind = ContentKind.valueOf(event.targetType());
        try {
            ContentEventAck ack =
                    transactions.execute(
                            status -> {
                                ConsumerReceiptEntity existing =
                                        receiptMapper.findByEvent(CONSUMER, event.eventId());
                                if (existing != null) {
                                    return new ContentEventAck(event.eventId(), true, true);
                                }
                                LocalDateTime now = time.utcNow();
                                ConsumerReceiptEntity receipt = new ConsumerReceiptEntity();
                                receipt.setConsumer(CONSUMER);
                                receipt.setEventId(event.eventId());
                                receipt.setEventType(event.eventType());
                                receipt.setTargetType(event.targetType());
                                receipt.setTargetId(event.targetId());
                                receipt.setTargetVersion(event.revision());
                                receipt.setOccurredAt(
                                        LocalDateTime.ofInstant(
                                                event.occurredAt(), ZoneOffset.UTC));
                                receipt.setTraceId(event.traceId());
                                receipt.setCreatedAt(now);
                                receipt.setUpdatedAt(now);
                                receipt.setVersion(1L);
                                receiptMapper.insert(receipt);
                                action.accept(kind);
                                return new ContentEventAck(event.eventId(), true, false);
                            });
            return ack == null ? new ContentEventAck(event.eventId(), true, true) : ack;
        } catch (DuplicateKeyException ex) {
            // 同 eventId 并发重投：另一事务已登记，返回幂等 ack。
            return new ContentEventAck(event.eventId(), true, true);
        }
    }

    private static void requireEvent(
            ContentEvent event, String expectedType, Set<ContentKind> allowedKinds) {
        if (event == null
                || event.eventId() == null
                || event.eventId().isBlank()
                || event.eventId().length() > 100
                || !expectedType.equals(event.eventType())
                || event.schemaVersion() != 1
                || event.targetType() == null
                || event.targetId() == null
                || event.targetId().isBlank()
                || event.revision() < 1
                || event.occurredAt() == null
                || event.traceId() == null
                || event.traceId().isBlank()) {
            throw BizException.validation("事件信封不符合固定契约");
        }
        final ContentKind kind;
        try {
            kind = ContentKind.valueOf(event.targetType());
        } catch (IllegalArgumentException ex) {
            throw BizException.validation("事件 targetType 不受支持");
        }
        if (!allowedKinds.contains(kind)) {
            throw BizException.validation("事件 targetType 不受支持");
        }
    }
}
