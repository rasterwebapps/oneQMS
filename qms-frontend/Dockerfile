# Multi-stage non-root OCI image serving 100% self-hosted oneQMS Angular 22 SPAs + Noto Sans fonts
FROM node:22-alpine AS builder
WORKDIR /workspace

COPY package.json package-lock.json* tsconfig.json angular.json ./
COPY libs ./libs
COPY apps ./apps
COPY tests ./tests

# Install dependencies, run invariant tests, typecheck, and build all 4 production SPAs
RUN if [ -f package-lock.json ]; then npm ci; else npm install; fi \
    && npm run test:ci \
    && npm run typecheck \
    && npm run build

# Normalize @angular/build:application output (dist/<app>/browser -> /out/<app>)
RUN mkdir -p /out/console-web /out/display-web /out/kiosk-web /out/visitor-web \
    && for app in console-web display-web kiosk-web visitor-web; do \
         if [ -d "/workspace/dist/${app}/browser" ]; then \
           cp -R "/workspace/dist/${app}/browser/." "/out/${app}/"; \
         else \
           cp -R "/workspace/dist/${app}/." "/out/${app}/"; \
         fi; \
       done

FROM nginxinc/nginx-unprivileged:1.27-alpine AS runtime
ENV QMS_CORE_API_HOST=core-api \
    QMS_CORE_API_PORT=8080 \
    QMS_REALTIME_GATEWAY_HOST=realtime-gateway \
    QMS_REALTIME_GATEWAY_PORT=8082 \
    QMS_KEYCLOAK_HOST=keycloak \
    QMS_KEYCLOAK_PORT=8080

COPY nginx.conf /etc/nginx/templates/default.conf.template
COPY nginx-locations.inc.template /etc/nginx/templates/oneqms-locations.inc.template
COPY --chmod=755 docker-entrypoint.d/40-enable-tls.sh /docker-entrypoint.d/40-enable-tls.sh
COPY --from=builder /out/ /usr/share/nginx/html/

EXPOSE 8080 8443
HEALTHCHECK --interval=30s --timeout=3s --start-period=5s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/healthz || exit 1
