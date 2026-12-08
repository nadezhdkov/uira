package uira.rt;

import java.lang.annotation.*;

/** Marks an `int` or `Integer` that is a Unicode scalar value. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE_USE)
public @interface Rune {}
