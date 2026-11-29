---
name: session-handoff
description: >-
  Use this skill when the user wants to wrap up a work session, save context
  before switching between macOS and Windows, or resume work from a previous
  machine using docs/HANDOFF.md.
---

# Session Handoff (macOS ↔ Windows)

Procedimiento estándar para mantener continuidad completa del trabajo entre computadoras usando Git y `docs/HANDOFF.md`.

## Modo 1: Reanudar sesión en otro equipo

Cuando el usuario pida retomar el trabajo desde el handoff:

1. Leer `docs/HANDOFF.md`.
2. Inspeccionar estado actual del repositorio:
   - `git status -sb`
   - `git log -n 5 --oneline --decorate`
3. Resumir en 3-5 líneas: rama actual, último avance completado y próximo paso inmediato.
4. Preguntar o comenzar directamente con el próximo paso según indique el usuario.

## Modo 2: Cerrar sesión y preparar handoff

Cuando el usuario diga que va a cambiar de equipo o pida preparar/actualizar el handoff:

1. **Inspeccionar cambios actuales:**
   - Ejecutar `git status -sb`, `git branch --show-current` y `git log -n 5 --oneline`.
   - Si hubo cambios de código Java/Gradle, verificar pruebas (`./gradlew test` en macOS/Linux o `.\gradlew.bat test` en Windows) antes de cerrar.
2. **Actualizar `docs/HANDOFF.md`:**
   - Mantener estructura fija:
     - `Última actualización` (fecha ISO y SO de origen).
     - `Estado de Git` (rama actual y último commit base).
     - `Completado recientemente` (lista concisa con rutas relativas).
     - `En progreso / Pendientes priorizados` (P0 / P1 / P2 claros).
     - `Decisiones técnicas vigentes`.
     - `Próximo paso exacto al retomar`.
   - Mantener un máximo de 3 sesiones en el historial reciente para no inflar el archivo.
3. **Validar higiene multiplataforma:**
   - Confirmar que `docs/HANDOFF.md` **no contiene rutas absolutas** (`/Users/`, `C:\Users\`, `file://`) ni secretos/API keys.
   - Confirmar que no haya archivos `.env` sin ignorar en `git status`.
4. **Entregar cierre accionable:**
   - Si los cambios están completos y probados, sugerir `git add`, `git commit` y `git push` sobre la rama actual.
   - Si hay trabajo incompleto que no compila, sugerir moverlo a una rama temporal `wip/<tema>` antes de hacer push para no romper `develop`.
