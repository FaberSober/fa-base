package com.faber.api.base.admin.biz;

import com.faber.api.base.admin.enums.DictTypeEnum;
import com.faber.core.exception.NoDataException;
import com.faber.core.utils.FaEnumUtils;
import com.faber.core.vo.utils.DictOption;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

class DictBizTest {

    @Test
    void listEnumFindsEnumOptionsAndHandlesMissing() {
        DictBiz biz = new DictBiz();
        List<DictOption<Serializable>> options = biz.listEnum("DictTypeEnum");
        assertEquals(DictTypeEnum.values().length, options.size());
        assertThrows(NoDataException.class, () -> biz.listEnum("NonExistentEnumForTest"));
        assertThrows(NoDataException.class, () -> biz.listEnum(""));
        assertThrows(NoDataException.class, () -> biz.listEnum(null));
    }

    @Test
    void listEnumIsThreadSafeUnderConcurrentColdStart() throws Exception {
        ReflectionTestUtils.setField(FaEnumUtils.class, "enumClassCache", null);
        DictBiz biz = new DictBiz();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<List<DictOption<Serializable>>>> tasks = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                tasks.add(() -> biz.listEnum("DictTypeEnum"));
            }
            List<Future<List<DictOption<Serializable>>>> futures = pool.invokeAll(tasks);
            for (Future<List<DictOption<Serializable>>> future : futures) {
                assertEquals(DictTypeEnum.values().length, future.get().size());
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
