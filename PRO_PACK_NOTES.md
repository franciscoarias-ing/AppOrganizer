# Nexo Apps Labs - Pack experimental

Esta variante usa `applicationId = com.francisco.nexoappslabs.experimental` y nombre visible `Nexo Apps Labs`, por lo que puede instalarse en paralelo a la app original.

## Cambios incluidos

1. Quick Actions V2
   - Tap normal mantiene la acción principal.
   - Presión prolongada abre un menú contextual.
   - Spotify incluye accesos iniciales: abrir, buscar, tus canciones y placeholder para playlists configurables.
   - Wi-Fi, Bluetooth, datos, cámara, linterna, YouTube, ChatGPT, Gemini, Netflix y Disney+ quedan preparados con subacciones.

2. Búsqueda optimizada
   - Nuevo `AppSearchEngine` reutilizable.
   - Normalización de texto: minúsculas, sin acentos y búsqueda por tokens.
   - Debounce de escritura con `DebouncedTextWatcher`.
   - Aplicado en Home, Compact Mode, curva de Uso y editor de favoritos.

3. Pestaña Uso
   - Se conserva la posición del scroll al cambiar el filtro Hoy / 7 días / 30 días.
   - Se evita refrescar si el usuario toca el filtro ya seleccionado.
   - La búsqueda de app para la curva usa el motor común optimizado.

4. Widgets
   - Header rediseñado con contenedor sobrio, icono y badge de cantidad de apps.
   - El header completo abre la categoría en la app.

5. Correcciones de estabilidad
   - `HomeFragment` ahora consume correctamente la categoría inicial solicitada por widget.
   - Se limpian referencias de vista en `HomeFragment.onDestroyView()`.
   - El refresh de apps invalida el índice de búsqueda cuando cambia el inventario.

## Validaciones realizadas en este entorno

- Validación estructural de llaves en archivos Kotlin modificados.
- Validación XML de layouts/drawables agregados o modificados.
- No se pudo compilar con Gradle en el entorno porque no hay acceso a internet para descargar la distribución Gradle 9.4.1.

## Prueba recomendada

1. Abrir la carpeta raíz del proyecto en Android Studio.
2. Esperar Sync Gradle.
3. Ejecutar `app` en emulador o celular.
4. Verificar instalación paralela como `Nexo Apps Labs`.
5. Probar:
   - búsqueda en Home;
   - editor de favoritos;
   - pestaña Uso con cambio de filtro sin salto al inicio;
   - presión prolongada en accesos rápidos;
   - widget de categoría.


## Patch aplicado - Corrección + Categorías V1/V2 + estilo sobrio

Cambios agregados en esta versión:

1. Corrección del bug de Home Search:
   - Se agregó protección `suppressSearchFocus` para evitar que el campo de búsqueda reactive automáticamente el modo búsqueda al volver al Home.
   - La salida de búsqueda ahora limpia foco, teclado y estado de forma controlada.

2. Pestaña Uso:
   - El selector Hoy / 7 días / 30 días ya no reconstruye toda la pantalla.
   - Se actualiza solo el contenedor de resumen/ranking/actividad.
   - Se conserva posición de scroll y se evita recargar curva/header innecesariamente.

3. Categorías Nivel 1:
   - Se implementó edición de orden de categorías mediante drag & drop.
   - El orden se guarda localmente en SharedPreferences.

4. Categorías Nivel 2:
   - Se implementó renombrado visual de categorías.
   - El nombre original se conserva como llave interna para no romper el motor de categorización.
   - Se agregó opción de restablecer orden y nombres.

5. Estilo visual:
   - Se reemplazó la paleta morada/gaming por tonos azul petróleo, slate, gris y acentos suaves.
   - Se agregó iconografía de categorías más sobria mediante `CategoryVisuals`.
   - Se suavizaron botones rápidos, tarjetas, bordes, widgets y fondos principales.

Archivos nuevos principales:
- CategoryCustomizationManager.kt
- CategoryEditBottomSheet.kt
- CategoryVisuals.kt

Archivos modificados principales:
- HomeFragment.kt
- UsageFragment.kt
- ExpandableCategoryController.kt
- UiConstants.kt
- QuickActionsBar.kt
- AppSearchEngine.kt
- recursos drawable/values

## FIX2 - Antighosting de pestañas

Se corrigió el problema donde Home podía quedar visualmente marcado como fondo al scrollear o al cambiar a Uso.

Cambios:
- MainActivity ahora usa fondo opaco en root y fragmentContainer.
- Se agregó una capa opaca antighosting sobre el wallpaper decorativo para evitar residuos visuales de SurfaceView/overdraw durante transiciones.
- HomeFragment y UsageFragment ahora pintan fondo propio opaco.
- Cambio de pestañas con transacción inmediata (`commitNowAllowingStateLoss`) y sin reordering para evitar un frame intermedio con fragmentos superpuestos.

## Pack Categorías Pro V1 - agregado

Cambios implementados sobre FIX2 AntiGhost:

- Se reemplazó la sección de categorías del Home por un controlador dedicado con RecyclerView + GridLayoutManager.
- Reordenamiento directo desde Home: mantener presionada una categoría y arrastrarla dentro de la grilla.
- Modo edición integrado: botón Editar/Listo, botón Restablecer, botones de eliminación por categoría.
- Eliminación de categorías:
  - Categorías automáticas se ocultan.
  - Categorías personalizadas se eliminan.
  - En modo edición también aparece una zona inferior de papelera para soltar y eliminar.
- Renombrado: en modo edición, tocar una categoría permite editar el nombre visual.
- Creación de categorías personalizadas: botón Crear, nombre de categoría y selector múltiple de apps con búsqueda.
- Iconografía de categorías reemplazada por vectores dedicados y un resolver por nombre/categoría.
- Se mantiene Home con fondo opaco del FIX2 para evitar ghosting.
- Se evita recargar todo el Home para operaciones de categorías siempre que sea posible.

Archivos principales nuevos:
- CategoryProManager.kt
- CategoryIconResolver.kt
- CategoryCreateBottomSheet.kt
- HomeCategorySectionController.kt
- Nuevos vector drawables ic_cat_*.xml


## Categorías Pro V2 + Favoritos ordenables + Iconografía suave

Cambios aplicados:
- Iconografía de categorías ampliada y optimizada con estilo de relleno suave.
- Nuevos iconos vectoriales para juegos, hogar inteligente, herramientas, salud, educación, fotos, seguridad, viajes, productividad, trabajo, archivos y lectura.
- `CategoryIconResolver` actualizado para resolver mejor categorías como Juegos y Hogar inteligente.
- Recuperada una apertura tipo folder inline para categorías: ya no abre bottom sheet al tocar categoría en modo normal.
- La apertura/cierre de categoría usa animación de altura, alpha y desplazamiento.
- En modo edición de categorías se desactiva la expansión y se mantiene drag/drop, renombrado, crear y eliminar.
- Favoritos rápidos ahora soporta edición directa:
  - botón Agregar mantiene el editor existente para añadir favoritos.
  - botón Editar/Listo activa el modo de ordenamiento directo.
  - presión prolongada sobre favorito permite reordenar.
  - círculo `−` elimina favoritos en modo edición.
- Se conservaron fixes previos: antighosting, categorías personalizadas, búsqueda y pestaña Uso.


## Categorías Pro V3 - Direct Drag + folder por fila + header más sobrio

Cambios aplicados:
- Categorías:
  - Se eliminó el modo edición intermedio.
  - Long press sobre una categoría inicia drag directamente.
  - Se quitaron controles visibles `−` y `☰`.
  - La papelera aparece solo mientras se arrastra.
  - Soltar en la grilla reordena; soltar en papelera elimina/oculta.
  - El panel tipo folder ahora se inserta como item del RecyclerView debajo de la fila correcta.
  - Se mantiene tap corto para abrir/cerrar folder.
  - Renombrar categoría queda disponible dentro del panel expandido.
  - Crear y Restablecer quedan en el header de Categorías.

- Favoritos:
  - Se eliminó el modo edición directo.
  - Long press sobre favorito inicia drag directamente.
  - Se quitaron controles visibles `−` y `☰`.
  - La papelera aparece solo durante el arrastre.
  - Soltar en la fila reordena; soltar en papelera quita de favoritos.
  - El botón Agregar mantiene el editor existente para añadir favoritos.

- Header / accesos rápidos:
  - Botones e iconos aumentados aproximadamente 10%.
  - Se agregó acceso rápido a WhatsApp.
  - Se redibujaron iconos vectoriales más reconocibles para WhatsApp, Spotify, YouTube, ChatGPT, Gemini, Netflix y Disney+.
  - Se mantiene estilo sobrio sin logos propietarios incrustados.

- Performance / limpieza:
  - Se eliminó estado visual persistente de edición en categorías y favoritos.
  - La apertura de folder dejó de depender de un panel externo fijo.
  - El panel de categorías se integra al adapter para evitar posiciones incorrectas.
  - Se redujo ruido visual y cambios completos innecesarios de UI durante acciones normales.


## V3 Fix - Drag categorías + contenedor favoritos + performance

Cambios aplicados:
- Categorías:
  - Corregido inicio de drag: ya no se redibuja/cierra el panel antes de llamar a `ItemTouchHelper.startDrag(holder)`.
  - Esto evita invalidar el holder y permite arrastrar categorías correctamente.
  - Se mantiene el folder por fila correcta.
  - Papelera dinámica se conserva solo durante arrastre.

- Favoritos:
  - Recuperado el contenedor/fondo de tarjeta de cada favorito.
  - Se conserva long press + drag directo para reordenar/quitar.

- Performance:
  - `FavoriteEditorAdapter` ahora cachea temporalmente la lista/set de favoritos durante bind para evitar lecturas repetidas de SharedPreferences por cada item.
  - Se invalida el cache cuando cambia el estado de favoritos.
  - Se mantiene sin tocar Uso/búsqueda para evitar regresiones.


## V3 Deep Fix - Drag categorías más natural + favoritos visual pro + performance

Cambios aplicados:
- Categorías:
  - Mejorado `ItemTouchHelper` para drag en grilla:
    - `getMoveThreshold()` reducido para que el cambio de posición responda antes.
    - `chooseDropTarget()` personalizado para elegir el target por cercanía, no solo por el vecino inmediato.
    - `getBoundingBoxMargin()` aumentado para permitir acercarse mejor a la papelera fuera del RecyclerView.
    - `onChildDraw()` detecta la proyección del item mientras se arrastra y resalta la papelera cuando está encima.
  - Se mantiene long press + drag directo.
  - Se mantiene folder por fila correcta.
  - Se mantiene eliminación por papelera, ahora con mejor feedback visual.

- Favoritos:
  - Contenedores de apps redimensionados:
    - tarjeta ligeramente más ancha/alta.
    - padding más balanceado.
    - icono interno +2dp.
    - texto más legible.
  - Se mantiene drag directo y papelera.

- Performance:
  - `CategoryProManager` ahora cachea snapshots de preferencias para evitar parseo JSON repetido en cada render.
  - El snapshot se invalida cuando cambian orden, renombres, ocultas o categorías personalizadas.
  - Se corrigió el orden de lectura/escritura para no reutilizar snapshots obsoletos.
  - Se conserva el cache de favoritos implementado previamente.


## V4 LauncherDrag - Categorías con drag libre por coordenadas

Cambio de enfoque aplicado:
- Se reemplazó el motor de reordenamiento de categorías basado en `ItemTouchHelper` por un drag custom tipo launcher.
- Long press inicia un estado de arrastre propio.
- El item se escala y sigue el movimiento del dedo.
- El destino ya no depende del vecino inmediato:
  - se calcula según las coordenadas globales del dedo.
  - si el dedo baja varias filas, la categoría puede saltar varias posiciones.
  - si el dedo sube, puede saltar hacia posiciones superiores.
- La papelera se detecta por intersección global con la proyección del item arrastrado.
- Se agregó auto-scroll suave al acercarse a los bordes superior/inferior del RecyclerView.
- Se evita reconstruir el adapter al iniciar drag para no invalidar el holder presionado.
- Se conserva folder por fila correcta, crear, restablecer y renombrar.

Notas:
- Favoritos se mantienen con la mejora visual/performance anterior.
- Uso y búsqueda no se tocaron para evitar regresiones.


## V4 Fix - Reordenamiento sin salto inmediato por long press

Corrección aplicada:
- El drag ya no reordena apenas se activa el long press.
- Se agregó umbral real de desplazamiento antes de permitir reordenar:
  - long press solo activa el arrastre visual.
  - el orden cambia recién cuando el dedo se mueve aprox. 34dp o más.
- El destino ya no se calcula por categoría más cercana:
  - ahora se calcula un índice de inserción dentro de la grilla.
  - permite bajar o subir varias posiciones según la coordenada real del dedo.
- Se reemplazó `moveCategoryBeforeOrAfter()` por `moveCategoryToIndex()`.
- Se mantiene papelera, folder por fila, crear/restablecer/renombrar.


## V4 Real Fix - Categorías sin bloqueo de scroll ni reorder inmediato

Corrección profunda aplicada:
- Se eliminó el consumo permanente del touch en las tarjetas de categoría.
- Cuando no se está arrastrando, el touch vuelve a Android/ScrollView normalmente, por eso el scroll no queda bloqueado.
- El long press ahora lo maneja `setOnLongClickListener`, no un handler manual que consumía eventos.
- El drag inicia solo después del long press real.
- El reordenamiento sigue protegido por umbral de desplazamiento: no cambia de lugar solo por mantener presionado.
- Se mantiene cálculo de índice de inserción por coordenadas para permitir mover varias filas.
- Si hay un folder abierto, el primer long press lo cierra para evitar invalidar el holder; el siguiente long press ya inicia drag limpio.
- Se mantiene papelera, folder por fila correcta, favoritos visuales y performance de snapshots.
