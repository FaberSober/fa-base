package com.faber.api.base.admin.biz;

import com.faber.api.base.admin.vo.ret.RedisKeyTreePageVo.Node;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RedisKeyTreeTest {

    @Test
    void groupsAllScannedNamesAndCountsUniqueKeys() {
        var tree = new RedisKeyTree(List.of("hqd:item:1", "hqd:item:2", "hqd:item:1", "fa:config", "hqd"));

        var root = tree.page("", null, 100);
        assertEquals(4, root.matchedKeys());
        assertEquals(List.of("group:fa:", "group:hqd:", "key:hqd"), root.nodes().stream().map(Node::id).toList());
        assertEquals(2, root.nodes().get(1).keyCount());
        assertEquals("hqd:item:", tree.page("hqd:", null, 100).nodes().get(0).prefix());
    }

    @Test
    void pagesOnlyImmediateChildrenAndPreservesExactKeyNames() {
        var tree = new RedisKeyTree(List.of("app::", "app:a", "app:b ", "other:key"));

        var first = tree.page("app:", null, 2);
        assertEquals(List.of("group:app::", "key:app:a"), first.nodes().stream().map(Node::id).toList());
        var last = tree.page("app:", first.nextCursor(), 2);
        assertEquals("app:b ", last.nodes().get(0).key());
        assertNull(last.nextCursor());
        assertEquals("app::", tree.page("app::", null, 2).nodes().get(0).key());
        assertTrue(tree.page("missing:", null, 2).nodes().isEmpty());
    }
}
