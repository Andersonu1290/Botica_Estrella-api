---

# 💊 Botica Estrella - API REST Backend

Este repositorio contiene la arquitectura backend del **Sistema Integrado de Gestión de Inventarios y Ventas** para la "Botica Estrella". Desarrollado como proyecto central para el 8to ciclo de la carrera de Ingeniería de Sistemas en la Universidad Tecnológica del Perú (UTP).

El sistema ha sido construido bajo una arquitectura en capas, priorizando la mantenibilidad, la escalabilidad y la aplicación de patrones de diseño de software para optimizar las operaciones de una botica moderna.

---

## 🚀 Arquitectura del Sistema

El proyecto sigue una **Arquitectura en Capas (Layered Architecture)**, asegurando la separación de preocupaciones y desacoplando la lógica de negocio de la persistencia de datos.

### Capas Principales:

1. **Controller (`/api/v1/...`):** Capa de exposición que gestiona las peticiones HTTP y la comunicación con el frontend.
2. **Service:** Corazón de la lógica de negocio. Maneja las transacciones (@Transactional) y coordina los flujos de datos.
3. **Repository:** Interfaz de acceso a datos utilizando Spring Data JPA para abstraer las consultas SQL.
4. **Model:** Definición de entidades JPA que mapean el esquema de la base de datos MySQL.

---

## 🏗️ Patrones de Diseño Implementados

Hemos integrado patrones de diseño para resolver problemas comunes de ingeniería de software:

* **Strategy (Pagos):** Permite cambiar dinámicamente entre métodos de pago (Efectivo, Tarjeta, Yape) sin modificar el código del servicio.
* **Factory (Comprobantes):** Encapsula la creación de objetos (Boleta/Factura) eliminando bloques `if/else` innecesarios.
* **Observer (Stock):** Sistema de eventos desacoplado para alertar al personal (Administración/Logística) cuando el inventario alcanza niveles críticos.
* **Adapter (Gateway):** Permite la integración segura con servicios externos (pasarelas de pago) traduciendo sus interfaces a la nuestra.

---

## 📊 Estructura del Proyecto

```text
src/main/java/com/boticaestrella/
├── controlador/     # Endpoints REST (API)
├── servicio/        # Lógica de negocio transaccional
├── repository/      # Interfaces de acceso a datos
├── modelo/          # Entidades JPA (POJOs)
├── patrones/        # Implementación de patrones (Factory, Strategy, etc.)
├── dto/             # Objetos de transferencia de datos (Data Transfer Objects)
└── config/          # Configuración de seguridad y beans

```

---

## 🛠️ Flujo de Trabajo (GitFlow)

Para asegurar la calidad del código, el equipo trabaja bajo reglas estrictas:

1. **Issues:** Toda tarea es gestionada mediante Issues en GitHub.
2. **Ramas:** Se utiliza una rama por cada funcionalidad (`feature/nombre-de-tarea`).
3. **Pull Requests (PR):**
* Cualquier fusión (merge) a la rama `main` **debe ser aprobada** mediante un Pull Request.
* El equipo debe revisar el código antes de aprobar.


4. **Bypass:** El Administrador (Anderson) cuenta con permisos especiales para realizar *bypass* en caso de emergencias críticas, garantizando la continuidad operativa.

---

## 👥 Equipo de Desarrollo

Este proyecto es el resultado del esfuerzo colaborativo de:

* **Anderson B. Urrutia Moreyra** (Design Patterns)
* **Gonzalo Gerardo Correa Arenas**
* **Daniel Ricardo Canchanya Astuñaupa**
* **Joshua Samir Rioja Oroncoy**
* **Cristhian Manual Castro Quiñones**

---

## ⚙️ Requisitos de Instalación

1. **JDK:** Java 21 o superior.
2. **Base de Datos:** MySQL 8.0+.
3. **Configuración:** Configurar `application.properties` con las credenciales de tu base de datos local.
4. **Ejecución:**
```bash
mvn clean install
mvn spring-boot:run

```

## Alertas de tratamientos SmartCare

La aplicación revisa automáticamente las alertas SmartCare cada minuto mientras está activa y vuelve a revisar inmediatamente el tratamiento cuando se guarda una edición de su pauta (después de confirmar la transacción). Procesa tratamientos activos con hasta 3 días de cobertura y sin alerta enviada. El endpoint manual `POST /api/v1/smartcare/cron/enviar-alertas` sigue disponible para pruebas y se autoriza mediante el header `X-Cron-Secret`; configura `SMARTCARE_CRON_SECRET` con un valor aleatorio de al menos 32 caracteres y llama la ruta únicamente por HTTPS. La ruta permite el paso por Spring Security solo para que este secreto sea validado por el controlador.

Los cálculos de fechas y horas de SmartCare usan la zona `America/Lima`, independientemente de la región del servidor. Las horas programadas se guardan como hora local sin zona horaria en MySQL; este cambio no modifica tomas guardadas previamente.

Al eliminar un tratamiento, SmartCare lo archiva para conservar las tomas confirmadas y su consumo histórico. Deja de reservar stock y ya no aparece en la lista, pero las unidades consumidas no regresan al stock libre.

Render Free bloquea las conexiones SMTP salientes. Las alertas usan Gmail API por HTTPS y requieren un proyecto OAuth de uso personal autenticado con la cuenta remitente.

| Variable | Uso | Valor de desarrollo |
| --- | --- | --- |
| `GMAIL_API_CLIENT_ID` | ID del cliente OAuth de Google | Configurar en Google Cloud |
| `GMAIL_API_CLIENT_SECRET` | Secreto del cliente OAuth | Guardar solo en el gestor de secretos |
| `GMAIL_API_REFRESH_TOKEN` | Token de actualización con scope `gmail.send` | Guardar solo en el gestor de secretos |
| `MAIL_FROM` | Remitente autorizado en la cuenta Gmail OAuth | Cuenta remitente |
| `SMARTCARE_CRON_SECRET` | Secreto del endpoint cron | Generar uno aleatorio de 32+ caracteres |

Para configurarlo, crea un proyecto desde el [asistente oficial de Personal mode](https://console.cloud.google.com/auth/overview/personal), habilita [Gmail API](https://developers.google.com/workspace/gmail/api/reference/rest/v1/users.messages/send), crea un cliente OAuth y autoriza únicamente la cuenta remitente con el scope `https://www.googleapis.com/auth/gmail.send`. Personal mode queda limitado a la cuenta Google que creó el proyecto; no uses el modo externo de pruebas, porque sus refresh tokens caducan a los 7 días. Obtén un refresh token de acceso offline; no compartas credenciales ni las guardes en Git. Configura las tres variables OAuth en Render y asegúrate de que `MAIL_FROM` sea la cuenta que autorizó el cliente o un alias verificado.

El proceso devuelve un resumen de enviados, destinatarios sin correo y tratamientos fallidos. Los errores HTTP de Google se registran con su código, sin registrar tokens ni contenido del correo.

En local, configura las credenciales mediante variables de entorno: `DB_PASS`, `GEMINI_API_KEY`, `GMAIL_API_CLIENT_ID`, `GMAIL_API_CLIENT_SECRET`, `GMAIL_API_REFRESH_TOKEN`, `MAIL_FROM`, `SMARTCARE_CRON_SECRET` y `JWT_SECRET`. No guardes credenciales reales en archivos ni en Git. El perfil `prod` está activado por el Dockerfile.



> *"La excelencia en ingeniería no es hacer que funcione, es hacer que sea robusto, escalable y mantenible."*

---

*Documentación generada para Botica Estrella - 2026*
