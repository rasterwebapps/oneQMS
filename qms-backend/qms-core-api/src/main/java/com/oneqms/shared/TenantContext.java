package com.oneqms.shared;

import java.util.Optional;

/**
 * Per-request verified tenant and actor context populated strictly from JWT / Application Registry.
 * NEVER populated from untrusted client headers or URL path IDs (AC-10).
 */
public final class TenantContext {

    private static final ThreadLocal<Context> CURRENT = new ThreadLocal<>();

    private TenantContext() {}

    public record Context(
        Long tenantId,
        String actorId,
        String clientId,
        String actedByExternalUserId,
        String traceId
    ) {}

    public static void set(Context context) {
        CURRENT.set(context);
    }

    public static Optional<Context> get() {
        return Optional.ofNullable(CURRENT.get());
    }

    public static Long requireTenantId() {
        Context ctx = CURRENT.get();
        if (ctx == null || ctx.tenantId() == null) {
            throw QmsException.unauthorized("TENANT_CONTEXT_MISSING", "Verified tenant context is required");
        }
        return ctx.tenantId();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
