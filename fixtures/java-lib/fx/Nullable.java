package fx;

import java.lang.annotation.*;

/** A nullness annotation the compiler is expected to recognise (stands for JSpecify, JetBrains and the like). */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.PARAMETER, ElementType.FIELD, ElementType.TYPE_USE})
public @interface Nullable {}
