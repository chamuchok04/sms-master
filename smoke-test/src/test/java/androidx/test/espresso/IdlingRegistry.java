package androidx.test.espresso;
import java.util.*;
/** Test-only stand-in for androidx.test (not on Maven Central). */
public final class IdlingRegistry { private static final IdlingRegistry I = new IdlingRegistry(); public static IdlingRegistry getInstance() { return I; }
  public Collection<android.os.Looper> getLoopers() { return Collections.emptyList(); } public Collection<IdlingResource> getResources() { return Collections.emptyList(); } }
