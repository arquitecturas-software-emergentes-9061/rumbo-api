# Arranque de develop con una base previamente usada por deploy

El despliegue de `develop` en Render falló en `a504301` porque la base ya contenía la repetible
`R__deploy_demo_active_subscriptions.sql`, introducida en `deploy` por `8ee4cfd`. La imagen compiló y
PostgreSQL aceptó la conexión; Flyway abortó al no encontrar ese archivo antes de crear EntityManagerFactory.
No era un error de puerto, Redis ni descarga del mapper.

## Corrección

- El SQL original se conserva **byte por byte** en `src/main/resources/db/deploy-demo/`.
  SHA-256: `74e007a1db559186bbd43b634b07e79e259dfc9157881130b6fdc2f3c397a97d`.
- Un `FlywayConfigurationCustomizer` añade esa ubicación antes de validar únicamente si el historial
  configurado contiene la última entrada SQL exitosa de ese script, o si se habilita una base demo nueva.
- Las bases normales siguen utilizando `classpath:db/migration` y no reciben planes gratuitos.
  Para una **nueva base demo** el ajuste explícito es `DEMO_SUBSCRIPTIONS_ENABLED=true`.
- Las bases que ya ejecutaron el script mantienen su comportamiento demo original: el comentario
  `${flyway:timestamp}` puede hacer que Flyway lo vuelva a ejecutar en otro arranque, como ocurría en `deploy`.
  No altera planes que continúan activos y no duplica las suscripciones por propietario.

No se cambia ninguna migración aplicada, checksum almacenado, validación, registro de Flyway ni dato
de Render. No se necesita `repair`, `clean`, borrar tablas o desactivar `validate-on-migrate`.
La consulta del historial respeta el schema y nombre de tabla configurados.

## Recuperación de Render

1. Integrar el PR de esta corrección en `develop`.
2. En el servicio `rumbo-api-demo`, comprobar que la rama de despliegue es `develop` y desplegar el nuevo commit
   (**Manual Deploy → Deploy latest commit** si el autodespliegue no comienza).
3. En la base demo existente no hace falta activar una variable nueva: su historial habilita la compatibilidad.
4. Comprobar el mensaje `Including the original deploy demo migration (existing Flyway history)`, la validación
   correcta y el arranque de Tomcat. La migración pendiente de Analytics debe aplicarse normalmente.
5. Confirmar `/actuator/health` con estado `UP` y el acceso a la aplicación.

La corrección no cambia la URL del mapper. Si el presentador lo usa mediante túnel, mantener la
configuración y el procedimiento de `docs/LIVE-DEMO-MAPPER.md`.

## Pruebas reproducibles

`DeployDemoMigrationCompatibilityTest` usa PostgreSQL 17 y Redis 7 reales:

- Reproduce el mensaje exacto de migración aplicada no resuelta al cambiar de las ubicaciones de `deploy` a `develop`.
- Comprueba recuperación automática del historial y aplicación de la nueva migración de Analytics, preservando
  el usuario y el ID de su suscripción.
- Arranca la aplicación real con perfiles `postgres,local` y comprueba HTTP 200 / `UP` en `/actuator/health`.
- Comprueba que una base normal no otorga suscripciones demo y que una base demo nueva requiere opt-in explícito.
- Comprueba que un nuevo arranque no duplica las suscripciones ya activas.

```powershell
mvn -Dtest=DeployDemoMigrationCompatibilityTest verify
```

Las pruebas se ejecutan en bases de contenedores aislados; no constituyen una intervención ni una comprobación
del despliegue remoto de Render.

## Migraciones que llegan a develop en orden inverso

El servicio `rumbo-api-demo` despliega `develop`. Cada merge en `develop` se despliega sobre la misma base, así que
el orden de integración de los PR decide el orden en que Render aplica las migraciones, no su versión.

El 02/12/2026 el deploy de `6a07edb` falló con:

```
Validate failed: Detected resolved migration not applied to database: 202612011200.
To allow executing this migration, set -outOfOrder=true.
```

- El PR #93 integró `V202612021200__planning_visitor_visibility.sql` (merge `4a0f609`, 01/12). Su deploy aplicó
  esa versión.
- El PR #90 integró después `V202612011200__planning_map_obstacles.sql` (merge `5cac217`, 02/12), con una versión
  menor. Flyway, por defecto, no aplica una migración pendiente más antigua que la última aplicada.

Las dos son independientes: una crea la tabla nueva `map_obstacles` y la otra agrega una columna a `indoor_sites`.
Aplicarlas en cualquier orden deja el mismo esquema.

### Corrección

- `spring.flyway.out-of-order=true` solo en `application-rumbo-api-demo.properties`. Render aplica la migración
  pendiente más antigua y arranca. El desarrollo local, las pruebas y cualquier otro entorno mantienen el orden
  estricto.
- No se renombra la migración: las bases locales que ya la aplicaron fallarían al validar y tendrían que repararse.
- No se cambia ninguna migración aplicada ni el historial de Render. No se necesita `repair`.
- Como solución inmediata, la misma opción puede definirse en el dashboard con `SPRING_FLYWAY_OUT_OF_ORDER=true`.
  Cuando esta corrección esté integrada, esa variable puede quitarse.
- Una migración aplicada fuera de orden sigue validando con el orden estricto. Si más adelante se quita la propiedad,
  el demo vuelve a arrancar igual; solo dejaría de aceptar un nuevo desorden.

### Al integrar migraciones

Antes de aprobar un PR con migraciones, compara su versión con la más alta que ya está en `develop`. Si es menor,
cámbiala por una versión posterior mientras el PR no esté integrado, porque todavía nadie la aplicó.

### Prueba reproducible

`DemoOutOfOrderMigrationTest` usa PostgreSQL 17 y Redis 7 reales. Crea el historial que tenía Render (todas las
migraciones salvo la 202612011200) y comprueba lo siguiente:

- La aplicación con los perfiles locales no arranca y muestra el mismo mensaje que Render.
- Con el perfil `rumbo-api-demo` arranca, responde `UP` en `/actuator/health` y aplica la 202612011200 después de la
  202612021200.
- El historial resultante valida con el orden estricto.

```powershell
mvn -Dtest=DemoOutOfOrderMigrationTest verify
```
