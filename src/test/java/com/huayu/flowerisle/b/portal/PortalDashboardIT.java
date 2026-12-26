package com.huayu.flowerisle.b.portal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.portal.port.DashboardCaseView;
import com.huayu.flowerisle.b.portal.port.DashboardTaskView;
import com.huayu.flowerisle.b.portal.port.VisitDailyRecorder;
import com.huayu.flowerisle.b.support.AbstractBackendIT;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PortalDashboardIT extends AbstractBackendIT {

    @Autowired VisitDailyRecorder visitDailyRecorder;
    @Autowired TimeProvider time;

    @Test
    void dashboardCropsFieldsByRoleAndOmitsMissingValues() throws Exception {
        LocalDate today = time.todayShanghai();
        visitDailyRecorder.record(today, 37, "test-dedup-v1");
        when(registrationMetrics.registeredOn(any())).thenReturn(3L);
        when(dashboardPort.submittedOn(any())).thenReturn(5L);
        when(dashboardPort.pendingCount()).thenReturn(7L);
        when(dashboardPort.openCasesCount()).thenReturn(11L);
        when(dashboardPort.openTasks(anyInt())).thenReturn(List.<DashboardTaskView>of());
        when(dashboardPort.openCases(anyInt())).thenReturn(List.<DashboardCaseView>of());

        mvc.perform(get("/api/v1/admin/dashboard").with(user("admin1").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.data.uv").value(37))
                .andExpect(jsonPath("$.data.submitted").value(5))
                .andExpect(jsonPath("$.data.pending").value(7))
                .andExpect(jsonPath("$.data.openCases").value(11))
                .andExpect(jsonPath("$.data.trend.length()").value(7))
                .andExpect(jsonPath("$.data.tasks").isArray())
                .andExpect(jsonPath("$.data.cases").isArray());

        mvc.perform(get("/api/v1/admin/dashboard").with(user("editor1").roles("EDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submitted").value(5))
                .andExpect(jsonPath("$.data.trend.length()").value(7))
                .andExpect(jsonPath("$.data.uv").doesNotExist())
                .andExpect(jsonPath("$.data.pending").doesNotExist())
                .andExpect(jsonPath("$.data.openCases").doesNotExist())
                .andExpect(jsonPath("$.data.tasks").doesNotExist())
                .andExpect(jsonPath("$.data.cases").doesNotExist());

        mvc.perform(get("/api/v1/admin/dashboard").with(user("auditor1").roles("AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submitted").value(5))
                .andExpect(jsonPath("$.data.pending").value(7))
                .andExpect(jsonPath("$.data.openCases").value(11))
                .andExpect(jsonPath("$.data.tasks").isArray())
                .andExpect(jsonPath("$.data.cases").isArray())
                .andExpect(jsonPath("$.data.uv").doesNotExist());

        when(dashboardPort.pendingCount()).thenThrow(new IllegalStateException("C unavailable"));
        mvc.perform(get("/api/v1/admin/dashboard").with(user("auditor1").roles("AUDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pending").doesNotExist())
                .andExpect(jsonPath("$.data.openCases").value(11));

        when(registrationMetrics.registeredOn(today.minusDays(3))).thenReturn(null);
        mvc.perform(get("/api/v1/admin/dashboard").with(user("editor1").roles("EDITOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.trend").doesNotExist())
                .andExpect(jsonPath("$.data.submitted").value(5));

        mvc.perform(get("/api/v1/admin/dashboard").with(user("plain").roles("USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get("/api/v1/admin/dashboard"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
    }

    @Test
    void homeUsesRealWorkCountAndDoesNotFakeZeroWhenSourceUnavailable() throws Exception {
        when(workQuery.publicWorkCount()).thenReturn(9L);
        when(workQuery.homeWorks(anyInt())).thenReturn(List.of());
        mvc.perform(get("/api/v1/home"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.counts.species").value(0))
                .andExpect(jsonPath("$.data.counts.templates").value(0))
                .andExpect(jsonPath("$.data.counts.works").value(9))
                .andExpect(jsonPath("$.data.flowers").isArray())
                .andExpect(jsonPath("$.data.tutorials").isArray())
                .andExpect(jsonPath("$.data.works").isArray());

        when(workQuery.publicWorkCount()).thenThrow(new IllegalStateException("C unavailable"));
        mvc.perform(get("/api/v1/home"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("UNAVAILABLE"));
    }
}
