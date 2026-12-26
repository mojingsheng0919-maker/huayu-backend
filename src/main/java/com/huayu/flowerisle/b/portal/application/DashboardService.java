package com.huayu.flowerisle.b.portal.application;

import com.huayu.flowerisle.b.common.BizException;
import com.huayu.flowerisle.b.common.Roles;
import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.media.application.MediaService;
import com.huayu.flowerisle.b.portal.api.PortalModels.Dashboard;
import com.huayu.flowerisle.b.portal.api.PortalModels.Trend;
import com.huayu.flowerisle.b.portal.infra.PortalMetrics;
import com.huayu.flowerisle.b.portal.mapper.VisitDailyEntity;
import com.huayu.flowerisle.b.portal.mapper.VisitDailyMapper;
import com.huayu.flowerisle.b.portal.port.DashboardCaseView;
import com.huayu.flowerisle.b.portal.port.DashboardTaskView;
import com.huayu.flowerisle.b.portal.port.RegistrationMetricsPort;
import com.huayu.flowerisle.b.portal.port.WorkDashboardPort;
import com.huayu.flowerisle.b.security.CurrentActor;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** M19：按最小可见矩阵裁剪，各来源独立降级，缺失不写 0。 */
@Service
public class DashboardService {

    private static final Logger log = LoggerFactory.getLogger(DashboardService.class);
    private static final int QUEUE_LIMIT = 100;

    private final RegistrationMetricsPort registrationMetrics;
    private final WorkDashboardPort workDashboard;
    private final VisitDailyMapper visitDailyMapper;
    private final TimeProvider time;
    private final PortalMetrics metrics;

    public DashboardService(
            RegistrationMetricsPort registrationMetrics,
            WorkDashboardPort workDashboard,
            VisitDailyMapper visitDailyMapper,
            TimeProvider time,
            PortalMetrics metrics) {
        this.registrationMetrics = registrationMetrics;
        this.workDashboard = workDashboard;
        this.visitDailyMapper = visitDailyMapper;
        this.time = time;
        this.metrics = metrics;
    }

    public Dashboard getDashboard(CurrentActor actor) {
        MediaService.requireActive(actor);
        boolean admin = actor.hasRole(Roles.ADMIN);
        boolean auditor = actor.hasRole(Roles.AUDITOR);
        boolean editor = actor.hasRole(Roles.EDITOR);
        if (!admin && !auditor && !editor) {
            throw BizException.forbidden("FORBIDDEN", "仅有效后台身份可访问工作台");
        }
        boolean canSeeQueue = admin || auditor;
        LocalDate today = time.todayShanghai();
        List<LocalDate> days = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            days.add(today.minusDays(i));
        }

        Map<LocalDate, Long> submittedByDay = new HashMap<>();
        for (LocalDate day : days) {
            submittedByDay.put(day, safeSubmitted(day));
        }
        Long submitted = submittedByDay.get(today);
        Long pending =
                canSeeQueue
                        ? safe(
                                () -> positiveOrNull(workDashboard.pendingCount()),
                                "dashboard_pending_unavailable")
                        : null;
        Long openCases =
                canSeeQueue
                        ? safe(
                                () -> positiveOrNull(workDashboard.openCasesCount()),
                                "dashboard_cases_count_unavailable")
                        : null;

        List<Trend> trend = buildTrend(days, submittedByDay);
        Long uv = null;
        if (admin) {
            try {
                VisitDailyEntity visits = visitDailyMapper.selectById(today);
                if (visits != null) {
                    uv = visits.getUv().longValue();
                }
            } catch (RuntimeException ex) {
                metrics.degraded("dashboard_uv_unavailable");
                log.warn("dashboard visit summary unavailable");
            }
        }
        List<DashboardTaskView> tasks = null;
        List<DashboardCaseView> cases = null;
        if (canSeeQueue) {
            try {
                List<DashboardTaskView> fetched = workDashboard.openTasks(QUEUE_LIMIT);
                tasks = fetched == null ? null : List.copyOf(fetched);
            } catch (RuntimeException ex) {
                metrics.degraded("dashboard_tasks_unavailable");
                log.warn("dashboard task queue unavailable");
            }
            try {
                List<DashboardCaseView> fetched = workDashboard.openCases(QUEUE_LIMIT);
                cases = fetched == null ? null : List.copyOf(fetched);
            } catch (RuntimeException ex) {
                metrics.degraded("dashboard_cases_unavailable");
                log.warn("dashboard cases queue unavailable");
            }
        }
        // ADMIN 全部；EDITOR/AUDITOR 按矩阵。null 字段由 NON_NULL 省略。
        return new Dashboard(
                admin ? uv : null,
                submitted,
                canSeeQueue ? pending : null,
                canSeeQueue ? openCases : null,
                trend,
                canSeeQueue ? tasks : null,
                canSeeQueue ? cases : null);
    }

    private List<Trend> buildTrend(List<LocalDate> days, Map<LocalDate, Long> submittedByDay) {
        List<Trend> trend = new ArrayList<>();
        for (LocalDate day : days) {
            Long registered = safeRegistered(day);
            Long submitted = submittedByDay.get(day);
            if (registered == null || submitted == null) {
                return null;
            }
            trend.add(new Trend(day, registered, submitted));
        }
        return List.copyOf(trend);
    }

    private Long safeSubmitted(LocalDate day) {
        try {
            return positiveOrNull(workDashboard.submittedOn(day));
        } catch (RuntimeException ex) {
            metrics.degraded("dashboard_submitted_unavailable");
            log.warn("dashboard submitted count unavailable day={}", day);
            return null;
        }
    }

    private Long safeRegistered(LocalDate day) {
        try {
            return positiveOrNull(registrationMetrics.registeredOn(day));
        } catch (RuntimeException ex) {
            metrics.degraded("dashboard_registration_unavailable");
            log.warn("dashboard registration count unavailable day={}", day);
            return null;
        }
    }

    private <T> T safe(Source<T> source, String reason) {
        try {
            return source.get();
        } catch (RuntimeException ex) {
            metrics.degraded(reason);
            log.warn("dashboard source unavailable reason={}", reason);
            return null;
        }
    }

    private static Long positiveOrNull(Long value) {
        if (value != null && value < 0) {
            throw new IllegalStateException("negative metric");
        }
        return value;
    }

    @FunctionalInterface
    private interface Source<T> {
        T get();
    }
}
