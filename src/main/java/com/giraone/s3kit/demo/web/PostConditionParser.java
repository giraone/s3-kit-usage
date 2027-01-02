package com.giraone.s3kit.demo.web;

import com.giraone.s3kit.presign.PreSignedPostCondition;

import java.util.List;
import java.util.Map;

/**
 * Converts the conditions of a POST policy from the JSON notation of AWS to {@link PreSignedPostCondition}.
 */
public final class PostConditionParser {

    private PostConditionParser() {
    }

    /**
     * @param conditions the parsed JSON array or null
     * @throws IllegalArgumentException if a condition is not valid
     */
    public static List<PreSignedPostCondition> parse(final List<Object> conditions) {
        return conditions == null ? List.of() : conditions.stream().map(PostConditionParser::parseCondition).toList();
    }

    private static PreSignedPostCondition parseCondition(final Object condition) {
        if (condition instanceof Map<?, ?> map && map.size() == 1) {
            final Map.Entry<?, ?> entry = map.entrySet().iterator().next();
            if (entry.getKey() instanceof String field && entry.getValue() instanceof String value) {
                return new PreSignedPostCondition.Equals(field, value);
            }
        } else if (condition instanceof List<?> list && list.size() == 3) {
            final Object first = list.get(1);
            final Object second = list.get(2);
            if ("content-length-range".equals(list.get(0)) && isInteger(first) && isInteger(second)) {
                return new PreSignedPostCondition.ContentLengthRange(
                    ((Number) first).longValue(), ((Number) second).longValue());
            }
            if (first instanceof String field && field.startsWith("$") && second instanceof String value) {
                if ("eq".equals(list.get(0))) {
                    return new PreSignedPostCondition.Equals(field.substring(1), value);
                }
                if ("starts-with".equals(list.get(0))) {
                    return new PreSignedPostCondition.StartsWith(field.substring(1), value);
                }
            }
        }
        throw new IllegalArgumentException("Invalid condition " + condition);
    }

    private static boolean isInteger(final Object value) {
        return value instanceof Integer || value instanceof Long;
    }
}
