package com.huayu.flowerisle.b.portal.api;

import java.util.List;

/** 供合并搜索计算精确/前缀优先级的公开命中；names 只包含公开名称、别名或教程标题。 */
public record SearchHit<T>(T card, List<String> names) {}

