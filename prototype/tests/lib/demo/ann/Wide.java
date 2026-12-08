package demo.ann;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME)
public @interface Wide { long big() default 1; Class<?> type() default Object.class; }
