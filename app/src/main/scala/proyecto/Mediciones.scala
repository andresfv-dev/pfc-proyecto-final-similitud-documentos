package proyecto

import org.scalameter._
import Similitud._
import SimilitudPar._

/**
 * Mediciones de las tablas de `docs/Paralelizacion.md`.
 *
 * Tabla 1: la solución directa contra su versión paralela,
 * con `./gradlew medir --args=1`.
 * Tabla 2: los dos algoritmos secuenciales y cuántas parejas sobreviven,
 * con `./gradlew medir --args=2`.
 * Tabla 3: la solución con índice contra su versión paralela,
 * con `./gradlew medir --args=3`.
 * Cada función se ejecuta tres veces sin medir,
 * para que la JVM la compile, y luego se mide cinco veces; se reporta la
 * mediana.
 */
object Mediciones {

  val palabras = 500
  val vocabulario = 40
  val k = 4
  val corte = 128
  val umbral = 0.3
  val p = 10

  val reloj = config(
    Key.exec.benchRuns := 1,
    Key.verbose := false
  ) withWarmer Warmer.Zero

  def mediana(xs: Vector[Double]): Double = {
    val ordenados = xs.sorted
    ordenados(ordenados.length / 2)
  }

  def tiempo[T](f: => T): Double = {
    (1 to 3).foreach(_ => f)
    val corridas = (1 to 5).toVector.map(_ => reloj.measure(f).value)
    mediana(corridas)
  }

  def tabla(secuencial: Corpus => Vector[Medicion],
            paralela: Corpus => Vector[Medicion]): Unit = {
    println("| Docs `n` | Secuencial (ms) | Paralela (ms) | Aceleracion (%) |")
    println("|---|---|---|---|")
    Vector(50, 100, 200, 400).foreach { n =>
      val corpus = corpusAlAzar(n, palabras, vocabulario)
      val tSecuencial = tiempo(secuencial(corpus))
      val tParalela = tiempo(paralela(corpus))
      val aceleracion = (tSecuencial - tParalela) / tSecuencial * 100
      println(f"| $n | $tSecuencial%.2f | $tParalela%.2f | $aceleracion%.1f |")
    }
  }

  def tablaSecuenciales(): Unit = {
    println("| Docs `n` | Parejas totales | Candidatas | Directo (ms) | Con indice (ms) |")
    println("|---|---|---|---|---|")
    Vector(50, 100, 200, 400).foreach { n =>
      val corpus = corpusAlAzar(n, palabras, vocabulario)
      val totales = parejas(n).length
      val candidatas = parejasCandidatas(indiceInvertido(huellas(corpus, k))).length
      val tDirecto = tiempo(detectarDirecto(corpus, k, umbral, p))
      val tIndice = tiempo(detectarConIndice(corpus, k, umbral, p))
      println(f"| $n | $totales | $candidatas | $tDirecto%.2f | $tIndice%.2f |")
    }
  }

  def main(args: Array[String]): Unit = {
    val procesador = Runtime.getRuntime.availableProcessors
    println(s"Hilos disponibles: $procesador, JVM ${System.getProperty("java.version")}")
    args.headOption.getOrElse("1") match {
      case "2" => tablaSecuenciales()
      case "3" =>
        tabla(c => detectarConIndice(c, k, umbral, p),
          c => detectarConIndicePar(c, k, umbral, p, corte))
      case _ =>
        tabla(c => detectarDirecto(c, k, umbral, p),
          c => detectarDirectoPar(c, k, umbral, p, corte))
    }
  }
}
