plugins {
    java
    jacoco
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spring.dependency.management) apply false
}

allprojects {
    group = "com.oneqms"
    version = "1.0.0-SNAPSHOT"

    repositories {
        mavenCentral()
    }
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "jacoco")

    java {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(25))
        }
    }

    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-parameters"))
    }

    tasks.withType<Test> {
        useJUnitPlatform()
        finalizedBy(tasks.named("jacocoTestReport"))
    }

    tasks.named<JacocoReport>("jacocoTestReport") {
        reports {
            xml.required.set(true)
            html.required.set(true)
        }
    }

    // 10-Year Permissive License Hygiene Gate (ADR-001, AC-24):
    // Runs per-subproject (Gradle 9 lock-safe) and fails if banned MinIO, proprietary Redis, or AGPLv3 coords appear.
    tasks.register("licenseHygieneCheck") {
        group = "verification"
        description = "Fails build if banned MinIO, proprietary Redis, or AGPLv3 coordinates exist on runtimeClasspath"
        doLast {
            val bannedPrefixes = listOf(
                "io.minio:",
                "com.itextpdf:",
                "org.gnu:",
                "com.redis:"
            )
            configurations
                .filter { it.name == "runtimeClasspath" && it.isCanBeResolved }
                .forEach { cfg ->
                    cfg.resolvedConfiguration.resolvedArtifacts.forEach { artifact ->
                        val coord = "${artifact.moduleVersion.id.group}:${artifact.moduleVersion.id.name}"
                        bannedPrefixes.forEach { banned ->
                            if (coord.startsWith(banned)) {
                                throw GradleException("LICENSE HYGIENE VIOLATION in ${project.name}: banned coordinate '$coord'")
                            }
                        }
                    }
                }
            logger.lifecycle("PASS [${project.name}]: zero banned MinIO/Redis/AGPLv3 runtime coordinates.")
        }
    }

    tasks.named("check") {
        dependsOn("licenseHygieneCheck")
    }
}

// OpenAPI 3.1 Contract Completeness & Hygiene Gate
tasks.register("openApiContractCheck") {
    group = "verification"
    description = "Verifies docs/contracts/openapi.yaml exists, declares OpenAPI 3.1, Bearer auth, and aligned backend paths"
    doLast {
        val specFile = rootProject.file("../docs/contracts/openapi.yaml")
        if (!specFile.exists()) {
            throw GradleException("Missing OpenAPI contract: ${specFile.absolutePath}")
        }
        val text = specFile.readText()
        val requiredTokens = listOf(
            "openapi: 3.1.0",
            "oauth2Bearer",
            "ProblemDetail",
            "/health/live",
            "/clients",
            "/sites/{siteId}/tokens",
            "/service-points/{servicePointId}/call-next",
            "/sites/{siteId}/appointments/checkin",
            "/webhooks",
            "/announcements/broadcast",
            "/ws/ticket",
            "/reports/sites/{siteId}/summary",
            "/reports/sla/export/{format}"
        )
        requiredTokens.forEach { token ->
            if (!text.contains(token)) {
                throw GradleException("OpenAPI contract missing required definition: '$token'")
            }
        }
        logger.lifecycle("PASS: openApiContractCheck verified docs/contracts/openapi.yaml.")
    }
}
