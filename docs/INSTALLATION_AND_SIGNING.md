# Firma e instalación de BrowLab

## Identidad de la compilación actual

- Variante de pruebas: `debug`
- applicationId: `com.browlab.app.debug`
- versionCode: `3`
- versionName: `0.3.0-debug`

La aplicación debug tiene el sufijo `.debug`; una versión release con applicationId `com.browlab.app` sería otra identidad de paquete y puede coexistir. Dos APK con el mismo applicationId solo pueden actualizarse entre sí cuando Android acepta la misma firma y el versionCode no retrocede.

## Por qué puede aparecer «conflicto con el paquete»

El workflow de GitHub Actions construye cada APK en un runner nuevo. Si no se configura una clave persistente, Gradle puede generar/usar una clave debug temporal distinta en cada runner. Una APK nueva con el mismo applicationId pero una firma diferente no puede instalarse encima de la anterior.

La compilación registra ahora si se usó firma persistente o temporal, comprueba que el APK esté firmado y adjunta `BrowLab-build-info.txt` al artefacto.

## Configurar una firma persistente (una sola vez)

No guardar un archivo JKS ni contraseñas en el repositorio. Crear una clave privada propia y guardar sus valores únicamente como GitHub Actions repository secrets.

1. En Termux instala Java si no está disponible:

   ```sh
   pkg install openjdk-17
   ```

2. Genera una clave. Keytool solicitará las contraseñas; usa una contraseña fuerte y conserva ambas de forma segura:

   ```sh
   keytool -genkeypair -v \
     -keystore browlab-debug.jks \
     -storetype JKS \
     -alias browlab-debug \
     -keyalg RSA -keysize 2048 -validity 10000 \
     -dname "CN=BrowLab Debug,O=BrowLab,C=MX"
   ```

3. Convierte el almacén a Base64 sin saltos de línea:

   ```sh
   base64 browlab-debug.jks | tr -d '\n' > browlab-debug.jks.base64
   ```

   Copia el contenido de `browlab-debug.jks.base64` sin publicarlo en el repositorio ni en un issue.

4. En GitHub abre **BrowLab → Settings → Secrets and variables → Actions → New repository secret**. Crea exactamente estos cuatro secrets:

   - `BROWLAB_SIGNING_KEYSTORE_BASE64`: contenido Base64 del archivo.
   - `BROWLAB_SIGNING_STORE_PASSWORD`: contraseña del almacén.
   - `BROWLAB_SIGNING_KEY_ALIAS`: `browlab-debug`.
   - `BROWLAB_SIGNING_KEY_PASSWORD`: contraseña de la clave.

5. Ejecuta el workflow de Android otra vez. En `BrowLab-build-info.txt` debe aparecer `signing_mode=stable` y la huella SHA-256 del certificado. En ejecuciones siguientes, esa huella debe permanecer idéntica.

## Primera instalación con la nueva clave

La APK debug que ya esté instalada podría haber sido firmada con la clave temporal de una ejecución anterior. No se puede convertir esa firma anterior en la nueva. La primera APK con la nueva clave estable puede requerir desinstalar la anterior una sola vez; después las actualizaciones firmadas con la misma clave deberían instalarse sobre ella.

**Aviso:** desinstalar borra los datos privados de la aplicación. La versión actual no tiene todavía una función de exportación/importación completa del perfil, por lo que no desinstales si contiene datos que necesites conservar.

Si todavía no has configurado los cuatro secrets, el workflow seguirá construyendo con la firma debug temporal y emitirá una advertencia: esa APK sirve para una instalación de prueba limpia, pero no garantiza actualizaciones futuras sin conflicto.
