# Session Handoff — `pichanguinha-fc`

> Documento vivo de continuidad entre **MacBook (macOS)** y **PC de escritorio (Windows)**. Mantener siempre rutas relativas y sin credenciales.

## Estado Actual

- **Última actualización:** 2026-11-29 (desde macOS)
- **Rama activa:** `develop` (alineada con `main`)
- **Último hito:** Análisis técnico exhaustivo completado y configuración inicial de portabilidad macOS ↔ Windows (`AGENTS.md`, skill `session-handoff`, `.gitattributes`, `.editorconfig` y permisos `+x` de `gradlew`).

## Completado Recientemente

- Sincronización local de la rama `develop` desde `origin/develop`.
- Auditoría completa de arquitectura, Flyway (`src/main/resources/db/migration/V1__init_schema.sql`), seguridad, proveedores externos y streaming SSE.
- Configuración de portabilidad multiplataforma y memoria persistente de sesiones para Warp + `agy`.

## Pendientes Priorizados (Backlog Técnico)

### P0 — Críticos (Seguridad, Fiabilidad y Consistencia)
1. **Rate limiter y SSE cap seguros:** Corregir fuga de memoria sin expiración en `windows` y lectura insegura de `X-Forwarded-For` en `src/main/java/com/rigozdev/pichanguinha_fc/config/RateLimitFilter.java` y `src/main/java/com/rigozdev/pichanguinha_fc/controller/LiveStreamController.java`.
2. **Timeouts HTTP + pool de scheduler + conexiones BD:**
   - Configurar timeouts de conexión/lectura en `RestClient` (`src/main/java/com/rigozdev/pichanguinha_fc/client/EspnFootballClient.java` y `FootballDataOrgClient.java`).
   - Sacar llamadas HTTP externas fuera de `@Transactional` en `src/main/java/com/rigozdev/pichanguinha_fc/service/SyncService.java` para no retener conexiones HikariCP.
   - Configurar `spring.task.scheduling.pool.size=4` en `src/main/resources/application.properties` para que el polling no bloquee el heartbeat SSE (25s).
3. **Partidos atascados en `IN_PLAY`:** Reconciliar partidos que desaparecen de `fetchLiveMatches()` en `src/main/java/com/rigozdev/pichanguinha_fc/service/AdaptivePollingScheduler.java` y `FootballDataOrgClient.java`.

### P1 — Altos (Rendimiento y Bugs Funcionales)
- Eliminar consultas N+1 de estadísticas y temporadas en `src/main/java/com/rigozdev/pichanguinha_fc/service/QueryService.java`.
- Corregir filtro combinado `status` + `matchday` en `QueryService.java` (actualmente `else if` ignora `matchday`).
- Persistir `SyncLog` de fallos con `Propagation.REQUIRES_NEW` para evitar rollback en `SyncService.java`.
- Evitar doble llamada al scoreboard de ESPN por ciclo en `EspnFootballClient.java`.
- Hacer broadcast SSE asíncrono y cerrar emitters fallidos en `src/main/java/com/rigozdev/pichanguinha_fc/service/LiveStreamService.java`.
- Corregir self-invocation AOP en `SyncService.bootstrapOnStartup()` y agregar soporte o exclusión en `dev` para `CLI` en `SimulatedLiveProvider.java`.

### P2 — Calidad y CI/CD
- Agregar GitHub Actions (`.github/workflows/ci.yml`) ejecutando `./gradlew test`.
- Manejar `HandlerMethodValidationException` y `NoResourceFoundException` en `src/main/java/com/rigozdev/pichanguinha_fc/exception/GlobalExceptionHandler.java`.
- Ampliar tests unitarios/integración para `RateLimitFilter`, `LiveStreamService` y `AdaptivePollingScheduler`.

## Decisiones Técnicas Vigentes

- No sincronizar `~/.gemini/antigravity-cli` vía nube entre macOS y Windows (SQLite WAL + rutas absolutas); toda la continuidad vive en Git (`AGENTS.md` + `docs/HANDOFF.md`).
- Mantener despliegue *single-replica* en Railway por ahora (multi-réplica requerirá ShedLock + Redis Pub/Sub).

## Próximo Paso Exacto al Retomar (en Windows o macOS)

1. Verificar en Windows que `git pull` trae `develop` limpio y que `.\gradlew.bat test` pasa en verde.
2. Comenzar la ronda de **Hardening P0 del Backend** (empezando por timeouts HTTP + sacar fetch de `@Transactional` + `RateLimitFilter` con expiración y proxy confiable).
