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

        // Aturan JUnit 4 yang ditegakkan juga di sini, supaya runner ini tidak lebih longgar dari Gradle:
        //  - kelas tes harus public;
        //  - fungsi @Test harus public, tanpa parameter, dan mengembalikan void (Unit di Kotlin).
        //    Fungsi yang berakhir pada ekspresi non-Unit (mis. assertFailsWith) ditolak JUnit 4 dengan
        //    "Method ... should be void".
        //  - setiap tes memakai instans kelas yang baru.
        if (!java.lang.reflect.Modifier.isPublic(cls.modifiers)) {
            failed += tests.size
            println("FAIL  ${cls.simpleName}: kelas tes harus public (aturan JUnit 4)")
            continue
        }
        for (m in tests) {
            val label = "${cls.simpleName}.${m.name}"
            if (!java.lang.reflect.Modifier.isPublic(m.modifiers) || m.parameterCount != 0 || m.returnType != Void.TYPE) {
                failed++
                println("FAIL  $label: JUnit 4 menolak: method @Test harus public void tanpa parameter (tipe kembalian: ${m.returnType.simpleName})")
                continue
            }
            try {
                val instance = cls.getDeclaredConstructor().newInstance()
                m.invoke(instance)
                passed++
                println("PASS  $label")
            } catch (e: InvocationTargetException) {
                failed++
                val c = e.targetException
                println("FAIL  $label: ${c.javaClass.simpleName}: ${c.message}")
                c.stackTrace.take(4).forEach { println("        at $it") }
            } catch (e: Throwable) {
                failed++
                println("FAIL  $label: tidak bisa dijalankan: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }
    println("\nRINGKASAN lulus=$passed gagal=$failed kelas=$classesWithTests")
    if (failed > 0 || passed == 0) exitProcess(1)
}
