package demo.gen;

/** Field resolution (JVMS 5.4.3.2): `FieldC.X` is this `X`, found through `FieldI` before the superclass `FieldB`. Not a constant: null. */
public interface FieldJ {
    String X = Generic.nothing();
}
