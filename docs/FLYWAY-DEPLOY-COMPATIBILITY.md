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
