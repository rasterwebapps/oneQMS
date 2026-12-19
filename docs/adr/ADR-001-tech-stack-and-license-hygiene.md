# ADR-001: Mandated Technology Stack, Hybrid Keys & 10-Year License Hygiene

- **Status:** Verified & Accepted (Sprint 0.1 Compatibility Spike `GAP-07` PASSED on 2026-12-18)
- **Date:** 2026-12-18
- **Deciders:** Product Owner, Solution Architect

## Verified Toolchain & Dependency Matrix (`GAP-07` Spike Passed)
- **JDK:** Eclipse Adoptium Temurin `25.0.5.1+2-LTS` (GPLv2+CE)
- **Build:** Gradle `9.9.4` (Wrapper `./gradlew` committed in `qms-backend/`)
- **Backend:** Spring Boot `4.2.0` (`spring-boot-starter-webmvc-test` for Boot 4 modularized `@WebMvcTest`), Spring Modulith `2.0.0`, ArchUnit `1.3.0`, Flyway `11.3.0`, PostgreSQL JDBC `42.7.5`, AWS SDK S3 v2 `2.30.0`, `springdoc-openapi` `3.0.0`
- **Frontend Runtime:** Node `22.23.5` / npm `11.11.0`, Angular `22.x` standalone + zoneless change detection

## Context
`oneQMS` is designed for a **10-year operational lifespan (2026–2036)** serving both Cloud Multi-Tenant SaaS (`DM-A`) and Zero-Internet Closed-LAN On-Premise (`DM-B`) deployments from a single codebase.

## Decision
1. **Backend:** Java 25 (LTS) + Spring Boot 4.2.0 (`Spring Modulith` + `ArchUnit`) + Gradle Kotlin DSL.
2. **Frontend:** Angular 22 (standalone, Signals, zoneless, strict TypeScript), 100% self-hosted assets and Noto Sans 6-script fonts (`en`, `ta`, `hi`, `ml`, `te`, `kn`) with zero external CDN dependencies.
3. **Database & Hybrid Primary Key (`DR-001`):** PostgreSQL 18 + Flyway (Expand-and-Contract).
   - Every table uses `id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY` (composite `(id, issued_at)` / `(id, created_at)` on monthly range-partitioned tables) + `BIGINT` foreign keys + RLS (`tenant_id = current_setting('app.tenant_id')::bigint`).
   - Externally exposed entities additionally include `public_id UUID NOT NULL DEFAULT uuidv7() UNIQUE` for REST/WS/QR/Edge sync.
4. **IAM:** Keycloak (OIDC/OAuth 2.0, PKCE, `private_key_jwt`/mTLS, RFC 8628 Device Auth Grant, MFA, optional AD/LDAP/SAML).
5. **10-Year Permissive License Hygiene:**
   - Replace Redis with **Valkey (`BSD-3-Clause`)** — ephemeral Pub/Sub & cache only, never source of truth.
   - Exclude MinIO completely; use **`BlobStoragePort` SPI** with `LocalFilesystemStorageAdapter` (default `DM-B`) and standard S3-only `S3CompatibleStorageAdapter` (default HA on-prem: **SeaweedFS `Apache 2.0`**, zero-code portable to RustFS/Silo/licensed MinIO/AWS S3).
   - Zero AGPLv3 or proprietary runtime dependencies in the default shipping bundle.

## Consequences
- Every external dependency (storage, TTS, notifications, routing, legacy hardware) is isolated behind Hexagonal SPIs.
- Sprint 0.1 verifies exact patch versions in `qms-backend/gradle/libs.versions.toml` via Testcontainers before Sprint 1.1 begins.
