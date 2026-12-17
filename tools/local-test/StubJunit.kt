// HANYA untuk uji lokal tanpa Gradle/JUnit (workspace tanpa akses Maven).
// Di CI dan Android Studio, JUnit 4 asli dipakai dan file ini TIDAK ikut dikompilasi.
package org.junit

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class Test
