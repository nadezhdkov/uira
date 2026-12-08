package demo.ann;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME)
public @interface Reps { Rep[] value(); }
