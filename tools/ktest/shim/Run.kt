fun main(args: Array<String>) {
    var pass = 0; var fail = 0
    for (cn in args) { val c = Class.forName(cn); for (m in c.declaredMethods) if (m.isAnnotationPresent(org.junit.Test::class.java)) {
        try { m.invoke(c.getDeclaredConstructor().newInstance()); pass++ } catch (e: java.lang.reflect.InvocationTargetException) { fail++; println("FAIL $cn.${m.name}: ${e.targetException}") } } }
    println("passed $pass, failed $fail"); if (fail > 0) System.exit(1)
}
