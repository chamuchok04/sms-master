@file:JvmName("JunitShim")
package org.junit
@Retention(AnnotationRetention.RUNTIME) @Target(AnnotationTarget.FUNCTION) annotation class Test
object Assert {
    @JvmStatic fun assertEquals(e: Any?, a: Any?) { if (e != a) throw AssertionError("expected <$e> but was <$a>") }
    @JvmStatic fun assertEquals(m: String?, e: Any?, a: Any?) { if (e != a) throw AssertionError("$m: expected <$e> but was <$a>") }
    @JvmStatic fun assertEquals(e: Double, a: Double, d: Double) { if (Math.abs(e - a) > d) throw AssertionError("expected <$e> but was <$a>") }
    @JvmStatic fun assertNull(a: Any?) { if (a != null) throw AssertionError("expected null but was <$a>") }
    @JvmStatic fun assertNull(m: String?, a: Any?) { if (a != null) throw AssertionError("$m: expected null but was <$a>") }
    @JvmStatic fun assertNotNull(a: Any?) { if (a == null) throw AssertionError("expected not null") }
    @JvmStatic fun assertNotNull(m: String?, a: Any?) { if (a == null) throw AssertionError("$m: expected not null") }
    @JvmStatic fun assertTrue(a: Boolean) { if (!a) throw AssertionError("expected true") }
    @JvmStatic fun assertTrue(m: String?, a: Boolean) { if (!a) throw AssertionError("expected true: $m") }
    @JvmStatic fun assertFalse(a: Boolean) { if (a) throw AssertionError("expected false") }
    @JvmStatic fun assertFalse(m: String?, a: Boolean) { if (a) throw AssertionError("expected false: $m") }
}
