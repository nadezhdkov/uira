package uirac;

import java.util.*;
import uirac.Syntax.*;

/** Lexer and recursive-descent parser. Statements end at a newline or a `}`; the prototype reads them without separators. */
public final class Parser {
    private record Tok(String kind, String text, Pos pos, List<Object> parts, int endLine) {   // kind: id, int, str, p (punctuation), eof
        Tok(String kind, String text, Pos pos) { this(kind, text, pos, null, pos.line()); }
    }

    @SuppressWarnings("serial")
    public static final class ParseError extends RuntimeException {
        final transient Diag diag;
        ParseError(Diag d) { super(d.message()); diag = d; }
        public Diag diag() { return diag; }
    }

    private final List<Tok> toks = new ArrayList<>();
    private int i;
    private int line = 1, col = 1;

    /** A `{expr}` inside a string, kept as source text with the position of its first character. */
    private record Embedded(String src, int line, int col) {}

    public static File parse(String src) {
        Parser p = new Parser(src.replace("\r\n", "\n"), 1, 1);
        return p.file();
    }

    private Parser(String s, int line0, int col0) {
        line = line0; col = col0;
        int n = s.length();
        for (int k = 0; k < n; ) {
            char c = s.charAt(k);
            Pos pos = new Pos(line, col);
            if (c == '\n') { line++; col = 1; k++; continue; }
            if (Character.isWhitespace(c)) { col++; k++; continue; }
            if (c == '/' && k + 1 < n && s.charAt(k + 1) == '/') { while (k < n && s.charAt(k) != '\n') k++; continue; }
            boolean raw = c == 'r' && k + 1 < n && s.charAt(k + 1) == '"';
            if (raw || c == '"') { k = string(s, k + (raw ? 1 : 0), raw, pos); continue; }
            if (Character.isLetter(c) || c == '_') {
                int e = k; while (e < n && (Character.isLetterOrDigit(s.charAt(e)) || s.charAt(e) == '_')) e++;
                toks.add(new Tok("id", s.substring(k, e), pos)); col += e - k; k = e; continue;
            }
            if (Character.isDigit(c)) {
                int e = k; while (e < n && Character.isDigit(s.charAt(e))) e++;
                if (e < n && s.charAt(e) == 'L' && !(e + 1 < n && (Character.isLetterOrDigit(s.charAt(e + 1)) || s.charAt(e + 1) == '_'))) {
                    toks.add(new Tok("long", s.substring(k, e), pos));
                    col += e + 1 - k; k = e + 1; continue;
                }
                if (e < n && (Character.isLetter(s.charAt(e)) || s.charAt(e) == '_'))
                    throw new ParseError(Diag.at("U0901", pos, "this numeric literal is not supported yet", "`Int` and `Long` (`5L`) literals exist; `Float` comes later"));
                toks.add(new Tok("int", s.substring(k, e), pos));
                col += e - k; k = e; continue;
            }
            String two = k + 1 < n ? s.substring(k, k + 2) : "";
            if (List.of("->", "==", "!=", "<=", ">=", "+%", "-%", "*%", "&&", "||", "..", "=>", "??").contains(two)) { toks.add(new Tok("p", two, pos)); k += 2; col += 2; continue; }
            if ("(){}[]@:,.+-*/%<>=?!".indexOf(c) >= 0) { toks.add(new Tok("p", String.valueOf(c), pos)); k++; col++; continue; }
            throw new ParseError(Diag.at("U0101", pos, "unexpected character `" + c + "`"));
        }
        toks.add(new Tok("eof", "end of file", new Pos(line, col)));
    }

    /**
     * Lexes a string whose opening quote is at `k` (`raw` strings start one character earlier, at `r`). Handles `"..."`, `"""..."""`,
     * escapes, `{expr}` parts and, for a block, the indentation rule: the closing line's indentation is removed from every line, and the
     * first and last line breaks are not part of the string. Returns the index after the closing quote.
     */
    private int string(String s, int k, boolean raw, Pos pos) {
        int n = s.length();
        boolean block = s.startsWith("\"\"\"", k);
        int start = k + (block ? 3 : 1);
        int e = start, depth = 0;
        while (true) {
            if (e >= n) throw new ParseError(Diag.at("U0102", pos, "unterminated string"));
            char c = s.charAt(e);
            if (depth == 0) {
                if (block ? s.startsWith("\"\"\"", e) : c == '"') break;
                if (c == '\n' && !block) throw new ParseError(Diag.at("U0102", pos, "unterminated string", "use \"\"\" for a string over several lines"));
                if (!raw && c == '\\') { e += 2; continue; }
                if (!raw && c == '{') depth = 1;
            } else if (c == '{') depth++;
            else if (c == '}') depth--;
            else if (c == '"') e = skipInner(s, e, n);     // a string inside `{...}`: skip it whole
            e++;
        }
        String body = s.substring(start, e);
        int end = e + (block ? 3 : 1);
        int[] indent = {0};
        if (block) body = dedent(body, pos, indent);
        List<Object> parts = raw ? List.of(body) : pieces(body, pos, block, indent[0]);
        for (int q = k - (raw ? 1 : 0); q < end; q++) { if (s.charAt(q) == '\n') { line++; col = 1; } else col++; }
        toks.add(new Tok("str", body, pos, parts, line));
        return end;
    }

    /** At the opening quote of a string inside `{...}`: the index of its closing quote. `r"..."` has no escapes. */
    private static int skipInner(String s, int open, int n) {
        boolean raw = open > 0 && s.charAt(open - 1) == 'r' && (open < 2 || !(Character.isLetterOrDigit(s.charAt(open - 2)) || s.charAt(open - 2) == '_'));
        int e = open + 1;
        while (e < n && s.charAt(e) != '"' && s.charAt(e) != '\n') { if (!raw && s.charAt(e) == '\\') e++; e++; }
        return Math.min(e, n - 1);
    }

    /** The text block rule: drop the line break after the opening quotes and the one before the closing quotes, remove the closing line's indentation. */
    private String dedent(String body, Pos pos, int[] indentOut) {
        int nl = body.indexOf('\n');
        if (nl < 0 || !body.substring(0, nl).isBlank()) throw new ParseError(Diag.at("U0102", pos, "a `\"\"\"` string starts on the line after the quotes"));
        String rest = body.substring(nl + 1);
        int last = rest.lastIndexOf('\n');
        String closing = last < 0 ? rest : rest.substring(last + 1);
        if (!closing.isBlank()) throw new ParseError(Diag.at("U0102", pos, "the closing `\"\"\"` must be on its own line"));
        indentOut[0] = closing.length();
        String lines = last < 0 ? "" : rest.substring(0, last);
        StringBuilder out = new StringBuilder();
        String[] ls = lines.isEmpty() && last < 0 ? new String[0] : lines.split("\n", -1);
        for (int q = 0; q < ls.length; q++) {
            String l = ls[q];
            if (l.isBlank()) l = "";
            else if (l.startsWith(closing)) l = l.substring(closing.length());
            else throw new ParseError(Diag.at("U0102", new Pos(pos.line() + 1 + q, 1), "this line is indented less than the closing `\"\"\"`"));
            out.append(q > 0 ? "\n" : "").append(l);
        }
        return out.toString();
    }

    /** Splits string content into literal text (escapes resolved) and `{expr}` parts. */
    private List<Object> pieces(String body, Pos pos, boolean block, int indent) {
        List<Object> out = new ArrayList<>();
        StringBuilder lit = new StringBuilder();
        for (int q = 0; q < body.length(); q++) {
            char c = body.charAt(q);
            if (c == '\\' && q + 1 < body.length()) {
                char d = body.charAt(++q);
                switch (d) {
                    case 'n' -> lit.append('\n'); case 't' -> lit.append('\t'); case 'r' -> lit.append('\r'); case '0' -> lit.append('\0');
                    case '"' -> lit.append('"'); case '\\' -> lit.append('\\'); case '{' -> lit.append('{'); case '}' -> lit.append('}');
                    default -> throw new ParseError(Diag.at("U0102", pos, "unknown escape `\\" + d + "`"));
                }
            } else if (c == '{') {
                int depth = 1, e = q + 1;
                while (e < body.length() && depth > 0) {
                    char d = body.charAt(e);
                    if (d == '{') depth++; else if (d == '}') depth--;
                    else if (d == '"') e = skipInner(body, e, body.length());
                    e++;
                }
                if (depth != 0) throw new ParseError(Diag.at("U0102", pos, "`{` in a string is never closed", "write `\\{` for a brace"));
                if (lit.length() > 0) { out.add(lit.toString()); lit.setLength(0); }
                // Where the expression starts in the ORIGINAL source: a block's lines lost `indent` characters and start on the line after the quotes.
                int lineStart = body.lastIndexOf('\n', q) + 1;
                int lineIdx = (int) body.substring(0, q).chars().filter(x -> x == '\n').count();
                int srcLine = block ? pos.line() + 1 + lineIdx : pos.line();
                int srcCol = (q + 1 - lineStart) + 1 + (block ? indent : pos.col());
                out.add(new Embedded(body.substring(q + 1, e - 1), srcLine, srcCol));
                q = e - 1;
            } else lit.append(c);
        }
        if (lit.length() > 0 || out.isEmpty()) out.add(lit.toString());
        return out;
    }

    private Tok peek() { return toks.get(i); }
    private boolean is(String text) { Tok t = peek(); return !t.kind.equals("str") && !t.kind.equals("eof") && t.text.equals(text); }
    private boolean accept(String text) { if (is(text)) { i++; return true; } return false; }
    private Tok expect(String text) {
        if (!is(text)) throw new ParseError(Diag.at("U0101", peek().pos, "expected `" + text + "`, found `" + peek().text + "`"));
        return toks.get(i++);
    }
    private Tok ident() {
        Tok t = peek();
        if (!t.kind.equals("id")) throw new ParseError(Diag.at("U0101", t.pos, "expected a name, found `" + t.text + "`"));
        i++; return t;
    }
    private String qname() { StringBuilder b = new StringBuilder(ident().text); while (accept(".")) b.append('.').append(ident().text); return b.toString(); }

    private final Map<Object, List<Annot>> annots = new IdentityHashMap<>();

    private <T> T noted(T decl, List<Annot> as) { if (!as.isEmpty()) annots.put(decl, as); return decl; }

    /** Zero or more `@Name(args)` in front of a declaration. */
    private List<Annot> annots() {
        List<Annot> out = new ArrayList<>();
        while (is("@")) {
            Pos p = toks.get(i++).pos;
            String name = qname();
            List<AnnotArg> args = new ArrayList<>();
            if (accept("(")) {
                while (!is(")")) {
                    Pos ap = peek().pos;
                    String an = null;
                    if (peek().kind.equals("id") && toks.get(i + 1).text.equals("=") && toks.get(i + 1).kind.equals("p")) { an = toks.get(i).text; i += 2; }
                    args.add(new AnnotArg(ap, an, annotValue()));
                    if (!accept(",")) break;
                }
                expect(")");
            }
            out.add(new Annot(p, name, args));
        }
        return out;
    }

    private AnnotValue annotValue() { return annotValue(false); }

    private static long annotInt(Tok n, boolean negative) {
        try { return negative ? -Long.parseLong(n.text) : Long.parseLong(n.text); }
        catch (NumberFormatException e) { throw new ParseError(Diag.at("U0238", n.pos, "this number is too large for an annotation value")); }
    }

    private AnnotValue annotValue(boolean inArray) {
        Tok t = peek();
        if (accept("-")) {
            Tok n = peek();
            if (!n.kind.equals("int")) throw new ParseError(Diag.at("U0238", n.pos, "an annotation value is a constant: `-` goes before a number"));
            i++;
            return new AVInt(t.pos, annotInt(n, true));
        }
        if (t.kind.equals("int")) { i++; return new AVInt(t.pos, annotInt(t, false)); }
        if (t.kind.equals("str")) {
            StringBuilder b = new StringBuilder();
            for (Object part : t.parts) {
                if (!(part instanceof String s)) throw new ParseError(Diag.at("U0238", t.pos, "an annotation value is a constant: a string with `{...}` is not one", "write the text without interpolation"));
                b.append(s);
            }
            i++;
            return new AVStr(t.pos, b.toString());
        }
        if (is("[")) {
            if (inArray) throw new ParseError(Diag.at("U0238", t.pos, "an annotation array does not contain arrays"));
            i++;
            List<AnnotValue> items = new ArrayList<>();
            while (!is("]")) { items.add(annotValue(true)); if (!accept(",")) break; }
            expect("]");
            return new AVArray(t.pos, items);
        }
        if (t.kind.equals("id")) {
            if (t.text.equals("true") || t.text.equals("false")) { i++; return new AVBool(t.pos, t.text.equals("true")); }
            return new AVName(t.pos, qname());
        }
        throw new ParseError(Diag.at("U0238", t.pos, "an annotation value is a constant (a number, a string, `true`/`false`, an enum constant or a `[...]` of them), found `" + t.text + "`"));
    }

    private Param param() {
        List<Annot> as = annots();
        Tok pn = ident();
        return noted(new Param(pn.pos, pn.text, typeOf(pn)), as);
    }

    /**
     * The type that follows a declared name: `id Long`, with no `:` (ADR 0013). The `:` of earlier versions is an error that says how
     * to write it, so old code gets one clear message instead of "expected a name".
     */
    private TypeRef typeOf(Tok name) {
        if (is(":")) throw new ParseError(Diag.at("U0101", peek().pos, "a type follows the name directly, without `:`", "write `" + name.text + " " + typeHint() + "`"));
        if (!startsType() || peek().pos.line() != lastLine()) throw new ParseError(Diag.at("U0101", peek().pos, "expected the type of `" + name.text + "`, found `" + peek().text + "`", "write `" + name.text + " Int`, with the type after the name"));
        return type();
    }

    /** The text of the type after a stray `:`, for the help line. */
    private String typeHint() {
        StringBuilder b = new StringBuilder();
        int depth = 0;                               // inside `[...]` a comma belongs to the type: `MutMap[String, Int]`
        for (int k = i + 1; k < toks.size() && toks.get(k).pos.line() == peek().pos.line(); k++) {
            String t = toks.get(k).text;
            if (toks.get(k).kind.equals("eof") || t.equals("}") || depth == 0 && (t.equals(",") || t.equals(")") || t.equals("=") || t.equals("{"))) break;
            if (t.equals("[")) depth++;
            if (t.equals("]")) depth--;
            b.append(t);
            if (t.equals(",")) b.append(' ');
        }
        return b.isEmpty() ? "Type" : b.toString();
    }

    /** Can a type start here? A name, `?T`, `[T]`, or `!T` (which `type()` reports as not supported yet). */
    private boolean startsType() { return peek().kind.equals("id") || is("?") || is("[") || is("!"); }

    private File file() {
        expect("package");
        String pkg = qname();
        List<Import> imports = new ArrayList<>();
        while (is("import")) { Pos p = peek().pos; i++; imports.add(new Import(p, qname())); }
        List<Fn> fns = new ArrayList<>();
        List<RecordDecl> records = new ArrayList<>();
        List<EnumDecl> enums = new ArrayList<>();
        List<ClassDecl> classes = new ArrayList<>();
        while (!peek().kind.equals("eof")) {
            Pos ap = peek().pos;
            List<Annot> as = annots();
            if ((is("pub") || is("private")) && List.of("record", "enum", "class", "interface", "open").contains(toks.get(i + 1).text)) {
                // `pub` on a type is accepted: every type is public in the class file, and what is module-internal is the compiler's rule (ADR 0004)
                if (is("private")) throw new ParseError(Diag.at("U0901", peek().pos, "a `private` type is not supported yet", "types are module-internal or `pub`"));
                i++;
            }
            if (is("record")) records.add(noted(record(), as));
            else if (is("enum")) { if (!as.isEmpty()) throw new ParseError(Diag.at("U0901", ap, "an annotation on an enum is not supported yet")); enums.add(enumDecl()); }
            else if (is("class") || is("interface") || is("open") && toks.get(i + 1).text.equals("class")) classes.add(noted(classDecl(), as));
            else fns.add(noted(fn(), as));
        }
        return new File(pkg, imports, fns, records, enums, classes, annots);
    }

    private ClassDecl classDecl() {
        boolean iface = is("interface");
        boolean open = !iface && accept("open");
        Tok kw = iface ? expect("interface") : expect("class");
        Tok name = ident();
        String superName = null; Pos superPos = null;
        List<Ref> ifaces = new ArrayList<>();
        if (accept(":")) {
            if (iface) throw new ParseError(Diag.at("U0901", peek().pos, "an interface extending interfaces is not supported yet"));
            Tok s = dottedIdent(); superName = s.text; superPos = s.pos;
            while (accept(",")) { Tok n = dottedIdent(); ifaces.add(new Ref(n.pos, n.text)); }
        }
        expect("{");
        List<FieldDecl> fields = new ArrayList<>();
        List<InitDecl> inits = new ArrayList<>();
        List<MethodDecl> methods = new ArrayList<>();
        while (!is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            List<Annot> as = annots();
            Pos p = peek().pos;
            String vis = ""; boolean override = false;
            while (is("pub") || is("private") || is("override")) {
                String m = toks.get(i++).text;
                if (m.equals("override")) override = true; else vis = m;
            }
            if (iface && !is("fn")) throw new ParseError(Diag.at("U0901", peek().pos, "an interface has only methods (`fn name(...) -> T`): fields and `init` are not supported in interfaces"));
            if (iface && !vis.isEmpty() || iface && override) throw new ParseError(Diag.at("U0901", p, "an interface method is public and has no modifier"));
            if (is("var") || is("let")) {
                boolean mutable = toks.get(i++).text.equals("var");
                Tok fname = ident();
                TypeRef t = typeOf(fname);
                fields.add(noted(new FieldDecl(p, vis.equals("pub"), mutable, fname.text, t, accept("=") ? expr() : null), as));
            } else if (is("init")) {
                i++;
                expect("(");
                List<Param> ps = new ArrayList<>();
                while (!is(")")) { ps.add(param()); if (!accept(",")) break; }
                expect(")");
                inits.add(noted(new InitDecl(p, ps, block()), as));
            } else if (is("fn")) {
                Tok fk = expect("fn");
                Tok mname = ident();
                expect("(");
                List<Param> ps = new ArrayList<>();
                while (!is(")")) { ps.add(param()); if (!accept(",")) break; }
                expect(")");
                TypeRef ret = accept("->") ? type() : null;
                if (iface && is("{")) throw new ParseError(Diag.at("U0901", peek().pos, "a method with a body in an interface (a default method) is not supported yet"));
                methods.add(noted(new MethodDecl(p, vis, override, mname.text, ps, ret, iface ? null : block()), as));
            } else throw new ParseError(Diag.at("U0101", peek().pos, "expected a field (`var`/`let`), `init` or `fn` in a class, found `" + peek().text + "`"));
        }
        expect("}");
        return new ClassDecl(kw.pos, name.text, open, superName, superPos, fields, inits, methods, iface, ifaces);
    }

    private EnumDecl enumDecl() {
        Tok kw = expect("enum");
        Tok name = ident();
        expect("{");
        List<Variant> vs = new ArrayList<>();
        while (!is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            Tok vn = ident();
            List<Param> comps = new ArrayList<>();
            if (is("(") && peek().pos.line() == vn.pos.line()) {
                i++;
                while (!is(")")) {
                    Tok pn = ident();
                    comps.add(new Param(pn.pos, pn.text, typeOf(pn)));
                    if (!accept(",")) break;
                }
                expect(")");
            }
            vs.add(new Variant(vn.pos, vn.text, comps));
        }
        expect("}");
        return new EnumDecl(kw.pos, name.text, vs);
    }

    /** `if c { a } else { b }` as a value: each branch is one expression in braces, and `else` is required. */
    private Expr ifExpr() {
        Tok kw = expect("if");
        Expr c = expr();
        expect("{");
        Expr then = expr();
        expect("}");
        if (!is("else")) throw new ParseError(Diag.at("U0101", peek().pos, "an `if` that gives a value needs an `else`", "write `if c { a } else { b }`"));
        i++;
        Expr otherwise;
        if (is("if")) otherwise = ifExpr();
        else { expect("{"); otherwise = expr(); expect("}"); }
        return new IfExpr(kw.pos, c, then, otherwise);
    }

    private Expr match() {
        Tok kw = expect("match");
        Expr scrutinee = expr();
        expect("{");
        List<Arm> arms = new ArrayList<>();
        while (!is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            Pos p = peek().pos;
            Tok first = ident();
            Pattern pat;
            if (first.text.equals("_") && !is(".")) pat = new Pattern(first.pos, null, null, null, null);
            else if (first.text.equals("none") && is("=>")) pat = new Pattern(first.pos, null, "none", null, null);          // `none`: the `?T` is null
            else if (first.text.equals("some") && is("(")) {                                                                 // `some(x)`: it is not
                i++;
                Tok b = ident();
                expect(")");
                pat = new Pattern(first.pos, null, "some", List.of(b.text), List.of(b.pos));
            } else {
                expect(".");
                Tok variant = ident();
                List<String> binders = null; List<Pos> bpos = null;
                if (is("(") && peek().pos.line() == variant.pos.line()) {
                    i++;
                    binders = new ArrayList<>(); bpos = new ArrayList<>();
                    while (!is(")")) { Tok b = ident(); binders.add(b.text); bpos.add(b.pos); if (!accept(",")) break; }
                    expect(")");
                }
                pat = new Pattern(first.pos, first.text, variant.text, binders, bpos);
            }
            expect("=>");
            arms.add(new Arm(p, pat, expr()));
        }
        expect("}");
        return new Match(kw.pos, scrutinee, arms);
    }

    private RecordDecl record() {
        Tok kw = expect("record");
        Tok name = ident();
        expect("(");
        List<Param> comps = new ArrayList<>();
        while (!is(")")) {
            comps.add(param());
            if (!accept(",")) break;
        }
        expect(")");
        return new RecordDecl(kw.pos, name.text, comps);
    }

    private Fn fn() {
        String vis = is("pub") || is("private") ? toks.get(i++).text : "";
        Tok kw = expect("fn");
        Tok name = ident();
        expect("(");
        List<Param> ps = new ArrayList<>();
        while (!is(")")) {
            ps.add(param());
            if (!accept(",")) break;
        }
        expect(")");
        TypeRef ret = accept("->") ? type() : null;
        return new Fn(kw.pos, vis, name.text, ps, ret, block());
    }

    /** A name that may be dotted (`Callbacks.Handler`, a nested Java class): the parts must follow each other on one line. */
    private Tok dottedIdent() {
        Tok first = ident();
        StringBuilder sb = new StringBuilder(first.text);
        while (is(".") && i + 1 < toks.size() && toks.get(i + 1).kind.equals("id") && peek().pos.line() == lastLine()) { i++; sb.append('.').append(ident().text); }
        return sb.length() == first.text.length() ? first : new Tok(first.kind, sb.toString(), first.pos, first.parts, first.endLine);
    }

    private TypeRef type() {
        Pos p = peek().pos;
        if (accept("!")) {                                                 // `!T` is `Result[T, Throwable]`
            TypeRef ok = type();
            return new TypeRef(p, "Result", false, List.of(ok, new TypeRef(p, "java.lang.Throwable", false)));
        }
        boolean nullable = accept("?");
        if (accept("[")) {
            TypeRef elem = type();
            expect("]");
            return new TypeRef(p, "[]", nullable, List.of(elem));
        }
        Tok name = dottedIdent();
        if (is("[") && peek().pos.line() == lastLine()) {                  // `MutMap[K, V]`
            i++;
            List<TypeRef> targs = new ArrayList<>();
            do { targs.add(type()); } while (accept(","));
            expect("]");
            return new TypeRef(p, name.text, nullable, targs);
        }
        return new TypeRef(p, name.text, nullable);
    }

    private List<Stmt> block() {
        expect("{");
        List<Stmt> out = new ArrayList<>();
        while (!is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            out.add(stmt());
        }
        expect("}");
        return out;
    }

    private Stmt stmt() {
        Pos p = peek().pos;
        if (is("let") || is("var")) {
            boolean mutable = toks.get(i++).text.equals("var");
            Tok nameTok = ident();
            String name = nameTok.text;
            TypeRef t = is("=") || peek().pos.line() != lastLine() ? null : typeOf(nameTok);      // `let x = 1`, `var x Int = 1`, `var x Int`
            if (!is("=")) {
                if (!mutable) throw new ParseError(Diag.at("U0101", peek().pos, "expected `=`, found `" + peek().text + "`", "a `let` needs a value; use `var x T` for a variable assigned later"));
                if (t == null) throw new ParseError(Diag.at("U0101", peek().pos, "`var " + name + "` needs a type or a value", "write `var " + name + " Int` or `var " + name + " = 0`"));
                return new Let(p, name, t, null, true);
            }
            expect("=");
            return new Let(p, name, t, expr(), mutable);
        }
        if (peek().kind.equals("id") && toks.get(i + 1).kind.equals("p") && toks.get(i + 1).text.equals("=")
                && !List.of("true", "false", "null").contains(peek().text)) {
            Tok name = toks.get(i); i += 2;
            return new Assign(p, name.text, expr());
        }
        if (accept("while")) { Expr c = expr(); return new While(p, c, block()); }
        if (accept("for")) {
            String v = ident().text;
            expect("in");
            Expr from = expr();
            if (accept("..")) { Expr to = expr(); return new ForRange(p, v, from, to, block()); }
            return new ForIn(p, v, from, block());
        }
        if (is("super") && toks.get(i + 1).text.equals("(")) { i += 2; return new SuperCall(p, args()); }
        if (accept("break")) return new Break(p);
        if (accept("continue")) return new Continue(p);
        if (accept("if")) {
            Expr c = expr();
            List<Stmt> then = block(), els = List.of();
            if (accept("else")) els = is("if") ? List.of(stmt()) : block();
            return new If(p, c, then, els);
        }
        if (accept("return")) {
            // A value follows only on the same line as `return`.
            boolean value = !is("}") && peek().pos.line() == p.line();
            return new Return(p, value ? expr() : null);
        }
        Expr e = expr();
        if (is("=") && e instanceof Member m) { i++; return new AssignMember(p, m.recv(), m.name(), expr()); }
        return new Do(p, e);
    }

    private Expr expr() {
        Expr l = and();
        while (is("||")) { Tok op = toks.get(i++); l = new Bin(op.pos, "||", l, and()); }
        return l;
    }

    private Expr and() {
        Expr l = cmp();
        while (is("&&")) { Tok op = toks.get(i++); l = new Bin(op.pos, "&&", l, cmp()); }
        return l;
    }

    private Expr cmp() {
        Expr l = coalesce();
        for (String op : List.of("==", "!=", "<=", ">=", "<", ">")) {
            if (is(op)) { Pos p = peek().pos; i++; return new Bin(p, op, l, coalesce()); }
        }
        return l;
    }

    /** `a ?? b`: right associative, looser than `+`, tighter than the comparisons. */
    private Expr coalesce() {
        Expr l = add();
        if (is("??") && peek().pos.line() == lastLine()) { Tok op = toks.get(i++); return new Coalesce(op.pos, l, coalesce()); }
        return l;
    }

    private Expr add() {
        Expr l = mul();
        while ((is("+") || is("-") || is("+%") || is("-%")) && peek().pos.line() == lastLine()) {
            Tok op = toks.get(i++);
            l = new Bin(op.pos, op.text, l, mul());
        }
        return l;
    }

    private Expr mul() {
        Expr l = unary();
        while ((is("*") || is("/") || is("%") || is("*%")) && peek().pos.line() == lastLine()) {
            Tok op = toks.get(i++);
            l = new Bin(op.pos, op.text, l, unary());
        }
        return l;
    }

    private Expr unary() {
        if (is("-") || is("!")) {
            Tok op = toks.get(i++);
            if (op.text.equals("-") && peek().kind.equals("long")) {
                Tok n = toks.get(i++);
                return postfixRest(new LongLit(op.pos, new java.math.BigInteger(n.text).negate()));
            }
            if (op.text.equals("-") && is_int()) {            // `-2147483648`: the minus belongs to the literal
                Tok n = toks.get(i++);
                return postfixRest(new IntLit(op.pos, -parseInt(n)));
            }
            return new Unary(op.pos, op.text, unary());
        }
        return postfix();
    }

    private boolean is_int() { return peek().kind.equals("int"); }

    private static long parseInt(Tok t) {
        try { return Long.parseLong(t.text); }
        catch (NumberFormatException e) { throw new ParseError(Diag.at("U0102", t.pos, "integer literal `" + t.text + "` is too large")); }
    }

    private int lastLine() { return toks.get(i - 1).endLine; }       // a text block ends on a later line than it starts

    private Expr postfix() { return postfixRest(primary()); }

    /** Does a lambda start here: `{ -> ...` or `{ a, b -> ...`? Nothing else can follow `{` that way, so a block is never taken for one. */
    private boolean lambdaAhead() {
        if (!is("{")) return false;
        int k = i + 1;
        if (arrowAt(k)) return true;
        while (toks.get(k).kind.equals("id")) {
            k++;
            if (arrowAt(k)) return true;
            if (!(toks.get(k).kind.equals("p") && toks.get(k).text.equals(","))) return false;
            k++;
        }
        return false;
    }

    private boolean arrowAt(int k) { return toks.get(k).kind.equals("p") && toks.get(k).text.equals("->"); }

    private Lambda lambda() {
        Pos p = expect("{").pos;
        List<String> names = new ArrayList<>();
        List<Pos> poss = new ArrayList<>();
        while (!is("->")) { Tok n = ident(); names.add(n.text); poss.add(n.pos); if (!accept(",")) break; }
        expect("->");
        List<Stmt> body = new ArrayList<>();
        while (!is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            body.add(stmt());
        }
        expect("}");
        return new Lambda(p, names, poss, body);
    }

    /** A lambda written after a call's parentheses (or after a name) on the same line is its last argument: `run { -> work() }`. */
    private boolean trailingLambda() { return lambdaAhead() && peek().pos.line() == lastLine(); }

    /** `Outer.Inner[String]()`: a Java class named with dots, given type arguments and called. Null (nothing consumed) when it is not that. */
    private Construct qualifiedConstruct(Expr qual, Tok n) {
        if (!is("[") || peek().pos.line() != lastLine() || !Character.isUpperCase(n.text.charAt(0))) return null;
        StringBuilder name = new StringBuilder();
        Expr q = qual;
        while (q instanceof Member m) { name.insert(0, "." + m.name()); q = m.recv(); }
        if (!(q instanceof Name nm)) return null;
        name.insert(0, nm.name()).append('.').append(n.text);
        int save = i;
        try {
            i++;
            List<TypeRef> found = new ArrayList<>();
            do { found.add(type()); } while (accept(","));
            expect("]");
            if (is("(") && peek().pos.line() == lastLine()) { i++; return new Construct(nm.pos(), name.toString(), found, args()); }
        } catch (ParseError e) { /* not a type list */ }
        i = save;
        return null;
    }

    private Expr postfixRest(Expr e) {
        while (true) {
            if (is(".") && peek().pos.line() == lastLine()) {
                i++;
                Tok n = ident();
                Construct qualified = qualifiedConstruct(e, n);
                if (qualified != null) e = qualified;
                else if (is("(") && peek().pos.line() == lastLine()) { i++; e = new Call(n.pos, e, n.text, args()); if (trailingLambda()) e = withLambda((Call) e); }
                else if (trailingLambda()) e = new Call(n.pos, e, n.text, List.of(lambda()));
                else e = new Member(n.pos, e, n.text);
            } else if (is("?") && peek().pos.line() == lastLine()) {                       // `e?`: `??` is its own token
                Tok q = toks.get(i++);
                e = new Propagate(q.pos, e);
            } else if (is("(") && e instanceof Name nm && peek().pos.line() == lastLine()) {
                i++;
                e = new Call(nm.pos(), null, nm.name(), args());
                if (trailingLambda()) e = withLambda((Call) e);
            } else if (e instanceof Name nm && trailingLambda()) {
                e = new Call(nm.pos(), null, nm.name(), List.of(lambda()));
            } else return e;
        }
    }

    private Call withLambda(Call c) {
        List<Expr> a = new ArrayList<>(c.args());
        a.add(lambda());
        return new Call(c.pos(), c.recv(), c.name(), a);
    }

    private List<Expr> args() {
        List<Expr> a = new ArrayList<>();
        while (!is(")")) { a.add(expr()); if (!accept(",")) break; }
        expect(")");
        return a;
    }

    private Expr primary() {
        Tok t = peek();
        switch (t.kind) {
            case "int" -> { i++; return new IntLit(t.pos, parseInt(t)); }
            case "long" -> { i++; return new LongLit(t.pos, new java.math.BigInteger(t.text)); }
            case "str" -> {
                i++;
                if (t.parts.size() == 1 && t.parts.get(0) instanceof String only) return new StrLit(t.pos, only);
                List<Expr> parts = new ArrayList<>();
                for (Object o : t.parts) {
                    if (o instanceof String lit) parts.add(new StrLit(t.pos, lit));
                    else {
                        Embedded em = (Embedded) o;
                        Parser sub = new Parser(em.src(), em.line(), em.col());
                        if (sub.toks.size() == 1) throw new ParseError(Diag.at("U0101", new Pos(em.line(), em.col()), "an empty `{}` in a string"));
                        Expr e = sub.expr();
                        if (!sub.peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", sub.peek().pos, "unexpected `" + sub.peek().text + "` inside `{...}` of a string"));
                        parts.add(e);
                    }
                }
                return new Interp(t.pos, parts);
            }
            case "id" -> {
                if (t.text.equals("match")) return match();
                if (t.text.equals("try") && toks.get(i + 1).text.equals("[")) {                     // `try[E] expr`
                    i += 2;
                    TypeRef err = type();
                    expect("]");
                    return new TryExpr(t.pos, err, unary());
                }
                if (t.text.equals("if")) return ifExpr();
                i++;
                return switch (t.text) {
                    case "true" -> new BoolLit(t.pos, true);
                    case "false" -> new BoolLit(t.pos, false);
                    case "null" -> new NullLit(t.pos);
                    default -> {
                        Expr built = null;
                        if (is("[") && peek().pos.line() == lastLine() && Character.isUpperCase(t.text.charAt(0))) {      // `MutList[String]()`: a type with arguments, called
                            int save = i;
                            List<TypeRef> targs = null;
                            try {
                                i++;
                                List<TypeRef> found = new ArrayList<>();
                                do { found.add(type()); } while (accept(","));
                                expect("]");
                                if (is("(") && peek().pos.line() == lastLine()) { i++; targs = found; }
                            } catch (ParseError e) { /* not a type list: it was a name */ }
                            if (targs == null) i = save;
                            else built = new Construct(t.pos, t.text, targs, args());          // from here on it is a construction: its errors are reported as they are
                        }
                        yield built != null ? built : new Name(t.pos, t.text);
                    }
                };
            }
            default -> {
                if (lambdaAhead()) return lambda();
                if (accept("(")) { Expr e = expr(); expect(")"); return e; }
                if (accept("[")) {                                   // `[a, b, c]`
                    List<Expr> items = new ArrayList<>();
                    if (!is("]")) do { items.add(expr()); } while (accept(",") && !is("]"));
                    expect("]");
                    return new ListLit(t.pos, items);
                }
                throw new ParseError(Diag.at("U0101", t.pos, "expected an expression, found `" + t.text + "`"));
            }
        }
    }
}
