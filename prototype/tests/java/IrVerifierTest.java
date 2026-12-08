import java.util.*;
import uirac.*;

/** The verifier must accept what the checker builds (every other test compiles through it) and reject each way an IR can be wrong. */
public final class IrVerifierTest {
    static int passed, failed;
    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    static final Ty STR = Ty.STRING, NSTR = new Ty.Ref("java/lang/String", true), INT = Ty.Prim.INT, BOOL = Ty.Prim.BOOL, UNIT = Ty.Prim.UNIT;

    static Ir.File file(Ty ret, List<Ir.Param> ps, Ir.Stmt... body) {
        return new Ir.File("t", "TFile", List.of(new Ir.Fn("", "f", ps, ret, List.of(body))));
    }
    static Ir.Lit i(int v) { return new Ir.Lit(v, INT); }
    static Ir.Param p(String n, Ty t) { return new Ir.Param(n, t); }

    static void rejects(String what, String fragment, Ir.File f) {
        List<String> problems = IrVerifier.verify(f);
        that(problems.stream().anyMatch(s -> s.contains(fragment)), what + ": expected a problem containing `" + fragment + "`, got " + problems);
    }

    public static void main(String[] a) {
        // Valid programs, so a verifier that rejects everything cannot pass.
        that(IrVerifier.verify(file(INT, List.of(p("x", INT)), new Ir.Return(new Ir.Bin("+", new Ir.Local("x", 0, INT), i(1), INT)))).isEmpty(), "x + 1 is valid");
        that(IrVerifier.verify(file(UNIT, List.of())).isEmpty(), "an empty Unit function is valid");
        that(IrVerifier.verify(file(STR, List.of(p("s", NSTR)),
                new Ir.If(new Ir.Bin("!=", new Ir.Local("s", 0, NSTR), new Ir.Lit(null, Ty.Prim.NULL), BOOL), List.of(new Ir.Return(new Ir.Local("s", 0, STR))), List.of()),
                new Ir.Return(new Ir.Lit("d", STR)))).isEmpty(), "`s != null { return s }` proves s in its branch");
        that(IrVerifier.verify(file(STR, List.of(p("s", NSTR)),
                new Ir.If(new Ir.Bin("==", new Ir.Local("s", 0, NSTR), new Ir.Lit(null, Ty.Prim.NULL), BOOL), List.of(new Ir.Return(new Ir.Lit("none", STR))), List.of()),
                new Ir.Return(new Ir.Local("s", 0, STR)))).isEmpty(), "a ?String narrowed to String after a null check is valid");

        rejects("a narrowing nothing proves", "nothing proves", file(STR, List.of(p("s", NSTR)), new Ir.Return(new Ir.Local("s", 0, STR))));
        rejects("a narrowing proved in the wrong branch", "nothing proves", file(STR, List.of(p("s", NSTR)),
                new Ir.If(new Ir.Bin("==", new Ir.Local("s", 0, NSTR), new Ir.Lit(null, Ty.Prim.NULL), BOOL), List.of(new Ir.Return(new Ir.Local("s", 0, STR))), List.of()),
                new Ir.Return(new Ir.Lit("x", STR))));
        rejects("a narrowing after an if whose null branch does not return", "nothing proves", file(STR, List.of(p("s", NSTR)),
                new Ir.If(new Ir.Bin("==", new Ir.Local("s", 0, NSTR), new Ir.Lit(null, Ty.Prim.NULL), BOOL), List.of(new Ir.Do(i(1))), List.of()),
                new Ir.Return(new Ir.Local("s", 0, STR))));
        Ty obj = new Ty.Ref("java/lang/Object", false);
        // Java arrays (M2 PR 19): a non-null element is always read with a check, because Java can store null in any array.
        Ty.Ref sarr = Ty.array(STR, false), iarr = Ty.array(INT, false);
        Ir.Expr xs = new Ir.Local("xs", 0, sarr), ys = new Ir.Local("ys", 0, iarr);
        that(IrVerifier.verify(file(STR, List.of(p("xs", sarr)), new Ir.Return(new Ir.ArrayGet(xs, i(0), STR, true)))).isEmpty(), "a checked String element is valid");
        that(IrVerifier.verify(file(INT, List.of(p("ys", iarr)), new Ir.Return(new Ir.ArrayGet(ys, i(0), INT, false)))).isEmpty(), "an int element is valid");
        that(IrVerifier.verify(file(UNIT, List.of(p("xs", sarr)), new Ir.Do(new Ir.ArraySet(xs, i(0), new Ir.Lit("s", STR))))).isEmpty(), "storing a String is valid");
        that(IrVerifier.verify(file(UNIT, List.of(), new Ir.Do(new Ir.NewArray(sarr, List.of(new Ir.Lit("a", STR), new Ir.Lit("b", STR)))))).isEmpty(), "a new String[] of two Strings is valid");
        rejects("an int[] typed as holding Longs", "does not match its descriptor", file(UNIT, List.of(), new Ir.Do(new Ir.ArrayGet(new Ir.Local("zs", 0, new Ty.Ref("[I", false, List.of(Ty.Prim.LONG), false)), i(0), Ty.Prim.LONG, false))));
        rejects("a String[] typed as holding Ints", "does not match its descriptor", file(UNIT, List.of(), new Ir.Do(new Ir.NewArray(new Ty.Ref("[Ljava/lang/String;", false, List.of(INT), false), List.of(i(1))))));
        rejects("a non-null array element read without a check", "without a check", file(STR, List.of(p("xs", sarr)), new Ir.Return(new Ir.ArrayGet(xs, i(0), STR, false))));
        rejects("a nullable array element marked checked", "is `checked`", file(NSTR, List.of(p("xs", sarr)), new Ir.Return(new Ir.ArrayGet(xs, i(0), NSTR, true))));
        rejects("a primitive array element marked checked", "is `checked`", file(INT, List.of(p("ys", iarr)), new Ir.Return(new Ir.ArrayGet(ys, i(0), INT, true))));
        rejects("an array index that is a String", "index that is not an Int", file(STR, List.of(p("xs", sarr)), new Ir.Return(new Ir.ArrayGet(xs, new Ir.Lit("0", STR), STR, true))));
        rejects("an element read as another type", "read as", file(INT, List.of(p("xs", sarr)), new Ir.Return(new Ir.ArrayGet(xs, i(0), INT, false))));
        rejects("array-length of a nullable array", "array-length of", file(INT, List.of(p("xs", Ty.array(STR, true))), new Ir.Return(new Ir.ArrayLen(new Ir.Local("xs", 0, Ty.array(STR, true))))));
        rejects("array-get of a String", "array-get of", file(STR, List.of(p("s", STR)), new Ir.Return(new Ir.ArrayGet(new Ir.Local("s", 0, STR), i(0), STR, true))));
        rejects("a String stored in an int[]", "stored in", file(UNIT, List.of(p("ys", iarr)), new Ir.Do(new Ir.ArraySet(ys, i(0), new Ir.Lit("s", STR)))));
        rejects("an Int in a new String[]", "stored in", file(UNIT, List.of(), new Ir.Do(new Ir.NewArray(sarr, List.of(i(1))))));
        rejects("a null stored in a String[]", "stored in", file(UNIT, List.of(p("xs", sarr)), new Ir.Do(new Ir.ArraySet(xs, i(0), new Ir.Lit(null, Ty.Prim.NULL)))));

        // Java fields (M2 PR 18).
        that(IrVerifier.verify(file(STR, List.of(), new Ir.Return(new Ir.JavaField(null, "fx/F", "name", "Ljava/lang/String;", STR, true)))).isEmpty(), "a checked static Java field read as String is valid");
        rejects("a checked Java field typed nullable", "is `checked`", file(NSTR, List.of(), new Ir.Return(new Ir.JavaField(null, "fx/F", "name", "Ljava/lang/String;", NSTR, true))));
        rejects("a Java field typed against its descriptor", "but the read has type", file(INT, List.of(), new Ir.Return(new Ir.JavaField(null, "fx/F", "name", "Ljava/lang/String;", INT, false))));
        rejects("a Java instance field read from a nullable receiver", "read from", file(INT, List.of(p("o", new Ty.Ref("fx/F", true))),
                new Ir.Return(new Ir.JavaField(new Ir.Local("o", 0, new Ty.Ref("fx/F", true)), "fx/F", "size", "I", INT, false))));

        rejects("a receiver of another class", "belongs to", file(UNIT, List.of(p("o", obj)),
                new Ir.Do(new Ir.Call("virtual", "java/lang/String", "length", "()I", new Ir.Local("o", 0, obj), List.of(), INT, false))));
        rejects("an Object passed as a String", "argument 0", file(UNIT, List.of(p("o", obj)),
                new Ir.Do(new Ir.Call("static", "java/lang/Integer", "parseInt", "(Ljava/lang/String;)I", null, List.of(new Ir.Local("o", 0, obj)), INT, false))));
        rejects("a List result typed as String", "returns Ljava/util/List;", file(STR, List.of(),
                new Ir.Return(new Ir.Call("static", "java/util/Collections", "emptyList", "()Ljava/util/List;", null, List.of(), STR, true))));
        rejects("a local in main using the slot of args", "belongs to a parameter", new Ir.File("t", "TFile", List.of(new Ir.Fn("", "main", List.of(), UNIT,
                List.of(new Ir.Let("x", 0, INT, i(1)))))));
        rejects("a local in a branch of main using the slot of args", "belongs to a parameter", new Ir.File("t", "TFile", List.of(new Ir.Fn("", "main", List.of(), UNIT,
                List.of(new Ir.If(new Ir.Lit(true, BOOL), List.of(new Ir.Let("x", 0, INT, i(1))), List.of()))))));
        Ir.Expr tru = new Ir.Lit(true, BOOL);
        rejects("break outside a loop", "outside a loop", file(UNIT, List.of(), new Ir.Break()));
        rejects("continue outside a loop", "outside a loop", file(UNIT, List.of(), new Ir.Continue()));
        rejects("a statement after break", "after a `return`", file(UNIT, List.of(),
                new Ir.While(tru, List.of(new Ir.Break(), new Ir.Do(i(1))), List.of())));
        rejects("a var read before it is assigned", "before it is assigned", file(INT, List.of(),
                new Ir.Let("x", 0, INT, null), new Ir.Return(new Ir.Local("x", 0, INT))));
        rejects("a var assigned in one branch only", "before it is assigned", file(INT, List.of(p("c", BOOL)),
                new Ir.Let("x", 1, INT, null),
                new Ir.If(new Ir.Local("c", 0, BOOL), List.of(new Ir.Assign("x", 1, INT, i(1))), List.of()),
                new Ir.Return(new Ir.Local("x", 1, INT))));
        rejects("a var assigned in the else branch only", "before it is assigned", file(INT, List.of(p("c", BOOL)),
                new Ir.Let("x", 1, INT, null),
                new Ir.If(new Ir.Local("c", 0, BOOL), List.of(), List.of(new Ir.Assign("x", 1, INT, i(1)))),
                new Ir.Return(new Ir.Local("x", 1, INT))));
        rejects("a var assigned only inside a loop", "before it is assigned", file(INT, List.of(),
                new Ir.Let("x", 0, INT, null),
                new Ir.While(new Ir.Lit(false, BOOL), List.of(new Ir.Assign("x", 0, INT, i(1))), List.of()),
                new Ir.Return(new Ir.Local("x", 0, INT))));
        rejects("an assignment of the wrong type", "assigned", file(UNIT, List.of(),
                new Ir.Let("x", 0, INT, i(1)), new Ir.Assign("x", 0, INT, new Ir.Lit("s", STR))));
        rejects("an assignment to a slot nobody declared", "not in scope", file(UNIT, List.of(), new Ir.Assign("x", 5, INT, i(1))));
        rejects("a narrowing kept after an assignment of null", "nothing proves", file(INT, List.of(p("s", NSTR)),
                new Ir.If(new Ir.Bin("==", new Ir.Local("s", 0, NSTR), new Ir.Lit(null, Ty.Prim.NULL), BOOL), List.of(new Ir.Return(i(0))), List.of()),
                new Ir.Assign("s", 0, NSTR, new Ir.Lit(null, Ty.Prim.NULL)),
                new Ir.Return(new Ir.Call("virtual", "java/lang/String", "length", "()I", new Ir.Local("s", 0, STR), List.of(), INT, false))));
        rejects("a narrowing kept into a loop that assigns null", "nothing proves", file(INT, List.of(p("s", NSTR)),
                new Ir.If(new Ir.Bin("==", new Ir.Local("s", 0, NSTR), new Ir.Lit(null, Ty.Prim.NULL), BOOL), List.of(new Ir.Return(i(0))), List.of()),
                new Ir.While(tru, List.of(
                        new Ir.Do(new Ir.Call("virtual", "java/lang/String", "length", "()I", new Ir.Local("s", 0, STR), List.of(), INT, false)),
                        new Ir.Assign("s", 0, NSTR, new Ir.Lit(null, Ty.Prim.NULL))), List.of()),
                new Ir.Return(i(1))));
        rejects("a function that can leave a loop with break and has no return", "can end without a return", file(INT, List.of(),
                new Ir.While(tru, List.of(new Ir.Break()), List.of())));
        that(IrVerifier.verify(file(INT, List.of(), new Ir.While(tru, List.of(new Ir.Return(i(1))), List.of()))).isEmpty(),
                "`while true` without a break ends the function");
        that(IrVerifier.verify(file(INT, List.of(p("c", BOOL)), new Ir.Let("x", 1, INT, null),
                new Ir.If(new Ir.Local("c", 0, BOOL), List.of(new Ir.Assign("x", 1, INT, i(1))), List.of(new Ir.Assign("x", 1, INT, i(2)))),
                new Ir.Return(new Ir.Local("x", 1, INT)))).isEmpty(), "a var assigned in both branches can be read");
        that(IrVerifier.verify(file(UNIT, List.of(), new Ir.Let("i", 0, INT, i(0)),
                new Ir.While(new Ir.Bin("<", new Ir.Local("i", 0, INT), i(3), BOOL), List.of(new Ir.Continue()),
                        List.of(new Ir.Assign("i", 0, INT, new Ir.Bin("+", new Ir.Local("i", 0, INT), i(1), INT)))))).isEmpty(), "a loop with continue and a step");
        Ty pt = new Ty.Ref("t/P", false);
        rejects("new with the wrong argument count", "takes 2 arguments", file(UNIT, List.of(),
                new Ir.Do(new Ir.New("t/P", "(II)V", List.of(i(1)), pt))));
        rejects("new with a String for an Int", "argument 0 of `new t/P`", file(UNIT, List.of(),
                new Ir.Do(new Ir.New("t/P", "(I)V", List.of(new Ir.Lit("s", STR)), pt))));
        rejects("new typed as another class", "has type", file(UNIT, List.of(),
                new Ir.Do(new Ir.New("t/P", "(I)V", List.of(i(1)), STR))));
        rejects("new typed nullable", "has type", file(UNIT, List.of(),
                new Ir.Do(new Ir.New("t/P", "(I)V", List.of(i(1)), new Ty.Ref("t/P", true)))));
        that(IrVerifier.verify(file(UNIT, List.of(), new Ir.Do(new Ir.Print(new Ir.New("t/P", "(I)V", List.of(i(1)), pt), true)))).isEmpty(),
                "a record can be printed (through toString)");
        Ty sh = new Ty.Ref("t/S", false);
        Ir.Expr scr = new Ir.Local("s", 0, sh);
        Ir.MatchArm circle = new Ir.MatchArm("t/S$Circle", List.of(new Ir.Binding(2, "r", INT, "r")), new Ir.Local("r", 2, INT));
        Ir.MatchArm empty = new Ir.MatchArm("t/S$Empty", List.of(), i(0));
        Ir.MatchArm wild = new Ir.MatchArm(null, List.of(), i(9));
        that(IrVerifier.verify(file(INT, List.of(p("s", sh)), new Ir.Return(new Ir.Match(scr, 1, List.of(circle, empty), INT)))).isEmpty(), "a match with a binding");
        that(IrVerifier.verify(file(INT, List.of(p("s", sh)), new Ir.Return(new Ir.Match(scr, 1, List.of(circle, wild), INT)))).isEmpty(), "a match with a `_` arm");
        rejects("a match on a nullable value", "`match` on", file(INT, List.of(p("s", new Ty.Ref("t/S", true))),
                new Ir.Return(new Ir.Match(new Ir.Local("s", 0, new Ty.Ref("t/S", true)), 1, List.of(wild), INT))));
        rejects("an arm of another class", "is not a variant of", file(INT, List.of(p("s", sh)),
                new Ir.Return(new Ir.Match(scr, 1, List.of(new Ir.MatchArm("t/Other$X", List.of(), i(1)), wild), INT))));
        rejects("two arms for one variant", "two arms", file(INT, List.of(p("s", sh)),
                new Ir.Return(new Ir.Match(scr, 1, List.of(empty, empty, wild), INT))));
        rejects("an arm after the wildcard", "after the `_` arm", file(INT, List.of(p("s", sh)),
                new Ir.Return(new Ir.Match(scr, 1, List.of(wild, empty), INT))));
        rejects("an arm of the wrong type", "in a `match` of type", file(INT, List.of(p("s", sh)),
                new Ir.Return(new Ir.Match(scr, 1, List.of(new Ir.MatchArm(null, List.of(), new Ir.Lit("x", STR))), INT))));
        rejects("a binding on a live slot", "live slot", file(INT, List.of(p("s", sh)),
                new Ir.Return(new Ir.Match(scr, 1, List.of(new Ir.MatchArm("t/S$Circle", List.of(new Ir.Binding(0, "r", INT, "r")), i(1)), wild), INT))));
        rejects("a match temporary on a parameter slot", "live slot", file(INT, List.of(p("s", sh)),
                new Ir.Return(new Ir.Match(scr, 0, List.of(wild), INT))));
        rejects("a binding read outside its arm", "not in scope", file(INT, List.of(p("s", sh)),
                new Ir.Do(new Ir.Match(scr, 1, List.of(circle, wild), INT)), new Ir.Return(new Ir.Local("r", 2, INT))));
        rejects("an instance typed as another class", "instance of", file(UNIT, List.of(),
                new Ir.Do(new Ir.Instance("t/S$Empty", STR))));
        Ty ca = new Ty.Ref("t/A", false), cb = new Ty.Ref("t/B", false);
        Ir.Local self = new Ir.Local("this", 0, ca);
        Ir.Stmt sup = new Ir.SuperInit("java/lang/Object", "()V", List.of());
        java.util.function.Function<List<Ir.Stmt>, Ir.File> ctorFile = body -> new Ir.File("t", "TFile", List.of(), List.of(), List.of(), List.of(new Ir.ClassDef("t/A", "java/lang/Object", true,
                List.of(new Ir.FieldDef("x", INT, false, true)), List.of(new Ir.Fn("", "<init>", List.of(new Ir.Param("this", ca)), UNIT, body)), List.of())));
        that(IrVerifier.verify(ctorFile.apply(List.of(sup, new Ir.SetField(self, "t/A", "x", INT, i(1))))).isEmpty(), "a constructor with super and a field assignment");
        rejects("a constructor without super", "first statement is not `super", ctorFile.apply(List.of(new Ir.SetField(self, "t/A", "x", INT, i(1)))));
        rejects("a constructor whose super is not first", "first statement is not `super", ctorFile.apply(List.of(new Ir.SetField(self, "t/A", "x", INT, i(1)), sup)));
        rejects("a constructor calling the wrong super", "first statement is not `super", ctorFile.apply(List.of(new Ir.SuperInit("t/Other", "()V", List.of()))));
        rejects("a field set to the wrong type", "assigned", ctorFile.apply(List.of(sup, new Ir.SetField(self, "t/A", "x", INT, new Ir.Lit("s", STR)))));
        rejects("a field of another class", "assigned on", ctorFile.apply(List.of(sup, new Ir.SetField(new Ir.Lit("s", STR), "t/A", "x", INT, i(1)))));
        rejects("a field read on a nullable receiver", "read from", ctorFile.apply(List.of(sup, new Ir.Do(new Ir.Print(new Ir.GetField(new Ir.Lit(null, Ty.Prim.NULL), "t/A", "x", INT), true)))));
        rejects("super with the wrong argument count", "`super` takes", ctorFile.apply(List.of(new Ir.SuperInit("java/lang/Object", "(I)V", List.of()))));
        Ir.File subUse = file(UNIT, List.of(p("b", cb), p("a", ca)), new Ir.Do(new Ir.Call("static", "t/TFile", "g", "(Lt/A;)V", null, List.of(new Ir.Local("b", 0, cb)), UNIT, false)));
        that(IrVerifier.verify(subUse, Map.of("t/B", "t/A")).isEmpty(), "a subclass is accepted where its superclass is expected");
        that(!IrVerifier.verify(subUse, Map.of()).isEmpty(), "and rejected when the hierarchy does not say so");
        Ty ci = new Ty.Ref("t/I", false);
        Ir.Fn imeth = new Ir.Fn("", "m", List.of(new Ir.Param("this", ci)), INT, List.of());
        java.util.function.Function<Ir.Fn, Ir.File> ifaceFile = m -> new Ir.File("t", "TFile", List.of(), List.of(), List.of(), List.of(new Ir.ClassDef("t/I", "java/lang/Object", false, List.of(), List.of(), List.of(m), List.of(), true)));
        that(IrVerifier.verify(ifaceFile.apply(imeth)).isEmpty(), "an interface with an abstract method");
        rejects("an interface method with a body", "has a body", ifaceFile.apply(new Ir.Fn("", "m", List.of(new Ir.Param("this", ci)), INT, List.of(new Ir.Return(i(1))))));
        rejects("an interface method without receiver", "no receiver of the interface type", ifaceFile.apply(new Ir.Fn("", "m", List.of(), INT, List.of())));
        Ir.File viaIface = file(UNIT, List.of(p("a", ca), p("i", ci)), new Ir.Do(new Ir.Call("interface", "t/I", "m", "()I", new Ir.Local("a", 0, ca), List.of(), INT, false)));
        that(IrVerifier.verify(viaIface, Map.of("t/A", "java/lang/Object"), Map.of("t/A", List.of("t/I"))).isEmpty(), "a class that names an interface is accepted where it is expected");
        that(!IrVerifier.verify(viaIface, Map.of("t/A", "java/lang/Object"), Map.of()).isEmpty(), "and rejected when the hierarchy does not name it");
        Ir.Fn annotated = new Ir.Fn("pub", "g", List.of(), UNIT, List.of());
        java.util.function.Function<Ir.Annot, Ir.File> annFile = an -> { Ir.Annotations n = new Ir.Annotations(); n.put(annotated, "", List.of(an));
            return new Ir.File("t", "TFile", List.of(annotated), List.of(), List.of(), List.of(), n); };
        that(IrVerifier.verify(annFile.apply(new Ir.Annot("Lp/Tag;", true, List.of(new Ir.AnnotElem("v", new Ir.AnnotValue('s', "x", null, null)),
                new Ir.AnnotElem("n", new Ir.AnnotValue('[', null, null, List.of(new Ir.AnnotValue('I', 1, null, null)))), new Ir.AnnotElem("l", new Ir.AnnotValue('e', "HI", "Lp/Level;", null)))))).isEmpty(), "a well formed annotation");
        rejects("an annotation type that is not a descriptor", "not a class descriptor", annFile.apply(new Ir.Annot("p/Tag", true, List.of())));
        rejects("an empty class descriptor", "not a class descriptor", annFile.apply(new Ir.Annot("L;", true, List.of())));
        rejects("an element given twice", "twice", annFile.apply(new Ir.Annot("Lp/Tag;", true, List.of(new Ir.AnnotElem("v", new Ir.AnnotValue('s', "x", null, null)), new Ir.AnnotElem("v", new Ir.AnnotValue('s', "y", null, null))))));
        rejects("an Int value that is a String", "not an Integer", annFile.apply(new Ir.Annot("Lp/Tag;", true, List.of(new Ir.AnnotElem("v", new Ir.AnnotValue('I', "x", null, null))))));
        rejects("an enum value without its type", "malformed enum", annFile.apply(new Ir.Annot("Lp/Tag;", true, List.of(new Ir.AnnotElem("v", new Ir.AnnotValue('e', "A", null, null))))));
        rejects("an array without items", "without items", annFile.apply(new Ir.Annot("Lp/Tag;", true, List.of(new Ir.AnnotElem("v", new Ir.AnnotValue('[', null, null, null))))));
        rejects("an unknown value kind", "unknown value kind", annFile.apply(new Ir.Annot("Lp/Tag;", true, List.of(new Ir.AnnotElem("v", new Ir.AnnotValue('?', 1, null, null))))));
        rejects("a slot nobody wrote", "not in scope", file(INT, List.of(), new Ir.Return(new Ir.Local("x", 3, INT))));
        rejects("a local read with another type", "read as", file(INT, List.of(p("s", STR)), new Ir.Return(new Ir.Local("s", 0, INT))));
        rejects("a String narrowed to ?String", "read as", file(NSTR, List.of(p("s", STR)), new Ir.Return(new Ir.Local("s", 0, NSTR))));
        rejects("a ?T returned as T", "returns ?String from a function returning String", file(STR, List.of(p("s", NSTR)), new Ir.Return(new Ir.Local("s", 0, NSTR))));
        rejects("a missing return", "can end without a return", file(INT, List.of()));
        rejects("a return without a value", "without a value", file(INT, List.of(), new Ir.Return(null)));
        rejects("a value returned from Unit", "returning Unit", file(UNIT, List.of(), new Ir.Return(i(1))));
        rejects("code after a return", "after a `return`", file(INT, List.of(), new Ir.Return(i(1)), new Ir.Return(i(2))));
        rejects("a let on a parameter slot", "belongs to a parameter", file(UNIT, List.of(p("x", INT)), new Ir.Let("y", 0, INT, i(1))));
        rejects("a let reusing a live slot", "reuses the live slot", file(UNIT, List.of(), new Ir.Let("x", 0, INT, i(1)), new Ir.Let("y", 0, INT, i(2))));
        rejects("a let with the wrong type", "initialised with", file(UNIT, List.of(), new Ir.Let("x", 0, INT, new Ir.Lit("s", STR))));
        rejects("a literal whose type lies", "has type", file(UNIT, List.of(), new Ir.Do(new Ir.Lit("s", INT))));
        rejects("an if on an Int", "not Bool", file(UNIT, List.of(), new Ir.If(i(1), List.of(), List.of())));
        rejects("+ on Bool", "is not T, T -> T", file(UNIT, List.of(), new Ir.Do(new Ir.Bin("+", new Ir.Lit(true, BOOL), i(1), INT))));
        rejects("Int + Long without a widening", "is not T, T -> T", file(UNIT, List.of(), new Ir.Do(new Ir.Bin("+", i(1), new Ir.Lit(2L, Ty.Prim.LONG), Ty.Prim.LONG))));
        rejects("a Long sum typed Int", "is not T, T -> T", file(UNIT, List.of(), new Ir.Do(new Ir.Bin("+", new Ir.Lit(1L, Ty.Prim.LONG), new Ir.Lit(2L, Ty.Prim.LONG), INT))));
        rejects("a widening of a Long", "not an Int", file(UNIT, List.of(), new Ir.Do(new Ir.Widen(new Ir.Lit(1L, Ty.Prim.LONG)))));
        rejects("an Int let on the second slot of a Long", "overlaps a `Long`", file(UNIT, List.of(), new Ir.Let("a", 0, Ty.Prim.LONG, new Ir.Lit(1L, Ty.Prim.LONG)), new Ir.Let("b", 1, INT, i(2))));
        rejects("a Long let over a live Int", "reuses the live slot", file(UNIT, List.of(), new Ir.Let("a", 1, INT, i(2)), new Ir.Let("b", 0, Ty.Prim.LONG, new Ir.Lit(1L, Ty.Prim.LONG))));
        rejects("a cast of an Int", "a cast between", file(UNIT, List.of(), new Ir.Do(new Ir.Cast(i(1), STR))));
        rejects("a cast of a nullable to a non-null", "non-null", file(UNIT, List.of(new Ir.Param("p", new Ty.Ref("java/lang/String", true))), new Ir.Do(new Ir.Cast(new Ir.Local("p", 0, new Ty.Ref("java/lang/String", true)), STR))));
        rejects("a let of [String] initialised with [Int]", "initialised with", file(UNIT, List.of(), new Ir.Let("x", 0, Ty.list(STR), new Ir.Call("virtual", "uira/rt/ListBuilder", "build", "()Ljava/util/List;", new Ir.New("uira/rt/ListBuilder", "()V", List.of(), new Ty.Ref("uira/rt/ListBuilder", false)), List.of(), Ty.list(INT), false))));
        rejects("an if-expression on an Int", "not Bool", file(INT, List.of(), new Ir.Return(new Ir.IfExpr(i(1), i(1), i(2), INT))));
        rejects("an if-expression whose branch lies", "the `else` of an `if`", file(INT, List.of(), new Ir.Return(new Ir.IfExpr(new Ir.Lit(true, BOOL), i(1), new Ir.Lit("s", STR), INT))));
        rejects("a let-in over a live slot", "reuses the live slot", file(UNIT, List.of(), new Ir.Let("a", 0, INT, i(1)), new Ir.Do(new Ir.LetIn("b", 0, INT, i(2), i(3)))));
        rejects("a let-in initialised with the wrong type", "initialised with", file(UNIT, List.of(), new Ir.Do(new Ir.LetIn("b", 0, INT, new Ir.Lit("s", STR), i(3)))));
        Ty maybeStr = new Ty.Ref("java/lang/String", true);
        Ir.Param nullableP = new Ir.Param("p", maybeStr);
        Ir.Expr pNull = new Ir.Local("p", 0, maybeStr), pNonNull = new Ir.Local("p", 0, STR);
        Ir.Expr pNotNull = new Ir.Bin("!=", pNull, new Ir.Lit(null, Ty.Prim.NULL), BOOL);
        rejects("a nullable read as non-null in the wrong branch of an if-expression", "nothing proves", file(STR, List.of(nullableP),
                new Ir.Return(new Ir.IfExpr(pNotNull, new Ir.Lit("a", STR), pNonNull, STR))));
        rejects("a nullable read as non-null after an if-expression", "nothing proves", file(STR, List.of(nullableP),
                new Ir.Do(new Ir.IfExpr(pNotNull, pNonNull, new Ir.Lit("b", STR), STR)), new Ir.Return(pNonNull)));
        rejects("a nullable read as non-null inside a let-in without a test", "nothing proves", file(STR, List.of(nullableP),
                new Ir.Return(new Ir.LetIn("q", 1, STR, new Ir.Lit("a", STR), pNonNull))));
        that(IrVerifier.verify(file(STR, List.of(nullableP),
                new Ir.Return(new Ir.IfExpr(pNotNull, new Ir.LetIn("q", 1, STR, pNonNull, new Ir.Local("q", 1, STR)), new Ir.Lit("none", STR), STR)))).isEmpty(),
                "a nullable read as non-null in the branch of its test, through a let-in, is valid");
        Ty viewOfInt = Ty.list(INT), mutOfInt = new Ty.Ref("java/util/List", false, List.of(INT), false);
        rejects("a read-only list stored as a MutList", "initialised with", file(UNIT, List.of(p("v", viewOfInt)), new Ir.Let("m", 1, mutOfInt, new Ir.Local("v", 0, viewOfInt))));
        that(IrVerifier.verify(file(UNIT, List.of(p("m", mutOfInt)), new Ir.Let("v", 1, viewOfInt, new Ir.Local("m", 0, mutOfInt)))).isEmpty(), "a MutList may be seen as a read-only list");
        rejects("a Long literal holding an Integer", "has type", file(UNIT, List.of(), new Ir.Do(new Ir.Lit(1, Ty.Prim.LONG))));
        rejects("comparing Int with a String", "compares", file(UNIT, List.of(), new Ir.Do(new Ir.Bin("==", i(1), new Ir.Lit("s", STR), BOOL))));
        rejects("an operator that does not exist", "unknown operator", file(UNIT, List.of(), new Ir.Do(new Ir.Bin("**", i(1), i(2), INT))));
        rejects("a virtual call with no receiver", "has no receiver", file(UNIT, List.of(),
                new Ir.Do(new Ir.Call("virtual", "java/lang/String", "length", "()I", null, List.of(), INT, false))));
        rejects("a static call with a receiver", "has a receiver", file(UNIT, List.of(p("s", STR)),
                new Ir.Do(new Ir.Call("static", "java/lang/Integer", "parseInt", "(Ljava/lang/String;)I", new Ir.Local("s", 0, STR), List.of(new Ir.Local("s", 0, STR)), INT, false))));
        rejects("a call on a ?String", "can be null", file(UNIT, List.of(p("s", NSTR)),
                new Ir.Do(new Ir.Call("virtual", "java/lang/String", "length", "()I", new Ir.Local("s", 0, NSTR), List.of(), INT, false))));
        rejects("a call with the wrong number of arguments", "takes 1 arguments", file(UNIT, List.of(),
                new Ir.Do(new Ir.Call("static", "java/lang/Integer", "parseInt", "(Ljava/lang/String;)I", null, List.of(), INT, false))));
        rejects("an argument of the wrong kind", "argument 0", file(UNIT, List.of(),
                new Ir.Do(new Ir.Call("static", "java/lang/Integer", "parseInt", "(Ljava/lang/String;)I", null, List.of(i(1)), INT, false))));
        rejects("a call whose type is not its descriptor's", "returns I", file(UNIT, List.of(),
                new Ir.Do(new Ir.Call("static", "java/lang/Integer", "parseInt", "(Ljava/lang/String;)I", null, List.of(new Ir.Lit("1", STR)), STR, false))));
        rejects("checked on a primitive", "checked", file(UNIT, List.of(),
                new Ir.Do(new Ir.Call("static", "java/lang/Integer", "parseInt", "(Ljava/lang/String;)I", null, List.of(new Ir.Lit("1", STR)), INT, true))));
        rejects("a parameter of type Unit", "parameter `u`", file(UNIT, List.of(p("u", UNIT))));

        System.out.println("IrVerifierTest: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
