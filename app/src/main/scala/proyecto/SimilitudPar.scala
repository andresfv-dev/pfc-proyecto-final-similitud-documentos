package proyecto

import common._
import Similitud._

/**
 * Detección de similitud entre documentos — versión paralela.
 *
 * Hay paralelismo de datos donde cada documento se resume por separado, y
 * paralelismo de tareas, dividir y vencer, donde se reparten las parejas por
 * comparar, que es donde está el grueso del trabajo.
 *
 * Complete cada función con `parallel` y `task` del paquete `common`. Las
 * firmas no se modifican, y cada versión paralela tiene que dar exactamente lo
 * mismo que su versión secuencial.
 */
object SimilitudPar {

  /** Resume las dos mitades del corpus en paralelo. */
  def huellasPar(c: Corpus, k: Int): Vector[Huella] = {
    val (izquierda, derecha) = c.splitAt(c.length / 2)
    val (hsIzquierda, hsDerecha) =
      parallel(huellas(izquierda, k), huellas(derecha, k))
    hsIzquierda ++ hsDerecha
  }

  /**
   * Dividir y vencer sobre el vector de parejas: por debajo de `corte` se
   * resuelve secuencialmente, y por encima se parte en dos mitades que se
   * calculan en paralelo. El orden de las mediciones es el de `ps`.
   */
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

  /**
   * Une dos índices. Cuando un fragmento está en los dos, el conjunto
   * resultante es la unión de los dos conjuntos de documentos.
   */
  def fusionar(i1: Indice, i2: Indice): Indice = {
    i2.foldLeft(i1) { case (acumulado, (fragmento, documentos)) =>
      val anteriores = acumulado.getOrElse(fragmento, Set.empty[Int])
      acumulado.updated(fragmento, anteriores ++ documentos)
    }
  }

  /**
   * Construye el índice de cada mitad en paralelo y los fusiona.
   *
   * Cuidado con las posiciones: la mitad derecha se indexa sobre un vector que
   * empieza en cero, así que sus documentos quedan desplazados respecto del
   * corpus completo, y nada en los tipos lo advierte.
   */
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

  /** La solución directa, con las huellas y las comparaciones en paralelo. */
  def detectarDirectoPar(c: Corpus, k: Int, umbral: Double, p: Int,
                         corte: Int): Vector[Medicion] = {
    val hs = huellasPar(c, k)
    val todas = parejas(c.length)
    val mediciones = similitudesPar(hs, todas, corte)
    ranking(mediciones, umbral, p)
  }

  /** La solución con índice, con las tres etapas en paralelo. */
  def detectarConIndicePar(c: Corpus, k: Int, umbral: Double, p: Int,
                           corte: Int): Vector[Medicion] = {
    val hs = huellasPar(c, k)
    val idx = indiceInvertidoPar(hs)
    val candidatas = parejasCandidatas(idx)
    val mediciones = similitudesPar(hs, candidatas, corte)
    ranking(mediciones, umbral, p)
  }
}
