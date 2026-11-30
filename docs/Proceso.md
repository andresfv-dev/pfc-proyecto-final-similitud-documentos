# Informe de proceso

Este informe muestra cómo se ejecutan las funciones de las soluciones
secuencial y paralela,
llamado por llamado e iteración por iteración, y en qué operaciones la
traduce el compilador.

## Cómo traduce el compilador nuestro código

En `normalizar`, `huella` y `huellas` usamos llamados a `map`, `filter`,
`split`, `toSet` y `toVector`. Aquí se explica qué hace el compilador con esos
llamados.

Para no suponerlo, compilamos `Similitud.scala` con el compilador de Scala
2.13.11 (el del proyecto) pidiéndole que muestre el código después de dos de
sus fases:

```bash
scalac -Xprint:typer      Similitud.scala   # después de revisar los tipos
scalac -Xprint:delambdafy Similitud.scala   # después de convertir las lambdas
```

En esas dos fases el compilador hace tres cosas sobre nuestro código:

1. Inserta conversiones implícitas. `String` y `Array` son clases de Java y
   no tienen métodos como `map` o `filter`. El compilador envuelve el valor en
   una clase de Scala que sí los tiene, usando conversiones definidas en
   `scala.Predef`:
   - `augmentString(s)` convierte un `String` en `StringOps`.
   - `refArrayOps(a)` convierte un `Array` en `ArrayOps`.
   - `wrapRefArray(a)` convierte un `Array` en una colección de Scala.
   - `charWrapper(c)` convierte un `Char` en `RichChar`.

   `Vector` y `Set` ya son colecciones de Scala, así que sobre ellos el llamado
   queda directo, sin conversión.
2. Convierte esos métodos en métodos estáticos de extensión. Por ejemplo,
   `augmentString(s).map(f)` termina como `StringOps.map$extension(s, f)`: no
   se crea ningún objeto `StringOps` en tiempo de ejecución.
3. Convierte cada lambda en un método. Cada función anónima `x => ...` pasa
   a ser un método estático con un nombre como `$anonfun$normalizar$1`, y en
   el punto donde estaba la lambda queda un objeto función que apunta a ese
   método. Si la lambda usa una variable de afuera (como `k` en `huellas`),
   esa variable se le pasa como parámetro extra al método.

---

## Punto 1: `normalizar`

```scala
def normalizar(texto: String): Vector[String] = {
  val minuscula  = texto.toLowerCase
  val conEspacio = minuscula.map(char => if (char.isLetterOrDigit) char else ' ')
  val divide     = conEspacio.split(' ')
  val filtra     = divide.filter(letras => letras.nonEmpty)
  filtra.toVector
}
```

`normalizar` no es recursiva: es una cadena de transformaciones, cada una
aplicada sobre el resultado de la anterior.

#### Paso a paso con `normalizar("¡Expecto Patronum!")`

| Paso | Operación | Valor |
|---|---|---|
| 1 | `texto.toLowerCase` | `"¡expecto patronum!"` |
| 2 | `map` carácter a carácter | `" expecto patronum "` |
| 3 | `split(' ')` | `Array("", "expecto", "patronum")` |
| 4 | `filter(_.nonEmpty)` | `Array("expecto", "patronum")` |
| 5 | `toVector` | `Vector("expecto", "patronum")` |

En el paso 3, el espacio del comienzo (el que dejó `¡`) produce una cadena
vacía `""` al principio del arreglo; el filtro del paso 4 la elimina. El espacio
final (el que dejó `!`) no produce cadena vacía porque `split` descarta las
vacías del final.

#### Cómo lo traduce el compilador

Después de la fase `typer`, el cuerpo de `normalizar` queda así (salida real
del compilador):

```scala
val minuscula: String = texto.toLowerCase();
val conEspacio: String = scala.Predef.augmentString(minuscula).map(((char: Char) =>
  if (scala.Predef.charWrapper(char).isLetterOrDigit) char else ' '));
val divide: Array[String] = scala.Predef.augmentString(conEspacio).split(' ');
val filtra: Array[String] = scala.Predef.refArrayOps[String](divide).filter(((letras: String) =>
  scala.Predef.augmentString(letras).nonEmpty));
scala.Predef.wrapRefArray[String](filtra).toVector
```

Y después de la fase `delambdafy`:

```scala
val minuscula: String = texto.toLowerCase();
val conEspacio: String = StringOps.map$extension(augmentString(minuscula), $anonfun$normalizar$1);
val divide: Array[String] = StringOps.split$extension(augmentString(conEspacio), ' ');
val filtra: Array[String] = ArrayOps.filter$extension(refArrayOps(divide), $anonfun$normalizar$2);
...

def $anonfun$normalizar$1(char: Char): Char =
  if (RichChar.isLetterOrDigit$extension(charWrapper(char))) char else ' ';
def $anonfun$normalizar$2(letras: String): Boolean =
  StringOps.nonEmpty$extension(augmentString(letras));
```

Línea por línea:

| Paso | Lo que escribimos | Lo que genera el compilador |
|---|---|---|
| 1 | `texto.toLowerCase` | `texto.toLowerCase()`: método de `java.lang.String`, sin conversión. |
| 2 | `minuscula.map(char => ...)` | `StringOps.map$extension(augmentString(minuscula), f)`. La lambda pasa a ser el método `$anonfun$normalizar$1(char: Char): Char`. Como la función devuelve `Char`, se usa la versión de `map` que devuelve `String`. |
| 2 | `char.isLetterOrDigit` | `RichChar.isLetterOrDigit$extension(charWrapper(char))`. |
| 3 | `conEspacio.split(' ')` | `StringOps.split$extension(augmentString(conEspacio), ' ')`, que devuelve `Array[String]`. |
| 4 | `divide.filter(letras => ...)` | `ArrayOps.filter$extension(refArrayOps(divide), f)`. La lambda pasa a ser el método `$anonfun$normalizar$2(letras: String): Boolean`. |
| 4 | `letras.nonEmpty` | `StringOps.nonEmpty$extension(augmentString(letras))`. |
| 5 | `filtra.toVector` | `wrapRefArray(filtra).toVector`: el arreglo se envuelve como colección de Scala y de ahí se copia a un `Vector`. |

#### Iteración por iteración

Paso 1: `toLowerCase`.Un solo llamado sobre todo el texto:

```scala
"¡Expecto Patronum!".toLowerCase   // "¡expecto patronum!"
```

Paso 2: `StringOps.map$extension` sobre `"¡expecto patronum!"`. El `map`
recorre los 18 caracteres uno por uno; en cada iteración llama a
`$anonfun$normalizar$1(char)` y agrega lo que devuelve al `String` que está
construyendo.

| Iteración | `char` | `char.isLetterOrDigit` | `$anonfun$normalizar$1(char)` | Resultado acumulado |
|---|---|---|---|---|
| 1 | `'¡'` | `false` | `' '` | `" "` |
| 2 | `'e'` | `true` | `'e'` | `" e"` |
| 3 | `'x'` | `true` | `'x'` | `" ex"` |
| 4 | `'p'` | `true` | `'p'` | `" exp"` |
| 5 | `'e'` | `true` | `'e'` | `" expe"` |
| 6 | `'c'` | `true` | `'c'` | `" expec"` |
| 7 | `'t'` | `true` | `'t'` | `" expect"` |
| 8 | `'o'` | `true` | `'o'` | `" expecto"` |
| 9 | `' '` | `false` | `' '` | `" expecto "` |
| 10 | `'p'` | `true` | `'p'` | `" expecto p"` |
| 11 | `'a'` | `true` | `'a'` | `" expecto pa"` |
| 12 | `'t'` | `true` | `'t'` | `" expecto pat"` |
| 13 | `'r'` | `true` | `'r'` | `" expecto patr"` |
| 14 | `'o'` | `true` | `'o'` | `" expecto patro"` |
| 15 | `'n'` | `true` | `'n'` | `" expecto patron"` |
| 16 | `'u'` | `true` | `'u'` | `" expecto patronu"` |
| 17 | `'m'` | `true` | `'m'` | `" expecto patronum"` |
| 18 | `'!'` | `false` | `' '` | `" expecto patronum "` |

Las iteraciones 1 y 18 son las que cambian algo: los signos de exclamación `¡`
y `!` se vuelven espacios. La iteración 9 también da `false`, pero el carácter
ya era un espacio.

Paso 3: `StringOps.split$extension`. Un solo llamado. Corta el texto en
cada espacio:

```scala
" expecto patronum ".split(' ')   // Array("", "expecto", "patronum")
```

Paso 4: `ArrayOps.filter$extension` sobre
`Array("", "expecto", "patronum")`. El `filter` recorre los 3 trozos; en cada
iteración llama a `$anonfun$normalizar$2(letras)` y, si devuelve `true`,
agrega el trozo al arreglo nuevo que está construyendo.

| Iteración | `letras` | `$anonfun$normalizar$2(letras)` | ¿Lo conserva el `filter`? | Resultado acumulado |
|---|---|---|---|---|
| 1 | `""` | `false` | no | `Array()` |
| 2 | `"expecto"` | `true` | sí | `Array("expecto")` |
| 3 | `"patronum"` | `true` | sí | `Array("expecto", "patronum")` |

Paso 5: `wrapRefArray(...).toVector`. Un solo llamado que copia el arreglo
a un vector:

```scala
Array("expecto", "patronum").toVector   // Vector("expecto", "patronum")
```

```mermaid
flowchart LR
    A["&quot;¡Expecto Patronum!&quot;"] -->|toLowerCase| B["&quot;¡expecto patronum!&quot;"]
    B -->|"StringOps.map"| C["&quot; expecto patronum &quot;"]
    C -->|"StringOps.split(' ')"| D["'' · expecto · patronum"]
    D -->|"ArrayOps.filter"| E["expecto · patronum"]
    E -->|"wrapRefArray.toVector"| F["Vector(expecto, patronum)"]
```

---

## `fragmentos`

```scala
def fragmentos(ts: Vector[String], k: Int): Vector[Fragmento] = {
  if (ts.length < k) Vector()
  else ts.take(k) +: fragmentos(ts.tail, k)
}
```

`fragmentos` es una función con **recursión lineal**: cada llamado hace a lo
sumo un llamado recursivo, con una palabra menos. No es de cola, porque cuando
ese llamado vuelve todavía falta agregar al frente el fragmento `ts.take(k)`.
El caso base es un vector con menos de `k` palabras.

#### Pila de llamados con `fragmentos(Vector("a", "b", "c", "d"), 2)`

`f(abcd)` abrevia `fragmentos(Vector(a, b, c, d), 2)`. Cada marco que espera
guarda el fragmento que va a agregar al frente. La cima de la pila está arriba.

La pila crece (pasos 1 a 4):

```mermaid
flowchart TD
    P1["Paso 1<br/>f(abcd) · guarda [a,b]"]
    P2["Paso 2<br/>f(bcd) · guarda [b,c]<br/>f(abcd) · [a,b]"]
    P3["Paso 3<br/>f(cd) · guarda [c,d]<br/>f(bcd) · [b,c]<br/>f(abcd) · [a,b]"]
    P4["Paso 4<br/>f(d) · caso base<br/>f(cd) · [c,d]<br/>f(bcd) · [b,c]<br/>f(abcd) · [a,b]"]
    P1 --> P2 --> P3 --> P4
```

La pila se recoge (pasos 5 a 8):

```mermaid
flowchart TD
    P5["Paso 5: f(d) devuelve ⟨ ⟩<br/>f(cd) · [c,d]<br/>f(bcd) · [b,c]<br/>f(abcd) · [a,b]"]
    P6["Paso 6: f(cd) devuelve ⟨[c,d]⟩<br/>f(bcd) · [b,c]<br/>f(abcd) · [a,b]"]
    P7["Paso 7: f(bcd) devuelve ⟨[b,c], [c,d]⟩<br/>f(abcd) · [a,b]"]
    P8["Paso 8: f(abcd) devuelve ⟨[a,b], [b,c], [c,d]⟩<br/>pila vacía"]
    P5 --> P6 --> P7 --> P8
```

---

## `huella`

```scala
def huella(d: Documento, k: Int): Huella = {
  val palabras = palabrasDoc(d)
  val frags    = fragmentos(palabras, k)
  frags.toSet
}
```

`huella` no es recursiva: toma las palabras del documento, calcula sus
fragmentos con `fragmentos` y convierte el vector en conjunto. La conversión
`toSet` es la que hace que un fragmento repetido cuente una sola vez.

#### Cómo lo traduce el compilador

Salida de la fase `typer`:

```scala
val palabras: Vector[String] = Similitud.this.palabrasDoc(d);
val frags: Vector[Fragmento] = Similitud.this.fragmentos(palabras, k);
frags.toSet[Fragmento]
```

Aquí el compilador no inserta conversiones ni crea lambdas: los dos primeros
son llamados directos a métodos del objeto `Similitud`, y `toSet` es un método
que `Vector` ya tiene. Lo único que agrega es el parámetro de tipo:
`toSet[Fragmento]`, es decir, el conjunto resultante es un `Set[Vector[String]]`.

#### Paso a paso con `huella(("D", Vector("a", "b", "a", "b")), 2)`

| Paso | Operación | Valor |
|---|---|---|
| 1 | `palabrasDoc(d)` | `Vector(a, b, a, b)` |
| 2 | `fragmentos(palabras, 2)` | `Vector([a,b], [b,a], [a,b])` |
| 3 | `toSet` | `Set([a,b], [b,a])` |

#### Llamado por llamado

```scala
huella(("D", Vector("a", "b", "a", "b")), 2)
  palabrasDoc(("D", Vector("a", "b", "a", "b")))   // Vector(a, b, a, b)
  fragmentos(Vector(a, b, a, b), 2)                // Vector([a,b], [b,a], [a,b])
  Vector([a,b], [b,a], [a,b]).toSet                // Set([a,b], [b,a])
```

`toSet` recorre el vector de fragmentos y va agregando cada uno a un conjunto
que empieza vacío. Si el fragmento ya está, el conjunto no cambia:

| Iteración | Fragmento | ¿Ya estaba? | Conjunto acumulado |
|---|---|---|---|
| — | — | — | `Set()` |
| 1 | `[a,b]` | no | `Set([a,b])` |
| 2 | `[b,a]` | no | `Set([a,b], [b,a])` |
| 3 | `[a,b]` | sí | `Set([a,b], [b,a])` |

El vector del paso 2 tiene $t - k + 1 = 3$ fragmentos, pero `[a,b]` aparece dos
veces (iteraciones 1 y 3), así que la huella queda con 2. Por eso en general

$$|\text{huella}(d, k)| \le t - k + 1.$$

```mermaid
flowchart LR
    A["(D, [a,b,a,b])"] -->|palabrasDoc| B["[a,b,a,b]"]
    B -->|"fragmentos(_, 2)"| C["[a,b] · [b,a] · [a,b]"]
    C -->|toSet| D["{ [a,b], [b,a] }"]
```

## `huellas`

```scala
def huellas(c: Corpus, k: Int): Vector[Huella] =
  c.map(documento => huella(documento, k))
```

`huellas` aplica `huella` a cada documento del corpus y conserva el orden, de
modo que la huella en la posición `i` corresponde al documento `i`. Esa
correspondencia es la que usan después `indiceInvertido` y `similitudes` para
identificar los documentos por su posición.

#### Cómo lo traduce el compilador

Salida de la fase `typer`:

```scala
c.map[Huella](((documento: Documento) => Similitud.this.huella(documento, k)))
```

Salida de la fase `delambdafy`:

```scala
def huellas(c: Vector, k: Int): Vector = c.map($anonfun(k))

def $anonfun$huellas$1(k$1: Int, documento: Tuple2): Set = Similitud.huella(documento, k$1);
```

- `c` es un `Vector`, así que `map` se llama directo, sin conversión implícita.
- El compilador fija el tipo del resultado: `map[Huella]`.
- La lambda `documento => huella(documento, k)` pasa a ser el método
  `$anonfun$huellas$1`. Como la lambda usa `k`, que viene de afuera, el
  compilador se lo pasa como primer parámetro (`k$1`), y en el lugar de la
  lambda queda `$anonfun(k)`: un objeto función que ya trae guardado el valor
  de `k`.

#### Paso a paso con un corpus de dos documentos y `k = 2`

```scala
val c = Vector(("D0", Vector("a", "b", "c")), ("D1", Vector("a", "b", "a", "b")))
huellas(c, 2)
```

| Elemento que recorre el `map` | Lo que devuelve `$anonfun$huellas$1(2, documento)` |
|---|---|
| `("D0", [a,b,c])` | `huella(_, 2) = {[a,b], [b,c]}` |
| `("D1", [a,b,a,b])` | `huella(_, 2) = {[a,b], [b,a]}` |

#### Iteración por iteración

El `map` hace una iteración por documento, y en cada una llama a
`$anonfun$huellas$1(2, documento)`, que a su vez hace un llamado completo a
`huella`:

Iteración 1 — `documento = ("D0", Vector(a, b, c))`:

```scala
$anonfun$huellas$1(2, ("D0", Vector(a, b, c)))
  huella(("D0", Vector(a, b, c)), 2)
    palabrasDoc(("D0", Vector(a, b, c)))   // Vector(a, b, c)
    fragmentos(Vector(a, b, c), 2)         // Vector([a,b], [b,c])
    Vector([a,b], [b,c]).toSet             // Set([a,b], [b,c])
```

Resultado acumulado: `Vector({[a,b], [b,c]})`.

Iteración 2 — `documento = ("D1", Vector(a, b, a, b))`:

```scala
$anonfun$huellas$1(2, ("D1", Vector(a, b, a, b)))
  huella(("D1", Vector(a, b, a, b)), 2)
    palabrasDoc(("D1", Vector(a, b, a, b)))   // Vector(a, b, a, b)
    fragmentos(Vector(a, b, a, b), 2)         // Vector([a,b], [b,a], [a,b])
    Vector([a,b], [b,a], [a,b]).toSet         // Set([a,b], [b,a])
```

Resultado acumulado: `Vector({[a,b], [b,c]}, {[a,b], [b,a]})`.

No quedan documentos, así que el `map` termina.

```mermaid
sequenceDiagram
    participant HS as huellas(c, 2)
    participant L as $anonfun$huellas$1
    participant H as huella
    participant P as palabrasDoc
    participant F as fragmentos

    Note over HS: iteración 1: D0
    HS->>L: (2, D0)
    L->>H: huella(D0, 2)
    H->>P: palabrasDoc(D0)
    P-->>H: [a,b,c]
    H->>F: fragmentos([a,b,c], 2)
    F-->>H: [[a,b],[b,c]]
    H-->>L: toSet = {[a,b],[b,c]}
    L-->>HS: {[a,b],[b,c]}

    Note over HS: iteración 2: D1
    HS->>L: (2, D1)
    L->>H: huella(D1, 2)
    H->>P: palabrasDoc(D1)
    P-->>H: [a,b,a,b]
    H->>F: fragmentos([a,b,a,b], 2)
    F-->>H: [[a,b],[b,a],[a,b]]
    H-->>L: toSet = {[a,b],[b,a]}
    L-->>HS: {[a,b],[b,a]}

    Note over HS: devuelve Vector({[a,b],[b,c]}, {[a,b],[b,a]})
```

Resultado: `Vector({[a,b], [b,c]}, {[a,b], [b,a]})`, una huella por documento y
en el mismo orden del corpus.

---

## Punto 2.6: `jaccard`

```scala
def jaccard(h1: Huella, h2: Huella): Double = {
  val comunes = h1.intersect(h2)
  val unidos = h1.union(h2)
  if (unidos.isEmpty) 0.0
  else comunes.size.toDouble / unidos.size
}
```

#### Paso a paso

Tomemos `h1 = Set(Vector("sol"), Vector("luna"))` y
`h2 = Set(Vector("sol"))`.

| Paso | Operación | Valor |
|---|---|---|
| 1 | `h1.intersect(h2)` | `Set(Vector("sol"))` |
| 2 | `h1.union(h2)` | `Set(Vector("sol"), Vector("luna"))` |
| 3 | `unidos.isEmpty` | `false`, así que se toma el `else` |
| 4 | `comunes.size.toDouble / unidos.size` | `1.0 / 2 = 0.5` |

Si las dos huellas llegan vacías, en el paso 3 se toma la otra rama y el
resultado es `0.0`. Ahí no se hace la división.

#### Cómo lo traduce el compilador

`intersect` y `union` quedan como llamados directos sobre `Set`. No hay
ningún `for` ni funciones anónimas. La división se hace con `Double`,
porque el numerador se convierte con `toDouble`.

---

## Punto 2.7: `parejas`

```scala
def parejas(n: Int): Vector[Pareja] = {
  for {
    primera <- (0 until n).toVector
    segunda <- (primera + 1) until n
  } yield (primera, segunda)
}
```

#### Cómo lo traduce el compilador

El `for` tiene dos recorridos. El de afuera se traduce a `flatMap` y el de
adentro a `map`. Es equivalente a escribirlo así:

```scala
(0 until n).toVector.flatMap { primera =>
  ((primera + 1) until n).map { segunda =>
    (primera, segunda)
  }
}
```

El `map` arma las parejas para una primera posición y el `flatMap` las
junta en un solo vector, sin dejar un vector por cada posición.

#### Paso a paso con `parejas(4)`

| `primera` | Valores de `segunda` | Parejas que se agregan |
|---|---|---|
| `0` | `1`, `2`, `3` | `(0,1)`, `(0,2)`, `(0,3)` |
| `1` | `2`, `3` | `(1,2)`, `(1,3)` |
| `2` | `3` | `(2,3)` |
| `3` | ninguno | ninguna |

Al final queda `Vector((0,1), (0,2), (0,3), (1,2), (1,3), (2,3))`.

---

## Punto 2.8: `similitudes`

```scala
def similitudes(hs: Vector[Huella], ps: Vector[Pareja]): Vector[Medicion] = {
  ps.map { case (primera, segunda) =>
    val similitud = jaccard(hs(primera), hs(segunda))
    (primera, segunda, similitud)
  }
}
```

#### Paso a paso

Tomemos `hs = Vector(Set(Vector("sol")), Set(Vector("sol"), Vector("luna")),
Set(Vector("luna")))` y pidamos `Vector((0,2), (0,1))`.

| Pareja | Llamado | Medición |
|---|---|---|
| `(0,2)` | `jaccard(hs(0), hs(2))` | `(0,2,0.0)` |
| `(0,1)` | `jaccard(hs(0), hs(1))` | `(0,1,0.5)` |

El resultado es `Vector((0,2,0.0), (0,1,0.5))`. La medición de cero se
queda y las parejas salen en el orden en que se pidieron.

#### Cómo lo traduce el compilador

El llamado a `map` va directo sobre el vector `ps`. `case (primera,
segunda)` separa las dos posiciones de cada tupla, y la función que se le
pasa al `map` usa `hs` para buscar las huellas.

---

## Punto 2.9: `indiceInvertido`

```scala
def indiceInvertido(hs: Vector[Huella]): Indice = {
  val conPosicion = hs.zipWithIndex
  val entradas    = conPosicion.flatMap(par => par._1.toVector.map(fragmento => (fragmento, par._2)))
  val agrupado    = entradas.groupBy(entrada => entrada._1)
  agrupado.map(grupo => (grupo._1, grupo._2.map(entrada => entrada._2).toSet))
}
```

`indiceInvertido` no es recursiva: son cuatro transformaciones encadenadas.
Primero se numera cada huella, después se convierte cada huella en parejas
`(fragmento, posición)`, luego se agrupan las parejas por fragmento y por último
se deja, para cada fragmento, el conjunto de posiciones.

#### Paso a paso con tres huellas

Corpus `("a", [x,y,z])`, `("b", [x,y,w])`, `("c", [p,q,r])` con `k = 2`; las
huellas son `H0 = {[x,y], [y,z]}`, `H1 = {[x,y], [y,w]}` y `H2 = {[p,q], [q,r]}`.

| Paso | Operación | Valor |
|---|---|---|
| 1 | `hs.zipWithIndex` | `Vector((H0,0), (H1,1), (H2,2))` |
| 2 | `flatMap` con `(fragmento, posición)` | `Vector(([x,y],0), ([y,z],0), ([x,y],1), ([y,w],1), ([p,q],2), ([q,r],2))` |
| 3 | `groupBy(_._1)` | `[x,y] → Vector(([x,y],0), ([x,y],1))`, `[y,z] → Vector(([y,z],0))`, ... |
| 4 | `map` que deja las posiciones y `toSet` | `[x,y] → {0,1}`, `[y,z] → {0}`, `[y,w] → {1}`, `[p,q] → {2}`, `[q,r] → {2}` |

El orden de las entradas de un `Map` no está definido; por eso las pruebas
comparan el mapa completo o consultan un fragmento, nunca su orden.

#### Cómo lo traduce el compilador

Salida de la fase `typer` (con los tipos ya inferidos, resumida):

```scala
val conPosicion: Vector[(Huella, Int)] = hs.zipWithIndex;
val entradas: Vector[(Fragmento, Int)] =
  conPosicion.flatMap[(Fragmento, Int)](((par: (Huella, Int)) =>
    par._1.toVector.map[(Fragmento, Int)](((fragmento: Fragmento) =>
      scala.Tuple2.apply[Fragmento, Int](fragmento, par._2)))));
val agrupado: Map[Fragmento, Vector[(Fragmento, Int)]] =
  entradas.groupBy[Fragmento](((entrada: (Fragmento, Int)) => entrada._1));
agrupado.map[Fragmento, Set[Int]](((grupo: (Fragmento, Vector[(Fragmento, Int)])) =>
  scala.Tuple2.apply[Fragmento, Set[Int]](grupo._1,
    grupo._2.map[Int](((entrada: (Fragmento, Int)) => entrada._2)).toSet[Int])))
```

Todo se llama directo sobre `Vector` y `Map`, que ya son colecciones de Scala:
no hay conversiones implícitas. Después de `delambdafy` cada lambda es un
método, y la lambda interna de `flatMap` recibe `par` como parámetro extra
porque lo usa desde afuera:

| Lo que escribimos | Método que genera el compilador |
|---|---|
| `par => par._1.toVector.map(...)` | `$anonfun$indiceInvertido$1(par: Tuple2): Vector` |
| `fragmento => (fragmento, par._2)` | `$anonfun$indiceInvertido$2(par$1: Tuple2, fragmento: Vector): Tuple2` |
| `entrada => entrada._1` | `$anonfun$indiceInvertido$3(entrada: Tuple2): Vector` |
| `grupo => (grupo._1, ...)` | `$anonfun$indiceInvertido$4(grupo: Tuple2): Tuple2` |
| `entrada => entrada._2` | `$anonfun$indiceInvertido$5(entrada: Tuple2): Int` |

#### Iteración por iteración

El `flatMap` hace una iteración por huella, y en cada una el `map` interno hace
una iteración por fragmento de esa huella:

| Iteración del `flatMap` | `par` | Parejas que agrega | Acumulado |
|---|---|---|---|
| 1 | `(H0, 0)` | `([x,y],0)`, `([y,z],0)` | 2 parejas |
| 2 | `(H1, 1)` | `([x,y],1)`, `([y,w],1)` | 4 parejas |
| 3 | `(H2, 2)` | `([p,q],2)`, `([q,r],2)` | 6 parejas |

El `groupBy` recorre esas 6 parejas y las deja en 5 grupos, porque `[x,y]`
aparece en dos. El último `map` hace una iteración por grupo: de cada uno toma
las posiciones y `toSet` las vuelve conjunto.

```mermaid
flowchart LR
    A["Vector(H0, H1, H2)"] -->|zipWithIndex| B["(H0,0) (H1,1) (H2,2)"]
    B -->|flatMap| C["([x,y],0) ([y,z],0) ([x,y],1) ..."]
    C -->|"groupBy(_._1)"| D["[x,y] → 2 parejas, otros → 1"]
    D -->|"map + toSet"| E["[x,y] → {0,1}, [y,z] → {0}, ..."]
```

## Punto 2.10: `parejasCandidatas`

```scala
def parejasCandidatas(idx: Indice): Vector[Pareja] = {
  val conjuntos = idx.values.toVector.map(docs => docs.toVector.sorted)
  val todas     = conjuntos.flatMap(docs => docs.combinations(2).map(par => (par(0), par(1))).toVector)
  todas.distinct.sorted
}
```

No es recursiva. Toma los conjuntos de documentos del índice, de cada uno saca
todas las parejas `(i, j)` con `i < j`, quita las repetidas y ordena.

#### Paso a paso con el índice del ejemplo anterior

| Paso | Operación | Valor |
|---|---|---|
| 1 | `idx.values.toVector` | `Vector({0,1}, {0}, {1}, {2}, {2})` (el orden de `values` no está definido) |
| 2 | `map(docs => docs.toVector.sorted)` | `Vector([0,1], [0], [1], [2], [2])` |
| 3 | `flatMap` con `combinations(2)` | `Vector((0,1))` |
| 4 | `distinct` y `sorted` | `Vector((0,1))` |

Solo el fragmento `[x,y]` está en dos documentos, así que solo la pareja
`(0, 1)` es candidata; los documentos `0` y `2`, o `1` y `2`, no comparten nada y
nunca se comparan.

#### Cómo lo traduce el compilador

Salida de la fase `typer`:

```scala
val conjuntos: Vector[Vector[Int]] =
  idx.values.toVector.map[Vector[Int]](((docs: Set[Int]) =>
    docs.toVector.sorted[Int](math.this.Ordering.Int)));
val todas: Vector[(Int, Int)] =
  conjuntos.flatMap[(Int, Int)](((docs: Vector[Int]) =>
    docs.combinations(2).map[(Int, Int)](((par: Vector[Int]) =>
      scala.Tuple2.apply[Int, Int](par.apply(0), par.apply(1)))).toVector));
todas.distinct.sorted[(Int, Int)](math.this.Ordering.Tuple2[Int, Int](
  math.this.Ordering.Int, math.this.Ordering.Int))
```

El compilador agrega por su cuenta el parámetro implícito de `sorted`: el orden
`Ordering.Int` para los números y `Ordering.Tuple2(Int, Int)` para las parejas,
que compara primero `i` y, a igualdad, `j`. Las tres lambdas pasan a ser
`$anonfun$parejasCandidatas$1` (`docs => docs.toVector.sorted`), `$2` (la del
`flatMap`) y `$3` (`par => (par(0), par(1))`).

#### Iteración por iteración

Con el índice `{[a] → {0,1}, [b] → {0,1}, [c] → {2,3}}`:

| Iteración del `flatMap` | `docs` | `combinations(2)` | Acumulado |
|---|---|---|---|
| 1 | `[0,1]` | `(0,1)` | `(0,1)` |
| 2 | `[0,1]` | `(0,1)` | `(0,1) (0,1)` |
| 3 | `[2,3]` | `(2,3)` | `(0,1) (0,1) (2,3)` |

`distinct` quita la segunda `(0,1)` y `sorted` ordena las dos que quedan:
`Vector((0,1), (2,3))`. Una misma pareja puede salir de varios fragmentos, y
por eso el `distinct` es necesario.

```mermaid
flowchart LR
    A["{[a]→{0,1}, [b]→{0,1}, [c]→{2,3}}"] -->|"values.toVector.map(sorted)"| B["[0,1] [0,1] [2,3]"]
    B -->|"flatMap(combinations 2)"| C["(0,1) (0,1) (2,3)"]
    C -->|distinct| D["(0,1) (2,3)"]
    D -->|sorted| E["Vector((0,1), (2,3))"]
```

## Punto 2.11: `ranking`

```scala
def ranking(ss: Vector[Medicion], umbral: Double, p: Int): Vector[Medicion] = {
  val sobreUmbral = ss.filter(medicion => medicion._3 >= umbral)
  val ordenadas   = sobreUmbral.sortBy(medicion => (-medicion._3, medicion._1, medicion._2))
  ordenadas.take(p)
}
```

No es recursiva: filtra las mediciones que alcanzan el umbral, las ordena de
mayor a menor similitud y se queda con las primeras `p`. La clave de orden
`(-similitud, i, j)` hace que los empates se resuelvan por posición, de modo que
el resultado no dependa del orden en que llegaron las mediciones.

#### Paso a paso con `ranking(Vector((1,2,0.5), (0,2,0.5), (0,1,0.9), (0,3,0.1)), 0.3, 2)`

| Paso | Operación | Valor |
|---|---|---|
| 1 | `filter(_._3 >= 0.3)` | `Vector((1,2,0.5), (0,2,0.5), (0,1,0.9))` |
| 2 | `sortBy((-_._3, _._1, _._2))` | `Vector((0,1,0.9), (0,2,0.5), (1,2,0.5))` |
| 3 | `take(2)` | `Vector((0,1,0.9), (0,2,0.5))` |

#### Cómo lo traduce el compilador

Salida de la fase `typer`:

```scala
val sobreUmbral: Vector[Medicion] =
  ss.filter(((medicion: Medicion) => medicion._3.>=(umbral)));
val ordenadas: Vector[Medicion] =
  sobreUmbral.sortBy[(Double, Int, Int)](((medicion: Medicion) =>
    scala.Tuple3.apply[Double, Int, Int](medicion._3.unary_-, medicion._1, medicion._2)))(
      math.this.Ordering.Tuple3[Double, Int, Int](
        math.this.Ordering.DeprecatedDoubleOrdering, math.this.Ordering.Int, math.this.Ordering.Int));
ordenadas.take(p)
```

- `-medicion._3` se vuelve `medicion._3.unary_-`: negar la similitud es lo que
  hace que el orden ascendente de la clave deje primero la mayor similitud.
- El compilador agrega el `Ordering.Tuple3` que compara las tres componentes
  una tras otra.
- La lambda del filtro usa `umbral`, que viene de afuera, así que después de
  `delambdafy` queda como `$anonfun$ranking$1(umbral$1: Double, medicion: Tuple3)`;
  la del `sortBy` no usa nada de afuera: `$anonfun$ranking$2(medicion: Tuple3)`.

#### Iteración por iteración

Paso 1, `filter` sobre 4 mediciones con `umbral = 0.3`:

| Iteración | `medicion` | `_3 >= 0.3` | ¿Se conserva? |
|---|---|---|---|
| 1 | `(1,2,0.5)` | `true` | sí |
| 2 | `(0,2,0.5)` | `true` | sí |
| 3 | `(0,1,0.9)` | `true` | sí |
| 4 | `(0,3,0.1)` | `false` | no |

Paso 2, la clave de cada medición que `sortBy` compara:

| Medición | Clave `(-similitud, i, j)` |
|---|---|
| `(1,2,0.5)` | `(-0.5, 1, 2)` |
| `(0,2,0.5)` | `(-0.5, 0, 2)` |
| `(0,1,0.9)` | `(-0.9, 0, 1)` |

El orden ascendente de las claves es `(-0.9,0,1) < (-0.5,0,2) < (-0.5,1,2)`:
la similitud 0.9 va primero, y las dos de 0.5 se desempatan por `i`.

```mermaid
flowchart LR
    A["4 mediciones"] -->|"filter (_3 >= 0.3)"| B["3 mediciones"]
    B -->|"sortBy (-_3, _1, _2)"| C["(0,1,0.9) (0,2,0.5) (1,2,0.5)"]
    C -->|"take(2)"| D["(0,1,0.9) (0,2,0.5)"]
```

## Punto 2.12: `detectarDirecto` y `detectarConIndice`

```scala
def detectarDirecto(c: Corpus, k: Int, umbral: Double, p: Int): Vector[Medicion] = {
  val hs         = huellas(c, k)
  val todas      = parejas(c.length)
  val mediciones = similitudes(hs, todas)
  ranking(mediciones, umbral, p)
}

def detectarConIndice(c: Corpus, k: Int, umbral: Double, p: Int): Vector[Medicion] = {
  val hs         = huellas(c, k)
  val idx        = indiceInvertido(hs)
  val candidatas = parejasCandidatas(idx)
  val mediciones = similitudes(hs, candidatas)
  ranking(mediciones, umbral, p)
}
```

Ninguna de las dos es recursiva ni crea lambdas: cada una es una cadena de
llamados a las funciones anteriores. Se diferencian en una sola línea: la
directa mide las $n(n-1)/2$ parejas y la del índice mide solo las candidatas.

#### Cómo lo traduce el compilador

Salida de la fase `typer`:

```scala
// detectarDirecto
val hs: Vector[Huella]           = Similitud.this.huellas(c, k);
val todas: Vector[Pareja]        = Similitud.this.parejas(c.length);
val mediciones: Vector[Medicion] = Similitud.this.similitudes(hs, todas);
Similitud.this.ranking(mediciones, umbral, p)

// detectarConIndice
val hs: Vector[Huella]           = Similitud.this.huellas(c, k);
val idx: Indice                  = Similitud.this.indiceInvertido(hs);
val candidatas: Vector[Pareja]   = Similitud.this.parejasCandidatas(idx);
val mediciones: Vector[Medicion] = Similitud.this.similitudes(hs, candidatas);
Similitud.this.ranking(mediciones, umbral, p)
```

Son llamados directos a métodos del objeto `Similitud`: no hay conversiones
implícitas ni lambdas.

#### Llamado por llamado con el corpus `a = [x,y,z]`, `b = [x,y,w]`, `c = [p,q,r]`, `k = 2`, `umbral = 0.3`, `p = 5`

```scala
detectarDirecto(c, 2, 0.3, 5)
  huellas(c, 2)                      // Vector({[x,y],[y,z]}, {[x,y],[y,w]}, {[p,q],[q,r]})
  parejas(3)                         // Vector((0,1), (0,2), (1,2))
  similitudes(hs, todas)             // Vector((0,1,1/3), (0,2,0.0), (1,2,0.0))
  ranking(mediciones, 0.3, 5)        // Vector((0,1,1/3))

detectarConIndice(c, 2, 0.3, 5)
  huellas(c, 2)                      // las mismas tres huellas
  indiceInvertido(hs)                // [x,y] → {0,1}, [y,z] → {0}, ...
  parejasCandidatas(idx)             // Vector((0,1))
  similitudes(hs, candidatas)        // Vector((0,1,1/3))
  ranking(mediciones, 0.3, 5)        // Vector((0,1,1/3))
```

La directa midió 3 parejas y la del índice 1, pero las dos reportan lo mismo.

```mermaid
sequenceDiagram
    participant D as detectarConIndice
    participant H as huellas
    participant I as indiceInvertido
    participant P as parejasCandidatas
    participant S as similitudes
    participant R as ranking

    D->>H: huellas(c, 2)
    H-->>D: 3 huellas
    D->>I: indiceInvertido(hs)
    I-->>D: [x,y]→{0,1}, ...
    D->>P: parejasCandidatas(idx)
    P-->>D: Vector((0,1))
    D->>S: similitudes(hs, candidatas)
    S-->>D: Vector((0,1,1/3))
    D->>R: ranking(mediciones, 0.3, 5)
    R-->>D: Vector((0,1,1/3))
```

---

## Punto 3.1: `huellasPar`

```scala
def huellasPar(c: Corpus, k: Int): Vector[Huella] = {
  val (izquierda, derecha) = c.splitAt(c.length / 2)
  val (hsIzquierda, hsDerecha) =
    parallel(huellas(izquierda, k), huellas(derecha, k))
  hsIzquierda ++ hsDerecha
}
```

`huellasPar` no es recursiva. Pasa como tarea a `parallel` la función
`huellas`, que usa la función de alto orden `map`: cada mitad del corpus se
resume por separado y los resultados se concatenan en el orden del corpus.

---

## Punto 3.2: `similitudesPar`

```scala
def similitudesPar(hs: Vector[Huella], ps: Vector[Pareja],
                   corte: Int): Vector[Medicion] = {
  if (ps.length < corte || ps.length < 2) similitudes(hs, ps)
  else {
    val (izquierda, derecha) = ps.splitAt(ps.length / 2)
    val (msIzquierda, msDerecha) = parallel(
      similitudesPar(hs, izquierda, corte),
      similitudesPar(hs, derecha, corte))
    msIzquierda ++ msDerecha
  }
}
```

`similitudesPar` es una **recursión de árbol** con dividir y vencer: cada
llamado que no es caso base hace dos. No es de cola, porque al volver falta
concatenar. El caso base usa `similitudes`, que aplica `map` a las parejas. La
condición `ps.length < 2` evita que con `corte = 1` una sola pareja se siga
partiendo sin terminar.

#### Pila de llamados en cada paso

Ejemplo: `hs = <{[sol]}, {[sol],[luna]}, {[luna]}>`,
`ps = <(0,1), (0,2), (1,2)>` y `corte = 2`. Los llamados son:

- `S0`: las tres parejas. Se divide.
- `S1`: `(0,1)`. Caso base.
- `S2`: `(0,2)` y `(1,2)`. Se divide.
- `S3`: `(0,2)`. Caso base.
- `S4`: `(1,2)`. Caso base.

`parallel(a, b)` crea una tarea con `b` y evalúa `a` en el hilo actual, así que
cada tarea tiene su propia pila. El momento en que se ejecuta cada tarea lo
decide el `ForkJoinPool`; este es un orden posible. En cada pila, el último
llamado escrito es la cima.

Pasos 1 a 5, las pilas crecen:

```mermaid
flowchart TD
    P1["Paso 1<br/>hilo inicial: S0"]
    P2["Paso 2<br/>hilo inicial: S0, S1<br/>T1: pendiente"]
    P3["Paso 3: S1 devuelve ⟨(0,1,0.5)⟩<br/>hilo inicial: S0<br/>T1: pendiente"]
    P4["Paso 4<br/>hilo inicial: S0<br/>T1: S2"]
    P5["Paso 5<br/>hilo inicial: S0<br/>T1: S2, S3<br/>T2: pendiente"]
    P1 --> P2 --> P3 --> P4 --> P5
```

Pasos 6 a 10, las pilas se recogen:

```mermaid
flowchart TD
    P6["Paso 6: S3 devuelve ⟨(0,2,0.0)⟩<br/>hilo inicial: S0<br/>T1: S2<br/>T2: pendiente"]
    P7["Paso 7<br/>hilo inicial: S0<br/>T1: S2<br/>T2: S4"]
    P8["Paso 8: S4 devuelve ⟨(1,2,0.5)⟩<br/>hilo inicial: S0<br/>T1: S2<br/>T2: vacía"]
    P9["Paso 9: S2 concatena y devuelve ⟨(0,2,0.0), (1,2,0.5)⟩<br/>hilo inicial: S0<br/>T1: vacía"]
    P10["Paso 10: S0 concatena y devuelve ⟨(0,1,0.5), (0,2,0.0), (1,2,0.5)⟩<br/>hilo inicial: vacía"]
    P6 --> P7 --> P8 --> P9 --> P10
```

Cada llamado parte el vector por la mitad, así que la profundidad de la pila
crece como $\log_2 |ps|$.

---

## Punto 3.3: `fusionar` e `indiceInvertidoPar`

```scala
def fusionar(i1: Indice, i2: Indice): Indice = {
  i2.foldLeft(i1) { case (acumulado, (fragmento, documentos)) =>
    val anteriores = acumulado.getOrElse(fragmento, Set.empty[Int])
    acumulado.updated(fragmento, anteriores ++ documentos)
  }
}

def indiceInvertidoPar(hs: Vector[Huella]): Indice = {
  val mitad = hs.length / 2
  val (izquierda, derecha) = hs.splitAt(mitad)
  val (idxIzquierda, idxDerecha) = parallel(
    indiceInvertido(izquierda),
    indiceInvertido(derecha).map { case (fragmento, documentos) =>
      (fragmento, documentos.map(posicion => posicion + mitad))
    })
  fusionar(idxIzquierda, idxDerecha)
}
```

Ninguna de las dos es recursiva. `fusionar` usa la función de alto orden
`foldLeft`: parte de `i1` y le agrega una por una las entradas de `i2`, creando
un mapa nuevo en cada paso. `indiceInvertidoPar` indexa cada mitad en una rama
de `parallel`, y en la derecha usa `map` para sumar `mitad` a cada posición,
porque esa mitad se indexa desde cero.

---

## Punto 3.4: `detectarDirectoPar`

```scala
def detectarDirectoPar(c: Corpus, k: Int, umbral: Double, p: Int,
                       corte: Int): Vector[Medicion] = {
  val hs = huellasPar(c, k)
  val todas = parejas(c.length)
  val mediciones = similitudesPar(hs, todas, corte)
  ranking(mediciones, umbral, p)
}
```

`detectarDirectoPar` no es recursiva ni crea lambdas: es la misma cadena de
`val` de `detectarDirecto`, cambiando `huellas` por `huellasPar` y
`similitudes` por `similitudesPar`. `parejas` y `ranking` no tienen versión
paralela y se llaman igual. El paralelismo queda dentro de las dos etapas
paralelas: `huellasPar` reparte el corpus en dos tareas, y `similitudesPar`
hace la recursión de árbol sobre las parejas, que es donde está el
grueso del trabajo. El parámetro `corte` solo llega a `similitudesPar`.

#### Paso a paso con el corpus `a = [x,y,z]`, `b = [x,y,w]`, `c = [p,q,r]`, `k = 2`, `umbral = 0.3`, `p = 5`, `corte = 2`

| Paso | Operación | Valor |
|---|---|---|
| 1 | `huellasPar(c, 2)` | `Vector({[x,y],[y,z]}, {[x,y],[y,w]}, {[p,q],[q,r]})` |
| 2 | `parejas(3)` | `Vector((0,1), (0,2), (1,2))` |
| 3 | `similitudesPar(hs, todas, 2)` | `Vector((0,1,1/3), (0,2,0.0), (1,2,0.0))` |
| 4 | `ranking(mediciones, 0.3, 5)` | `Vector((0,1,1/3))` |

El resultado es el mismo de `detectarDirecto` con este corpus en el punto
2.12: los pasos 2 y 4 son los mismos llamados, y los pasos 1 y 3 dan lo mismo
que `huellas` y `similitudes`, aunque repartan el trabajo en tareas.

#### Cómo lo traduce el compilador

Después de la fase `typer`, el cuerpo de `detectarDirectoPar` queda así
(salida real del compilador):

```scala
val hs: Vector[proyecto.Similitud.Huella] = SimilitudPar.this.huellasPar(c, k);
val todas: Vector[proyecto.Similitud.Pareja] = Similitud.parejas(c.length);
val mediciones: Vector[proyecto.Similitud.Medicion] = SimilitudPar.this.similitudesPar(hs, todas, corte);
Similitud.ranking(mediciones, umbral, p)
```

Línea por línea:

| Paso | Lo que escribimos | Lo que genera el compilador |
|---|---|---|
| 1 | `huellasPar(c, k)` | `SimilitudPar.this.huellasPar(c, k)`: método del mismo objeto. |
| 2 | `parejas(c.length)` | `Similitud.parejas(c.length)`: llega por `import Similitud._`, así que se llama con el nombre del objeto. |
| 3 | `similitudesPar(hs, todas, corte)` | `SimilitudPar.this.similitudesPar(hs, todas, corte)`. |
| 4 | `ranking(mediciones, umbral, p)` | `Similitud.ranking(mediciones, umbral, p)`. |

No hay conversiones implícitas ni lambdas en esta función. Los tipos
`Huella`, `Pareja` y `Medicion` aparecen con su nombre completo
`proyecto.Similitud.…`, porque están definidos en `Similitud`.

#### Iteración por iteración

**Paso 1: `huellasPar(c, 2)`.** El corpus tiene 3 documentos, así que
`splitAt(3 / 2)` = `splitAt(1)` lo parte en:

```scala
val (izquierda, derecha) = c.splitAt(1)   // izquierda = <a>, derecha = <b, c>
```

`parallel` crea la tarea `T1` con `huellas(derecha, 2)` y evalúa
`huellas(izquierda, 2)` en el hilo actual. Cada `huellas` es un `map`: recorre
sus documentos uno por uno, llama a `huella(documento, 2)` y agrega lo que
devuelve al vector que está construyendo.

En el hilo actual, `huellas(<a>, 2)`:

| Iteración | documento | `fragmentos(palabras, 2)` | `huella(documento, 2)` | Resultado acumulado |
|---|---|---|---|---|
| 1 | `a = [x,y,z]` | `Vector([x,y], [y,z])` | `{[x,y],[y,z]}` | `Vector({[x,y],[y,z]})` |

En la tarea `T1`, `huellas(<b, c>, 2)`:

| Iteración | documento | `fragmentos(palabras, 2)` | `huella(documento, 2)` | Resultado acumulado |
|---|---|---|---|---|
| 1 | `b = [x,y,w]` | `Vector([x,y], [y,w])` | `{[x,y],[y,w]}` | `Vector({[x,y],[y,w]})` |
| 2 | `c = [p,q,r]` | `Vector([p,q], [q,r])` | `{[p,q],[q,r]}` | `Vector({[x,y],[y,w]}, {[p,q],[q,r]})` |

`parallel` espera a `T1` y devuelve el par. Al final se concatenan las dos
mitades en el orden del corpus:

```scala
Vector({[x,y],[y,z]}) ++ Vector({[x,y],[y,w]}, {[p,q],[q,r]})
// hs = Vector({[x,y],[y,z]}, {[x,y],[y,w]}, {[p,q],[q,r]})
```

**Paso 2: `parejas(3)`.** Un solo llamado, sin paralelismo. El `for` recorre
`primera` de 0 a 2 y, para cada una, `segunda` desde `primera + 1` hasta 2:

| Iteración | `primera` | `segunda` | Pareja | Resultado acumulado |
|---|---|---|---|---|
| 1 | 0 | 1 | `(0,1)` | `Vector((0,1))` |
| 2 | 0 | 2 | `(0,2)` | `Vector((0,1), (0,2))` |
| 3 | 1 | 2 | `(1,2)` | `Vector((0,1), (0,2), (1,2))` |

Con `primera = 2` no hay ningún `segunda` (el rango de 3 a 2 es vacío), así que
no agrega nada.

**Paso 3: `similitudesPar(hs, todas, 2)`.** En cada llamado se revisa si
`ps.length < corte || ps.length < 2`. Si se cumple, es caso base y llama a
`similitudes`; si no, parte las parejas por la mitad y resuelve cada mitad con
`parallel`.

| Llamado | `ps` | `ps.length` | ¿`ps.length < 2` (el corte) o `< 2`? | Qué hace | Devuelve |
|---|---|---|---|---|---|
| `S0` | `(0,1), (0,2), (1,2)` | 3 | no | `splitAt(1)`: `S1` en el hilo actual, `S2` en la tarea `T2` | `S1 ++ S2` |
| `S1` | `(0,1)` | 1 | sí | `similitudes(hs, <(0,1)>)` | `Vector((0,1,1/3))` |
| `S2` | `(0,2), (1,2)` | 2 | no | `splitAt(1)`: `S3` en `T2`, `S4` en la tarea `T3` | `S3 ++ S4` |
| `S3` | `(0,2)` | 1 | sí | `similitudes(hs, <(0,2)>)` | `Vector((0,2,0.0))` |
| `S4` | `(1,2)` | 1 | sí | `similitudes(hs, <(1,2)>)` | `Vector((1,2,0.0))` |

Cada caso base hace una sola iteración del `map` de `similitudes`, que llama a
`jaccard` con las dos huellas de la pareja:

| Caso base | Pareja | `hs(primera)` | `hs(segunda)` | Intersección | Unión | `jaccard` |
|---|---|---|---|---|---|---|
| `S1` | `(0,1)` | `{[x,y],[y,z]}` | `{[x,y],[y,w]}` | `{[x,y]}`, tamaño 1 | `{[x,y],[y,z],[y,w]}`, tamaño 3 | $1/3$ |
| `S3` | `(0,2)` | `{[x,y],[y,z]}` | `{[p,q],[q,r]}` | `{}`, tamaño 0 | 4 fragmentos | $0.0$ |
| `S4` | `(1,2)` | `{[x,y],[y,w]}` | `{[p,q],[q,r]}` | `{}`, tamaño 0 | 4 fragmentos | $0.0$ |

Al volver, cada llamado que se dividió concatena primero la mitad izquierda y
después la derecha:

| Llamado | Concatenación | Resultado |
|---|---|---|
| `S2` | `Vector((0,2,0.0)) ++ Vector((1,2,0.0))` | `Vector((0,2,0.0), (1,2,0.0))` |
| `S0` | `Vector((0,1,1/3)) ++ Vector((0,2,0.0), (1,2,0.0))` | `Vector((0,1,1/3), (0,2,0.0), (1,2,0.0))` |

Las mediciones quedan en el mismo orden de `todas`.

**Paso 4: `ranking(mediciones, 0.3, 5)`.** Un solo llamado, sin
paralelismo. Primero el `filter` recorre las 3 mediciones y conserva las de
similitud $\ge 0.3$:

| Iteración | Medición | `medicion._3 >= 0.3` | ¿La conserva el `filter`? | Resultado acumulado |
|---|---|---|---|---|
| 1 | `(0,1,1/3)` | `true` | sí | `Vector((0,1,1/3))` |
| 2 | `(0,2,0.0)` | `false` | no | `Vector((0,1,1/3))` |
| 3 | `(1,2,0.0)` | `false` | no | `Vector((0,1,1/3))` |

Después `sortBy` ordena por `(-similitud, primera, segunda)`; con una sola
medición el orden no cambia. Por último `take(5)` deja hasta 5 mediciones, y
como hay una sola, queda esa:

```scala
Vector((0,1,1/3)).sortBy(m => (-m._3, m._1, m._2))   // Vector((0,1,1/3))
Vector((0,1,1/3)).take(5)                            // Vector((0,1,1/3))
```

```mermaid
flowchart LR
    A["corpus a, b, c"] -->|"huellasPar: 2 tareas"| B["3 huellas"]
    B -->|"parejas(3)"| C["(0,1) · (0,2) · (1,2)"]
    C -->|"similitudesPar: 3 tareas"| D["(0,1,1/3) · (0,2,0.0) · (1,2,0.0)"]
    D -->|"ranking(0.3, 5)"| E["Vector((0,1,1/3))"]
```

#### Pila de llamados en cada paso

Los llamados son:

- `D0`: `detectarDirectoPar(c, 2, 0.3, 5, 2)`.
- `H0`: `huellasPar(c, 2)`. Parte el corpus en dos.
- `Ha`: `huellas(<a>, 2)`.
- `Hbc`: `huellas(<b, c>, 2)`.
- `P0`: `parejas(3)`.
- `S0`: las tres parejas. Se divide.
- `S1`: `(0,1)`. Caso base.
- `S2`: `(0,2)` y `(1,2)`. Se divide.
- `S3`: `(0,2)`. Caso base.
- `S4`: `(1,2)`. Caso base.
- `R0`: `ranking(mediciones, 0.3, 5)`.

Como en el punto 3.2, `parallel(a, b)` crea una tarea con `b` y evalúa `a` en
el hilo actual, así que cada tarea tiene su propia pila. El momento en que se
ejecuta cada tarea lo decide el `ForkJoinPool`; este es un orden posible. En
cada pila, el último llamado escrito es la cima.

Pasos 1 a 6, las huellas en paralelo:

```mermaid
flowchart TD
    P1["Paso 1<br/>hilo inicial: D0"]
    P2["Paso 2<br/>hilo inicial: D0, H0"]
    P3["Paso 3<br/>hilo inicial: D0, H0, Ha<br/>T1: pendiente"]
    P4["Paso 4: Ha devuelve ⟨{[x,y],[y,z]}⟩<br/>hilo inicial: D0, H0<br/>T1: pendiente"]
    P5["Paso 5<br/>hilo inicial: D0, H0<br/>T1: Hbc"]
    P6["Paso 6: Hbc devuelve ⟨{[x,y],[y,w]}, {[p,q],[q,r]}⟩<br/>H0 concatena y devuelve las 3 huellas<br/>hilo inicial: D0<br/>T1: vacía"]
    P1 --> P2 --> P3 --> P4 --> P5 --> P6
```

Pasos 7 y 8, las parejas (no hay paralelismo):

```mermaid
flowchart TD
    P7["Paso 7<br/>hilo inicial: D0, P0"]
    P8["Paso 8: P0 devuelve ⟨(0,1), (0,2), (1,2)⟩<br/>hilo inicial: D0"]
    P7 --> P8
```

Pasos 9 a 17, las similitudes en paralelo:

```mermaid
flowchart TD
    P9["Paso 9<br/>hilo inicial: D0, S0"]
    P10["Paso 10<br/>hilo inicial: D0, S0, S1<br/>T2: pendiente"]
    P11["Paso 11: S1 devuelve ⟨(0,1,1/3)⟩<br/>hilo inicial: D0, S0<br/>T2: pendiente"]
    P12["Paso 12<br/>hilo inicial: D0, S0<br/>T2: S2"]
    P13["Paso 13<br/>hilo inicial: D0, S0<br/>T2: S2, S3<br/>T3: pendiente"]
    P14["Paso 14: S3 devuelve ⟨(0,2,0.0)⟩<br/>hilo inicial: D0, S0<br/>T2: S2<br/>T3: S4"]
    P15["Paso 15: S4 devuelve ⟨(1,2,0.0)⟩<br/>hilo inicial: D0, S0<br/>T2: S2<br/>T3: vacía"]
    P16["Paso 16: S2 concatena y devuelve ⟨(0,2,0.0), (1,2,0.0)⟩<br/>hilo inicial: D0, S0<br/>T2: vacía"]
    P17["Paso 17: S0 concatena y devuelve ⟨(0,1,1/3), (0,2,0.0), (1,2,0.0)⟩<br/>hilo inicial: D0"]
    P9 --> P10 --> P11 --> P12 --> P13 --> P14 --> P15 --> P16 --> P17
```

Pasos 18 a 20, el ranking (no hay paralelismo):

```mermaid
flowchart TD
    P18["Paso 18<br/>hilo inicial: D0, R0"]
    P19["Paso 19: R0 devuelve ⟨(0,1,1/3)⟩<br/>hilo inicial: D0"]
    P20["Paso 20: D0 devuelve ⟨(0,1,1/3)⟩<br/>hilo inicial: vacía"]
    P18 --> P19 --> P20
```

En total se crearon tres tareas: `T1` en `huellasPar` y `T2` y `T3` en
`similitudesPar`. `parejas` y `ranking` corren solo en el hilo inicial.

---

## Punto 3.5: `detectarConIndicePar`

```scala
def detectarConIndicePar(c: Corpus, k: Int, umbral: Double, p: Int,
                         corte: Int): Vector[Medicion] = {
  val hs = huellasPar(c, k)
  val idx = indiceInvertidoPar(hs)
  val candidatas = parejasCandidatas(idx)
  val mediciones = similitudesPar(hs, candidatas, corte)
  ranking(mediciones, umbral, p)
}
```

`detectarConIndicePar` no es recursiva ni crea lambdas: es la misma cadena de
`val` de `detectarConIndice`, cambiando las tres etapas que tienen versión
paralela: `huellas` por `huellasPar`, `indiceInvertido` por
`indiceInvertidoPar` y `similitudes` por `similitudesPar`. `parejasCandidatas`
y `ranking` no tienen versión paralela y se llaman igual. El parámetro `corte`
solo llega a `similitudesPar`.

#### Paso a paso con el corpus `a = [x,y,z]`, `b = [x,y,w]`, `c = [p,q,r]`, `k = 2`, `umbral = 0.3`, `p = 5`, `corte = 2`

| Paso | Operación | Valor |
|---|---|---|
| 1 | `huellasPar(c, 2)` | `Vector({[x,y],[y,z]}, {[x,y],[y,w]}, {[p,q],[q,r]})` |
| 2 | `indiceInvertidoPar(hs)` | `[x,y] → {0,1}`, `[y,z] → {0}`, `[y,w] → {1}`, `[p,q] → {2}`, `[q,r] → {2}` |
| 3 | `parejasCandidatas(idx)` | `Vector((0,1))` |
| 4 | `similitudesPar(hs, candidatas, 2)` | `Vector((0,1,1/3))` |
| 5 | `ranking(mediciones, 0.3, 5)` | `Vector((0,1,1/3))` |

El resultado es el mismo de `detectarConIndice` y de `detectarDirecto` con este
corpus en el punto 2.12. La versión con índice midió 1 pareja; la directa del
punto 3.4 midió 3.

#### Cómo lo traduce el compilador

Después de la fase `typer`, el cuerpo de `detectarConIndicePar` queda así
(salida real del compilador):

```scala
val hs: Vector[proyecto.Similitud.Huella] = SimilitudPar.this.huellasPar(c, k);
val idx: proyecto.Similitud.Indice = SimilitudPar.this.indiceInvertidoPar(hs);
val candidatas: Vector[proyecto.Similitud.Pareja] = Similitud.parejasCandidatas(idx);
val mediciones: Vector[proyecto.Similitud.Medicion] = SimilitudPar.this.similitudesPar(hs, candidatas, corte);
Similitud.ranking(mediciones, umbral, p)
```

Línea por línea:

| Paso | Lo que escribimos | Lo que genera el compilador |
|---|---|---|
| 1 | `huellasPar(c, k)` | `SimilitudPar.this.huellasPar(c, k)`: método del mismo objeto. |
| 2 | `indiceInvertidoPar(hs)` | `SimilitudPar.this.indiceInvertidoPar(hs)`. |
| 3 | `parejasCandidatas(idx)` | `Similitud.parejasCandidatas(idx)`: llega por `import Similitud._`, así que se llama con el nombre del objeto. |
| 4 | `similitudesPar(hs, candidatas, corte)` | `SimilitudPar.this.similitudesPar(hs, candidatas, corte)`. |
| 5 | `ranking(mediciones, umbral, p)` | `Similitud.ranking(mediciones, umbral, p)`. |

No hay conversiones implícitas ni lambdas en esta función.

#### Iteración por iteración

**Paso 1: `huellasPar(c, 2)`.** Es el mismo paso 1 del punto 3.4:
`splitAt(1)` parte el corpus en `<a>` y `<b, c>`, la tarea `T1` resume
`<b, c>` y el hilo actual resume `<a>`:

| Mitad | Iteración | documento | `huella(documento, 2)` | Resultado acumulado |
|---|---|---|---|---|
| izquierda (hilo actual) | 1 | `a = [x,y,z]` | `{[x,y],[y,z]}` | `Vector({[x,y],[y,z]})` |
| derecha (`T1`) | 1 | `b = [x,y,w]` | `{[x,y],[y,w]}` | `Vector({[x,y],[y,w]})` |
| derecha (`T1`) | 2 | `c = [p,q,r]` | `{[p,q],[q,r]}` | `Vector({[x,y],[y,w]}, {[p,q],[q,r]})` |

Al concatenar las dos mitades:
`hs = Vector({[x,y],[y,z]}, {[x,y],[y,w]}, {[p,q],[q,r]})`.

**Paso 2: `indiceInvertidoPar(hs)`.** `mitad = 3 / 2 = 1`, así que
`splitAt(1)` parte las huellas en `<H0>` y `<H1, H2>`. `parallel` crea la tarea
`T2` con el índice de la mitad derecha y evalúa el de la izquierda en el hilo
actual.

En el hilo actual, `indiceInvertido(<H0>)`. `zipWithIndex` le pone a cada
huella su posición y `flatMap` saca un par `(fragmento, posición)` por cada
fragmento:

| Iteración | Huella | Posición | Pares que agrega |
|---|---|---|---|
| 1 | `{[x,y],[y,z]}` | 0 | `([x,y],0)`, `([y,z],0)` |

`groupBy` junta los pares por fragmento: `[x,y] → {0}`, `[y,z] → {0}`.

En la tarea `T2`, `indiceInvertido(<H1, H2>)`. Esta mitad empieza en cero, así
que `H1` queda en la posición 0 y `H2` en la 1:

| Iteración | Huella | Posición en la mitad | Pares que agrega |
|---|---|---|---|
| 1 | `{[x,y],[y,w]}` | 0 | `([x,y],0)`, `([y,w],0)` |
| 2 | `{[p,q],[q,r]}` | 1 | `([p,q],1)`, `([q,r],1)` |

`groupBy` da `[p,q] → {1}`, `[q,r] → {1}`, `[x,y] → {0}`, `[y,w] → {0}`.
Después, en la misma tarea, el `map` le suma `mitad = 1` a cada posición para
volver a las posiciones del corpus completo:

| Iteración | Entrada | `documentos.map(posicion => posicion + 1)` |
|---|---|---|
| 1 | `[p,q] → {1}` | `[p,q] → {2}` |
| 2 | `[q,r] → {1}` | `[q,r] → {2}` |
| 3 | `[x,y] → {0}` | `[x,y] → {1}` |
| 4 | `[y,w] → {0}` | `[y,w] → {1}` |

`parallel` espera a `T2` y se llama a `fusionar(idxIzquierda, idxDerecha)`.
El `foldLeft` parte del índice izquierdo y recorre las entradas del derecho en
el orden en que el mapa las entrega:

| Iteración | Entrada de `idxDerecha` | `anteriores` | `anteriores ++ documentos` | Acumulado |
|---|---|---|---|---|
| inicio | | | | `[x,y] → {0}`, `[y,z] → {0}` |
| 1 | `[p,q] → {2}` | `{}` | `{2}` | `[x,y] → {0}`, `[y,z] → {0}`, `[p,q] → {2}` |
| 2 | `[q,r] → {2}` | `{}` | `{2}` | … `[q,r] → {2}` |
| 3 | `[x,y] → {1}` | `{0}` | `{0,1}` | … `[x,y] → {0,1}` |
| 4 | `[y,w] → {1}` | `{}` | `{1}` | … `[y,w] → {1}` |

`idx = [x,y] → {0,1}, [y,z] → {0}, [y,w] → {1}, [p,q] → {2}, [q,r] → {2}`.
La iteración 3 es la única en que un fragmento estaba en las dos mitades: ahí
se unen los dos conjuntos.

**Paso 3: `parejasCandidatas(idx)`.** Un solo llamado, sin paralelismo.
Recorre los conjuntos del índice, los convierte en vectores ordenados y saca
todas las combinaciones de 2:

| Iteración | Conjunto | `docs.toVector.sorted` | `combinations(2)` | Resultado acumulado |
|---|---|---|---|---|
| 1 | `{2}` (de `[p,q]`) | `Vector(2)` | ninguna | `Vector()` |
| 2 | `{2}` (de `[q,r]`) | `Vector(2)` | ninguna | `Vector()` |
| 3 | `{0}` (de `[y,z]`) | `Vector(0)` | ninguna | `Vector()` |
| 4 | `{0,1}` (de `[x,y]`) | `Vector(0, 1)` | `(0,1)` | `Vector((0,1))` |
| 5 | `{1}` (de `[y,w]`) | `Vector(1)` | ninguna | `Vector((0,1))` |

Al final `distinct.sorted` no cambia nada: `candidatas = Vector((0,1))`.

**Paso 4: `similitudesPar(hs, candidatas, 2)`.** Hay 1 pareja y
`1 < 2`, así que es caso base desde el primer llamado: no se divide y no crea
tareas. Llama a `similitudes`, que hace una sola iteración:

| Iteración | Pareja | `hs(0)` | `hs(1)` | Intersección | Unión | `jaccard` |
|---|---|---|---|---|---|---|
| 1 | `(0,1)` | `{[x,y],[y,z]}` | `{[x,y],[y,w]}` | `{[x,y]}`, tamaño 1 | `{[x,y],[y,z],[y,w]}`, tamaño 3 | $1/3$ |

`mediciones = Vector((0,1,1/3))`.

**Paso 5: `ranking(mediciones, 0.3, 5)`.** Un solo llamado, sin
paralelismo:

| Iteración | Medición | `medicion._3 >= 0.3` | ¿La conserva el `filter`? | Resultado acumulado |
|---|---|---|---|---|
| 1 | `(0,1,1/3)` | `true` | sí | `Vector((0,1,1/3))` |

Con una sola medición, `sortBy` no cambia el orden y `take(5)` la deja:
`Vector((0,1,1/3))`.

```mermaid
flowchart LR
    A["corpus a, b, c"] -->|"huellasPar: 2 tareas"| B["3 huellas"]
    B -->|"indiceInvertidoPar: 2 tareas"| C["5 fragmentos en el índice"]
    C -->|"parejasCandidatas"| D["(0,1)"]
    D -->|"similitudesPar: caso base"| E["(0,1,1/3)"]
    E -->|"ranking(0.3, 5)"| F["Vector((0,1,1/3))"]
```

#### Pila de llamados en cada paso

Los llamados son:

- `D0`: `detectarConIndicePar(c, 2, 0.3, 5, 2)`.
- `H0`: `huellasPar(c, 2)`. `Ha`: `huellas(<a>, 2)`. `Hbc`: `huellas(<b, c>, 2)`.
- `I0`: `indiceInvertidoPar(hs)`. `Ii`: `indiceInvertido(<H0>)`.
  `Id`: `indiceInvertido(<H1, H2>)` con el desplazamiento. `F0`: `fusionar`.
- `C0`: `parejasCandidatas(idx)`.
- `S0`: `similitudesPar(hs, <(0,1)>, 2)`. Caso base.
- `R0`: `ranking(mediciones, 0.3, 5)`.

Como en los puntos 3.2 y 3.4, `parallel(a, b)` crea una tarea con `b` y evalúa
`a` en el hilo actual, así que cada tarea tiene su propia pila. El momento en
que se ejecuta cada tarea lo decide el `ForkJoinPool`; este es un orden
posible. En cada pila, el último llamado escrito es la cima.

Pasos 1 a 6, las huellas en paralelo:

```mermaid
flowchart TD
    P1["Paso 1<br/>hilo inicial: D0"]
    P2["Paso 2<br/>hilo inicial: D0, H0"]
    P3["Paso 3<br/>hilo inicial: D0, H0, Ha<br/>T1: pendiente"]
    P4["Paso 4: Ha devuelve ⟨{[x,y],[y,z]}⟩<br/>hilo inicial: D0, H0<br/>T1: pendiente"]
    P5["Paso 5<br/>hilo inicial: D0, H0<br/>T1: Hbc"]
    P6["Paso 6: Hbc devuelve ⟨{[x,y],[y,w]}, {[p,q],[q,r]}⟩<br/>H0 concatena y devuelve las 3 huellas<br/>hilo inicial: D0<br/>T1: vacía"]
    P1 --> P2 --> P3 --> P4 --> P5 --> P6
```

Pasos 7 a 13, el índice en paralelo:

```mermaid
flowchart TD
    P7["Paso 7<br/>hilo inicial: D0, I0"]
    P8["Paso 8<br/>hilo inicial: D0, I0, Ii<br/>T2: pendiente"]
    P9["Paso 9: Ii devuelve [x,y] → {0}, [y,z] → {0}<br/>hilo inicial: D0, I0<br/>T2: pendiente"]
    P10["Paso 10<br/>hilo inicial: D0, I0<br/>T2: Id"]
    P11["Paso 11: Id devuelve [p,q] → {2}, [q,r] → {2}, [x,y] → {1}, [y,w] → {1}<br/>hilo inicial: D0, I0<br/>T2: vacía"]
    P12["Paso 12<br/>hilo inicial: D0, I0, F0"]
    P13["Paso 13: F0 devuelve idx y I0 lo devuelve<br/>hilo inicial: D0"]
    P7 --> P8 --> P9 --> P10 --> P11 --> P12 --> P13
```

Pasos 14 a 20, candidatas, similitudes y ranking (sin tareas nuevas):

```mermaid
flowchart TD
    P14["Paso 14<br/>hilo inicial: D0, C0"]
    P15["Paso 15: C0 devuelve ⟨(0,1)⟩<br/>hilo inicial: D0"]
    P16["Paso 16<br/>hilo inicial: D0, S0"]
    P17["Paso 17: S0 es caso base y devuelve ⟨(0,1,1/3)⟩<br/>hilo inicial: D0"]
    P18["Paso 18<br/>hilo inicial: D0, R0"]
    P19["Paso 19: R0 devuelve ⟨(0,1,1/3)⟩<br/>hilo inicial: D0"]
    P20["Paso 20: D0 devuelve ⟨(0,1,1/3)⟩<br/>hilo inicial: vacía"]
    P14 --> P15 --> P16 --> P17 --> P18 --> P19 --> P20
```

En total se crearon dos tareas: `T1` en `huellasPar` y `T2` en
`indiceInvertidoPar`. `similitudesPar` no creó ninguna, porque con una sola
candidata es caso base desde el primer llamado. `parejasCandidatas` y
`ranking` corren solo en el hilo inicial.

---

## Resumen de la traducción

| Función | Lo que escribimos | Lo que genera el compilador | Lambdas generadas |
|---|---|---|---|
| `normalizar` | `minuscula.map(...)` | `StringOps.map$extension(augmentString(minuscula), f)` | `$anonfun$normalizar$1(char: Char): Char` |
| `normalizar` | `conEspacio.split(' ')` | `StringOps.split$extension(augmentString(conEspacio), ' ')` | — |
| `normalizar` | `divide.filter(...)` | `ArrayOps.filter$extension(refArrayOps(divide), f)` | `$anonfun$normalizar$2(letras: String): Boolean` |
| `normalizar` | `filtra.toVector` | `wrapRefArray(filtra).toVector` | — |
| `huella` | `frags.toSet` | `frags.toSet[Fragmento]` (directo, sin conversión) | — |
| `huellas` | `c.map(documento => huella(documento, k))` | `c.map[Huella]($anonfun(k))` (directo, sin conversión) | `$anonfun$huellas$1(k$1: Int, documento): Set` |
| `jaccard` | `intersect`, `union` y `if` | llamados directos sobre `Set` y una condición | — |
| `parejas` | dos recorridos en el `for` con `yield` | `flatMap` por fuera y `map` por dentro | una función por recorrido |
| `similitudes` | `ps.map { case (primera, segunda) => ... }` | `map` directo sobre `Vector` | una función que recibe la pareja y usa `hs` |
| `indiceInvertido` | `hs.zipWithIndex.flatMap(...)`, `groupBy`, `map` | llamados directos sobre `Vector` y `Map`, sin conversión | `$anonfun$indiceInvertido$1` a `$5` |
| `parejasCandidatas` | `todas.distinct.sorted` | `sorted[(Int, Int)](Ordering.Tuple2(Int, Int))`: el orden se pasa como parámetro implícito | `$anonfun$parejasCandidatas$1` a `$3` |
| `ranking` | `sortBy(m => (-m._3, m._1, m._2))` | `sortBy[(Double, Int, Int)](f)(Ordering.Tuple3(...))` y `-m._3` pasa a `m._3.unary_-` | `$anonfun$ranking$1(umbral$1, medicion)`, `$anonfun$ranking$2(medicion)` |
| `detectarDirecto`, `detectarConIndice` | cadena de `val` con llamados | llamados directos a `Similitud.this.f(...)` | — |
| `detectarDirectoPar` | la misma cadena con `huellasPar` y `similitudesPar` | `SimilitudPar.this.f(...)` y `Similitud.f(...)` | — |
| `detectarConIndicePar` | la misma cadena con `huellasPar`, `indiceInvertidoPar` y `similitudesPar` | `SimilitudPar.this.f(...)` y `Similitud.f(...)` | — |
