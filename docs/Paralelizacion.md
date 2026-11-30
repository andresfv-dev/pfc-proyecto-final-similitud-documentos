# Informe de paralelización

## Qué se paralelizó

Todo el paralelismo usa `parallel` del paquete `common`.

| Función | Tipo de paralelismo | Cómo se reparte |
|---|---|---|
| `huellasPar` | de datos | el corpus se parte en dos mitades y cada una se resume en una tarea |
| `similitudesPar` | de tareas, dividir y vencer | el vector de parejas se parte por la mitad, y otra vez, hasta que quedan menos de `corte` parejas |
| `indiceInvertidoPar` | de datos, con una fusión al final | cada mitad de las huellas se indexa en una tarea; los dos mapas se unen con `fusionar` |

`huellasPar` e `indiceInvertidoPar` crean solo dos mitades, así que no pueden
aprovechar más de dos hilos. `similitudesPar` crea tantas tareas como permita
el corte.

No paralelizamos `fusionar`: recorre las entradas de un mapa y cada paso parte
del mapa que dejó el anterior. En `indiceInvertidoPar` el desplazamiento de las
posiciones sí queda dentro de la tarea de la mitad derecha, para no sumarlo a
la parte secuencial.

## Condiciones de la medición

| Parámetro | Valor |
|---|---|
| Palabras por documento, `t` | 300, 500 y 1000 |
| Vocabulario, `v` | 40 |
| Tamaño de fragmento, `k` | 4 |
| Corte | 128 en las tablas; la curva usa 2, 8, 32 y 128 |
| Núcleos de la máquina | AMD Ryzen 5 5500U: 6 núcleos físicos, 12 hilos |
| Versión de la JVM | OpenJDK 17.0.19 |

Medimos con `org.scalameter`. En cada punto ejecutamos la función tres veces sin
medir, para que la JVM la compile, la medimos cinco veces y reportamos la
**mediana**. Los corpus se generan con `corpusAlAzar(n, t, v)`. La aceleración
es el porcentaje de tiempo que se ahorra, como en las tablas del enunciado:
$`(T_{sec} - T_{par}) / T_{sec} \cdot 100`$.

## Huellas: `huellas` contra `huellasPar`

| Docs `n` | Palabras `t` | Secuencial (ms) | Paralela (ms) | Aceleración (%) |
|---|---|---|---|---|
| 50 | 300 | 6.54 | 3.11 | 52.4 |
| 100 | 300 | 10.67 | 7.02 | 34.2 |
| 200 | 300 | 20.82 | 11.13 | 46.6 |
| 400 | 300 | 44.58 | 22.29 | 50.0 |
| 50 | 500 | 8.97 | 5.57 | 37.9 |
| 100 | 500 | 23.56 | 14.63 | 37.9 |
| 200 | 500 | 39.38 | 19.80 | 49.7 |
| 400 | 500 | 72.11 | 37.85 | 47.5 |
| 50 | 1000 | 19.20 | 10.65 | 44.5 |
| 100 | 1000 | 38.21 | 20.85 | 45.4 |
| 200 | 1000 | 78.51 | 40.79 | 48.0 |
| 400 | 1000 | 160.08 | 79.17 | 50.5 |

La paralela gana en todos los tamaños y se acerca al 50 %, que es el límite con
dos tareas. Los valores que lo pasan por poco (52.4 y 50.5) son variación de la
medición. Cada documento cuesta casi lo mismo, así que las dos mitades quedan
equilibradas.

## Comparación de parejas: `similitudes` contra `similitudesPar`

Con `t = 500` y `corte = 128`.

| Docs `n` | Parejas | Secuencial (ms) | Paralela (ms) | Aceleración (%) |
|---|---|---|---|---|
| 50 | 1225 | 79.05 | 13.98 | 82.3 |
| 100 | 4950 | 306.86 | 48.34 | 84.2 |
| 200 | 19900 | 1290.74 | 193.04 | 85.0 |
| 400 | 79800 | 5321.60 | 764.79 | 85.6 |

Es la etapa que más gana: con 400 documentos es 6.96 veces más rápida. El tiempo
secuencial crece con el número de parejas (entre 62 y 67 µs por pareja), y todas
se pueden comparar por separado.

## Curva del corte

Con `n = 50` (1225 parejas) y `t = 500`. La secuencial tardó 78.18 ms.

| Corte | Paralela (ms) | Aceleración (%) |
|---|---|---|
| 2 | 11.47 | 85.3 |
| 8 | 11.17 | 85.7 |
| 32 | 11.84 | 84.8 |
| 128 | 15.19 | 80.6 |

**El mejor valor en nuestra máquina fue `corte = 8`**, aunque su diferencia con
2 y con 32 es de menos de un punto, parecida a la variación entre mediciones.
Con 128 se pierden 5 puntos: solo salen 16 tareas para 12 hilos, y creemos que
por eso quedan hilos esperando, aunque no lo medimos aparte. Con 2 hay muchas
más tareas y casi no se pierde tiempo: comparar dos huellas cuesta mucho más
que crear una tarea.

## Índice: `indiceInvertido` contra `indiceInvertidoPar`

| Docs `n` | Palabras `t` | Secuencial (ms) | Paralela (ms) | Aceleración (%) |
|---|---|---|---|---|
| 50 | 300 | 26.35 | 27.98 | -6.2 |
| 100 | 300 | 51.59 | 43.91 | 14.9 |
| 200 | 300 | 114.88 | 92.60 | 19.4 |
| 400 | 300 | 267.55 | 199.30 | 25.5 |
| 50 | 500 | 42.74 | 34.43 | 19.4 |
| 100 | 500 | 94.93 | 72.18 | 24.0 |
| 200 | 500 | 183.54 | 156.86 | 14.5 |
| 400 | 500 | 444.30 | 363.64 | 18.2 |
| 50 | 1000 | 97.38 | 72.44 | 25.6 |
| 100 | 1000 | 179.60 | 158.00 | 12.0 |
| 200 | 1000 | 443.34 | 373.35 | 15.8 |
| 400 | 1000 | 915.99 | 808.30 | 11.8 |

La ganancia es mucho menor que en las otras dos etapas, entre 12 % y 26 %, y no
crece de forma estable con el tamaño. En el corpus más pequeño (`n = 50`,
`t = 300`) la paralela es más lenta: el desplazamiento y la fusión cuestan más
de lo que ahorra repartir.

## Ley de Amdahl en el índice

La ley de Amdahl dice que, si una fracción $s$ del trabajo es secuencial y el
resto se reparte en $N$ partes, la aceleración máxima es:

```math
S(N) = \frac{1}{s + \dfrac{1 - s}{N}}
```

La fracción secuencial se midió: es el tiempo de `fusionar` sobre
los índices de las dos mitades, dividido por el tiempo de `indiceInvertido`
completo. Aquí $N = 2$, porque solo hay dos tareas. Con `t = 500`:

| Docs `n` | Una mitad (ms) | `fusionar` (ms) | $s$ | Techo $S(2)$ | Medida $`T_{sec}/T_{par}`$ |
|---|---|---|---|---|---|
| 50 | 18.65 | 10.32 | 0.24 | 1.61 | 1.24 |
| 100 | 44.06 | 19.43 | 0.20 | 1.66 | 1.32 |
| 200 | 92.21 | 38.06 | 0.21 | 1.66 | 1.17 |
| 400 | 175.49 | 75.74 | 0.17 | 1.71 | 1.22 |

Lo medido queda por debajo del techo. La fórmula supone que el resto se reparte
sin costo, pero la tarea derecha además reconstruye su mapa para sumar `mitad`
a cada posición, un trabajo que la versión secuencial no hace. Ese costo no lo
medimos por separado.

## En qué tamaños gana el paralelismo

- En `similitudesPar` gana en todos los tamaños medidos, desde 1225 parejas,
  siempre que el corte permita crear suficientes tareas.
- En `huellasPar` gana en todos los tamaños, con el límite de dos tareas.
- En `indiceInvertidoPar` la ganancia es pequeña y desaparece en el corpus de
  50 documentos de 300 palabras.

## Soluciones completas

### Tabla 1: la solución directa contra su versión paralela

`detectarDirecto` contra `detectarDirectoPar`, con `t = 500`, `v = 40`,
`k = 4`, `umbral = 0.3`, `p = 10` y `corte = 128`. Se midió con el programa
`app/src/main/scala/proyecto/Mediciones.scala` (`./gradlew medir --args=1`), con el
mismo método de arriba: tres ejecuciones sin medir, cinco medidas y la mediana.

**Esta tabla se midió en otra máquina** que las anteriores: AMD Ryzen 5 3500U,
4 núcleos físicos y 8 hilos, con OpenJDK 17.0.20.1. Por eso sus tiempos no se
comparan directamente con los de las secciones de arriba; lo que se compara es
la secuencial contra la paralela dentro de la misma tabla.

| Docs `n` | Secuencial (ms) | Paralela (ms) | Aceleración (%) |
|---|---|---|---|
| 50 | 214.20 | 54.41 | 74.6 |
| 100 | 856.34 | 227.74 | 73.4 |
| 200 | 2929.45 | 492.89 | 83.2 |
| 400 | 9876.16 | 1822.61 | 81.5 |

La versión paralela gana en todos los tamaños medidos: con 400 documentos es
5.42 veces más rápida. Con 50 y 100 documentos la aceleración es de 74.6 % y
73.4 %, y con 200 y 400 documentos es de 83.2 % y 81.5 %.

### Tabla 2: los dos algoritmos secuenciales, y cuántas parejas sobreviven

`detectarDirecto` contra `detectarConIndice`, con los mismos parámetros de la
Tabla 1 (`t = 500`, `v = 40`, `k = 4`, `umbral = 0.3` y `p = 10`). Las
parejas totales son $n(n-1)/2$ y las candidatas son el largo de
`parejasCandidatas(indiceInvertido(huellas(corpus, 4)))`. Se midió con
`./gradlew medir --args=2`, con el mismo método: tres ejecuciones sin medir,
cinco medidas y la mediana.

**Esta tabla se midió en la misma máquina que las Tablas 1 y 3**: AMD Ryzen 5
3500U, 4 núcleos físicos y 8 hilos, con OpenJDK 17.0.20.1.

| Docs `n` | Parejas totales | Candidatas | Directo (ms) | Con índice (ms) |
|---|---|---|---|---|
| 50 | 1225 | 105 | 205.47 | 174.72 |
| 100 | 4950 | 436 | 808.67 | 408.37 |
| 200 | 19900 | 1721 | 2816.58 | 898.63 |
| 400 | 79800 | 7232 | 11381.64 | 2552.15 |

Las candidatas son entre el 8.6 % y el 9.1 % de las parejas totales. La
solución con índice es más rápida en todos los tamaños medidos: con 50
documentos es 1.18 veces más rápida y con 400 documentos, 4.46 veces.

### Tabla 3: la solución con índice, secuencial contra paralela

`detectarConIndice` contra `detectarConIndicePar`, con los mismos parámetros
de la Tabla 1 (`t = 500`, `v = 40`, `k = 4`, `umbral = 0.3`, `p = 10` y
`corte = 128`). Se midió con `./gradlew medir --args=3`, con el mismo método:
tres ejecuciones sin medir, cinco medidas y la mediana.

**Esta tabla se midió en la misma máquina que la Tabla 1**: AMD Ryzen 5 3500U,
4 núcleos físicos y 8 hilos, con OpenJDK 17.0.20.1.

| Docs `n` | Con índice (ms) | Con índice paralela (ms) | Aceleración (%) |
|---|---|---|---|
| 50 | 227.09 | 123.89 | 45.4 |
| 100 | 426.50 | 257.81 | 39.6 |
| 200 | 1069.71 | 633.60 | 40.8 |
| 400 | 2533.17 | 1424.44 | 43.8 |

La versión paralela gana en todos los tamaños medidos: con 400 documentos es
1.78 veces más rápida. La aceleración está entre 39.6 % (100 documentos) y
45.4 % (50 documentos).
