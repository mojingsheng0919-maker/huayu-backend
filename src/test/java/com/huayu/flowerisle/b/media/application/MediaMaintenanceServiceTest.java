package com.huayu.flowerisle.b.media.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.huayu.flowerisle.b.common.JsonSupport;
import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.media.infra.MediaMetrics;
import com.huayu.flowerisle.b.media.mapper.AssetBindingMapper;
import com.huayu.flowerisle.b.media.mapper.MediaAssetEntity;
import com.huayu.flowerisle.b.media.mapper.MediaAssetMapper;
import com.huayu.flowerisle.b.media.mapper.MediaJobEntity;
import com.huayu.flowerisle.b.media.mapper.MediaJobMapper;
import com.huayu.flowerisle.b.media.port.ObjectStorage;
import com.huayu.flowerisle.b.media.port.ObjectStorage.StoredObject;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class MediaMaintenanceServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-27T00:00:00Z");

    private final MediaAssetMapper assets = mock(MediaAssetMapper.class);
    private final AssetBindingMapper bindings = mock(AssetBindingMapper.class);
    private final MediaJobMapper jobs = mock(MediaJobMapper.class);
    private final ObjectStorage storage = mock(ObjectStorage.class);
    private final FlowerIsleProperties properties = new FlowerIsleProperties();
    private final MediaMaintenanceService service;

    MediaMaintenanceServiceTest() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        service =
                new MediaMaintenanceService(
                        assets,
                        bindings,
                        jobs,
                        storage,
                        new JsonSupport(new ObjectMapper()),
                        new TimeProvider(Clock.fixed(NOW, ZoneOffset.UTC)),
                        new MediaMetrics(new SimpleMeterRegistry()),
                        properties,
                        tx);
    }

    @BeforeEach
    void resetMocks() {
        org.mockito.Mockito.reset(assets, bindings, jobs, storage);
    }

    @Test
    void queuesOnlyUnboundStaleUploadsAndNeverTouchesBoundDrafts() {
        MediaAssetEntity stale = asset("md_stale", "UPLOAD_PENDING");
        when(assets.findStaleUnbound(any(), eq(10))).thenReturn(List.of(stale));
        when(assets.lockById("md_stale")).thenReturn(stale);
        when(bindings.countByAsset("md_stale")).thenReturn(0L);

        int queued = service.enqueueStaleUploads(10);

        assertThat(queued).isEqualTo(1);
        ArgumentCaptor<MediaJobEntity> job = ArgumentCaptor.forClass(MediaJobEntity.class);
        verify(jobs).insert(job.capture());
        assertThat(job.getValue().getJobType()).isEqualTo("CLEANUP");
        assertThat(job.getValue().getPayloadJson()).contains("quarantine/md_stale");
        assertThat(stale.getState()).isEqualTo("CLEANUP");
    }

    @Test
    void boundDraftIsExcludedEvenIfItIsOld() {
        MediaAssetEntity bound = asset("md_bound", "UPLOAD_PENDING");
        when(assets.findStaleUnbound(any(), eq(10))).thenReturn(List.of(bound));
        when(assets.lockById("md_bound")).thenReturn(bound);
        when(bindings.countByAsset("md_bound")).thenReturn(1L);

        assertThat(service.enqueueStaleUploads(10)).isZero();

        verify(jobs, never()).insert(any(MediaJobEntity.class));
        assertThat(bound.getState()).isEqualTo("UPLOAD_PENDING");
    }

    @Test
    void reconcileReportsMissingPublicObjectsAndDeadJobs() {
        MediaAssetEntity present = asset("md_present", "READY");
        present.setPublicKey("public/present.jpg");
        MediaAssetEntity missing = asset("md_missing", "READY");
        missing.setPublicKey("public/missing.jpg");
        when(assets.selectList(any())).thenReturn(List.of(present, missing));
        when(storage.head("public/present.jpg"))
                .thenReturn(Optional.of(new StoredObject(1, "image/jpeg", null, null)));
        when(storage.head("public/missing.jpg")).thenReturn(Optional.empty());
        when(jobs.selectCount(any())).thenReturn(3L);
        when(assets.findStaleUnbound(any(), eq(100))).thenReturn(List.of());

        MediaMaintenanceService.ReconciliationReport report = service.reconcile();

        assertThat(report.checkedPublicAssets()).isEqualTo(2);
        assertThat(report.missingPublicAssetIds()).containsExactly("md_missing");
        assertThat(report.deadJobs()).isEqualTo(3);
        assertThat(report.staleUnboundUploads()).isZero();
    }

    @Test
    void reconcileCountsStorageProbeFailureAsDegradedNotMissing() {
        MediaAssetEntity asset = asset("md_probe", "READY");
        asset.setPublicKey("public/probe.jpg");
        when(assets.selectList(any())).thenReturn(List.of(asset));
        when(storage.head("public/probe.jpg")).thenThrow(new IllegalStateException("offline"));
        when(jobs.selectCount(any())).thenReturn(0L);
        when(assets.findStaleUnbound(any(), eq(100))).thenReturn(List.of(asset));

        MediaMaintenanceService.ReconciliationReport report = service.reconcile();

        assertThat(report.missingPublicAssetIds()).isEmpty();
        assertThat(report.staleUnboundUploads()).isEqualTo(1);
    }

    @Test
    void localTimeIsUtcAndRetentionUsesConfiguredHours() {
        properties.getMedia().setTempRetentionHours(1);
        when(assets.findStaleUnbound(any(), eq(10))).thenReturn(List.of());
        service.enqueueStaleUploads(10);

        ArgumentCaptor<LocalDateTime> cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(assets).findStaleUnbound(cutoff.capture(), eq(10));
        assertThat(cutoff.getValue())
                .isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC).minusHours(1));
    }

    private static MediaAssetEntity asset(String id, String state) {
        MediaAssetEntity asset = new MediaAssetEntity();
        asset.setId(id);
        asset.setState(state);
        asset.setQuarantineKey("quarantine/" + id);
        asset.setVersion(1L);
        return asset;
    }
}
