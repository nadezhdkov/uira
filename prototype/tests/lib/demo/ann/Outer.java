package demo.ann;
import java.lang.annotation.*;
public class Outer {
    @Retention(RetentionPolicy.RUNTIME)
    public @interface Inner { String value() default "in"; }
}
