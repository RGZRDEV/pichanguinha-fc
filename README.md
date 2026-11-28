# Pichanguinha FC — Backend API

Backend en **Java + Spring Boot** encargado de ingerir, almacenar en una base de datos relacional estructurada y exponer resultados y estadísticas de competiciones de fútbol (comenzando por la **Premier League**).

## Stack tecnológico

- **Lenguaje:** Java 25
- **Framework:** Spring Boot 4.2.0
- **Build:** Gradle 9.9.2 (Wrapper incluido)
- **Base de datos (planificada):** PostgreSQL (con migraciones Flyway y entorno local en Docker Compose)

## Arquitectura planificada

Estructura por capas clásica dentro de `com.rigozdev.pichanguinha_fc`:

```text
src/main/java/com/rigozdev/pichanguinha_fc/
├── client/          # Adaptadores e interfaz desacoplada para APIs externas de fútbol
├── config/          # Configuración de Spring, clientes HTTP, OpenAPI, etc.
├── controller/      # Endpoints REST públicos y de sincronización
├── dto/             # Objetos de transferencia (request / response / proveedor)
├── entity/          # Entidades JPA (Competition, Season, Team, Match, Standing, etc.)
├── exception/       # Manejo centralizado de errores
├── repository/      # Repositorios Spring Data JPA
└── service/         # Lógica de negocio y orquestación de ingesta/sincronización
```

## Primeros pasos (Roadmap inicial)

1. **Base de proyecto (este commit):** Scaffold limpio de Spring Boot + Gradle.
2. **Infraestructura y dependencias:** Agregar Spring Web, Spring Data JPA, PostgreSQL, Flyway, Validation, OpenAPI y `docker-compose.yml` para PostgreSQL local.
3. **Modelo de datos relacional:** Diseñar entidades y migración inicial (`V1__init_schema.sql`) para `competitions`, `seasons`, `teams`, `matches`, `match_statistics` y `standings`.
4. **Capa de ingesta desacoplada:** Definir interfaz `FootballDataProvider` (puerto/contrato) + modelos normalizados + proveedor mock/stub para desarrollar sin depender aún de una API externa concreta.
5. **API REST de consulta:** Exponer endpoints de lectura para competiciones, partidos/resultados, tabla de posiciones y estadísticas, junto con endpoint/tarea para disparar sincronizaciones.
6. **Integración con proveedor real:** Implementar el adaptador para la API elegida (ej. `football-data.org` o `API-Football`) con manejo de rate limits y caché/idempotencia.

## Ejecución local

```bash
# Ejecutar tests
./gradlew test

# Levantar la aplicación
./gradlew bootRun
```
