package com.faber.api.base.admin.biz;
import com.faber.api.base.admin.entity.Category;
import com.faber.api.base.admin.entity.Job;
import com.faber.api.base.admin.mapper.JobMapper;
import com.faber.api.base.admin.service.JobCategoryReferenceChecker;
import com.faber.api.base.admin.enums.CategoryModuleEnum;
import com.faber.api.base.admin.vo.dto.FaSqlHeader;
import com.faber.core.exception.BuzzException;
import com.faber.core.vo.query.QueryParams;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class JobCategoryTest {
    private static class TestJobBiz extends JobBiz {
        @Override public Class<Job> getEntityClass() { return Job.class; }
    }
    @Test void categoryJsonDistinguishesAbsentNullAndValue() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        Job absent = mapper.readValue("{}", Job.class);
        Job cleared = mapper.readValue("{\"categoryId\":null}", Job.class);
        Job assigned = mapper.readValue("{\"categoryId\":12}", Job.class);
        assertFalse(absent.isCategoryIdProvided());
        assertTrue(cleared.isCategoryIdProvided());
        assertNull(cleared.getCategoryId());
        assertTrue(assigned.isCategoryIdProvided());
        assertEquals(12, assigned.getCategoryId());
        assertFalse(mapper.writeValueAsString(assigned).contains("categoryIdProvided"));
    }
    @Test void referencedCategoryIsProtected() {
        JobMapper mapper = mock(JobMapper.class);
        var checker = new JobCategoryReferenceChecker(mapper);
        assertFalse(checker.hasReference(List.of()));
        when(mapper.selectCount(any())).thenReturn(1L, 0L);
        assertTrue(checker.hasReference(List.of(3, 4)));
        assertFalse(checker.hasReference(List.of(3, 4)));
        verify(mapper, times(2)).selectCount(any());
    }

    @Test void categoryQueryIncludesDescendantsAndPreservesQueryForExportCount() {
        JobBiz biz = new TestJobBiz();
        CategoryBiz categories = mock(CategoryBiz.class);
        ReflectionTestUtils.setField(biz, "categoryBiz", categories);
        Category parent = new Category(); parent.setId(3);
        Category child = new Category(); child.setId(4);
        when(categories.findAllChildren(3, CategoryModuleEnum.JOB)).thenReturn(List.of(parent, child));
        QueryParams query = new QueryParams(); query.getQuery().put("jobCategory", "3");
        var wrapper = biz.parseQuery(query);
        assertTrue(wrapper.getSqlSegment().contains("category_id IN"));
        assertTrue(wrapper.getParamNameValuePairs().values().containsAll(List.of(3, 4)));
        assertEquals("3", query.getQuery().get("jobCategory"));
        assertTrue(biz.parseQuery(query).getSqlSegment().contains("category_id IN"));
    }
    @Test void importedJobCannotUseCategoryFromAnotherModule() {
        JobBiz biz = new TestJobBiz();
        CategoryBiz categories = mock(CategoryBiz.class);
        ReflectionTestUtils.setField(biz, "categoryBiz", categories);
        when(categories.requireById(42, CategoryModuleEnum.JOB)).thenThrow(new BuzzException("所属分类不匹配"));
        Job job = new Job(); job.setCategoryId(42);
        assertThrows(BuzzException.class, () -> biz.validateImportJob(job));
    }
    @Test void unclassifiedAndInvalidCategoryAreHandled() {
        JobBiz biz = new TestJobBiz();
        QueryParams query = new QueryParams(); query.getQuery().put("jobCategory", "unclassified");
        assertTrue(biz.parseQuery(query).getSqlSegment().contains("category_id IS NULL"));
        query.getQuery().put("jobCategory", "invalid");
        assertThrows(BuzzException.class, () -> biz.parseQuery(query));
    }
    @Test void migrationHeadersAreParsedAndVersionsUnique() throws Exception {
        SystemUpdateLogBiz parser = new SystemUpdateLogBiz();
        for (String dialect : List.of("mysql", "postgre")) {
            FaSqlHeader header = parser.getSqlFileHeader(new ClassPathResource("sql/fa-base/" + dialect + "/1.0.56_base_job_category.sql"));
            assertEquals(1_000_056L, header.getVer());
            try (var input = new ClassPathResource("sql/fa-base/" + dialect + "/1.0.56_base_job_category.sql").getInputStream()) {
                String sql = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                var statements = com.alibaba.druid.sql.SQLUtils.parseStatements(sql,
                    dialect.equals("mysql") ? com.alibaba.druid.DbType.mysql : com.alibaba.druid.DbType.postgresql);
                assertTrue(statements.size() >= 2);
            }
            var headers = parser.loadAndValidateSqlHeaders("fa-base", dialect);
            assertEquals(headers.size(), headers.stream().map(FaSqlHeader::getVer).distinct().count());
        }
    }
}
