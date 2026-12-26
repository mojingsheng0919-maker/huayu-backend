package com.huayu.flowerisle.b.portal.port;

import java.time.LocalDate;

public interface RegistrationMetricsPort {

    /**
     * @param shanghaiDay Asia/Shanghai 自然日 @return 注册数；未采集/缺失返回 null，故障抛异常
     */
    Long registeredOn(LocalDate shanghaiDay);
}
