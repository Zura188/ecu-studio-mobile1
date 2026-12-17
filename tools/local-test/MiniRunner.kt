// Runner mini: memuat SEMUA kelas hasil kompilasi tes, lalu menjalankan setiap fungsi ber-@org.junit.Test.
// Keluaran: satu baris "PASS " atau "FAIL " per tes, lalu baris "RINGKASAN lulus=.. gagal=.. kelas=..".
// Kode keluar 1 bila ada tes gagal, tidak ada tes yang berjalan, atau kelas tes gagal dimuat.
import java.io.File
import java.lang.reflect.InvocationTargetException
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val dir = File(args[0])
    var passed = 0
    var failed = 0
    var classesWithTests = 0

    val classNames = dir.walkTopDown()
        .filter { it.isFile && it.name.endsWith(".class") && !it.name.contains('$') }
        .map { it.relativeTo(dir).path.removeSuffix(".class").replace(File.separatorChar, '.') }
        .filter { !it.startsWith("org.junit.") && it != "MiniRunnerKt" }
        .sorted()
        .toList()

    for (cn in classNames) {
        val cls = try {
            Class.forName(cn)
        } catch (e: Throwable) {
            failed++
            println("FAIL  $cn: kelas tidak bisa dimuat: ${e.javaClass.simpleName}: ${e.message}")
            continue
        }
        val tests = cls.declaredMethods.filter { it.getAnnotation(org.junit.Test::class.java) != null }.sortedBy { it.name }
        if (tests.isEmpty()) continue
        classesWithTests++

        val instance = try {
            cls.getDeclaredConstructor().newInstance()
        } catch (e: Throwable) {
            failed += tests.size
            println("FAIL  ${cls.simpleName}: tidak bisa dibuat: ${e.javaClass.simpleName}: ${e.message}")
            continue
        }
        for (m in tests) {
            try {
                m.invoke(instance)
                passed++
                println("PASS  ${cls.simpleName}.${m.name}")
            } catch (e: InvocationTargetException) {
                failed++
                val c = e.targetException
                println("FAIL  ${cls.simpleName}.${m.name}: ${c.javaClass.simpleName}: ${c.message}")
                c.stackTrace.take(4).forEach { println("        at $it") }
            }
        }
    }
    println("\nRINGKASAN lulus=$passed gagal=$failed kelas=$classesWithTests")
    if (failed > 0 || passed == 0) exitProcess(1)
}
