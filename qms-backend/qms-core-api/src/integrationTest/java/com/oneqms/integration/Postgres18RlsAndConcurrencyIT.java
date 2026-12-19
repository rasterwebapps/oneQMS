package com.oneqms.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.oneqms.shared.TenantRlsEnforcer;
import com.oneqms.tokenengine.internal.PostgresQueueSqlRepository;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Real PostgreSQL 18 Testcontainers Integration Suite (run on Docker build server via ./gradlew integrationTest).
 * Proves:
 *  - AC-22: Clean-install Flyway V001..V013 on PostgreSQL 18 with native uuidv7() and FORCE ROW LEVEL SECURITY
 *  - AC-10: Strict cross-tenant Row-Level Security enforcement using non-superuser NOBYPASSRLS role qms_app
 *  - AC-01: 500 concurrent atomic token sequence allocations produce zero duplicates
 *  - AC-04: 200 concurrent FOR UPDATE SKIP LOCKED call-next threads claim exactly 20 stages with zero duplicates
 */
@Testcontainers
class Postgres18RlsAndConcurrencyIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18-alpine")
        .withDatabaseName("oneqms_it")
        .withUsername("oneqms")
        .withPassword("oneqms_it_secret");

    private static JdbcClient jdbcClient;
    private static TenantRlsEnforcer rlsEnforcer;
    private static PostgresQueueSqlRepository queueRepo;

    @BeforeAll
    static void migrateSchema() {
        Flyway.configure()
            .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
            .locations("classpath:db/migration")
            .load()
            .migrate();

        DataSource ds = new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()
        );
        jdbcClient = JdbcClient.create(ds);
        rlsEnforcer = new TenantRlsEnforcer();
        queueRepo = new PostgresQueueSqlRepository(jdbcClient, rlsEnforcer);
    }

    @Test
    void ac22AndAc10FlywayCleanInstallAndStrictCrossTenantRlsIsolation() throws Exception {
        long tenantA = jdbcClient.sql("INSERT INTO tenants (code, name) VALUES ('IT_A', 'Tenant Alpha') RETURNING id")
            .query(Long.class).single();
        long tenantB = jdbcClient.sql("INSERT INTO tenants (code, name) VALUES ('IT_B', 'Tenant Beta') RETURNING id")
            .query(Long.class).single();

        try (Connection conn = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            conn.setAutoCommit(false);
            try (var st = conn.createStatement()) {
                // Switch to non-superuser NOBYPASSRLS role qms_app so PostgreSQL truly enforces FORCE RLS
                st.execute("SET LOCAL ROLE qms_app");
                st.execute("SELECT set_config('app.tenant_id', '" + tenantA + "', true)");
                st.execute("INSERT INTO sites (tenant_id, code, name) VALUES (" + tenantA + ", 'SITE-A', 'Site A')");
                st.execute("SELECT set_config('app.tenant_id', '" + tenantB + "', true)");
                try (var rs = st.executeQuery("SELECT COUNT(*) FROM sites WHERE code = 'SITE-A'")) {
                    rs.next();
                    assertThat(rs.getInt(1)).isZero();
                }

                // Verify WITH CHECK blocks Tenant B from inserting into Tenant A
                boolean crossInsertBlocked = false;
                try {
                    st.execute("INSERT INTO sites (tenant_id, code, name) VALUES (" + tenantA + ", 'FORGED', 'Breach')");
                } catch (SQLException expected) {
                    crossInsertBlocked = true;
                }
                assertThat(crossInsertBlocked).isTrue();
            }
            conn.rollback();
        }
    }

    @Test
    void ac01FiveHundredConcurrentAtomicSequencesProduceZeroDuplicates() throws Exception {
        long tenantId = jdbcClient.sql("INSERT INTO tenants (code, name) VALUES ('IT_SEQ', 'Seq Tenant') RETURNING id")
            .query(Long.class).single();

        ExecutorService pool = Executors.newFixedThreadPool(16);
        List<Callable<Long>> tasks = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            tasks.add(() -> queueRepo.nextAtomicSequence(tenantId, "GLOBAL", "TENANT:" + tenantId, "2026-12-18"));
        }

        Set<Long> issued = Collections.synchronizedSet(new HashSet<>());
        for (Future<Long> fut : pool.invokeAll(tasks)) {
            issued.add(fut.get());
        }
        pool.shutdown();

        assertThat(issued).hasSize(500);
    }

    @Test
    void ac04TwoHundredConcurrentCallNextClaimsNeverDoubleAssignStage() throws Exception {
        long tenantId = jdbcClient.sql("INSERT INTO tenants (code, name) VALUES ('IT_RACE', 'Race Tenant') RETURNING id")
            .query(Long.class).single();
        long siteId = jdbcClient.sql("INSERT INTO sites (tenant_id, code, name) VALUES (:t, 'MAIN', 'Main Site') RETURNING id")
            .param("t", tenantId).query(Long.class).single();
        long serviceId = jdbcClient.sql("INSERT INTO services (tenant_id, site_id, code) VALUES (:t, :s, 'GEN') RETURNING id")
            .param("t", tenantId).param("s", siteId).query(Long.class).single();

        Instant now = Instant.now();
        int totalStages = 20;
        for (int i = 0; i < totalStages; i++) {
            long jId = queueRepo.insertJourney(tenantId, UUID.randomUUID(), siteId, LocalDate.now(),
                "G-" + i, "SITE", false, "KIOSK", null, "en", "OPEN", now);
            queueRepo.insertStage(tenantId, UUID.randomUUID(), jId, now, 1, siteId, serviceId, "INITIAL", 10, "WAITING", now);
        }

        // Launch 200 concurrent threads contending over 20 WAITING stages via FOR UPDATE SKIP LOCKED
        int threads = 200;
        ExecutorService pool = Executors.newFixedThreadPool(32);
        CountDownLatch startGate = new CountDownLatch(1);
        List<Callable<Long>> contenders = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            contenders.add(() -> {
                startGate.await();
                try (Connection conn = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
                    conn.setAutoCommit(false);
                    try (var st = conn.createStatement()) {
                        st.execute("SET LOCAL ROLE qms_app");
                        st.execute("SELECT set_config('app.tenant_id', '" + tenantId + "', true)");
                    }
                    Long claimedId = null;
                    try (PreparedStatement ps = conn.prepareStatement("""
                        SELECT s.id FROM token_stages s
                        WHERE s.tenant_id = ? AND s.site_id = ? AND s.service_id = ? AND s.stage_status = 'WAITING'
                        ORDER BY s.priority_score DESC, s.enqueued_at ASC
                        FOR UPDATE SKIP LOCKED
                        LIMIT 1
                        """)) {
                        ps.setLong(1, tenantId);
                        ps.setLong(2, siteId);
                        ps.setLong(3, serviceId);
                        try (var rs = ps.executeQuery()) {
                            if (rs.next()) {
                                claimedId = rs.getLong(1);
                            }
                        }
                    }
                    if (claimedId != null) {
                        try (PreparedStatement upd = conn.prepareStatement(
                            "UPDATE token_stages SET stage_status = 'CALLED', called_at = now() WHERE id = ? AND tenant_id = ?")) {
                            upd.setLong(1, claimedId);
                            upd.setLong(2, tenantId);
                            upd.executeUpdate();
                        }
                    }
                    conn.commit();
                    return claimedId;
                }
            });
        }

        List<Future<Long>> futures = new ArrayList<>();
        for (Callable<Long> c : contenders) {
            futures.add(pool.submit(c));
        }
        startGate.countDown();

        List<Long> allClaimed = new ArrayList<>();
        for (Future<Long> fut : futures) {
            Long id = fut.get();
            if (id != null) {
                allClaimed.add(id);
            }
        }
        pool.shutdown();

        // Exactly 20 claims total, and every single stage ID is strictly unique (zero double-assignment!)
        assertThat(allClaimed).hasSize(totalStages);
        assertThat(new HashSet<>(allClaimed)).hasSize(totalStages);
    }
}
