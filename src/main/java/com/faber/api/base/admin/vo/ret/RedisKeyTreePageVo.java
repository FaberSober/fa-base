package com.faber.api.base.admin.vo.ret;

import java.util.List;
import java.util.Map;

public record RedisKeyTreePageVo(List<Node> nodes, String nextCursor, int matchedKeys, Map<String, KeyMetadata> keyMetadata) {

    public RedisKeyTreePageVo(List<Node> nodes, String nextCursor, int matchedKeys) {
        this(nodes, nextCursor, matchedKeys, Map.of());
    }

    public record KeyMetadata(String type, long ttlSeconds) {
    }

    public record Node(String id, String name, String prefix, String key, Integer keyCount) {
    }
}
