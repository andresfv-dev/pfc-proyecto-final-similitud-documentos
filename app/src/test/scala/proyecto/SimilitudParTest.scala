package proyecto

import org.scalatest.funsuite.AnyFunSuite
import org.junit.runner.RunWith
import org.scalatestplus.junit.JUnitRunner
import Similitud._
import SimilitudPar._

/**
 * Pruebas de contrato de la versión paralela: cada una compara contra la
 * versión secuencial, que es la condición que pide el enunciado. No se
 * modifican.
 */
@RunWith(classOf[JUnitRunner])
class SimilitudParTest extends AnyFunSuite {

  val c1: Corpus = Vector(
    ("d0", Vector("el", "gato", "duerme", "en", "el", "sofa")),
    ("d1", Vector("el", "gato", "duerme", "en", "la", "alfombra")),
    ("d2", Vector("la", "lluvia", "moja", "el", "parque")))

  val c2: Corpus = Vector(
    ("e0", Vector("la", "funcion", "recursiva", "termina", "cuando", "llega",
      "al", "caso", "base")),
    ("e1", Vector("toda", "funcion", "recursiva", "termina", "cuando", "llega",
      "al", "caso", "base")),
    ("e2", Vector("el", "paralelismo", "divide", "el", "trabajo", "en",
      "tareas", "independientes")),
    ("e3", Vector("el", "paralelismo", "divide", "el", "trabajo", "en",
      "hilos", "independientes")))

  test("huellasPar: da lo mismo que la secuencial") {
    assert(huellasPar(c1, 3) == huellas(c1, 3))
    assert(huellasPar(c2, 3) == huellas(c2, 3))
  }

  test("similitudesPar: da lo mismo que la secuencial, y conserva el orden") {
    val hs = huellas(c2, 3)
    val ps = parejas(c2.length)
    assert(similitudesPar(hs, ps, 1) == similitudes(hs, ps))
    assert(similitudesPar(hs, ps, 100) == similitudes(hs, ps))
  }

  test("fusionar: une los conjuntos del fragmento que está en los dos") {
    val g: Fragmento = Vector("a", "b")
    val h: Fragmento = Vector("c", "d")
    val i1: Indice = Map(g -> Set(0), h -> Set(1))
    val i2: Indice = Map(g -> Set(2))
    assert(fusionar(i1, i2) == Map(g -> Set(0, 2), h -> Set(1)))
    assert(fusionar(i1, Map()) == i1)
  }

  test("indiceInvertidoPar: da lo mismo que la secuencial en los ejemplos") {
    assert(indiceInvertidoPar(huellas(c1, 3)) == indiceInvertido(huellas(c1, 3)))
    assert(indiceInvertidoPar(huellas(c2, 3)) == indiceInvertido(huellas(c2, 3)))
  }

  test("detectar: las cuatro versiones coinciden") {
    val directo = detectarDirecto(c2, 3, 0.3, 5)
    assert(detectarConIndice(c2, 3, 0.3, 5) == directo)
    assert(detectarDirectoPar(c2, 3, 0.3, 5, 2) == directo)
    assert(detectarConIndicePar(c2, 3, 0.3, 5, 2) == directo)
  }

  //Pruebas huellasPar
  test("huellasPar: un corpus vacío da el vector vacío") {
    assert(huellasPar(Vector(), 2) == Vector())
  }

  test("huellasPar: con un solo documento la mitad izquierda queda vacía") {
    assert(huellasPar(Vector(("a", Vector("x", "y"))), 2) == Vector(Set(Vector("x", "y"))))
  }

  test("huellasPar: con tres documentos conserva el orden del corpus") {
    val animales = Vector(("a", Vector("perro")), ("b", Vector("gato")),
      ("c", Vector("loro")))
    assert(huellasPar(animales, 1) ==
      Vector(Set(Vector("perro")), Set(Vector("gato")), Set(Vector("loro"))))
  }

  test("huellasPar: un documento más corto que k deja su huella vacía en su posición") {
    val notas = Vector(("a", Vector("uno", "dos")), ("b", Vector("solo")),
      ("c", Vector("tres", "cuatro")))
    assert(huellasPar(notas, 2) ==
      Vector(Set(Vector("uno", "dos")), Set(), Set(Vector("tres", "cuatro"))))
  }

  test("huellasPar: da lo mismo que huellas en un corpus al azar") {
    val corpus = corpusAlAzar(25, 60, 10)
    assert(huellasPar(corpus, 3) == huellas(corpus, 3))
  }

  //Pruebas similitudesPar
  val hsColores: Vector[Huella] = Vector(Set(Vector("rojo")),
    Set(Vector("rojo"), Vector("azul")), Set(Vector("azul")))

  test("similitudesPar: sin parejas devuelve el vector vacío aunque el corte sea cero") {
    assert(similitudesPar(hsColores, Vector(), 0) == Vector())
  }

  test("similitudesPar: con una sola pareja y corte uno no sigue dividiendo") {
    assert(similitudesPar(hsColores, Vector((0, 1)), 1) == Vector((0, 1, 0.5)))
  }

  test("similitudesPar: respeta el orden pedido aunque divida hasta una pareja") {
    assert(similitudesPar(hsColores, Vector((1, 2), (0, 2), (0, 1)), 1) ==
      Vector((1, 2, 0.5), (0, 2, 0.0), (0, 1, 0.5)))
  }

  test("similitudesPar: con un corte igual al número de parejas da lo mismo") {
    val ps = parejas(hsColores.length)
    assert(similitudesPar(hsColores, ps, ps.length) == similitudes(hsColores, ps))
  }

  test("similitudesPar: da lo mismo que similitudes en un corpus al azar") {
    val hs = huellas(corpusConCopias(20, 80, 15, 5, 0.6), 2)
    val ps = parejas(hs.length)
    assert(similitudesPar(hs, ps, 8) == similitudes(hs, ps))
  }

  //Pruebas fusionar
  val soloSol: Indice = Map(Vector("sol") -> Set(0))

  test("fusionar: dos índices vacíos dan el índice vacío") {
    assert(fusionar(Map(), Map()) == Map())
  }

  test("fusionar: con el índice izquierdo vacío queda el derecho") {
    assert(fusionar(Map(), soloSol) == soloSol)
  }

  test("fusionar: sin fragmentos en común quedan las entradas de los dos") {
    assert(fusionar(soloSol, Map(Vector("luna") -> Set(1))) ==
      Map(Vector("sol") -> Set(0), Vector("luna") -> Set(1)))
  }

  test("fusionar: una posición que está en los dos no se repite") {
    assert(fusionar(soloSol, Map(Vector("sol") -> Set(0, 3))) ==
      Map(Vector("sol") -> Set(0, 3)))
  }

  test("fusionar: el orden de los dos índices no cambia el resultado") {
    val otro: Indice = Map(Vector("sol") -> Set(2), Vector("mar") -> Set(3))
    assert(fusionar(soloSol, otro) == fusionar(otro, soloSol))
  }

  //Pruebas indiceInvertidoPar
  test("indiceInvertidoPar: sin huellas da el índice vacío") {
    assert(indiceInvertidoPar(Vector()) == Map())
  }

  test("indiceInvertidoPar: una sola huella queda en la posición cero") {
    assert(indiceInvertidoPar(Vector(Set(Vector("a")))) == Map(Vector("a") -> Set(0)))
  }

  test("indiceInvertidoPar: las posiciones de la mitad derecha quedan corregidas") {
    val hs: Vector[Huella] = Vector(Set(Vector("a")), Set(Vector("b")),
      Set(Vector("c")), Set(Vector("d")))
    assert(indiceInvertidoPar(hs) == Map(Vector("a") -> Set(0), Vector("b") -> Set(1),
      Vector("c") -> Set(2), Vector("d") -> Set(3)))
  }

  test("indiceInvertidoPar: une un fragmento que está en las dos mitades") {
    val hs: Vector[Huella] = Vector(Set(Vector("x")), Set(), Set(Vector("x")),
      Set(Vector("y")), Set(Vector("x")))
    assert(indiceInvertidoPar(hs) == Map(Vector("x") -> Set(0, 2, 4), Vector("y") -> Set(3)))
  }

  test("indiceInvertidoPar: da lo mismo que indiceInvertido en un corpus al azar") {
    val hs = huellas(corpusAlAzar(21, 60, 8), 2)
    assert(indiceInvertidoPar(hs) == indiceInvertido(hs))
  }

  //Pruebas  propias detectarDirectoPar
  test("detectarDirectoPar: un corpus vacío da el vector vacío") {
    assert(detectarDirectoPar(Vector(), 2, 0.1, 5, 2) == Vector())
  }

  test("detectarDirectoPar: un solo documento no tiene parejas") {
    assert(detectarDirectoPar(Vector(("a", Vector("x", "y", "z"))), 2, 0.1, 5, 1) ==
      Vector())
  }

  test("detectarDirectoPar: solo reporta la pareja con un fragmento en común") {
    val letras: Corpus = Vector(("a", Vector("x", "y", "z")),
      ("b", Vector("x", "y", "w")), ("c", Vector("p", "q", "r")))
    assert(detectarDirectoPar(letras, 2, 0.3, 5, 1) == Vector((0, 1, 1.0 / 3)))
  }

  test("detectarDirectoPar: trunca a p y desempata por posición aunque divida hasta una pareja") {
    val iguales: Corpus = Vector(("a", Vector("x", "y")), ("b", Vector("x", "y")),
      ("c", Vector("x", "y")))
    assert(detectarDirectoPar(iguales, 2, 0.5, 2, 1) == Vector((0, 1, 1.0), (0, 2, 1.0)))
  }

  test("detectarDirectoPar: da lo mismo que detectarDirecto con cualquier corte") {
    val corpus = corpusConCopias(20, 80, 15, 5, 0.6)
    val directo = detectarDirecto(corpus, 3, 0.2, 10)
    assert(detectarDirectoPar(corpus, 3, 0.2, 10, 1) == directo)
    assert(detectarDirectoPar(corpus, 3, 0.2, 10, 8) == directo)
    assert(detectarDirectoPar(corpus, 3, 0.2, 10, 1000) == directo)
  }

  //Pruebas propias detectarConIndicePar
  test("detectarConIndicePar: un corpus vacío da el vector vacío") {
    assert(detectarConIndicePar(Vector(), 2, 0.1, 5, 2) == Vector())
  }

  test("detectarConIndicePar: sin fragmentos en común no hay candidatas ni resultado") {
    val distintos: Corpus = Vector(("a", Vector("x", "y")), ("b", Vector("p", "q")),
      ("c", Vector("m", "n")))
    assert(detectarConIndicePar(distintos, 2, 0.1, 5, 1) == Vector())
  }

  test("detectarConIndicePar: solo reporta la pareja con un fragmento en común") {
    val letras: Corpus = Vector(("a", Vector("x", "y", "z")),
      ("b", Vector("x", "y", "w")), ("c", Vector("p", "q", "r")))
    assert(detectarConIndicePar(letras, 2, 0.3, 5, 1) == Vector((0, 1, 1.0 / 3)))
  }

  test("detectarConIndicePar: encuentra una pareja con un documento en cada mitad del índice") {
    val extremos: Corpus = Vector(("a", Vector("s", "t")), ("b", Vector("a", "b")),
      ("c", Vector("c", "d")), ("d", Vector("s", "t")))
    assert(detectarConIndicePar(extremos, 2, 0.5, 5, 1) == Vector((0, 3, 1.0)))
  }

  test("detectarConIndicePar: da lo mismo que detectarConIndice con cualquier corte") {
    val corpus = corpusConCopias(20, 80, 15, 5, 0.6)
    val conIndice = detectarConIndice(corpus, 3, 0.2, 10)
    assert(detectarConIndicePar(corpus, 3, 0.2, 10, 1) == conIndice)
    assert(detectarConIndicePar(corpus, 3, 0.2, 10, 8) == conIndice)
    assert(detectarConIndicePar(corpus, 3, 0.2, 10, 1000) == conIndice)
  }
}
