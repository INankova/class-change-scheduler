package com.classchange.support;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class MigrationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void baselineMigrationIsApplied() {
        List<String> versions = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank",
                String.class);

        assertThat(versions).containsExactly("1");
    }

    @Test
    void btreeGistIsAvailable() {
        List<String> extensions = jdbc.queryForList(
                "SELECT extname FROM pg_extension ORDER BY extname", String.class);

        assertThat(extensions).contains("btree_gist");
    }

    @Test
    void runsAgainstAContainerNotAHostDatabase() {
        String url = jdbc.execute((java.sql.Connection c) -> c.getMetaData().getURL());

        assertThat(url).startsWith("jdbc:postgresql://");
        assertThat(url).doesNotContain(":5432/");
    }
}
