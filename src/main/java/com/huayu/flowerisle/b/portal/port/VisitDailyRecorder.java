package com.huayu.flowerisle.b.portal.port;

import java.time.LocalDate;

/** O 的当日去重访问汇总入口；口径未确认时不得调用。 */
public interface VisitDailyRecorder {

    void record(LocalDate shanghaiDay, int uv, String source);
}

