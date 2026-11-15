package com.faber.api.base.admin.service;

import com.faber.api.base.admin.entity.Job;
import com.faber.api.base.admin.mapper.JobMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Component;
import java.util.Collection;

@Component
public class JobCategoryReferenceChecker implements CategoryReferenceChecker {
    private final JobMapper jobs;
    public JobCategoryReferenceChecker(JobMapper jobs) { this.jobs = jobs; }
    @Override public boolean hasReference(Collection<Integer> categoryIds) {
        return !categoryIds.isEmpty() && jobs.selectCount(new LambdaQueryWrapper<Job>().in(Job::getCategoryId, categoryIds)) > 0;
    }
}
