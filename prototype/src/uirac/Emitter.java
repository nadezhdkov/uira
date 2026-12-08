package uirac;

import java.lang.classfile.*;
import java.lang.classfile.TypeAnnotation.*;
import java.lang.classfile.attribute.InnerClassInfo;
import java.lang.classfile.attribute.InnerClassesAttribute;
import java.lang.classfile.attribute.NestHostAttribute;
import java.lang.classfile.attribute.NestMembersAttribute;
import java.lang.classfile.attribute.PermittedSubclassesAttribute;
import java.lang.classfile.attribute.RecordAttribute;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeInvisibleParameterAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleParameterAnnotationsAttribute;
import java.lang.classfile.attribute.RecordComponentInfo;
import java.lang.classfile.attribute.RuntimeVisibleTypeAnnotationsAttribute;
import java.lang.constant.*;
import java.lang.reflect.AccessFlag;
import java.util.*;

/** Writes the class file of ADR 0002: Java 21 (version 65), one static method per function, frames computed by the library. */
public final class Emitter {
    static final ClassDesc NULLABLE = ClassDesc.of("uira.rt.Nullable"), NONNULL = ClassDesc.of("uira.rt.NonNull"), BOUNDARY = ClassDesc.of("uira.rt.Boundary"),
            RESULT = ClassDesc.of("uira.rt.Result"), UNIT_CLASS = ClassDesc.of("uira.rt.Unit");
    static final ClassDesc OBJECT = ConstantDescs.CD_Object, STRING = ConstantDescs.CD_String, INTS = ClassDesc.of("uira.rt.Ints"), LONGS = ClassDesc.of("uira.rt.Longs"), PANIC = ClassDesc.of("uira.rt.Panic");
    static final ClassDesc SYSTEM = ClassDesc.of("java.lang.System"), PRINT_STREAM = ClassDesc.of("java.io.PrintStream");

    private Emitter() {}

    /** What the declarations of the file being written carry (set by `emitAll` and `emit`). */
    private static Ir.Annotations NOTES = new Ir.Annotations();

    private static AnnotationValue toValue(Ir.AnnotValue v) {
        return switch (v.kind()) {
            case 'I' -> AnnotationValue.ofInt((Integer) v.v());
            case 'Z' -> AnnotationValue.ofBoolean((Boolean) v.v());
            case 's' -> AnnotationValue.ofString((String) v.v());
            case 'e' -> AnnotationValue.ofEnum(ClassDesc.ofDescriptor(v.enumDesc()), (String) v.v());
            default -> AnnotationValue.ofArray(v.items().stream().map(Emitter::toValue).toList());
        };
    }

    private static Annotation toAnnotation(Ir.Annot a) {
        return Annotation.of(ClassDesc.ofDescriptor(a.desc()), a.elems().stream().map(e -> AnnotationElement.of(e.name(), toValue(e.value()))).toList());
    }

    /** The annotation attributes for `as`: RUNTIME ones visible, CLASS ones invisible. */
    private static List<Attribute<?>> annotAttrs(List<Ir.Annot> as) {
        List<Attribute<?>> out = new ArrayList<>();
        List<Annotation> vis = as.stream().filter(Ir.Annot::visible).map(Emitter::toAnnotation).toList();
        List<Annotation> inv = as.stream().filter(a -> !a.visible()).map(Emitter::toAnnotation).toList();
        if (!vis.isEmpty()) out.add(RuntimeVisibleAnnotationsAttribute.of(vis));
        if (!inv.isEmpty()) out.add(RuntimeInvisibleAnnotationsAttribute.of(inv));
        return out;
    }

    @SuppressWarnings("unchecked")
    private static <E extends ClassFileElement, B extends ClassFileBuilder<E, B>> void annots(B b, List<Ir.Annot> as) {
        for (Attribute<?> a : annotAttrs(as)) b.with((E) a);
    }

    /** `@Tag` on parameters: one list per parameter, visible and invisible apart. `slot` is "" except for a record's canonical constructor ("ctor"). */
    private static void paramAnnots(MethodBuilder mb, List<Ir.Param> ps, String slot) {
        List<List<Annotation>> vis = new ArrayList<>(), inv = new ArrayList<>();
        boolean anyVis = false, anyInv = false;
        for (Ir.Param p : ps) {
            List<Ir.Annot> as = NOTES.get(p, slot);
            List<Annotation> v = as.stream().filter(Ir.Annot::visible).map(Emitter::toAnnotation).toList(), i = as.stream().filter(a -> !a.visible()).map(Emitter::toAnnotation).toList();
            vis.add(v); inv.add(i);
            anyVis |= !v.isEmpty(); anyInv |= !i.isEmpty();
        }
        if (anyVis) mb.with(RuntimeVisibleParameterAnnotationsAttribute.of(vis));
        if (anyInv) mb.with(RuntimeInvisibleParameterAnnotationsAttribute.of(inv));
    }

    /** The class-file writer; frames of code that joins two program classes need to know the program's hierarchy (set by `emitAll`). */
    private static ClassFile CF = ClassFile.of();

    /** Every class of a file: its file class, its records, enums and classes, by internal name. `superOf` is the hierarchy of the whole program. */
    public static Map<String, byte[]> emitAll(Ir.File f, Map<String, String> superOf) { return emitAll(f, superOf, Set.of()); }

    public static Map<String, byte[]> emitAll(Ir.File f, Map<String, String> superOf, Set<String> interfaces) {
        Map<ClassDesc, ClassDesc> supers = new HashMap<>();
        for (var e : superOf.entrySet()) supers.put(ClassDesc.ofInternalName(e.getKey()), ClassDesc.ofInternalName(e.getValue()));
        CF = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(ClassHierarchyResolver.of(interfaces.stream().map(ClassDesc::ofInternalName).toList(), supers).orElse(ClassHierarchyResolver.defaultResolver())));
        return emitAll(f);
    }

    /** Every class of a file: its file class and one class per record, enum variant and class, by internal name. */
    public static Map<String, byte[]> emitAll(Ir.File f) {
        NOTES = f.notes();
        Map<String, byte[]> out = new LinkedHashMap<>();
        for (Ir.ClassDef c : f.classes()) out.put(c.cls(), emitClass(c, f));
        out.put((f.pkg().isEmpty() ? "" : f.pkg().replace('.', '/') + "/") + f.className(), emit(f));
        for (Ir.RecordDef r : f.records()) out.put(r.cls(), emitRecord(r));
        for (Ir.EnumDef e : f.enums()) {
            out.put(e.cls(), emitEnum(e));
            for (Ir.VariantDef v : e.variants()) out.put(v.cls(), emitVariant(e, v));
        }
        return out;
    }

    private static String getter(Ir.FieldDef fd) { return (fd.ty() == Ty.Prim.BOOL ? "is" : "get") + Character.toUpperCase(fd.name().charAt(0)) + fd.name().substring(1); }

    /**
     * A class: `final` unless `open`, private fields (type markers on them), public accessors for `pub` fields (`getX` / `isX`, and `setX` for a
     * `var`), constructors and instance methods. Slot 0 of every constructor and method is `this`.
     */
    private static byte[] emitClass(Ir.ClassDef cd, Ir.File f) {
        ClassDesc self = ClassDesc.ofInternalName(cd.cls()), sup = ClassDesc.ofInternalName(cd.superCls());
        if (cd.iface()) return CF.build(self, cb -> {
            cb.withVersion(65, 0);
            cb.withFlags(AccessFlag.PUBLIC, AccessFlag.INTERFACE, AccessFlag.ABSTRACT);
            annots(cb, NOTES.get(cd, ""));
            cb.withSuperclass(sup);
            for (Ir.Fn m : cd.methods()) {
                List<Ir.Param> ps = m.params().subList(1, m.params().size());
                cb.withMethod(m.name(), MethodTypeDesc.of(desc(m.ret()), ps.stream().map(p -> desc(p.ty())).toArray(ClassDesc[]::new)), ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT, mb -> {
                    annots(mb, NOTES.get(m, ""));
                    paramAnnots(mb, ps, "");
                    List<TypeAnnotation> marks = new ArrayList<>();
                    if (m.ret() instanceof Ty.Ref) marks.add(mark(m.ret(), TargetInfo.ofMethodReturn()));
                    for (int k = 0; k < ps.size(); k++) if (ps.get(k).ty() instanceof Ty.Ref) marks.add(mark(ps.get(k).ty(), TargetInfo.ofMethodFormalParameter(k)));
                    if (!marks.isEmpty()) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(marks));
                });
            }
        });
        return CF.build(self, cb -> {
            cb.withVersion(65, 0);
            cb.withInterfaceSymbols(cd.ifaces().stream().map(ClassDesc::ofInternalName).toList());
            annots(cb, NOTES.get(cd, ""));
            if (cd.open()) cb.withFlags(AccessFlag.PUBLIC, AccessFlag.SUPER); else cb.withFlags(AccessFlag.PUBLIC, AccessFlag.FINAL, AccessFlag.SUPER);
            cb.withSuperclass(sup);
            for (Ir.FieldDef fd : cd.fields()) {
                cb.withField(fd.name(), desc(fd.ty()), fb -> {
                    if (fd.mutable()) fb.withFlags(AccessFlag.PRIVATE); else fb.withFlags(AccessFlag.PRIVATE, AccessFlag.FINAL);
                    annots(fb, NOTES.get(fd, ""));
                    if (fd.ty() instanceof Ty.Ref) fb.with(RuntimeVisibleTypeAnnotationsAttribute.of(mark(fd.ty(), TargetInfo.ofField())));
                });
                if (!fd.pub()) continue;
                cb.withMethod(getter(fd), MethodTypeDesc.of(desc(fd.ty())), ClassFile.ACC_PUBLIC, mb -> {
                    if (fd.ty() instanceof Ty.Ref) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(mark(fd.ty(), TargetInfo.ofMethodReturn())));
                    mb.withCode(c -> {
                        c.aload(0).getfield(self, fd.name(), desc(fd.ty()));
                        if (fd.lateRead()) {          // a Java constructor, or deserialization, may call this before the field was set
                            c.dup().loadConstant(self.displayName().substring(self.displayName().lastIndexOf('.') + 1).replace('$', '.') + "." + fd.name() + ": read before the constructor set it");
                            c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                        }
                        if (fd.ty() instanceof Ty.Ref) c.areturn(); else c.ireturn();
                    });
                });
                if (fd.mutable()) cb.withMethod("set" + Character.toUpperCase(fd.name().charAt(0)) + fd.name().substring(1), MethodTypeDesc.of(ConstantDescs.CD_void, desc(fd.ty())), ClassFile.ACC_PUBLIC, mb -> {
                    if (fd.ty() instanceof Ty.Ref) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(mark(fd.ty(), TargetInfo.ofMethodFormalParameter(0))));
                    mb.withCode(c -> {
                        if (fd.ty() instanceof Ty.Ref r && !r.nullable()) {
                            c.aload(1).loadConstant(cd.cls().replace('/', '.') + ".set" + Character.toUpperCase(fd.name().charAt(0)) + fd.name().substring(1) + "(" + fd.name() + ")");
                            c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                        }
                        c.aload(0);
                        if (fd.ty() instanceof Ty.Ref) c.aload(1); else c.iload(1);
                        c.putfield(self, fd.name(), desc(fd.ty())).return_();
                    });
                });
            }
            for (Ir.Fn k : cd.ctors()) instanceMember(cb, self, f, k, "<init>", ClassFile.ACC_PUBLIC);
            for (Ir.Fn m : cd.methods()) instanceMember(cb, self, f, m, m.name(), m.vis().equals("private") ? ClassFile.ACC_PRIVATE : ClassFile.ACC_PUBLIC);
        });
    }

    /** A constructor or an instance method: `fn.params()[0]` is `this`; a non-null parameter is checked on entry because Java can pass null. */
    private static void instanceMember(ClassBuilder cb, ClassDesc self, Ir.File f, Ir.Fn fn, String name, int flags) {
        List<Ir.Param> ps = fn.params().subList(1, fn.params().size());
        MethodTypeDesc mt = MethodTypeDesc.of(desc(fn.ret()), ps.stream().map(p -> desc(p.ty())).toArray(ClassDesc[]::new));
        cb.withMethod(name, mt, flags, mb -> {
            annots(mb, NOTES.get(fn, ""));
            paramAnnots(mb, ps, "");
            List<TypeAnnotation> marks = new ArrayList<>();
            if (fn.ret() instanceof Ty.Ref) marks.add(mark(fn.ret(), TargetInfo.ofMethodReturn()));
            for (int k = 0; k < ps.size(); k++) if (ps.get(k).ty() instanceof Ty.Ref) marks.add(mark(ps.get(k).ty(), TargetInfo.ofMethodFormalParameter(k)));
            if (!marks.isEmpty()) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(marks));
            mb.withCode(c -> {
                Deque<Label[]> loops = new ArrayDeque<>();
                for (int k = 0; k < ps.size(); k++) {
                    if (ps.get(k).ty() instanceof Ty.Ref r && !r.nullable()) {
                        // the check comes after `super(...)` would be wrong for a constructor: it must stop null before anything runs
                        c.aload(slotOf(ps, k, 1)).loadConstant(self.packageName().isEmpty() ? self.displayName() + "." + name + "(" + ps.get(k).name() + ")" : self.packageName() + "." + self.displayName() + "." + name + "(" + ps.get(k).name() + ")");
                        c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                    }
                }
                for (Ir.Stmt s : fn.body()) stmt(c, self, f, fn, s, loops);
                if (fn.ret() == Ty.Prim.UNIT) c.return_();
            });
        });
    }

    private static final int NESTED = ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC | ClassFile.ACC_FINAL;

    /** An enum is a sealed abstract class (`PermittedSubclasses`) with one final nested class per variant (ADR 0002). */
    private static byte[] emitEnum(Ir.EnumDef e) {
        ClassDesc self = ClassDesc.ofInternalName(e.cls());
        List<ClassDesc> variants = e.variants().stream().map(v -> ClassDesc.ofInternalName(v.cls())).toList();
        return CF.build(self, cb -> {
            cb.withVersion(65, 0);
            cb.withFlags(AccessFlag.PUBLIC, AccessFlag.ABSTRACT, AccessFlag.SUPER);
            cb.withSuperclass(OBJECT);
            cb.withMethodBody("<init>", MethodTypeDesc.of(ConstantDescs.CD_void), 0,      // package-private: only the variants extend it
                    c -> c.aload(0).invokespecial(OBJECT, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void)).return_());
            cb.with(PermittedSubclassesAttribute.ofSymbols(variants));
            cb.with(NestMembersAttribute.ofSymbols(variants));
            List<InnerClassInfo> inner = new ArrayList<>();
            for (Ir.VariantDef v : e.variants()) inner.add(InnerClassInfo.of(ClassDesc.ofInternalName(v.cls()), Optional.of(self), Optional.of(v.name()), NESTED));
            cb.with(InnerClassesAttribute.of(inner));
        });
    }

    private static void appendTo(CodeBuilder c, Ty t) {      // the StringBuilder is on the stack, then the value
        c.invokevirtual(ClassDesc.of("java.lang.StringBuilder"), "append", MethodTypeDesc.of(ClassDesc.of("java.lang.StringBuilder"), printed(t)));
    }

    /**
     * A variant: a final nested class with record-like members (it cannot be a real record, it already extends the enum class). A variant with
     * components has a public constructor that rejects null for non-null components, accessors, and hand-written `toString`, `equals`, `hashCode`;
     * one without has a private constructor and `public static final INSTANCE` (matched as a type pattern, not as a constant).
     */
    private static byte[] emitVariant(Ir.EnumDef e, Ir.VariantDef v) {
        ClassDesc self = ClassDesc.ofInternalName(v.cls()), outer = ClassDesc.ofInternalName(e.cls());
        ClassDesc sb = ClassDesc.of("java.lang.StringBuilder"), objects = ClassDesc.of("java.util.Objects");
        return CF.build(self, cb -> {
            cb.withVersion(65, 0);
            cb.withFlags(AccessFlag.PUBLIC, AccessFlag.FINAL, AccessFlag.SUPER);
            cb.withSuperclass(outer);
            cb.with(NestHostAttribute.of(outer));
            cb.with(InnerClassesAttribute.of(InnerClassInfo.of(self, Optional.of(outer), Optional.of(v.name()), NESTED)));
            ClassDesc[] ps = v.comps().stream().map(p -> desc(p.ty())).toArray(ClassDesc[]::new);
            for (Ir.Param p : v.comps())
                cb.withField(p.name(), desc(p.ty()), fb -> {
                    fb.withFlags(AccessFlag.PRIVATE, AccessFlag.FINAL);
                    if (p.ty() instanceof Ty.Ref) fb.with(RuntimeVisibleTypeAnnotationsAttribute.of(mark(p.ty(), TargetInfo.ofField())));
                });
            cb.withMethod("<init>", MethodTypeDesc.of(ConstantDescs.CD_void, ps), v.comps().isEmpty() ? ClassFile.ACC_PRIVATE : ClassFile.ACC_PUBLIC, mb -> {
                List<TypeAnnotation> marks = new ArrayList<>();
                for (int k = 0; k < v.comps().size(); k++) if (v.comps().get(k).ty() instanceof Ty.Ref) marks.add(mark(v.comps().get(k).ty(), TargetInfo.ofMethodFormalParameter(k)));
                if (!marks.isEmpty()) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(marks));
                mb.withCode(c -> {
                    c.aload(0).invokespecial(outer, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void));
                    for (int k = 0; k < v.comps().size(); k++) {
                        Ir.Param p = v.comps().get(k);
                        if (p.ty() instanceof Ty.Ref rr && !rr.nullable()) {
                            c.aload(k + 1).loadConstant(v.cls().replace('/', '.').replace('$', '.') + "(" + p.name() + ")");
                            c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                        }
                        c.aload(0);
                        if (p.ty() instanceof Ty.Ref) c.aload(k + 1); else c.iload(k + 1);
                        c.putfield(self, p.name(), desc(p.ty()));
                    }
                    c.return_();
                });
            });
            if (v.comps().isEmpty()) {
                cb.withField("INSTANCE", self, fb -> fb.withFlags(AccessFlag.PUBLIC, AccessFlag.STATIC, AccessFlag.FINAL));
                cb.withMethodBody("<clinit>", MethodTypeDesc.of(ConstantDescs.CD_void), ClassFile.ACC_STATIC,
                        c -> c.new_(self).dup().invokespecial(self, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void)).putstatic(self, "INSTANCE", self).return_());
                cb.withMethodBody("toString", MethodTypeDesc.of(STRING), ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL, c -> c.loadConstant(v.name()).areturn());
                return;
            }
            for (Ir.Param p : v.comps()) {
                cb.withMethod(p.name(), MethodTypeDesc.of(desc(p.ty())), ClassFile.ACC_PUBLIC, mb -> {
                    if (p.ty() instanceof Ty.Ref) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(mark(p.ty(), TargetInfo.ofMethodReturn())));
                    mb.withCode(c -> {
                        c.aload(0).getfield(self, p.name(), desc(p.ty()));
                        if (p.ty() instanceof Ty.Ref) c.areturn(); else c.ireturn();
                    });
                });
            }
            cb.withMethodBody("toString", MethodTypeDesc.of(STRING), ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL, c -> {      // Circle[radius=2]
                c.new_(sb).dup().invokespecial(sb, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void));
                c.loadConstant(v.name() + "[");
                appendTo(c, Ty.STRING);
                for (int k = 0; k < v.comps().size(); k++) {
                    Ir.Param p = v.comps().get(k);
                    c.loadConstant((k > 0 ? ", " : "") + p.name() + "=");
                    appendTo(c, Ty.STRING);
                    c.aload(0).getfield(self, p.name(), desc(p.ty()));
                    appendTo(c, p.ty());
                }
                c.loadConstant("]");
                appendTo(c, Ty.STRING);
                c.invokevirtual(sb, "toString", MethodTypeDesc.of(STRING)).areturn();
            });
            cb.withMethodBody("equals", MethodTypeDesc.of(ConstantDescs.CD_boolean, OBJECT), ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL, c -> {
                Label notSame = c.newLabel(), isType = c.newLabel(), no = c.newLabel();
                c.aload(0).aload(1).if_acmpne(notSame).iconst_1().ireturn();
                c.labelBinding(notSame);
                c.aload(1).instanceOf(self).ifne(isType).iconst_0().ireturn();
                c.labelBinding(isType);
                c.aload(1).checkcast(self).astore(2);
                for (Ir.Param p : v.comps()) {
                    c.aload(0).getfield(self, p.name(), desc(p.ty())).aload(2).getfield(self, p.name(), desc(p.ty()));
                    if (p.ty() instanceof Ty.Ref) { c.invokestatic(objects, "equals", MethodTypeDesc.of(ConstantDescs.CD_boolean, OBJECT, OBJECT)); c.ifeq(no); }
                    else c.if_icmpne(no);
                }
                c.iconst_1().ireturn();
                c.labelBinding(no);
                c.iconst_0().ireturn();
            });
            cb.withMethodBody("hashCode", MethodTypeDesc.of(ConstantDescs.CD_int), ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL, c -> {
                c.iconst_0();
                for (Ir.Param p : v.comps()) {
                    c.bipush(31).imul();
                    c.aload(0).getfield(self, p.name(), desc(p.ty()));
                    if (p.ty() instanceof Ty.Ref) c.invokestatic(objects, "hashCode", MethodTypeDesc.of(ConstantDescs.CD_int, OBJECT));
                    c.iadd();
                }
                c.ireturn();
            });
        });
    }

    /**
     * A record is a real Java record (ADR 0002): `final`, extends `java.lang.Record`, a `Record` attribute, private final fields, public accessors,
     * the canonical constructor (which stops a Java caller from passing null to a non-null component), and `toString`/`equals`/`hashCode`
     * from `ObjectMethods`, so `Point[x=1, y=2]` is what Java prints too. The nullness markers are copied to the component, the field,
     * the accessor's return and the constructor's parameter (the compiler writes them itself: javac's propagation does not apply).
     */
    private static byte[] emitRecord(Ir.RecordDef r) {
        ClassDesc self = ClassDesc.ofInternalName(r.cls());
        ClassDesc objectMethods = ClassDesc.of("java.lang.runtime.ObjectMethods");
        DirectMethodHandleDesc bootstrap = MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC, objectMethods, "bootstrap",
                MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_MethodHandles_Lookup, ConstantDescs.CD_String, ClassDesc.of("java.lang.invoke.TypeDescriptor"),
                        ConstantDescs.CD_Class, ConstantDescs.CD_String, ConstantDescs.CD_MethodHandle.arrayType()));
        List<ConstantDesc> bsmArgs = new ArrayList<>();
        bsmArgs.add(self);
        bsmArgs.add(String.join(";", r.comps().stream().map(Ir.Param::name).toList()));
        for (Ir.Param p : r.comps()) bsmArgs.add(MethodHandleDesc.ofField(DirectMethodHandleDesc.Kind.GETTER, self, p.name(), desc(p.ty())));
        return CF.build(self, cb -> {
            cb.withVersion(65, 0);
            cb.withFlags(AccessFlag.PUBLIC, AccessFlag.FINAL, AccessFlag.SUPER);
            cb.withSuperclass(ClassDesc.of("java.lang.Record"));
            annots(cb, NOTES.get(r, ""));
            List<RecordComponentInfo> infos = new ArrayList<>();
            ClassDesc[] ps = r.comps().stream().map(p -> desc(p.ty())).toArray(ClassDesc[]::new);
            for (Ir.Param p : r.comps()) {
                cb.withField(p.name(), desc(p.ty()), fb -> {
                    fb.withFlags(AccessFlag.PRIVATE, AccessFlag.FINAL);
                    if (p.ty() instanceof Ty.Ref) fb.with(RuntimeVisibleTypeAnnotationsAttribute.of(mark(p.ty(), TargetInfo.ofField())));
                    annots(fb, NOTES.get(p, "field"));
                });
                List<Attribute<?>> componentAttrs = new ArrayList<>();
                if (p.ty() instanceof Ty.Ref) componentAttrs.add(RuntimeVisibleTypeAnnotationsAttribute.of(mark(p.ty(), TargetInfo.ofField())));
                componentAttrs.addAll(annotAttrs(NOTES.get(p, "component")));
                infos.add(RecordComponentInfo.of(p.name(), desc(p.ty()), componentAttrs));
            }
            cb.withMethod("<init>", MethodTypeDesc.of(ConstantDescs.CD_void, ps), ClassFile.ACC_PUBLIC, mb -> {
                paramAnnots(mb, r.comps(), "ctor");
                List<TypeAnnotation> marks = new ArrayList<>();
                for (int k = 0; k < r.comps().size(); k++) if (r.comps().get(k).ty() instanceof Ty.Ref) marks.add(mark(r.comps().get(k).ty(), TargetInfo.ofMethodFormalParameter(k)));
                if (!marks.isEmpty()) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(marks));
                mb.withCode(c -> {
                    c.aload(0).invokespecial(ClassDesc.of("java.lang.Record"), "<init>", MethodTypeDesc.of(ConstantDescs.CD_void));
                    for (int k = 0; k < r.comps().size(); k++) {
                        Ir.Param p = r.comps().get(k);
                        if (p.ty() instanceof Ty.Ref rr && !rr.nullable()) {      // Java can pass null: stop it here
                            c.aload(k + 1).loadConstant(r.cls().replace('/', '.') + "(" + p.name() + ")");
                            c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                        }
                        c.aload(0);
                        if (p.ty() instanceof Ty.Ref) c.aload(k + 1); else c.iload(k + 1);
                        c.putfield(self, p.name(), desc(p.ty()));
                    }
                    c.return_();
                });
            });
            for (Ir.Param p : r.comps()) {
                cb.withMethod(p.name(), MethodTypeDesc.of(desc(p.ty())), ClassFile.ACC_PUBLIC, mb -> {
                    annots(mb, NOTES.get(p, "accessor"));
                    if (p.ty() instanceof Ty.Ref) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(mark(p.ty(), TargetInfo.ofMethodReturn())));
                    mb.withCode(c -> {
                        c.aload(0).getfield(self, p.name(), desc(p.ty()));
                        if (p.ty() instanceof Ty.Ref) c.areturn(); else c.ireturn();
                    });
                });
            }
            cb.withMethodBody("toString", MethodTypeDesc.of(ConstantDescs.CD_String), ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL,
                    c -> c.aload(0).invokedynamic(DynamicCallSiteDesc.of(bootstrap, "toString", MethodTypeDesc.of(ConstantDescs.CD_String, self), bsmArgs.toArray(new ConstantDesc[0]))).areturn());
            cb.withMethodBody("hashCode", MethodTypeDesc.of(ConstantDescs.CD_int), ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL,
                    c -> c.aload(0).invokedynamic(DynamicCallSiteDesc.of(bootstrap, "hashCode", MethodTypeDesc.of(ConstantDescs.CD_int, self), bsmArgs.toArray(new ConstantDesc[0]))).ireturn());
            cb.withMethodBody("equals", MethodTypeDesc.of(ConstantDescs.CD_boolean, OBJECT), ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL,
                    c -> c.aload(0).aload(1).invokedynamic(DynamicCallSiteDesc.of(bootstrap, "equals", MethodTypeDesc.of(ConstantDescs.CD_boolean, self, OBJECT), bsmArgs.toArray(new ConstantDesc[0]))).ireturn());
            cb.with(RecordAttribute.of(infos));
        });
    }

    public static byte[] emit(Ir.File f) {
        NOTES = f.notes();
        ClassDesc self = ClassDesc.ofInternalName(f.pkg().replace('.', '/') + "/" + f.className());
        return CF.build(self, cb -> {
            cb.withVersion(65, 0);
            cb.withFlags(AccessFlag.PUBLIC, AccessFlag.FINAL, AccessFlag.SUPER);
            cb.withSuperclass(OBJECT);
            for (Ir.Fn fn : f.fns()) function(cb, self, f, fn);
        });
    }

    /** The overload of `print` / `StringBuilder.append` for a value: Int, Bool, String, or Object (its `toString`). */
    private static ClassDesc printed(Ty t) {
        return t == Ty.Prim.INT ? ConstantDescs.CD_int : t == Ty.Prim.LONG ? ConstantDescs.CD_long : t == Ty.Prim.BOOL ? ConstantDescs.CD_boolean : t.equals(Ty.STRING.withNullable(false)) || t instanceof Ty.Ref r && r.cls().equals("java/lang/String") ? STRING : OBJECT;
    }

    /** A variant is typed as its enum: the cast keeps the stack-map frames from needing the class hierarchy of the program. */
    private static void widen(CodeBuilder c, String actual, Ty t) {
        if (t instanceof Ty.Ref r && !r.cls().equals(actual)) c.checkcast(classDesc(r.cls()));
    }

    private static ClassDesc desc(Ty t) {
        return switch (t) {
            case Ty.Prim p -> switch (p) { case INT -> ConstantDescs.CD_int; case LONG -> ConstantDescs.CD_long; case BOOL -> ConstantDescs.CD_boolean; default -> ConstantDescs.CD_void; };
            case Ty.Ref r -> classDesc(r.cls());
        };
    }

    /** A class by its internal name, or an array by its descriptor (`[I`, `[Ljava/lang/String;`), which is what a class constant holds for one. */
    private static ClassDesc classDesc(String cls) { return cls.startsWith("[") ? ClassDesc.ofDescriptor(cls) : ClassDesc.ofInternalName(cls); }

    /** The kind of an array's component, which picks the load and store instructions. */
    private static TypeKind kindOfComponent(String comp) {
        return switch (comp.charAt(0)) { case 'I' -> TypeKind.INT; case 'J' -> TypeKind.LONG; case 'Z' -> TypeKind.BOOLEAN; default -> TypeKind.REFERENCE; };
    }

    private static TypeAnnotation mark(Ty t, TargetInfo target) {
        return TypeAnnotation.of(target, List.of(), Annotation.of(((Ty.Ref) t).nullable() ? NULLABLE : NONNULL));
    }

    private static void function(ClassBuilder cb, ClassDesc self, Ir.File f, Ir.Fn fn) {
        ClassDesc[] ps = fn.params().stream().map(p -> desc(p.ty())).toArray(ClassDesc[]::new);
        // `fn main()` is `public static void main(String[] args)` (ADR 0002); whatever escapes it is a panic, reported and exit code 1.
        boolean isMain = fn.name().equals("main") && fn.params().isEmpty() && fn.ret() == Ty.Prim.UNIT;
        MethodTypeDesc mt = isMain ? MethodTypeDesc.of(ConstantDescs.CD_void, STRING.arrayType()) : MethodTypeDesc.of(desc(fn.ret()), ps);
        // `private` is file-local, a rule of the compiler; in the class file it is package-private so the classes of the same file can call it; everything else is public, module rules being the compiler's (ADR 0004).
        cb.withMethod(fn.name(), mt, (fn.vis().equals("private") ? 0 : ClassFile.ACC_PUBLIC) | ClassFile.ACC_STATIC, mb -> {
            annots(mb, NOTES.get(fn, ""));
            paramAnnots(mb, fn.params(), "");
            List<TypeAnnotation> marks = new ArrayList<>();
            if (fn.ret() instanceof Ty.Ref) marks.add(mark(fn.ret(), TargetInfo.ofMethodReturn()));
            for (int k = 0; k < fn.params().size(); k++) if (fn.params().get(k).ty() instanceof Ty.Ref) marks.add(mark(fn.params().get(k).ty(), TargetInfo.ofMethodFormalParameter(k)));
            if (!marks.isEmpty()) mb.with(RuntimeVisibleTypeAnnotationsAttribute.of(marks));
            mb.withCode(c -> {
                Deque<Label[]> loops = new ArrayDeque<>();      // {continue target, break target} of each enclosing loop
                // Java can pass null to a `T` parameter: a public function checks before it uses it.
                for (int k = 0; k < fn.params().size(); k++) {
                    if (fn.params().get(k).ty() instanceof Ty.Ref r && !r.nullable()) {
                        c.aload(slotOf(fn.params(), k, 0)).loadConstant(f.pkg() + "." + f.className() + "." + fn.name() + "(" + fn.params().get(k).name() + ")");
                        c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                    }
                }
                if (isMain && fn.body().isEmpty()) { c.return_(); return; }       // the library refuses an empty try block
                if (isMain) {
                    c.trying(t -> { t.nop(); for (Ir.Stmt s : fn.body()) stmt(t, self, f, fn, s, loops); },   // nop: a body of only `var x: T` emits nothing, and the library refuses an empty try block
                            h -> h.catchingAll(k -> k.invokestatic(PANIC, "exit", MethodTypeDesc.of(ConstantDescs.CD_void, ClassDesc.of("java.lang.Throwable"))).return_()));
                    c.return_();
                    return;
                }
                for (Ir.Stmt s : fn.body()) stmt(c, self, f, fn, s, loops);
                if (fn.ret() == Ty.Prim.UNIT) c.return_();      // a function that returns a value was checked to end in `return`
            });
        });
    }

    private static void stmt(CodeBuilder c, ClassDesc self, Ir.File f, Ir.Fn fn, Ir.Stmt s, Deque<Label[]> loops) {
        switch (s) {
            case Ir.SetJavaField sf -> {
                ClassDesc owner = ClassDesc.ofInternalName(sf.owner()), type = ClassDesc.ofDescriptor(sf.desc());
                if (sf.recv() == null) { expr(c, self, sf.value()); c.putstatic(owner, sf.name(), type); }
                else { expr(c, self, sf.recv()); expr(c, self, sf.value()); c.putfield(owner, sf.name(), type); }
            }
            case Ir.SetField sf -> { expr(c, self, sf.recv()); expr(c, self, sf.value()); c.putfield(ClassDesc.ofInternalName(sf.owner()), sf.name(), desc(sf.ty())); }
            case Ir.SuperInit si -> {
                c.aload(0);
                for (Ir.Expr a : si.args()) expr(c, self, a);
                c.invokespecial(ClassDesc.ofInternalName(si.cls()), "<init>", MethodTypeDesc.ofDescriptor(si.desc()));
            }
            case Ir.Let l -> { if (l.init() != null) { expr(c, self, l.init()); store(c, l.ty(), l.slot()); } }
            case Ir.Assign a -> { expr(c, self, a.value()); store(c, a.ty(), a.slot()); }
            case Ir.Break b -> c.goto_(loops.peek()[1]);
            case Ir.Continue k -> c.goto_(loops.peek()[0]);
            case Ir.While w -> {
                Label top = c.newLabel(), cont = c.newLabel(), end = c.newLabel();
                c.labelBinding(top);
                boolean forever = w.cond() instanceof Ir.Lit l && Boolean.TRUE.equals(l.value());
                if (!forever) cond(c, self, w.cond(), end);
                loops.push(new Label[] { cont, end });
                for (Ir.Stmt t : w.body()) stmt(c, self, f, fn, t, loops);
                loops.pop();
                c.labelBinding(cont);
                for (Ir.Stmt t : w.step()) stmt(c, self, f, fn, t, loops);
                c.goto_(top);
                c.labelBinding(end);
            }
            case Ir.Do d -> { expr(c, self, d.expr()); if (d.expr().ty() == Ty.Prim.LONG) c.pop2(); else if (d.expr().ty() != Ty.Prim.UNIT) c.pop(); }
            case Ir.Return r -> {
                if (r.value() == null) { c.return_(); return; }
                expr(c, self, r.value());
                if (r.value().ty() instanceof Ty.Ref || r.value().ty() == Ty.Prim.NULL) c.areturn(); else if (r.value().ty() == Ty.Prim.LONG) c.lreturn(); else c.ireturn();
            }
            case Ir.If i -> {
                Label otherwise = c.newLabel(), end = c.newLabel();
                cond(c, self, i.cond(), otherwise);
                for (Ir.Stmt t : i.then()) stmt(c, self, f, fn, t, loops);
                if (!i.otherwise().isEmpty()) {
                    if (!terminates(i.then())) c.goto_(end);
                    c.labelBinding(otherwise);
                    for (Ir.Stmt t : i.otherwise()) stmt(c, self, f, fn, t, loops);
                    c.labelBinding(end);
                } else c.labelBinding(otherwise);
            }
        }
    }

    /** True when control cannot reach the end of the block: it ends in `return`, or in an `if` whose two branches both terminate. */
    private static boolean terminates(List<Ir.Stmt> ss) {
        if (ss.isEmpty()) return false;
        return switch (ss.get(ss.size() - 1)) {
            case Ir.Return r -> true;
            case Ir.Break b -> true;
            case Ir.Continue k -> true;
            case Ir.If i -> !i.otherwise().isEmpty() && terminates(i.then()) && terminates(i.otherwise());
            default -> false;
        };
    }

    /** The two branches of an `if` meet with one type on the stack: a branch of a subclass is cast to it, so the frames need no class hierarchy. */
    private static void branchTo(CodeBuilder c, Ir.Expr branch, Ty joined) {
        if (joined instanceof Ty.Ref j && branch.ty() instanceof Ty.Ref b && !b.cls().equals(j.cls())) c.checkcast(classDesc(j.cls()));
    }

    private static void store(CodeBuilder c, Ty t, int slot) { if (t instanceof Ty.Ref) c.astore(slot); else if (t == Ty.Prim.LONG) c.lstore(slot); else c.istore(slot); }

    /** The local variable slot of parameter `k`: a `Long` before it takes two slots. `first` is 0 for a function and 1 after `this`. */
    private static int slotOf(List<Ir.Param> ps, int k, int first) {
        int at = first;
        for (int j = 0; j < k; j++) at += ps.get(j).ty().width();
        return at;
    }

    private static void expr(CodeBuilder c, ClassDesc self, Ir.Expr e) {
        switch (e) {
            case Ir.Lit l -> {
                if (l.value() == null) c.aconst_null();
                else if (l.value() instanceof Boolean b) { if (b) c.iconst_1(); else c.iconst_0(); }
                else c.loadConstant((ConstantDesc) l.value());
            }
            case Ir.Local l -> { if (l.ty() instanceof Ty.Ref) c.aload(l.slot()); else if (l.ty() == Ty.Prim.LONG) c.lload(l.slot()); else c.iload(l.slot()); }
            case Ir.Widen w -> { expr(c, self, w.operand()); c.i2l(); }
            case Ir.IfExpr i -> {
                Label otherwise = c.newLabel(), end = c.newLabel();
                cond(c, self, i.cond(), otherwise);
                expr(c, self, i.then()); branchTo(c, i.then(), i.ty());
                c.goto_(end);
                c.labelBinding(otherwise);
                expr(c, self, i.otherwise()); branchTo(c, i.otherwise(), i.ty());
                c.labelBinding(end);
            }
            case Ir.LetIn l -> { expr(c, self, l.init()); store(c, l.slotTy(), l.slot()); expr(c, self, l.body()); }
            case Ir.Propagate p -> {                       // an `Err` is returned as it is (the same object), an `Ok` goes on with its value
                expr(c, self, p.operand());
                c.astore(p.slot());
                Label ok = c.newLabel();
                c.aload(p.slot()).invokevirtual(RESULT, "isOk", MethodTypeDesc.of(ConstantDescs.CD_boolean)).ifne(ok);
                c.aload(p.slot()).loadConstant(ClassDesc.ofInternalName(p.errCls())).loadConstant("`?`");
                c.invokestatic(RESULT, "propagated", MethodTypeDesc.of(RESULT, RESULT, ClassDesc.of("java.lang.Class"), STRING)).areturn();
                c.labelBinding(ok);
                if (p.okValue() != null) expr(c, self, p.okValue());
            }
            case Ir.TryCatch t -> {
                Label start = c.newLabel(), end = c.newLabel(), handler = c.newLabel(), join = c.newLabel();
                c.labelBinding(start);
                expr(c, self, t.body());
                if (t.body().ty() == Ty.Prim.UNIT) c.getstatic(UNIT_CLASS, "INSTANCE", UNIT_CLASS);
                c.invokestatic(RESULT, "ok", MethodTypeDesc.of(RESULT, OBJECT));
                c.labelBinding(end);
                c.goto_(join);
                c.labelBinding(handler);                   // the caught exception is the only thing on the stack
                c.invokestatic(RESULT, "err", MethodTypeDesc.of(RESULT, ClassDesc.of("java.lang.Throwable")));
                c.labelBinding(join);
                c.exceptionCatch(start, end, handler, ClassDesc.ofInternalName(t.exc()));
            }
            case Ir.Cast k -> { expr(c, self, k.operand()); c.checkcast(classDesc(((Ty.Ref) k.to()).cls())); }
            case Ir.Bin b -> {
                switch (b.op()) {
                    case "+", "-", "*", "/", "%" -> {         // checked arithmetic (ADR 0005): overflow and division by zero panic
                        expr(c, self, b.left()); expr(c, self, b.right());
                        String fn = switch (b.op()) { case "+" -> "add"; case "-" -> "sub"; case "*" -> "mul"; case "/" -> "div"; default -> "rem"; };
                        boolean wide = b.ty() == Ty.Prim.LONG;
                        ClassDesc w = wide ? ConstantDescs.CD_long : ConstantDescs.CD_int;
                        c.invokestatic(wide ? LONGS : INTS, fn, MethodTypeDesc.of(w, w, w));
                    }
                    case "+%", "-%", "*%" -> {                // the explicit wrapping operators
                        expr(c, self, b.left()); expr(c, self, b.right());
                        if (b.ty() == Ty.Prim.LONG) { switch (b.op()) { case "+%" -> c.ladd(); case "-%" -> c.lsub(); default -> c.lmul(); } }
                        else switch (b.op()) { case "+%" -> c.iadd(); case "-%" -> c.isub(); default -> c.imul(); }
                    }
                    default -> {               // a comparison or `&&`/`||` used as a value: 1 or 0
                        Label no = c.newLabel(), end = c.newLabel();
                        cond(c, self, b, no);
                        c.iconst_1().goto_(end);
                        c.labelBinding(no);
                        c.iconst_0();
                        c.labelBinding(end);
                    }
                }
            }
            case Ir.Concat cc -> {
                ClassDesc sb = ClassDesc.of("java.lang.StringBuilder");
                c.new_(sb).dup().invokespecial(sb, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void));
                for (Ir.Expr part : cc.parts()) {
                    expr(c, self, part);
                    ClassDesc a = printed(part.ty());
                    c.invokevirtual(sb, "append", MethodTypeDesc.of(sb, a));
                }
                c.invokevirtual(sb, "toString", MethodTypeDesc.of(STRING));
            }
            case Ir.New n -> {
                ClassDesc cd = ClassDesc.ofInternalName(n.cls());
                c.new_(cd).dup();
                for (Ir.Expr a : n.args()) expr(c, self, a);
                c.invokespecial(cd, "<init>", MethodTypeDesc.ofDescriptor(n.desc()));
                widen(c, n.cls(), n.ty());
            }
            case Ir.GetField g -> {
                expr(c, self, g.recv());
                c.getfield(ClassDesc.ofInternalName(g.owner()), g.name(), desc(g.ty()));
                if (g.checked()) {          // a superclass constructor may have run an override before this field was set
                    c.dup().loadConstant(g.owner().substring(g.owner().lastIndexOf('/') + 1).replace('$', '.') + "." + g.name() + ": read before the constructor set it");
                    c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                }
            }
            case Ir.ArrayLen a -> { expr(c, self, a.arr()); c.arraylength(); }
            case Ir.ArraySet as -> {
                expr(c, self, as.arr()); expr(c, self, as.index()); expr(c, self, as.value());
                c.arrayStore(kindOfComponent(((Ty.Ref) as.arr().ty()).componentDesc()));
            }
            case Ir.ArrayGet a -> {
                expr(c, self, a.arr()); expr(c, self, a.index());
                c.arrayLoad(kindOfComponent(((Ty.Ref) a.arr().ty()).componentDesc()));
                if (a.checked()) {          // Java can store null in any array
                    c.dup().loadConstant("an array element");
                    c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                }
            }
            case Ir.NewArray n -> {
                String comp = ((Ty.Ref) n.ty()).componentDesc();
                TypeKind kind = kindOfComponent(comp);
                c.loadConstant(n.items().size());
                if (kind == TypeKind.REFERENCE) c.anewarray(ClassDesc.ofDescriptor(comp)); else c.newarray(kind);
                for (int k = 0; k < n.items().size(); k++) {
                    c.dup().loadConstant(k);
                    expr(c, self, n.items().get(k));
                    c.arrayStore(kind);
                }
            }
            case Ir.JavaField f -> {
                ClassDesc owner = ClassDesc.ofInternalName(f.owner()), type = ClassDesc.ofDescriptor(f.desc());
                if (f.recv() == null) c.getstatic(owner, f.name(), type);
                else { expr(c, self, f.recv()); c.getfield(owner, f.name(), type); }
                if (f.checked()) {          // a contract promised non-null; Java does not enforce it
                    c.dup().loadConstant(f.owner().replace('/', '.') + "." + f.name());
                    c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                }
            }
            case Ir.Instance i -> {
                ClassDesc cd = ClassDesc.ofInternalName(i.cls());
                c.getstatic(cd, "INSTANCE", cd);
                widen(c, i.cls(), i.ty());
            }
            case Ir.Match m -> {
                expr(c, self, m.scrutinee());
                c.astore(m.slot());
                Label end = c.newLabel();
                boolean total = false;
                for (Ir.MatchArm arm : m.arms()) {
                    Label next = c.newLabel();
                    if (arm.variantCls() != null) {
                        ClassDesc v = ClassDesc.ofInternalName(arm.variantCls());
                        c.aload(m.slot()).instanceOf(v).ifeq(next);
                        for (Ir.Binding b : arm.bindings()) {
                            c.aload(m.slot()).checkcast(v).invokevirtual(v, b.accessor(), MethodTypeDesc.of(desc(b.ty())));
                            store(c, b.ty(), b.slot());
                        }
                    } else total = true;
                    expr(c, self, arm.body());
                    c.goto_(end);
                    c.labelBinding(next);
                    if (total) break;
                }
                if (!total) {          // a variant added after this code was compiled: the match is no longer exhaustive
                    c.new_(PANIC).dup().loadConstant("no arm of the `match` fits").invokespecial(PANIC, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void, STRING)).athrow();
                }
                c.labelBinding(end);
            }
            case Ir.Print p -> {
                c.getstatic(SYSTEM, "out", PRINT_STREAM);
                expr(c, self, p.arg());
                ClassDesc arg = printed(p.arg().ty());
                c.invokevirtual(PRINT_STREAM, p.newline() ? "println" : "print", MethodTypeDesc.of(ConstantDescs.CD_void, arg));
            }
            case Ir.Call call -> {
                if (call.recv() != null) expr(c, self, call.recv());
                for (Ir.Expr a : call.args()) expr(c, self, a);
                ClassDesc owner = ClassDesc.ofInternalName(call.owner());
                MethodTypeDesc mt = MethodTypeDesc.ofDescriptor(call.desc());
                switch (call.kind()) {
                    case "static" -> c.invokestatic(owner, call.name(), mt, false);
                    case "static-interface" -> c.invokestatic(owner, call.name(), mt, true);
                    case "interface" -> c.invokeinterface(owner, call.name(), mt);
                    default -> c.invokevirtual(owner, call.name(), mt);
                }
                if (call.checked()) {          // a stub promised non-null; Java does not enforce it
                    c.dup().loadConstant(call.owner().replace('/', '.') + "." + call.name());
                    c.invokestatic(BOUNDARY, "nonNull", MethodTypeDesc.of(OBJECT, OBJECT, STRING)).pop();
                }
            }
        }
    }

    /** Evaluates a Bool and jumps to `ifFalse` when it is false; falls through when true. */
    private static void cond(CodeBuilder c, ClassDesc self, Ir.Expr e, Label ifFalse) {
        if (e instanceof Ir.Bin b && b.op().equals("&&")) { cond(c, self, b.left(), ifFalse); cond(c, self, b.right(), ifFalse); return; }
        if (e instanceof Ir.Bin b && b.op().equals("||")) {
            Label right = c.newLabel(), done = c.newLabel();
            cond(c, self, b.left(), right);
            c.goto_(done);
            c.labelBinding(right);
            cond(c, self, b.right(), ifFalse);
            c.labelBinding(done);
            return;
        }
        if (e instanceof Ir.Bin b && List.of("<", ">", "<=", ">=", "==", "!=").contains(b.op())) {
            boolean nullOnRight = b.right() instanceof Ir.Lit l && l.value() == null && l.ty() == Ty.Prim.NULL;
            boolean nullOnLeft = b.left() instanceof Ir.Lit l && l.value() == null && l.ty() == Ty.Prim.NULL;
            if (nullOnRight || nullOnLeft) {          // `x == null` and `null == x` are the same test
                expr(c, self, nullOnRight ? b.left() : b.right());
                if (b.op().equals("==")) c.ifnonnull(ifFalse); else c.ifnull(ifFalse);
                return;
            }
            expr(c, self, b.left()); expr(c, self, b.right());
            boolean refs = b.left().ty() instanceof Ty.Ref || b.left().ty() == Ty.Prim.NULL;
            if (b.left().ty() == Ty.Prim.LONG) {          // lcmp leaves -1, 0 or 1: the jump tests it against zero
                c.lcmp();
                switch (b.op()) {
                    case "<" -> c.ifge(ifFalse);
                    case ">" -> c.ifle(ifFalse);
                    case "<=" -> c.ifgt(ifFalse);
                    case ">=" -> c.iflt(ifFalse);
                    case "==" -> c.ifne(ifFalse);
                    default -> c.ifeq(ifFalse);
                }
                return;
            }
            switch (b.op()) {
                case "<" -> c.if_icmpge(ifFalse);
                case ">" -> c.if_icmple(ifFalse);
                case "<=" -> c.if_icmpgt(ifFalse);
                case ">=" -> c.if_icmplt(ifFalse);
                case "==" -> { if (refs) c.if_acmpne(ifFalse); else c.if_icmpne(ifFalse); }
                default -> { if (refs) c.if_acmpeq(ifFalse); else c.if_icmpeq(ifFalse); }
            }
            return;
        }
        expr(c, self, e);
        c.ifeq(ifFalse);
    }
}
