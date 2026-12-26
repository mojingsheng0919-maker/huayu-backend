package com.huayu.flowerisle.b.portal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.huayu.flowerisle.b.common.BizException;
import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.portal.api.PortalModels.Dashboard;
import com.huayu.flowerisle.b.portal.infra.PortalMetrics;
import com.huayu.flowerisle.b.portal.mapper.VisitDailyEntity;
import com.huayu.flowerisle.b.portal.mapper.VisitDailyMapper;
import com.huayu.flowerisle.b.portal.port.DashboardCaseView;
import com.huayu.flowerisle.b.portal.port.DashboardTaskView;
import com.huayu.flowerisle.b.portal.port.RegistrationMetricsPort;
import com.huayu.flowerisle.b.portal.port.WorkDashboardPort;
import com.huayu.flowerisle.b.security.CurrentActor;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 27);

    @Mock RegistrationMetricsPort registrations;
    @Mock WorkDashboardPort works;
    @Mock VisitDailyMapper visits;

    private DashboardService service;

    @BeforeEach
    void setUp() {
        TimeProvider time =
                new TimeProvider(
                        Clock.fixed(Instant.parse("2026-12-26T20:00:00Z"), ZoneOffset.UTC));
        service =
                new DashboardService(
                        registrations,
                        works,
                        visits,
                        time,
                        new PortalMetrics(new SimpleMeterRegistry()));
        lenient().when(registrations.registeredOn(any())).thenReturn(3L);
        lenient().when(works.submittedOn(any())).thenReturn(5L);
        lenient().when(works.pendingCount()).thenReturn(7L);
        lenient().when(works.openCasesCount()).thenReturn(11L);
        lenient().when(works.openTasks(anyInt())).thenReturn(List.<DashboardTaskView>of());
        lenient().when(works.openCases(anyInt())).thenReturn(List.<DashboardCaseView>of());
    }

    @Test
    void adminSeesAllAvailableFieldsAndShanghaiSevenDayTrend() {
        VisitDailyEntity visit = new VisitDailyEntity();
        visit.setVisitDate(TODAY);
        visit.setUv(42);
        when(visits.selectById(TODAY)).thenReturn(visit);

        Dashboard result = service.getDashboard(CurrentActor.of("admin-1", "ADMIN"));

        assertThat(result.uv()).isEqualTo(42L);
        assertThat(result.submitted()).isEqualTo(5L);
        assertThat(result.pending()).isEqualTo(7L);
        assertThat(result.openCases()).isEqualTo(11L);
        assertThat(result.trend()).hasSize(7);
        assertThat(result.trend().get(0).date()).isEqualTo(LocalDate.of(2026, 12, 21));
        assertThat(result.trend().get(6).date()).isEqualTo(TODAY);
        assertThat(result.tasks()).isNotNull();
        assertThat(result.cases()).isNotNull();
    }

    @Test
    void editorOnlySeesSubmittedAndTrendAndNeverQueueOrUv() {
        Dashboard result = service.getDashboard(CurrentActor.of("editor-1", "EDITOR"));

        assertThat(result.submitted()).isEqualTo(5L);
        assertThat(result.trend()).hasSize(7);
        assertThat(result.uv()).isNull();
        assertThat(result.pending()).isNull();
        assertThat(result.openCases()).isNull();
        assertThat(result.tasks()).isNull();
        assertThat(result.cases()).isNull();
        verify(visits, never()).selectById(any());
        verify(works, never()).openTasks(anyInt());
        verify(works, never()).openCases(anyInt());
        verify(works, never()).pendingCount();
    }

    @Test
    void auditorSeesQueuesAndCountsButNotUv() {
        Dashboard result = service.getDashboard(CurrentActor.of("auditor-1", "AUDITOR"));

        assertThat(result.submitted()).isEqualTo(5L);
        assertThat(result.pending()).isEqualTo(7L);
        assertThat(result.openCases()).isEqualTo(11L);
        assertThat(result.tasks()).isNotNull();
        assertThat(result.cases()).isNotNull();
        assertThat(result.uv()).isNull();
        verify(visits, never()).selectById(any());
    }

    @Test
    void missingTrendValueOmitsEntireTrendInsteadOfFabricatingZero() {
        when(works.submittedOn(LocalDate.of(2026, 12, 23))).thenReturn(null);

        Dashboard result = service.getDashboard(CurrentActor.of("editor-1", "EDITOR"));

        assertThat(result.trend()).isNull();
        assertThat(result.submitted()).isEqualTo(5L);
    }

    @Test
    void oneFailingMetricDoesNotEraseOtherMetrics() {
        when(works.pendingCount()).thenThrow(new IllegalStateException("C unavailable"));

        Dashboard result = service.getDashboard(CurrentActor.of("auditor-1", "AUDITOR"));

        assertThat(result.pending()).isNull();
        assertThat(result.openCases()).isEqualTo(11L);
        assertThat(result.tasks()).isNotNull();
    }

    @Test
    void ordinaryUserIsNotStaff() {
        assertThatThrownBy(() -> service.getDashboard(CurrentActor.of("user-1", "USER")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getCode())
                .isEqualTo("FORBIDDEN");
    }
}
