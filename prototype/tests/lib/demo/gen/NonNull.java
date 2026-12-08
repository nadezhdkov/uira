package demo.gen;

import java.lang.annotation.*;

/** A nullness annotation the compiler recognises by its simple name. */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.TYPE_USE, ElementType.METHOD, ElementType.FIELD, ElementType.PARAMETER})
public @interface NonNull {}
