import java.io.*;
import java.nio.file.*;
import java.util.*;
import uirac.*;

/** Every error code the prototype produces has a program that produces it, and nothing else. Runs on JDK 25. */
public final class CompilerTest {
    static int passed, failed;
    static Path jdk21, tests;

    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    /** Compiles `file`; returns the exit code and what the compiler printed to stderr. */
    static Map.Entry<Integer, String> compile(String file, String... stubs) throws Exception {
        PrintStream old = System.err;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setErr(new PrintStream(buf, true));
        int code;
        try {
            code = Main.run(tests.resolve(file), Files.createTempDirectory("uirac"), jdk21,
                    List.of(Path.of(System.getProperty("lib"))), Arrays.stream(stubs).map(tests::resolve).toList(), false);
        } finally { System.setErr(old); }
        return Map.entry(code, buf.toString());
    }

    /** What the order of the files must not change: the diagnostics (as a set) and the IR of each file class. */
    static String analyse(List<Compiler.Source> sources) throws Exception {
        try (JavaIndex java = new JavaIndex()) {
            java.addJdk(jdk21);
            java.addClasspath(Path.of(System.getProperty("lib")));
            Compiler.Result r = Compiler.compile(sources, java);
            TreeSet<String> d = new TreeSet<>();
            for (Diag x : r.diags()) d.add(x.code() + " " + x.file() + ":" + x.line());
            TreeMap<String, String> ir = new TreeMap<>();
            for (Ir.File f : r.files()) ir.put(f.pkg() + "." + f.className(), Ir.print(f));
            return d + " " + ir;
        }
    }

    static Map.Entry<Integer, String> compileDir(Path dir) throws Exception {
        PrintStream old = System.err;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setErr(new PrintStream(buf, true));
        int code;
        try { code = Main.run(dir, Files.createTempDirectory("uirac"), jdk21, List.of(Path.of(System.getProperty("lib"))), List.of(), false); }
        finally { System.setErr(old); }
        return Map.entry(code, buf.toString());
    }

    static void rejects(String file, String code, int line, String... stubs) throws Exception {
        var r = compile("bad/" + file + ".uira", stubs);
        String errs = r.getValue();
        long count = errs.lines().filter(l -> l.contains(": error[")).count();
        that(r.getKey() == 1 && errs.contains("error[" + code + "]") && errs.contains(file + ".uira:" + line + ":") && count == 1,
                file + ": exactly one error, " + code + " at line " + line + ", got:\n" + errs);
    }

    /** The compiler never crashes or hangs on bad input: every one-file program of the corpus, cut at every character, ends in diagnostics or a result, never an exception. */
    static void truncations(Path syntax) throws Exception {
        List<Path> files = new ArrayList<>();
        for (Path root : Arrays.asList(tests.resolve("run"), syntax))
            if (root != null && Files.isDirectory(root))
                try (var walk = Files.walk(root)) { walk.filter(p -> p.getFileName().toString().equals("main.uira")).filter(p -> p.getParent().getParent().getFileName().toString().equals(root.getFileName().toString()) || p.getParent().getParent().getFileName().toString().equals("ok")).forEach(files::add); }
        Collections.sort(files);
        int cuts = 0;
        try (JavaIndex java = new JavaIndex()) {
            java.addJdk(jdk21);
            java.addClasspath(Path.of(System.getProperty("lib")));
            for (Path f : files) {
                String src = Files.readString(f);
                for (int k = 0; k <= src.length(); k++) {
                    cuts++;
                    try { Compiler.compile(List.of(new Compiler.Source("probe.uira", src.substring(0, k))), java); }
                    catch (Throwable t) { that(false, "truncation of " + f + " at " + k + ": " + t); break; }
                }
            }
        }
        that(files.size() > 10, "truncations: " + files.size() + " programs cut, " + cuts + " cuts, no exception");
    }

    public static void main(String[] a) throws Exception {
        Main.shippedStubs = false;         // these tests are about the stub mechanism itself: they want a JDK with no contracts but their own
        jdk21 = Path.of(a[0]);
        tests = Path.of(a[1]);

        var ok = compile("ok/greetings.uira", "stubs/jdk.stub", "stubs/lib.stub");
        that(ok.getKey() == 0 && ok.getValue().isEmpty(), "greetings.uira compiles with its stubs: " + ok.getValue());

        // Without the stubs, the same program is rejected where a Java result is used as non-null.
        var bare = compile("ok/greetings.uira");
        that(bare.getKey() == 1 && bare.getValue().contains("error[U0304]") && bare.getValue().contains("error[U0301]"),
                "without stubs every Java result is ?T: the same file fails with U0304 and U0301:\n" + bare.getValue());

        rejects("nullable_receiver", "U0304", 3);
        rejects("long_field", "U0901", 3);
        rejects("long_too_big", "U0102", 3);
        rejects("long_to_int", "U0202", 4);
        rejects("long_bool", "U0202", 4);
        rejects("long_suffix", "U0901", 3);
        rejects("long_match_arms", "U0202", 6);
        rejects("list_empty", "U0202", 3);
        rejects("list_mixed", "U0202", 3);
        rejects("list_null_elem", "U0301", 3);
        rejects("list_nullable_type", "U0901", 2);
        rejects("list_eq", "U0901", 4);
        rejects("list_for_nonlist", "U0202", 3);
        rejects("list_get_type", "U0202", 4);
        rejects("list_method", "U0901", 4);
        rejects("list_wrong_elem", "U0202", 4);
        rejects("list_for_shadow", "U0206", 4);
        rejects("list_join_mismatch", "U0202", 6);
        rejects("list_to_java", "U0203", 5);
        rejects("ifexpr_no_else", "U0101", 4);
        rejects("ifexpr_mismatch", "U0202", 3);
        rejects("ifexpr_cond", "U0202", 3);
        rejects("coalesce_nonnull", "U0305", 3);
        rejects("coalesce_null_right", "U0202", 3);
        rejects("coalesce_type", "U0202", 3);
        rejects("option_missing_none", "U0212", 3);
        rejects("option_duplicate", "U0211", 5);
        rejects("option_nonnull", "U0202", 3);
        rejects("option_enum_pattern", "U0304", 4);
        rejects("option_some_on_enum", "U0202", 4);
        rejects("expect_arity", "U0204", 3);
        rejects("expect_type", "U0202", 3);
        rejects("option_mismatch", "U0202", 5);
        rejects("ifexpr_long_int", "U0202", 3);
        rejects("mut_add_wrong", "U0203", 4);
        rejects("mut_put_wrong_key", "U0203", 4);
        rejects("mut_view_to_mut", "U0202", 4);
        rejects("mut_arity", "U0202", 3);
        rejects("mut_unknown_generic", "U0901", 2);
        rejects("mut_eq", "U0901", 4);
        rejects("mut_nullable_arg", "U0901", 3);
        rejects("mut_get_int", "U0901", 4);
        rejects("mut_ctor_args", "U0204", 3);
        rejects("mut_arg_type", "U0202", 4);
        rejects("mut_nullable_use", "U0304", 3);
        rejects("mut_putall", "U0901", 5);
        rejects("prim_type_args", "U0901", 2);
        rejects("mut_ctor_error", "U0101", 3);
        rejects("nullable_as_nonnull", "U0301", 3);
        rejects("nullable_argument", "U0301", 3);
        rejects("no_stub_chain", "U0304", 3);
        rejects("null_into_nonnull", "U0301", 3);
        rejects("type_mismatch", "U0202", 3);
        rejects("missing_return", "U0210", 2);
        rejects("unknown_name", "U0201", 3);
        rejects("unknown_method", "U0203", 3);
        rejects("always_false", "U0305", 3);
        rejects("narrowing_lost", "U0304", 4);
        rejects("int_overflow_literal", "U0102", 3);
        rejects("syntax", "U0101", 2);
        rejects("unsupported", "U0901", 2);
        rejects("unreachable", "U0211", 4);
        rejects("call_main", "U0219", 3);
        rejects("main_with_params", "U0219", 2);
        rejects("print_two_args", "U0204", 3);
        rejects("print_unit", "U0202", 4);
        rejects("and_int", "U0202", 3);
        rejects("not_int", "U0202", 3);
        rejects("neg_bool", "U0202", 3);
        rejects("mul_string", "U0202", 3);
        rejects("interp_unit", "U0202", 4);
        rejects("min_plus_one", "U0102", 3);
        rejects("unterminated_string", "U0102", 3);
        rejects("unclosed_brace", "U0102", 3);
        rejects("bad_escape", "U0102", 3);
        rejects("block_interp_pos", "U0201", 5);
        rejects("block_dedent", "U0102", 5);
        rejects("assign_param", "U0214", 3);
        rejects("assign_for_var", "U0214", 4);
        rejects("assign_unknown", "U0201", 3);
        rejects("assign_type", "U0202", 4);
        rejects("assign_null_nonnull", "U0301", 4);
        rejects("let_without_value", "U0101", 4);
        rejects("var_without_type", "U0101", 4);
        rejects("read_uninit", "U0215", 4);
        rejects("read_uninit_loop", "U0215", 8);
        rejects("read_uninit_else", "U0215", 5);
        rejects("record_arity", "U0216", 4);
        rejects("record_arg_type", "U0202", 4);
        rejects("record_null_nonnull", "U0301", 4);
        rejects("record_no_component", "U0203", 4);
        rejects("record_call_accessor", "U0203", 4);
        rejects("record_dup_component", "U0206", 2);
        rejects("record_forbidden_component", "U0220", 2);
        rejects("record_unit_component", "U0202", 2);
        rejects("record_dup", "U0207", 3);
        rejects("record_fn_clash", "U0207", 3);
        rejects("record_nullable_member", "U0304", 4);
        rejects("member_on_int", "U0202", 3);
        rejects("java_field", "U0203", 3);         // `String` has no public field `length` (reading Java fields works since M2 PR 18)
        rejects("record_unknown_type", "U0201", 2);
        rejects("record_nullable_int", "U0901", 2);
        rejects("record_assign_component", "U0214", 4);
        rejects("record_class_clash", "U0501", 2);
        rejects("record_compare_other", "U0202", 5);
        rejects("record_null_compare", "U0305", 4);
        rejects("match_missing", "U0212", 4);
        rejects("match_missing_payload", "U0212", 8);
        rejects("match_not_enum", "U0202", 3);
        rejects("match_after_wildcard", "U0211", 10);
        rejects("match_duplicate_arm", "U0211", 10);
        rejects("match_wrong_enum", "U0202", 10);
        rejects("match_unknown_variant", "U0203", 9);
        rejects("match_binder_count", "U0216", 9);
        rejects("match_binder_missing", "U0216", 9);
        rejects("match_binder_dup", "U0206", 9);
        rejects("match_binder_shadow", "U0206", 9);
        rejects("match_arm_types", "U0202", 10);
        rejects("match_all_null", "U0202", 8);
        rejects("match_no_arms", "U0212", 8);
        rejects("match_null_and_int", "U0301", 8);
        rejects("match_binder_used_outside", "U0201", 12);
        rejects("enum_empty", "U0221", 2);
        rejects("enum_dup_variant", "U0206", 2);
        rejects("enum_dup_component", "U0206", 3);
        rejects("enum_forbidden_component", "U0220", 3);
        rejects("enum_fn_clash", "U0207", 3);
        rejects("enum_record_clash", "U0207", 2);
        rejects("enum_class_clash", "U0501", 2);
        rejects("variant_unknown", "U0203", 8);
        rejects("variant_call_unknown", "U0203", 8);
        rejects("variant_arity", "U0216", 8);
        rejects("variant_needs_parens", "U0216", 8);
        rejects("variant_no_parens_allowed", "U0216", 8);
        rejects("variant_arg_type", "U0202", 8);
        rejects("enum_compare_other", "U0202", 9);
        rejects("class_this_in_super", "U0223", 6);
        rejects("class_virtual_in_open_init", "U0223", 3);
        rejects("class_accessor_override", "U0207", 6);
        rejects("class_accessor_clash", "U0207", 4);
        rejects("class_object_method", "U0207", 3);
        rejects("class_cycle_use", "U0230", 3);
        rejects("class_let_maybe", "U0214", 6);
        rejects("class_private_override", "U0229", 6);
        rejects("class_unit_param", "U0202", 3);
        rejects("class_super_inherited_field", "U0223", 7);
        rejects("class_accessor_object_method", "U0207", 4);
        rejects("class_this_param", "U0206", 3);
        rejects("class_override_private_super", "U0226", 6);
        rejects("iface_not_implemented", "U0232", 5);
        rejects("iface_wrong_signature", "U0229", 6);
        rejects("iface_build", "U0233", 6);
        rejects("iface_second_is_class", "U0231", 5);
        rejects("iface_unknown", "U0201", 2);
        rejects("iface_unknown_second", "U0201", 3);
        rejects("iface_field", "U0901", 3);
        rejects("iface_default_method", "U0901", 3);
        rejects("iface_extends", "U0901", 4);
        rejects("iface_modifier", "U0901", 3);
        rejects("iface_wrong_type", "U0202", 7);
        rejects("iface_unknown_method", "U0203", 6);
        rejects("iface_nullable_call", "U0304", 6);
        rejects("iface_arg_type", "U0202", 9);
        rejects("iface_private_impl", "U0229", 6);
        rejects("iface_name_clash", "U0207", 5);
        rejects("iface_object_method", "U0207", 3);
        rejects("iface_final_super_iface", "U0218", 5);
        rejects("iface_inherited_wrong_type", "U0229", 8);
        rejects("iface_conflict", "U0229", 9);
        rejects("iface_nullable_impl", "U0229", 6);
        rejects("ann_unknown", "U0201", 11);
        rejects("ann_not_annotation", "U0234", 12);
        rejects("ann_uira_type", "U0234", 12);
        rejects("ann_target_field", "U0235", 12);
        rejects("ann_target_param", "U0235", 11);
        rejects("ann_target_component", "U0235", 11);
        rejects("ann_target_fn", "U0235", 11);
        rejects("ann_unknown_element", "U0236", 11);
        rejects("ann_shorthand_many", "U0236", 11);
        rejects("ann_dup_element", "U0236", 11);
        rejects("ann_missing_value", "U0237", 11);
        rejects("ann_missing_second", "U0237", 11);
        rejects("ann_type_int", "U0238", 11);
        rejects("ann_type_bool", "U0238", 11);
        rejects("ann_type_string", "U0238", 11);
        rejects("ann_int_range", "U0238", 11);
        rejects("ann_enum_missing", "U0238", 11);
        rejects("ann_enum_number", "U0238", 11);
        rejects("ann_interpolation", "U0238", 11);
        rejects("ann_null", "U0238", 11);
        rejects("ann_dup", "U0239", 12);
        rejects("ann_repeat", "U0901", 12);
        rejects("ann_type_use", "U0901", 11);
        rejects("ann_wide", "U0901", 11);
        rejects("ann_compiler_attr", "U0901", 11);
        rejects("ann_on_enum", "U0901", 11);
        rejects("ann_array_wrong", "U0238", 11);
        rejects("ann_huge_int", "U0238", 5);
        rejects("ann_nested_array", "U0238", 5);
        rejects("ann_empty_target", "U0235", 5);
        rejects("ann_hidden", "U0234", 5);
        rejects("ann_big_array", "U0238", 3);
        rejects("ann_big_string", "U0238", 3);
        rejects("private_type", "U0901", 2);
        rejects("class_extend_final", "U0218", 3);
        rejects("class_extend_unknown", "U0201", 2);
        rejects("class_extend_record", "U0218", 3);
        rejects("class_extend_java", "U0218", 5);          // a final Java class cannot be extended
        rejects("class_cycle", "U0230", 3);
        rejects("class_missing_override", "U0225", 7);
        rejects("class_override_nothing", "U0226", 7);
        rejects("class_override_signature", "U0229", 7);
        rejects("class_field_unassigned", "U0222", 2);
        rejects("class_field_unassigned_branch", "U0222", 4);
        rejects("class_this_before_init", "U0223", 5);
        rejects("class_this_escape", "U0223", 5);
        rejects("class_read_before_assign", "U0215", 6);
        rejects("class_super_not_first", "U0224", 9);
        rejects("class_super_no_parent", "U0224", 4);
        rejects("class_super_missing", "U0224", 6);
        rejects("class_super_arity", "U0224", 6);
        rejects("class_private_field", "U0228", 6);
        rejects("class_private_method", "U0228", 6);
        rejects("class_let_assign", "U0214", 6);
        rejects("class_let_twice", "U0214", 6);
        rejects("class_let_in_method", "U0214", 5);
        rejects("class_field_unknown", "U0203", 4);
        rejects("class_method_unknown", "U0203", 4);
        rejects("class_ctor_arity", "U0216", 6);
        rejects("class_dup_init", "U0207", 4);
        rejects("class_dup_method", "U0207", 4);
        rejects("class_dup_field", "U0206", 4);
        rejects("class_fn_clash", "U0207", 3);
        rejects("class_class_clash", "U0501", 2);
        rejects("class_return_in_init", "U0901", 4);
        rejects("class_unit_field", "U0202", 3);
        rejects("class_field_type", "U0202", 3);
        rejects("class_nullable_receiver", "U0304", 6);
        rejects("class_wrong_subtype", "U0202", 8);
        rejects("class_missing_return", "U0210", 3);
        rejects("class_record_assign", "U0214", 4);
        rejects("class_assign_java_field", "U0203", 3);
        rejects("continue_outside", "U0217", 3);
        rejects("break_in_if_outside", "U0217", 3);
        rejects("after_break", "U0211", 5);
        rejects("after_infinite_loop", "U0211", 4);
        rejects("while_not_bool", "U0202", 3);
        rejects("range_not_int", "U0202", 3);
        rejects("for_var_shadow", "U0206", 4);
        rejects("missing_return_while", "U0210", 2);
        rejects("missing_return_break", "U0210", 2);
        rejects("narrow_after_assign", "U0304", 6);
        rejects("narrow_in_loop", "U0304", 7);
        // The compiler reads the TARGET JDK (21), not the JDK it runs on (25): Math.powExact(int, int) exists only in 25.
        rejects("not_in_target_jdk", "U0203", 3);
        // The same program that failed for lack of a stub passes with it.
        var chain = compile("bad/no_stub_chain.uira", "stubs/jdk.stub");
        that(chain.getKey() == 0, "no_stub_chain compiles once the stub says trim() is non-null: " + chain.getValue());

        // Stub diagnostics.
        var conflict = compile("ok/greetings.uira", "stubs/jdk.stub", "stubs/conflict.stub", "stubs/lib.stub");
        that(conflict.getKey() == 1 && conflict.getValue().contains("error[U0401]") && conflict.getValue().contains("jdk.stub:6") && conflict.getValue().contains("conflict.stub:5"),
                "two stubs that disagree: U0401 naming both lines:\n" + conflict.getValue());
        var nomember = compile("ok/greetings.uira", "stubs/jdk.stub", "stubs/nomember.stub", "stubs/lib.stub");
        that(nomember.getKey() == 1 && nomember.getValue().contains("error[U0402]") && nomember.getValue().contains("trimm"), "a stub for a method the class does not have: U0402:\n" + nomember.getValue());

        // `name Type` without `:` (ADR 0013): the old spelling is one U0101 that says how to write it.
        rejects("colon_param", "U0101", 2);
        rejects("colon_let", "U0101", 3);
        rejects("colon_field", "U0101", 3);
        rejects("colon_record", "U0101", 2);
        rejects("colon_variant", "U0101", 3);
        rejects("param_no_type", "U0101", 2);
        rejects("let_missing_eq", "U0101", 4);       // `let a Int` needs a value: the error is where `=` was expected
        that(compile("bad/colon_param.uira").getValue().contains("help: write `x Int`"), "the help for `x: Int` is `x Int`");
        that(compile("bad/colon_let.uira").getValue().contains("help: write `x MutMap[String, Int]`"), "the help keeps type arguments: `x MutMap[String, Int]`:\n" + compile("bad/colon_let.uira").getValue());
        rejects("colon_eof", "U0101", 3);
        that(compile("bad/colon_eof.uira").getValue().contains("help: write `x Int`") && !compile("bad/colon_eof.uira").getValue().contains("Int}"),
                "the help stops at `}` and the end of the file:\n" + compile("bad/colon_eof.uira").getValue());
        that(compile("bad/param_no_type.uira").getValue().contains("expected the type of `x`"), "a parameter without a type says so");

        // Java arrays (M2 PR 19): `Array[T]`, checked reads, packed varargs.
        rejects("array_index_type", "U0202", 3);          // the index is an Int
        rejects("array_set_null", "U0301", 3);            // `null` is not a String
        rejects("array_set_type", "U0202", 3);
        rejects("array_unknown_method", "U0901", 3);      // `Array[T]` has `get`, `set` and `size`
        rejects("array_nullable_recv", "U0304", 3);
        rejects("array_mismatch", "U0202", 4);            // an `Array[String]` is not an `Array[Int]`
        rejects("array_for_nullable", "U0202", 3);
        rejects("array_type_args", "U0202", 2);
        rejects("varargs_wrong_elem", "U0203", 4);        // `String...` does not take Ints
        rejects("array_char", "U0203", 4);                // `char[]` is not expressible yet
        rejects("varargs_null_element", "U0301", 4);      // the elements of a packed array are `String`, not `?String`
        rejects("array_boxed_nullable", "U0203", 4, "stubs/boxed_maybe.stub");     // `Integer[]` with nullable elements would need `?Int`
        rejects("array_nullable_int", "U0901", 2);        // `?Int` is not a type yet
        rejects("java_iface_missing", "U0232", 3);        // a Java interface method with no body here
        rejects("java_iface_no_override", "U0225", 5);    // implementing a Java method needs `override`
        rejects("java_iface_wrong_sig", "U0229", 5);      // another descriptor than Java's
        rejects("java_iface_nullable_param", "U0229", 6); // Java may pass null: `s ?String`
        rejects("java_iface_generic", "U0901", 3);        // generic Java interfaces come with lambdas
        rejects("java_class_super", "U0901", 5);          // a generic Java class cannot be extended yet
        rejects("java_super_enum", "U0218", 5);
        rejects("java_super_private_ctor", "U0203", 5);            // no constructor a subclass can call
        rejects("java_super_final_method", "U0229", 7);
        rejects("java_super_no_override", "U0225", 7);
        rejects("java_super_abstract", "U0232", 5);
        rejects("java_super_no_default_ctor", "U0224", 6);
        rejects("java_super_bad_args", "U0203", 6);
        rejects("java_super_null_param", "U0229", 7);
        rejects("java_super_use_before_super", "U0223", 8);
        rejects("java_iface_not_implemented", "U0203", 7);// `Plain` is not a `Handler`
        rejects("java_iface_default_nullable", "U0229", 5);        // a default promises non-null: no `?String` override
        rejects("java_iface_merged_nullness", "U0229", 5);         // `Vague` and `Sure` declare `get`: the promise of `Sure` binds
        rejects("java_iface_merged_nullness_rev", "U0229", 5);     // ... in either order
        rejects("java_iface_conflicting_defaults", "U0232", 3);    // two unrelated defaults: the class must choose
        rejects("java_iface_method_generic", "U0901", 3);          // `<T> T pick(T)`
        rejects("java_iface_type_args", "U0229", 5);               // `MutList[Int]` for Java's `List<String>`
        rejects("java_iface_sub_override", "U0229", 9);            // a subclass adds a non-null Java contract and overrides with `?String`
        rejects("java_iface_inherited_nullable", "U0229", 7);      // an inherited `?String` method meets a non-null Java default
        rejects("java_iface_overloads", "U0229", 5);               // `f(int)` is left abstract: `f(String)` has the same arity
        rejects("java_iface_default_inherited", "U0232", 6);       // `DefA` in the superclass and `DefB` here compete
        rejects("java_iface_nested_generic", "U0901", 3);          // `List<T> items()` through a specialized child interface
        rejects("java_iface_accessor", "U0207", 4);                // the getter of `pub var name ?String` would override a non-null default
        rejects("java_iface_accessor_inherited", "U0207", 7);      // ... also when the field is inherited
        rejects("overload_ambiguous_null", "U0204", 4);            // `null` fits `String` and `StringBuilder`: neither is more specific
        rejects("overload_ambiguous_two", "U0204", 8);             // (Handler, Object) against (Object, Handler)
        rejects("overload_ambiguous_widening", "U0204", 4);        // (int, long) against (long, int) for (1, 2)
        rejects("overload_ambiguous_tail", "U0204", 4);            // `String...` against `StringBuilder...` with no argument
        rejects("lambda_two_abstract", "U0202", 8);                // `Two` has two abstract methods
        rejects("lambda_arity", "U0216", 8);                       // `Op.apply` takes 2 parameters
        rejects("lambda_not_iface", "U0203", 8);                   // a `String` where `Tag` is wanted
        rejects("lambda_alone", "U0202", 8);                       // a lambda has no type of its own
        rejects("lambda_user_fn", "U0202", 8);                     // only Java methods take lambdas for now
        rejects("lambda_clash", "U0206", 9);                       // a lambda parameter hides a variable
        rejects("lambda_contract_a", "U0301", 6);                  // `Both2` promises a non-null result, whichever interface comes first
        rejects("lambda_contract_b", "U0301", 6);
        rejects("lambda_default_redeclared", "U0202", 6);          // a child redeclares a parent's default as abstract: two methods to implement
        rejects("lambda_not_public", "U0203", 6);                  // a package-private interface cannot be implemented from another package
        rejects("lambda_break", "U0217", 7);                       // a `break` in a lambda does not reach the outer loop
        rejects("lambda_mutable", "U0201", 9);                     // a `var` is not captured
        rejects("lambda_generic_wildcard", "U0901", 6);            // `Function<? super String, ? extends String>`: wildcards are not read yet
        rejects("lambda_generic_inherited", "U0901", 6);           // `UnOp<T> extends Function<T, T>`: the method comes from another generic interface
        rejects("lambda_generic_poly", "U0901", 6);                // `<T> T poly(Supplier<T>)`: the type argument is a type variable
        rejects("lambda_generic_result", "U0202", 6);              // `Function<String, Int>`: the lambda returns a `String`
        rejects("lambda_generic_param", "U0202", 6);               // the parameter is a `String`, not an `Int`
        rejects("lambda_generic_arity", "U0216", 6);               // `BiFunction.apply` takes 2 parameters
        rejects("lambda_generic_array", "U0901", 6);               // `T[] all(T)`: a type variable inside another type
        rejects("lambda_generic_list", "U0901", 6);                // `List<T> wrap(T)`
        rejects("construct_type_args", "U0202", 6);                // `Cell<T>` takes one type argument
        rejects("construct_no_type_args", "U0202", 6);             // a generic class needs its type arguments written
        rejects("construct_abstract", "U0203", 6);
        rejects("construct_interface", "U0203", 6);
        rejects("construct_wrong_arg", "U0203", 6);               // no `Cell(Int)` for a `Cell[String]`
        rejects("construct_no_overload", "U0203", 6);              // no `Counter(Bool)`
        rejects("construct_bound", "U0202", 6);                   // `Bound<T extends Number>` does not take `String`
        rejects("construct_bound_intersection", "U0202", 6);       // `Number & Comparable<T>`: every bound is checked
        rejects("construct_bound_var", "U0901", 6);                // `U extends T`: not checked yet
        rejects("construct_bound_param", "U0901", 6);              // `T extends Comparable<String>`: the type argument of a bound is not checked yet
        rejects("construct_bound_array", "U0202", 6);              // an array does not fit a `Serializable` bound yet
        rejects("construct_method_bound", "U0203", 6);             // `<U extends T> Loose(U)`: not expressible, so no constructor fits
        rejects("method_type_link", "U0203", 7);                   // `<U> put(Sink<U>, U)` links two parameters: not expressible
        rejects("method_type_shared", "U0203", 7);                 // `<U> both(U, U)`
        rejects("method_type_bound_nested", "U0203", 7);           // `<U extends Number> bounded(Sink<U>)`: the bound is lost in a raw `Sink`
        rejects("method_type_bound_link", "U0203", 7);             // `<U, V extends U> viaBound(Sink<U>, V)`: linked through the bound
        rejects("result_q_not_result", "U0307", 7);                // `?` on an `Int`
        rejects("result_q_plain_fn", "U0307", 9);                  // `?` in a function that does not return a `Result`
        rejects("result_q_error_type", "U0303", 9);                // a `Throwable` error is not an `IOException`: no conversion
        rejects("result_dropped", "U0306", 9);                     // a `Result` that is dropped
        rejects("result_fail_plain_fn", "U0308", 7);               // `fail` in a function that returns an `Int`
        rejects("result_fail_arg", "U0308", 7);                    // `fail(1)`
        rejects("result_fail_message_for_io", "U0308", 7);         // a message builds a `Failure`, not an `IOException`
        rejects("result_error_not_throwable", "U0302", 6);         // `Result[Int, String]`
        rejects("result_try_removed", "U0201", 4);
        rejects("class_primary_arity", "U0216", 4);                // `A()` where the primary constructor takes an Int
        rejects("class_primary_init", "U0101", 3);                 // a primary constructor and an `init`
        rejects("class_default_order", "U0101", 2);                // `y Int` after a parameter with a default
        rejects("class_super_args", "U0224", 3);                   // `: A()` where A's constructor takes an Int
        rejects("open_override_final", "U0227", 6);                // overriding a method that is not `open`
        rejects("open_on_field", "U0105", 3);                      // `open` on a field
        rejects("when_value_call", "U0901", 3);                    // a `when` on a number whose subject is a call
        rejects("when_value_no_wildcard", "U0212", 2);             // a `when` on a number with no `_` arm
        rejects("result_inject_let", "U0202", 3);                  // `r !Int = 5`: a plain value becomes a Result only at a return
        rejects("result_ok_no_context", "U0202", 3);               // `r := Ok(1)` has no Result type to build
        rejects("result_inject_argument", "U0202", 4);             // `g(5)` where g takes a `!Int`
        rejects("result_ok_wrong_type", "U0202", 3);               // `Ok("x")` in a function that returns `!Int`                 // `try[E]` was removed: `try` is an unknown name
        rejects("result_match_missing", "U0212", 9);               // `Result.Err` is not covered
        rejects("result_arity", "U0202", 6);                       // `Result[Int]`
        rejects("result_wrong_success", "U0202", 7);               // a `String` where the success type is `Int`
        rejects("result_init_q", "U0307", 9);                      // `?` in an `init`: it returns nothing
        rejects("result_nested_inject", "U0202", 4);               // `!!Int`: the success is itself a Result, so it is not wrapped twice
        rejects("java_field_write_final", "U0214", 7);
        rejects("java_field_write_type", "U0202", 7);
        rejects("java_field_write_missing", "U0203", 7);
        rejects("ctor_escape_uira", "U0223", 4);                    // a superclass's `init` cannot call an override: Uira stops it before any field is unset
        rejects("java_super_this_method", "U0223", 6);
        rejects("java_super_lambda_this", "U0201", 8);       // a lambda cannot see `this` at all
        rejects("construct_inner", "U0901", 6);                    // an inner class needs its outer instance
        rejects("construct_unknown", "U0203", 6);
        rejects("construct_lambda_no_param", "U0202", 6);          // `Cell(T)` is not a functional interface
        rejects("lambda_generic_nullable_in", "U0301", 6);         // `Function<?String, String>`: `s` may be null
        rejects("array_unit", "U0202", 2);

        // Type paths in stubs (M2 PR 18): each contract is placed in the member's generic signature, or reported.
        var paths = compile("ok/greetings.uira", "stubs/jdk.stub", "stubs/paths.stub", "stubs/lib.stub");
        for (String want : List.of("paths.stub:6: there is no type argument 1 at `return<1>`", "paths.stub:7: `return[]` is not an array",
                "paths.stub:8: `return<0>?` is not a wildcard", "paths.stub:9: `type` is for fields", "paths.stub:13: a primitive (`int`) is never null",
                "paths.stub:14: `count` has 1 parameter: there is no `param 1`", "paths.stub:18: `param 0<0>?` has a lower bound", "paths.stub:20: `setLabel` returns void",
                "paths.stub:22: a constructor has no `return`", "paths.stub:24: a field takes `type`, not `return`", "paths.stub:25: `demo.gen.Generic` has no field `nothing`"))
            that(paths.getValue().contains("error[U0402]: " + want), "stub type paths: U0402 `" + want + "`:\n" + paths.getValue());
        that(paths.getValue().contains("error[U0403]: paths.stub:10: a type path has at most 16 steps"), "a type path of 17 steps is U0403:\n" + paths.getValue());
        that(paths.getValue().contains("error[U0403]: paths.stub:11: expected `return`"), "a malformed contract is U0403:\n" + paths.getValue());
        that(!paths.getValue().contains("paths.stub:16") && !paths.getValue().contains("paths.stub:26"), "a valid wildcard path, and the contracts under a member already reported, say nothing:\n" + paths.getValue());
        that(paths.getValue().contains("error[U0403]: paths.stub:28: expected `return`") && paths.getValue().contains("error[U0403]: paths.stub:29: expected `return`"),
                "an index with a leading zero (`<01>`, `param 00`) is U0403, so one place has one spelling:\n" + paths.getValue());
        that(paths.getValue().lines().filter(l -> l.contains("paths.stub")).count() == 15, "paths.stub: exactly 15 diagnostics:\n" + paths.getValue());
        // `override` counts in either order of two stubs that agree.
        for (String[] order : new String[][] {{"stubs/override_first.stub", "stubs/override_plain.stub"}, {"stubs/override_plain.stub", "stubs/override_first.stub"}}) {
            var ov = compile("ok/java_field_override.uira", order);
            that(ov.getKey() == 0 && ov.getValue().isEmpty(), "`override` settles the class file's @Nullable with the stubs in the order " + Arrays.toString(order) + ":\n" + ov.getValue());
        }

        // Java fields and generic signatures (M2 PR 18).
        rejects("java_field_static", "U0203", 4);        // an instance field read from the class
        rejects("java_field_instance", "U0203", 4);      // a static field read from an object
        rejects("java_field_nullable", "U0301", 4);      // a mutable Java field is `?T`
        rejects("java_field_missing", "U0203", 4);
        rejects("java_field_conflict", "U0401", 4, "stubs/field_conflict.stub");
        rejects("java_generic_arg", "U0202", 5);         // `List<String>` is not a `MutList[Int]`
        rejects("java_generic_view", "U0202", 4);        // a read-only `[String]` must not reach Java code that can modify it
        rejects("java_elem_nullable", "U0301", 6);       // `List<@Nullable String>`: the elements are `?String`

        // Programs of several files: each folder under multi/bad has an `expect` file with one `CODE file:line` per error, and the
        // compiler must print exactly those, in that order, every time.
        try (var dirs = Files.list(tests.resolve("multi/bad"))) {
            for (Path dir : (Iterable<Path>) dirs.sorted()::iterator) {
                List<String> want = Files.readAllLines(dir.resolve("expect")).stream().filter(l -> !l.isBlank()).toList();
                var first = compileDir(dir);
                var second = compileDir(dir);
                List<String> got = first.getValue().lines().filter(l -> l.contains(": error[")).map(l -> {
                    String[] p = l.split(":", 3);
                    return l.substring(l.indexOf("error[") + 6, l.indexOf(']', l.indexOf("error["))) + " " + p[0] + ":" + p[1];
                }).toList();
                that(first.getKey() == 1 && got.equals(want), "multi/bad/" + dir.getFileName() + ": expected " + want + ", got " + got + "\n" + first.getValue());
                that(first.getValue().equals(second.getValue()), "multi/bad/" + dir.getFileName() + ": the diagnostics are the same on every run");
            }
        }
        // The order of the files must not change the answer: the same diagnostics, and the same IR for every file.
        try (var dirs = Files.list(tests.resolve("multi"))) {
            List<Path> all = new ArrayList<>();
            for (Path kind : (Iterable<Path>) dirs.sorted()::iterator) try (var cases = Files.list(kind)) { cases.sorted().forEach(all::add); }
            for (Path dir : all) {
                List<Compiler.Source> src = new ArrayList<>();
                try (var walk = Files.walk(dir)) {
                    for (Path p : (Iterable<Path>) walk.filter(f -> f.toString().endsWith(".uira")).sorted()::iterator)
                        src.add(new Compiler.Source(dir.relativize(p).toString(), Files.readString(p)));
                }
                List<Compiler.Source> reversed = new ArrayList<>(src);
                Collections.reverse(reversed);
                var one = analyse(src);
                var two = analyse(reversed);
                that(one.equals(two), dir.getParent().getFileName() + "/" + dir.getFileName() + ": the same result with the files in the other order\n  " + one + "\n  " + two);
            }
        }
        var multi = compileDir(tests.resolve("multi/ok/calls"));
        that(multi.getKey() == 0 && multi.getValue().isEmpty(), "multi/ok/calls compiles: " + multi.getValue());

        // The IR is what the golden file says.
        PrintStream old = System.out;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf, true));
        int exit;
        try { exit = Main.run(tests.resolve("ok/greetings.uira"), Files.createTempDirectory("uirac"), jdk21, List.of(Path.of(System.getProperty("lib"))),
                List.of(tests.resolve("stubs/jdk.stub"), tests.resolve("stubs/lib.stub")), true); }
        finally { System.setOut(old); }
        Path golden = tests.resolve("ok/greetings.ir");
        that(exit == 0 && !buf.toString().isEmpty(), "--ir compiles and prints");
        if ("1".equals(System.getenv("UIRA_BLESS"))) { Files.writeString(golden, buf.toString()); System.out.println("blessed " + golden + ": read `git diff`"); }
        else that(buf.toString().equals(Files.readString(golden)), "the typed IR of greetings.uira equals ok/greetings.ir (UIRA_BLESS=1 to regenerate)");

        truncations(a.length > 2 ? Path.of(a[2]) : null);
        System.out.println("CompilerTest: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
