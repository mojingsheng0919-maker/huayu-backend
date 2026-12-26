package com.huayu.flowerisle.b.portal.port;

import java.time.LocalDate;
import java.util.List;

/** C 的工作台来源。未采集/缺失返回 null，故障抛异常；不能把故障写成 0。 */
public interface WorkDashboardPort {

    Long submittedOn(LocalDate shanghaiDay);

    Long pendingCount();

    Long openCasesCount();

    List<DashboardTaskView> openTasks(int limit);

    List<DashboardCaseView> openCases(int limit);
}

