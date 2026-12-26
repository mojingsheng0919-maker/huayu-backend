package com.huayu.flowerisle.b.common;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class TextRules {

    private TextRules() {}

    public static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String normalized(String value) {
        String trimmed = trimToNull(value);
        return trimmed == null ? null : trimmed.toLowerCase(Locale.ROOT);
    }

    /** 转义 LIKE 通配符，默认 MySQL 反斜杠转义；内容使用绑定参数。 */
    public static String likePattern(String query) {
        String normalized = normalized(query);
        if (normalized == null) {
            return null;
        }
        String escaped =
                normalized
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    public static List<String> distinctTrimmed(List<String> values, int maxEachLength) {
        if (values == null) {
            return List.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String value : values) {
            String trimmed = trimToNull(value);
            if (trimmed != null) {
                if (trimmed.length() > maxEachLength) {
                    throw BizException.validation("文本项超过允许长度");
                }
                result.add(trimmed);
            }
        }
        return new ArrayList<>(result);
    }
}

