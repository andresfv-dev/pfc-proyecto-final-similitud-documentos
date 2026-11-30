package proyecto

import org.scalameter._
import Similitud._
import SimilitudPar._

/**
 * Mediciones de la Tabla 1 de `docs/Paralelizacion.md`: la solución directa
 * contra su versión paralela.
 *
 * Corre con `./gradlew medir`. Cada función se ejecuta tres veces sin medir,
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

  def main(args: Array[String]): Unit = {
    val procesador = Runtime.getRuntime.availableProcessors
    println(s"Hilos disponibles: $procesador, JVM ${System.getProperty("java.version")}")
    println("| Docs `n` | Secuencial (ms) | Paralela (ms) | Aceleración (%) |")
    println("|---|---|---|---|")
    Vector(50, 100, 200, 400).foreach { n =>
      val corpus = corpusAlAzar(n, palabras, vocabulario)
      val secuencial = tiempo(detectarDirecto(corpus, k, umbral, p))
      val paralela = tiempo(detectarDirectoPar(corpus, k, umbral, p, corte))
      val aceleracion = (secuencial - paralela) / secuencial * 100
      println(f"| $n | $secuencial%.2f | $paralela%.2f | $aceleracion%.1f |")
    }
  }
}
