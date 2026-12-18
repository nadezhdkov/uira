import java.io.*;
import java.nio.file.*;
import java.util.*;
import uirac.*;

/** Every error code the prototype produces has a program that produces it, and nothing else. Runs on JDK 25. */
public final class CompilerTest {
    static int passed, failed;
    static Path tests;

    static void that(boolean ok, String what) { if (ok) passed++; else { failed++; System.out.println("FAIL: " + what); } }

    /** Compiles `file`; returns the exit code and what the compiler printed to stderr. */
    static Map.Entry<Integer, String> compile(String file) throws Exception {
        PrintStream old = System.err;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setErr(new PrintStream(buf, true));
        int code;
        try {
            code = Main.run(tests.resolve(file), Files.createTempDirectory("uirac"), false);
        } finally { System.setErr(old); }
        return Map.entry(code, buf.toString());
    }

    /** What the order of the files must not change: the diagnostics (as a set) and the IR of each file class. */
    static String analyse(List<Compiler.Source> sources) throws Exception {
        {
            Compiler.Result r = Compiler.compile(sources);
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
        try { code = Main.run(dir, Files.createTempDirectory("uirac"), false); }
        finally { System.setErr(old); }
        return Map.entry(code, buf.toString());
    }

    static void rejects(String file, String code, int line) throws Exception {
        var r = compile("bad/" + file + ".uira");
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
        {
            for (Path f : files) {
                String src = Files.readString(f);
                for (int k = 0; k <= src.length(); k++) {
                    cuts++;
                    try { Compiler.compile(List.of(new Compiler.Source("probe.uira", src.substring(0, k)))); }
                    catch (Throwable t) { that(false, "truncation of " + f + " at " + k + ": " + t); break; }
                }
            }
        }
        that(files.size() > 10, "truncations: " + files.size() + " programs cut, " + cuts + " cuts, no exception");
    }

    public static void main(String[] a) throws Exception {
        tests = Path.of(a[0]);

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
        rejects("prim_type_args", "U0901", 2);
        rejects("mut_ctor_error", "U0101", 3);
        rejects("nullable_as_nonnull", "U0301", 3);
        rejects("nullable_argument", "U0301", 3);
        rejects("import_java", "U0208", 2);                        // no Java class can be imported (ADR 0021)
        rejects("unknown_class_construct", "U0203", 3);            // only `MutList`, `MutMap` and `MutSet` take type arguments
        rejects("result_error_throwable", "U0302", 3);             // an error type that is not an `Error`
        rejects("record_non_interface", "U0240", 3);               // a record implements interfaces only
        rejects("int_parse_number", "U0202", 3);                   // `Int.parse` takes a `String`
        rejects("int_unknown_function", "U0203", 3);               // `Int.parse` is the only function of `Int`
        rejects("sort_other_type", "U0202", 5);                    // `sort` orders `Int`, `Long` and `String` only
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
        rejects("record_unknown_type", "U0201", 2);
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
        rejects("class_this_in_super", "U0223", 4);
        rejects("class_accessor_override", "U0207", 6);
        rejects("class_accessor_clash", "U0207", 4);
        rejects("class_object_method", "U0207", 3);
        rejects("class_cycle_use", "U0230", 3);
        rejects("class_private_override", "U0229", 6);
        rejects("class_unit_param", "U0202", 2);
        rejects("class_super_inherited_field", "U0223", 4);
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
        rejects("private_type", "U0901", 2);
        rejects("class_extend_final", "U0218", 3);
        rejects("class_extend_unknown", "U0201", 2);
        rejects("class_extend_record", "U0218", 3);
        rejects("class_cycle", "U0230", 3);
        rejects("class_missing_override", "U0225", 7);
        rejects("class_override_nothing", "U0226", 7);
        rejects("class_override_signature", "U0229", 7);
        rejects("class_field_unassigned", "U0222", 2);
        rejects("class_super_missing", "U0224", 4);
        rejects("class_private_field", "U0228", 6);
        rejects("class_private_method", "U0228", 6);
        rejects("class_let_assign", "U0214", 6);
        rejects("class_let_in_method", "U0214", 5);
        rejects("class_field_unknown", "U0203", 4);
        rejects("class_method_unknown", "U0203", 4);
        rejects("class_dup_method", "U0207", 4);
        rejects("class_dup_field", "U0206", 4);
        rejects("class_fn_clash", "U0207", 3);
        rejects("class_class_clash", "U0501", 2);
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
        rejects("int_nullable_as_int", "U0301", 3);
        rejects("long_into_nullable_int", "U0202", 3);
        rejects("long_nullable_into_int", "U0202", 3);
        rejects("int_nullable_arith", "U0202", 3);
        rejects("int_nullable_compare", "U0202", 3);
        rejects("array_nullable_int", "U0901", 2);        // `?Int` is a type, but not the element of an array
        rejects("lambda_alone", "U0901", 8);                       // there are no function types yet (ADR 0021)
        rejects("lambda_user_fn", "U0901", 8);
        rejects("result_q_not_result", "U0307", 7);                // `?` on an `Int`
        rejects("result_q_plain_fn", "U0307", 9);                  // `?` in a function that does not return a `Result`
        rejects("result_q_error_type", "U0303", 12);               // an `Error` is not an `Oops`: no conversion
        rejects("result_dropped", "U0306", 9);                     // a `Result` that is dropped
        rejects("result_fail_plain_fn", "U0308", 7);               // `fail` in a function that returns an `Int`
        rejects("result_fail_arg", "U0308", 7);                    // `fail(1)`
        rejects("result_fail_message_for_io", "U0308", 10);        // a message builds a `Failure`, which is not an `Oops`
        rejects("result_error_not_throwable", "U0302", 6);         // `Result[Int, String]`: a `String` is not an `Error`
        rejects("result_try_removed", "U0201", 4);
        rejects("record_method_clash", "U0207", 4);                // a method named like a component
        rejects("record_error_missing_cause", "U0232", 3);         // a record that names `Error` implements both methods
        rejects("record_field_in_body", "U0901", 4);               // a record's data is its header
        rejects("record_open_method", "U0105", 4);                 // a record is final
        rejects("error_missing_message", "U0232", 3);              // a class that names `Error` implements `message()` (ADR 0023)
        rejects("error_fail_message_own", "U0308", 9);             // `fail("text")` builds a `Failure`, which is not a `Broken`
        rejects("class_primary_arity", "U0216", 4);                // `A()` where the primary constructor takes an Int
        rejects("class_primary_init", "U0103", 3);                 // `init` next to a primary constructor
        rejects("class_default_order", "U0101", 2);                // `y Int` after a parameter with a default
        rejects("class_super_args", "U0224", 3);                   // `: A()` where A's constructor takes an Int
        rejects("open_override_final", "U0227", 6);                // overriding a method that is not `open`
        rejects("open_on_field", "U0105", 3);                      // `open` on a field
        rejects("when_value_call", "U0901", 3);                    // a `when` on a number whose subject is a call
        rejects("when_value_no_wildcard", "U0212", 2);             // a `when` on a number with no `_` arm
        rejects("result_inject_let", "U0202", 3);                  // `r !Int = 5`: a plain value becomes a Result only at a return
        rejects("result_ok_no_context", "U0202", 3);               // `r := Ok(1)` has no Result type to build
        rejects("result_inject_argument", "U0202", 4);             // `g(5)` where g takes a `!Int`
        rejects("result_ok_wrong_type", "U0202", 3);               // `Ok("x")` in a function that returns `!Int`
        rejects("annotation_removed", "U0103", 3);                 // `@Tag`: Uira has no annotations (ADR 0021)                 // `try[E]` was removed: `try` is an unknown name
        rejects("result_match_missing", "U0212", 9);               // `Result.Err` is not covered
        rejects("result_arity", "U0202", 6);                       // `Result[Int]`
        rejects("result_wrong_success", "U0202", 7);               // a `String` where the success type is `Int`
        rejects("result_nested_inject", "U0202", 4);               // `!!Int`: the success is itself a Result, so it is not wrapped twice
        rejects("array_unit", "U0202", 2);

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
        try { exit = Main.run(tests.resolve("run/result_prelude/main.uira"), Files.createTempDirectory("uirac"), true); }
        finally { System.setOut(old); }
        Path golden = tests.resolve("golden/result_prelude.ir");
        that(exit == 0 && !buf.toString().isEmpty(), "--ir compiles and prints");
        if ("1".equals(System.getenv("UIRA_BLESS"))) { Files.writeString(golden, buf.toString()); System.out.println("blessed " + golden + ": read `git diff`"); }
        else that(buf.toString().equals(Files.readString(golden)), "the typed IR of run/result_prelude equals golden/result_prelude.ir (UIRA_BLESS=1 to regenerate)");

        truncations(a.length > 1 ? Path.of(a[1]) : null);
        System.out.println("CompilerTest: " + passed + "/" + (passed + failed) + " checks passed");
        if (failed > 0) System.exit(1);
    }
}
