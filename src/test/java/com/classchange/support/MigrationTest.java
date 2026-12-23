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
    void everyMigrationSucceeded() {
        List<String> failed = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history WHERE NOT success", String.class);

        assertThat(failed).isEmpty();
    }

    @Test
    void theBaselineRunsFirstAndSomethingRan() {
        List<String> versions = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history ORDER BY installed_rank", String.class);

        assertThat(versions).isNotEmpty();
        assertThat(versions.getFirst()).isEqualTo("1");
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
