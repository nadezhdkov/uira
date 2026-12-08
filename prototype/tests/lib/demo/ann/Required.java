package demo.ann;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME)
public @interface Required { String name(); int count(); }
