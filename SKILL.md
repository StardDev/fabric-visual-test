---
name: fabric-visual-test
description: Prueba visual automática de un mod de Fabric (Minecraft) sin pedirle al usuario que abra el juego. Mete una clase temporal en el cliente que crea un mundo, ejecuta comandos, pulsa teclas y saca capturas; luego lanza `gradlew runClient`, junta las capturas en un mosaico y las mira. Úsala cuando haya que comprobar algo que solo se ve dentro del juego (render, animaciones, HUD, modelos, texturas, recursos enviados por el servidor, efectos al correr/apuntar/disparar) o para reproducir un bug visual que el usuario describe o enseña en una captura.
---

# Prueba visual de un mod de Fabric

El juego se maneja solo desde una clase del propio mod. No hace falta ningún programa externo ni que el usuario mire el cliente: tú lanzas el cliente, esperas a que se cierre y lees las capturas (las imágenes se pueden leer con la herramienta de leer archivos).

## Cuándo usarla

- Hay un cambio visual que confirmar: modelo, animación, mano/brazos, HUD, partículas, sonidos con subtítulos, texturas.
- El usuario describe o enseña un bug visual: primero **reprodúcelo** con capturas, luego arréglalo y vuelve a sacar capturas para comprobarlo.
- Hay que ver que algo llega al cliente (resource packs del servidor, sincronización de datos): las capturas y el log lo enseñan.

Para un servidor dedicado con clientes reales, mira "Servidor dedicado y varios clientes". Sin cliente basta `runServer` y leer el log. El servidor dedicado necesita `eula=true` en `run/eula.txt`: **no aceptes la EULA por el usuario**, pregúntale. El servidor integrado del cliente (lo que usa esta skill) no la pide.

## Pasos

### 1. Mira lo que ya hay

Busca en el proyecto clases parecidas (`*VisualCheck*`, `ScreenshotRecorder`, `createIntegratedServerLoader`) y propiedades en `build.gradle` (`loom { runs { client { vmArg ... } } }`). Si ya existe una prueba que hace lo que necesitas, úsala tal cual. Mira también:

- El source set del cliente (`src/client/java` con `splitEnvironmentSourceSets()`, o `src/main/java` si no está separado).
- El inicializador de cliente (`ClientModInitializer` en `fabric.mod.json`, entrada `client`).
- Los mappings (`yarn_mappings` en `gradle.properties`). La plantilla usa nombres de **Yarn 1.21.1**; con otra versión o con Mojmap algunos nombres cambian (compílalo y corrige).
- `run/config/<mod>/`: la configuración que leerá el juego de prueba. Puedes editarla para la prueba (está fuera de git normalmente), pero dile al usuario qué cambiaste.

### 2. Escribe la clase temporal

Copia `templates/VisualCheck.java` al paquete del cliente, cámbiale el nombre (p. ej. `SprintVisualCheck`), el `package` y el guion de la prueba (`script`). La plantilla ya resuelve lo difícil:

- Espera a la pantalla de título sin overlay de carga (si en un `run/` nuevo sale antes la pantalla de accesibilidad de 1.21, la salta) y crea un mundo plano en creativo con nombre único.
- Pone `pauseOnLostFocus = false`: la ventana suele estar sin foco y el juego se pausaría.
- Cada tick fija perspectiva, FOV, yaw y pitch para que las capturas sean comparables.
- Ejecuta comandos en el servidor integrado (`give`, `time set`, comandos del mod...). Se ejecutan en el origen del mundo, no donde está el jugador: para posiciones relativas a él usa `execute at @p run setblock ~ ~ ~3 ...`.
- Pulsa teclas con `KeyBinding.setPressed` (mantener) o `KeyBinding.onKeyPressed` (pulsación suelta, p. ej. recargar con R).
- Cuenta ticks también con una pantalla abierta (solo exige que no haya ninguna en el primer tick), así puedes capturar menús y GUIs del mod. Ábrelos desde el guion con `client.setScreen(...)`, con el comando del mod como jugador (`client.getNetworkHandler().sendChatCommand("...")`, usa los permisos del jugador) o pulsando su tecla con `KeyBinding.onKeyPressed`. Ciérralos con `client.setScreen(null)` antes de las capturas sin menú.
- Saca capturas a `run/screenshots/<prefijo>-<tick>.png` y cierra el juego al final.

El tiempo va en ticks (20 por segundo) contados desde que el jugador está en el mundo. Deja ~40 ticks al principio para que carguen chunks y lleguen los datos del servidor, y limpia el chat (`getChatHud().clear(false)`) antes de las capturas. Saca varias capturas en cada fase (al empezar, durante, justo después y un rato después): los bugs de transición solo se ven así.

### 3. Actívala solo si se pide

En el inicializador de cliente:

```java
if (Boolean.getBoolean("<mod>.miPrueba")) MiPruebaVisualCheck.register();
```

En `build.gradle`, dentro de `loom { runs { client { ... } } }` (créalo si no existe):

```groovy
if (project.hasProperty('miPrueba')) vmArg '-D<mod>.miPrueba=true'
```

Así un `runClient` normal no la ejecuta.

### 4. Lánzala

```
timeout 580 ./gradlew runClient -PmiPrueba > <scratchpad>/run.log 2>&1
```

- Borra antes las capturas viejas por su nombre exacto (o usa un prefijo nuevo). Si la prueba falla al arrancar, las viejas parecen un resultado bueno.
- Se abre una ventana de Minecraft y se cierra sola (30-90 s). Ponle a la herramienta un timeout de 10 minutos; la primera vez Gradle tarda más.
- Si no se cierra, la prueba se quedó esperando (pantalla inesperada, error). Mira el log.
- Si el usuario está usando el PC, avísale antes de lanzarla: abre una ventana.
- Si Gradle no descarga dependencias, mira si hay notas del entorno sobre mirrors de Maven (memoria del usuario, CLAUDE.md). Nunca uses `--refresh-dependencies` sin entender por qué fallan.
- Busca en el log errores y lo que te interese: `grep -i "error\|exception\|<mod>" run.log`. El aviso `Unable to delete file ...latest.log` no importa.

### 5. Mira las capturas

Junta varias en un mosaico para leer una sola imagen:

```
python <ruta de esta skill>/scripts/montage.py run/screenshots "<prefijo>-*.png" <scratchpad>/mosaico.png
```

Lee el mosaico; si algo no se aprecia, lee la captura suelta a tamaño completo. Describe lo que ves comparándolo con lo que debería pasar.

### 6. Si la imagen no basta, mide

Añade logs temporales con un prefijo fácil de buscar, uno de cada N frames para no llenar el log:

```java
if ((DBG++ % 20) == 0) LOGGER.info("DBG stance={} rot={}", ..., ...);
```

Luego `grep -o "DBG.*" run.log | sed 's/\x1b\[[0-9;]*m//g'`. Imprime el estado que sospechas (valores de huesos, flags, estado de la animación) antes y después del momento del bug. Si hay una librería de por medio (GeckoLib, etc.), lee su código fuente del jar `-sources` en `~/.gradle/caches/modules-2/files-2.1/` para entender qué hace con esos valores.

### 7. Arregla, repite y limpia

1. Arregla y vuelve al paso 4 con el mismo guion. Compara capturas antes/después.
2. Quita los logs `DBG` siempre.
3. Quita la clase temporal, su línea en el inicializador y la línea de `build.gradle`, salvo que el usuario quiera quedársela como prueba fija (pregúntale o díselo).
4. Borra las capturas de `run/screenshots` que creaste.
5. Compila (`gradlew build`) para confirmar que todo queda bien.
6. Al usuario: qué reprodujiste, qué viste, qué cambiaste y cómo lo comprobaste. Si cambiaste algo en `run/config`, díselo.

## Servidor dedicado y varios clientes

Lo anterior usa el servidor integrado. Para redes, sincronización, permisos o reconexiones hace falta un servidor dedicado con uno o dos clientes reales. La técnica es dejar los clientes abiertos y mandarles órdenes desde fuera:

1. **Runs temporales** en `loom { runs { ... } }` (quítalos al acabar), uno por proceso y cada cliente con su carpeta y su nombre:

   ```groovy
   dedServer { server(); runDir 'run'; vmArg '-Xmx1300M' }
   guest1 { client(); runDir 'run-guest1'; vmArg '-Xmx1500M'; vmArg '-Dagent=true'; programArgs '--username', 'Uno' }
   guest2 { client(); runDir 'run-guest2'; vmArg '-Xmx1500M'; vmArg '-Dagent=true'; programArgs '--username', 'Dos' }
   ```

   Con `splitEnvironmentSourceSets()` añade `source sourceSets.client` (o `.main` en el servidor). La EULA del servidor la acepta el usuario, no tú. Usa `server-ip=127.0.0.1`, `online-mode=false` y un puerto libre.
2. **Agente por archivo** (`templates/ClientAgent.java`): en cada tick lee `run-guestN/cmd.txt` y ejecuta una orden por línea (`join <puerto>`, `waitworld`, `cmd ...`, `shot ...`, `look`, `click`, `mouse <x> <y>` (clic en la pantalla abierta, en coordenadas de GUI), `size`, `cut`, `quit`, `stop`...). Escribe primero `cmd.tmp` y renómbralo, para que no lo lea a medias. Termina cada tanda con `done <número>` y espera ese número en el log: así sabes que acabó, sin `sleep` a ojo. Borra `cmd.txt` antes de arrancar.
3. **Consola del servidor** con `scripts/rcon.py` (`enable-rcon=true`): comandos como administrador y lectura de datos (`data get entity ...`) para comprobar el resultado sin capturas.
4. **Lanza cada proceso separado** (`nohup ... &` con su log) y comprueba con `jps -lv` que no quedan procesos viejos antes de repetir. Si uno no responde, `jstack <pid>` dice si es bloqueo, bucle o espera.

### Qué probar siempre con red

- **Barrido de cortes**: cierra el socket de golpe (orden `cut <ticks>`) en muchos momentos distintos de la entrada (0, 1, 2, 5, 10, 20... 150 ticks) y vuelve a entrar después de cada uno. Los fallos de limpieza y las pantallas colgadas solo salen así.
- Expulsión, servidor matado, salir por el menú, entrar a un mundo de un jugador después, y entrar sin los recursos opcionales.
- Dos clientes a la vez: lo que hace uno tiene que verse en la captura del otro.
- **Los JAR finales**, no solo el código de desarrollo: cópialos a `run*/mods` y entra. Hay fallos (mixins, versión mínima del loader, rutas relativas) que ningún build ni GameTest enseña.

### Teclas reales

`KeyBinding.onKeyPressed` se salta el teclado: no sirve para probar combinaciones (F3 + algo) ni mods que leen el teclado directamente. En Windows, `scripts/postkey.ps1 <hwnd> <vk:scan:down|up|tap> ...` manda mensajes de teclado a la ventana del juego sin darle el foco, así que no molesta al usuario ni escribe en otra ventana. El `hwnd` lo da la orden `hwnd` del agente. Ejemplo, F3 + B: `postkey.ps1 $hwnd 72:3D:down 42:30:tap 72:3D:up`.

## Memoria

Cada Gradle, cliente y servidor es un proceso Java. En un PC con poca memoria el sistema (o el propio agente) los mata a medias, y eso no es un fallo del mod.

- Mira la memoria libre antes de empezar: un cliente con su Gradle necesita unos 3 GB. Si no hay, dilo y espera; no repitas en bucle.
- Compila primero y lanza el juego después, nunca a la vez. De uno en uno: `--max-workers=1 --priority=low`.
- El demonio de Gradle sigue ocupando memoria al terminar, y cada proyecto con otros `org.gradle.jvmargs` abre uno nuevo. Ciérralo con `gradlew --stop` (para todos los demonios de esa versión de Gradle: si el usuario compila desde su IDE, pregúntale).
- Pon `-Xmx` a cada cliente y servidor de prueba.
- Si te paran la tarea, di qué llegó a terminar y qué no. No des por bueno lo que no se ejecutó.
- En muchos mods, escribe una línea de resultado por mod (`<mod> OK` / `FAIL`) para continuar donde quedó.

## Después de una limpieza o refactor

Que compile no demuestra que funcione: los mixins, los `json` y lo que se busca por nombre solo fallan al ejecutar.

1. `gradlew build` y los GameTests de cada mod tocado.
2. Arranca el cliente una vez con los JAR finales y busca en el log `Mixin apply failed`, `InvalidMixinException`, `ClassNotFoundException` y `NoSuchMethodError`.
3. Abre cada pantalla del mod y compara con una captura hecha **antes** del cambio. Sin captura previa solo puedes decir que no hay errores visibles.
4. Comprueba que los `package` y clases de `*.mixins.json` y los entrypoints de `fabric.mod.json` siguen existiendo.

## Rediseñar una interfaz

1. Con una captura de referencia, saca los colores y las medidas con Pillow (recorre una columna y una fila de píxeles) y divide por la escala de GUI. A ojo no queda igual.
2. Captura cada pantalla vacía, con datos y con datos largos. Si los datos dependen de otro jugador, rellena el estado del cliente por reflexión con una orden temporal del agente.
3. Prueba los clics con `mouse`: que se vea bien no demuestra que responda. La ventana puede cambiar de tamaño durante la prueba: pide `size` antes de calcular coordenadas.
4. Si un clic o una tecla no hace nada, mira primero si otra tecla (`keys`) o el estado lo explican.

## Problemas comunes

- **No pasa nada al entrar**: el inicializador no registró la prueba (propiedad mal escrita en `build.gradle` o en el `Boolean.getBoolean`).
- **Se queda en la pantalla de título**: hay un overlay o pantalla distinta (aviso de mods, pantalla de error). Mira el log. En un `run/` nuevo, 1.21 abre antes `AccessibilityOnboardingScreen`; la plantilla la salta (`options.onboardAccessibility = false` y `setScreen(new TitleScreen())`). Si tu clase es antigua, añádelo.
- **El jugador no corre**: hace falta `forwardKey` y `sprintKey` a la vez, y comida > 6 en supervivencia (en creativo no importa).
- **Capturas negras o del menú**: la captura salió antes de entrar; cuenta los ticks solo cuando `client.player != null` y sin overlay, y exige `currentScreen == null` en el primer tick.
- **El chat tapa la imagen**: límpialo antes de capturar.
- **Clase en archivo con otro nombre / mayúsculas**: en Windows `Foo.java` y `foo.java` son el mismo archivo para el sistema, pero no para javac. Si falla con "should be declared in a file named", renómbralo con `git mv` en dos pasos.
- **Un cliente del agente hace cosas raras al arrancar**: quedó un `cmd.txt` de la vez anterior. Bórralo antes.
- **La captura en tercera persona sale dentro de otro jugador**: la cámara va a 4 bloques; aleja a los demás.
