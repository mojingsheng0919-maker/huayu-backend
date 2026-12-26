package com.huayu.flowerisle.b.portal.port;

import java.util.Collection;
import java.util.Map;

/** A 的互动计数只读入口；调用方按 targetType（SPECIES/TEMPLATE）批量取收藏数。 */
public interface InteractionMetricsPort {

    /**
     * 成功时必须为每个请求 id 返回非负计数（没有收藏返回 0）；失败抛异常，不允许静默返回全 0。
     */
    Map<String, Long> favoriteCounts(String targetType, Collection<String> ids);
}

