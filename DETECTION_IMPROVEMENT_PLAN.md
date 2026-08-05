# Plan de Mejora: Detección Avanzada de Documentos en Bajo Contraste

Este documento describe la estrategia y la hoja de ruta para mejorar la precisión del algoritmo de detección de bordes y esquinas de documentos en [DocumentScanner.kt](file:///c:/Users/Francisco%20Farf%C3%A1n/Downloads/document%20camera/app/src/main/java/com/example/docscanner/DocumentScanner.kt).

---

## 🎯 Problema Actual
El algoritmo actual basado en gradientes (`Canny` + `Adaptive Threshold` + `findContours`) tiende a detectar falsos positivos (como teclados, bordes de mesas, cuadros o monitores) cuando estos objetos tienen un contraste más alto que el propio documento o cuando el fondo es similar al papel.

---

## 🛠️ Plan de Implementación por Fases

### Fase 1: Heurísticas y Filtros de Dominio (Descarte de Falsos Positivos)
Implementar reglas geométricas y de posición para rechazar contornos que no cumplan con el perfil de un documento real.

1. **Filtro de Relación de Aspecto (Aspect Ratio):**
   - Calcular la proporción `ancho / alto` del cuadrilátero candidateado.
   - Descartar cuadriláteros con proporciones fuera del rango estándar (ej. `< 0.5` o `> 2.0`).
2. **Filtro de Solidez y Rectangularidad (Solidity & Extent):**
   - Comparar el área del contorno aproximado con el área de su *Bounding Box* orientado (`MinAreaRect`).
   - El ratio debe ser cercano a 1.0 (los documentos son convexos y compactos).
3. **Ponderación por Centralidad:**
   - Calcular la distancia entre el centroide del cuadrilátero candidato y el centro de la imagen.
   - Dar mayor puntuación a los contornos cercanos al centro, descartando bordes lejanos.

---

### Fase 2: Segmentación por Color y Textura (Fondo vs Papel)
Detectar la superficie del documento analizando las propiedades de sus píxeles internos.

1. **Máscara de Color/Brillo (Espacio HSV / LAB):**
   - Convertir a espacio de color HSV/LAB para aislar áreas de alta luminosidad y baja saturación (características del papel blanco/crema).
   - Combinar esta máscara de región mediante operación `AND` con el mapa de bordes.
2. **Análisis de Varianza de Píxeles Interiores:**
   - Medir la varianza de color o textura dentro del polígono candidato.
   - Los objetos complejos (teclados, patrones de madera) tienen alta varianza; los documentos tienen un fondo relativamente uniforme.

---

### Fase 3: Algoritmo Alternativo mediante Transformada de Hough (Hough Lines)
Técnica complementaria para escenas donde los bordes del contorno están interrumpidos o son muy débiles.

1. **Detección de Líneas (`HoughLinesP`):**
   - Extraer los segmentos de línea recta principales del frame.
2. **Agrupación Perpendicular / Paralela:**
   - Filtrar y clasificar las líneas encontradas en dos conjuntos principales (horizontales y verticales).
3. **Cálculo de Intersecciones:**
   - Encontrar las 4 intersecciones formadas por las líneas principales para reconstruir las esquinas, incluso si las esquinas físicas están fuera de foco o tapadas parcialmente.

---

### Fase 4: Estabilización Temporal (Temporal Smoothing & Hysteresis)
Evitar saltos bruscos en la interfaz visual (`DocumentOverlayView`) durante la vista previa en vivo.

1. **Persistencia de Cuadros (Frame Persistence):**
   - Exigir que un candidato sea detectado consistentemente durante $N$ cuadros consecutivos antes de confirmar la detección.
2. **Suavizado de Coordenadas (Moving Average / Kalman Filter):**
   - Aplicar un promedio ponderado a la posición de los 4 puntos entre cuadros contiguos para suavizar el dibujado del recuadro verde.

---

## 📌 Archivos Afectados
- `app/src/main/java/com/example/docscanner/DocumentScanner.kt` (Lógica de detección y filtrado OpenCV)
- `app/src/main/java/com/example/docscanner/DocumentOverlayView.kt` (Dibujado y suavizado del overlay)

---

*Nota: Este plan servirá como guía para futuras sesiones de desarrollo cuando se decida implementar la lógica.*
