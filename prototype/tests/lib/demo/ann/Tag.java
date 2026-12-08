package demo.ann;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.FIELD, ElementType.METHOD, ElementType.CONSTRUCTOR, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
public @interface Tag {
    String value();
    int priority() default 5;
    boolean on() default true;
    String[] names() default {};
    int[] nums() default {};
    Level level() default Level.LOW;
    Level[] levels() default {};
}
