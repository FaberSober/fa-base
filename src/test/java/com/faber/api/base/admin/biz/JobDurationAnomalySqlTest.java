package com.faber.api.base.admin.biz;

import com.faber.api.base.admin.mapper.JobLogMapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import static org.junit.jupiter.api.Assertions.*;

class JobDurationAnomalySqlTest {
    @Test void historyQueriesLimitAndExcludeInvalidOrNodeSamples() throws Exception {
        for (var dialect : new String[] { "mysql", "postgresql", "oracle" }) {
            var ds = new JdbcDataSource(); ds.setURL("jdbc:h2:mem:history_" + dialect + (dialect.equals("oracle") ? ";MODE=Oracle" : "") + ";DB_CLOSE_DELAY=-1");
            try (var connection = ds.getConnection(); var sql = connection.createStatement()) {
                sql.execute("CREATE TABLE base_job_log (id INT, job_id INT, status INT, trigger_source INT, end_time TIMESTAMP, duration_ms BIGINT, duration BIGINT)");
                sql.execute("INSERT INTO base_job_log SELECT X, 7, 2, 2, DATEADD('MINUTE', X, TIMESTAMP '2026-01-01 00:00:00'), X * 1000, NULL FROM SYSTEM_RANGE(1, 25)");
                sql.execute("INSERT INTO base_job_log VALUES (30,7,2,3,TIMESTAMP '2026-01-01 00:26:00',30000,NULL), (31,7,2,2,TIMESTAMP '2026-01-01 00:27:00',-1,NULL), (32,7,9,2,TIMESTAMP '2026-01-01 00:28:00',32000,NULL)");
            }
            var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), ds)); config.setDatabaseId(dialect);
            try (var xml = getClass().getClassLoader().getResourceAsStream("mapper/base/admin/JobLogMapper.xml")) {
                new XMLMapperBuilder(xml, config, "mapper/base/admin/JobLogMapper.xml", config.getSqlFragments()).parse();
            }
            try (var session = new SqlSessionFactoryBuilder().build(config).openSession()) {
                var mapper = session.getMapper(JobLogMapper.class); var day = LocalDateTime.of(2026, 1, 1, 0, 0);
                var previous = mapper.durationHistoryBefore(7, day.plusHours(1));
                assertEquals(20, previous.size()); assertEquals(25000L, previous.get(0).getDurationMs()); assertEquals(6000L, previous.get(19).getDurationMs());
                var range = mapper.durationHistoryRange(7, day.plusMinutes(24), day.plusHours(1));
                assertEquals(2, range.size()); assertEquals(24000L, range.get(0).getDurationMs());
            }
        }
    }
}
