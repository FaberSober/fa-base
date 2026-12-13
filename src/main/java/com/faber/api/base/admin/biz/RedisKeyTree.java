package com.faber.api.base.admin.biz;

import com.faber.api.base.admin.vo.ret.RedisKeyTreePageVo;
import com.faber.api.base.admin.vo.ret.RedisKeyTreePageVo.Node;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

final class RedisKeyTree {

    private final Map<String, NavigableMap<String, Node>> children = new HashMap<>();
    private final int matchedKeys;

    RedisKeyTree(Iterable<String> keys) {
        var seen = new HashSet<String>();
        for (String key : keys) {
            if (!seen.add(key)) continue;

            String parent = "";
            int start = 0;
            for (int separator = key.indexOf(':'); separator >= 0; separator = key.indexOf(':', start)) {
                String prefix = key.substring(0, separator + 1);
                String name = key.substring(start, separator);
                String id = "group:" + prefix;
                children.computeIfAbsent(parent, ignored -> new TreeMap<>())
                        .compute(id, (ignored, group) -> new Node(id, name, prefix, null,
                                group == null ? 1 : group.keyCount() + 1));
                parent = prefix;
                start = separator + 1;
            }
            String id = "key:" + key;
            children.computeIfAbsent(parent, ignored -> new TreeMap<>())
                    .put(id, new Node(id, key.substring(start), null, key, null));
        }
        matchedKeys = seen.size();
    }

    RedisKeyTreePageVo page(String prefix, String cursor, int limit) {
        var branch = children.getOrDefault(prefix, Collections.emptyNavigableMap());
        var remaining = (cursor == null ? branch : branch.tailMap(cursor, false)).values().iterator();
        var nodes = new ArrayList<Node>(limit);
        while (nodes.size() < limit && remaining.hasNext()) {
            nodes.add(remaining.next());
        }
        String nextCursor = remaining.hasNext() ? nodes.get(nodes.size() - 1).id() : null;
        return new RedisKeyTreePageVo(nodes, nextCursor, matchedKeys);
    }
}
