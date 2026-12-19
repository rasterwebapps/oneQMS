package com.oneqms.securityregistry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.auditledger.AuditLedgerService;
import com.oneqms.securityregistry.RegistryPolicy.ClientStatus;
import com.oneqms.shared.QmsException;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ApplicationRegistryFourEyesTest {

    private AuditLedgerService auditLedger;
    private ApplicationRegistryService service;

    @BeforeEach
    void setUp() {
        auditLedger = new AuditLedgerService();
        service = new ApplicationRegistryService(auditLedger);
    }

    @Test
    void standardScopeActivatesWithSingleApproval() {
        var client = service.registerClient(
            1L, "Kiosk-1", "ops@hosp.org", "PROD", Set.of("token:issue"), "admin-1", "trace-1"
        );
        assertThat(client.status()).isEqualTo(ClientStatus.PENDING);

        var approved = service.approveClient(1L, client.publicId(), "admin-2", "trace-2");
        assertThat(approved.status()).isEqualTo(ClientStatus.ACTIVE);
    }

    @Test
    void highRiskScopeRequiresTwoDistinctApprovers() {
        var client = service.registerClient(
            1L, "HMIS-Headless", "it@hosp.org", "PROD",
            Set.of("token:issue", "queue:operate:proxy"), "admin-req", "trace-1"
        );

        var first = service.approveClient(1L, client.publicId(), "admin-1", "trace-2");
        assertThat(first.status()).isEqualTo(ClientStatus.AWAITING_SECOND_APPROVAL);

        // Same approver must be rejected (FR-SEC-002)
        assertThatThrownBy(() -> service.approveClient(1L, client.publicId(), "admin-1", "trace-3"))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> {
                QmsException q = (QmsException) ex;
                assertThat(q.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(q.getErrorCode()).isEqualTo("FOUR_EYES_REQUIRED");
            });

        // Distinct second approver succeeds
        var active = service.approveClient(1L, client.publicId(), "admin-2", "trace-4");
        assertThat(active.status()).isEqualTo(ClientStatus.ACTIVE);
        assertThat(active.secondApproverId()).isEqualTo("admin-2");
    }

    @Test
    void tenantBCannotAccessOrApproveTenantAClient() {
        var clientA = service.registerClient(
            10L, "TenantA-App", "a@a.org", "PROD", Set.of("token:read"), "a-admin", "t1"
        );

        assertThatThrownBy(() -> service.approveClient(20L, clientA.publicId(), "b-admin", "t2"))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void revokedClientCannotBeReApproved() {
        var client = service.registerClient(
            1L, "Old-App", "it@hosp.org", "PROD", Set.of("token:read"), "admin-1", "t1"
        );
        service.revokeClient(1L, client.publicId(), "admin-2", "Decommissioned", "t2");

        assertThatThrownBy(() -> service.approveClient(1L, client.publicId(), "admin-3", "t3"))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("CLIENT_REVOKED"));
        assertThat(service.isClientRevoked(1L, client.publicId().toString())).isTrue();
        assertThat(service.isClientRevoked(1L, "Old-App")).isTrue();
    }

    @Test
    void requesterCannotSelfApproveRegistration() {
        var client = service.registerClient(
            1L, "Self-App", "it@org.local", "PROD", Set.of("token:issue"), "admin-req", "t-self"
        );
        assertThatThrownBy(() -> service.approveClient(1L, client.publicId(), "admin-req", "t-self-2"))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("FOUR_EYES_REQUIRED"));
    }
}
