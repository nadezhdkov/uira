package demo.gen;

import java.lang.annotation.*;

/** A nullness annotation the compiler recognises by its simple name, on declarations and on types (`List<@Nullable String>`). */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.TYPE_USE, ElementType.METHOD, ElementType.FIELD, ElementType.PARAMETER})
public @interface Nullable {}
