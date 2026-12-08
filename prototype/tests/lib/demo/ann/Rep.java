package demo.ann;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) @Repeatable(Reps.class)
public @interface Rep { String value(); }
