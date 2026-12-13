# Rediseño de vinculación sin códigos visibles

## Estado

Diseño técnico únicamente. Este documento no implementa ni activa un nuevo flujo de vinculación.

## Objetivo de experiencia

1. La tablet abre la sección **CUENTA** y muestra si está vinculada o pendiente.
2. El portal autenticado muestra los dispositivos Android pendientes de vinculación.
3. La persona selecciona la tablet y pulsa **VINCULAR DISPOSITIVO**.
4. La tablet recibe y muestra la confirmación.
5. La aplicación no muestra ni solicita al usuario códigos, DEVICE ID o DEVICE KEY.

No se utilizarán códigos QR ni secretos visibles en pantalla.

## Requisito técnico imprescindible

El flujo actual depende de un código temporal de seis cifras: la aplicación lo envía a `sync-playlist` y el portal lo presenta a `pair-device`. Ocultar el código en la interfaz, sin sustituir ese protocolo, no permite completar la vinculación.

El nuevo flujo necesita un mecanismo servidor-servidor seguro para que el portal autenticado pueda reclamar una solicitud pendiente del dispositivo. La identidad Android debe permanecer asociada a la solicitud y el servidor debe validar la sesión del portal y el estado del dispositivo.

## Requisitos de seguridad

- No exponer `device_key`, tokens ni identificadores secretos en la interfaz.
- No confiar en un identificador Android enviado por el navegador como prueba de identidad.
- Las solicitudes pendientes deben expirar y ser de un solo uso.
- La operación debe ser idempotente y comprobar que el dispositivo está habilitado.
- La aplicación solo debe marcarse como vinculada después de recibir confirmación del servidor.
- No almacenar credenciales de portal en la aplicación.
- Registrar eventos de auditoría sin incluir secretos.

## Separación de despliegues

El código de las funciones Supabase está conectado a un despliegue de producción. Hasta que exista un proyecto/entorno de pruebas aislado y se haya verificado su configuración:

- No modificar `supabase/functions/**`.
- No modificar `.github/workflows/deploy-supabase.yml`.
- No ejecutar ni reactivar despliegues.
- No fusionar cambios en `main`.

## Pruebas de aceptación pendientes

- Un dispositivo nuevo aparece como pendiente en el portal autenticado.
- El portal permite seleccionar ese dispositivo y vincularlo sin introducir códigos.
- Un dispositivo no autorizado no puede reclamar solicitudes de otro.
- Una solicitud expirada o ya utilizada se rechaza.
- La tablet muestra confirmación solo tras respuesta válida del servidor.
- La reinstalación conserva el comportamiento de recuperación previsto.
- Ningún secreto aparece en la pantalla, registros ni respuestas públicas.

## Próximo paso

Preparar un entorno Supabase de pruebas separado, con credenciales y funciones propias, y verificar allí el protocolo antes de implementar cambios en la aplicación o en el portal de producción.
