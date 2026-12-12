# Conclusiones

Integrantes:

- Jessica Viviana Viscue, código 2459376-2724
- Juan Sebastian Falla, código 2459599-2724
- Andres Felipe Velasquez, código 2459534-2724

## Qué resultó distinto de lo que esperábamos

Pensábamos que repartir el trabajo entre hilos sería lo que más aceleraría el
programa. Resultó que el índice invertido ayuda casi igual de mucho. Con 400
documentos, el índice hizo la solución 4.46 veces más rápida, y el paralelismo
solo hizo la solución directa 5.42 veces más rápida. Y el índice no necesita
más núcleos: descarta de entrada cerca del 91 % de las parejas, porque no
comparten ningún fragmento.

También esperábamos que, al juntar las dos ideas, las ganancias se
multiplicaran. No pasó. Con 400 documentos, la solución con índice en paralelo
fue solo 1.78 veces más rápida que la solución con índice sin paralelismo.
Aun así, es la más rápida de las cuatro: 1424 ms, contra 1822 ms de la directa
en paralelo. Lo que creemos que pasa es que, cuando el índice ya descartó casi
todas las parejas, comparar deja de ser lo que más tarda. Quedan las huellas,
el índice y la lista de parejas candidatas, y de esas tres solo las huellas y
el índice se reparten, y apenas en dos mitades. No medimos esa parte por
separado, así que es una explicación y no un dato.

## Qué cambiaríamos si empezáramos de nuevo

Repartiríamos en más de dos pedazos las huellas y el índice, para que usen más
hilos, y también `parejasCandidatas`, que hoy corre en un solo hilo. Y mediríamos
todo en la misma máquina desde el principio: algunas tablas se midieron en un
computador y otras en otro, y eso obliga a comparar solo dentro de cada tabla.

## Hasta dónde sirve esta solución

El número de parejas crece con el cuadrado de los documentos. El índice reduce
ese trabajo, pero no lo quita: aun con solo el 9 % de las parejas, al duplicar
los documentos las candidatas se multiplican por cuatro (de 1721 con 200
documentos a 7232 con 400). Además, el índice guarda todos los fragmentos en
memoria. Con corpus mucho más grandes que los que medimos (400 documentos de
500 palabras), la memoria y el número de parejas serían el problema, y habría
que dividir el corpus en bloques o guardar el índice fuera de la memoria.

## Qué quedó sin resolver

- No medimos cómo cambia la fracción de parejas candidatas al variar `v` y `k`;
  solo trabajamos con `v = 40` y `k = 4`.
- No calculamos el techo de Amdahl de las soluciones completas, solo el del
  índice.
- Los tiempos de cada tabla no se pueden comparar entre máquinas distintas.
